package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import com.ebay.cloud.reparo.salt.SaltManager;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateValidate;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class FlaskScriptTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.FlaskScriptTask", "Execute a flask script on the asset.");

    private static int MAX_OUTPUT = PaasContext.getIntProperty("bmc.flask.maxOutput", 256);

    public static Entity describe() {
        return DescribeUtils.describeStage("FlaskScriptTask",
            Entity.MINIOS_SERVICE,
            "Execute a flask script against one or more assets.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FLASK_SCRIPT);
            final Boolean useSalt = true;
            final String type = jsonInput.getString(JobConstants.COMMAND_TYPE);
            final String command = jsonInput.getString(JobConstants.COMMAND);
            final String args = (jsonInput.containsKey(JobConstants.ARGS) ?
                jsonInput.getString(JobConstants.ARGS) : null);

            try {
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                    jsonResult.put(JobConstants.REASON, 
                        FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "No assets for flask execution");
                    return false;
                }

                boolean succeeded = true;
                for (TaskStatusData task : tasks) {
                	JobStatusEnum currentStatus = task.getExecutionStatus();
                    if (currentStatus != JobStatusEnum.CANCELLED && currentStatus  != JobStatusEnum.CANCEL_IN_PROGRESS
                    	&& currentStatus != JobStatusEnum.ERROR && currentStatus != JobStatusEnum.COMPLETED) {
                        String assetid = task.getId();
                        JSONObject taskResult = (JSONObject)task.getResult();
                        
                        try {
                        	BMC bmc = new BMC(
	                                taskResult.getString(StateConstants.RACKID),
	                                assetid,
	                                taskResult.getString(StateConstants.MANUFACTURER),
	                                taskResult.getString(StateConstants.MAC),
	                                taskResult.getString(StateConstants.ETHMAC),
	                                null, null, null);
                        	String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
                            if(StringUtils.isNotBlank(lomIP)){
                            	bmc.setLomIp(lomIP);
                            }
                        	String ethip = null;
                        	try {
	                            ethip = bmc.getETHMACIP();
                        	}catch(Exception ignore) {}
                            //Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(assetid);
                            String saltFqdn = SaltManager.getInstance().checkSaltFqdnbyAssetId(assetid);
                            //Boolean inMinios = bmc.inMinios(true,true);
//                            if (!bmc.inMinios(false,ethip)) {
//                                LOG.INFO(this, "Try to get ip from payload");
//                                StorageManager storageManager = StorageFactory.createStorageManager();
//                                PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
//                                PayloadRecord latestRecord = persistService.loadAssetLatestPayload(assetid);
//                                if(latestRecord != null) {
//                                    LOG.DEBUG(this, "Payload is " + latestRecord.getPayload());
//                                    ethip = latestRecord.getEthIp();
//                                    if (!StringUtils.isBlank(ethip)) {
//                                        jsonResult.put(JobConstants.ETHIP, ethip);
//                                    }
//                                    LOG.INFO(this, "From payload, ip is " + ethip);
//                                }
//                            }
                            //if(useSalt){
                                //ethip=bmc.getLOMIP();
                            //}
                            if (!StringUtils.isBlank(ethip)|| (useSalt&&saltFqdn!=null)) {
                                task.setAction(JobConstants.STAGE_FLASK_SCRIPT);
                                task.updateStatus(JobStatusEnum.EXECUTING, 
                                    "salt host: " + saltFqdn +
                                    ": " + type + " " + command + " args: " + args);
                                
                                if("git".equalsIgnoreCase(type)){
                                	boolean success = false;
                                	String newCommand = null;
                                	try{		                                		                                
                                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone started "+command);
		                                int retry = 3;
		                                while (retry > 0) {
		                                    String response = miniosScript(useSalt, bmc, ethip, "local", "git_clone.sh",
		                                            "gitclone "+command.substring(0, command.lastIndexOf(" ")));  //https://git.vip.ebay.com/dxiaoyun master hw-diag");
                                            LOG.DEBUG(this,assetid+" response: "+response);
		                                    if (!StringUtils.isBlank(response) && response.contains("done.")) {
		                                        ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully.");
		                                        LOG.DEBUG(this,assetid+" git clone completed successfully.");
		                                        success = true;
		                                        newCommand = command.substring(command.lastIndexOf(" ")).trim();
		                                        break;
		                                    }
		                                    retry--;
		                                }	                                
                                	}catch(Exception ignore){}
                                	if(!success){
                                    	succeeded = false;
                                        task.setEndTime(new Date());
                                        task.setAction(FaultReport.FAULT.MINIOS.toString());
                                        task.updateStatus(JobStatusEnum.ERROR, 
                                            "Command execution failed (no response)");
                                    }else{
                                    	
                                    	String resp = null;
                                        int retry = 0;
                                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Start to execute  command [" + newCommand + "] with args [" + args + "]");
                                        LOG.DEBUG(this,assetid+" Start to execute  command [" + newCommand + "] with args [" + args + "]");
                                        while (retry < 3) {
                                            resp = miniosScript(useSalt,bmc, ethip, "local_async", newCommand, (args==null||args.trim().length()==0)?"fullPath":"fullPath "+args);
                                            LOG.DEBUG(this,assetid+" resp : "+resp);
                                            if (!StringUtils.isBlank(resp)) {
                                                break;
                                            } else {
                                                retry++;
                                                Thread.sleep(5000);
                                            }
                                        }
                                        String runId = null;
                                        if (StringUtils.isBlank(resp)) {
                                            succeeded = false;
                                            task.setEndTime(new Date());
    	                                    task.setAction(FaultReport.FAULT.MINIOS.toString());
    	                                    task.updateStatus(JobStatusEnum.ERROR, 
    	                                        "Command execution failed (no response)");
                                        } else if (resp.trim().startsWith("[Failure]")) {
                                            succeeded = false;                                            
                                            task.setEndTime(new Date());
    	                                    task.setAction(FaultReport.FAULT.MINIOS.toString());
    	                                    task.updateStatus(JobStatusEnum.ERROR, 
    	                                    		"Failed to execute  command [" + command + "] with response [" + resp + "]");
                                        } else {
                                            runId = resp.replace("\"", "");
                                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Response: " + resp);
                                            succeeded = true;
                                            task.updateStatus(JobStatusEnum.EXECUTING, 
                                            		"Execution local_async_get " + runId + " exitcode");
                                         
                                            LOG.DEBUG(this,assetid+" Execution local_async_get " + runId + " exitcode");
                                            boolean complete = false;
                                            String exitcode = null;
                                            retry = 0;
                                            while (retry < 6) {
                                                exitcode = miniosScript(useSalt,bmc,ethip, "local_async_get", runId, "exitcode");
                                                LOG.DEBUG(this,assetid+" exit code : "+exitcode);
                                                if (!StringUtils.isBlank(exitcode)) {
                                                    try {
                                                        if(exitcode.length()>3){
                                                            exitcode = exitcode.substring(1, exitcode.length()-3);
                                                        }
                                                        LOG.DEBUG(this,assetid+" exit code : "+exitcode);
                                                        int code = Integer.parseInt(exitcode);
                                                        complete = true;
                                                        task.updateStatus(JobStatusEnum.EXECUTING, 
                                                        		runId + " completed with exit code " + code);
                                                       
                                                        break;
                                                    } catch(Exception e){
                                                    	task.updateStatus(JobStatusEnum.EXECUTING, 
                                                    			runId + " not completed yet. Try later...");
                                                    }                       
                                                }
                                                retry++;
                                                Thread.sleep(5*60*1000);                                                
                                            }
                                            
                                            if(complete){
                                            	retry = 0;
                                                while (retry < 3) {
                                                    resp = miniosScript(useSalt,bmc,ethip, "local_async_get", runId, "log");
                                                    if (!StringUtils.isBlank(resp)) {
                                                        break;
                                                    } else {
                                                        retry++;
                                                        Thread.sleep(5000);
                                                    }
                                                }
                                                
                                                if (StringUtils.isBlank(resp)) {
                                                	succeeded = false;
                                                    task.setEndTime(new Date());
            	                                    task.setAction(FaultReport.FAULT.MINIOS.toString());
            	                                    task.updateStatus(JobStatusEnum.ERROR, 
                	                                        "Command execution failed (faield to get log)");
                                                } else {
                                                	task.updateStatus(JobStatusEnum.EXECUTING, 
                	                                        "Response: " + 
                	                                        (resp.length() > MAX_OUTPUT ? 
                	                                            resp.substring(0, MAX_OUTPUT) + "..." : 
                	                                            resp));
                                                }
                                            	
                                            }else{
                                            	succeeded = false;                                                
                                                task.setEndTime(new Date());
        	                                    task.setAction(FaultReport.FAULT.MINIOS.toString());
        	                                    task.updateStatus(JobStatusEnum.ERROR, 
        	                                        "Command execution failed (timeout in 30 minutes)");
                                            }
                                            
                                            
                                            
                                        }
                                    	
                                    }
                                	
                                } else if("wget".equalsIgnoreCase(type)) {
                                    
                                    boolean success = false;
                                    String newCommand = null;
                                    try{                       
                                    	task.updateStatus(JobStatusEnum.EXECUTING, "wget started "+command);
                                      
                                        int retry = 3;
                                        while (retry > 0) {
                                            String response = miniosScript(useSalt,bmc,ethip, "url_download", command,null);
                                            if (response != null) {
                                            	task.updateStatus(JobStatusEnum.EXECUTING, "wget completed successfully.");
                                                success = true;
                                                if(command.contains("/") && !command.endsWith("/")) {
                                                    newCommand = command.substring(command.lastIndexOf("/") + 1);
                                                } else {
                                                    newCommand = command;
                                                }
                                                break;
                                            }
                                            retry--;
                                        }                                   
                                    }catch(Exception ignore){}
                                    if(!success){
                                        succeeded = false;
                                        task.setEndTime(new Date());
                                        task.setAction(FaultReport.FAULT.MINIOS.toString());
                                        task.updateStatus(JobStatusEnum.ERROR, 
                                            "Command execution failed (no response)");
                                    }else{
                                        
                                        String resp = null;
                                        int retry = 0;
                                        task.updateStatus(JobStatusEnum.EXECUTING, "Start to execute  command [" + newCommand + "] with args [" + args + "]");
                                        while (retry < 3) {
                                            resp = miniosScript(useSalt,bmc,ethip, "local_async", newCommand, (args==null||args.trim().length()==0)?"fullPath":"fullPath "+args);

                                            if (!StringUtils.isBlank(resp)) {
                                                break;
                                            } else {
                                                retry++;
                                                Thread.sleep(5000);
                                            }
                                        }
                                        String runId = null;
                                        if (StringUtils.isBlank(resp)) {
                                            succeeded = false;
                                            task.setEndTime(new Date());
                                            task.setAction(FaultReport.FAULT.MINIOS.toString());
                                            task.updateStatus(JobStatusEnum.ERROR, 
                                                "Command execution failed (no response)");
                                        } else if (resp.trim().startsWith("[Failure]")) {
                                            succeeded = false;                                            
                                            task.setEndTime(new Date());
                                            task.setAction(FaultReport.FAULT.MINIOS.toString());
                                            task.updateStatus(JobStatusEnum.ERROR, 
                                                    "Failed to execute  command [" + command + "] with response [" + resp + "]");
                                        } else {
                                            runId = resp.replace("\"", "");
                                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Response: " + resp);
                                            succeeded = true;
                                            task.updateStatus(JobStatusEnum.EXECUTING, "Flask " + ethip + ":5000 local_async_get " + runId + " exitcode");
                                            boolean complete = false;
                                            String exitcode = null;
                                            retry = 0;
                                            while (retry < 6) {
                                                exitcode = miniosScript(useSalt,bmc,ethip, "local_async_get", runId, "exitcode");

                                                if (!StringUtils.isBlank(exitcode)) {
                                                    try {
                                                        if(exitcode.length()>3){
                                                            exitcode = exitcode.substring(1, exitcode.length()-3);
                                                        }
                                                        int code = Integer.parseInt(exitcode);
                                                        complete = true;
                                                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                                                                    runId + " completed with exit code " + code);
                                                        break;
                                                    } catch(Exception e){
                                                        ctx.changeJobData(JobStatusEnum.EXECUTING, runId + " not completed yet. Try later...");                                                        
                                                    }                       
                                                }
                                                retry++;
                                                Thread.sleep(5*60*1000);                                                
                                            }
                                            
                                            if(complete){
                                                retry = 0;
                                                while (retry < 3) {
                                                    resp = miniosScript(useSalt,bmc,ethip, "local_async_get", runId, "log");
                                                    if (!StringUtils.isBlank(resp)) {
                                                        break;
                                                    } else {
                                                        retry++;
                                                        Thread.sleep(5000);
                                                    }
                                                }
                                                
                                                if (StringUtils.isBlank(resp)) {
                                                    succeeded = false;
                                                    task.setEndTime(new Date());
                                                    task.setAction(FaultReport.FAULT.MINIOS.toString());
                                                    task.updateStatus(JobStatusEnum.ERROR, 
                                                            "Command execution failed (faield to get log)");
                                                } else {
                                                    task.updateStatus(JobStatusEnum.EXECUTING, 
                                                            "Response: " + 
                                                            (resp.length() > MAX_OUTPUT ? 
                                                                resp.substring(0, MAX_OUTPUT) + "..." : 
                                                                resp));
                                                }
                                                
                                            }else{
                                                succeeded = false;                                                
                                                task.setEndTime(new Date());
                                                task.setAction(FaultReport.FAULT.MINIOS.toString());
                                                task.updateStatus(JobStatusEnum.ERROR, 
                                                    "Command execution failed (timeout in 30 minutes)");
                                            }
                                            
                                            
                                            
                                        }
                                        
                                    }
                                    
                                }else{        
                                	String resp = null;
                                	if(StringUtils.isNotBlank(saltFqdn) && StringUtils.startsWith(command, "ipmitool") && !StringUtils.containsIgnoreCase(command, ".sh")) {
                                		resp = SaltManager.getInstance().runNormalCommandShortJobWithFQDN(saltFqdn, command, args, 60);
                                	}else {
		                                resp = miniosScript(useSalt,bmc,ethip, type, command, args);		                                
                                	}
                                	
                                	if (StringUtils.isBlank(resp)) {
	                                    succeeded = false;
	                                    task.setEndTime(new Date());
	                                    task.setAction(FaultReport.FAULT.MINIOS.toString());
	                                    task.updateStatus(JobStatusEnum.ERROR, 
	                                        "Command execution failed (no response)");
	                                } else {
	                                    task.updateStatus(JobStatusEnum.EXECUTING, 
	                                        "Response: " + 
	                                        (resp.length() > MAX_OUTPUT ? 
	                                            resp.substring(0, MAX_OUTPUT) + "..." : 
	                                            resp));
	                                }
                                }
                            } else {
                                succeeded = false;
                                task.setEndTime(new Date());
                                task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
                                if(useSalt) {
	                                String fqdn = null;
	                                try {
		                    		    EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, 
		                                        StateServer.SOURCE.DEFAULT);
		                                Entity nodeServer = noderesult.getFirst();
		                                if (nodeServer != null) {
		                                    fqdn = nodeServer.get(StateConstants.FQDN);             
		                                }    
	                                }catch(Exception ignore) {}
	                                task.updateStatus(JobStatusEnum.ERROR, 
	                                    "Salt is offline on "+fqdn);
                                }else {
                                	task.updateStatus(JobStatusEnum.ERROR, 
    	                                    "Not using Salt and server IP not found");
                                }
                                   
                            }

                            task.setResult(jsonResult);

                        } catch (Exception e) {
                            LOG.ERROR(this, e, "Flask command failure " + assetid);
                            succeeded = false;
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.MINIOS.toString());
                            task.updateStatus(JobStatusEnum.ERROR, 
                                "Flask failure: " + e.getMessage());
                            task.setResult(jsonResult);
                        }
                    }
                }

                if (!succeeded) {
                    jsonResult.put(JobConstants.REASON, 
                        FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.changeJobData(JobStatusEnum.ERROR, "Flask commands failed");
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Flask commands executed");
                }

                ctx.setResult(jsonResult);
                return succeeded;

            } catch (Exception xe) {
                String message = "Flask command failure";
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }

    private String miniosScript(boolean useSalt,BMC bmc, String ip, String type, String command, String args){
        if(useSalt){
            return bmc.miniosCommand(ip,type,command,args);
        }else{
            return bmc.miniosFlask(ip,type,command,args);
        }
    }
}
