package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServerUtil.ASSETSTATUS;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.apache.commons.lang.StringUtils;

public class BMPostActionsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.BMPostActions",
			"Move host to NORMAL and enable in LB as BM maintenance job finished.");

	public static Entity describe() {
		return DescribeUtils.describeStage("BMPostActionsTask", Entity.CMS_SERVICE,
				"Move host to NORMAL and enable in LB as BM maintenance job finished.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String assetid = jsonInput.getString(JobConstants.ASSET);
		String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
		String target = jsonInput.getString(JobConstants.NODE_SERVER);		
		
		String owner = null;
		if (jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)) {
			owner = jsonResult.getString(JobConstants.OVERWRITE_OWNER);
		}
		/*String podip = null;
		String podfqdn = null;
		if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
			//get pod nodeServer ip
			List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(target, StateServer.SOURCE.DEFAULT).getResult();
			for (Entity vm : virtualMachines) {
				podip = DiscoveryUtil.getIP(vm);
				podfqdn = vm.contains(StateConstants.FQDN) ? vm.get(StateConstants.FQDN) : vm.get(StateConstants.HOSTNAME);
				break; //-----might have to do this for all pods if RR-TessIO (breaking loop as Cassini/Hadoop should only have 1 pod)
			}
		}*/
		
		String cr = null;
		String notes = null;
		if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
			cr = MafDao.maintCr(assetid);
			notes = "Chassis maintenance completed - " + cr;
		}
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BM_POST_ACTIONS);
			ctx.setResult(jsonResult);
			Entity host = PatchingDao.getHostInfo(target);
			String nodeid = host.get("nodeid");
			String ip = host.get("ip");
			
			//------skip/perform normal/sacheck set/remove adminnotes, uncordon, etc based on ping check and RR
			if (NetworkUtil.ping(target, 1)) {
				// ENABLE LB
				if (jsonResult.containsKey(JobConstants.LBSTATUS) && jsonResult.getBoolean(JobConstants.LBSTATUS)) {
					Entity lbms = PatchingDao.getHostLbStatus(nodeid);
					String pslist = lbms.get("pslist");
					if(StringUtils.isNotBlank(pslist)) {
						String epslist = pslist.substring(1, pslist.length() - 1);
						for (String elb : epslist.split("[\\s,]+")) {
							String[] lbmem = elb.split("=");
							String lb = lbmem[0];
							String[] mem = lbmem[1].split("&");
							HashMap<String, String> poolServiceMap = new HashMap<String, String>();
							for (String s1 : mem) {
								String[] arr = s1.split("/");
								String pool = arr[0];
								String service = arr[1];
								String enabled = arr[2];
								if (StringUtils.equals(enabled, "true")) {
									poolServiceMap.put(pool, service);
								}
							}
							if (poolServiceMap.size() > 0) {
								boolean set = LbmsManager.getInstance().setLBStatusV2(lb, poolServiceMap, true);
								if (!set) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to enable host: " + ip + " in LB: " + lb);
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Enabled host: " + ip + "  in LB: " + lb);
								}
							}
							
						}
					}
				}
				
				//remove tess proactive maintenance annotation
				if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess) && !StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
					if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
						if (jsonResult.containsKey(JobConstants.CASSINI_PODS)) {
							@SuppressWarnings("unchecked")
							List<String> cassiniPods = (List<String>) jsonResult.get(JobConstants.CASSINI_PODS);
							
							Gson gson = new Gson();
							Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
							HashMap<String, String> podFqdnMap = gson.fromJson(jsonResult.getString(JobConstants.PODFQDN_MAP), hmType);
							
							List<String> success = new ArrayList<String>();
							List<String> failed = new ArrayList<String>();
							for (String pip : cassiniPods) {
								if (NetworkUtil.ping(pip, 1)) {
									//---------start cassini application--------
									cassiniStart(podFqdnMap.get(pip), ctx);
									
									// CMS write to NORMAL
									StateUpdate.setAdminstatus(pip, "NORMAL", ctx.getJobStateData().getOwner(), "BM maintenance completed");
									CMSUpdate.setAdminNotes(pip, notes, ctx.getJobStateData().getOwner(), "BM maintenance completed");
									StateUpdate.setAssetstatus(pip, ASSETSTATUS.prep.toString(), ctx.getJobStateData().getOwner(), "BM maintenance completed");
									success.add(pip);
								} else {
									CMSUpdate.setAdminNotes(pip, notes, ctx.getJobStateData().getOwner(), "BM maintenance completed");
									failed.add(pip);
								}
							}
							if (success.size() > 0) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the pod is up: " + success);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to NORMAL for: " + success);	
							}
							if (failed.size() > 0) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipping admin status flip as the pod is down: " + failed);
							}
						}			            	 
					}
					TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(assetid, 10);
					PerformResponse resp = setMWRequest.perform(3, 10);
					if (resp.getStatus()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Removed tess-proactive-maintenance annotation");
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to remove tess-proactive-maintenance annotation");
						LOG.ERROR(this, "Failed to remove tess-proactive-maintenance annotation for " + assetid + ", response: " + resp.getResult());
					}
				} else {
					// CMS write to NORMAL
					if (jsonResult.containsKey(JobConstants.ADMINSTATUS) && jsonResult.getBoolean(JobConstants.ADMINSTATUS)) {
						if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
							//---------start cassini application--------
							cassiniStart(target, ctx);
						}
						StateUpdate.setAdminstatus(ip, "NORMAL", ctx.getJobStateData().getOwner(), "BM maintenance completed");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to NORMAL for: " + ip);					
						if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
							CMSUpdate.setAdminNotes(ip, notes, ctx.getJobStateData().getOwner(), "BM maintenance completed");
							StateUpdate.setAssetstatus(ip, ASSETSTATUS.prep.toString(), ctx.getJobStateData().getOwner(), "BM maintenance completed");
						}
					}
					if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
						
						String endpoint = jsonResult.getString(JobConstants.ENDPOINT);
						
						//place server back in traffic
						cr = MafDao.maintCr(assetid);
						Entity job = MafDao.getJobByAsset(assetid);
						String jobowner = job.get("owner");
						String jobname = job.get("name");
						if (!jobowner.endsWith("@ebay.com")) {
							jobowner = jobowner + "@ebay.com";
						}
						ProctorManager pm = ProctorManager.getInstance();
						
						int counter = 0;
						boolean failed = false;
						String jobid = null;
						do {
							if (counter > 0) {
								Thread.sleep(5000);
							}
							counter++;
							Entity ze = pm.callZoomBackInTraffic(endpoint, target, cr + " - " + jobname + " completed", jobowner);
							if (ze.contains("zjobid")) {
								jobid = ze.get("zjobid");
							}
							if (jobid != null) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Zoom place_server_back_in_traffic api returned jobid: " + jobid);
								break;
							} else {
								if (ze.contains("errormsg")) {
									String error = ze.get("errormsg");
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Zoom place_server_back_in_traffic api returned unexpected response: " + error);
									break;
								} else {
									failed = true;
								}
							}
							if(failed) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Attempt: " + counter + ". No response received from Zoom place_server_back_in_traffic api");
							}
						} while (counter<ProctorManager.ZRETRIES && failed);
						
						if (jobid == null) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to put server back in production. Zstore team has been notified at DL-eBay-Platform-zStoreDev@ebay.com.");
							jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ZSTORE.toString());
							ctx.setResult(jsonResult);
							return false;
						}
						
						//poll jobid status until value is pending_in -> finished for 30 mins
						long wait = System.currentTimeMillis();
						long maxwait = wait + (PaasContext.getIntProperty("zoom.job.delay", 1800) * 1000);
						boolean success = false;
						String status = null;
						while (wait <= maxwait) {
							status = pm.getZoomJobStatus(endpoint, jobid);
							if(StringUtils.equalsIgnoreCase(status, "FINISHED")) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the server is back in traffic.");
								success = true;
								break;
							} else {
								LOG.INFO(this, "Server status: " + status);
								Thread.sleep(60000);
								wait = System.currentTimeMillis();
							}
						}
						if (!success) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout waiting for zstore server status change. Status: " + status); //PENDING_IN
							jsonResult.put(JobConstants.REASON, FaultReport.FAULT.ZSTORE.toString());
							ctx.setResult(jsonResult);
							return false;
						}
					}
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipping post-maintenance actions as the server is down.");
				if (StringUtils.equalsIgnoreCase(rr, "RR-Cassini")) {
					if (StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
						CMSUpdate.setAdminNotes(ip, notes, ctx.getJobStateData().getOwner(), "BM maintenance completed");
					} else {
						CMSUpdate.setAdminNotes(ip, notes, ctx.getJobStateData().getOwner(), "BM maintenance completed");
					}
				}
			}
			
			PatchingDao.updateHostStatus(nodeid, "done");
			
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
	
	private void cassiniStart(String target, JobContext ctx) throws Exception {
		int count = 0;
		boolean fail = false;
		SaltManager salt = SaltManager.getInstance();
		do {
			if (count > 0) {
				Thread.sleep(SaltManager.RETRY_SEC * 1000);
			}
			count++;
			String jid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.cassini.start"));
			if (jid != null) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Cassini application start returned jobid: " + jid);
				Thread.sleep(PaasContext.getIntProperty("salt.cassini.start.delay", 30) * 1000);
				break;
			} else {
				fail = true;
			}
			if (fail) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Cassini application start attempt: " + count + ". No jobid returned from salt.");
			}
		} while (count < SaltManager.BM_SHUTDOWN_RETRIES && fail);
	}
}
