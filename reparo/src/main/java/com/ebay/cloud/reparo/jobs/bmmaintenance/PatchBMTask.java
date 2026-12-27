package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class PatchBMTask {

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PatchBMTask", "BM_PATCH");

    public static Entity describe() {
        return DescribeUtils.describeStage("PatchBMTask", Entity.SALT_SERVICE, "Call Salt to pacth BM.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.NODE_SERVER);
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HV_PATCH);
            ctx.setResult(jsonResult);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for "+target);
                return false;
            }
            
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
            PaasResponse r = null;
            String jobid = null;
            SaltManager salt = SaltManager.getInstance();
            String options = PaasContext.getProperty("salt.cmd.patch.default.option");
			String cmd = PaasContext.getProperty("salt.cmd.maf.patch") + " " + options + " json";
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
					r = new PaasResponse("bmPatch", target, null, null, null);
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
            
			if (jobid == null) {
                String failureMsg = "Failure starting patching through salt api for host: "+ target + " : " + 
                		((r != null) ? r.getStatus().getMessage() : null);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
                ctx.setResult(jsonResult);
                LOG.ERROR(this, failureMsg);
                ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
                return false;
            } else {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt patching api returned job id: " + jobid);
                jsonResult.put(JobConstants.PATCH_JOBID, jobid);
                ctx.setResult(jsonResult);
            }
            return true;
                
                 
        } catch (Exception xe) {
            String exMsg = "Exception starting patching for host: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }

}
