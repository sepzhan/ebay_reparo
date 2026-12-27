package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.Date;
import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class MafValidatePhantomActionHVTask {
    
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.ValidatePhantomActionHVTask", "VALIDATE_PHANTOM_JOB");
	
	public static Entity describe() {
        return DescribeUtils.describeStage("ValidatePhantomActionHVTask", 
            Entity.PHANTOM_SERVICE, "Call Phantom to verify that the Phantom job completed successfully.");
    }

	public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PHANTOM_JOB);
		ctx.setResult(jsonResult);
		
		long activateTime = 0;
		long timeout=0;
		final String jobid = jsonResult.getString(JobConstants.PHANTOM_JOBID);
        
		try {
			rt.start();
			if (jsonResult.containsKey(JobConstants.ACTIVATE_TIME)) {
				activateTime = jsonResult.getLong(JobConstants.ACTIVATE_TIME);
			}
			if (jsonResult.containsKey(JobConstants.VALIDATE_PHANTOM_JOB_TIME)) {
				timeout = jsonResult.getLong(JobConstants.VALIDATE_PHANTOM_JOB_TIME);
			}

			if (((new Date()).getTime() / 1000) > (activateTime + timeout)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout waiting for phantom job to complete.");
				return JobConstants.TASKSTATUS.TIMEOUT;
			}
			
			if (StringUtils.isBlank(jobid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "No Phantom job ID found");
                return JobConstants.TASKSTATUS.ERROR;
            }
            PaasResponse r = new PaasResponse("jobResponse", null, null, null, null);
            boolean jobcompleted = false;
            boolean jobStatus = false;
            if(Validator.isReparoJob(jobid)) {
                jobStatus = JobsManager.getInstance().getReparoJobStatus(r, jobid);
            } else {
                jobStatus = PhantomManager.getInstance().getJobStatus(r, jobid, true, jsonResult);
            }
            if (!jobStatus) {
                String jobErrorMsg = "Phantom job failed. " + r.getStatus().getMessage();
                LOG.ERROR(this, jobErrorMsg); 
                FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
                jsonResult.put(JobConstants.REASON, fault.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, jobErrorMsg);
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.ERROR;
			} else {
				if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
					String jobErrorMsg = r.getStatus().getMessage();
					LOG.ERROR(this, jobErrorMsg);
					FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
					jsonResult.put(JobConstants.REASON, fault.toString());
					ctx.changeJobData(JobStatusEnum.EXECUTING, jobErrorMsg);
					ctx.setResult(jsonResult);
					return JobConstants.TASKSTATUS.ERROR;
				} else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, r.getStatus().getMessage());
					jobcompleted = true;
				}
			}
            if (jobcompleted) {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.COMPLETED; 
            } else {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.IN_FLIGHT;
            }
		} catch (Exception ex) {
            String status = "Phantom job failed with exception: " + ex.getMessage();
            LOG.ERROR(this, ex, status);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PHANTOM.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, status);
            return JobConstants.TASKSTATUS.ERROR;
        } finally {
            rt.stop();
        }
	}
}
