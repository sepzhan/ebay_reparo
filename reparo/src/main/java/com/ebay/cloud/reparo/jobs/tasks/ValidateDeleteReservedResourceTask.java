package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.List;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateDeleteReservedResourceTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateDeleteReservedResourceTask", "VALIDATE_DELETE_RESERVEDRESOURCE_TASK");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateDeleteReservedResourceTask",
            Entity.JOB_SERVICE,
            "Call IAAS to verify that the IAAS job completed successfully. If there are any faults, they are reported"
        );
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

            try {
                PaasResponse r = new PaasResponse("validateDeleteReservedResourcesIAAS", null, null, null, null);
                List < String > targetList = JobUtil.buildTargetIds(jobStateData);
                for (String target: targetList) {
                    TaskStatusData task = jobStateData.getTaskStatus(target);
                    JSONObject taskResult = (JSONObject) task.getResult();
                    try {
                        if (taskResult.containsKey(JobConstants.JOBID)) {
                            validateIAASJob(taskResult.getString(JobConstants.JOBID), task, ctx, r,
                                taskResult, "ValidateIAASJob");
                        } else {
                            taskResult.put(JobConstants.STAGE_VALIDATE_IAAS_JOB, JobConstants.STAGE_DONE);
                            //task.updateStatus(JobStatusEnum.EXECUTING,  " Remove Reserved Resource skipped.");
                            task.setResult(taskResult);
                        }
                    } catch (Exception e) {
                        String msg = "Exception occured in ValidatatingDeleteReservedResourceJob";
                        LOG.ERROR(this, e, msg);
                        taskResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, msg);
                        task.setResult(taskResult);
                    }
                }

                if (StrategyCheckUtil.IsIaasJobComplet(targetList, jobStateData, JobStatusEnum.EXECUTING,
                    JobConstants.STAGE_DONE, jsonResult)) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Validate IAAS job Completed");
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
            String jobErrorMsg = "Error: " + r.getStatus().getMessage();
            LOG.ERROR(this, jobErrorMsg);
            taskResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, jobErrorMsg);
            taskStatus.setResult(taskResult);
            return false;
        } else {
            if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                String validateJobMsg = "Task Failed." + r.getStatus().getMessage();
                taskResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
                taskStatus.setEndTime(new Date());
                taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
                taskStatus.updateStatus(JobStatusEnum.ERROR, validateJobMsg);
                taskStatus.setResult(taskResult);
                return false;
            } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                taskResult.put(JobConstants.STAGE_VALIDATE_IAAS_JOB, JobConstants.STAGE_DONE);
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, jobName + " completed.");
                taskStatus.setResult(taskResult);
                return true;
            }
        }
        return true;
    }
}