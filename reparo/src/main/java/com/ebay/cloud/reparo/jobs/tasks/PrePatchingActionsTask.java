package com.ebay.cloud.reparo.jobs.tasks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

public class PrePatchingActionsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PrePatchingActions",
			"Lock if PaaS pool, move host to SACHECK and disable in LB.");

	public static Entity describe() {
		return DescribeUtils.describeStage("PrePatchingActionsTask", Entity.PAAS_SERVICE,
				"Lock if PaaS pool, move host to SACHECK and disable in LB.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		try {
			rt.start();
			String target = jsonInput.getString(JobConstants.TARGETS);
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PRE_PATCH_ACTIONS);

			// get host info from DB
			Entity host = PatchingDao.getHostInfo(target);
			String app = host.get("app");
			String nodeid = host.get("nodeid");
			
			String lock = null;
			// paas pool lock
			if (app != null && jsonResult.containsKey(JobConstants.MANAGED_BY) && StringUtils
					.equalsIgnoreCase(jsonResult.getString(JobConstants.MANAGED_BY), StateConstants.MANAGEDBY_PaaS)) {
				PaasResponse r = new PaasResponse("poolLockStatus", app, null, null, null);
				// check if already locked
				String env = app.split(":")[1];
				if (!PaasManager.getInstance().checkPoolLock(r, env, app)) {
					String jobid = ctx.getJobId().toString();
					String owner = ctx.getJobStateData().getOwner();
					// apply lock
					lock = PaasManager.getInstance().applyPoolLock(r, env, app, jobid, owner);
					if (lock != null) {
						PatchingDao.updateAppLock(nodeid, lock, "locked");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Locked the pool: " + app);
						jsonResult.put(JobConstants.LOCK, lock);
						ctx.setResult(jsonResult);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Pool: " + app + ". " + r.getStatus().getMessage());
						jsonResult.put(JobConstants.RESCHEDULE_REASON, r.getStatus().getMessage());
						ctx.setResult(jsonResult);
						return false;
					}

				} else {
					if (r.getStatus().getStatusCode() == PaasStatus.OK) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Pool: " + app + " is locked by another Reparo Patching job.");
						// copy lockid from vm_details/host_details
						String plockid = PatchingDao.getLockid(env + "/" + app, "locked");
						lock = (plockid != null) ? plockid : PatchingDao.getLockidFromHosts(app, "locked");
						if (lock != null) {
							PatchingDao.updateAppLock(nodeid, lock, "locked");
							jsonResult.put(JobConstants.LOCK, lock);
							ctx.setResult(jsonResult);
						}
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Pool: " + app + " is locked by other resource.");
						jsonResult.put(JobConstants.RESCHEDULE_REASON, "Pool is locked by other resource");
						ctx.setResult(jsonResult);
						return false;
					}
				}

			}
			//-----zStore host-out
			String assetid = null;
			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + target, 1, false);
			if (result.getTotalNum() == 1) {
				Entity nodeserver = result.getSingle();
				assetid = nodeserver.get(StateConstants.ASSETID);
				EntityResult aresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetid.toLowerCase(), 1, false);
				Entity asset = aresult.getFirst();			
				String rr =  asset.get(StateConstants.RESERVED_RESOURCE);
				if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
					
					String endpoint = StateServer.getInstance().getZstoreEndpoint(target);
					if (StringUtils.isBlank(endpoint)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Endpoint not specified in CMS for: " + target + ". Failed to trigger Zoom take_server_out_of_traffic api.");
						jsonResult.put(JobConstants.RESCHEDULE_REASON, "zStore endpoint is not specified in CMS");
						ctx.setResult(jsonResult);
						return false;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Endpoint found from CMS: " + endpoint);
					}
					jsonResult.put(JobConstants.RESERVED_RESOURCE, rr);
					jsonResult.put(JobConstants.ENDPOINT, endpoint);
					ctx.setResult(jsonResult);
					
					//take server out of traffic
					String cr = PatchingDao.maintCr(target);
					String jobowner = PatchingDao.getJobOwner(target);
					if (jobowner.indexOf("@") < 0) {
						jobowner = jobowner + PaasContext.getProperty("ctx.mail.signature");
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
						Entity ze = pm.callZoomOutOfTraffic(endpoint, target, cr + " - Patching started", jobowner);
						if (ze.contains("zjobid")) {
							jobid = ze.get("zjobid");
						}
						if (jobid != null) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Zoom take_server_out_of_traffic api returned jobid: " + jobid);
							break;
						} else {
							if (ze.contains("errormsg")) {
								String error = ze.get("errormsg");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Zoom take_server_out_of_traffic api returned unexpected response: " + error);
								break;
							} else {
								failed = true;
							}
						}
						if(failed) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Attempt: " + counter + ". No response received from Zoom take_server_out_of_traffic api");
						}
					} while (counter<ProctorManager.ZRETRIES && failed);
					
					if (jobid == null) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to take the server out of traffic.");
						jsonResult.put(JobConstants.RESCHEDULE_REASON, "Failed to take the server out of traffic");
						ctx.setResult(jsonResult);
						return false;
					}
					
					//poll jobid status until value is pending_out -> out_of_traffic for 30 mins
					long wait = System.currentTimeMillis();
					long maxwait = wait + (PaasContext.getIntProperty("zoom.job.delay", 1800) * 1000);
					boolean success = false;
					String status = null;
					while (wait <= maxwait) {
						status = pm.getZoomJobStatus(endpoint, jobid);
						if(StringUtils.equalsIgnoreCase(status, "OUT_OF_TRAFFIC")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the server is out of traffic.");
							success = true;
							break;
						} else {
							LOG.INFO(this, "Server status: " + status);
							Thread.sleep(60000);
							wait = System.currentTimeMillis();
						}
					}
					if (!success) {
						//PENDING_OUT - add email to zoom team later
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout waiting for server status change. Status: " + status);
						jsonResult.put(JobConstants.RESCHEDULE_REASON, "Timeout waiting for the server to go out of traffic");
						ctx.setResult(jsonResult);
						return false;
					}
				}
			}
			
			// CMS write SACHECK
			String ip = host.get("ip");
			if (StringUtils.equals("NORMAL", host.get("adminStatus"))) {
				StateUpdate.setAdminstatus(ip, "SACHECK", ctx.getJobStateData().getOwner(), "Host patching in progress");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to SACHECK for: " + ip);
				jsonResult.put(JobConstants.ADMINSTATUS, true);
				ctx.setResult(jsonResult);
			}
			// disable in LB
			if (StateServer.getInstance().hasLbMembers(ip)) {
				try {
					HashMap<String, HashMap<String, String>> lbMemMap = new HashMap<String, HashMap<String, String>>();
					StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
					
					Entity emem = stateApp.lbMemberInfo(ip);
					HashMap<String, String> ps;
					List<Entity> members = emem.getChildren("members");
					for (Entity member : members) {
						String service = member.get("label");
						Entity pools = stateApp.lbPool(service);
						List<Entity> epools = pools.getChildren("pools");
						for (Entity epool : epools) {
							String pool = epool.get("poolname");
							Entity lbs = stateApp.lbService(service,pool);
							String lb = lbs.get("fqdn");
							if (StateServer.getInstance().isLbaasLb(lb)) {
								LOG.INFO(this, "Encountered an LBaaS LB for VM: " + ip + ", LBMemberOf: " + service + ", LBPool: " + pool + ", LB: " + lb);
								continue;
							}
							if (lbMemMap.containsKey(lb)) {
								ps = lbMemMap.get(lb);
							} else {
								ps = new HashMap<String, String>();
							}
							ps.put(pool, service);
							lbMemMap.put(lb, ps);
						}
					}
					
					HashMap<String, String> dbLbRecord = new HashMap<String, String>();
					for (Map.Entry<String, HashMap<String,String>> lbEntry : lbMemMap.entrySet()) {
						String elb = lbEntry.getKey();
						HashMap<String, String> eps = lbEntry.getValue();
						HashMap<String, HashMap<String, String>> poolServices = LbmsManager.getInstance().getLBStatusV2(elb);
						StringBuffer pslist = new StringBuffer();
						for (Map.Entry<String, String> entry : eps.entrySet()) {
							String poolName = entry.getKey();
							String serviceName = entry.getValue();
							String enabled = poolServices.get(poolName).get(serviceName);
							pslist.append(poolName).append("/").append(serviceName).append("/").append(enabled).append("&");
						}
						String psliststr = pslist.toString().substring(0, pslist.toString().length() - 1);
						dbLbRecord.put(elb, psliststr);
					}
					LOG.INFO(this, "dbLbRecord map: " + dbLbRecord.toString());
					if (dbLbRecord.size() > 0) {
						PatchingDao.updateLbStatusForHosts(nodeid, dbLbRecord.toString());
					}
					
					//disable in LB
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
								boolean set = LbmsManager.getInstance().setLBStatusV2(lb, poolServiceMap, false);
								if (!set) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to disable VM: " + ip + " in LB: " + lb);
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Disabled VM: " + ip + "  in LB: " + lb);
									jsonResult.put(JobConstants.LBSTATUS, true);
									ctx.setResult(jsonResult);
								}
							}
							
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed retrieving LB info for VM: " + ip);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed retrieving LB info for VM: " + ip);
				}
			}
			
			//Disable traffic for r1 & paas VMs
			boolean viEligible = StateServer.getInstance().isViEligible(ip);
			if (viEligible) {
				boolean setTraffic = ProctorManager.getInstance().setPaasVmTraffic(target, "Disabled");
				if (setTraffic) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Disabled traffic on r1 VM");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to disable traffic on r1 VM");
				}
			}
			
			return true;
			
		} catch (Exception ex) {
			String status = "Failed to execute pre-patching actions: " + ex.getMessage();
			LOG.ERROR(this, ex, "Failed to execute pre-patching actions: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while executing pre-patching actions");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
}
