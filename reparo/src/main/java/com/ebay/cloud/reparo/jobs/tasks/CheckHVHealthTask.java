package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CheckHVHealthTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CheckHVHealthTask", "Proctor C3_HV_CHECK");

    public static Entity describe() {
        return DescribeUtils.describeStage("CheckHVHealthTask",
            Entity.PROCTOR_SERVICE,
            "Call Proctor to check if C3 HV is healthy.");
    }

    public boolean execute(JobContext ctx) throws Exception {
		if (ctx != null) {
			ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
			return false;
		}
		RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
        String fault = FaultReport.FAULT.PROCTOR.toString();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CHECK_HV_HEALTH);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            PaasResponse r = null;
			boolean healthy = false;
			String tool = "Proctor";
			if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
				tool = "Salt";
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Checking HV health through " + tool +  " api.");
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
						r = new PaasResponse("hvHealth", target, null, null, null);
						Entity ent = salt.checkHealthStatus(r, target, sjid);
						if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else if (ent.contains("status")) {
							healthy = StringUtils.equals(ent.get("status"), "ok");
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
				r = new PaasResponse("hvHealth", target, null, null, null);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Checking HV health through " + tool +  " api.");
				healthy = ProctorManager.getInstance().checkHVHealth(r, target);
			}
			if (!healthy) {
				String failureMsg = "HV health check through " + tool + " api failed for: " + target + " : "
						+ r.getStatus().getMessage();
				jsonResult.put(JobConstants.REASON, fault);
				ctx.setResult(jsonResult);
				LOG.ERROR(this, failureMsg);
				notifyCRE(target, ip, r.getStatus().getMessage());
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
				jsonResult.put(JobConstants.RESCHEDULE_REASON, "Health check failed");
                ctx.setResult(jsonResult);
				return false;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, tool + " api returned HV is healthy.");
			}
            return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception checking HV health for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
    public void notifyCRE(String hvfqdn, String hvip, String msg) throws Exception {
    	String emailTo = PaasContext.getProperty("ctx.mail.patch.notify.to");
    	String bcc = PaasContext.getProperty("ctx.mail.patch.notify.cc");
    	String subject = "HV unhealthy: " + hvfqdn;
    	String description = "The following C3 Hypervisor is overdue for patching, but is found unhealthy. " +
    			"This needs to be fixed to proceed with patching.";
    	EmailNotify.notifyC3HVPatchingStatus(hvfqdn, hvip, emailTo, bcc, subject, description, msg);
    }
}
