package com.ebay.cloud.reparo.jobs.hardwarediagnostics;

import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateHardwareDiagnosticsTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("hw.validation.timeout", 600);
    
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateResponseTask", "Validate Test Response");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateResponseTask", Entity.MINIOS_SERVICE, "Validate Test Response");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String asset = jsonInput.getString(JobConstants.TARGETS);
        
        try {
            rt.start();
            
			final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
			if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
				return JobConstants.TASKSTATUS.TIMEOUT;
			}

			if (StringUtils.isBlank(asset)) {
				asset = jsonResult.getString(JobConstants.TARGETS);
			}

			if (StringUtils.isBlank(asset)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + asset);
				return JobConstants.TASKSTATUS.ERROR;
			}

			// get use_salt, ethip, hwvalidation_id from jsonresult
			String ethip = jsonResult.containsKey(JobConstants.ETHIP) ? jsonResult.getString(JobConstants.ETHIP) : "";
			String childJobId = jsonResult.getString(JobConstants.HWVALIDATION_ID);
			boolean useSalt = jsonResult.containsKey(JobConstants.USE_SALT) ? jsonResult.getBoolean(JobConstants.USE_SALT) : false;

			if (useSalt) {
				String mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
				SaltManager salt = SaltManager.getInstance();
				PaasResponse r = null;
				boolean succeed = false;
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String cmd = PaasContext.getProperty("salt.cmd.hwdiag.status") + " " + childJobId + " json";
					String sjid = salt.getJobId(mfqdn, cmd);
					if (sjid != null) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware Diagnostics Status attempt: " + counter + ". Salt job: " + sjid);
						Thread.sleep(PaasContext.getIntProperty("salt.patch.status.delay", 5) * 1000);
						int count = 0;
						boolean failedInner = false;
						do {
							if (count > 0) {
								Thread.sleep(PaasContext.getIntProperty("salt.patch.status.delay", 5) * 1000);
							}
							count++;
							r = new PaasResponse("hwdiagStatus", mfqdn, null, null, null);
							succeed = salt.checkHostPatchStatus(r, mfqdn, sjid);
							if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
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
				} while (counter < SaltManager.VALIDATE_PATCH_RETRIES && failed);
				
				if (!succeed && (r.getStatus().getStatusCode() == SaltManager.ERROR || r.getStatus().getStatusCode() == SaltManager.NORESPONSE 
						|| r.getStatus().getStatusCode() == SaltManager.INCONCLUSIVE)) {
					String failureMsg = "Hardware diagnostics failed for host: " + mfqdn + " : " + r.getStatus().getMessage();
					String emsg = r.getStatus().getMessage();
					if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
						jsonResult.put(JobConstants.JOB_FAILURE, true);
					} else if (r.getStatus().getStatusCode() == SaltManager.ERROR) {
						jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, emsg);
						jsonResult.put(JobConstants.REASON, "Hwdiag failed");
					} else if (r.getStatus().getStatusCode() == SaltManager.INCONCLUSIVE) {
						//record inconclusive failures in DB
						jsonResult.put(JobConstants.REASON, "Inconclusive hwdiag result");
						jsonResult.put(JobConstants.JOB_FAILURE, true);
						MafDao.recordHwdiagFailure(asset, ctx.getJobId().toString(), emsg);
					}
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
				} else {
					if (r.getStatus().getStatusCode() == ProctorManager.OK) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hardware diagnostics job succeeded.");
						return JobConstants.TASKSTATUS.COMPLETED;
					} else if (r.getStatus().getStatusCode() == ProctorManager.INPROGRESS) {
						return JobConstants.TASKSTATUS.IN_FLIGHT;
					}
				}
				
			} else {
				EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
				Entity entity = result.getSingle();
				String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID) : getRackId(asset);
				String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER) : "";
				String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
				String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";
				BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
				int retryLimit = PaasContext.getIntProperty("burnin.flask.retry.limit", 5);
				String resp = null;
				String status = null;
				int retry = 0;
				
				while (retry < retryLimit) {
					resp = bmc.miniosFlask(ethip, "url", PaasContext.getProperty("flask.cmd.hwdiag"), "job-status " + childJobId + " json");
					LOG.INFO(this, "Job status response from flask: " + resp);
					if (!StringUtils.isBlank(resp)) {
						break;
					} else {
						retry++;
						Thread.sleep(5000);
					}
				}
				
				if (StringUtils.isBlank(resp)) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "No response when polling flask job");
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.FLASK.toString());
					jsonResult.put(JobConstants.JOB_FAILURE, true);
					ctx.setResult(jsonResult);
				} else if (StringUtils.contains(resp, "json_output")) {
					String neededResult = resp.substring(resp.indexOf("json_output:") + 13, resp.length() - 3);
					String unescapedString = StringEscapeUtils.unescapeJava(neededResult);
					JSONObject res = JSONObject.fromObject(unescapedString);
					if (res != null && res.containsKey("status")) {
						status = res.getString("status");
						if (StringUtils.equalsIgnoreCase(status, "success")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Flask job completed successfully");
							return JobConstants.TASKSTATUS.COMPLETED;
						} else if (StringUtils.equalsIgnoreCase(status, "in_progress")) {
							LOG.INFO(this, "Flask job is still inprogress");
							return JobConstants.TASKSTATUS.IN_FLIGHT;
						} else if (StringUtils.equalsIgnoreCase(status, "failed")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Flask job failed with reason: " + res.getString("failure_msg"));
							jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, "Flask job failed with reason: " + res.getString("failure_msg"));
							jsonResult.put(JobConstants.REASON, "Hwdiag failed");
							ctx.setResult(jsonResult);
						} else if (StringUtils.equalsIgnoreCase(status, "inconclusive")) {
							jsonResult.put(JobConstants.REASON, "Inconclusive hwdiag result");
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Flask job failed with reason: " + res.getString("failure_msg"));
							jsonResult.put(JobConstants.JOB_FAILURE, true);
							ctx.setResult(jsonResult);
							//record inconclusive failures in DB
							MafDao.recordHwdiagFailure(asset, ctx.getJobId().toString(), res.getString("failure_msg"));
						}
					}
				}
			}
			return JobConstants.TASKSTATUS.ERROR;

		} catch (Exception xe) {
			String msg = "Exception validating hardware diagnostics result for: " + asset;
			LOG.ERROR(this, xe, msg);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
			return JobConstants.TASKSTATUS.ERROR;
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
