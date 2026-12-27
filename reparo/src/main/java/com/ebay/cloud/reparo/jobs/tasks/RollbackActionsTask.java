package com.ebay.cloud.reparo.jobs.tasks;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

public class RollbackActionsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.RollbackActions",
			"Release locked PaaS pool, move host to NORMAL and enable in LB as HV patching job finished.");

	public static Entity describe() {
		return DescribeUtils.describeStage("RollbackActionsTask", Entity.PAAS_SERVICE,
				"Release locked PaaS pool, move host to NORMAL and enable in LB as HV patching job finished.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_ROLLBACK_ACTIONS);
			ctx.setResult(jsonResult);
			String target = jsonInput.getString(JobConstants.TARGETS);
			Entity host = PatchingDao.getHostInfo(target);
			String app = host.get("app");
			String nodeid = host.get("nodeid");
			String ip = host.get("ip");
			
			//Enable traffic for r1 & paas VM
			boolean viEligible = StateServer.getInstance().isViEligible(ip);
			if (viEligible) {
				boolean setTraffic = ProctorManager.getInstance().setPaasVmTraffic(target, "Enabled");
				if (setTraffic) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Enabled traffic on r1 VM");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to enable traffic on r1 VM");
				}
			}
			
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
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to enable VM: " + ip + " in LB: " + lb);
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Enabled VM: " + ip + "  in LB: " + lb);
							}
						}
						
					}
				}
			}

			// CMS write to NORMAL
			if (jsonResult.containsKey(JobConstants.ADMINSTATUS) && jsonResult.getBoolean(JobConstants.ADMINSTATUS)) {
				StateUpdate.setAdminstatus(ip, "NORMAL", ctx.getJobStateData().getOwner(), "Host patching completed");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Changed admin status in CMS to NORMAL for: " + ip);
			}
			
			//-------zStore host-in
			if (jsonResult.containsKey(JobConstants.RESERVED_RESOURCE)) {
				String rr = jsonResult.getString(JobConstants.RESERVED_RESOURCE);
				if (StringUtils.equalsIgnoreCase(rr, "RR-Zoom")) {
					
					String endpoint = jsonResult.getString(JobConstants.ENDPOINT);					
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
						Entity ze = pm.callZoomBackInTraffic(endpoint, target, cr + " - Patching completed", jobowner);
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
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to put server back in production.");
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
						return false;
					}
				}
			}

			// RELEASE LOCK
			if (jsonResult.containsKey(JobConstants.LOCK)) {
				String lockId = jsonResult.getString(JobConstants.LOCK);
				String env = app.split(":")[1];
				int count = PatchingDao.LockedCount(env + "/" + app, lockId, "locked") +
						PatchingDao.LockedCountFromHosts(app, lockId, "locked");
				if (count == 1) {
					PaasResponse r = new PaasResponse("releasePoolLock", app, null, null, null);
					if (!PaasManager.getInstance().releasePoolLock(r, env, app, lockId)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to release the lock on pool: " + app);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Released the lock on pool: " + app);
						PatchingDao.updateAppLock(nodeid, lockId, "released");
					}
				} else if (count > 1) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipping the lock release, as other patching job on a VM from the "
							+ "same pool is still running: " + app);
					PatchingDao.updateAppLock(nodeid, lockId, "release_skipped");
				}
			}
			return true;
			
		} catch (Exception ex) {
			String status = "Rollback actions failed";
			LOG.ERROR(this, ex, status);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
}
