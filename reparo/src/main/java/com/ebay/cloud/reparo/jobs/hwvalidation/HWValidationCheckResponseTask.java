package com.ebay.cloud.reparo.jobs.hwvalidation;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.db.mongo.data.SkuPerformanceBaselineDAO;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO.FaultComponent;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class HWValidationCheckResponseTask {

    public int TIMEOUT = PaasContext.getIntProperty("hw.validation.timeout", 2400);

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateResponseTask", "Validation Test Response");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateResponseTask",
            Entity.MINIOS_SERVICE,
            "Validation Test Response");
    }
    
    
    

    public JobConstants.TASKSTATUS execute(JobContext ctx, String cmd, String arg, boolean catchLog) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            

            // Only a single target is expected for reboot
            String asset = jsonInput.getString(JobConstants.TARGETS);
            if(StringUtils.isBlank(asset)) {
                asset = jsonResult.getString(JobConstants.TARGETS);
            }
            
            if (StringUtils.isBlank(asset)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.WORKFLOW.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + asset);
                return JobConstants.TASKSTATUS.ERROR;
            }

            EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
            if(result == null || result.getSingle() == null) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) find in CMS");
                return JobConstants.TASKSTATUS.ERROR;
            }
            Entity entity = result.getSingle();
            String rackId = entity.contains(StateConstants.RACKID) ? entity.get(StateConstants.RACKID)
                    : getRackId(asset);
            String manufacturer = entity.contains(StateConstants.MANUFACTURER) ? entity.get(StateConstants.MANUFACTURER)
                    : "";
            String mac = entity.contains(StateConstants.MAC) ? entity.get(StateConstants.MAC) : "";
            String ethmac = entity.contains(StateConstants.ETHMAC) ? entity.get(StateConstants.ETHMAC) : "";
            String sku = entity.contains(StateConstants.SKU) ? entity.get(StateConstants.SKU) : "";

            try {
            	String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
                String lomIP = jsonInput.containsKey(StateConstants.NEW_LOM_IP)?jsonInput.getString(StateConstants.NEW_LOM_IP):null;

                BMC bmc = new BMC(rackId, asset, manufacturer, mac, ethmac, null, bmcip, null);
                if(StringUtils.isNotBlank(lomIP)){
                	bmc.setLomIp(lomIP);
                }else{
                	lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
                    if(StringUtils.isNotBlank(lomIP)){
                    	bmc.setLomIp(lomIP);
                    }
                }
                boolean keepEthIp = false;
                String ethip = "";
                if(jsonResult.containsKey(JobConstants.ETHIP)) {
                    ethip = jsonResult.getString(JobConstants.ETHIP);
                    keepEthIp = true;
                } else {
                    ethip = bmc.getETHMACIP();
                }
                
                
                if(catchLog){
	                try{
		                String logfile = bmc.getLOMIP()+"_minios.log";
		                String log = getsolactivatelog(rackId, asset, logfile, false);
		                
		                if(StringUtils.isNotBlank(log)&&(StringUtils.containsIgnoreCase(log,"[Hardware Error]") || StringUtils.containsIgnoreCase(log, "Kernel panic"))){
                			jsonResult.put(JobConstants.HWVALIDATION_CONSOLE_LOG, log);
                			ctx.setResult(jsonResult);
		                	int idx = StringUtils.indexOfIgnoreCase(log, "[Hardware Error]");
		                	if(idx<0) {
		                		idx = StringUtils.indexOfIgnoreCase(log, "Kernel panic");
		                	}
		                	String detail = "";
		                	if (idx>=0){
		                		int end = log.length();
		                		if(idx+200<end){
		                			end = idx+200;
		                		}
		                		detail = log.substring(idx,end);
		                	}
		                	jsonResult.put(JobConstants.REASON, "System crashed during HWValidation cpu/memory stress test."+detail);
		                    ctx.setResult(jsonResult);
		                	return JobConstants.TASKSTATUS.ERROR;
	                        
		                }
	                }catch(Exception ignore){}
                }
                
                if (jsonInput.containsKey(JobConstants.EXTENDED) && jsonInput.getBoolean(JobConstants.EXTENDED)) {
                	TIMEOUT = PaasContext.getIntProperty("hw.validation.extended.timeout", 76000);
                	
                }
                
                final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
                if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
                    LOG.ERROR(this, " Job timeout: " + ctx.getJobId());
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                    ctx.setResult(jsonResult);
                    return JobConstants.TASKSTATUS.TIMEOUT;
                }
                
                

                if (!bmc.inMinios(false,ethip) && !keepEthIp) {
                    LOG.INFO(this, "Try to get ip from payload");
                    StorageManager storageManager = StorageFactory.createStorageManager();
                    PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
                    PayloadRecord latestRecord = persistService.loadAssetLatestPayload(asset);
                    if(latestRecord != null) {
                        LOG.DEBUG(this, "Payload is " + latestRecord.getPayload());
                        if(StringUtils.isNotBlank(latestRecord.getEthIp())) {
                        	ethip = latestRecord.getEthIp();
                        }
                        if (!StringUtils.isBlank(ethip)) {
                            jsonResult.put(JobConstants.ETHIP, ethip);
                        }
                        LOG.INFO(this, "From payload, ip is " + ethip);
                    }
                }
                Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(asset);

                if (!StringUtils.isBlank(ethip) || saltIsOnline) {
                    
                    jsonResult.put(JobConstants.ETHIP, ethip);
                   
                    String resultId = jsonResult.getString(JobConstants.HWVALIDATION_ID);
                    Boolean usingSalt = jsonResult.containsKey(JobConstants.USE_SALT)?jsonResult.getBoolean(JobConstants.USE_SALT):false;
                    if(StringUtils.isBlank(cmd)){
	                    if(usingSalt){
	                    	if(!StringUtils.containsIgnoreCase(resultId, "ssh_to_minios")) {
		                        ctx.changeJobData(JobStatusEnum.EXECUTING,
		                                "Salt " + ethip + " local_async_get " + resultId + " exitcode");
	                    	}else {
	                    		ctx.changeJobData(JobStatusEnum.EXECUTING,
		                                "SSH root@" + ethip + " " + resultId + " status");
	                    	}
	                    }else{
	                        ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                "Flask " + ethip + ":5000 local_async_get " + resultId + " exitcode");
	                    }
                    }
                    int retryLimit = PaasContext.getIntProperty("burnin.flask.retry.limit", 5);
                    String resp = null;
                    String exitcode = null;
                    int retry = 0;
                    while (retry < retryLimit) {
                    	if(usingSalt){                    		 
                             String command = "./hw-diag/hw-diagnose.sh";
                             if(StringUtils.isNotBlank(cmd)){
                            	 command = cmd;
                             }
                             String args = "check";
                             if(StringUtils.isNotBlank(arg)){
                            	 args = arg;
                             }
                             
                    		 String response = SaltManager.getInstance().runLocalShortJob(asset,command,args,10);    
                    		 
                             if (!StringUtils.isBlank(response) && response.contains("\"status\":\"running\"")) {
                            	 ctx.changeJobData(JobStatusEnum.EXECUTING, resultId + " not completed yet. Try later. Current response is: "+response);
                                 return JobConstants.TASKSTATUS.IN_FLIGHT;
                             }else if (!StringUtils.isBlank(response) && response.contains("\"status\":\"completed\"")) {
                            	 ctx.changeJobData(JobStatusEnum.EXECUTING,
                                         resultId + " completed with result " + response, 100000);
                            	 LOG.INFO(this, "minios: " + ethip + ", first line response: " + response);
                            	 resp = response;
                            	 break;
                             }
                             
                             MiniOSIPMITool miniostool = new MiniOSIPMITool(lomIP, ethip);

                    		 response = miniostool.sshMiniosExec(command,args,10,false);    
                    		 
                             if (!StringUtils.isBlank(response) && response.contains("\"status\":\"running\"")) {
                            	 ctx.changeJobData(JobStatusEnum.EXECUTING, resultId + " not completed yet. Try later. Current response is: "+response);
                                 return JobConstants.TASKSTATUS.IN_FLIGHT;
                             }else if (!StringUtils.isBlank(response) && response.contains("\"status\":\"completed\"")) {
                            	 ctx.changeJobData(JobStatusEnum.EXECUTING,
                                         resultId + " completed with result " + response, 100000);
                            	 LOG.INFO(this, "minios: " + ethip + ", second line response: " + response);
                            	 resp = response;
                            	 break;
                             }else {
                            	 ctx.changeJobData(JobStatusEnum.EXECUTING,
                                         resultId + " check status: " + response);
                             }
                    	}
                    	exitcode = bmc.miniosCommand(ethip, "local_async_get", resultId, "exitcode");
                    	

						if (!StringUtils.isBlank(exitcode)) {
							try {
								if(!usingSalt){
									exitcode = exitcode.substring(1, exitcode.length()-3);
								}
								int code = Integer.parseInt(exitcode);
								ctx.changeJobData(JobStatusEnum.EXECUTING,
										resultId + " completed with exit code " + code);
								break;
							} catch(Exception e){
								ctx.changeJobData(JobStatusEnum.EXECUTING, resultId + " not completed yet. Try later");
								return JobConstants.TASKSTATUS.IN_FLIGHT;
							}
						}
						retry++;
						Thread.sleep(5000);

					}
					if (StringUtils.isBlank(exitcode) && StringUtils.isBlank(resp)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, resultId + " not completed yet. Try later");
						return JobConstants.TASKSTATUS.IN_FLIGHT;
					}

					retry = 0;
					if(StringUtils.isBlank(resp)){
						while (retry < retryLimit) {
							resp = bmc.miniosCommand(ethip, "local_async_get", resultId, "log");

							if (!StringUtils.isBlank(resp)) {
								break;
							} else {
								retry++;
								Thread.sleep(5000);
							}
						}
					}

					if (StringUtils.isBlank(resp)) {
						ctx.changeJobData(JobStatusEnum.ERROR,
								"Failed to check hw validation test log");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
						jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, "Failed to check hw validation test log");
						ctx.setResult(jsonResult);
						return JobConstants.TASKSTATUS.ERROR;
					}
					else if (resp.trim().startsWith("[Failure]")) {
						ctx.changeJobData(JobStatusEnum.ERROR, "Failed to execute hw validation test with response [" + resp + "]");
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
						jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, "Failed to execute hw validation test with response [" + resp + "]");
						ctx.setResult(jsonResult);
						return JobConstants.TASKSTATUS.ERROR;
					} else {

						resp = resp.replace("\\\"", "\"");
						String errorDetail = "";
						//if disk_error is set to true, will parse response to see the error detail and decide whether it really has hardware issue
						try{
							jsonResult.put(JobConstants.HWVALIDATION_CPU_PERF_ERROR, "PASS");
							if(StringUtils.isNotBlank(sku)){
								float score = -1;
								score = cpuPerfError(resp);
								if(score>=0) {
									float b = SkuPerformanceBaselineDAO.instance().findLinpackScore(sku);
									if(score>b && !StringUtils.equalsIgnoreCase(sku, "P2G6-DELL-C6420-CFG") && !StringUtils.equalsIgnoreCase(sku, "P2G6-SMC-6029TP-CFG")){
										SkuPerformanceBaselineDAO.instance().updateLinpackScore(sku, score);
									}

									if(StringUtils.equalsIgnoreCase(sku, "BD1G4-DELL-DCS8420G-CFG")){
										b = 360;
									}

									if(b*0.6>score && !StringUtils.startsWithIgnoreCase(sku, "HA")){
										AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.CPU, "linpack flop score("+score+") much lower than normal("+b+")", "linpack_test", "1");
										errorDetail+="linpack flop score("+score+") much lower than normal("+b+"). ";
										jsonResult.put(JobConstants.HWVALIDATION_CPU_PERF_ERROR, "linpack flop score("+score+") much lower than normal("+b+")");
									}else{
										AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.CPU, "linpack_test", true);
									}
								}
							}
						}catch(Exception e){
							LOG.ERROR(this, "update cpu fault to ahfdb error: "+e.getMessage());
						}

						try{
							jsonResult.put(JobConstants.HWVALIDATION_DISK_RW_ERROR, "PASS");
							if(diskRWTestError(resp)) {
								errorDetail += summarizeDiskRWTestResp(resp);
								String diskerror = summarizeDiskRWTestResp(resp);
								if(StringUtils.isNotBlank(diskerror)){
									jsonResult.put(JobConstants.HWVALIDATION_DISK_RW_ERROR, diskerror);
									AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.DISK, "disk rwtest failed. "+diskerror, "disk_rwtest", "1");
								}
							}else{
								AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.DISK, "disk_rwtest", true);
							}
						}catch(Exception e){
							LOG.ERROR(this, "update disk fault to ahfdb error: "+e.getMessage());
						}


						try{
							String diskSpeedInfo = summarizeDiskRWTestSpeedResp(resp);
							LOG.INFO(this, "diskSpeedInfo from resp: "+diskSpeedInfo);
							if(StringUtils.isNotBlank(diskSpeedInfo)){
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Disk read speed test result detected: "+diskSpeedInfo);
							}
						}catch(Exception ignore){}


						try{
							jsonResult.put(JobConstants.HWVALIDATION_GPU_ERROR, "PASS");
							if(gpuTestError(resp)) {
								errorDetail += summarizeGPUTestResp(resp);
								String gpuerror = summarizeGPUTestResp(resp);
								if(StringUtils.isNotBlank(gpuerror)){
									jsonResult.put(JobConstants.HWVALIDATION_GPU_ERROR, gpuerror);
									AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.GPU, "gpu test result. "+gpuerror, "gpu_test", "1");
								}
							}else{
								AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.GPU, "gpu_test", true);
							}
						}catch(Exception e){
							LOG.ERROR(this, "update disk fault to ahfdb error: "+e.getMessage());
						}


						try{
							jsonResult.put(JobConstants.HWVALIDATION_NVME_ERROR, "PASS");
							if(nvmeTestError(resp)) {
								errorDetail += summarizeNvmeTestResp(resp);
								String nvmeerror = summarizeNvmeTestResp(resp);
								if(StringUtils.isNotBlank(nvmeerror)){
									jsonResult.put(JobConstants.HWVALIDATION_NVME_ERROR, nvmeerror);
									AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.DISK, "nvme test result. "+nvmeerror, "nvme_test", "1");
								}
							}else{
								AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.DISK, "nvme_test", true);
							}
						}catch(Exception e){
							LOG.ERROR(this, "update disk fault to ahfdb error: "+e.getMessage());
						}


						try{
							String lifeUsed = getDiskPercentageUsed(resp);
							LOG.INFO(this, "life percentage used>>>"+lifeUsed);
							if(StringUtils.equalsIgnoreCase(sku, "P5G7-SMC-1029U-CFG")){
								JSONArray diskLifes = JSONArray.fromObject("["+lifeUsed+"]");
								for(int i=0; i<diskLifes.size(); i++) {
									try {
										JSONObject life = (JSONObject)diskLifes.get(i);
										String disk = life.getString("disk");
										int used = -1;
										try{
											used = Integer.parseInt(life.getString("percentage used"));
										}catch(Exception ignore) {}
										DBAccess.update("REPLACE INTO reparo_asset_disk_life_used (asset_id, rack_id, sku, disk_id, life_used) values ('"+asset+"','"+rackId+"','"+sku+"','"+disk+"',"+used+")");
									}catch(Exception ignore) {}
								}
							}

						}catch(Exception e){
							LOG.ERROR(this, "update life percentage used error: "+e.getMessage());
						}
                        /*
                        try{
                        	
                        	if(NetworkUtil.ping(ethip, 1)){
                        		if(!NetworkUtil.pingStabilityCheck(ethip, 50)){
                        			AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.NIC, ethip+" is pingable but has package loss. Could be netwk/nic/cable issue.", "ping_package_test", "1");
                        		}else{
                        			AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.NIC, "ping_package_test", true); 
                        		};
                        		
                        	}
                        }catch(Exception e){
                        	LOG.ERROR(this, "update nic fault to ahfdb error: "+e.getMessage());
                        }*/
                        
                        try{
	                        jsonResult.put(JobConstants.HWVALIDATION_DISK_ERROR, "PASS");
	                        jsonResult.put(JobConstants.HWVALIDATION_RAID_ERROR, "PASS");
                        	boolean diskError = diskError(resp);
	                        if(diskError && !(jsonInput.containsKey(JobConstants.CLEAN) && StringUtils.equalsIgnoreCase("temp",jsonInput.getString(JobConstants.CLEAN)))) {
	                        	String diskErrorDetail =  summarizeDiskResp(resp);
	                            errorDetail += diskErrorDetail;
	                            if(StringUtils.containsIgnoreCase(diskErrorDetail, "overtemp error")) {
		                            jsonResult.put(JobConstants.HWVALIDATION_RAID_ERROR, diskErrorDetail);
	                            	AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.RAID, "raid temperature check failed. "+diskErrorDetail, "smart_test", "1");
	                            }else if(StringUtils.isNotBlank(diskErrorDetail)){
		                            jsonResult.put(JobConstants.HWVALIDATION_DISK_ERROR, diskErrorDetail);
	                    			AssetHWFaultsDAO.instance().addFault(asset, FaultComponent.DISK, "disk smart check failed. "+diskErrorDetail, "smart_test", "1");
	                    		}
	                        }else{
	                        	AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.RAID, "smart_test", true);
	                        	AssetHWFaultsDAO.instance().closeFault(asset, FaultComponent.DISK, "smart_test", true);            
	                        }
                        }catch(Exception e){
                        	LOG.ERROR(this, "update disk fault to ahfdb error: "+e.getMessage());
                        }
                        boolean success = errorDetail.equals("") ? true:false;
                        if(success) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Response: PASS");
                        } else {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, "Response: " + errorDetail);
                            jsonResult.put(JobConstants.REASON, "hw validation test failed. "+errorDetail);
                        }
						jsonResult.put(JobConstants.SCRIPT_RECORD, resp);
                        jsonResult.put(JobConstants.HWValidation_RESULT, resp);
                        jsonResult.put(JobConstants.HWVALIDATION_PASS, success);
                        jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, errorDetail);

                        
                        LOG.DEBUG(this, "origin script response is " + resp);
                        ctx.setResult(jsonResult);
                        
//                        try {
//                            Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(asset, false);
//                            if(ticket != null) {
//                                String ticketId = ticket.get(StateConstants.ID);
//                                TraceService.getService().addAttachment(ticketId, "hw-validation.log", resp, "1", false);
//                                LOG.INFO(this, "upload hw validation log for " + asset + " to ticket " + ticketId);
//                            }
//                        } catch (Exception e) {
//                            LOG.ERROR(this, "error happens during upload log to trace ticket");
//                        }
                        
                        try {
                            MongoReparoLogfileDao.getInstance().createEntry(asset, rackId, "hw-validation", success ? "" : "hw validation failed", resp, success, null);
                        } catch (Exception e) {
                            LOG.ERROR(this, "error happens during write log to mongodb");
                        }
                        
                        return JobConstants.TASKSTATUS.COMPLETED;
                    }
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "No IP for ETHMAC " + bmc.getETHMAC());
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
                    jsonResult.put(JobConstants.HWVALIDATION_SUMMARY, "No IP for ETHMAC " + bmc.getETHMAC());
                    ctx.setResult(jsonResult);
                    
                    return JobConstants.TASKSTATUS.ERROR;
                }

                
            } catch (Exception xe) {
                String instanceOpMsg = "Exception checking hwvalidtion result: " + asset;
                LOG.ERROR(this, xe, instanceOpMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, instanceOpMsg);
                
                return JobConstants.TASKSTATUS.ERROR;
            }
        } finally {
            rt.stop();
        }
    }
    
    public String getsolactivatelog(String rackid, String assetid, String logFile, boolean close) {
        try {
            // Post call to the host
            if (StringUtils.isBlank(logFile)) {
                LOG.INFO(this, "No logFile passed to sol deactivate");
                return null;
            }
            String targetHost = (String) CacheManager.getInstance().get(logFile);
            if (StringUtils.isBlank(targetHost)) {
                LOG.INFO(this, "Target host not found in cache for logFile: " + logFile);
                return null;
            }
            LOG.INFO(this, "Log file for: " + logFile + " at instance: " + targetHost);
            final JSONObject request = new JSONObject();
            StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
            stEntity.setContentType("application/json");
            String url = "http://" + targetHost + ":8080/reparo/utilities/getsolactivatelog/" + rackid + "/" + assetid + "/"
                    + logFile + "/" + (close?"close":"refresh");
                String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
                String response = NetworkUtil.perform(url, stEntity, NetworkUtil.OpType.GET,
                    null, null, null, null, tfToken, null,
                    NetworkUtil.POST_TIMEOUT, true);

            if (!StringUtils.isBlank(response)) {
                LOG.DEBUG(this, "Resp:" + response);
                JSONObject resp = JSONObject.fromObject(response);
                if (resp.containsKey("status")) {
                    JSONObject statusObj = resp.getJSONObject("status");
                    if (statusObj.containsKey("statusCode")) {
                        if (PaasStatus.OK != statusObj.getInt("statusCode")) {
                            LOG.ERROR(this, statusObj.containsKey("message") ? statusObj.getString("message")
                                    : "None");
                        } else {
                            String result = statusObj.containsKey("message") ? statusObj.getString("message")
                                    : null;
                            LOG.DEBUG(this, "get sol activation log complete for asset: " + assetid+">>>"+result);
                            return result;
                        }
                    }
                }
            }

        } catch (Exception e) {
            LOG.ERROR(this, "Failed deactivating sol: " + e.getMessage());
        }
        return null;

    }
    
    private boolean diskError(String resp) {
    	return resp.contains("\"disk_error\":true");
        
    }
    
    private boolean diskRWTestError(String resp) {
    	return resp.contains("\"disk read write test result\"") && !resp.contains("\"disk read write test result\":\"all disks passed\"");        
    }
    
    private boolean gpuTestError(String resp) {
    	return resp.contains("\"gpu test result\":\"gpu test failed");        
    }
    
    private boolean nvmeTestError(String resp) {
    	return resp.contains("\"nvme test result\":\"nvme test failed");        
    }
    
    private float cpuPerfError(String resp) {
        Pattern pattern = Pattern.compile(".*\\{\"linpack_score\":\"([0-9]*\\.?[0-9]+)\"\\}.*", Pattern.DOTALL);
        Matcher matcher = pattern.matcher(resp);
        float v=-1;
        if(matcher.matches()){
        	String number = matcher.group(1);        	
        	try{
        		v = Float.parseFloat(number);
        	}catch(Exception ignore){}        	
        }
        return v;
    }
    
    private boolean memError(String resp) {
        return resp.contains("\"mem_error\":true");
    }
    
    public String summarizeDiskRWTestResp(String resp) {    	
        String errorMessage = "";
        try {
            Pattern pattern = Pattern.compile("\"disk read write test result\":\"(.*?)\"", Pattern.DOTALL);
            Matcher m = pattern.matcher(resp);
            if (m.find()) {
                errorMessage = m.group(1)+". ";
            }
        }catch(Exception ignore){}
        LOG.DEBUG(this, "summarizeDiskRWTestResp match " + errorMessage);
        return errorMessage;
    }
    
    
    public String summarizeDiskRWTestSpeedResp(String resp) {    	
        String speedMessage = "";
        try {
            Pattern pattern = Pattern.compile("\"disk read write test all passed speeds\":\"(.*?)\"", Pattern.DOTALL);
            Matcher m = pattern.matcher(resp);
            if (m.find()) {
            	speedMessage = m.group(1)+". ";
            }
        }catch(Exception ignore){}        
        return speedMessage;
    }
    
    public String summarizeGPUTestResp(String resp) {    	
        String errorMessage = "";
        try {
            Pattern pattern = Pattern.compile("\"gpu test result\":\"(.*?)\"", Pattern.DOTALL);
            Matcher m = pattern.matcher(resp);
            if (m.find()) {
                errorMessage = m.group(1)+". ";
            }
        }catch(Exception ignore){}
        LOG.DEBUG(this, "summarizeGPUTestResp match " + errorMessage);
        return errorMessage;
    }
    
    
    public String summarizeNvmeTestResp(String resp) {    	
        String errorMessage = "";
        try {
            Pattern pattern = Pattern.compile("\"nvme test result\":\"(.*?)\"", Pattern.DOTALL);
            Matcher m = pattern.matcher(resp);
            if (m.find()) {
                errorMessage = m.group(1)+". ";
            }
        }catch(Exception ignore){}
        	LOG.DEBUG(this, "summarizeNvmeTestResp match " + errorMessage);
        return errorMessage;
    }
    
    public String getDiskPercentageUsed(String resp) {    	
        String info = "";
        try {
            Pattern pattern = Pattern.compile("\"life_used\":\\[(.*?)\\]", Pattern.DOTALL);
            Matcher m = pattern.matcher(resp);
            if (m.find()) {
            	info = m.group(1);
            }
        }catch(Exception ignore){}
        return info;
    }
    
    
    public String summarizeDiskResp(String resp) {
        String result = "";
        String errorMessage = "";
        try {
            Pattern pattern = Pattern.compile("\"disk_error_detail\":(\\[.*?\\],)", Pattern.DOTALL);
            Matcher m = pattern.matcher(resp);
            while (m.find()) {
                errorMessage = m.group(1);
            }
            if(StringUtils.isBlank(errorMessage)) {
            	//for compatible
            	pattern = Pattern.compile("\"disk_error_detail\":\"(.*?)\"", Pattern.DOTALL);
            	m = pattern.matcher(resp);
            	while (m.find()) {
                     errorMessage = m.group(1);
                 }
            	result = errorMessage;
            } else {
            	 result = errorMessage.substring(0, errorMessage.length() - 1);
            }
           
        } catch (Exception e) {
            LOG.ERROR(this, "Exception happens during summarize disk response");
            result = resp; // just return the full response in this case
        }
        
        return result;
    }
    
    private static String getRackId(final String assetid) {
        String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
        if(rackid == null)
            return "";
        else
            return rackid;
    }
}
