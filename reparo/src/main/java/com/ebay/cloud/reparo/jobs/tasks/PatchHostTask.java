package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class PatchHostTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.PatchHostTask", "Proctor HOST_PATCH");

    public static Entity describe() {
        return DescribeUtils.describeStage("PatchHostTask",
            Entity.PROCTOR_SERVICE, "Call Proctor to pacth host.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        String fault = FaultReport.FAULT.PROCTOR.toString();
        String strOpt = null;
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HOST_PATCH);
            ctx.setResult(jsonResult);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            PaasResponse r = new PaasResponse("hostPatch", target, null, null, null);
            String jobid = null;
            String tool = "Proctor";
			if (PaasContext.getBooleanProperty("salt.api.enable", false)) {
				tool = "Salt";
				fault = FaultReport.FAULT.SALT.toString();
				SaltManager salt = SaltManager.getInstance();
				String options = jsonInput.getString(JobConstants.PATCH_OPTIONS);
				if (options.contains("rollback")) {
					strOpt = "rollback";
				} else if (options.contains("live-patch")) {
					strOpt = "live-patch";
				}
				String cmd = PaasContext.getProperty("salt.cmd.patch") + " " + options + " json";
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(target, cmd);
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.patch.delay", 5) * 1000);
						jobid = salt.getPatchingJob(r, target, sjid);
						if(jobid == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else {
							break;
						}
					} else {
						failed = true;
					}
					if(failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Patch attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter<SaltManager.RETRIES && failed);
			} else {
				jobid = ProctorManager.getInstance().HVPatch(r, target);
			}

            if (jobid == null) {
            	String msg = r.getStatus().getMessage();
                String failureMsg = "Failure starting patching through "+ tool + " api for host: "+ target + " : " + msg;
                if (StringUtils.isNotBlank(msg)) {
                	jsonResult.put(JobConstants.SALT_FAIL_REASON, "Reason: " + msg);
                }
                jsonResult.put(JobConstants.REASON, fault);
                ctx.setResult(jsonResult);
                LOG.ERROR(this, failureMsg);
                ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
                return false;
            } else {
                ctx.changeJobData(JobStatusEnum.EXECUTING, tool + " patching" + (StringUtils.isBlank(strOpt) ? "" : "[" + strOpt + "]") + " api returned job id: " + jobid);
                jsonResult.put(JobConstants.PATCH_JOBID, jobid);
                ctx.setResult(jsonResult);
            }
            return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception starting patching for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, fault);
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
    
}
