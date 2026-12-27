package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;


public class DecommissionAppTask {

    private static PaasManager s_paasManager = PaasManager.getInstance();
    public static final int TIMEOUT = PaasContext.getIntProperty("decomapp.timeout", 60) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.decommissionapp", "PAAS DECOMMISSION_APP");
    
    public static Entity describe() {
        return DescribeUtils.describeStage("DecommissionAppTask",
            Entity.PAAS_SERVICE,
            "Call PAAS to decommission the application service.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        if (ctx != null) {
            ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
            return false;
        }
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DECOMMISSION_APP);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_PAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "Decommission App");

            String envi = "";
            String reason = "";
            String appServiceLlbl="";
            String appServiceId="";
            
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_ID)) {
            	appServiceId = jsonInput.getString(JobConstants.APP_SERVICE_ID);
            }            
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_ID)) {
                envi = jsonInput.getString(JobConstants.ENVIRONMENT_ID);
            }  
            
            if (jsonInput.containsKey(JobConstants.REASON)) {
                reason = jsonInput.getString(JobConstants.REASON);
            } 
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_LABEL)){
            	appServiceLlbl=jsonInput.getString(JobConstants.APP_SERVICE_LABEL);
            }
            
            

            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There is no environment available to be decommissioned.");
                return false;
            }
            
            PaasResponse r = new PaasResponse("decommissionApp", null, null, null, null);
            try
            {
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Reason for decommissioning the app is "+ reason);
                //change the appstatus to decommed for tracking purpose
                if (jsonInput.containsKey(JobConstants.ODB_ID)) {
                    StateUpdate.setAppStatus(jsonInput.getString(JobConstants.ODB_ID), 
                            StateServerUtil.ASSETSTATUS.sunset.toString(), ctx.getJobStateData().getOwner(),
                        "Decommissioning the app");
                }
                
                if (!s_paasManager.decommissionApp(r, envi, appServiceLlbl, appServiceId)) {                   
                    String decomMsg = "Failure decommissioning the app:"+r.getStatus().getMessage();
                    LOG.ERROR(this, decomMsg);
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                            decomMsg);                            
                } else {
                       ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Decommission of App initiated. PAAS Job id:"+s_paasManager.getPaasJobUrl(r.getId()));
                       jsonResult.put(JobConstants.JOBID, r.getId());
                       ctx.setResult(jsonResult);
                }
            } catch (Exception xe) {
                LOG.ERROR(this, xe, "Exception occured while decommissioning the app.");
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Exception occured while Decommissioning the App.");
          }
            return true;
        } finally {
            rt.stop();
        }
    }
}
