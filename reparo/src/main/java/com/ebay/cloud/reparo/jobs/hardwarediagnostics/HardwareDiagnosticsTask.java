package com.ebay.cloud.reparo.jobs.hardwarediagnostics;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.salt.SaltManager;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang3.StringEscapeUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class HardwareDiagnosticsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ExecuteHWDiagnosticsTask",
			"Execute HWDiagnostics Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("ExecuteHWDiagnosticsTask", Entity.MINIOS_SERVICE,
				"Execute HWVDiagnostics Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String asset = jsonInput.getString(JobConstants.TARGETS);
		boolean inMinios = jsonInput.getBoolean(JobConstants.IN_MINIOS);
		
		try {
			rt.start();
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

			if (StringUtils.isBlank(asset)) {
				asset = jsonResult.getString(JobConstants.TARGETS);
			}
			if (StringUtils.isBlank(asset)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + asset);
				return false;
			}

			//check minios/nodeserver salt status
			boolean live = false;
			String nsfqdn = null;
			EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset, StateServer.SOURCE.DEFAULT);
			if (noderesult != null && noderesult.getTotalNum() == 1) {
				Entity nodeServer = noderesult.getFirst();
				nsfqdn = nodeServer.get("fqdn");
			}
			if (!inMinios || StringUtils.isNotBlank(nsfqdn)) {
				live = true;
			}
			
			
			
			boolean isSaltOnline = false;
			SaltManager salt = SaltManager.getInstance();
			String mfqdn = null;
			if (live && NetworkUtil.ping(nsfqdn, 1)) {
				mfqdn = nsfqdn;
				int pcount = 0;
				do {
					if (pcount > 0) {
						Thread.sleep(30000);
					}
					pcount++;
					PaasResponse p = new PaasResponse("saltStatus", mfqdn, null, null, null);
					HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, mfqdn);
					if (StringUtils.equalsIgnoreCase("online", smap.get(mfqdn))) {
						isSaltOnline = true;
						break;
					}
				} while (pcount < 3 && !isSaltOnline);
			} else {
				int pcount = 0;
				do {
					if (pcount > 0) {
						Thread.sleep(30000);
					}
					pcount++;

					isSaltOnline = SaltManager.getInstance().miniosIsOnline(asset);
					mfqdn = salt.buildMinosUrl(asset);
					
					try {
						String prefix = null;
						if(mfqdn!=null && mfqdn.startsWith("minios-")&&mfqdn.contains(".")){
							mfqdn=mfqdn.substring(0,mfqdn.indexOf("."))+".*";
							prefix = mfqdn.substring(0,mfqdn.indexOf("."));
						}
						Map<String,Boolean> miniosCheck = SaltManager.getInstance().checkMinosStatusbyFqdn(mfqdn);
						if(miniosCheck!=null && miniosCheck.keySet()!=null &&				
							miniosCheck.keySet().size()==1 && miniosCheck.get(miniosCheck.keySet().toArray()[0])){
							String newHost = miniosCheck.keySet().toArray()[0].toString();
							if(StringUtils.isNotBlank(prefix) && StringUtils.isNotBlank(newHost) && StringUtils.startsWithIgnoreCase(mfqdn, prefix) && StringUtils.startsWithIgnoreCase(newHost, prefix)){
								mfqdn=newHost;
								isSaltOnline = true;
							}
						}else {
							isSaltOnline = false;
						}
					
					}catch(Exception ignore) {}
				} while (pcount < 3 && !isSaltOnline);
				
			}
			
//			int pcount = 0;
//			do {
//				if (pcount > 0) {
//					Thread.sleep(30000);
//				}
//				pcount++;
//				PaasResponse p = new PaasResponse("saltStatus", mfqdn, null, null, null);
//				HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, mfqdn);
//				if (StringUtils.equalsIgnoreCase("online", smap.get(mfqdn))) {
//					isSaltOnline = true;
//					break;
//				}
//			} while (pcount < 3 && !isSaltOnline);
			
			
			jsonResult.put(JobConstants.USE_SALT, isSaltOnline);
			jsonResult.put(JobConstants.MINIOS_FQDN, mfqdn);
			ctx.setResult(jsonResult);
			boolean useFlask = false;

			if (isSaltOnline) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the salt status is online for: " + mfqdn);
				PaasResponse r = null;
				String jobid = null;
				String cmd = PaasContext.getProperty("salt.cmd.hardware.diagnostics");
				String cmnd = null;
				if (StringUtils.isNotBlank(nsfqdn)) {
					cmnd = cmd;
				} else {
					cmnd = cmd + " warm-cache";
				}
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(mfqdn, cmnd);
					if (sjid != null) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware Diagnostics attempt: " + counter + ". Salt job: " + sjid);
						Thread.sleep(PaasContext.getIntProperty("salt.hwtest.delay", 5) * 1000); //------
						int count = 0;
						boolean failedInner = false;
						do {
							if (count > 0) {
								Thread.sleep(PaasContext.getIntProperty("salt.hwtest.delay", 5) * 1000);
							}
							count++;
							r = new PaasResponse("hardwareDiagnostics", mfqdn, null, null, null);
							jobid = salt.getPatchingJob(r, mfqdn, sjid);
							if(jobid == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
								failedInner = true;
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Attempt: " + count + ". No response received from salt job");
							} else {
								failedInner = false;
								break;
							}
						} while (count <SaltManager.RETRIES && failedInner);
						
						if (!failedInner) {
							break;
						} else {
							failed = true;
						}
					} else {
						failed = true;
					}
				} while (counter<SaltManager.RETRIES && failed);
				
				if (jobid == null) {
					String failureMsg = "Failure starting hardware diagnostics through salt for host: " + mfqdn + " : " + r.getStatus().getMessage();
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
//					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg + (live ? "." : ". Proceeding with Flask."));
//					if (!live) {
//						useFlask = true;
//					} else {
						jsonResult.put(JobConstants.JOB_FAILURE, true);
						ctx.setResult(jsonResult);
//					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt hardware diagnostics api returned job id: " + jobid);
					jsonResult.put(JobConstants.HWVALIDATION_ID, jobid);
					ctx.setResult(jsonResult);
					return true;
				}
			} else {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt status is found offline for: " + mfqdn);
//				if (!live) {
//					useFlask = true;
//				} else {
					jsonResult.put(JobConstants.JOB_FAILURE, true);
					ctx.setResult(jsonResult);
//				}
			}

			if (useFlask) {
				jsonResult.put(JobConstants.USE_SALT, false);
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Performing hardware diagnostics through flask");
				EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
				Entity entity = result.getSingle();
				String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID) : getRackId(asset);
				String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER) : "";
				String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
				String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";

				BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
				String ethip = bmc.getETHMACIP();
				if (StringUtils.isBlank(ethip)) {
					LOG.INFO(this, "Try to get ethip from payload");
					StorageManager storageManager = StorageFactory.createStorageManager();
					PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
					PayloadRecord latestRecord = persistService.loadAssetLatestPayload(asset);
					if (latestRecord != null) {
						LOG.DEBUG(this, "Payload is " + latestRecord.getPayload());
						ethip = latestRecord.getEthIp();
					}
				}
				if (!StringUtils.isBlank(ethip)) {
					jsonResult.put(JobConstants.ETHIP, ethip);
					ctx.setResult(jsonResult);

					String type = "url";
					String command = PaasContext.getProperty("flask.cmd.hwdiag");
					String args = "bg-run json";
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Minios " + ethip + ":5000 " + type + " " + command + " args: " + args);
					int retryLimit = PaasContext.getIntProperty("burnin.flask.retry.limit", 5);
					String resp = null;
					String job = null;
					int retry = 0;
					while (retry < retryLimit) {
						resp = bmc.miniosFlask(ethip, type, command, args);
						LOG.INFO(this, "Flask hwdiag response: " + resp);
						if (!StringUtils.isBlank(resp)) {
							break;
						} else {
							retry++;
							Thread.sleep(5000);
						}
					}
					if (StringUtils.isBlank(resp)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "No response returned by flask");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.FLASK.toString());
						jsonResult.put(JobConstants.JOB_FAILURE, true);
						ctx.setResult(jsonResult);
						return false;
					} else if (StringUtils.contains(resp, "json_output")) {
						String neededResult = resp.substring(resp.indexOf("json_output:") + 13, resp.length() - 3);
						String unescapedString = StringEscapeUtils.unescapeJava(neededResult);
						JSONObject res = JSONObject.fromObject(unescapedString);
						if (res != null && res.containsKey("job")) {
							job = res.getString("job");
						}
						jsonResult.put(JobConstants.HWVALIDATION_ID, job);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Flask returned job id: " + job);
						ctx.setResult(jsonResult);
						return true;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to execute hardware diagnostics, response: [" + resp + "]");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.FLASK.toString());
						jsonResult.put(JobConstants.JOB_FAILURE, true);
						ctx.setResult(jsonResult);
						return false;
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "No IP for ETHMAC " + bmc.getETHMAC());
					jsonResult.put(JobConstants.REASON, "Ethmac IP not found");
					jsonResult.put(JobConstants.JOB_FAILURE, true);
					ctx.setResult(jsonResult);
					return false;
				}
			}
            return false;
            
        } catch (Exception xe) {
            String msg = "Exception performing hardware diagnostics on: " + asset;
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
    private static String getRackId(final String assetid) {
        String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
        if(rackid == null)
            return "";
        else
            return rackid;
    }
}
