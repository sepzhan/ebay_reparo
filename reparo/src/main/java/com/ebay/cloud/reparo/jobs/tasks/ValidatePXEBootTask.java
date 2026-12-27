package com.ebay.cloud.reparo.jobs.tasks;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.*;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.workflow.engine.RestTemplateService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.db.mongo.data.ReparoLogfile;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO.FaultComponent;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.MiniOS;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMC.CONSOLEOPEATION;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.register.RegisterAssetContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

import static org.junit.Assert.assertNotNull;

public class ValidatePXEBootTask {

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ValidatePXEBootTask",
            "VALIDATE_PXE_JOB");
    public static final int TIMEOUT = PaasContext.getIntProperty("validate.pxeboot.timeout", 30) * 60;
    public static final int DELAY_CHECK_TIME = PaasContext.getIntProperty("validate.pxeboot.delay.check.time", 60); // In
    // seconds
    public static final int REG_JOB_TIMEOUT = PaasContext.getIntProperty("validate.register.asset.timeout", 120) * 60;

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidatePXEBootTask", Entity.JOB_SERVICE,
                "Verify the PXE boot job completed by verifying the MiniOS logs.");
    }

    public void soldeactivate(String rackid, String assetid, String ip, CONSOLEOPEATION opeartion) {
        try {
            // Post call to the host
            if (StringUtils.isBlank(ip)) {
                LOG.INFO(this, "No ip passed to sol deactivate");
                return;
            }
            String targetHost = (String) CacheManager.getInstance().get(ip + ".log");
            if (StringUtils.isBlank(targetHost)) {
                LOG.INFO(this, "Target host not found in cache for ip: " + ip);
                return;
            }
            LOG.INFO(this, "Log file for ip: " + ip + " at instance: " + targetHost);
            final JSONObject request = new JSONObject();
            StringEntity stEntity = new StringEntity(request.toString(), "UTF-8");
            stEntity.setContentType("application/json");
            String url = "http://" + targetHost + ":8080/reparo/utilities/soldeactivate/" + rackid + "/" + assetid + "/"
                    + ip + "/" + opeartion.toString().toLowerCase();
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
                            LOG.ERROR(this, statusObj.containsKey("errorMessage") ? statusObj.getString("errorMessage")
                                    : "None");
                        } else {
                            LOG.INFO(this, "Sol deactivation complete for ip: " + ip);
                        }
                    }
                }
            }

        } catch (Exception e) {
            LOG.ERROR(this, "Failed deactivating sol: " + e.getMessage());
        }

    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        JobConstants.TASKSTATUS resultStatus = JobConstants.TASKSTATUS.UNKNOW;

        JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PXE_BOOT);
        jsonResult.put(JobConstants.JOBID, "");
        ctx.setResult(jsonResult);
        final String target = jsonInput.getString(JobConstants.TARGETS);

        try {
            rt.start();
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                resultStatus = JobConstants.TASKSTATUS.ERROR;
                return resultStatus;
            }
            String rackid = "";
            if (jsonInput.containsKey(JobConstants.PARENT)) {
                rackid = jsonInput.getString(JobConstants.PARENT);
            } else if (jsonResult.containsKey(JobConstants.PARENT)) {
                rackid = jsonResult.getString(JobConstants.PARENT);
            }
            String serialnum = jsonInput.containsKey(JobConstants.SERIAL_NUM)
                    ? jsonInput.getString(JobConstants.SERIAL_NUM)
                    : "";
            if (StringUtils.isBlank(serialnum)) {
                serialnum = jsonResult.containsKey(JobConstants.SERIAL_NUM) ? jsonResult.getString(JobConstants.SERIAL_NUM) : "";
            }

            boolean isspctrigger = jsonResult.containsKey(JobConstants.SPC_TRIGGER)
                    ? jsonResult.getBoolean(JobConstants.SPC_TRIGGER) : false;
            LOG.DEBUG(this, "is spc triggerred " + isspctrigger);

            String miniOsLastUpdated = "";
            if (jsonResult.containsKey(JobConstants.ACTIVATE_TIME_MST)) {
                miniOsLastUpdated = jsonResult.getString(JobConstants.ACTIVATE_TIME_MST);
            }

            String cos = "";
            if (jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)) {
                cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
            }
            try {
                MiniOS miniOs = new MiniOS(rackid, serialnum, cos, false);
                EntityResult result = StateServer.getInstance().rack(rackid, false, StateServer.SOURCE.DEFAULT);
                Entity rack = result.getSingle();
                if (rack == null) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "Failure retrieving state for: " + rackid + " / " + target);
                    resultStatus = JobConstants.TASKSTATUS.ERROR;
                    return resultStatus;
                }
                boolean stratusrack = Validator.isStratusRack(rack.get(StateConstants.OWNER));
                result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
                Entity asset = result.getSingle();
                if (asset == null) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "Failure retrieving state for: " + rackid + " / " + target);
                    resultStatus = JobConstants.TASKSTATUS.ERROR;
                    return resultStatus;
                }

                String lomip = jsonResult.containsKey(StateConstants.LOMIP) ? jsonResult.getString(StateConstants.LOMIP) : null;
                LOG.INFO(this, "try to refresh console log for asset :" + target);
                //soldeactivate(rackid, target, lomip, CONSOLEOPEATION.REFRESH);
                FaultReport report = new FaultReport(rack, asset, null, 0, false, false, false);
                boolean bootedIntoMinios = false;
                String jobid = "";
                String pxelog = null;
//                JSONObject userData = StateServer.getInstance().getReparoUserData(target);
//                if (null != userData) {
//                    LOG.INFO(this, "verify pxe result from  installsvct [" + target + "]");
//                    JSONObject pxeConsoleLog = userData.getJSONObject("latest_pxebootlog");
//                    if (null != pxeConsoleLog) {
//                    	if(pxeConsoleLog.containsKey("details")){
//                    		pxelog = pxeConsoleLog.getString("details");                    		
//                    	}
//                        if (pxeConsoleLog.containsKey("result")) {
//                            long latestActiveTime = pxeConsoleLog.getLong("time");
//                            long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
//                            LOG.INFO(this, "task active time is " + activateTime + " ,latest reported time :" + latestActiveTime / 1000);
//                            if (latestActiveTime / 1000 > activateTime) {
//                            	String consolelogUrl = PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com") + "/reparo/utilities/consolelog/" + target;
//                            	if(pxeConsoleLog.getBoolean("result")){
//                            		bootedIntoMinios = true;           
//                            		AssetHWFaultsDAO.instance().closeFault(target, null, "pxeboot_test", true);
//                                    ctx.changeJobData(JobStatusEnum.EXECUTING,
//                                            "PXE boot successful, minios console log can be found at :" + consolelogUrl);
//                                    resultStatus = JobConstants.TASKSTATUS.COMPLETED;
//                            	}else{                            		                            		
//                                    ctx.changeJobData(JobStatusEnum.EXECUTING,
//                                            "PXE boot minios console log can be found at :" + consolelogUrl);                                    
//                            	}
//                                
//                            }
//
//                        }
//                    }
//                }
                
                
                ReparoLogfile log = MongoReparoLogfileDao.getInstance().readLatestLogByAssetIdAndType(target, "pxe-boot");
				if(log!=null) {
					pxelog = log.getDetail();
					long latestActiveTime = log.getCreateDate().getTime();
                    long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));

                    LOG.INFO(this, "task active time is " + activateTime + " ,latest reported time :" + latestActiveTime / 1000);
					if (latestActiveTime / 1000 > activateTime) {
						String consolelogUrl = PaasContext.getProperty("reparo.uri", "https://reparo.stratus.ebay.com")
								+ "/reparo/utilities/consolelog/" + target;
						if (log.isSuccess()) {
							bootedIntoMinios = true;
							AssetHWFaultsDAO.instance().closeFault(target, null, "pxeboot_test", true);
							ctx.changeJobData(JobStatusEnum.EXECUTING,
									"PXE boot successful, minios console log can be found at :" + consolelogUrl);
							resultStatus = JobConstants.TASKSTATUS.COMPLETED;
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING,
									"PXE boot minios console log can be found at :" + consolelogUrl);
						}

					}

				}
				
				
                if (!bootedIntoMinios) {
                    if (!isspctrigger) {
                        String lastUpdatedLink = miniOs.getLogDir(null, false);
                        if (StringUtils.isNotBlank(lastUpdatedLink)) {
                            LOG.INFO(this, "verify pxe result from  installsvc ,lastupdated link is for asset [" + target + "] is : " + lastUpdatedLink);
                            String lastUpdated = lastUpdatedLink.substring(0, lastUpdatedLink.length() - 1);
                            if (miniOsLastUpdated.compareTo(lastUpdated) <= 0) {
                                if (miniOs.processResponseLog(report, lastUpdatedLink, true)) {
                                    bootedIntoMinios = true;
                                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                                            "PXE boot successful: Rack is " + (stratusrack ? "" : "not") + " a stratus rack."
                                                    + " The Mini OS log can be found at "
                                                    + miniOs.getMiniOSURL(lastUpdatedLink, true));
                                    resultStatus = JobConstants.TASKSTATUS.COMPLETED;
                                }
                            }
                        }
                        if (!bootedIntoMinios) {
                            LOG.INFO(this, "verify pxe result from Reparo side for asset [" + target + "]");
                            if (miniOs.processResponseLogOfSpc(report, miniOsLastUpdated)) {
                                jobid = report.getStatus("minios_iaasjobid");
                                bootedIntoMinios = true;
                                ctx.changeJobData(JobStatusEnum.EXECUTING,
                                        "PXE boot successful validated from reparo side.Triggerred asset registration Job id:"
                                                + jobid);
                                resultStatus = JobConstants.TASKSTATUS.COMPLETED;
                            }
                        }

                    } else {
                        if (miniOs.processResponseLogOfSpc(report, miniOsLastUpdated)) {
                            bootedIntoMinios = true;
                            jobid = report.getStatus("minios_iaasjobid");
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                    "PXE boot successful,triggerred asset registration Job id:" + jobid);
                            resultStatus = JobConstants.TASKSTATUS.COMPLETED;
                        }

                    }
                    //add one more check to see if the Forman has tried to trigger the RAJ
                    if (!bootedIntoMinios) {
                        LOG.DEBUG(this, "verify pxe result from dhcp side for asset [" + target + "]");
                        String assetMac = asset.contains(StateConstants.ETHMAC) ? asset.get(StateConstants.ETHMAC) : "";
                        String fqdn = asset.contains(StateConstants.FQDN) ? asset.get(StateConstants.FQDN) : "";
                        LOG.DEBUG(this, "asset mac : " + assetMac);
                        LOG.DEBUG(this, "fqdn : " + fqdn);
                        if (StringUtils.isNotBlank(assetMac) && StringUtils.isNotBlank(fqdn) && StringUtils.isNotBlank(rackid)) {
                            String az = rackid.substring(0, 3);
                            LOG.DEBUG(this, "az : " + az);
                            if (StringUtils.isNotBlank(az)) {
                                assetMac = assetMac.replace(":", "").toLowerCase();
                                az = az.toLowerCase();
                                String dhcpCheckUrl = "https://spc.vip." + az + ".ebay.com/hooks/mac" + assetMac + ".reported";
                                LOG.DEBUG(this, "url : " + dhcpCheckUrl);
                                RestTemplateService restTemplateService = new RestTemplateService();
                                try {
                                    ResponseEntity<String> responseEntity = restTemplateService.exchange(dhcpCheckUrl, HttpMethod.GET, null, String.class);
                                    HttpStatus statusCode = responseEntity.getStatusCode();
                                    LOG.DEBUG(this, "statusCode : " + statusCode);
                                    if (HttpStatus.OK.equals(statusCode)) {
                                        String body = responseEntity.getBody();

                                        LOG.DEBUG(this, "body : " + body);
                                        JSONObject jsonBody = JacksonUtil.readValue(body, JSONObject.class);
                                        if (jsonBody != null) {
                                            String timeStamp = jsonBody.getJSONObject("registerAssetResponse").getString("timestamp");
                                            String jobTime = getGMTTimeFromTimestamp(timeStamp);
                                            LOG.DEBUG(this, "jobTime : " + jobTime);
                                            LOG.DEBUG(this, "miniOsLastUpdated : " + miniOsLastUpdated);
                                            LOG.DEBUG(this, "miniOsLastUpdated.compareTo(jobTime) : " + miniOsLastUpdated.compareTo(jobTime));
                                            if (miniOsLastUpdated.compareTo(jobTime) <= 0) {
                                                bootedIntoMinios = true;
                                                ctx.changeJobData(JobStatusEnum.EXECUTING,
                                                        "PXE boot successful validated from dhcp side. details can be found in :" + dhcpCheckUrl);
                                                resultStatus = JobConstants.TASKSTATUS.COMPLETED;
                                            }
                                        }
                                    }
                                } catch (RestClientException ex) {
                                    if (ex instanceof ResourceAccessException) {
                                        LOG.DEBUG("Unable to reach the requested address.", ex.getMessage());
                                    } else if (ex instanceof HttpStatusCodeException) {
                                        // Exception thrown when an HTTP 4xx or 5xx is received.
                                        HttpStatusCodeException hsce = (HttpStatusCodeException) ex;
                                        String body = hsce.getResponseBodyAsString();
                                        LOG.DEBUG(this, "Http request failure. status code : " + hsce.getStatusCode() + " body : " + body);
                                    } else {
                                        LOG.DEBUG(this, "Http request failure. " + ex.getMessage());
                                    }
                                }catch (Exception e){
                                    LOG.DEBUG(this, "Http request failure. " + e.getMessage());
                                }
                            }
                        }
                    }
                    if(!bootedIntoMinios) {
                        BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
                                asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
                        String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
		                if(StringUtils.isNotBlank(lomIP)){
		                	bmc.setLomIp(lomIP);
		                }
                        boolean isInMiniOS = bmc.inMinios(false, true);
                        if(isInMiniOS) {
                            bootedIntoMinios = true;
                            ctx.changeJobData(JobStatusEnum.EXECUTING,
                                    "PXE boot successful validated from salt");
                        }
                    }
                    if (!bootedIntoMinios) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "Validation of PXE Boot in progress; awaiting boot into minios");
                        resultStatus = checkTimeout(ctx, pxelog);
                        return resultStatus;
                    } else {
                        AssetHWFaultsDAO.instance().closeFault(target, null, "pxeboot_test", true);
                    }
                }
                jsonResult = ctx.getJsonResult();
                if (ctx instanceof RegisterAssetContext) {
                    if (((RegisterAssetContext) ctx).isPxeEnabled()) {
                        jsonResult.put(JobConstants.JOBID, jobid);
                        jsonResult.put(JobConstants.JOB_TYPE, JobConstants.PXE_BOOT_WHEN_REGISTERASSET);
                        jsonResult.put(JobConstants.ACTIVATE_TIME, new Date().getTime() / 1000);
                        jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, REG_JOB_TIMEOUT);
                    }
                }

                ctx.setResult(jsonResult);
                //soldeactivate(rackid, target, lomip, CONSOLEOPEATION.CLOSE);
                resultStatus = JobConstants.TASKSTATUS.COMPLETED;
                return resultStatus;

            } catch (Exception xe) {
                String validateJobMsg = "Exception in PXE boot job";
                LOG.ERROR(this, validateJobMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, validateJobMsg);
                resultStatus = JobConstants.TASKSTATUS.ERROR;
                return resultStatus;
            }

        } finally {

            switch (resultStatus) {

                case ERROR:
                case TIMEOUT:
                case CANCELLED:
                case UNKNOW:
                    removeSkipLockMark(target);
                    // PXEResetTask.rollbackVlanForIronicVrfNodeAfterPXE(ctx, target);
                    break;
                case COMPLETED:
                    removeSkipLockMark(target);
                    // PXEResetTask.rollbackVlanForIronicVrfNodeAfterPXE(ctx, target);
                    break;

                default:
                    break;
            }

            rt.stop();
        }
    }

    private JobConstants.TASKSTATUS checkTimeout(JobContext ctx, String log) throws Exception {
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        boolean isspctrigger = jsonResult.containsKey(JobConstants.SPC_TRIGGER)
                ? jsonResult.getBoolean(JobConstants.SPC_TRIGGER) : false;
        String rackid = "";
        if (jsonInput.containsKey(JobConstants.PARENT)) {
            rackid = jsonInput.getString(JobConstants.PARENT);
        } else if (jsonResult.containsKey(JobConstants.PARENT)) {
            rackid = jsonResult.getString(JobConstants.PARENT);
        }
        final String target = jsonInput.getString(JobConstants.TARGETS);

        final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
        if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
        	try{
	        	if(StringUtils.isNotBlank(log)){
	        		String tail = log;
	        		if(tail.length()>500){
	        			tail=tail.substring(tail.length()-500);
	        		}
	        		String detectedPattern = null;
	        		boolean isHW = false;
	        		if(StringUtils.containsIgnoreCase(tail, "Pre-memory SB Initialization")){
	        			detectedPattern = "Pre-memory SB Initialization";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.MEMORY, "pxeboot blocked on 'Pre-memory SB Initialization'", "pxeboot_test", "1");
	        			isHW = true;
	        		}else{
	        			AssetHWFaultsDAO.instance().closeFault(target, FaultComponent.MEMORY, "pxeboot_test", true);
	        		}
	        		
	        		if(StringUtils.containsIgnoreCase(tail, "EFI_ERROR")){
	        			detectedPattern = "EFI_ERROR";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.OTHER, "'EFI_ERROR' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}else if(StringUtils.containsIgnoreCase(log, "detected an exception during the UEFI pre-boot")){
	        			detectedPattern = "detected an exception during the UEFI pre-boot";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.OTHER, "'exception during the UEFI pre-boot' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}else if(StringUtils.containsIgnoreCase(log, "kernel panic")){
	        			detectedPattern = "kernel panic";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.OTHER, "'kernel panic' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}else if(StringUtils.containsIgnoreCase(log, "blocked for more than 120 seconds")){
	        			detectedPattern = "blocked for more than 120 seconds";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.OTHER, "'blocked for more than 120 seconds' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}else if(StringUtils.containsIgnoreCase(log, "ECC errors were detected on the RAID controller")){
	        			detectedPattern = "ECC errors were detected on the RAID controller";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.OTHER, "'RAID: ECC errors were detected on the RAID controller' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}else if(StringUtils.containsIgnoreCase(log, "The DIMM on the controller needs replacement")){
	        			detectedPattern = "The DIMM on the controller needs replacement";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.OTHER, "'RAID: The DIMM on the controller needs replacement' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}else{
	        			AssetHWFaultsDAO.instance().closeFault(target, FaultComponent.OTHER, "pxeboot_test", true);
	        		}
	        		
	        		/*else if(StringUtils.containsIgnoreCase(log, "The battery hardware is missing or malfunctioning")){
	        			detectedPattern = "The battery hardware is missing or malfunctioning";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.RAID, "'The battery hardware is missing or malfunctioning' detected in pxeboot log", "pxeboot_test", "1");
	        			isHW = true;
	        		}*/
	        		if(StringUtils.containsIgnoreCase(tail, "Foreign configuration(s) found on adapter")){
	        			detectedPattern = "Foreign configuration(s) found on adapter";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.RAID, "'RAID: Foreign configuration(s) found on adapter' detected in pxeboot log", "pxeboot_test", "1");
	        			jsonResult.put(JobConstants.RAID_LOGICALFIX, true);	            	
		    			ctx.setResult(jsonResult);
	        			isHW = true;
	        		}else if(StringUtils.containsIgnoreCase(log, "Press any key to enter the configuration utility") && StringUtils.containsIgnoreCase(log, "check the cables and ensure that all drives are present") && StringUtils.containsIgnoreCase(log, "RAID")){
	        			detectedPattern = "Raid Press any key to enter the configuration utility";
	        			AssetHWFaultsDAO.instance().addFault(target, FaultComponent.RAID, "'RAID: check the cables and ensure that all drives are present. Press any key to enter the configuration utility' detected in pxeboot log. Please dispatch for onsite tech to crash cart and check for failed/misconfigured drives in Raid BIOS configuration utility which is only available locally and is preventing booting into minios.", "pxeboot_test", "1");
	        			isHW = true;
	        		}else{
	        			AssetHWFaultsDAO.instance().closeFault(target, FaultComponent.RAID, "pxeboot_test", true);
	        		}
	        		
	        		
	        		
	        		if(!isHW){
	        			if(StringUtils.containsIgnoreCase(log, "No media detected. Boot Failed: PXE") || StringUtils.containsIgnoreCase(log, "Media test failure, check cable PXE") || StringUtils.containsIgnoreCase(log, "[Link:down,") 
		        				|| StringUtils.containsIgnoreCase(tail, "grub") || StringUtils.containsIgnoreCase(log, "CentOS Linux") || StringUtils.containsIgnoreCase(log, "BootingfromHarddriveC") 
		        				|| StringUtils.containsIgnoreCase(tail, "Nobootdeviceavailable") || StringUtils.containsIgnoreCase(tail, "Done Booting...")){
		        			detectedPattern = "ETH0_CABLE_ISSUE";
		        			jsonResult.put(JobConstants.ETH0_CABLE_ISSUE, true);	            	
			    			ctx.setResult(jsonResult);
		        		}else if((StringUtils.containsIgnoreCase(tail, "DHCP.") && StringUtils.containsIgnoreCase(tail, ".|")) || StringUtils.containsIgnoreCase(log, "No DHCP or proxyDHCP offers were received")){
		        			detectedPattern = "No DHCP or proxyDHCP offers were received";
		    				String mfg = jsonInput.containsKey(JobConstants.MANUFACTURER)?jsonInput.getString(JobConstants.MANUFACTURER):null;
		    	            String mac = jsonInput.containsKey(JobConstants.MAC)?jsonInput.getString(JobConstants.MAC):null;
		    	            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
		    	            	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
		    	            }
		    	            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
		    	            String bmcip = jsonInput.containsKey(JobConstants.BMC_IP)?jsonInput.getString(JobConstants.BMC_IP):null;
		    	            String assetid = jsonInput.getString(JobConstants.TARGETS);
		        			rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
		    	            BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
		    	            String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
			                if(StringUtils.isNotBlank(lomIP)){
			                	bmc.setLomIp(lomIP);
			                }
			            	String dhcpIssue = bmc.detectDHCPIssueByEth0Mac();	
			            	if(StringUtils.isBlank(dhcpIssue)){
			            		dhcpIssue = "DHCP ip not available detected in pxeboot console log";
			            			
			            	}
			            	jsonResult.put(JobConstants.ETH0_DHCP_ISSUE, dhcpIssue);
			    			ctx.setResult(jsonResult);
		        		} 
	        		}	
	        		if(detectedPattern!=null){
	        			ctx.changeJobData(JobStatusEnum.EXECUTING,
	                            "Pxeboot log error pattern detected: "+detectedPattern);
	        		}
	        	}
        	}catch(Exception ignore){} 
        	
        	
        	
        	
            if (jsonResult.containsKey("attempt")) {
                int attempt = jsonResult.getInt("attempt");
                if (attempt < 1) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            isspctrigger
                                    ? "Timeout waiting for pxe boot to be completed, no asset registration triggerred.Retrying attempt "
                                    + (attempt + 1)
                                    : "Timeout waiting for pxe boot to be completed, no minos logs. Retrying attempt: "
                                    + (attempt + 1));
                    return JobConstants.TASKSTATUS.RETRY;
                } else {
                    if (PaasContext.getBooleanProperty("consolelogging.enable", false)) {
                        // Trying to deactivate sol
                        try {
                            soldeactivate(rackid, target, jsonResult.containsKey(StateConstants.LOMIP)
                                    ? jsonResult.getString(StateConstants.LOMIP) : null, CONSOLEOPEATION.CLOSE);
                        } catch (Exception e) {
                            LOG.ERROR(this, "Failed calling soldeactivate" + e.getMessage());
                        }
                    }
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            isspctrigger
                                    ? "Timeout waiting for pxe boot to be completed. PXE boot attempted "
                                    + Integer.toString(attempt + 1) + " times. "
                                    : "Timeout waiting for pxe boot to be completed. PXE boot attempted "
                                    + Integer.toString(attempt + 1) + " times. ");
                    StateServerUtil.changeHealthAndHealthStatus(target, ctx, jsonInput,
                            isspctrigger ? "Timeout waiting for pxe boot to be completed"
                                    : "Timeout waiting for pxe boot to be completed");
                    return JobConstants.TASKSTATUS.TIMEOUT;
                }
            } else {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "Timeout waiting for pxe boot to be completed.Failing the job.");
                StateServerUtil.changeHealthAndHealthStatus(target, ctx, jsonInput,
                        "Timeout waiting for pxe boot to be completed.");
                return JobConstants.TASKSTATUS.TIMEOUT;
            }
        }
        ctx.delayJob(DELAY_CHECK_TIME);
        return JobConstants.TASKSTATUS.IN_FLIGHT;
    }

    public String getGMTTime() {
        Date date = new Date();
        DateFormat df = new SimpleDateFormat("yyyy-MM-dd-HH-mm");
        df.setTimeZone(TimeZone.getTimeZone("MST"));
        return df.format(date);
    }

    private String getGMTTimeFromTimestamp(String timestamp) {
        try {
            Long timeStampLong = Long.parseLong(timestamp);
            Date date = new Date();
            date.setTime(timeStampLong);
            DateFormat df = new SimpleDateFormat("yyyy-MM-dd-HH-mm");
            df.setTimeZone(TimeZone.getTimeZone("MST"));
            return df.format(date);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void removeSkipLockMark(String assetid) {
        CacheManager cache = CacheManager.getInstance();
        if (null != cache && cache.isRunning()) {
            LOG.INFO(this, "remove lock asset mark for asset :" + assetid);
            if (null != cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE + assetid)) {
                cache.delete(JobConstants.SKIP_LOCKASSET_WHENPXE + assetid);
            }
        }
    }
}
