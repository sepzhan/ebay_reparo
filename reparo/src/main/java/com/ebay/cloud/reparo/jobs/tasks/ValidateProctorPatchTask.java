package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateProctorPatchTask {

	public String type = null;
	public ValidateProctorPatchTask(String hostType){
		type = hostType;
	}

    private static final RollingTimer Task = RollingTimer.getTimer(
        "ValidateProctorPatchTask", "Proctor HV_PATCH_STATUS");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateProctorPatchTask",
            Entity.PROCTOR_SERVICE, "Call Proctor/Salt to check host patching status.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        long activateTime = 0;
        jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HOST_PATCH_STATUS);
        ctx.setResult(jsonResult);
        long timeout= PaasContext.getIntProperty("nova.hv.patch.timeout", 900);
        String target = jsonInput.getString(JobConstants.TARGETS);
        String fault = FaultReport.FAULT.PROCTOR.toString();
        String strOpt = null;
        
        try {
            rt.start();
            if (jsonResult.containsKey(JobConstants.ACTIVATE_TIME)) {
				activateTime = jsonResult.getLong(JobConstants.ACTIVATE_TIME);
			}

			if (((new Date()).getTime() / 1000) > (activateTime + timeout)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for patching to finish.");
				LOG.ERROR(this, " Job timed out: " + ctx.getJobId());
				jsonResult.put(JobConstants.SALT_FAIL_REASON, "Reason: " + "Timeout Waiting for patching to finish.");
				ctx.setResult(jsonResult);
				return JobConstants.TASKSTATUS.TIMEOUT;
			}
            String jobid = jsonResult.getString(JobConstants.PATCH_JOBID);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return JobConstants.TASKSTATUS.ERROR;
            }
            
			PaasResponse r = null;
			boolean succeed = false;
			String tool = "Proctor";
			if ((StringUtils.equals(type, "GenericHost") && PaasContext.getBooleanProperty("salt.api.enable", false)) ||
					PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
				long sleepint = (SaltManager.RETRY_SEC + 10) * 1000;
				if (StringUtils.equals(type, "GenericHost")) {
					String options = jsonInput.getString(JobConstants.PATCH_OPTIONS);
					if (options.contains("rollback")) {
						strOpt = "rollback";
					} else if (options.contains("live-patch")) {
						strOpt = "live-patch";
					} else if (options.contains("distro-upgrade")) {
						strOpt = "distro-upgrade";
						sleepint = SaltManager.DISTRO_RETRY_SEC * 1000;
					}
				}
				tool = "Salt";
				fault = FaultReport.FAULT.SALT.toString();
				SaltManager salt = SaltManager.getInstance();
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(sleepint);
					}
					counter++;
					String cmd = PaasContext.getProperty("salt.cmd.patch.status") + " " + jobid + " json";
					String sjid = salt.getJobId(target, cmd);
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.patch.status.delay", 5) * 1000);
						r = new PaasResponse("hvPatchStatus", target, null, null, null);
						succeed = salt.checkHostPatchStatus(r, target, sjid);
						if(r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else {
							break;
						}
					} else {
						failed = true;
					}
					if(failed) {
						LOG.INFO(this, "Poll patching status attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter<SaltManager.VALIDATE_PATCH_RETRIES && failed);
			} else {
				r = new PaasResponse("hvPatchStatus", target, null, null, null);
				succeed = ProctorManager.getInstance().HVPatchStatus(r, target, jobid);
			}
			if (!succeed && (r.getStatus().getStatusCode() == ProctorManager.ERROR || r.getStatus().getStatusCode() == SaltManager.NORESPONSE)) {
				String msg = r.getStatus().getMessage();
				String failureMsg = "Patching through " + tool + " api failed for host: " + target + ". " + msg;
				if (StringUtils.isNotBlank(msg)) {
					jsonResult.put(JobConstants.SALT_FAIL_REASON, "Reason: " + msg);
				}
				jsonResult.put(JobConstants.REASON, fault);
				ctx.setResult(jsonResult);
				LOG.ERROR(this, failureMsg);
				ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
			} else {
				if (r.getStatus().getStatusCode() == ProctorManager.OK) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Patching" + (StringUtils.isBlank(strOpt) ? "" : "[" + strOpt + "]") + " job completed.");
					return JobConstants.TASKSTATUS.COMPLETED;
				} else if (r.getStatus().getStatusCode() == ProctorManager.INPROGRESS) {
					return JobConstants.TASKSTATUS.IN_FLIGHT;
				}
			}
			return JobConstants.TASKSTATUS.ERROR;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception checking patching status for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return JobConstants.TASKSTATUS.ERROR;
        } finally {
            rt.stop();
        }
    }
    
    public void notifyCRE(String hvfqdn, String hvip, String msg) throws Exception {
    	String emailTo = "knikolov@ebay.com";
    	String cc = "svenumbaka@ebay.com";
    	String subject = "HV patching failed: " + hvfqdn;
    	String description = "Patching job failed for the following C3 Hypervisor.";
    	EmailNotify.notifyC3HVPatchingStatus(hvfqdn, hvip, emailTo, cc, subject, description, msg);
    }
}
