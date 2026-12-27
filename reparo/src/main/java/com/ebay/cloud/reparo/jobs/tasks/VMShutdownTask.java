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

public class VMShutdownTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.VMShutdownTask", "Proctor VM_SHUTDOWN");

    public static Entity describe() {
        return DescribeUtils.describeStage("VMShutdownTask",
            Entity.PROCTOR_SERVICE, "Call Proctor/Salt to shutdown VMs on a HV.");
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
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VM_SHUTDOWN);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
			if (jsonResult.containsKey(JobConstants.PING_MAP)) {
				PaasResponse r = null;
				boolean success = false;
				String tool = "Proctor";
				if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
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
						String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.vm.shutdown"));
						if (sjid != null) {
							Thread.sleep(PaasContext.getIntProperty("salt.vm.shutdown.delay", 15) * 1000);
							r = new PaasResponse("vmShutdown", target, null, null, null);
							success = salt.checkVMShutdownStatus(r, target, sjid);
							if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
								failed = true;
							} else {
								break;
							}
						} else {
							failed = true;
						}
						if (failed) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "VM shutdown attempt: " + counter + ". No response received from salt job: " + sjid);
						}
					} while (counter < SaltManager.VM_SHUTDOWN_RETRIES && failed);
				} else {
					r = new PaasResponse("vmShutdown", target, null, null, null);
					success = ProctorManager.getInstance().VMShutdown(r, target, "all");
				}
				if (!success) {
					String failureMsg = "Failure submitting VM shutdown through " + tool + " api on HV: " + target + " : "
							+ r.getStatus().getMessage();
					jsonResult.put(JobConstants.REASON, fault);
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					// send email to CRE-PAF team
					notifyCRE(target, ip, r.getStatus().getMessage());
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Shutting down all VMs on HV gracefully through " + tool + " api.");
				}
			}
            return true;
            
        } catch (Exception xe) {
            String exMsg = "Exception submitting VM shutdown on HV: " + target;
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
    	String subject = "Failure submitting VM shutdown job for HV: " + hvfqdn;
    	String description = "Failed to submit VM shutdown.";
    	EmailNotify.notifyC3HVPatchingStatus(hvfqdn, hvip, emailTo, bcc, subject, description, msg);
    }
}
