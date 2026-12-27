package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.bm.management.tess.TessSetCordonRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.nuobject.NuobjectManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;


public class TessPostActionsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.TessPostActions",
			"Move host to NORMAL, uncordon node and remove tess annotation.");

	public static Entity describe() {
		return DescribeUtils.describeStage("TessPostActionsTask", Entity.CMS_SERVICE,
				"Move host to NORMAL, uncordon node and remove tess annotation.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String assetid = jsonInput.getString(JobConstants.ASSET);
		String target = jsonInput.getString(JobConstants.NODE_SERVER);
		String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TESS_POST_ACTIONS);
			ctx.setResult(jsonResult);
			
			List<String> faultyPodsCopy = new ArrayList<String>();
			if (jsonResult.containsKey(JobConstants.FAULTY_PODS)) {
				@SuppressWarnings("unchecked")
				List<String> faultyPods = (List<String>) jsonResult.get(JobConstants.FAULTY_PODS);
				faultyPodsCopy = faultyPods;
			}
			
			Entity host = PatchingDao.getHostInfo(target);
			String nodeid = null;
			String ip = null;
			if (host != null) {
				nodeid = host.get("nodeid");
				ip = host.get("ip");
			} else {
				Entity chost = StateServer.getInstance().getHostInfo(target);
				if (chost != null) {				
					ip = chost.get("ipaddress");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Host not found in CMS.");
				}
			}
			
			List<String> amqSent = new ArrayList<String>();
			List<String> secSent = new ArrayList<String>();
			
			//------skip/perform normal/sacheck, uncordon, etc based on ping check
			if (NetworkUtil.ping(target, 1)) {
				//for sds asset, call put in traffic api
				try {
					TessComputeNode tci = TessPreActionsTask.getCachedTessComputeNode(jsonResult, assetid);
					if (tci == null) {
						tci = TessPreActionsTask.getTessComputeNode(assetid);
						if (tci != null) {
							TessPreActionsTask.cacheTessComputeNode(jsonResult, tci);
							ctx.setResult(jsonResult);
						}
					}
					if (tci == null) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Unable to identify Tess node " + assetid + " from cache or Tess API. SDS host-in was not performed.");
					} else {
						String dedicated = tci.getDedicated();
						String fqdn = tci.getFqdn();
						if (StringUtils.equalsIgnoreCase(dedicated, "sds") && StringUtils.isBlank(fqdn)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset, but Tess did not provide an FQDN. SDS host-in was not performed.");
						} else if (StringUtils.equalsIgnoreCase(dedicated, "sds")
								&& (!jsonResult.containsKey(JobConstants.SDS_JOB_ID)
										|| StringUtils.isBlank(jsonResult.optString(JobConstants.SDS_JOB_ID)))) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset, but the host-out job ID was not found. SDS host-in was not performed.");
						} else if (StringUtils.equalsIgnoreCase(dedicated, "sds")) {
							String endpoint = PaasContext.getProperty("nap.sds.endpoint", "https://storage-nap-nuobject2.vip.ebay.com");							
							String url = endpoint + "/api/v2/nuobject/hosts/" + NuobjectManager.encodePathSegment(fqdn) + "/in";
							String jobid = jsonResult.getString(JobConstants.SDS_JOB_ID);
							Entity result = NuobjectManager.callPutInTraffic(fqdn, jobid);
							String success = result.get("success");
							if(StringUtils.equalsIgnoreCase(success, "true")) {							
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset. Host-in call succeeded. " +url);
							}else {
								String errormsg = result.get("errormsg");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Identified as SDS asset. Host-in call failed. Url: "+url+",Response: " + errormsg + ". Please contact SDS support team at channel. "+PaasContext.getProperty("nuobject.support.dl", "#sds-support"));								
							}
						}
					}
				}catch(Exception ex) {
					LOG.ERROR(this, ex, "Failed to perform SDS host-in for " + assetid);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to determine or perform SDS host-in for " + assetid + ": " + ex.getMessage());
				}
				
				//Send Alerta Notification to start DB services
				if (jsonResult.containsKey(JobConstants.CASSANDRA_PODS)) {
					@SuppressWarnings("unchecked")
					List<String> cassandraPods = (List<String>) jsonResult.get(JobConstants.CASSANDRA_PODS);
					for (String cp : cassandraPods) {
						String[] evm = cp.split("/");
						if (!faultyPodsCopy.contains(evm[0])) {
							if (ProctorManager.getInstance().postAlertaMsg(evm[1], "Please start Cassandra services")) {
								secSent.add(evm[1]);
							}
						}					
					}
				}
				if (!secSent.isEmpty() && secSent.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified SEC through Alerta to start services for Cassandra pods: " + secSent);
				}
				
				//Enable Montage alerts for DB pods
				if (jsonResult.containsKey(JobConstants.DB_PODS)) {
					@SuppressWarnings("unchecked")
					List<String> dbPods = (List<String>) jsonResult.get(JobConstants.DB_PODS);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Waiting 10min for the services to start, before enabling the alerts in Montage for DB pods");
					Thread.sleep(PaasContext.getIntProperty("db.vms.enable.alerts.delay", 600) * 1000);
					
					for (String dp : dbPods) {
						String[] evm = dp.split("/");
						if (!faultyPodsCopy.contains(evm[0])) {
							if (TessPreActionsTask.postMsgOnAmq(evm[1], ctx, false)) {
								amqSent.add(evm[1]);
							}
						}
					}
				}
				if (!amqSent.isEmpty() && amqSent.size() > 0) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Published message on AMQ to enable alerts in Montage for DB pods: " + amqSent);
				}
				
				// CMS write to NORMAL
				if (jsonResult.containsKey(JobConstants.ADMINSTATUS) && jsonResult.getBoolean(JobConstants.ADMINSTATUS)) {
					StateUpdate.setAdminstatus(ip, "NORMAL", ctx.getJobStateData().getOwner(), "BM maintenance completed");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to NORMAL for: " + ip);					
				}
				
				String ticket = MafDao.getTessJira(assetid);
				String msg = "";
				
				if (StringUtils.isNotBlank(ticket)) {
					//uncordon the node
					TessSetCordonRequest req = new TessSetCordonRequest(assetid, null);
					PerformResponse res = req.perform();						
					if (!res.getStatus()) {
						//update jira with comment
						boolean updated = JiraClient.updateTicket(ticket, "Scheduled maintenance completed, failed to uncordon "+assetid +
								 ": " + res.getResult());
						if (updated) {
							msg = "Updated and leaving " + ticket + " open.";
						} else {
							msg = "Leaving " + ticket + " open.";
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to uncordon the tess node. " + msg);
					} else {
						//close jira
						JiraClient jclient = JiraClient.getJiraClient();
						boolean closed = jclient.closeJiraTicket(ticket, "Scheduled maintenance completed, successfully uncordoned "+assetid, ctx.getJobStateData().getOwner());
						if (closed) {
							msg = "Closed " + ticket + ".";
						} else {
							msg = "Failed to close " + ticket + ".";
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Successfully uncordoned the tess node. " + msg);
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipping tess node uncordoning, as it was found in cordoned state before scheduling by MAF.");
				}
				
				//remove tess proactive maintenance annotation
				TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(assetid, 10);
				PerformResponse resp = setMWRequest.perform(3, 10);
				if (resp.getStatus()) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Removed tess-proactive-maintenance annotation");
				} else {
					LOG.ERROR(this, "Remove maintenance annotation failed for " + assetid + ", response: " + resp.getResult());
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to remove tess-proactive-maintenance annotation");
				}
				
			} else {
				//move asset to maintenance
				StateUpdate.setHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "Server is down after asset maintenance");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Marked asset in maintenance, skipping post-maintenance actions as the server is down.");
			}
			
			if (StringUtils.isNotBlank(nodeid)) {
				PatchingDao.updateHostStatus(nodeid, "done");
			}
			
			return true;
			
		} catch (Exception ex) {
			String status = "Rollback actions failed";
			LOG.ERROR(this, ex, status);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
}
