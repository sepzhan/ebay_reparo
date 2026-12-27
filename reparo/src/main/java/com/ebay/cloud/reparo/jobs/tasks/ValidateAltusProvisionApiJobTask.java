package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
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


public class ValidateAltusProvisionApiJobTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateJob", "VALIDATE_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidatePAASJobTask",
            Entity.PAAS_SERVICE,
            "Verify the PAAS job ran to completion. If there are any errors, they are reported.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_PAAS_JOB_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_PAAS_JOB_TIME);
            }
            String jobType = "";
            if (jsonResult.containsKey(JobConstants.JOB_TYPE)) {
                jobType = jsonResult.getString(JobConstants.JOB_TYPE);
            }  
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PAAS_JOB);
            jsonResult.put(JobConstants.VALIDATE_JOB_TIME, (new Date()).getTime() / 1000);
            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There are no server(s) available to perform action");
                return JobConstants.TASKSTATUS.ERROR;
            }
            
            
        
            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "Timeout waiting for job to be completed");
                LOG.ERROR(this, jobType+" Job timeout: " + ctx.getJobId());
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
            

            final String jobid = jsonResult.getString(JobConstants.JOBID);
            LOG.DEBUG(this, "job id:"+jobid);
            PaasResponse r = new PaasResponse("jobResponse", null, null, null, null);
            boolean jobcompleted = false;

            try
            {
                if (!PaasManager.getInstance().getAltusProvisionApiJobStatus(r, jobid)) {
                    String jobErrorMsg = "Failure getting job status";
                    LOG.ERROR(this, jobErrorMsg);     
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                            jobType+" Job Failed."+jobErrorMsg);
                } else {
                   if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                       String validateJobMsg = "Failure "+jobType+ " job." + r.getStatus().getMessage();
                       jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
                       ctx.changeJobData(JobStatusEnum.ERROR, validateJobMsg);
                       ctx.setResult(jsonResult);
                       return JobConstants.TASKSTATUS.ERROR;
                   } else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                       jobcompleted = true;
                       ctx.setResult(jsonResult);r.getId();
                   } 
                }
            } catch (Exception xe) {
                String validateJobMsg = "Failure "+jobType+ " job";
                LOG.ERROR(this, validateJobMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    jobType+" Job Failed");
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.ERROR;
            }

            
            //job completed
            if ( jobcompleted ) {
                if(jobType.equalsIgnoreCase(JobConstants.FLEXUP)) {
                    jsonResult.put(JobConstants.NEW_FLEXEDUP_TARGETS, r.getId());
                }                
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        jobType+" Job successfully Completed");
                return JobConstants.TASKSTATUS.COMPLETED;
            } else {
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        jobType+" Job polling in progress...");
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.IN_FLIGHT;
            }
        } finally {
            rt.stop();
        }
    }
}
