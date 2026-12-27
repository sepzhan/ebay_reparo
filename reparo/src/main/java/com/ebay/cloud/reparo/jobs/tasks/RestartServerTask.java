package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.tess.TessRebootServerRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MiniosCheckTask;
import com.ebay.cloud.reparo.messaging.WsmClient;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RestartServerTask {
	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.instanceoperation.timeout", 600);
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RestartServer", "IAAS RESTART_SERVER");

    public static Entity describe() {
        return DescribeUtils.describeStage("RestartServerTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to reboot the server. If IRC is enabled and we have an applicable COS, we disable WSM alerts. Once rebooted, we send out an IRC message stating that we are done.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        boolean ircEnabled = PaasContext.getBooleanProperty("irc.enable", false);
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.INSTANCE_OPERATION);
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESTART_SERVER);

            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be rebooted");
                return false;
            }

            boolean ircSent = false;
            if (ircEnabled && ctx.isApplicableCOS()) {
                // WSM Alert suppression for targets
                WsmClient wsmClient = WsmClient.getInstance();
                LOG.INFO(this, "Disable alerting WSM for target shutdown");
                wsmClient.disableAlert(target, ctx.getJobStateData().getOwner(), 
                    "Manual server shutdown");
                ircSent = IRCManager.getInstance().sendMessage("Starting " + 
                    IRCUtil.formatRestartServerMessage(ctx.getJobStateData().getOwner(), 
                    target, ctx.getJobId().toString()));
            }
            
            target = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : 
                (jsonResult.containsKey(JobConstants.NODE_SERVER) ? jsonResult.getString(JobConstants.NODE_SERVER) : null);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be rebooted");
                return false;
            }

            try {
            	String owner = null;
            	String type = null;
            	String assetId = jsonInput.getString(JobConstants.ID);
            	try{
	            	EntityResult result = StateServer.getInstance().asset(null, assetId,
							StateServer.SOURCE.DEFAULT);
	                Entity asset = result.getSingle();
	                owner = asset.get(StateConstants.OWNER);
	                type = asset.get(StateConstants.TYPE);
            	}catch(Exception ignore){}
            	//PXEResetTask.switchVpcVlan(ctx, jsonInput.getString(JobConstants.ID));
            	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
            		String fqdn = null;
            		try{
	                	EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
	                    Entity nodeServer = noderesult.getFirst();
	                    if (nodeServer != null) {
	                    	fqdn = nodeServer.get(StateConstants.FQDN);
	                    }   
            		}catch(Exception ignore){}
                	if(fqdn!=null && fqdn.indexOf(".")>0){
                		fqdn=fqdn.substring(0, fqdn.indexOf("."));
                		String[] arr = fqdn.split("-");
                		if(arr!=null && arr.length>3 && arr[3].toLowerCase().startsWith("tess")){
                			fqdn=arr[0]+"-"+arr[1]+"-"+arr[2];
                		}
                	}
                	if(fqdn==null){
                		fqdn="tess-reparo-"+assetId;
                	}
            		DefaultPerfromRequest restartRequest = new DefaultPerfromRequest(assetId, fqdn, "restart server");
        			DefaultPerfromResponse restartResponse = new DefaultPerfromResponse(fqdn,
        					ProvisionType.REBOOT_SERVER);
        			TessRebootServerRequest restartServerRequest = new TessRebootServerRequest(restartRequest);
        			PerformResponse resp = restartServerRequest.perform(restartResponse);
        			if(!resp.getStatus()){
        				String rebootMsg = "Failure rebooting server " + target + " : " + 
    	                        resp.getResult().getString("response");    	                    
    	                    jsonResult.put(JobConstants.REASON, rebootMsg);
    	                    ctx.setResult(jsonResult);
    	                    LOG.ERROR(this, rebootMsg);
    	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
    	                            rebootMsg);
    	                    return false;
        			}else{
        				ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess Reboot server initiated. Server id:" + resp.getId());
	                    jsonResult.put(JobConstants.JOBID, ProvisionType.REBOOT_SERVER+"@"+resp.getId());
	                    ctx.setResult(jsonResult);
        			}
            			
            	}else{
            		//NSE-7854 use IPMI instead to retire IAAS
            		if(StringUtils.equalsIgnoreCase(type, "bm")) {
            			String rack = StateServer.getInstance().getRack(assetId, SOURCE.DEFAULT);
        				EntityResult result = StateServer.getInstance().asset(rack, assetId, StateServer.SOURCE.DEFAULT);
        				Entity asset = result.getSingle();
        				BMC bmc = new BMC(rack, assetId, asset.get(StateConstants.MANUFACTURER),
        						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
        						asset.get(StateConstants.BMC_IPADDRESS), null);

            			PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
            					bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
            			if (!powerOffResult.isSuccess() || !powerOffResult.isPowerStateVerified()) {
            				String rebootMsg = "Failure rebooting server " + target + " : " + "IPMI reboot trigger failed";
            			    FaultReport.FAULT fault = FaultReport.FAULT.IPMI;
            			    jsonResult.put(JobConstants.REASON, fault.toString());
            			    jsonResult.put(JobConstants.JOBID, "IPMIRebootFAILED");
            			    ctx.setResult(jsonResult);
            			    LOG.ERROR(this, rebootMsg);
            			    ctx.changeJobData(JobStatusEnum.EXECUTING, rebootMsg);
            			    return false;
            			}

            			ctx.changeJobData(JobStatusEnum.EXECUTING,
            					"IPMI reboot trigger succeeded. Waiting to check result...");
            			Thread.sleep(10000);

            			PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
            					bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
            			if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is powered on successfully.");
							jsonResult.put(JobConstants.JOBID, "IPMIRebootPASSED");
		                    ctx.setResult(jsonResult);
						} else {
							String rebootMsg = "Failure rebooting server " + target + " : " + "IPMI powercycle failed";
		                    FaultReport.FAULT fault = FaultReport.FAULT.IPMI;
		                    jsonResult.put(JobConstants.REASON, fault.toString());
		                    jsonResult.put(JobConstants.JOBID, "IPMIRebootFAILED");
		                    ctx.setResult(jsonResult);
		                    LOG.ERROR(this, rebootMsg);
		                    ctx.changeJobData(JobStatusEnum.EXECUTING,
		                            rebootMsg);
		                    return false;
						}
            		}else {
	            		PaasResponse r = new PaasResponse("restartServer", target, null, null, null);
	            		
		                if (!IaasManager.getInstance().reboot(r, target)) {
		                    String rebootMsg = "Failure rebooting server " + target + " : " + 
		                        r.getStatus().getMessage();
		                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
		                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
		                    if (fmap != null) {
		                        fault = fmap.getFault();
		                    }
		                    jsonResult.put(JobConstants.REASON, fault.toString());
		                    ctx.setResult(jsonResult);
		                    LOG.ERROR(this, rebootMsg);
		                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
		                            rebootMsg);
		                    return false;
		                } else {
		                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot server initiated. IAAS Job id:" + r.getId());
		                    jsonResult.put(JobConstants.JOBID, r.getId());
		                    ctx.setResult(jsonResult);
		                }
            		}
            	}
            } catch (Exception xe) {
                String rebootMsg = "Failure rebooting server '" + target;
                LOG.ERROR(this, xe, rebootMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, rebootMsg);
                return false;
            }

            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                "IRC message is " + (ircSent ? "" : "not ") + "sent.");
            if (ircSent) {
                IRCManager.getInstance().sendMessage(
                    "Complete " + 
                    IRCUtil.formatRestartServerMessage(ctx.getJobStateData().getOwner(), 
                    target, ctx.getJobId().toString()));
            }
            return true;
        } finally {
            rt.stop();
        }
    }
    
}
