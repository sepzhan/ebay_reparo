package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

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


public class ValidatePrepMigrateTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidatePrepMigrateTask", "VALIDATE_PREP_MIGRATE_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidatePrepMigrateTask",
            Entity.JOB_SERVICE,
            "Verify all the target tasks associated with remove vpool have completed.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_MIGRATE_PREP_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_MIGRATE_PREP_TIME);
            }
            
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PREP_MIGRATE_JOB);
            jsonResult.put(JobConstants.VALIDATE_JOB_TIME, (new Date()).getTime() / 1000);
            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
            
            String vpoolTarget = jsonResult.getString(JobConstants.VPOOL_TARGETS);
            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedV3Target = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            final String vclusterTarget = jsonResult.getString(JobConstants.VCLUSTER_TARGETS);
            StringBuffer updatedVclusterTargets = new StringBuffer(vclusterTarget);
            try {
                PaasResponse r = new PaasResponse("validatePrepMigrate", null, null, null, null);
                List<String> targetList = JobUtil.buildMigrationPrepIds(jobStateData);            
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    try {
                        if (vpoolTarget.contains(targetString)) {
                            JSONObject taskResult = (JSONObject) task.getResult();
                            if (!(taskResult.containsKey(JobConstants.PREP_JOBID))) {
                            	//fixed current logic, should fail validation task.
                            	throw new Exception("Validate Prep Exception occured");
                            }
                            if(!validateIAASJob(taskResult.getString(JobConstants.PREP_JOBID), task, ctx, r, jsonResult, "VpoolJob"))
                            	return JobConstants.TASKSTATUS.ERROR;
                            updatedVclusterTargets.append(",");
                            updatedVclusterTargets.append(targetString);
                            vpoolTarget = vpoolTarget.replaceAll(targetString, "");
                            
                        } else if (raptorTarget.contains(targetString)) {
                        	//raptor target need also do shrink/remove vpool now
                        	
                            JSONObject taskResult = (JSONObject) task.getResult();
                            if (!(taskResult.containsKey(JobConstants.PREP_JOBID))) {
                            	//not throw execption here because for raptor there's possibility no shrink vpool job kicked off as no vpool info found
                            	task.updateStatus(JobStatusEnum.EXECUTING, "Validate vpool shrink not applicable");
                            	continue;
                            }
                            if(!validateIAASJob(taskResult.getString(JobConstants.PREP_JOBID), task, ctx, r, jsonResult, "VpoolJob")){
                            	return JobConstants.TASKSTATUS.ERROR;
                            }
                              
                        } else if (v3Target.contains(targetString)||unsupportedV3Target.contains(targetString)) {
                        	//v3 target need also do shrink/remove vpool now
                        	
                            JSONObject taskResult = (JSONObject) task.getResult();
                            if (!(taskResult.containsKey(JobConstants.PREP_JOBID))) {
                            	//not throw execption here because for raptor there's possibility no shrink vpool job kicked off as no vpool info found
                            	task.updateStatus(JobStatusEnum.EXECUTING, "Validate vpool shrink not applicable");
                            	continue;
                            }
                            if(!validateIAASJob(taskResult.getString(JobConstants.PREP_JOBID), task, ctx, r, jsonResult, "VpoolJob")){
                            	return JobConstants.TASKSTATUS.ERROR;
                            }
                              
                        }else {          
                        	//fixed current logic should set status to executing.
                        	task.updateStatus(JobStatusEnum.EXECUTING,
                                    "Validate Prep not applicable");
                        }
                    } catch(Exception ex) {
                        LOG.ERROR(this, ex, "Validate Prep Exception occured");
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, "Validate Prep Exception occured");
                        task.setResult(jsonResult);
                    }                   
                }
                             
                if (targetList.size() == 0) {
                    jsonResult.put(JobConstants.VPOOL_TARGETS, vpoolTarget);
                    jsonResult.put(JobConstants.VCLUSTER_TARGETS, updatedVclusterTargets.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Validation of prep task successfully Completed");
                    return JobConstants.TASKSTATUS.COMPLETED;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Validation of prep task in progress...");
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
            JobContext ctx, PaasResponse r, JSONObject jsonResult, String jobName) throws Exception {
        if (!IaasManager.getInstance().getJobStatus(r, jobid, false)) {
            String jobErrorMsg = "Error: "+r.getStatus().getMessage();
            LOG.ERROR(this, jobErrorMsg);     
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, jobErrorMsg);
            ctx.changeJobData(JobStatusEnum.ERROR, jobErrorMsg);
            ctx.setResult(jsonResult);
            return false;
        } else {
            if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                String validateJobMsg = "Task Failed."+r.getStatus().getMessage();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
                taskStatus.setEndTime(new Date());
                taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
                taskStatus.updateStatus(JobStatusEnum.ERROR, validateJobMsg);
                ctx.changeJobData(JobStatusEnum.ERROR, validateJobMsg);
                ctx.setResult(jsonResult);
                return false;
            } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                taskStatus.updateStatus(JobStatusEnum.EXECUTING,
                       jobName+" completed.");
                return true;
            } 
        }
        return true;
    }
}
