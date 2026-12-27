package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.JiraNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;


public class ValidateFaultyAssetFlexupTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateJob", "VALIDATE_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateQAAssetMigrateTask",
            Entity.JOB_SERVICE,
            "Verify the target tasks associated with the flexup were successful. We iterate through all the raptor targets and validate flex up on each of them.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_MIGRATE_FLEXUP_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_MIGRATE_FLEXUP_TIME);
            }           
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_MIGRATE_ASSET_JOB);
            jsonResult.put(JobConstants.VALIDATE_JOB_TIME, (new Date()).getTime() / 1000);
            boolean isOpenstratus = false;
            if (jsonInput.containsKey(JobConstants.OPENSTRATUS) && jsonInput.getBoolean(JobConstants.OPENSTRATUS)) {
                isOpenstratus = jsonInput.getBoolean(JobConstants.OPENSTRATUS);
            }
            
            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
            
            String rackid = jsonInput.containsKey(JobConstants.PARENT) ? jsonInput.getString(JobConstants.PARENT) : "";
            String assetid = jsonInput.containsKey(JobConstants.TARGETS) ? jsonInput.getString(JobConstants.TARGETS) : "";
            
            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedV3Targets = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            try {
                PaasResponse r = new PaasResponse("validateFlexup", null, null, null, null);
                List<String> targetList = JobUtil.buildMigrationPrepIds(jobStateData);  
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    try {
                        JSONObject taskResult = (JSONObject) task.getResult();
                        if (v3Target.contains(targetString)) {                           
                            task.updateStatus(JobStatusEnum.EXECUTING, "V3: CLAW validation in progress...");
                            validateV3FlexupJob(rackid, assetid, targetString, 
                                    taskResult.getString(JobConstants.FLEXUP_JOBID), ctx, task, r, jsonResult);
                        } else if (unsupportedV3Targets.contains(targetString)) {                            
                            task.updateStatus(JobStatusEnum.EXECUTING, "unsupported V3: CLAW validation in progress...");
                            validateV3FlexDownJob(taskResult.getString(JobConstants.FLEXDOWN_JOBID), task, r, jsonResult);
                        } 
                    } catch(Exception ex) {
                        LOG.ERROR(this, ex, "Flexup Exception occured"+ex.getMessage());
                        jsonResult.put(JobConstants.REASON, 
                            FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, "Flexup exception occured"+ex.getMessage());
                        task.setResult(jsonResult);
                    }                   
                }
                
                if (targetList.size() == 0) {
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Validation of flexup successfully Completed");
                    return JobConstants.TASKSTATUS.COMPLETED;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Validation of flexup in progress...");
                    return JobConstants.TASKSTATUS.IN_FLIGHT;
                }   
            } catch (Exception ex) {
                return JobConstants.TASKSTATUS.ERROR;
            }            

        } finally {
            rt.stop();
        }
    }
    
    private void validateV3FlexupJob(String rackid, String assetid, String target, String jobid, JobContext ctx, 
            TaskStatusData taskStatus, PaasResponse r, JSONObject jsonResult) throws Exception {
        try {
            if (!CLAWManager.getInstance().getJobStatus(r, jobid)) {
                String jobErrorMsg = "Failure getting job status from CLAW. Continue clean up with IAAS call";
                LOG.ERROR(this, jobErrorMsg);     
                //not fail task here and continue try with iaas call to clean up
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, jobErrorMsg);
            } else {
                if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                    String validateJobMsg = "CLAW failure. " + r.getStatus().getMessage()+". Continue clean up with IAAS call";
                    
                    if (!JiraNotifyUtil.isIgnoreMigrationFaults(validateJobMsg)) {
                        //opening a jira ticket
                        String description = JiraNotifyUtil.jiraDescription(ctx.getJobId().toString(), jobid, "CLAW");
                        String summary = JiraNotifyUtil.jiraSummary(ctx.getJobId().toString(), FaultReport.FAULT.PAAS.toString(), rackid, assetid);
                        if (PaasContext.getBooleanProperty("jira.ticket." + JiraClient.TYPES.PROV + ".auto.enable", false)) {
                            JiraClient jiraclient = JiraClient.getJiraClient();
                            String ticketid = jiraclient.createTicket(JiraClient.TYPES.PROV, rackid, assetid, null, null, 
                                    summary, description, ctx.getJobStateData().getOwner());
                            if (StringUtils.isNotBlank(ticketid)) {
                                ctx.changeJobData(JobStatusEnum.EXECUTING, "Opened a JIRA ticket "+ticketid+" for "+ target);
                            } else {
                                ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed opening a JIRA ticket for "+ target);
                            } 
                        }        
                    }
                    
                    //not fail task here and continue try with iaas call to clean up
                    taskStatus.updateStatus(JobStatusEnum.EXECUTING, validateJobMsg);
                } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                    taskStatus.updateStatus(JobStatusEnum.COMPLETED, "Migration completed.");
                } 
            }
        } catch (Exception ex) {
            String jobErrorMsg = "Failure getting job status from CLAW";
            LOG.ERROR(this, jobErrorMsg);     
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CLAW.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.CLAW.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, jobErrorMsg);
        }
    }
    
    private void validateV3FlexDownJob(String jobid,
            TaskStatusData taskStatus, PaasResponse r, JSONObject jsonResult) throws Exception {
        try {
            if (!CLAWManager.getInstance().getWorkflowStatus(r, jobid)) {
                String jobErrorMsg = "Failure getting job status from CLAW. Continue clean up with IAAS call";
                LOG.ERROR(this, jobErrorMsg);     
                //not fail task here and continue try with iaas call to clean up
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, jobErrorMsg);
            } else {
                if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                    String validateJobMsg = "CLAW failure. " + r.getStatus().getMessage();
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CLAW.toString());
                    taskStatus.setEndTime(new Date());
                    taskStatus.setAction(FaultReport.FAULT.CLAW.toString());
                    taskStatus.updateStatus(JobStatusEnum.ERROR, validateJobMsg);
                } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                    taskStatus.updateStatus(JobStatusEnum.COMPLETED, "Flexdown completed.");
                }
            } 
        } catch (Exception ex) {
                String jobErrorMsg = "Failure getting job status from CLAW. Continue clean up with IAAS call";
                LOG.ERROR(this, jobErrorMsg);     
                //not fail task here and continue try with iaas call to clean up
                taskStatus.updateStatus(JobStatusEnum.EXECUTING, jobErrorMsg);
        } 
         
    }
}
