package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;

import net.sf.json.JSONObject;

/**
 * This task is to validate the result of a BurnInJob
 * 
 * @author xiwhuang
 *
 */
public class ValidateReparoJobTask {
	public static final String TASK_NAME = ValidateReparoJobTask.class.getName();
    private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, TASK_NAME.toUpperCase());

    public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME,
            Entity.JOB_SERVICE,
				"Call Reparo Job Manager to verify that the job completed successfully.");
    }

	/**
	 * Task inputs: jsonResult()[JobConstants.JOBID)
	 * 
	 * @param ctx
	 * @return ERROR
	 * @throws Exception
	 */
    public ExecutionStatus execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        
        try {
            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            
			jsonResult.put(JobConstants.STAGE, ValidateReparoJobTask.class.getName());

			String jobType = "";
			if (jsonResult.containsKey(JobConstants.JOB_TYPE)) {
				jobType = jsonResult.getString(JobConstants.JOB_TYPE);
			}

            try {
            	final String jobid = jsonResult.getString(JobConstants.CHILD_JOB_ID);
                if (StringUtils.isBlank(jobid)) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
    				ctx.changeJobData(JobStatusEnum.EXECUTING, "No Reparo job ID found: " + jobid);
                    return ExecutionStatus.UNKNOWN;
                }

				if (!Validator.isReparoJob(jobid)) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Not a valid JOB ID: " + jobid);
					return ExecutionStatus.UNKNOWN;
                }

				JobStatus jobstatus = JobsManager.getInstance().details(jobid, SchedulerManager.StatusDetailLevel.ALL, 0, 0);
				if (jobstatus == null) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Not a valid JOB ID: " + jobid);
					return ExecutionStatus.UNKNOWN;
				}
				ExecutionStatus executionStatus = jobstatus.getExecutionStatus();
				
				boolean jobcompleted = (ExecutionStatus.COMPLETED.equals(executionStatus) || 
						ExecutionStatus.CANCELLED.equals(executionStatus) || 
						ExecutionStatus.FAILED.equals(executionStatus));
				
				
				if(jobcompleted){
					jsonResult.put(JobConstants.CHILD_JOB_JSON_RESULT, jobstatus.getResult());
					 ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Finished Reparo job " + jobid + " Result: " + jobstatus.getResult());
				}

				ctx.setResult(jsonResult);
               
				return executionStatus;

            } catch (Exception xe) {
                String validateJobMsg = jobType + " Job validation failed with Exception:"+ xe.getMessage();
				LOG.ERROR(this, validateJobMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, jobType + " validation exception occured");
                return ExecutionStatus.UNKNOWN;
            }
            

        } finally {
            rt.stop();
        }
    }
}