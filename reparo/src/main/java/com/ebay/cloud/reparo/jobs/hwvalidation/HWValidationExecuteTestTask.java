package com.ebay.cloud.reparo.jobs.hwvalidation;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.salt.SaltManager;

import com.ebay.cloud.reparo.workflow.util.EncryptionUtil;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.codehaus.jackson.map.ObjectMapper;
import org.quartz.JobExecutionContext;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;

import static com.ebay.cloud.reparo.config.PaasContext.isDev;

public class HWValidationExecuteTestTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ExecuteHWValidationTask", "Execute HWValidation Test Task");

    public static Entity describe() {
        return DescribeUtils.describeStage("ExecuteHWValidationTask",
            Entity.MINIOS_SERVICE,
            "Execute HWValidation Test Task.");
    }

    public boolean execute(JobContext ctx, String cmd, String arg, boolean catchLog) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();

            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
            // Only a single target is expected for reboot
            String asset = jsonInput.getString(JobConstants.TARGETS);
            if(StringUtils.isBlank(asset)) {
                asset = jsonResult.getString(JobConstants.TARGETS);
            }
            
            if (StringUtils.isBlank(asset)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, "There are no target(s) available for " + asset);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + asset);
                return false;
            }

            EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
            Entity entity = result.getSingle();
            String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID)
                    : getRackId(asset);
            String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER)
                    : "";
            String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
            String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";

            boolean succeeded = true;
            boolean flaskAvailable = false;
            boolean sshMinios = false;
            
            try {
                BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, null, null);
                String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
                if(StringUtils.isNotBlank(lomIP)){
                	bmc.setLomIp(lomIP);
                }else{
                	lomIP = jsonInput.containsKey(StateConstants.NEW_LOM_IP)?jsonInput.getString(StateConstants.NEW_LOM_IP):null;
                    if(StringUtils.isNotBlank(lomIP)){
                    	bmc.setLomIp(lomIP);
                    }
                }
                String ethip = bmc.getETHMACIP();
                if (StringUtils.isBlank(ethip) && jsonResult.containsKey(JobConstants.ETHIP)) {
                    ethip = jsonResult.getString(JobConstants.ETHIP);
                }

                if (!StringUtils.isBlank(ethip)) {
                    flaskAvailable = bmc.inFlaskAvailable(ethip);
                }

                MiniOSIPMITool miniostool = new MiniOSIPMITool(lomIP, ethip);

//                if (!flaskAvailable) {
//                    LOG.INFO(this, "Try to get ip from payload");
//                    StorageManager storageManager = StorageFactory.createStorageManager();
//                    PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
//                    PayloadRecord latestRecord = persistService.loadAssetLatestPayload(asset);
//                    if (latestRecord != null) {
//                        LOG.DEBUG(this, "Payload is " + latestRecord.getPayload());
//                        ethip = latestRecord.getEthIp();
//                        if (!StringUtils.isBlank(ethip)) {
//                            jsonResult.put(JobConstants.ETHIP, ethip);
//                        }
//                        LOG.INFO(this, "From payload, ip is " + ethip);
//
//                    }
//                }
//
//                flaskAvailable = bmc.inMinios(false, ethip);
	            String cloneArgs;
	            if(isDev()) {
					String gitToken = PaasContext.getProperty("sddz.git.token");
		            cloneArgs = "gitclone https://" + gitToken + ":x-oauth-basic@github.corp.ebay.com/PaaS main hw-diag";
	            } else {
		            cloneArgs = "gitclone https://git.vip.ebay.com/dca master hw-diag";
	            }
                if (flaskAvailable) {
                    jsonResult.put(JobConstants.ETHIP, ethip);
                    boolean success = false;
                    int retry = 3;
                    while (retry > 0) {
                        String response = bmc.miniosFlask(ethip, "local", "git_clone.sh",
                                cloneArgs);
                        if (!StringUtils.isBlank(response) && response.contains("done.")) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully.");
                            ctx.setResult(jsonResult);
                            success = true;
                            break;
                        }
                        retry--;
                    }

                    if (!success) {
                        String errorMsg = "git clone failed alough flask should be available.";
                        ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, errorMsg);
                        ctx.setResult(jsonResult);
                        return false;
                    }
                } else {
                    Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);
                    int tryCount = 1;
                    while(!saltIsOnline && tryCount<=3) {
                    	String response = SaltManager.getInstance().runLocalShortJob(asset, "git_clone.sh",
                                cloneArgs, 30);
                        if (!StringUtils.isBlank(response) && response.contains("done.")) {
                        	saltIsOnline = true;
                        	break;
                        }
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "salt is not available for the "+tryCount+" time. wait 5 minutes and retry...");                    	
                    	Thread.sleep(1000*60*5);
                    	saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);
                    	tryCount++;
                    }
                    
                    
                    if (saltIsOnline) {
                        boolean success = false;
                        int retry = 5;
                        while (retry > 0) {
                            String response = SaltManager.getInstance().runLocalShortJob(asset, "git_clone.sh",
                                    cloneArgs, 30);
                            if (!StringUtils.isBlank(response) && response.contains("done.")) {
                                ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully.");
                                ctx.setResult(jsonResult);
                                success = true;
                                break;
                            }else {
                            	try {
	                            	 response = miniostool.sshMiniosExec("./git_clone.sh",
	                                         cloneArgs, 30, false);
	                                 if (!StringUtils.isBlank(response) && response.contains("done.")) {
	                                     ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully. "+response);
	                                     ctx.setResult(jsonResult);
	                                     success = true;
	                                     break;
	                                 }
                            	}catch(Exception ignore) {}
                            }
                            
                            
                            String command = "ls";
                            String args = "./hw-diag/hw-diagnose.sh";
                   		 	response = SaltManager.getInstance().runNormalCommandShortJob(asset,command,args,10);                             
                            if (!StringUtils.isBlank(response) && response.contains("hw-diagnose.sh") && !response.toLowerCase().contains("no such file or directory")) {
                            	ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully.");
	                            ctx.setResult(jsonResult);
	                            success = true;
	                            break;
                            }
                                                                                    
                            retry--;
                            try {
                                Thread.sleep(60 * 1000);
                            } catch (InterruptedException e) {
                                e.printStackTrace();
                            }
                        }

                        if (!success) {
                            String errorMsg = "git clone failed due to salt job failed";
                            ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
                            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                            jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, errorMsg);
                            ctx.setResult(jsonResult);
                            return false;
                        }
                    }else {
                    	
                    	String message = SaltManager.getInstance().checkMsgOfSaltPingbyFqdn(asset);
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "salt is not available, message from salt ping check call is "+message);
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "fail over to ssh @"+ethip);
                    	
                		String resp = miniostool.sshMiniosExec("ls", "", 5, false);
                		
                		if(StringUtils.isBlank(resp) || resp.startsWith("CONNERROR") || resp.startsWith("ERROR")) {
                            LOG.INFO(this, "ssh failed with response: "+resp+">>>"+asset);
                			String errorMsg = "ssh failed with response: "+resp;
                            ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
                            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                            jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, errorMsg);
                            ctx.setResult(jsonResult);
                            return false;
                		}else {
                            LOG.INFO(this, "able to ssh to minios@"+bmc.getETHMACIP()+">>>"+asset);
                			ctx.changeJobData(JobStatusEnum.EXECUTING, "able to ssh to minios@"+bmc.getETHMACIP()+": "+resp+". start to do git clone.");
                			sshMinios = true;
                			
                			boolean success = false;
                            int retry = 5;
                            while (retry > 0) {

                                String response = miniostool.sshMiniosExec("./git_clone.sh",
                                        cloneArgs, 30, false);
                                if (!StringUtils.isBlank(response) && response.contains("done.")) {
                                    ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully. "+response);
                                    ctx.setResult(jsonResult);
                                    success = true;
                                    break;
                                }
                                
                                
                                String command = "ls";
                                String args = "./hw-diag/hw-diagnose.sh";

                       		 	response = miniostool.sshMiniosExec(command,args,10, false);                             
                                if (!StringUtils.isBlank(response) && !StringUtils.containsIgnoreCase(response, "ERROR") && response.contains("hw-diagnose.sh") && !response.toLowerCase().contains("no such file or directory")) {
                                	ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully. "+response);
    	                            ctx.setResult(jsonResult);
    	                            success = true;
    	                            break;
                                }
                                                                                        
                                retry--;
                                try {
                                    Thread.sleep(60 * 1000);
                                } catch (InterruptedException e) {
                                    e.printStackTrace();
                                }
                            }

                            if (!success) {

                                String errorMsg = "git clone failed due to flask not available or salt job failed or ssh minios failed.";
                                ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
                                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                                jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, errorMsg);
                                ctx.setResult(jsonResult);
                                return false;
                            }
                            
                            
                            
                		}
                        
                    }
                }

                String type = "local_async";
                String command = "./hw-diag/hw-diagnose.sh";
                String args = "run";
                if (jsonInput.containsKey(JobConstants.EXTENDED) && jsonInput.getBoolean(JobConstants.EXTENDED)) {
                    args = "run extended";
                }else if (jsonResult.containsKey(JobConstants.EXTENDED) && jsonResult.getBoolean(JobConstants.EXTENDED)) {
                    args = "run extended";
                }else if (jsonInput.containsKey(JobConstants.PRESERVE_DATA) && jsonInput.getBoolean(JobConstants.PRESERVE_DATA)) {
                    args = "run preserve";
                }else if (jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA)) {
                    args = "run preserve";
                }else if (jsonInput.containsKey(JobConstants.CLEAN) && StringUtils.equalsIgnoreCase("true",jsonInput.getString(JobConstants.CLEAN))) {
                    args = "run clean";
                }
                if(StringUtils.isNotBlank(cmd)){
                	command = cmd;
                }
                if(StringUtils.isNotBlank(arg)){
                	args = arg;
                }
                
                int retryLimit = PaasContext.getIntProperty("burnin.flask.retry.limit", 5);
                String resp = null;
                int retry = 0;
                while (retry < retryLimit) {
                    if(sshMinios){
                    	resp = miniostool.sshMiniosExec(command, args, 35, true);
                    } else {
                        resp = bmc.miniosCommand(ethip, type, command, args == null ? "fullPath" : "fullPath " + args);
                    }
                    
                    if(StringUtils.isBlank(resp)) {
                    	if(!sshMinios){
                        	resp = miniostool.sshMiniosExec(command, args, 35, true);
                        } else {
                            resp = bmc.miniosCommand(ethip, type, command, args == null ? "fullPath" : "fullPath " + args);
                        }
                    }

                    if (!StringUtils.isBlank(resp)) {
                        break;
                    } else {
                        retry++;
                        Thread.sleep(5000);
                    }
                }
                if (StringUtils.isBlank(resp)) {
                    succeeded = false;
                    ctx.changeJobData(JobStatusEnum.ERROR, "Failed to execute hw validation test [" + command + " " +args + "]");
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    jsonResult.put(JobConstants.HWVALIDATION_SUMMARY,
                            "Failed to execute hw validation test [" + command + " " +args + "]");
                } else if (resp.trim().startsWith("[Failure]")) {
                    succeeded = false;
                    ctx.changeJobData(JobStatusEnum.ERROR,
                            "Failed to execute  hw validation test [" + command + " " +args +"] with response [" + resp + "]");
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    jsonResult.put(JobConstants.HWVALIDATION_SUMMARY,
                            "Failed to execute  hw validation test [" + command + " " +args + "] with response [" + resp + "]");
                } else {
                    jsonResult.put(JobConstants.HWVALIDATION_ID, resp.replace("\"", ""));
                    if(sshMinios) {
                    	ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "salt not online. Use ssh instead to execute [" + command + " " +args + "]");
                    	jsonResult.put(JobConstants.HWVALIDATION_ID, "ssh_to_minios_"+System.currentTimeMillis());
                    }
                    boolean useSalt = !BMC.isFlaskJob(resp);
                    jsonResult.put(JobConstants.USE_SALT, useSalt);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, useSalt ? (sshMinios?"Running on SSH":"Running on Salt") : "Running on Flask");
                    if(!sshMinios) {
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "Response: " + resp);
                    }
                    if(catchLog){
                    	
                    	
                    	try {
	                    	String response = bmc.exeCommonIPMICommand("power status", 15, 2);
	                    	if(StringUtils.isBlank(response) || (!response.toLowerCase().contains("power is o"))){
	                    		response = bmc.exeLocalIPMICommand("power status", 15, 2, bmc.getLOMIP(), "cloudmgr", "reparo_admin1");
	                    	}	                    	
	        	            //hctx.changeJobData(JobStatusEnum.EXECUTING, "ipmi check respose is "+response);
	        	            if(StringUtils.isBlank(response) || (!response.toLowerCase().contains("power is o"))){
	        	            	ctx.changeJobData(JobStatusEnum.EXECUTING, "lom check failed. try bmc reset through os.");
	        	            	try{
	        		            	if(CreateLomNodeTask.LomNodeCreation.bmcResetToRegainLomIp(bmc, true)){
	        		            		ctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through os succeed. wait to verify.");
	        			            	long currentTime = System.currentTimeMillis()/1000;
	        			        		String status = null;
	        			        		while(System.currentTimeMillis()/1000 - currentTime < BMC.BMC_WAKEUP_TIMEOUT ){
	        			        			status = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCSTATUS);
	        			        			if(bmc.isPass(status) || bmc.isIlomStatusPass(status)){
	        			        				break;
	        			        			}
	        			        			try {
	        									Thread.sleep(10000);
	        								} catch (InterruptedException e) {}
	        			        		}
	        			        		LOG.DEBUG(this, "bmc status check result:"+status);
	        							String newLomIp = bmc.ospLookupIP(bmc.getMAC());
	        							if(StringUtils.isNotBlank(newLomIp) && !newLomIp.equalsIgnoreCase(lomIP)){
	        			            		ctx.changeJobData(JobStatusEnum.EXECUTING, "new lomip returned after bmc reset: "+newLomIp);
	        			            		bmc.setLomIp(newLomIp);
	        							}
	        		            	}else{
	        		            		ctx.changeJobData(JobStatusEnum.EXECUTING, "bmc reset through os failed.");
	        		            	}
	        	            	
	        	            	}catch(Exception e){
	        	            		LOG.ERROR(this, "bmc reset failed: "+e.getMessage());
	        	            	}
	        	            }
                    	}catch(Exception ignore) {}
                    	
                    	
	                    if(useSalt){
	                    	bmc.solActivateWithLogin("/var/www/minios/local/hw-diag/p.sh");
	                    	//bmc.solActivateWithLogin("watch -n 1 -d cat /var/www/minios/local/hw-diag/jobstatus.*");
	                    }else{
	                    	bmc.solActivateWithLogin("/var/www/minios/local/hw-diag/p.sh 0 logs/"+resp.replace("\"", "")+".log");
	                    	//bmc.solActivateWithLogin("for i in {1..700}; do cat /var/www/minios/local/logs/"+resp.replace("\"", "")+".log && sleep 120; done ");
	                    	//bmc.solActivateWithLogin("watch -n 1 -d cat /var/www/minios/local/logs/"+resp.replace("\"", "")+".log");

	                    }
                    }
                    succeeded = true;
                    //if(jsonInput.containsKey(JobConstants.EXTENDED) && jsonInput.getBoolean(JobConstants.EXTENDED)) {
                    	bmc.changeAllPasswords();
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials to temporary ones succeeded");

                    //}
                }

                ctx.setResult(jsonResult);
                return succeeded;
            } catch (Exception xe) {
                String instanceOpMsg = "Exception when execute hwvalidation job: " + asset;
                LOG.ERROR(this, xe, instanceOpMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, instanceOpMsg);
                return false;
            }
        } finally {
            rt.stop();
        }
    }
    
    private static String getRackId(final String assetid) {
        String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
        if(rackid == null)
            return "";
        else
            return rackid;
    }
}
