package com.ebay.cloud.reparo.jobs.burnin;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

/**
 * Created by mialiu on 8/2/16.
 */
public class BurninScriptExecutor {

    private static String getScriptName(String assetId) {
    	if(StringUtils.isBlank(assetId)) {
    		return null;
    	}
    	
    	Domain domain = DomainConfigManager.getInstance().findDomain(assetId);
    	if(domain != null) {
    		DomainConfig domainConfig = domain.getDomainConfig();
    		if(domainConfig != null) {
    			return domainConfig.getString(DomainConfigConstants.BURNIN_DISK_SCRIPT);
    		}
    	}
    	
    	return null;
    }

    private static String getRackId(final String assetid) {
        String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
        if(rackid == null)
            return "";
        else
            return rackid;
    }

    public static boolean execute(Object owner, JobContext ctx, RollingTimer timer, String stage, String subcommand, int max_output) {
        RollingTimer rt = timer.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, stage);
            String type = "local";
            if (jsonInput.containsKey(JobConstants.TYPE)) {
                type = jsonInput.getString(JobConstants.TYPE);
            }
            String args = subcommand;
            if ("start".equals(subcommand)) {
                int coverage = PaasContext.getIntProperty("job.burnin.coverage.default", 33);
                if (jsonInput.containsKey(JobConstants.COVERAGE)) {
                    coverage = jsonInput.getInt(JobConstants.COVERAGE);
                }
                args = args + " " + coverage;
            }
            boolean dryRun = jsonInput.containsKey(JobConstants.DRYRUN) ? jsonInput.getBoolean(JobConstants.DRYRUN) : false;
            if (dryRun) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in tests [" + subcommand + "]");
                return true;
            }

            try {
                String asset = jsonInput.getString(JobConstants.TARGETS);
                
                String command = getScriptName(asset);
                if(StringUtils.isBlank(command)) {
                	ctx.changeJobData(JobStatusEnum.ERROR, "Failed to find burnin test script to run.");
                    return false;
                }
                
                EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
                Entity entity = result.getSingle();
                String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID) : getRackId(asset);
                String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER) : "";
                String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
                String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";

                boolean succeeded = true;
                try {
                    BMC bmc = new BMC(
                            rackId,
                            asset,
                            manufacturer,
                            mac,
                            ethmac,
                            null, null, null);

                    String ethip = bmc.getETHMACIP();  
                    if (StringUtils.isBlank(ethip) && jsonResult.containsKey(JobConstants.ETHIP)){
                    	ethip = jsonResult.getString(JobConstants.ETHIP);
                    }

                    Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);
                    if (!bmc.inMinios(false,ethip)) {
                        LOG.INFO(owner, "Try to get ip from payload");
                        StorageManager storageManager = StorageFactory.createStorageManager();
                        PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
                        PayloadRecord latestRecord = persistService.loadAssetLatestPayload(asset);
                        if(latestRecord != null) {
                            LOG.DEBUG(owner, "Payload is " + latestRecord.getPayload());
                            ethip = latestRecord.getEthIp();
                            if (!StringUtils.isBlank(ethip)) {
                                jsonResult.put(JobConstants.ETHIP, ethip);
                            }
                            LOG.INFO(owner, "From payload, ip is " + ethip);
                        }
                    }
                    ////////////////////
                    boolean sshMinios = false;
                    
                    MiniOSIPMITool miniostool = new MiniOSIPMITool(ethip, ethip);
                    if (saltIsOnline) {
                        boolean success = false;
                        int retry = 5;
                        while (retry > 0) {
                            String response = SaltManager.getInstance().runLocalShortJob(asset, "git_clone.sh",
                                    "gitclone https://git.vip.ebay.com/dca master hw-diag", 30);
                            if (!StringUtils.isBlank(response) && response.contains("done.")) {
                                ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully.");
                                ctx.setResult(jsonResult);
                                success = true;
                                break;
                            }else {
                            	try {
	                            	 response = miniostool.sshMiniosExec("./git_clone.sh",
	                                         "gitclone https://git.vip.ebay.com/dca master hw-diag", 30, false);
	                                 if (!StringUtils.isBlank(response) && response.contains("done.")) {
	                                     ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully. "+response);
	                                     ctx.setResult(jsonResult);
	                                     success = true;
	                                     break;
	                                 }
                            	}catch(Exception ignore) {}
                            }
                            
                            
                            String command2 = "ls";
                            String args2 = "./hw-diag/hw-diagnose.sh";
                   		 	response = SaltManager.getInstance().runNormalCommandShortJob(asset,command2,args2,10);                             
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
                            jsonResult.put(JobConstants.REASON, errorMsg);                            
                            ctx.setResult(jsonResult);
                            return false;
                        }
                    }else {
                    	
                    	String message = SaltManager.getInstance().checkMsgOfSaltPingbyFqdn(asset);
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "salt is not available, message from salt ping check call is "+message);
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, "fail over to ssh @"+ethip);
                    	
                		String resp = miniostool.sshMiniosExec("ls", "", 5, false);
                		
                		if(StringUtils.isBlank(resp) || resp.startsWith("CONNERROR") || resp.startsWith("ERROR")) {
                			String errorMsg = "ssh failed with response: "+resp;
                            ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
                            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                            jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, errorMsg);
                            ctx.setResult(jsonResult);
                            return false;
                		}else {
                			ctx.changeJobData(JobStatusEnum.EXECUTING, "able to ssh to minios@"+bmc.getETHMACIP()+": "+resp+". start to do git clone.");
                			boolean success = false;
                			sshMinios = true;
                            int retry = 5;
                            while (retry > 0) {

                                String response = miniostool.sshMiniosExec("./git_clone.sh",
                                        "gitclone https://git.vip.ebay.com/dca master hw-diag", 30, false);
                                if (!StringUtils.isBlank(response) && response.contains("done.")) {
                                    ctx.changeJobData(JobStatusEnum.EXECUTING, "git clone completed successfully. "+response);
                                    ctx.setResult(jsonResult);
                                    success = true;
                                    break;
                                }
                                
                                
                                String command2 = "ls";
                                String args2 = "./hw-diag/hw-diagnose.sh";

                       		 	response = miniostool.sshMiniosExec(command2,args2,10, false);                             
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
                                jsonResult.put(JobConstants.REASON, errorMsg);                                
                                ctx.setResult(jsonResult);
                                return false;
                            }
                            
                            
                            
                		}
                        
                    }
                
                    
                    
                    ////////////////////
                    
                    
                    if (!StringUtils.isBlank(ethip)||saltIsOnline) {
                    	jsonResult.put(JobConstants.ETHIP, ethip);
//                        if (JobConstants.STAGE_START_BURNIN.equals(stage)) {
//                            if ("remote".equals(type)) {
//                                bmc.miniosCommand(ethip, "remote_download", command, "");
//                            }                           
//                        }
                        //type = "local_async";
                        //if ("local_async".equals(type)) {                        	
                        command = "./hw-diag/disk/burnin/"+command;
                        //}
                        

                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Minios " + ethip + ":5000 " + type + " " + command + " args: " + args);
                        int retryLimit = PaasContext.getIntProperty("burnin.flask.retry.limit", 5);
                        String resp = null;
                        int retry = 0;
                        while(retry < retryLimit) {
                        	if(sshMinios){
                        		resp = miniostool.sshMiniosExec(command, args, 60, true);
                        	}else {
                        		resp = bmc.miniosCommand(ethip, type, command, args);
                        	}
                        	
                        	if(!StringUtils.isBlank(resp)) {
                        		break;
                        	}
                        	else {
                        		retry++;
                        		Thread.sleep(5000);
                        	}
                        }
                        if (StringUtils.isBlank(resp)) {
                            succeeded = false;
                            ctx.changeJobData(JobStatusEnum.ERROR, "Failed to execute burn-in test [" + subcommand + "]");
                        }
                        else if(resp.trim().startsWith("[Failure]")) {
                            succeeded = false;
                            ctx.changeJobData(JobStatusEnum.ERROR, "Failed to execute burn-in test [" + subcommand + "] with response [" + resp + "]");
                        }
                        else {
                            if(JobConstants.STAGE_START_BURNIN.equals(stage)){
                                if(BMC.isFlaskJob(resp)){
                                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Flask is used.");
                                    jsonResult.put(JobConstants.USE_SALT,false);
                                }else{
                                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is used.");
                                    jsonResult.put(JobConstants.USE_SALT,true);
                                }
                            }
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Response: " + (resp.length() > max_output ? resp.substring(0, max_output) + "..." : resp));
                            if (JobConstants.STAGE_CHECK_BURNIN.equals(stage)) {
                                JSONObject burninResult = new JSONObject();
                                String originResponse = resp;
                                String contractedResp = contractResp(resp);
                                resp = truncateErrorTrace(resp);
                                burninResult.put("exceptionDesc", contractedResp);
                                burninResult.put("faultCode", "HARDWARE");
                                burninResult.put("owner", "_REPARO_ADMIN");
                                if (resp.contains("Success")) {
                                    jsonResult.put(JobConstants.BURNIN_PASS, true);
                                    burninResult.put("errorCode", "0");
                                }
                                else {
                                    jsonResult.put(JobConstants.BURNIN_PASS, false);
                                    burninResult.put("errorCode", "99999");
                                }
                                jsonResult.put(JobConstants.BURNIN_RESULT, String.valueOf(burninResult));

                                JSONObject userData = StateServer.getInstance().getReparoUserData(asset);
                                if (userData == null) {
                                    userData = new JSONObject();
                                }
                                JSONObject burninData = new JSONObject();
                                burninData.put("result", jsonResult.getBoolean(JobConstants.BURNIN_PASS));
                                burninData.put("time", System.currentTimeMillis());
                                burninData.put("details", contractedResp);
                                
                                userData.put("latest_burnin", burninData);
                                StateUpdate.setReparoUserData(asset, userData, ctx.getJobStateData().getOwner(), "Set latest burnin data");
                                
                                try {

                                    Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(asset, false);
                                    if(ticket != null) {
                                        String ticketId = ticket.get(StateConstants.ID);
                                        TraceAndSnowService.getService().addAttachment(ticketId, "burn-in.log", originResponse, "2", false);
                                        LOG.INFO(owner, "upload burn in log for " + asset + " to ticket " + ticketId);
                                    }
                                } catch (Exception e) {
                                    LOG.ERROR(owner, "error happens during upload log to trace ticket");
                                }
                                
                                try {
                                    MongoReparoLogfileDao.getInstance().createEntry(asset, rackId, "burn-in", resp, contractedResp, jsonResult.getBoolean(JobConstants.BURNIN_PASS),null);
                                } catch (Exception e) {
                                    LOG.ERROR(owner, "error happens during write log to mongodb");
                                }
                            }
                        }
                    } else {
                        succeeded = false;
                        ctx.changeJobData(JobStatusEnum.ERROR, "No IP for ETHMAC " + bmc.getETHMAC());
                    }

                    ctx.setResult(jsonResult);

                } catch (Exception e) {
                    LOG.ERROR(owner, e, "Burn-in test [" + subcommand + "] failure: " + asset);
                    succeeded = false;
                    ctx.changeJobData(JobStatusEnum.ERROR, "Burn-in test [" + subcommand + "] failure: " + e.getMessage());
                    ctx.setResult(jsonResult);
                }

                return succeeded;

            } catch (Exception xe) {
                String message = "Burn-in test [" + subcommand + "] failed";
                LOG.ERROR(owner, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());                
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);                
                return false;
            }

        } finally {
            rt.stop();
        }
    }
    
    /*
     * The response format should be
     * 1. success
     * 
     * 2. failure
     * ***type 1 error may exist
     * >>>sub type1 issue(may nothing after)
     * (if has) xxxxxxxxx
     *          xxxx >> $number issue detect
     * >>>sub type2 issue(may nothing after)
     * (if has) xxxxxxxxx
     * (if has) xxxx >> $number issue detect
     * (if has) xxxx >> $number issue detect
     * ***type 2 error may exist
     * (if has) xxxx >> $number issue detect
     *          >> info
     *          xxxxxx
     * ***drive info & health status
     * >>>drive info
     * xxxxxxxxxx
     * >>>find serial # for hard drives 
     * xxxxxxxxxx
     */
    public static String contractResp(String resp) {
        String result = "";
        
        String []issues = {"", "Disk error: ", "Memory error: ", "Drive info & Health status: "}; 
        String[] type = resp.split("\\*\\*\\*");
        int errorMessageLine = 0;
        if (type.length == 4) {
            //type 1 & type 2
            for(int i = 1; i <=2; i++) {
                String errorDetail = "";
                String []sentence = type[i].split("\\\\n");
                //String[] sentence = type[i].split("[\\\\].*?n{1}?");
                errorMessageLine = 1;
                for(int j = 0; j < sentence.length; j++) {
                    if(sentence[j].indexOf(">>>") == 0) {
                        errorMessageLine = j + 1;
                    }
                    if(sentence[j].indexOf(">>>") == -1) {
                        String[] reason = sentence[j].split(">>");
                        if(reason.length == 2) {
                            errorDetail += "\n" + reason[1].trim() + " (Only first few error message shown below)";
                            try {
                                int numOfmistake = Integer.parseInt(reason[1].trim().split(" ")[0]);
                                int k;
                                int offset = 0;
                                for(k = 0; k < Math.min(numOfmistake, 3); k++) {
                                    while(errorMessageLine + k + offset < sentence.length && sentence[errorMessageLine + k + offset].equals("")) offset++;
                                    errorDetail += "\n" + sentence[errorMessageLine + k + offset];
                                }
                                j += k;
                                errorMessageLine = j;
                            } catch (Exception e) {
                                
                            }
                        }
                    }
                }
                if(errorDetail.equals("") != true){
                    result += issues[i] + errorDetail + "\n\n";
                }
            }
            
            //drive info & health status
            result += type[3];
            
            return result;
        } else {
            //Success or not able to decode, just return it
            result = resp;
        }
        return result;
    }
    
    
    private static String truncateErrorTrace(String trace) {
        int maxLength = PaasContext.getIntProperty("burnin.failure.trace.max_length", 1024);
        if(trace != null && trace.length() > maxLength) {
            StringBuilder sb = new StringBuilder();
            sb.append(trace.substring(0, maxLength / 2));
            sb.append("...");
            sb.append(trace.substring(trace.length() - maxLength / 2, trace.length()));
            return sb.toString();
        }
        else {
            return trace;
        }
    }
}
