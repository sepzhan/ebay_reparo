package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.StrategyUtil;


public class ValidateGroupIAASTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateGroupIAASTask", "VALIDATE_GROUP_IAAS_TASK");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateGroupIAASTask",
            Entity.JOB_SERVICE,
            "Call IAAS to verify that the IAAS job completed successfully. If there any faults, they are reported.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_IAAS_JOB_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_IAAS_JOB_TIME);
            }
            
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_GROUP_IAAS_JOB);
            jsonResult.put(JobConstants.VALIDATE_JOB_TIME, (new Date()).getTime() / 1000);
            
            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
            //final JSONObject jsonStrategy = (JSONObject) jsonResult.get(StrategyUtil.UPDATE_STRATEGY);
            //final String groupId = jsonStrategy.getString(StrategyUtil.PATCH_GROUP);
            try {
                PaasResponse r = new PaasResponse("validateGroupIAAS", null, null, null, null);
                List<String> targetList = JobUtil.buildTargetIds(jobStateData);            
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    JSONObject taskResult = (JSONObject) task.getResult();
                    try {                      
                        validateIAASJob(taskResult.getString(JobConstants.JOBID), task, ctx, r, taskResult, "ValidateIAASJob");
                    } catch(Exception ex) {
                        String msg = "Exception occured in ValidateGroupIAASJob";
                        LOG.ERROR(this, ex, msg);
                        taskResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, msg);
                        task.setResult(taskResult);
                    }                   
                }
                             
                if (StrategyCheckUtil.waitCompleted(targetList, jobStateData, JobStatusEnum.COMPLETED, 
                        null, jsonResult)) {
                    ctx.changeJobData(JobStatusEnum.COMPLETED, "Validate IAAS job Completed");
                    return JobConstants.TASKSTATUS.COMPLETED;
                } else {
                    return JobConstants.TASKSTATUS.IN_FLIGHT;
                }   
            } catch (Exception ex) {
                return JobConstants.TASKSTATUS.ERROR;
            }            

        } finally {
            rt.stop();
        }
    }
    
    private boolean validateIAASJob(String jobid, TaskStatusData taskStatus, 
            JobContext ctx, PaasResponse r, JSONObject taskResult, String jobName) throws Exception {
        
        if (!IaasManager.getInstance().getJobStatus(r, jobid, false)) {
            String jobErrorMsg = "Error: "+r.getStatus().getMessage();
            LOG.ERROR(this, jobErrorMsg);     
            taskResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, jobErrorMsg);
            taskStatus.setResult(taskResult);
            return false;
        } else {
            if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                String validateJobMsg = "Task Failed."+r.getStatus().getMessage();
                taskResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
                taskStatus.setEndTime(new Date());
                taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
                taskStatus.updateStatus(JobStatusEnum.ERROR, validateJobMsg);
                taskStatus.setResult(taskResult);
                return false;
            } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                taskStatus.updateStatus(JobStatusEnum.COMPLETED,  jobName+" completed.");
                return true;
            } 
        }
        return true;
    }
}
