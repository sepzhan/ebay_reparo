package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;

import net.sf.json.JSONObject;

/**
 * This task is to validate the result of multiple Reparo jobs
 * 
 * @author mialiu
 *
 */
public class ValidateReparoJobsTask {
    public static final String TASK_NAME = ValidateReparoJobsTask.class.getName();
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager." + TASK_NAME, TASK_NAME.toUpperCase());

    public static Entity describe() {
        return DescribeUtils.describeStage(TASK_NAME,
            Entity.JOB_SERVICE,
                "Call Reparo Job Manager to verify that the jobs completed successfully.");
    }

    public List<ExecutionStatus> execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();

        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            jsonResult.put(JobConstants.STAGE, ValidateReparoJobsTask.class.getName());

            String jobType = "";
            if (jsonResult.containsKey(JobConstants.JOB_TYPE)) {
                jobType = jsonResult.getString(JobConstants.JOB_TYPE);
            }

            JobStateData jobStateData = ctx.getJobStateData();
            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            
            List<ExecutionStatus> ret = new ArrayList<ExecutionStatus>();
            for(TaskStatusData task : tasks) {
                JSONObject taskResult = (JSONObject) task.getResult();

                if(!taskResult.containsKey(JobConstants.CHILD_JOB_ID)) {
                	ret.add(ExecutionStatus.UNKNOWN);
                	continue;
                }
                final String jobId = taskResult.getString(JobConstants.CHILD_JOB_ID);
                if (StringUtils.isBlank(jobId)) {
                    taskResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    task.setResult(taskResult);
                    task.updateStatus(JobStatusEnum.ERROR, "No Reparo job ID found: " + jobId);
                    ret.add(ExecutionStatus.UNKNOWN);
                    continue;
                }

                try {
                    if (!Validator.isReparoJob(jobId)) {
                        taskResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setResult(taskResult);
                        task.updateStatus(JobStatusEnum.ERROR, "Not a valid JOB ID: " + jobId);
                        ret.add(ExecutionStatus.UNKNOWN);
                        continue;
                    }

                    JobStatus jobStatus = JobsManager.getInstance().details(jobId, SchedulerManager.StatusDetailLevel.ALL, 0, 0);
                    if (jobStatus == null) {
                        taskResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setResult(taskResult);
                        task.updateStatus(JobStatusEnum.ERROR, "Not a valid JOB ID: " + jobId);
                        ret.add(ExecutionStatus.UNKNOWN);
                        continue;
                    }
                    
                    ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
                    JobStatusEnum taskStatus = task.getExecutionStatus();
                    if(JobStatusEnum.COMPLETED != taskStatus && JobStatusEnum.CANCELLED != taskStatus && JobStatusEnum.ERROR != taskStatus) {
                    	if(ExecutionStatus.COMPLETED == executionStatus){
                            task.updateStatus(JobStatusEnum.EXECUTING,
                                        "Successfully finish Reparo Job:" + jobId + " Result: " + jobStatus.getResult());                                                       
                        }
                        else if(ExecutionStatus.CANCELLED == executionStatus) {
                            task.updateStatus(JobStatusEnum.CANCELLED,
                                        "Cancelled Reparo Job:" + jobId + " Result: " + jobStatus.getResult());
                        }
                        else if(ExecutionStatus.FAILED == executionStatus) {
                            task.updateStatus(JobStatusEnum.ERROR,
                                        "Reparo Job failed:" + jobId + " Result: " + jobStatus.getResult());
                        }
                    }
                    taskResult.put(JobConstants.CHILD_JOB_JSON_RESULT, jobStatus.getResult());
                    
                    JSONObject resultObj = JSONObject.fromObject(jobStatus.getResult());
                    taskResult.put(JobConstants.HEALTHSTATUS, resultObj.get(JobConstants.HEALTHSTATUS));
                    
                    task.setResult(taskResult);
                    ret.add(executionStatus);
                } catch (Exception xe) {
                    String validateJobMsg = jobType + " Job validation failed with Exception:"+ xe.getMessage();
                    LOG.ERROR(this, validateJobMsg + ":" + jobId);
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, xe, 
                            jobType + " Job validation exception occured on job:" + jobId);
                    ret.add(ExecutionStatus.UNKNOWN);
                }
            }
            
            return ret;
        } finally {
            rt.stop();
        }
    }
    /**
     * Used to check the result of running result of ValidateReparoJobsTask
     * 
     * @param statuses the output of ValidateReparoJobsTask.execute()
     * @return true if finished
     */
    public static boolean isFinished(List<ExecutionStatus> statuses) {
        if(statuses == null) {
            return true;//for safety: if no status to check we consider it finished to avoid forever running
        }
        
        for(ExecutionStatus status : statuses) {
            if(ExecutionStatus.UNKNOWN != status && ExecutionStatus.CANCELLED != status && ExecutionStatus.FAILED != status && ExecutionStatus.COMPLETED != status) {
                return false; 
            }
        }
        
        return true;
    }
}
