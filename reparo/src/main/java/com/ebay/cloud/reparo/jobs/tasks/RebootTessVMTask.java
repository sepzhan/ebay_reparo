package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;


public class RebootTessVMTask {

    private static PaasManager s_paasManager = PaasManager.getInstance();
    public static final int TIMEOUT = PaasContext.getIntProperty("reboottessvm.timeout", 60) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RebootTessVMTask", "RebootTessVMTask");

    public static Entity describe() {
        return DescribeUtils.describeStage("RebootTessVMTask",
            Entity.PAAS_SERVICE,
            "Call PAAS to reboot the vm on Tess node");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_REBOOT_TESSVM);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_PAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "RebootTessVM");
            
            String envi = "";
            String appServiceLbl = "";
            String appServiceId="";
            String ip = "";
            if (jsonInput.containsKey(JobConstants.ENVIRONMENT_LABEL)) {
                envi = jsonInput.getString(JobConstants.ENVIRONMENT_LABEL);
            }
            
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_LABEL)) {
                appServiceLbl = jsonInput.getString(JobConstants.APP_SERVICE_LABEL);
            }
            
            
            if (jsonInput.containsKey(JobConstants.APP_SERVICE_ID)) {
                appServiceId = jsonInput.getString(JobConstants.APP_SERVICE_ID);
            }
            
            if (jsonInput.containsKey(JobConstants.IP)) {
                ip = jsonInput.getString(JobConstants.IP);
            }
            
            
            
            
            if (!jsonInput.containsKey(JobConstants.TESS_PODNAME) && StringUtils.isBlank(ip)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be reboot vm");
                return false;
            }
            
            
            if (jsonInput.containsKey(JobConstants.REASON) && StringUtils.isNotBlank(jsonInput.getString(JobConstants.REASON))) {
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        String.format("Reason for reboot vm on node: %s", jsonInput.getString(JobConstants.REASON)));
            }
            
            
            if(jsonInput.containsKey(JobConstants.TESS_PODNAME)) {
            	String pod = jsonInput.getString(JobConstants.TESS_PODNAME);
            	String cluster = jsonInput.getString(JobConstants.TESS_CLUSTER);
            	String namespace = jsonInput.getString(JobConstants.TESS_NAMESPACE);
            	String appId = jsonInput.getString(JobConstants.APPLICATION_ID);
                PaasResponse r = new PaasResponse("rebootTessPDLCVm", null, null, null, null);
	            try
	            {
	                if (!s_paasManager.rebootpdlcvm(r, cluster, pod, appId, namespace, r.getUser())) {
	                    String rebootVmMsg = "Failure rebooting tess pdlc vm";
	                    LOG.ERROR(this, rebootVmMsg);
	                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
	                    ctx.setResult(jsonResult);
	                    ctx.changeJobData(JobStatusEnum.ERROR, 
	                    		rebootVmMsg+ " : " +r.getStatus().getMessage());
	                    return false;
	                    
	                } else {
	                       ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                            "rebootTessPDLCVm initiated. Job status link: "+s_paasManager.getAltusProvisionApiJobUrl(r.getId()));
	                       jsonResult.put(JobConstants.JOBID, r.getId());
	                       ctx.setResult(jsonResult);
	                       
	                }
	            } catch (Exception xe) {
	                LOG.ERROR(this, "rebootTessPDLCVm server: " + ip);
	                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	                ctx.setResult(jsonResult);
	                ctx.changeJobData(JobStatusEnum.ERROR, xe, "rebootTessPDLCVm Failed");
	                return false;
	            }

            	
            }else {
            
            
	            PaasResponse r = new PaasResponse("rebootTessVm", null, null, null, null);
	            try
	            {
	                if (!s_paasManager.rebootvm(r, envi, appServiceLbl, appServiceId, ip)) {
	                    String rebootVmMsg = "Failure rebooting tess vm";
	                    LOG.ERROR(this, rebootVmMsg);
	                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PAAS.toString());
	                    ctx.setResult(jsonResult);
	                    ctx.changeJobData(JobStatusEnum.ERROR, 
	                    		rebootVmMsg+ " : " +r.getStatus().getMessage());
	                    return false;
	                    
	                } else {
	                       ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                            "rebootTessVm initiated. PAAS Job id: "+s_paasManager.getZebraJobUrl(r.getId()));
	                       jsonResult.put(JobConstants.JOBID, r.getId());
	                       ctx.setResult(jsonResult);
	                       
	                }
	            } catch (Exception xe) {
	                LOG.ERROR(this, "rebootTessVm server: " + ip);
	                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	                ctx.setResult(jsonResult);
	                ctx.changeJobData(JobStatusEnum.ERROR, xe, "rebootTessVm Failed");
	                return false;
	            }
	            
            
            }
            
            return true;
        } finally {
            rt.stop();
        }
    }
}
