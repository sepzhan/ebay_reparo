package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLEncoder;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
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

public class ValidateHostRebootTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ValidateHostRebootTask", "Proctor HOST_REBOOT_STATUS");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidateHostRebootTask", Entity.PROCTOR_SERVICE, "Call Proctor to check host reboot and health status.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HOST_REBOOT_STATUS);
		ctx.setResult(jsonResult);

		String target = jsonInput.getString(JobConstants.TARGETS);
		//String dc = jsonResult.getString(JobConstants.DATACENTER);
		String fault = FaultReport.FAULT.PROCTOR.toString();
		try {
			rt.start();

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + target);
				return false;
			}
			
			Thread.sleep(PaasContext.getIntProperty("proctor.host.reboot.delay", 30) * 1000);
			boolean isAlive = NetworkUtil.ping(target, 1);
			
			long pwait = System.currentTimeMillis();
			//increasing wait time to 10 minutes as BMs take more time than VMs
			long pmaxwait = pwait + (PaasContext.getIntProperty("proctor.host.ping.timeout", 600) * 1000);
			if(!isAlive) {
				while (pwait <= pmaxwait) {
					boolean ping = NetworkUtil.ping(target, 1);
					if(!ping) {
						Thread.sleep(5000);
						pwait = System.currentTimeMillis();
					} else {
						LOG.INFO(this, target + " took >30 seconds to come up post-reboot");
						isAlive = true;
						break;
					}
				}
			}
			
			long wait = System.currentTimeMillis();
			long maxwait = wait + (PaasContext.getIntProperty("proctor.host.reboot.timeout", 120) * 1000);
			boolean healthy = false;
			
			if(isAlive) {
				
				while (wait <= maxwait) {
					PaasResponse r = new PaasResponse("hostHealthPostReboot", target, null, null, null);
					boolean healthCheck = false;
					if (PaasContext.getBooleanProperty("salt.api.enable", false)) {
						fault = FaultReport.FAULT.SALT.toString();
						SaltManager salt = SaltManager.getInstance();
						int counter = 0;
						boolean failed = false;
						do {
							if (counter > 0) {
								Thread.sleep(SaltManager.RETRY_SEC * 1000);
							}
							counter++;
							String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.vm.reboot.status"));
							if (sjid != null) {
								Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
								Entity ent = salt.checkHealthStatus(r, target, sjid);
								if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
									failed = true;
								} else if (ent.contains("status") && ent.contains("rebooted")) {
									healthCheck = StringUtils.equals(ent.get("status"), "ok") && StringUtils.equals(ent.get("rebooted"), "true");
									break;
								}
							} else {
								failed = true;
							}
							if(failed) {
								LOG.INFO(this, "Post-reboot health check attempt: " + counter + ". No response received from salt job: " + sjid);
							}
						} while (counter<SaltManager.RETRIES && failed);
					} else {
						healthCheck = ProctorManager.getInstance().checkHVHealth(r, target);
					}
					if (!healthCheck) {
						Thread.sleep(5000);
						wait = System.currentTimeMillis();
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot is successful, host is pingable and salt health check succeeded");
						healthy = true;
						break;
					}
				}
			}
			
			Entity host = PatchingDao.getHostInfo(target);
			String ip = host.get("ip");
			
			if(!healthy) {
				if(!isAlive) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Host went down, but is not pingable after 60s wait");
				} else {
					boolean ping = NetworkUtil.ping(target, 1);
					if (ping) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Post-reboot health check failed, but the host is pingable.");
						return true;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Post-reboot health check failed");
					}
				}
				addFailedHost(host.get("nodeid"), target, ip, "Host is not pingable");
				return false;
			} else {
				// ----Validate Internals----
				boolean viEligible = StateServer.getInstance().isViEligible(ip);
				if (viEligible) {
					Thread.sleep(PaasContext.getIntProperty("paas.vi.check.delay", 90) * 1000);
					long viwait = System.currentTimeMillis();
					long vimaxwait = viwait + (PaasContext.getIntProperty("vi.check.timeout", 300) * 1000);
					boolean viPassed = false;
					while (viwait <= vimaxwait) {
						viPassed = ProctorManager.getInstance().checkPaasVmValiateInternals(target);
						if (viPassed) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Validate Internals check succeeded");
							break;
						} else {
							LOG.INFO(this, "Validate Internals check failed for: " + target);
							Thread.sleep(60000);
							viwait = System.currentTimeMillis();
						}
					}
					if (!viPassed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Validate Internals check failed");
						addFailedHost(host.get("nodeid"), target, ip, "Validate Internals check failed");
						return false;
					}
				}
			}
			return true;

		} catch (Exception xe) {
			String exMsg = "Exception checking reboot status for host: " + target;
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, fault);
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private static void addFailedHost(String nodeid, String target, String ip, String msg) throws Exception {
		//write failed host to failures table
		if (PatchingContext.existsInDB(target)) {
			ValidateVMPingTask.recordVmFailure(nodeid, target, "GenericHost", null, null, msg);
		}
		//removing CLDINFRA ticket creation for host reboot failure
		//createPafJira(target, ip, ctx);
		//send email to CRE-PAF team
		notifyCRE(target, ip, msg);
	}
    
	public static void notifyCRE(String host, String ip, String msg) throws Exception {
		String emailTo = PatchingDao.getJobOwner(host);
		String cc = PaasContext.getProperty("ctx.mail.patch.notify.to");
		String subject = "Unpingable host post patching";
		String emsg = " is found unpingable after patching.";
		if (StringUtils.equalsIgnoreCase(msg, "Validate Internals check failed")) {
			emsg = " is pingable but Validate Internals check failed.";
		}
		String description = "The host: " + host + emsg;
		String title = "Unpingable VM Notification";
		EmailNotify.notifyUnpingableVM(ip, emailTo, cc, subject, description, title);
	}
    
	public static void createPafJira(String host, String ip, JobContext ctx) throws Exception {
		String ticketId = "";
		try {
			String title = "Host: " + host + ", is found unpingable after patching";
			StringBuilder desc = new StringBuilder();
			desc.append("As part of PatchingJob, host that failed to start: " + ip).append("\n");
			desc.append("Reparo job: ");
			desc.append("https://reparo.stratus.ebay.com/reparo/jobs/details/");
			desc.append(URLEncoder.encode(ctx.getJobId().toString(), "UTF-8"));
			desc.append("\n");
			desc.append("Host Fqdn: " + host).append("\n");
			desc.append("Please fix the host and the patching shark will automatically enable the pool members(if any) in LB when they come back up.").append("\n");
			String description = desc.toString();

			JiraClient jclient = JiraClient.getJiraClient();
			ticketId = jclient.createPafOpsTicket(JiraClient.TYPES.CLDINFRA, title, description, ctx.getJobStateData().getOwner());
		} catch (Exception e) {
			LOG.ERROR(ValidateVMPingTask.class, e, "Exception occured while creating ticket for host failure, HV: " + host);
		}
		if (!StringUtils.isBlank(ticketId)) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Created " + ticketId + " to fix the unpingable host");
		}
	}
}
