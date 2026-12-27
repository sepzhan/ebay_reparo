package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import com.ebay.cloud.reparo.stateserver.StateServer;
import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.nova.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.JiraNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;


public class ValidateFaultyAssetMigrateTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateFaultyESXMigrateJob", "VALIDATE_FAULTY_ESX_MIGRATE_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateFaultyESXMigrateTask",
            Entity.JOB_SERVICE,
            "Verify all the target tasks associated with flexdown have completed. We iterate through all raptor, v3, vpool, deleteCompute targets and validate flexdown jobs for each of them have completed.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_CLAW_JOB_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_CLAW_JOB_TIME);
            }
            
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_MIGRATE_ASSET_JOB);
            jsonResult.put(JobConstants.VALIDATE_JOB_TIME, (new Date()).getTime() / 1000);
            
            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CLAW.toString());
                ctx.setResult(jsonResult);
                LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
            
            final String raptorTarget = jsonResult.getString(JobConstants.RAPTOR_TARGETS);
            final String v3Target = jsonResult.getString(JobConstants.V3_TARGETS);
            final String unsupportedV3Targets = jsonResult.getString(JobConstants.UNSUPPORTED_V3_TARGETS);
            final String vpoolTarget = jsonResult.getString(JobConstants.VPOOL_TARGETS);
            final String vclusterTarget = jsonResult.getString(JobConstants.VCLUSTER_TARGETS);
            String rackid = jsonInput.containsKey(JobConstants.PARENT) ? jsonInput.getString(JobConstants.PARENT) : "";
            String assetid = jsonInput.containsKey(JobConstants.TARGETS) ? jsonInput.getString(JobConstants.TARGETS) : "";

            NovaRegionInfoExtention regionInfo = NovaRegionInfoExtention.getNovaRegionInfo(rackid,assetid);

            
            try {
                PaasResponse r = new PaasResponse("validateFlexup", null, null, null, null);
                List<String> targetList = JobUtil.buildTargetIds(jobStateData);            
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    boolean shrinkVpoolCalled = false;
                    try{
	                    JSONObject taskResult = (JSONObject) task.getResult();
	                    if (taskResult.containsKey(JobConstants.SHINKVPOOL_CALLED)) {
	                    	shrinkVpoolCalled = taskResult.get(JobConstants.SHINKVPOOL_CALLED)==null?false:(boolean)taskResult.get(JobConstants.SHINKVPOOL_CALLED);
	                    }
                    }catch(Exception ignore){}
                    
                    try {
                        if (raptorTarget.contains(targetString) || v3Target.contains(targetString) || unsupportedV3Targets.contains(targetString)) {
                        	if(shrinkVpoolCalled){
                        		task.updateStatus(JobStatusEnum.COMPLETED, 
                                        "IAAS shrink vcluster job skipped, validation not applicable.");
                        		continue;
                               
                        	}
                        	
                        	//for raptor/v3 need validate the shunk vcluster response here 
                            JSONObject taskResult = (JSONObject) task.getResult();
                            
                            if (!(taskResult.containsKey(JobConstants.FLEXDOWN_JOBID))) {
                            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
                            	task.setEndTime(new Date());
                            	task.setAction(FaultReport.FAULT.IAAS.toString());
                            	task.updateStatus(JobStatusEnum.ERROR, "IAAS shrink vcluster job kicked off failed.");
                            	task.setResult(jsonResult);
                            }
                            task.updateStatus(JobStatusEnum.EXECUTING, "IAAS shrink vcluster job validation in progress...");
                            validateIAASJob(taskResult.getString(JobConstants.FLEXDOWN_JOBID), task, ctx, r, jsonResult, "ShrinkVpoolJob");
                        } else if (vpoolTarget.contains(targetString)) {
                        	if(shrinkVpoolCalled){
                        		task.updateStatus(JobStatusEnum.COMPLETED, 
                                        "IAAS shrink vcluster job skipped, validation not applicable.");
                        		continue;
                               
                        	}
                            JSONObject taskResult = (JSONObject) task.getResult();
                            task.updateStatus(JobStatusEnum.EXECUTING, "Vcluster shrink in progress...");
                            validateIAASJob(taskResult.getString(JobConstants.FLEXDOWN_JOBID), task, ctx, r, jsonResult, "VclusterJob");
                        } else if (vclusterTarget.contains(targetString)) {
                            if(shrinkVpoolCalled){
                                task.updateStatus(JobStatusEnum.COMPLETED,
                                        "IAAS shrink vcluster job skipped, validation not applicable.");
                                continue;
                            }
                            JSONObject taskResult = (JSONObject) task.getResult();
                            task.updateStatus(JobStatusEnum.EXECUTING, "Remove Vcluster in progress...");
                            validateIAASJob(taskResult.getString(JobConstants.FLEXDOWN_JOBID), task, ctx, r, jsonResult, "VclusterJob");

                        } else {
                            if (StateServer.getInstance().isIaasProvisionedVM(targetString, StateServer.SOURCE.DEFAULT)) {
                                JSONObject taskResult = (JSONObject) task.getResult();
                                task.updateStatus(JobStatusEnum.EXECUTING, "Delete compute in progress...");
                                validateIAASJob(taskResult.getString(JobConstants.FLEXDOWN_JOBID), task, ctx, r, jsonResult, "DeleteVMJob");
                            } else {
                                String uuid = StateServer.getInstance().getVmUuidByFqdn(targetString);
                                if(regionInfo==null){
                                    jsonResult.put(JobConstants.REASON, "VM delete via c3 api failed, Region of this hypervisor cannot be found");
                                    task.setAction(FaultReport.FAULT.C3ERROR.toString());
                                    task.setEndTime(new Date());
                                    task.updateStatus(JobStatusEnum.ERROR,
                                            "VVM delete via c3 api failed, Region of this hypervisor cannot be found");
                                    task.setResult(jsonResult);
                                    ctx.changeJobData(JobStatusEnum.ERROR,
                                            "VM delete via c3 api failed, Region of this hypervisor cannot be found");
                                    return JobConstants.TASKSTATUS.ERROR;
                                }
                                int code = regionInfo.getNovaShowExist(uuid, regionInfo.getToken());
                                
                                if (code==404) {
                                    task.updateStatus(JobStatusEnum.COMPLETED,
                                            "VM removed by c3 api");
                                } else {
                                    jsonResult.put(JobConstants.REASON, "VM delete via c3 api failed");
                                    task.setAction(FaultReport.FAULT.C3ERROR.toString());
                                    task.setEndTime(new Date());
                                    task.updateStatus(JobStatusEnum.ERROR,
                                            "VM delete via c3 api failed");
                                    task.setResult(jsonResult);
                                    ctx.changeJobData(JobStatusEnum.ERROR,
                                            "VM delete via c3 api failed");
                                    return JobConstants.TASKSTATUS.ERROR;
                                }
                                continue;
                            }
                        }
                    } catch(Exception ex) {
                        LOG.ERROR(this, ex, "Flexdown Validation failed" + ex.getMessage());
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, "Flexdown validation failed");
                        task.setResult(jsonResult);
                    }                   
                }
                             
                if (targetList.size() == 0) {
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Validation of flexdown successfully Completed");
                    return JobConstants.TASKSTATUS.COMPLETED;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Validation of flexdown in progress...");
                    return JobConstants.TASKSTATUS.IN_FLIGHT;
                }   
            } catch (Exception ex) {
                return JobConstants.TASKSTATUS.ERROR;
            }            

        } finally {
            rt.stop();
        }
    }
    
    private void validateIAASJob(String jobid, TaskStatusData taskStatus, 
            JobContext ctx, PaasResponse r, JSONObject jsonResult, String jobName) throws Exception {
        if (!IaasManager.getInstance().getJobStatus(r, jobid, false)) {
            String jobErrorMsg = "Error: "+r.getStatus().getMessage();
            LOG.ERROR(this, jobErrorMsg);     
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, jobErrorMsg);
        } else {
           if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                String validateJobMsg = "Task Failed."+r.getStatus().getMessage();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
                taskStatus.setEndTime(new Date());
                taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
                taskStatus.updateStatus(JobStatusEnum.ERROR, validateJobMsg);
            } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                taskStatus.updateStatus(JobStatusEnum.COMPLETED,  jobName+" completed.");
            } 
        }
    }
}
