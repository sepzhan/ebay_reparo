package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import java.net.URLEncoder;
import java.util.List;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.cronjobs.PatchingSharkJob;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PrePatchingChecksTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PrePatchingChecksTask",
			"Host health checks");

	public String ctype = null;
	public PrePatchingChecksTask(String type) {
		ctype = type;
	}
	
	public static Entity describe() {
		return DescribeUtils.describeStage("PrePatchingChecksTask", Entity.PROCTOR_SERVICE,
				"Call Proctor to check if the host is healthy, query CMS to check the admin status and pool health.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String target = jsonInput.getString(JobConstants.TARGETS);
		String fault = FaultReport.FAULT.PROCTOR.toString();
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PRE_PATCH_CHECKS);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + target);
				return false;
			} else {
				if (PatchingContext.existsInDB(target) && !StringUtils.equalsIgnoreCase(PatchingContext.getJobId(target), ctx.getJobId().toString())) {
					PatchingSharkJob.updateNodeStatus(target, "inprogress", ctx.getJobId().toString());
				}
			}
			
			String ip = null;
			String adminStatus = null;
			String type = null;
			String app = null;
			String managedBy = null;
			
			/*String dc = getDataCenter(target);
			if (StringUtils.isNotBlank(dc)) {
				jsonResult.put(JobConstants.DATACENTER, dc);
				ctx.setResult(jsonResult);
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Could not find datacenter of the host.");
				return false;
			}*/
			
			Entity host = StateServer.getInstance().getHostInfo(target);
			if (host != null) {				
				ip = host.get("ipaddress");
				adminStatus = host.get("adminstatus");
				type = host.get("type");
				jsonResult.put(JobConstants.IP, ip);
				ctx.setResult(jsonResult);
			} else {
				PatchingSharkJob.updateNodeStatus(target, "failed", ctx.getJobId().toString());
				PatchingDao.disableNode(target, "failed");
				ctx.changeJobData(JobStatusEnum.ERROR, "Host not found in CMS.");
				return false;
			}
			
			//ping check
			boolean pingable = NetworkUtil.ping(target, 2);
			if (!pingable) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Host is not pingable.");
				return false;
			}
			
			//proctor health check
			PaasResponse r = new PaasResponse("hostHealth", target, null, null, null);
			boolean healthy = false;
			String tool = "Proctor";
			if (PaasContext.getBooleanProperty("salt.api.enable", false)) {
				tool = "Salt";
				fault = FaultReport.FAULT.SALT.toString();
				SaltManager salt = SaltManager.getInstance();
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.health.check"));
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
						Entity ent = salt.checkHealthStatus(r, target, sjid);
						if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else if (ent.contains("status")) {
							healthy = StringUtils.equals(ent.get("status"), "ok");
							break;
						} else if (r.getStatus().getStatusCode() == SaltManager.ERROR) {
							break;
						}
					} else {
						failed = true;
					}
					if(failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter<SaltManager.RETRIES && failed);
			} else {
				healthy = ProctorManager.getInstance().checkHVHealth(r, target);
			}
			if (!healthy) {
				//jsonResult.put(JobConstants.REASON, fault);
				String failureMsg = "Host health check through " + tool + " api failed for: " + target + " : " + r.getStatus().getMessage();
				LOG.ERROR(this, failureMsg);
				notifyCRE(target, ip, r.getStatus().getMessage());
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
				if ((r.getStatus().getStatusCode() == SaltManager.ERROR) && StringUtils.isNotBlank(r.getStatus().getMessage())) {
					jsonResult.put(JobConstants.RESCHEDULE_REASON, r.getStatus().getMessage());
				} else {
					jsonResult.put(JobConstants.RESCHEDULE_REASON, "Health check failed as salt agent is unresponsive.");
				}
				ctx.setResult(jsonResult);
				return false;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, tool + " api returned host is healthy.");
			}
			
			if (StringUtils.equals(ctype, "all")) {
				Entity appInfo = StateServer.getInstance().getHostAppInfo(target);
				if (appInfo != null) {
					app = appInfo.get("odbMoName");
					managedBy = appInfo.get("managedBy");
					jsonResult.put(JobConstants.MANAGED_BY, managedBy);
					ctx.setResult(jsonResult);
				}
				//pool health logic
				if (app != null) {
					List<String> fqdns = PatchingDao.getFqdnPerApp("cms/" + app, "inprogress");
					fqdns.add(target);
					Entity res = ProctorManager.getInstance().checkPaasAppHealthNew(app, fqdns);
					String status = res.get("status");
					if (StringUtils.equals(status, "healthy")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Pool: " + app + " is healthy.");
					} else {
						String tier = res.get("tier");
						String newDownPercent = res.get("newDownPercent");
						String newDownNodes = res.get("newDownNodes");
						String totalNodes = res.get("totalNodes");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Pool: " + app + " is not healthy, tier: " + tier
								+ ", " + newDownPercent + " of the pool will be down/disabled (" + newDownNodes
								+ " out of " + totalNodes
								+ "). View go/pafrules for more info.");
						String msg = app + ", tier: " + tier + ", " + newDownPercent
								+ " of the pool will be down/disabled (" + newDownNodes + " out of " + totalNodes
								+ "). ";
						jsonResult.put(JobConstants.RESCHEDULE_REASON, "Unhealthy application service: " + msg);
						ctx.setResult(jsonResult);
						return false;
					}
				}
				//record host details in DB
				PatchingDao.addHostDetails(PatchingDao.getNodeId(target), target, ip, type, adminStatus, String.valueOf(pingable), app, "inprogress");
			}

			return true;

		} catch (Exception xe) {
			String exMsg = "Exception checking health for host: " + target;
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, fault);
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}

	public void notifyCRE(String fqdn, String ip, String msg) throws Exception {
		String emailTo = PatchingDao.getJobOwner(fqdn);
		if (emailTo.indexOf("@") < 0) {
			emailTo = emailTo + PaasContext.getProperty("ctx.mail.signature");
		}
		String bcc = PaasContext.getProperty("ctx.mail.patch.notify.to");
		String subject = "Host unhealthy: " + fqdn;
		String description = "The following host is overdue for patching, but is found unhealthy. "
				+ "This needs to be fixed to proceed with patching.";
		EmailNotify.notifyC3HVPatchingStatus(fqdn, ip, emailTo, bcc, subject, description, msg);
	}
	
	public String getDataCenter(String fqdn) {
		String dc = null;
		try {
			if (fqdn.endsWith("ebay.com")) {
				dc = fqdn.substring(fqdn.indexOf(".stratus")+9, fqdn.indexOf(".ebay.com"));
			} else if (fqdn.endsWith("ebayc3.net")) {
				String az = fqdn.substring(fqdn.indexOf(".")+1, fqdn.indexOf(".ebayc3.net"));
				dc = az.substring(0, 3);
			} else if (fqdn.endsWith("dev.ebayc3.com")) {
				String az = fqdn.substring(fqdn.indexOf(".")+1, fqdn.indexOf(".dev.ebayc3.com"));
				dc = az.substring(0, 3);
			} else if (fqdn.endsWith("eaz.ebayc3.com")) {
				String az = fqdn.substring(fqdn.indexOf(".")+1, fqdn.indexOf(".eaz.ebayc3.com"));
				dc = az.substring(0, 3);
			} else if (fqdn.endsWith("ext.ebayc3.com")) {
				String az = fqdn.substring(fqdn.indexOf(".")+1, fqdn.indexOf(".ext.ebayc3.com"));
				dc = az.substring(0, 3);
			}
			if (!PaasContext.getListProperty("dc.list").contains(dc)) {
				LOG.INFO(this, "Invalid DC: " + dc + " found for host: " + fqdn);
				return null;
			}
		} catch (Exception e) {
			LOG.INFO(this, e, "failed to retrieve DC of host: " + fqdn);
		}
		return dc;
	}
}
