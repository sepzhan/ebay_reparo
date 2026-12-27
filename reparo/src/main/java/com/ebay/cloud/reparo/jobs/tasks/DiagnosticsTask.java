package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.Chassis;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.tess.TessSetStateRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO.FaultComponent;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.db.mongo.data.ReparoLogfile;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.sel.SELCollector;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthyAssetContext;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketAssigneeAccess;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketRule;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketRuleAccess;
import com.ebay.cloud.reparo.network.PortAutomationManager;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NotifyCustomerUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;


public class DiagnosticsTask {
    
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.Diagnostics", "DIAGNOSTICS");

    public static Entity describe() {
        return DescribeUtils.describeStage("DiagnosticsTask",
            Entity.JOB_SERVICE,
            "Verify that all Reparo diagnostics show the asset is now healthy. " +
            "First the asset is retrieved from CMS followed by the node server and then a diagnostics report is run on them and if there are any faults, the asset health status is set to maintenance and the faults are reported.");
    }

	private String buildFailureReason(JobContext ctx, FaultReport report) {
		String reportFault = report.getFaults();
		String reason = report.getHWFaults().equalsIgnoreCase("None") ? reportFault : report.getHWFaults();

		String hwFaultDetails = extractLatestHwFaultDetailsFromStatusUpdates(ctx);
		if (StringUtils.isNotBlank(hwFaultDetails)) {
			reason = hwFaultDetails;
		}

		if (report.needSendToVendor() && !StringUtils.containsIgnoreCase(reason, "Need send to vendor.")) {
			reason += " Need send to vendor.";
		}
		return reason;
	}

	private String extractHwFaultDetailsLine(String message) {
		if (StringUtils.isBlank(message)) {
			return "";
		}
		final String marker = "HW Faults details:";
		String[] lines = message.split("\\r?\\n|\\|");
		for (String line : lines) {
			String trimmed = line == null ? "" : line.trim();
			if (!trimmed.isEmpty() && StringUtils.containsIgnoreCase(trimmed, marker)) {
				int markerIndex = StringUtils.indexOfIgnoreCase(trimmed, marker);
				String details = trimmed.substring(markerIndex + marker.length()).trim();
				return StringUtils.isNotBlank(details) ? details : trimmed;
			}
		}
		return "";
	}

	private String extractLatestHwFaultDetailsFromStatusUpdates(JobContext ctx) {
		try {
			StatusUpdateData[] updates = ctx.getJobStateData().getStatusUpdates();
			if (updates != null) {
				for (int i = updates.length - 1; i >= 0; i--) {
					StatusUpdateData update = updates[i];
					if (update == null) {
						continue;
					}
					String matched = extractHwFaultDetailsLine(update.getStatusMessage());
					if (StringUtils.isNotBlank(matched)) {
						return matched;
					}
				}
			}
		} catch (Exception ignore) {
		}
		return "";
	}

	private String validateNetworkControllerPorts(String assetid, Entity asset) {
		String trafficMac = asset.get(StateConstants.ETHMAC);
		if (!hasLinkedPort(assetid, trafficMac)) {
			return "Traffic network controller " + trafficMac + " is not linked to a port in CMS";
		}

		String bmcMac = asset.get(StateConstants.MAC);
		if (!hasLinkedPort(assetid, bmcMac)) {
			return "BMC network controller " + bmcMac + " is not linked to a port in CMS";
		}
		return null;
	}

	private boolean hasLinkedPort(String assetid, String mac) {
		if (StringUtils.isBlank(mac)) {
			return false;
		}
		EntityResult linkedPorts = StateServer.getInstance().getNetworkPortsofAssetForNic(assetid, mac);
		return linkedPorts != null && linkedPorts.getResult() != null && !linkedPorts.getResult().isEmpty();
	}

    @lombok.Generated
    public boolean validateFaultDesc(String faultDesc, String assetid) {
        boolean faulty = true;
        if (StringUtil.isBlank(faultDesc)) {
            return false;
        }
        LOG.DEBUG(this, faultDesc);
        // For PSU, check alarm
        if (faultDesc.contains("POWER_SUPPLY")) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DATE, -7);
            String startDate = DateUtil.day(cal.getTime());
            
            try {
                LOG.DEBUG(this, "Check if any sensor alert from " + startDate);
                StorageManager faultyStorageManager = StorageFactory.createStorageManager();
                Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(Arrays.asList(assetid), Arrays.asList("sensor"), Arrays.asList("PSU"),null, startDate, null, FAULTY_ALERTS_QUERY_TYPE.ALL);
                if((null != eMap && !eMap.isEmpty()) || eMap == null){
                    LOG.INFO(this, "There is sensor alert so the faulty desc is valid");
                } else {
                    LOG.INFO(this, "There is no sensor alert so the faulty desc is not valid");
                    faulty = false;
                }
            } catch (Exception e) {
                LOG.ERROR(this, "Exception happens during fetch sensor alarm");
            }
        }
        if(StringUtils.containsIgnoreCase(faultDesc,"\"exceptionDesc\":\"HARDWARE ISSUE\"") || StringUtils.equalsIgnoreCase(faultDesc,"HARDWARE ISSUE")){
        	LOG.DEBUG(this, "hw desc is too simple, ignore");
            return false;
        }
        // For the below ones is what we trust Reparo's script except with NPD details       
        if (StringUtils.containsIgnoreCase(faultDesc,"Disk") && !StringUtils.containsIgnoreCase(faultDesc,"NPD")) {
            LOG.DEBUG(this, "For disk issue, trust Reparo's script");
            return false;
        }
        
        // For reimage issues trust Reparo's test
        if (StringUtils.containsIgnoreCase(faultDesc, "Reimage")) {
            LOG.DEBUG(this, "For reimage issue, trust Reparo's script");
            return false;
        }
        
        // For ping issues trust Reparo's test
        if (StringUtils.containsIgnoreCase(faultDesc, "pingable") || StringUtils.containsIgnoreCase(faultDesc, "down")) {
            LOG.DEBUG(this, "For ping issue, trust Reparo's script");
            return false;
        }

        return faulty;
    }
    @lombok.Generated
    public String setToExtendedBurnin(String assetid, boolean isPerfIssue){
    	try{
			if(DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,assetid) && isPerfIssue){
				boolean repeated = AssetLifeManager.getInstance().isRepeatedBreakfixOverThreshold(assetid, 30, 2);
				if(repeated){
					String id = null;
					List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
	                if(null != tickets && !tickets.isEmpty()){
	                	for(Entity ticket : tickets){
	                		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
	                			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
	                			if(!resolved){
	                				id = ticket.get(StateConstants.TICKET_ID);	
	                				break;
	                			}
	                		}
	                	}
	                }
	                if(StringUtils.isNotBlank(id)){
						id = TraceAndSnowService.getService().updateTicket(id, "Performance Validation", "set pending on to 'Performance Validation' as user repeatedly report performance issue on this asset.");
						return id;
	                }
				
				}
				
			}
    	}catch(Exception e){
    		LOG.DEBUG(this, "Error setToExtendedBurnin: "+e.getMessage());
    	}
    	return null;
    }
    @lombok.Generated
    public boolean execute(JobContext ctx, boolean bypassboot) throws Exception {

        RollingTimer rt = Task.copy();
        try {            
            rt.start();

            JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
			final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
					&& jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            final String assetid = jsonInput.getString(JobConstants.ID);
            String faultCode = jsonInput.containsKey(JobConstants.FAULT_CODE)?jsonInput.getString(JobConstants.FAULT_CODE):null;
            final String faultDesc = jsonInput.containsKey(JobConstants.FAULT_DESC)?jsonInput.getString(JobConstants.FAULT_DESC):null;
            final String rackid = jsonInput.getString(JobConstants.PARENT);
            final LCMState initialState = ctx.getLCMStatus();                        
            if(jsonResult.containsKey(JobConstants.TRIGGER_BREAKFIX) && jsonResult.getBoolean(JobConstants.TRIGGER_BREAKFIX)){
            	LOG.INFO(DiagnosticsTask.class, "disable trigger breakfix flag");
            	jsonResult.put(JobConstants.TRIGGER_BREAKFIX,false); 
            }
            EntityResponse r = new EntityResponse("asset", assetid, null, null, null);
            //r.setUser(ctx.getJobStateData().getOwner());
            int vmcount = Assets.loadAsset(r, rackid.trim(), assetid.trim(), false, false, false);
            EntityResult result = r.getResult();
            Entity asset = result.getSingle();
            if (asset == null) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found : " + assetid);
                ctx.setResult(jsonResult);
                return false;
            } 
            if (asset.getSingleChild("rack") == null) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Rack not found on asset : " + assetid);
                ctx.setResult(jsonResult);
                return false;
            }
            boolean keyDetected = false;
            boolean perfIssue = false;
            if (jsonResult.containsKey(JobConstants.WFINC_CATEGORY) && (StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.WFINC_CATEGORY),"Other: Underperforming") || StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.WFINC_CATEGORY),"Other: Performance Testing Failed"))) {
            	perfIssue = true;
            }
            if(StringUtils.isBlank(faultCode)) {
            	faultCode = "HARDWARE";
            }
            
            String updateTicket = "true";
            try{
            	updateTicket = jsonInput.getString(JobConstants.UPDATE_STATUS);
            }catch(Exception ignore){}
            boolean passthrough = false;
            if(!StringUtil.isBlank(faultCode) && !StringUtil.isBlank(faultDesc)){

                JSONObject health = new JSONObject();
                health.put("errorCode", 99999);
                health.put("exceptionDesc", faultDesc);
                health.put("faultCode", faultCode);
                health.put("owner", r.getUser());
                
                if(validateFaultDesc(faultDesc, assetid)) {                	
                    if (StringUtils.isNotBlank(health.toString())) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING,
                                "using health value received from user input: " + health.toString());
                        StateUpdate.setHealth(assetid, health.toString(), r.getUser(), "health automation change");
						if (needDualWrite) {
							try {
								StateUpdate.sddzSetHealth(assetid, health.toString(), r.getUser(), "health automation change");
							} catch (Exception e) {
								LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
							}
						}
                        asset.set(StateConstants.HEALTH, health.toString());
                        passthrough = true;
                    }
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "user input: " + health.toString() + " is not valid. reset health value before diagnose ");
                    StateUpdate.setHealth(assetid, "", r.getUser(), "health automation change");
					if (needDualWrite) {
						try {
							StateUpdate.sddzSetHealth(assetid, "", r.getUser(), "health automation change");
						} catch (Exception e) {
							LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
						}
					}
                    asset.set(StateConstants.HEALTH, "none"); 
                }
            }else if(jsonResult.containsKey(JobConstants.FAULT_STRING) && jsonResult.getString(JobConstants.FAULT_STRING)!=null && jsonResult.getString(JobConstants.FAULT_STRING).toLowerCase().contains("\"owner\":\"anonymous\"")){
            	if(LCMState.Repaired.equals(initialState) && !"_REPARO_ADMIN".equalsIgnoreCase(r.getUser()) && ctx.getJobId()!=null && StringUtils.containsIgnoreCase(ctx.getJobId().getName(),"HealthyAssetJob")){
            		ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "reset health value before diagnose as it's manual triggered MRVH");
                	StateUpdate.setHealth(assetid, "", r.getUser(), "health automation change");
	                	if (needDualWrite) {
	                		try {
	                			StateUpdate.sddzSetHealth(assetid, "", r.getUser(), "health automation change");
	                		} catch (Exception e) {
	                			LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
	                		}
	                	}
                	asset.set(StateConstants.HEALTH, "none"); 
            	}else if(LCMState.DownGraded.equals(initialState)){
            		ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "ignore health value before diagnose as lcm status is downgraded.");                	
                	asset.set(StateConstants.HEALTH, "none"); 
            	}else if(LCMState.Repaired.equals(initialState) && !"_REPARO_ADMIN".equalsIgnoreCase(r.getUser()) && ctx.getJobId()!=null && StringUtils.containsIgnoreCase(ctx.getJobId().getName(),"FixAssetJob") && StringUtils.equalsIgnoreCase(updateTicket,"false")){
            		ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "ignore health value before diagnose as this is a vendor validation FAJ");                	
                	asset.set(StateConstants.HEALTH, "none"); 
            	}else if ((StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.FAULT_STRING),"HARDWARE ISSUE") || StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.FAULT_STRING),"Hardware Error")) && !StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.FAULT_STRING),"find uncorrected")){
            		ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "reset invalid hw issue description from user \"HARDWARE ISSUE\"");
                	StateUpdate.setHealth(assetid, "", r.getUser(), "health automation change");
	                	if (needDualWrite) {
	                		try {
	                			StateUpdate.sddzSetHealth(assetid, "", r.getUser(), "health automation change");
	                		} catch (Exception e) {
	                			LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
	                		}
	                	}
                	asset.set(StateConstants.HEALTH, "none"); 
            	}else{            		 
            	
                	String faultString = jsonResult.getString(JobConstants.FAULT_STRING);
	            	ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                        "using health value set by DCT team: " + faultString);            	
	            	asset.set(StateConstants.HEALTH, faultString);
            	}
            }else if(DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,assetid) && jsonResult.containsKey(JobConstants.FAULT_STRING)){
             	String faultString = jsonResult.getString(JobConstants.FAULT_STRING);
             	if(StringUtils.isNotBlank(faultString)){
             		if(faultString.toLowerCase().contains("Host_Down".toLowerCase()) || faultString.toLowerCase().contains("Memory Expected".toLowerCase()) || faultString.toLowerCase().contains("PSU".toLowerCase()) || faultString.toLowerCase().contains("CPU_Count".toLowerCase()) || faultString.toLowerCase().contains("Ping_Failure".toLowerCase())||faultString.toLowerCase().contains("SSH_Failure".toLowerCase()) || LCMState.Repaired.equals(initialState)){
	                 	StateUpdate.setHealth(assetid, "", r.getUser(), "health automation change");
	                 		if (needDualWrite) {
	                 			try {
	                 				StateUpdate.sddzSetHealth(assetid, "", r.getUser(), "health automation change");
	                 			} catch (Exception e) {
	                 				LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
	                 			}
	                 		}
	                 	asset.set(StateConstants.HEALTH, "none");  
	                 	keyDetected = true;
             		}else{
             			ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                             "using health value readed from the beginning of this job " + faultString);
	                 	StateUpdate.setHealth(assetid, "", r.getUser(), "health automation change");
	                 		if (needDualWrite) {
	                 			try {
	                 				StateUpdate.sddzSetHealth(assetid, "", r.getUser(), "health automation change");
	                 			} catch (Exception e) {
	                 				LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
	                 			}
	                 		}
	                 	asset.set(StateConstants.HEALTH, faultString);
             		}
                 }
             }else {
            	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "reset health value before diagnose as no user input passed in");
            	StateUpdate.setHealth(assetid, "", r.getUser(), "health automation change");
	            	if (needDualWrite) {
	            		try {
	            			StateUpdate.sddzSetHealth(assetid, "", r.getUser(), "health automation change");
	            		} catch (Exception e) {
	            			LOG.ERROR(this, e, "sddz setHealth failed for asset " + assetid);
	            		}
	            	}
            	asset.set(StateConstants.HEALTH, "none");  
            }
            
            try {
            	
                FaultReport report = new FaultReport(asset.getSingleChild("rack"), asset, 
                    asset.getSingleChild("phy_server"), vmcount, true, true, false);
                

				// PXEResetTask.switchVpcVlan(assetid);
                
                String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):"";
                if(StringUtils.isNotBlank(lomIP)){
	                if(jsonResult.containsKey(JobConstants.FIX_LOM_RESULT) && jsonResult.getBoolean(JobConstants.FIX_LOM_RESULT)) {
		                report.setSkiplomcheck(true);
	                }
                }
                String trigger = null;
                try {
	                if (ctx!=null && ctx.getJobId()!=null){
	            		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	            		String jobOwner = ctx.getJobStateData().getOwner();	            	
	            		trigger = jobName+"_"+jobOwner;	            	
	                }
                }catch(Exception ignore) {}
                report.run(trigger); 

				if (ctx.getJobId() != null && StringUtils.containsIgnoreCase(ctx.getJobId().getName(), "FixAssetJob")
						&& !ctx.hasNodeServer()
						&& !StringUtils.endsWithIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE), "-ISO")) {
					String networkControllerPortError = validateNetworkControllerPorts(assetid, asset);
					if (StringUtils.isNotBlank(networkControllerPortError)) {
						report.addFault(FAULT.NOS, "network_controller_port", networkControllerPortError,
								networkControllerPortError);
						jsonResult.put(JobConstants.REASON, networkControllerPortError);
						ctx.setResult(jsonResult);
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Asset diagnostic failure prevents health status change: " + networkControllerPortError);
						return false;
					}
				}
                
                if(report.getFaults().contains(FAULT.LOM.toString())){
                	AssetHWFaultsDAO.instance().addFault(assetid, FaultComponent.BMC, "lom ipmi check failed", "fixasset_lom_checker", "1");
                }else{
                	AssetHWFaultsDAO.instance().closeFault(assetid, FaultComponent.BMC, "fixasset_lom_checker", true);
                }
                
        		boolean preserveData = jsonResult.containsKey(JobConstants.PRESERVE_DATA) && jsonResult.getBoolean(JobConstants.PRESERVE_DATA);
            	if (!preserveData) {
            		report.removeFault(FAULT.PING);
            	}
            	boolean failBootModeCheck = jsonResult.containsKey(JobConstants.VALID_BOOTMODE_CHECK) && !jsonResult.getBoolean(JobConstants.VALID_BOOTMODE_CHECK);
            	if (failBootModeCheck){
                    String details = jsonResult.getString(JobConstants.BOOTMODE_CHECK_DETAILS);
                    report.addFault(FAULT.HARDWARE, "Boot mode check failed", "Boot mode check failed before PXE reset", details);
            	}
            	boolean failPXE = jsonResult.containsKey(JobConstants.FIXASSET_PXE_RESULT) && !jsonResult.getBoolean(JobConstants.FIXASSET_PXE_RESULT);
            	if (failPXE){
            	      boolean condition = true;
//                    if(LCMState.Repaired.equals(initialState)){
//                        condition = !(report.getFaults().contains(FAULT.LOM.toString())||report.getFaults().contains(FAULT.LOMIP.toString())||report.getFaults().contains(FAULT.IPMI.toString()));
//                    } else {
//                        condition = !(report.getFaults().contains(FAULT.BMC.toString())||report.getFaults().contains(FAULT.LOM.toString())||report.getFaults().contains(FAULT.LOMIP.toString())||report.getFaults().contains(FAULT.IPMI.toString()));
//                    }
            		if(condition){
            			String details = "Asset PXE boot failed or timeout.";
            			try {
//            	            JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
//            	            if (userData != null) {
//            	                JSONObject pxelogData = userData.getJSONObject("latest_pxebootlog");
//            	                if (pxelogData != null) {
//            	                    	if (pxelogData.containsKey("details") && StringUtils.isNotBlank(pxelogData.getString("details"))) {
//            	                    		details += " Last message from console log is>>>" + pxelogData.getString("details").substring(pxelogData.getString("details").length()>1024?pxelogData.getString("details").length()-1024:0);
//            	                    	}
//            	                }
//            	            }
            				
            				ReparoLogfile log = MongoReparoLogfileDao.getInstance().readLatestLogByAssetIdAndType(assetid, "pxe-boot");
            				if(log!=null) {
            					String consoleLog = log.getDetail();
            					if(StringUtils.isNotBlank(consoleLog)) {
    	                    		details += " Last message from console log is>>>" + consoleLog.substring(consoleLog.length()>1024?consoleLog.length()-1024:0);
            					}
            				}
            	        } catch (Exception e) {
            	            LOG.ERROR(e, "Failed to get latest pxeboot log from db for asset "+assetid);
            	        }
            			if(StringUtils.isNotBlank(details)&& details.toLowerCase().indexOf("failed to connect to git.vip.ebay.com")>-1){
            				ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Failed to connect to git.vip.ebay.com during pxeboot detected. Not treat pxeboot failure as hw issue.");
            			}else{
            				report.addFault(FAULT.PXEBOOT, "PXE boot failure", "Asset PXE boot failed or timeout", details);
            			}
            		}
            	}
            	
            	boolean bootorderExecutionFail = jsonResult.containsKey(JobConstants.BOOTORDER_EXECUTION_FAIL) && jsonResult.getBoolean(JobConstants.BOOTORDER_EXECUTION_FAIL);
            	if (!report.getFaults().contains(FAULT.LOM.toString()) && !report.getFaults().contains(FAULT.IPMI.toString()) && bootorderExecutionFail){
            		report.addFault(FAULT.BOOTORDEREXECUTION, "Boot order test no response", "Boot order test no response, need find root cause.", "Boot order test no response, need find root cause.");
            	}
            	
            	boolean failBootOrder = jsonResult.containsKey(JobConstants.BOOTORDER_CHECK) && !jsonResult.getBoolean(JobConstants.BOOTORDER_CHECK);
            	if (failBootOrder){
            		report.addFault(FAULT.BOOTORDER,"Boot order check failed", "System not able to boot from the expected root disk.", "System not able to boot from the expected root disk.");
            	}
            	boolean failFruSerial = jsonResult.containsKey(JobConstants.FRU_SERIAL_MISMATCH) && jsonResult.getBoolean(JobConstants.FRU_SERIAL_MISMATCH);
            	if (failFruSerial){
            		report.addFault(FAULT.SERIALMISMATCH,"Fru serial mismatch detected", "Ipmi fru serial number retruned not match the cms value.", "Ipmi fru serial number retruned not match the cms value.");
            	}
            	boolean failPowerOn = jsonResult.containsKey(JobConstants.POWER_ON_RESULT) && !jsonResult.getBoolean(JobConstants.POWER_ON_RESULT);
            	if (failPowerOn){
            		report.addFault(FAULT.POWER, "Power on failed", "Ipmi power on failed.", "Ipmi power on failed.");
            		AssetHWFaultsDAO.instance().addFault(assetid, FaultComponent.POWER, "ipmi power on failed", "fixasset_power_checker", "1");
            	}else{
            		AssetHWFaultsDAO.instance().closeFault(assetid, FaultComponent.POWER, "fixasset_power_checker", true);
            	}
            	
            	boolean hwvalidationKickedOff = jsonResult.containsKey(JobConstants.HWVALIDATION_KICKOFF) && jsonResult.getBoolean(JobConstants.HWVALIDATION_KICKOFF);
            	boolean hwvalidationFailed = jsonResult.containsKey(JobConstants.HWVALIDATION_FAIL) && jsonResult.getBoolean(JobConstants.HWVALIDATION_FAIL);

            	boolean hwvalidationNeedRun = jsonResult.containsKey(JobConstants.RUN_HWVALIDATION) && jsonResult.getBoolean(JobConstants.RUN_HWVALIDATION);
            	
            	if (hwvalidationNeedRun && !hwvalidationKickedOff){
            		report.addFault(FAULT.HWVALIDATIONNOEXECUTE, "HW validation no execute", "HW validation no execute", "HW validation not kicked off successfully");
            	}else if (hwvalidationNeedRun && hwvalidationFailed && !report.hasFault(FAULT.HWVALIDATIONNOEXECUTE)){
            		report.addFault(FAULT.HWVALIDATIONNOEXECUTE, "HW validation no execute pass", "HW validation no execute pass", "HW validation no execute pass");
            	}
            	
            	boolean hasBiosError = jsonResult.containsKey(JobConstants.BIOS_CHECK) && StringUtils.isNotBlank(jsonResult.getString(JobConstants.BIOS_CHECK));
            	if(hasBiosError) {
            		String errorMsg = jsonResult.getString(JobConstants.BIOS_CHECK);
            		report.addFault(FAULT.PERFORMANCE, "Performance issue detected", errorMsg, errorMsg);
            	}
            	
            	//////////
            	try {
	            	String mac =  asset.get(StateConstants.MAC);
		            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
		            if(ethmac==null){
		            	ethmac =  asset.get(StateConstants.ETHMAC);
		            }
		            if(StringUtils.isNotBlank(mac)) {
		            	List<GenericCMSEntity> ports = StateServer.getInstance().getNetworkPortsByMacAddress(mac);
		            	if (ports!=null && ports.size()>1) {		        			
		        			String errorMsg = "More than one port found in CMS for lom mac "+mac;
		        			ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
		            		report.addFault(FAULT.SKU, "Payload issue detected", errorMsg, errorMsg);
		        		}else {
		        			ctx.changeJobData(JobStatusEnum.EXECUTING, "check port for Mac: " + mac + ", port number from CMS: " + (ports==null?0:ports.size()));		        			
		        		}
		            }
		            if(StringUtils.isNotBlank(ethmac)) {
		            	List<GenericCMSEntity> ports = StateServer.getInstance().getNetworkPortsByMacAddress(ethmac);
		            	if (ports!=null && ports.size()>1) {		        			
		        			String errorMsg = "More than one port found in CMS for ethmac "+ethmac;
		        			ctx.changeJobData(JobStatusEnum.EXECUTING, errorMsg);
		            		report.addFault(FAULT.SKU, "Payload issue detected", errorMsg, errorMsg);
		        		}else {
		        			ctx.changeJobData(JobStatusEnum.EXECUTING, "check port for ethMac: " + ethmac + ", port number from CMS: " + (ports==null?0:ports.size()));		        			
		        		}
		            }
	        		
            	}catch(Exception ignore) {}
            	
            	//////////
            	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "start scanning active faults in ahfdb.");
            	
            	try{
            		try{
			            String selTime = null;
						String selTimeNew = null;
	            		if(!report.getFaults().contains(FAULT.LOM.toString())&&!report.getFaults().contains(FAULT.IPMI.toString())){
	            			ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                                "refreshing latest sel log.");
		            		SELCollector selCollector = new SELCollector();

		            		if(jsonResult.containsKey(JobConstants.SELTIME)){
		            			selTime = jsonResult.get(JobConstants.SELTIME)+"";
		            		}
		            		selTimeNew = selCollector.collector(assetid, null, selTime);
		            		if(StringUtils.isNotBlank(selTimeNew)){
		            			ctx.changeJobData(JobStatusEnum.EXECUTING,
                                        "New SEL time get is "+ selTimeNew+".");
		            		}
		            				
		            		if(StringUtils.isNotBlank(selTime) && StringUtils.isNotBlank(selTimeNew) && !StringUtils.equalsIgnoreCase(selTime, selTimeNew)) {		            					            		
	            				ctx.changeJobData(JobStatusEnum.EXECUTING,
                                        "SEL time mismatch detected after reboot: "+ selTime+" <> "+selTimeNew);		            						            					            			
							}		            		
	            		}
	    				MongoStorageManager mongoStorageManager = new MongoStorageManager();
	    				Entity assetSelEntity = mongoStorageManager.getFromCache(assetid, null);

						try{
							// cache recent 200 sel items
							String selItems = ((SelMetric) assetSelEntity).getSelItems();
							if(StringUtils.isNotBlank(selItems)){
								JsonParser jsonParser = new JsonParser();
								JsonArray selList = jsonParser.parse(selItems).getAsJsonArray();
								JsonArray selArray = new JsonArray();

								int limit = 200;
								int size = selList.size();
								int start = size > limit ? size - limit : 0;
								for (int i = start; i < size; i++) {
								    JsonObject sel = selList.get(i).getAsJsonObject();
								    selArray.add(sel);
								}

								jsonResult.put(JobConstants.SEL_LOG_RECORD, selArray.toString());
								ctx.changeJobData(JobStatusEnum.EXECUTING,
										"Catched "+selArray.size()+" sel entries");
							}else {
								jsonResult.put(JobConstants.SEL_LOG_RECORD, "[]");
								ctx.changeJobData(JobStatusEnum.EXECUTING,
										"No sel entries found after.");
							}
						}catch (Exception e) {
							LOG.ERROR(this, "Parse sel log after "+selTime+" failed. "+e.getMessage());
						}


	    				List<Entity> selEntities = new ArrayList<>(0);
	    				if(null != assetSelEntity){
	    					selEntities = Arrays.asList(assetSelEntity);
	    				}
						if(selEntities!=null && selEntities.size()>0){
							SelMetric e = (SelMetric)selEntities.get(0);
							String items = e.getSelItems();
							if(StringUtils.isNotBlank(items)){
								JsonParser jParser = new JsonParser();
								JsonArray selList = jParser.parse(items).getAsJsonArray();
								if(selList!=null && selList.size()>0){
									Date lastRepairTime = AssetLifeManager.getInstance().getLatestRepairedDate(assetid);
									Calendar cal = Calendar.getInstance();
									cal.add(Calendar.MONTH, -3);								
									if(lastRepairTime==null || lastRepairTime.before(cal.getTime())){
										lastRepairTime = cal.getTime();
									}
									String timebarBegin = AssetHWFaultsDAO.instance().getAssetSelTimeBar(assetid);
									AssetHWFaultsDAO.instance().updateAssetSelFaults(assetid, selList, lastRepairTime, false, null, false); 
									String timebarEnd = AssetHWFaultsDAO.instance().getAssetSelTimeBar(assetid);
										ctx.changeJobData(JobStatusEnum.EXECUTING,
                                            "Sel log time bar begin with "+ timebarBegin+". And end with "+timebarEnd+"(last entry).");  								
								}					 
							}
						}
            		}catch(Exception e){
            			LOG.ERROR(this, assetid +" refresh sel log failed. "+e.getMessage());
            		}
            		final List<String> blackListedAssetList = new ArrayList<>();
					try {
						String sql = "select * from reparo_psu_blacklist where enabled=1 and type='99'";    		
						List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
				    	for (PSUBlackList tr : list){
				    		try{
								String targets = tr.getTargets();
								if(StringUtils.isNotBlank(targets)) {
									for(String targetId : targets.split("[\\s,]+")){
										try {
											if(Validator.isRack(targetId) || Validator.isLocation(targetId)) {
												if (Validator.isLocation(targetId)) {
													targetId = Validator.getRack(targetId);
												}
												List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
												if(list2!=null) {
													for (Entity at: list2) {
														if(at!=null && at.get("resourceId")!=null) {
															blackListedAssetList.add(at.get("resourceId").toUpperCase());
														}
													}
												}
											}else if(Validator.isAsset(targetId)){
												blackListedAssetList.add(targetId.toUpperCase());
											}
										}catch(Exception ignore) {}
									}
								}
				    		}catch(Exception ignore){}
						}
					}catch(Exception ignore) {}
					
					Calendar hwFaultCutoff = Calendar.getInstance();
					hwFaultCutoff.add(Calendar.DAY_OF_MONTH, -30);
					Map<FaultComponent, ArrayList<JsonObject>> hwFaultMap =
							AssetHWFaultsDAO.getActiveFaultsByType(assetid, null, hwFaultCutoff.getTime());
		            jsonResult.put(JobConstants.SEL_HARDWARE_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_MEMORY_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_DISK_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_CPU_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_GPU_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_NIC_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_RAID_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_FAN_ISSUE, "PASS");
		            jsonResult.put(JobConstants.SEL_MAINBOARD_ISSUE, "PASS");

					if(hwFaultMap!=null){
						for(FaultComponent type : hwFaultMap.keySet()){
							String msg = ""; 
							Map<String, String> eccTimeMap = new HashMap<String, String>();
							Map<String, String> processorTimeMap = new HashMap<String, String>();
							Map<String, Integer> correctableFaultCount = new HashMap<String, Integer>();
							Map<String, Integer> uncorrectableFaultCount = new HashMap<String, Integer>();
							Map<String, Integer> processorFaultCount = new HashMap<String, Integer>();
							ArrayList<JsonObject> fList = hwFaultMap.get(type);

							String selMsg = "";
							Map<String, Integer> correctableSelFaultCount = new HashMap<String, Integer>();
							Map<String, Integer> uncorrectableSelFaultCount = new HashMap<String, Integer>();
							Map<String, Integer> processorSelFaultCount = new HashMap<String, Integer>();

							if(fList!=null){
								for(JsonObject f: fList){
									String opener = f.get("opener").getAsString();
									String message = f.get("message").getAsString();
									if(type.equals(FaultComponent.DISK) && "sel_shark".equalsIgnoreCase(opener) && message!=null && message.contains("Drive Fault")){
										continue;
									}
									if(type.equals(FaultComponent.MAINBOARD) && "sel_shark".equalsIgnoreCase(opener) && StringUtils.containsIgnoreCase(message, "Battery") && StringUtils.containsIgnoreCase(message, "Low")){
										continue;
									}
									if( StringUtils.containsIgnoreCase(message, "Memory") && StringUtils.containsIgnoreCase(message, "correctable ECC")) {				
										String eccTime = message.substring(0, StringUtils.indexOfIgnoreCase(message, "Memory"));
										String subMsg = message.substring(StringUtils.indexOfIgnoreCase(message, "Memory")+6);
										boolean uncorrectable = false;
										if(StringUtils.containsIgnoreCase(subMsg, "Uncorrectable")) {
											uncorrectable = true;
										}
										subMsg = StringUtils.replace(subMsg, "Uncorrectable ECC", "");
										subMsg = StringUtils.replace(subMsg, "Correctable ECC", "");
										if (StringUtils.isNotBlank(subMsg)){
											subMsg = subMsg.trim();
										}
										if (StringUtils.isNotBlank(subMsg) && StringUtils.isNotBlank(eccTime)) {
											eccTimeMap.put(subMsg, eccTime.trim());
										}
										if (StringUtils.isNotBlank(subMsg)){	
											if(uncorrectable) {
												Integer c = uncorrectableFaultCount.get(subMsg);
												if(c==null) {
													uncorrectableFaultCount.put(subMsg, 1);
												}else {
													uncorrectableFaultCount.put(subMsg, c+1);
												}

												try{
													if(opener.equalsIgnoreCase("sel_shark")){
														Integer selc = uncorrectableSelFaultCount.get(subMsg);
														if(selc==null) {
															uncorrectableSelFaultCount.put(subMsg, 1);
														}else {
															uncorrectableSelFaultCount.put(subMsg, selc+1);
														}
													}
												} catch (Exception e) {
													LOG.ERROR(this, "[NSE-7955] " + assetid +" calculate uncorrectable sel fault count failed. "+e.getMessage());
												}

											}else {
												Integer c = correctableFaultCount.get(subMsg);
												if(c==null) {
													correctableFaultCount.put(subMsg, 1);
												}else {
													correctableFaultCount.put(subMsg, c+1);
												}

												try{
													if(opener.equalsIgnoreCase("sel_shark")){
														Integer selc = correctableSelFaultCount.get(subMsg);
														if(selc==null) {
															correctableSelFaultCount.put(subMsg, 1);
														}else {
															correctableSelFaultCount.put(subMsg, selc+1);
														}
													}
												} catch (Exception e) {
													LOG.ERROR(this, "[NSE-7955] " + assetid +" calculate correctable sel fault count failed. "+e.getMessage());
												}
											}
										}
									}else if( StringUtils.containsIgnoreCase(message, "Processor") && StringUtils.containsIgnoreCase(message, "Configuration Error")) {	
										String eTime = message.substring(0, StringUtils.indexOfIgnoreCase(message, "Processor"));
										String subMsg = "Processor Configuration Error";
										if (StringUtils.isNotBlank(eTime)) {
											processorTimeMap.put(subMsg, eTime.trim());
										}										
										Integer c = processorFaultCount.get(subMsg);
										if(c==null) {
											processorFaultCount.put(subMsg, 1);
										}else {
											processorFaultCount.put(subMsg, c+1);
										}

										try{
											if(opener.equalsIgnoreCase("sel_shark")){
												Integer selc = processorSelFaultCount.get(subMsg);
												if(selc==null) {
													processorSelFaultCount.put(subMsg, 1);
												}else {
													processorSelFaultCount.put(subMsg, selc+1);
												}
											}
										} catch (Exception e) {
											LOG.ERROR(this, "[NSE-7955] " + assetid +" calculate processor sel fault count failed. "+e.getMessage());
										}

									}else {
										msg+=(message+"; ");

										try{
											if(opener.equalsIgnoreCase("sel_shark")){
												selMsg = (message+"; ");
											}
										} catch (Exception e) {
											LOG.ERROR(this, "[NSE-7955] " + assetid +" collect sel fault message failed. "+e.getMessage());
										}

									}
								}
								for(String fault: uncorrectableFaultCount.keySet()) {
									int count = uncorrectableFaultCount.get(fault);
									String eccTime = eccTimeMap.get(fault);
									msg+=(eccTime+" "+fault+" Memory Uncorrectable ECC repeated "+count+" times; ");
								}
								for(String fault: correctableFaultCount.keySet()) {
									int count = correctableFaultCount.get(fault);
									String eccTime = eccTimeMap.get(fault);
									msg+=(eccTime+" "+fault+" Memory Correctable ECC repeated "+count+" times; ");
								}
								for(String fault: processorFaultCount.keySet()) {
									int count = processorFaultCount.get(fault);
									String eTime = processorTimeMap.get(fault);
									msg+=(eTime+" "+fault+" repeated "+count+" times; ");
								}

								try{
									for(String fault: uncorrectableSelFaultCount.keySet()) {
										int count = uncorrectableSelFaultCount.get(fault);
										String eccTime = eccTimeMap.get(fault);
										selMsg+=(eccTime+" "+fault+" from SEL LOG - Memory Uncorrectable ECC repeated "+count+" times; ");
									}
									for(String fault: correctableSelFaultCount.keySet()) {
										int count = correctableSelFaultCount.get(fault);
										String eccTime = eccTimeMap.get(fault);
										selMsg+=(eccTime+" "+fault+" from SEL LOG - Memory Correctable ECC repeated "+count+" times; ");
									}
									for(String fault: processorSelFaultCount.keySet()) {
										int count = processorSelFaultCount.get(fault);
										String eTime = processorTimeMap.get(fault);
										selMsg+=(eTime+" "+fault+" from SEL LOG - repeated "+count+" times; ");
									}
								} catch (Exception e) {
									LOG.ERROR(this, "[NSE-7955] " + assetid +" collect sel error count message failed. "+e.getMessage());
								}

							}
							if(StringUtils.isNotBlank(msg)){
								switch(type){
									case OTHER:
										report.addFault(FAULT.HARDWARE, "Hardware issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                                    "active hardware issue detected: "+msg);
										break;
									case MEMORY:
										report.addFault(FAULT.MEMORY, "MEMORY issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                                    "active memory issue detected in sel log: "+msg);
										break;
									case DISK:
										report.addFault(FAULT.DISK, "DISK issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                                    "active disk issue detected: "+msg);
										break;
									case CPU:
										if(StringUtils.containsIgnoreCase(msg, "linpack flop score")) {
											report.addFault(FAULT.PERFORMANCE, "Performance issue detected", msg, msg);
											ctx.changeJobData(JobStatusEnum.EXECUTING, 
													"active performance issue detected: "+msg);
											jsonResult.put(JobConstants.LINPACK_FAILED, true);	            	
							            	ctx.setResult(jsonResult);
										}else {
											report.addFault(FAULT.CPU, "CPU issue detected", msg, msg);
											ctx.changeJobData(JobStatusEnum.EXECUTING, 
													"active cpu issue detected in sel log: "+msg);
										}
										break;
									case GPU:
										if(blackListedAssetList.contains(assetid.toUpperCase())) {
											ctx.changeJobData(JobStatusEnum.EXECUTING, 
													"active gpu issue detected but by passed as black listed: "+msg);
										}else {
											report.addFault(FAULT.GPU, "GPU issue detected", msg, msg);
											ctx.changeJobData(JobStatusEnum.EXECUTING, 
													"active gpu issue detected: "+msg);
										}
										break;
									case NIC:
										report.addFault(FAULT.NIC, "NIC issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
												"active nic issue detected: "+msg);
										break;										
									case RAID:
										report.addFault(FAULT.RAID, "RAID issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
												"active raid issue detected: "+msg);
										break;
									case FAN:
										report.addFault(FAULT.FAN, "FAN issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
												"active fan issue detected: "+msg);
										break;
									case MAINBOARD:
										report.addFault(FAULT.MAINBOARD, "MAINBOARD issue detected", msg, msg);
										ctx.changeJobData(JobStatusEnum.EXECUTING, 
												"active mainboard issue detected: "+msg);
										break;
								}
							}
							try{
								if(StringUtils.isNotBlank(selMsg)){
									switch(type){
										case OTHER:
											jsonResult.put(JobConstants.SEL_HARDWARE_ISSUE, selMsg);
											break;
										case MEMORY:
											jsonResult.put(JobConstants.SEL_MEMORY_ISSUE, selMsg);
											break;
										case DISK:
											jsonResult.put(JobConstants.SEL_DISK_ISSUE, selMsg);
											break;
										case CPU:
											jsonResult.put(JobConstants.SEL_CPU_ISSUE, selMsg);
											break;
										case GPU:
											jsonResult.put(JobConstants.SEL_GPU_ISSUE, selMsg);
											break;
										case NIC:
											jsonResult.put(JobConstants.SEL_NIC_ISSUE, selMsg);
											break;
										case RAID:
											jsonResult.put(JobConstants.SEL_RAID_ISSUE, selMsg);
											break;
										case FAN:
											jsonResult.put(JobConstants.SEL_FAN_ISSUE, selMsg);
											break;
										case MAINBOARD:
											jsonResult.put(JobConstants.SEL_MAINBOARD_ISSUE, selMsg);
											break;
									}
								}
							} catch (Exception e) {
								LOG.ERROR(this, "[NSE-7955] " + assetid +" record sel fault item failed. "+e.getMessage());
							}
						}
					}
    			}catch(Exception e){
    				LOG.ERROR(this, assetid +" get db active faults failed. "+e.getMessage());
    			}
            	try {
            		SensorCollector sensorCollector = new SensorCollector();
        			BMCFade bfFade = sensorCollector.internalLoadComponentMetrics(assetid, SENSOR.BATTERY);
        			JsonParser jsonParser = new JsonParser();
        			JsonObject crCpJsonObject = jsonParser.parse(bfFade.getMetricEntity().get(MetricType.SENSOR_METRIC.getType())).getAsJsonObject();
		            jsonResult.put(JobConstants.SENSOR_RECORD, bfFade.getMetricEntity().get(MetricType.SENSOR_METRIC.getType()));
		            if(crCpJsonObject.has(SENSOR.BATTERY.getName())) {
        				JsonArray itemMetricsArray = crCpJsonObject.get(SENSOR.BATTERY.getName()).getAsJsonArray();
        				boolean detected = false;
        				String value = "";
        				for(JsonElement itElement : itemMetricsArray){
        					JsonObject itJsonObject =  itElement.getAsJsonObject();
        					String status = itJsonObject.get("status").getAsString();
        					String name = itJsonObject.get("name").getAsString();
        					value = itJsonObject.get("value").getAsString();
        					String checkTime = itJsonObject.get("checkTime").getAsString();
        					String msg = name+"="+status+"("+value+")"+"@"+checkTime;
        					if(StringUtils.isNotBlank(status) && !StringUtils.equalsIgnoreCase(status, "ns") && !StringUtils.equalsIgnoreCase(status, "ok")) {
						        jsonResult.put(JobConstants.SENSOR_BATTERY_ISSUE, msg);
								report.addFault(FAULT.MAINBOARD, "Battery issue detected", msg, msg);
								ctx.changeJobData(JobStatusEnum.EXECUTING, 
										"active battery sensor issue detected: "+msg);
								detected = true;
								break;
        					}
        				}
        				if(!detected) {
        					ctx.changeJobData(JobStatusEnum.EXECUTING, 
									"Battery sensor check passed.");
					        jsonResult.put(JobConstants.SENSOR_BATTERY_ISSUE, "PASS"+"("+value+")");
        				}
        			}else{
			            jsonResult.put(JobConstants.SENSOR_BATTERY_ISSUE, "PASS");
		            }
            	}catch(Exception e){
    				LOG.ERROR(this, assetid +" get battery sensor failed. "+e.getMessage());
    			}
            	
            	/////////////////
            	
            	
            	boolean pxelogisnull = jsonResult.containsKey(JobConstants.FIXASSET_PXE_LOG_NULL) && jsonResult.getBoolean(JobConstants.FIXASSET_PXE_LOG_NULL);
            	boolean eth0dhcpissue = jsonResult.containsKey(JobConstants.ETH0_DHCP_ISSUE);
            	boolean eth0cableissue = jsonResult.containsKey(JobConstants.ETH0_CABLE_ISSUE) && jsonResult.getBoolean(JobConstants.ETH0_CABLE_ISSUE);
            	
                boolean isStatusFlippingOverThreshold = AssetLifeManager.getInstance().isStatusFlippingOverThreshold(assetid, 14, 3);
                isStatusFlippingOverThreshold=false;
                boolean passReboot = jsonResult.containsKey(JobConstants.FIXASSET_REBOOT_RESULT) && jsonResult.getBoolean(JobConstants.FIXASSET_REBOOT_RESULT);
                if(passReboot){
                	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "FAULT.PING not regared as HW issue as reboot succeeded");
                }
                
                try{
            		boolean pingable = false;
            		JSONObject input = ctx.getJsonInput();
	                String ip = input.containsKey(JobConstants.NODE_SERVER_IP)?input.getString(JobConstants.NODE_SERVER_IP):null;
	                if(ip!=null){
		    			pingable = NetworkUtil.ping(ip, 2);
		    			ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                            "Asset prod(NodeServer) IP "+ip+" ping status: "+pingable);
		    		}
        		}catch(Exception ignore){}
                
//                ctx.changeJobData(JobStatusEnum.EXECUTING, 
//                        "Reports: (Both hardware and software): " + report.getFaults());    
				if (report.hasFault(false) || isStatusFlippingOverThreshold) {
					
		            String assettag = asset.get(StateConstants.TAG);		            
		            String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
		            String rresource = asset.get(StateConstants.RESERVED_RESOURCE);
		            String mac =  asset.get(StateConstants.MAC);
		            String ethmac = jsonInput.containsKey(JobConstants.ETHMAC)?jsonInput.getString(JobConstants.ETHMAC):null;
		            if(ethmac==null){
		            	ethmac =  asset.get(StateConstants.ETHMAC);
		            }
		        	String stype =  asset.get(StateConstants.SUBTYPE);
		        	String parenttag =  asset.get(StateConstants.PARENTTAG);
		        	String serial = asset.get(StateConstants.SERIAL);
		            
		            String title = report.getStatus("fault");
		            String description = report.getSummay();
		            String subtype = report.getStatus("subtype");
		            String app = report.getStatus("app");
		            String ip = report.getStatus("ping_ip");
		            String faults = report.getFaults();
		            if (StringUtils.isBlank(title)) {
		                title = report.getFaults();
		                if (StringUtils.isBlank(title) ||
		                    REMEDIATION.HEALTHY.toString().equals(title)) {
		                    title = "Asset is unhealthy";
		                }
		            }
		            
		            boolean passFixLom = jsonResult.containsKey(JobConstants.FIX_LOM_RESULT) && jsonResult.getBoolean(JobConstants.FIX_LOM_RESULT);
		            if(passFixLom) {
		            	if(report.hasFault(FAULT.IPMI) || report.hasFault(FAULT.LOM)) {
			            	ctx.changeJobData(JobStatusEnum.EXECUTING, 
		                            "asset has passed previous LOM check, FAULT.LOM detected but ignored.");
		            	}
		                report.removeFault(FAULT.IPMI);
		                report.removeFault(FAULT.LOM);
		            }else if(jsonResult.containsKey(JobConstants.FIX_LOM_RESULT) && !jsonResult.getBoolean(JobConstants.FIX_LOM_RESULT)) {
		            	report.addFault(FAULT.IPMI, "lom check failed", "lom check failed", "lom check failed");
		            }
		            
		            if(report.hasFault(FAULT.RAID) && StringUtils.containsIgnoreCase(report.getFault(),"logical disk count reported by the payload does not match")){
		            	jsonResult.put(JobConstants.RAID_LOGICALFIX, true);	            	
		            	ctx.setResult(jsonResult);
		            }
	    			
					if((report.deduceHardwareFault(!passReboot, initialState, !passFixLom) && (LCMState.Error.equals(initialState)||(LCMState.Repaired.equals(initialState)&&!preserveData)|| LCMState.Registered.equals(initialState))) || 
							isStatusFlippingOverThreshold){
						
						boolean portDown = false;
				        try {
					        ObjectNode res = PortAutomationManager.instance().getPortStatus(mac.toUpperCase());			            			
							String status = JacksonUtil.toJSon(res);
							if(!(StringUtils.containsIgnoreCase(status, "\"up\"") || StringUtils.containsIgnoreCase(status, "\"connected\""))) {
								portDown = true;
							}
				        }catch(Exception ignore) {}
				        
				        if(!portDown) {
					        try {
						        ObjectNode res = PortAutomationManager.instance().getPortStatus(ethmac.toUpperCase());			            			
								String status = JacksonUtil.toJSon(res);
								if(!(StringUtils.containsIgnoreCase(status, "\"up\"") || StringUtils.containsIgnoreCase(status, "\"connected\""))) {
									portDown = true;
								}
					        }catch(Exception ignore) {}
				        }
						
						if (!(report.deduceHardwareFault(!passReboot, initialState, !passFixLom) && (LCMState.Error.equals(initialState)||LCMState.Repaired.equals(initialState) || LCMState.Registered.equals(initialState)))){
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Health status flipping over threshold detected. File breakfix anyway.");                            
						}else if (report.deduceHardwareFault(!passReboot, initialState, !passFixLom)){
//							ctx.changeJobData(JobStatusEnum.EXECUTING, 
//                                    "All Faults detected: "+report.getFaults());							
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "HW Faults detected: "+report.getHWFaults());
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "HW Faults details: "+report.getHWFaultsDetails(), 10000);
							String reason = "HW Faults detected: "+report.getHWFaultsDetails();
							if(report.hasFault(FAULT.HWVALIDATIONNOEXECUTE)) {
							    reason += "WARNING: hw validation test didn't executed successfully last time.";
							}
							jsonResult.put(JobConstants.REASON, reason);
		                    ctx.setResult(jsonResult);
						}
						if(report.getFaultsSize()==0){
							description = "Breakfix fired as the asset is unstable and always down, more detail reason can be provided from Reparo diagnostic.\n\n"+description;					
						}else if(report.deduceHardwareFault(!passReboot, initialState, !passFixLom)){
							description = "Breakfix fired as following hardware issues detected:\n"+report.getHWFaultsDetails() + "\n\n"+description;
							if(report.hasFault(FAULT.HWVALIDATIONNOEXECUTE)) {
							    description = ". WARNING: hw validation test didn't execute last time. Could fail the job\n"+description;
                            }
						}
						
	                    
	                    String id=null;
	                    boolean needOpen = true;                	
	                    List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
	                    if(null != tickets && !tickets.isEmpty()){
	                    	for(Entity ticket : tickets){
	                    		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))){
	                    			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
	                    			if(!resolved){
	                    				try{
	                    					
		                    				id = ticket.get(StateConstants.TICKET_ID);		                    				
		                    				TraceAndSnowService.getService().updateTicket(id, "HW Faults detected:<br> "+report.getHWHTMLFaultsDetails());
		                    				try {
		                    					SnowClient.getService().updateTicket(id, SnowClient.UpdateType.WFINC, "\"description\":\"HW Faults detected:<br>"+report.getHWHTMLFaultsDetails()+"\",\"short_description\":\""+report.getHWFaults()+"\"");
		                    					String pending_status = ticket.get("pending_on");
			                    				if("RESOLUTION".equalsIgnoreCase(pending_status)){
			                    					TraceAndSnowService.getService().updateTicket(id, "CLEAR", "Set pending on 'RESOLUTION' to '' as new issue detected");
			                    					ticket.remove("pending_on");
					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
					                    					"Set pending on 'RESOLUTION' to '' as new issue detected.");
			                    				}
		                    				}catch(Exception ignore) {}
		                    				//TraceAndSnowService.getService().updateTicketHwIssue(id, "HW Faults detected:\n" + report.getHWNewLineFaultsDetails());
		                    				
		                    				
		                    				try{
		                    					boolean nolomip = jsonResult.containsKey(JobConstants.NO_LOM_IP) && jsonResult.getBoolean(JobConstants.NO_LOM_IP);
		        			                    boolean nopingablelomip = jsonResult.containsKey(JobConstants.NO_PINGABLE_LOM_IP) && jsonResult.getBoolean(JobConstants.NO_PINGABLE_LOM_IP);
		        			                    boolean fixlomfail = jsonResult.containsKey(JobConstants.FIX_LOM_RESULT) && !jsonResult.getBoolean(JobConstants.FIX_LOM_RESULT);
		        			                    if(nolomip||nopingablelomip||fixlomfail){
				                    				String pending_status = ticket.get("pending_on");
				                    				if("FAILED HEALTHY".equalsIgnoreCase(pending_status) || "TROUBLESHOOTING".equalsIgnoreCase(pending_status)){
				                    					
				                    					
				                    					String vlan = null;
				                    					Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(mac, 
				    				                            SOURCE.DEFAULT);
				    		                    		if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
				    				                		vlan = vlanEntity.getName();
				    				                		if(vlan!=null && vlan.contains(":")){
				    											vlan = vlan.substring(0, vlan.indexOf(":"));
				    										}
				    				                	}
				    			                    	
				    			            			TraceAndSnowService traceService = TraceAndSnowService.getService();
				                    					String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");	
				                    					
				    			            			
				    			            			String dhcpIssue = null;
							                    		if(jsonResult.containsKey(JobConstants.LOM_DHCP_ISSUE)){
							                    			dhcpIssue = jsonResult.getString(JobConstants.LOM_DHCP_ISSUE);
							                    		}
							                    		
							                    		if(dhcpIssue!=null && StringUtils.containsIgnoreCase(dhcpIssue,"DHCP in wrong subnet")){
							                    			TraceAndSnowService.getService().updateTicket(id, "LOGICAL_FIX - DHCP NO FREE LEASES", "Set pending on 'LOGICAL_FIX - DHCP NO FREE LEASES' to fix vlan/subnet issue for booting");
							                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on 'LOGICAL_FIX - DHCP NO FREE LEASES' to fix vlan/subnet issue for booting.");
							                    			
							                    		}else if(dhcpIssue!=null && StringUtils.isNotBlank(vlan)){
							                    			if(dhcpIssue.contains("offer not reachable")){
							                    				String netwkId = null;
							                    				String netwkNumber = null;
									                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", dhcpIssue+" on "+(vlan==null?mac:vlan));
									                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
										                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
										                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
										                    	}
									                    		if(netwkId==null){
									                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, dhcpIssue+" on "+(vlan==null?mac:vlan), traceUser, "julmer");
									                    			Thread.sleep(10000);
									                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);

									                    			if(StringUtils.isNotBlank(netwkId)){
									                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
								                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
									                    			}
									                    		}else{
									                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
									                    		}
									                    		if(StringUtils.isNotBlank(netwkId)){
									                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
									                    			if(StringUtils.isNotBlank(tranId)) {
										                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
										                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
									                    			}else {
									                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
										                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
									                    			}
									                    		}
							                    				
							                    			}else if(dhcpIssue.contains("discover not received")){
							                    				String netwkId = null;
							                    				String netwkNumber = null;
									                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP discover not received from server on "+(vlan==null?mac:vlan));
									                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
										                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
										                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");

										                    	}
									                    		if(netwkId==null){
									                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP discover not received from server on "+(vlan==null?mac:vlan), traceUser, "julmer");
									                    			Thread.sleep(10000);
									                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
									                    			if(StringUtils.isNotBlank(netwkId)){
									                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
								                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
									                    			}
									                    		}else{
									                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
									                    		}
									                    		if(StringUtils.isNotBlank(netwkId)){
									                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
									                    			if(StringUtils.isNotBlank(tranId)) {
										                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
										                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
										                    		}else {
									                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
										                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
									                    			}
									                    		}
							                    			}else if(dhcpIssue.contains("helper config issue detected")){
							                    				String netwkId = null;
							                    				String netwkNumber = null;
									                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP IP helper config issue detected on "+(vlan==null?mac:vlan));
									                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
										                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
										                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");

										                    	}
									                    		if(netwkId==null){
									                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP IP helper config issue detected on "+(vlan==null?mac:vlan), traceUser, "julmer");
									                    			Thread.sleep(10000);
									                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
									                    			if(StringUtils.isNotBlank(netwkId)){
									                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
								                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
									                    			}
									                    		}else{
									                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
									                    		}
									                    		if(StringUtils.isNotBlank(netwkId)){
									                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
									                    			if(StringUtils.isNotBlank(tranId)) {
										                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
										                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
										                    		}else {
									                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
										                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
									                    			}
									                    		}
							                    			}else if(dhcpIssue.contains("exhausted")){
							                    				
							                    				String infraOpsId = null;
							                    				String t = "DHCP IP exhausted for subnet of switch "+vlan;
							                    				String d = dhcpIssue + " on subnet of switch "+vlan        		
							                    						+"\nAfter investigating the dhcp log there's recent DHCPDISCOVER found on that mac but no following successful DHCPOFFER detected."
							                    						;
							                                    JiraClient jiraClient = JiraClient.getJiraClient();
							                                    if(jiraClient!=null){
							                                        EntityResult searchResult = jiraClient.findAllOpenTicketsWithKeyword(JiraClient.TYPES.INFRAOPS,t);
							                                        if(searchResult!=null && searchResult.getTotalNum()>0){
							                                            Entity jiraTicket = searchResult.getFirst();
							                                            infraOpsId = jiraTicket.get("jira_id");
							                                            if(StringUtils.isNotBlank(infraOpsId)){
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                                                "open infraops ticket find for "+assetid+". set "+id+" pending on "+infraOpsId);
										                    			}
							                                        }else{
							                                        	
							                                        	infraOpsId = jiraClient.createInfraOpsTicket(rackid, assetid, t, d);
										                    			if(StringUtils.isNotBlank(infraOpsId)){
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                                                "opened a new infraops ticket for "+assetid+". set "+id+" pending on "+infraOpsId);
										                    			}
							                                        }	
							                                        if(StringUtils.isNotBlank(infraOpsId)){
							                                        	String tranId = TraceAndSnowService.getService().updateTicket(id, infraOpsId, "Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
							                                        	if(StringUtils.isNotBlank(tranId)) {
								                                        	ctx.changeJobData(JobStatusEnum.EXECUTING,
								                                        			"Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
								                                        }else {
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
											                    					"Set pending on "+(infraOpsId)+ " failed for "+id);
										                    			}
							                                        }
							                                    }
							                    			}
								                    	}else{
								                    		Chassis c = new Chassis();
					    			            			EntityResult loms = c.getLomsForRack(rackid);		            			
					    			            			boolean isBulk = true;
					    			            			boolean isChassisLevel = true;				    			            			
					    			            			
					    			            			if(loms!=null && loms.getResult()!=null){
					    			            				
					    			            				for(Entity e: loms.getResult()){
					    			            					if(e.getName().equalsIgnoreCase(assetid)){
					    			            						if(StringUtils.isNotBlank(e.get(StateConstants.LOMVLAN))){
					    			            							vlan = e.get(StateConstants.LOMVLAN);
					    			            						}
					    			            					}
					    			            				}
					    			            				if(StringUtils.isNotBlank(vlan)){
					    			            					for(Entity e: loms.getResult()){
					    			            						if(vlan.equalsIgnoreCase(e.get(StateConstants.LOMVLAN))){
					    			            							if("true".equalsIgnoreCase(e.get(StateConstants.PINGABLE)) || StringUtils.isNotBlank(e.get(StateConstants.OSP_IP))){
					    			            								isBulk = false;
					    			            								break;
					    			            							}
					    			            						}
					    			            					}
					    			            				}else{
					    			            					for(Entity e: loms.getResult()){
					    		            							if("true".equalsIgnoreCase(e.get(StateConstants.PINGABLE))){
					    		            								isBulk = false;
					    		            								break;
					    		            							}
					    			            					}
					    			            				}
					    			            				for(Entity e: loms.getResult()){
					    			            					if(parenttag!=null && parenttag.equalsIgnoreCase(e.get(StateConstants.PARENTTAG))){
				    			            							if("true".equalsIgnoreCase(e.get(StateConstants.PINGABLE))){
				    			            								isChassisLevel = false;
				    			            								break;
				    			            							}
				    			            						}
				    			            					}
					    			            			}else{
					    			            				isBulk = false;
					    			            				isChassisLevel = false;
					    			            			}
				    			            			
						                    				String message = null;
					                    					if(isBulk){					                    					
					                    						//message = TraceAndSnowService.getService().getMessageByKeyForBreakfixTraceTicket(id, "to fix switch "+ vlan+" first as all lom not reachable on this rack.");
					                    						//if(StringUtils.isBlank(message)){
						                    						String netwkId = null;
								                    				String netwkNumber = null;
						    			                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", (StringUtils.isBlank(vlan)?rackid:vlan) + " - all servers on switch unreachable");
						    			                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
						    				                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
											                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");

						    				                    	}
						    			                    		if(netwkId==null){
						    			                    			netwkId = traceService.createSwitchDownTicket(vlan, rackid, traceUser, "julmer");
						    			                    			Thread.sleep(10000);
										                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
						    			                    			if(StringUtils.isNotBlank(netwkId)){
						    			                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						    		                                                "opened a new network ticket for "+vlan+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						    			                    			}
						    			                    		}else{
						    			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						    	                                                "open network ticket find for "+vlan+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						    			                    		}
						    			                    		if(StringUtils.isNotBlank(netwkId)){
						    			                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix switch "+ vlan+" first as all lom not reachable on this rack.");
						    			                    			if(StringUtils.isNotBlank(tranId)) {
							    			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							    			                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix switch "+ vlan+" first as all lom not reachable on this rack.");
							    			                    		}else {
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
											                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
										                    			}
						    			                    		}
					                    						//}else{
					                    						//	ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    		//			"Asset already fix switch "+ vlan+" once in this ticket, skip fix vlan again.");
					                    						//}
					                    						
					    			                    	}else if(isChassisLevel){
					    			                    		TraceAndSnowService.getService().updateTicket(id, "chassis", "Set pending on chassis as all lom not reachable on this chassis "+parenttag);
				    			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
				    			                    					"Set pending on chassis as all lom not reachable on this chassis "+parenttag);
					    			                    	}else{
					    			                    		
					    			                    		message = TraceAndSnowService.getService().getMessageByKeyForBreakfixTraceTicket(id, "to reseat asset first");
					                    						if(StringUtils.isBlank(message)){
						    			                    		String reseatId = null;
						    			                    		String reseatNumber = null;
								                    				String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
										                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
											            			
											                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
											                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);	
											                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		

											                    	}
										                    		
										                    		if(reseatId==null){
										                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
										                    			Thread.sleep(10000);
										                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
										                    			if(StringUtils.isNotBlank(reseatId)){
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
										                    			}
										                    		}else{
										                    			if(StringUtils.isNotBlank(reseatId)){
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
										                    			}
										                    		}
										                    		if(StringUtils.isNotBlank(reseatId)){
										                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as lom not reachable");
										                    			if(StringUtils.isNotBlank(tranId)) {
											                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
											                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as lom not reachable");
											                    		}else {
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
											                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
										                    			}
										                    		}
										                    		try{
											                    		ObjectNode res = PortAutomationManager.instance().getPortStatus(mac.toUpperCase());			            			
												            			String status = JacksonUtil.toJSon(res);
												            			TraceAndSnowService.getService().updateTicket(id, "port status from switch is:<br> "+ status);
										                    		}catch(Exception ignore){}
					                    						}else{
							                    					ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Asset already reseated once in this ticket, skip reseat again.");
							                    				}
					    			                    	}
								                    	}
						                    		
				                    				}
		        			                    }else if(failPowerOn){
		        			                    	String pending_status = ticket.get("pending_on");
				                    				if("FAILED HEALTHY".equalsIgnoreCase(pending_status) || "TROUBLESHOOTING".equalsIgnoreCase(pending_status)){
				                    					String message = TraceAndSnowService.getService().getMessageByKeyForBreakfixTraceTicket(id, "to reseat asset first");					                    				
					                    				if(message==null){
					                    					TraceAndSnowService traceService = TraceAndSnowService.getService();
					                    					String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");	
					                    					
								                    		String reseatId = null;
				    			                    		String reseatNumber = null;

								                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
								                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
									            			
									                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
									                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);											                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		
									                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		
			                    		
									                    	}
								                    		
								                    		if(reseatId==null){
								                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
								                    			Thread.sleep(10000);
								                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
								                    			if(StringUtils.isNotBlank(reseatId)){
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
								                    			}
								                    		}else{
								                    			if(StringUtils.isNotBlank(reseatId)){
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
								                    			}
								                    		}
								                    		if(StringUtils.isNotBlank(reseatId)){
								                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as ipmi power on failed");
								                    			if(StringUtils.isNotBlank(tranId)) {
									                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as ipmi power on failed");
								                    			}else {
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
								                    			}
								                    			
								                    		}				    			                    	
					                    				}else{
					                    					ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Asset already reseated once in this ticket, skip reseat again.");
					                    				}
				                    				}
		        			                    }else if(pxelogisnull && failPXE){
		        			                    	String pending_status = ticket.get("pending_on");
				                    				if("FAILED HEALTHY".equalsIgnoreCase(pending_status) || "TROUBLESHOOTING".equalsIgnoreCase(pending_status)){
				                    					String message = TraceAndSnowService.getService().getMessageByKeyForBreakfixTraceTicket(id, "to reseat asset first");					                    				
					                    				if(message==null){
					                    					TraceAndSnowService traceService = TraceAndSnowService.getService();
					                    					String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");	
					                    					
								                    		String reseatId = null;
				    			                    		String reseatNumber = null;

								                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
								                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
									            			
									                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
									                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);	
									                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		

									                    	}
								                    		
								                    		if(reseatId==null){
								                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
								                    			Thread.sleep(10000);
								                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
								                    			if(StringUtils.isNotBlank(reseatId)){
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
								                    			}
								                    		}else{
								                    			if(StringUtils.isNotBlank(reseatId)){
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
								                    			}
								                    		}
								                    		if(StringUtils.isNotBlank(reseatId)){
								                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed without any console response");
								                    			if(StringUtils.isNotBlank(tranId)) {
									                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed without any console response");
									                    		}else {
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
								                    			}
								                    		}				    			                    	
					                    				}else{
					                    					ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Asset already reseated once in this ticket, skip reseat again. PXE boot no response detected, open MAINBOARD issue.");
					                            			report.addFault(FAULT.MAINBOARD, "Potential mainboard issue", "Reseated once, Lom is good but PXEboot doesn't give any response, please check if mainboard issue", "Reseated once, Lom is good but PXEboot doesn't give any response, please check if mainboard issue");
					                    				}
				                    				}
		        			                    }else if(eth0cableissue){
		        			                    	String pending_status = ticket.get("pending_on");
				                    				if("FAILED HEALTHY".equalsIgnoreCase(pending_status) || "TROUBLESHOOTING".equalsIgnoreCase(pending_status)){
				                    					String message = TraceAndSnowService.getService().getMessageByKeyForBreakfixTraceTicket(id, "to reseat asset first");					                    				
					                    				if(message==null){
					                    					TraceAndSnowService traceService = TraceAndSnowService.getService();
					                    					String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");	
					                    					
								                    		String reseatId = null;
				    			                    		String reseatNumber = null;

								                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
								                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
									            			
									                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
									                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);	
									                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		

									                    	}
								                    		
								                    		if(reseatId==null){
								                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
								                    			Thread.sleep(10000);
								                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
								                    			if(StringUtils.isNotBlank(reseatId)){
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
								                    			}
								                    		}else{
								                    			if(StringUtils.isNotBlank(reseatId)){
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
								                    			}
								                    		}
								                    		if(StringUtils.isNotBlank(reseatId)){
								                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed with media/cable/link issue detected or booted to disk detected in pxeboot console log");
								                    			if(StringUtils.isNotBlank(tranId)) {
									                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed with media/cable/link issue detected or booted to disk detected in pxeboot console log");
									                    		}else {
								                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
								                    			}
								                    		}				    			                    	
					                    				}else{
					                    					ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Asset already reseated once in this ticket, skip reseat again.");
					                    				}
				                    				}
		        			                    }else if(eth0dhcpissue){
		        			                    	String pending_status = ticket.get("pending_on");
				                    				if("FAILED HEALTHY".equalsIgnoreCase(pending_status) || "TROUBLESHOOTING".equalsIgnoreCase(pending_status)){
				                    					TraceAndSnowService traceService = TraceAndSnowService.getService();
				                    					String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");
				                    					try{
				    			                    		String dhcpIssue = null;
				    			                    		if(jsonResult.containsKey(JobConstants.ETH0_DHCP_ISSUE)){
				    			                    			dhcpIssue = jsonResult.getString(JobConstants.ETH0_DHCP_ISSUE);
				    			                    		}	
				    			                    		boolean vrfFlipIssue = false;
				    			                    		if(jsonResult.containsKey(JobConstants.FLIPPING_VLAN_EXCEPTION) && jsonResult.getBoolean(JobConstants.FLIPPING_VLAN_EXCEPTION)){
				    			                    			vrfFlipIssue = true;
				    			                    		}
				    			                    		if(dhcpIssue!=null && !vrfFlipIssue && !portDown){
				    			                    			String vlan = null;
				    			                    			Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(ethmac, 
				    			    		                            SOURCE.DEFAULT);
				    			    		                	if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
				    			    		                		vlan = vlanEntity.getName();
				    			    		                		if(vlan!=null && vlan.contains(":")){
				    			    									vlan = vlan.substring(0, vlan.indexOf(":"));
				    			    								}
				    			    		                	}
				    			    		                	if(StringUtils.isNotBlank(vlan)) {
					    			                    			if(dhcpIssue.contains("offer not reachable")){
					    			                    				String netwkId = null;
					    			                    				String netwkNumber = null;
					    					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP offer not reachable to server on "+(vlan==null?ethmac:vlan));
					    					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
					    						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
					    						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
					    						                    	}
					    					                    		if(netwkId==null){
					    					                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP offer not reachable to server on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
					    					                    			Thread.sleep(10000);
					    					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					    					                    			if(StringUtils.isNotBlank(netwkId)){
					    					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    				                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					    					                    			}
					    					                    		}else{
					    					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
					    			                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					    					                    		}
					    					                    		if(StringUtils.isNotBlank(netwkId)){
					    					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
					    					                    			if(StringUtils.isNotBlank(tranId)) {
						    					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						    					                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						    					                    		}else {
											                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
												                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
											                    			}
					    					                    		}
					    			                    				
					    			                    			}else if(dhcpIssue.contains("discover not received")){
					    			                    				String netwkId = null;
					    			                    				String netwkNumber = null;
	
					    					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP discover not received from server on "+(vlan==null?ethmac:vlan));
					    					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
					    						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
					    						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
					    						                    	}
					    					                    		if(netwkId==null){
					    					                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP discover not received from server on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
					    					                    			Thread.sleep(10000);
					    					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					    					                    			if(StringUtils.isNotBlank(netwkId)){
					    					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    				                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					    					                    			}
					    					                    		}else{
					    					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
					    			                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					    					                    		}
					    					                    		if(StringUtils.isNotBlank(netwkId)){
					    					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
					    					                    			if(StringUtils.isNotBlank(tranId)) {
						    					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						    					                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						    					                    		}else {
											                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
												                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
											                    			}
					    					                    		}
					    			                    			}else if(dhcpIssue.contains("helper config issue detected")){
									                    				String netwkId = null;
					    			                    				String netwkNumber = null;
	
											                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP IP helper config issue detected on "+(vlan==null?ethmac:vlan));
											                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
												                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
					    						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
												                    	}
											                    		if(netwkId==null){
											                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP IP helper config issue detected on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
											                    			Thread.sleep(10000);
					    					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
											                    			if(StringUtils.isNotBlank(netwkId)){
											                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
										                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
											                    			}
											                    		}else{
											                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
									                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
											                    		}
											                    		if(StringUtils.isNotBlank(netwkId)){
											                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
											                    			if(StringUtils.isNotBlank(tranId)) {
												                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
												                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
												                    		}else {
											                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
												                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
											                    			}
											                    		}
					    			                    			}else if(dhcpIssue.contains("exhausted")){
					    			                    				
					    			                    				String infraOpsId = null;
					    			                    				String t = "DHCP IP exhausted for subnet of switch "+vlan;
					    			                    				String d = dhcpIssue + " on subnet of switch "+vlan        		
					    			                    						+"\nAfter investigating the dhcp log there's recent DHCPDISCOVER found on that mac but no following successful DHCPOFFER detected."
					    			                    						;
					    			                                    JiraClient jiraClient = JiraClient.getJiraClient();
					    			                                    if(jiraClient!=null){
					    			                                        EntityResult searchResult = jiraClient.findAllOpenTicketsWithKeyword(JiraClient.TYPES.INFRAOPS,t);
					    			                                        if(searchResult!=null && searchResult.getTotalNum()>0){
					    			                                            Entity jiraTicket = searchResult.getFirst();
					    			                                            infraOpsId = jiraTicket.get("jira_id");
					    			                                            if(StringUtils.isNotBlank(infraOpsId)){
					    						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    					                                                "open infraops ticket find for "+assetid+". set "+id+" pending on "+infraOpsId);
					    						                    			}
					    			                                        }else{
					    			                                        	
					    			                                        	infraOpsId = jiraClient.createInfraOpsTicket(rackid, assetid, t, d);
					    						                    			if(StringUtils.isNotBlank(infraOpsId)){
					    						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    					                                                "opened a new infraops ticket for "+assetid+". set "+id+" pending on "+infraOpsId);
					    						                    			}
					    			                                        }	
					    			                                        if(StringUtils.isNotBlank(infraOpsId)){
					    			                                        	String tranId = TraceAndSnowService.getService().updateTicket(id, infraOpsId, "Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
					    			                                        	if(StringUtils.isNotBlank(tranId)) {
						    			                                        	ctx.changeJobData(JobStatusEnum.EXECUTING,
						    			                                        			"Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
						    			                                        }else {
												                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
													                    					"Set pending on "+infraOpsId+ " failed for "+id);
												                    			}
					    			                                        }
					    			                                    }
					    			                    			}else{
					    			                    				String netwkId = null;
					    			                    				String netwkNumber = null;
	
					    					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP discover not received from server on "+(vlan==null?ethmac:vlan));
					    					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
					    						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
					    						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
					    						                    	}
					    					                    		if(netwkId==null){
					    					                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP discover not received from server on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
					    					                    			Thread.sleep(10000);
					    					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					    					                    			if(StringUtils.isNotBlank(netwkId)){
					    					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    				                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					    					                    			}
					    					                    		}else{
					    					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
					    			                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					    					                    		}
					    					                    		if(StringUtils.isNotBlank(netwkId)){
					    					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
					    					                    			if(StringUtils.isNotBlank(tranId)) {
						    					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						    					                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						    					                    		}else {
											                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
												                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
											                    			}
					    					                    		}
					    			                    			}
				    			    		                	}
				    				                    	}else{
				    				                    		String message = TraceAndSnowService.getService().getMessageByKeyForBreakfixTraceTicket(id, "to reseat asset first");					                    				
							                    				if(message==null){
					    				                    		String reseatId = null;
					    				                    		String reseatNumber = null;

					    				                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
					    				                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
					    					            			
					    					                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
					    					                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);		
					    					                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");

					    					                    	}
					    				                    		
					    				                    		if(reseatId==null){
					    				                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
					    				                    			Thread.sleep(10000);
					    				                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
					    				                    			if(StringUtils.isNotBlank(reseatId)){
					    				                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    			                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
					    				                    			}
					    				                    		}else{
					    				                    			if(StringUtils.isNotBlank(reseatId)){
					    				                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					    			                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
					    				                    			}
					    				                    		}
					    				                    		if(StringUtils.isNotBlank(reseatId)){
					    				                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as eth0 dhcp ip not available during pxeboot");
					    				                    			if(StringUtils.isNotBlank(tranId)) {
						    				                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
											                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed with media/cable/link issue detected");
						    				                    		}else {
										                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
											                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
										                    			}
					    				                    		}
							                    				}else{
							                    					ctx.changeJobData(JobStatusEnum.EXECUTING,
									                    					"Asset already reseated once in this ticket, skip reseat again.");
							                    				}
				    				                    	}
				    			                    		
				    			                    		try{
				    				                    		ObjectNode res = PortAutomationManager.instance().getPortStatus(mac.toUpperCase());			            			
				    					            			String status = JacksonUtil.toJSon(res);
				    					            			TraceAndSnowService.getService().updateTicket(id, "port status from switch is:<br> "+ status);
				    					            			
				    			                    		}catch(Exception ignore){}
				    			                    	
				    			                    	}catch(Exception ignore){}
				                    					
				                    					
				                    					
				                    				}
		        			                    }else {
		        			                    	try {
			        			                    	String pending_status = ticket.get("pending_on");
			        			                    	if(SnowClient.isSnowSCTicket(pending_status)) {
			        			                    		String category = SnowClient.getService().getCategoryById(pending_status);
			        			                    		String status = SnowClient.getService().getStatusById(pending_status);
			        			                    		if(StringUtils.containsIgnoreCase(category,"Network Eng Site") && !(StringUtils.containsIgnoreCase(status,"Close")||StringUtils.containsIgnoreCase(status,"Resolve"))) {
			        			                    			TraceAndSnowService.getService().closeNetworkTicket(pending_status, "closed as unable to reproduce", false);
			        			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			        			                    					"close existing pending on network ticket "+pending_status+" as issue resolved or unable to reproduce.");
			        			                    		}
			        			                    	}
		        			                    	}catch(Exception ignore) {}
		        			                    }
			                    				
		                    				}catch(Exception ignore){}
		                    				
	                    				}catch(Exception ignore){}
	                    				
	                    				
	                    				
	                    				
	                    				
	                    				//jsonResult.put(JobConstants.OPEN_TICKET,true);
		                    			ctx.changeJobData(JobStatusEnum.EXECUTING, 
		                                        "Not creating new breakfix ticket. A breakFix ticket " + ticket.get(StateConstants.TICKET_ID) +" is already opened for the asset " + assetid);
		                    			needOpen=false;
		                    			jsonResult.put(JobConstants.BF_TICKET_ID, ticket.get(StateConstants.TICKET_ID));
		                    			ctx.setResult(jsonResult);
//		                    			try {
//		    	                			DBAccess.updateNewDB("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values (?,?,?,?) ON DUPLICATE KEY UPDATE job_id=?, job_status=?, ticket_id=?", assetid, "FixAssetJob",ctx.getJobId().toString(),"FAILED",ctx.getJobId().toString(),"FAILED",ticket.get(StateConstants.TICKET_ID));
//		    	                    	}catch(Exception ignore) {}
		                    			break;
		                                //ctx.setResult(jsonResult);
		                                //return false;
	                    			}
	                    		}
	                    	}
	                    }
	                    
	                    // CLCM-5328 Remove tech refresh check when open breakfix ticket
                        // Check if the asset is going to tech refresh this month
//                        try {
//                            Entity sasset = StackStashManager.getInstance().getAssetAnalysisAssetById(assetid);
//                            if (sasset != null) {
//                                String tyear = sasset.get("techrefresh_year");
//                                String tmonth = sasset.get("techrefresh_month");
//                                String timonth = sasset.get("techrefresh_month_int");// 1 for January
//
//                                if (!StringUtils.isEmpty(tyear) && !"0".equals(tyear)) {
//                                    LOG.INFO(this, assetid +" will tech refresh at " + tmonth + " " +tyear);
//                                    int iyear = Integer.parseInt(tyear);
//                                    int imonth = Integer.parseInt(timonth);
//
//                                    Date date = new Date();
//                                    Calendar cal = Calendar.getInstance();
//                                    cal.setTime(date);
//                                    int month = cal.get(Calendar.MONTH) + 1; // zero for January, so add 1
//                                    int advanceMonth = PaasContext.getIntProperty("techrefresh.inadvance.month", 1);
//                                    int yearad = cal.get(Calendar.YEAR) - iyear;
//                                    LOG.DEBUG(this, iyear + " " + imonth + " " + month + " " + yearad);
//                                    if (imonth <= (yearad * 12 + month) + advanceMonth) {
//                                        ctx.changeJobData(JobStatusEnum.EXECUTING,
//                                                "Not creating new SASRV ticket. The asset will tech refresh at "
//                                                        + tmonth + " " + tyear);
//                                        needOpen = false;
//                                    }
//                                }
//                            }
//                        } catch (Exception e) {
//                            LOG.ERROR(this, e,
//                                    "Error happens when fetch tech refresh date from stackstash " + e.getMessage());
//                        }
	                    	                    
	                    if(needOpen && StringUtils.startsWithIgnoreCase(rackid, "LUX:")) {
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Not creating new breakfix ticket on LUX DC " + rackid + ". Setting to pending techrefresh instead.");
                			needOpen=false;
	                    }
						String region = StateServerUtil.getRegion(rackid);
						if (needOpen && StringUtils.isNotBlank(region) && StringUtils.equalsIgnoreCase(region, "SJC01")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING,
									"Not creating new breakfix ticket on SJC01 automatically");
							needOpen = false;
						}
	                    if(needOpen && (StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "SUN") || StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "ORACLE"))) {
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Not creating new breakfix ticket on manufacturer 'SUN' or 'ORACLE' automatically as the request from DCTS.");
                			needOpen=false;
	                    }
	                    if(needOpen && StringUtils.equalsIgnoreCase(rresource, "RR-Eval")) {
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Not creating new breakfix ticket on RR-Eval automatically as the request from HWE.");
                			needOpen=false;
	                    }
	                    try {
		                    EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetid.toLowerCase(), 1, false);	            
				            if (sresult != null && sresult.getResult() != null) {
				                for (Entity s : sresult.getResult()) {				                																    						    		
								if(StringUtils.equalsIgnoreCase(s.get(StateConstants.CAPACITY_SUBSTATE), "FailinPlace")
										|| StringUtils.equalsIgnoreCase(s.get(StateConstants.CAPACITY_SUBSTATE), "TechRefresh")) {
									LOG.INFO(this,"Not creating new breakfix ticket as capacity substate is FailinPlace or TechRefresh");
									needOpen=false;
									break;
				                    }					    																				
				                }
				            }
	                    }catch(Exception ignore) {}
	                    
	                    if(needOpen) {
	                    	try {
		                    	List<Entity> entities = SnowClient.getService().queryActiveOnboardTicketsByLocation(Validator.getRackLocation(rackid));
		                    	if(entities!=null && entities.size()>0){
		                			String number = entities.get(0).get("number");			            		
			            			ctx.changeJobData(JobStatusEnum.EXECUTING, 
		                                    "Not creating new breakfix ticket as an active onboarding ticket exists: "+number);
		                			needOpen=false;
			            		}		                    	
	                    	}catch(Exception ignore) {}
	                    }
	                    
	            		
	                    try {
		                    Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackid), false);
	            			Calendar calendar = Calendar.getInstance();
	            		    calendar.setTime(new Date());
	            		    calendar.add(Calendar.DATE, 30);
	            		    Date threshold = calendar.getTime();
	            			if(logicalTR!=null && threshold.after(logicalTR)) {
	            				ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                                    "Not creating new breakfix ticket as coming(in 1 month) logical decom date in SNow");
	            				needOpen=false;
	            			}
	                    }catch(Exception ignore) {}
	                    
	                    
	                    try {	                    
	            			if(StringUtils.endsWith(rackid, "00:00")) {
	            				ctx.changeJobData(JobStatusEnum.EXECUTING, 
	            						"Not creating new breakfix ticket as rack is in storage location "+rackid);
	            				needOpen=false;
	            			}
	                    }catch(Exception ignore) {}
            			
	                    if(needOpen){
		                    String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");	
		                    TraceAndSnowService traceService = TraceAndSnowService.getService();
		                    if(passthrough) {
		                    	title = "Passthrough-" + title;
			                    jsonResult.put(JobConstants.PASSTHROUGH_RECORD, faultDesc);

								try {
									String regex = "DeviceSN:\\s*([^);]+)";
									Pattern pattern = Pattern.compile(regex);
									Matcher matcher = pattern.matcher(faultDesc);
									List<String> diskKernelErrorSNs = new ArrayList<>();
									while (matcher.find()) {
										diskKernelErrorSNs.add(matcher.group(1));
									}

									if (StringUtils.isNotBlank(faultDesc) && StringUtils.containsIgnoreCase(faultDesc, "DiskKernelError") && !diskKernelErrorSNs.isEmpty()) {
										JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
										StringBuilder temporDescBuilder = new StringBuilder("\n\n");

										for (String serialNumber : diskKernelErrorSNs) {
											int diskKernelErrorCount = userData != null && userData.containsKey("NPD_DiskKernelError_on_" + serialNumber)
													? userData.getInt("NPD_DiskKernelError_on_" + serialNumber) + 1
													: 1;
											int occurrenceCount = (StringUtils.isNotBlank(description) && StringUtils.isNotBlank(serialNumber))
													? StringUtils.countMatches(description, serialNumber)
													: 1;
											userData.put("NPD_DiskKernelError_on_" + serialNumber, diskKernelErrorCount);
											String updateMessage = userData.containsKey("NPD_DiskKernelError_on_" + serialNumber)
													? "update NPD:DiskKernelError count for asset " + assetid + "on disk: " + serialNumber
													: "initialize NPD:DiskKernelError count for asset " + assetid + "on disk: " + serialNumber;
											StateUpdate.setReparoUserData(assetid, userData, ctx.getJobStateData().getOwner(), updateMessage);
											if (needDualWrite) {
												try {
													StateUpdate.sddzSetReparoUserData(assetid, userData, ctx.getJobStateData().getOwner(), updateMessage);
												} catch (Exception e) {
													LOG.ERROR(this, e, "sddz setReparoUserData failed for asset " + assetid);
												}
											}

											String action = (diskKernelErrorCount > 1 || occurrenceCount > 1)
													? "Replace Disk"
													: "Reseat Disk";
											String situation;
											if (diskKernelErrorCount > 1) {
												situation = "more than one kernel error occurred";
											} else if (occurrenceCount > 1) {
												situation = "a kernel error occurred and the smart test failed";
											} else {
												situation = "first occurrence of a kernel error";
											}

											temporDescBuilder.append("DiskKernelError - ")
													.append(action)
													.append("(")
													.append(situation)
													.append(")")
													.append(" - ")
													.append(serialNumber)
													.append(";\n");
										}
										description = temporDescBuilder.append("\n\n").append(description).toString();
									}
								} catch (Exception ignore) {}
		                    }
		                    if (StringUtils.containsIgnoreCase(faultDesc,
		                            "need keep this ticket open until HWE finish investigation")) {
		                        title = TraceAndSnowService.PENDING_HWE_REVIEW_PREFIX + title;
		                    }
		                    id = traceService.createBreakfix(rackid, assetid, assettag, 
	                        ip, cos, rresource, title, description, BuildTickets.TYPE_BREAKFIX, subtype, null, app, faults, 
	                        traceUser, null, null, null, null);
		                    
		                    if(StringUtils.startsWithIgnoreCase(id, "Failure creating ticket")) {
		                    	id = null;
		                    }
		                    
		                    //check if need open site reseat or netwk switch down ticket automatically
		                    if(id!=null){		                    	
			                    boolean nolomip = jsonResult.containsKey(JobConstants.NO_LOM_IP) && jsonResult.getBoolean(JobConstants.NO_LOM_IP);
			                    boolean nopingablelomip = jsonResult.containsKey(JobConstants.NO_PINGABLE_LOM_IP) && jsonResult.getBoolean(JobConstants.NO_PINGABLE_LOM_IP);
			                    boolean fixlomfail = jsonResult.containsKey(JobConstants.FIX_LOM_RESULT) && !jsonResult.getBoolean(JobConstants.FIX_LOM_RESULT);
			                    if(nolomip||nopingablelomip||fixlomfail){
			                    	
			                    	
			                    	String dhcpIssue = null;
		                    		if(jsonResult.containsKey(JobConstants.LOM_DHCP_ISSUE)){
		                    			dhcpIssue = jsonResult.getString(JobConstants.LOM_DHCP_ISSUE);
		                    		}
		                    		
		                    		String vlan = null;
		                    		Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(mac, 
				                            SOURCE.DEFAULT);
		                    		if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
				                		vlan = vlanEntity.getName();
				                		if(vlan!=null && vlan.contains(":")){
											vlan = vlan.substring(0, vlan.indexOf(":"));
										}
				                	}
		                    		if(StringUtils.isNotBlank(vlan)) {
			                    		if(dhcpIssue!=null && StringUtils.containsIgnoreCase(dhcpIssue,"DHCP in wrong subnet")){
			                    			TraceAndSnowService.getService().updateTicket(id, "LOGICAL_FIX - DHCP NO FREE LEASES", "Set pending on 'LOGICAL_FIX - DHCP NO FREE LEASES' to fix vlan/subnet issue for booting");
			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                    					"Set pending on 'LOGICAL_FIX - DHCP NO FREE LEASES' to fix vlan/subnet issue for booting");
			                    			
			                    		}else if(dhcpIssue!=null && StringUtils.isNotBlank(vlan)){
			                    			if(dhcpIssue.contains("offer not reachable")){
			                    				String netwkId = null;
			                    				String netwkNumber = null;
					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", dhcpIssue+" on "+(vlan==null?mac:vlan));
					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
						                    	}
					                    		if(netwkId==null){
					                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, dhcpIssue+" on "+(vlan==null?mac:vlan), traceUser, "julmer");
					                    			Thread.sleep(10000);
					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					                    			if(StringUtils.isNotBlank(netwkId)){
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    			}
					                    		}else{
					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    		}
					                    		if(StringUtils.isNotBlank(netwkId)){
					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
					                    			if(StringUtils.isNotBlank(tranId)) {
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    		}else {
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
					                    			}
					                    			
					                    		}
			                    				
			                    			}else if(dhcpIssue.contains("discover not received")){
			                    				String netwkId = null;
			                    				String netwkNumber = null;
	
					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP discover not received from server on "+(vlan==null?mac:vlan));
					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
						                    	}
					                    		if(netwkId==null){
					                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP discover not received from server on "+(vlan==null?mac:vlan), traceUser, "julmer");
					                    			Thread.sleep(10000);
					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					                    			if(StringUtils.isNotBlank(netwkId)){
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    			}
					                    		}else{
					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    		}
					                    		if(StringUtils.isNotBlank(netwkId)){
					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
					                    			if(StringUtils.isNotBlank(tranId)) {
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    		}else {
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
					                    			}
					                    		}
			                    			}else if(dhcpIssue.contains("helper config issue detected")){
			                    				String netwkId = null;
			                    				String netwkNumber = null;
	
					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP IP helper config issue detected on "+(vlan==null?mac:vlan));
					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
						                    	}
					                    		if(netwkId==null){
					                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP IP helper config issue detected on "+(vlan==null?mac:vlan), traceUser, "julmer");
					                    			Thread.sleep(10000);
					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					                    			if(StringUtils.isNotBlank(netwkId)){
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    			}
					                    		}else{
					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    		}
					                    		if(StringUtils.isNotBlank(netwkId)){
					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
					                    			if(StringUtils.isNotBlank(tranId)) {
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    		}else {
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
					                    			}
					                    		}
			                    			}else if(dhcpIssue.contains("exhausted")){
			                    				
			                    				String infraOpsId = null;
			                    				String t = "DHCP IP exhausted for subnet of switch "+vlan;
			                    				String d = dhcpIssue + " on subnet of switch "+vlan        		
			                    						+"\nAfter investigating the dhcp log there's recent DHCPDISCOVER found on that mac but no following successful DHCPOFFER detected."
			                    						;
			                                    JiraClient jiraClient = JiraClient.getJiraClient();
			                                    if(jiraClient!=null){
			                                        EntityResult searchResult = jiraClient.findAllOpenTicketsWithKeyword(JiraClient.TYPES.INFRAOPS,t);
			                                        if(searchResult!=null && searchResult.getTotalNum()>0){
			                                            Entity ticket = searchResult.getFirst();
			                                            infraOpsId = ticket.get("jira_id");
			                                            if(StringUtils.isNotBlank(infraOpsId)){
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                                "open infraops ticket find for "+assetid+". set "+id+" pending on "+infraOpsId);
						                    			}
			                                        }else{
			                                        	
			                                        	infraOpsId = jiraClient.createInfraOpsTicket(rackid, assetid, t, d);
						                    			if(StringUtils.isNotBlank(infraOpsId)){
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                                "opened a new infraops ticket for "+assetid+". set "+id+" pending on "+infraOpsId);
						                    			}
			                                        }	
			                                        if(StringUtils.isNotBlank(infraOpsId)){
			                                        	String tranId = TraceAndSnowService.getService().updateTicket(id, infraOpsId, "Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
			                                        	if(StringUtils.isNotBlank(tranId)) {
				                                        	ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                        			"Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
				                                        }else {
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+infraOpsId+ " failed for "+id);
						                    			}
			                                        }
			                                    }
			                    			}
				                    	}else{
				                    	
					                    	
					                    	Chassis c = new Chassis();
					            			EntityResult loms = c.getLomsForRack(rackid);		            			
					            			boolean isBulk = true;
					            			boolean isChassisLevel = true;
					            			float percent = -1;
					            			if(loms!=null && loms.getResult()!=null){
					            				int notpingable = 0;
					            				int total = loms.getTotalNum();
					            				for(Entity e: loms.getResult()){
			            							if(!"true".equalsIgnoreCase(e.get(StateConstants.PINGABLE))){
			            								notpingable++;            								
			            							}
				            					}			            				
					            				if(total>0){
					            					percent = notpingable/total;
					            				}
					            				
					            				for(Entity e: loms.getResult()){
					            					if(e.getName().equalsIgnoreCase(assetid)){
					            						if(StringUtils.isNotBlank(e.get(StateConstants.LOMVLAN))){
					            							vlan = e.get(StateConstants.LOMVLAN);
					            						}
					            					}
					            				}
					            				if(StringUtils.isNotBlank(vlan)){
					            					for(Entity e: loms.getResult()){
					            						if(vlan.equalsIgnoreCase(e.get(StateConstants.LOMVLAN))){
					            							if("true".equalsIgnoreCase(e.get(StateConstants.PINGABLE)) || StringUtils.isNotBlank(e.get(StateConstants.OSP_IP))){
					            								isBulk = false;
					            								break;
					            							}
					            						}
					            					}
					            				}else{
					            					for(Entity e: loms.getResult()){
				            							if("true".equalsIgnoreCase(e.get(StateConstants.PINGABLE))){
				            								isBulk = false;
				            								break;
				            							}
					            					}
					            				}
					            				for(Entity e: loms.getResult()){
					            					if(parenttag!=null && parenttag.equalsIgnoreCase(e.get(StateConstants.PARENTTAG))){
				            							if("true".equalsIgnoreCase(e.get(StateConstants.PINGABLE))){
				            								isChassisLevel = false;
				            								break;
				            							}
				            						}
				            					}
					            			}else{
					            				isBulk = false;
					            				isChassisLevel = false;
					            			}
					            			
					            			
					                    	
					                    	if(isBulk){
					                    		String netwkId = null;
					                    		String netwkNumber = null;
					                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", (StringUtils.isBlank(vlan)?rackid:vlan) + " - all servers on switch unreachable");
					                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
						                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
						                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
						                    	}
					                    		if(netwkId==null){
					                    			netwkId = traceService.createSwitchDownTicket(vlan, rackid, traceUser, "julmer");
					                    			Thread.sleep(10000);
					                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
					                    			if(StringUtils.isNotBlank(netwkId)){
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "opened a new network ticket for "+vlan+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    			}
					                    		}else{
					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "open network ticket find for "+vlan+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
					                    		}
					                    		if(StringUtils.isNotBlank(netwkId)){
					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix switch "+ vlan+" first as all lom not reachable on this rack.");
					                    			if(StringUtils.isNotBlank(tranId)) {
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix switch "+ vlan+" first as all lom not reachable on this rack.");
						                    		}else {
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
					                    			}
					                    		}
					                    	}else if(isChassisLevel){
					                    		TraceAndSnowService.getService().updateTicket(id, "chassis", "Set pending on chassis as all lom not reachable on this chassis "+parenttag);
				                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
				                    					"Set pending on chassis as all lom not reachable on this chassis "+parenttag);
					                    	}else{
					                    		String reseatId = null;
					                    		String reseatNumber = null;
					                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
					                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
						            			
						                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
						                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);		
						                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		
	
						                    	}
					                    		
					                    		if(reseatId==null){
					                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
					                    			Thread.sleep(10000);
					                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
					                    			if(StringUtils.isNotBlank(reseatId)){
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
					                    			}
					                    		}else{
					                    			if(StringUtils.isNotBlank(reseatId)){
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
					                    			}
					                    		}
					                    		if(StringUtils.isNotBlank(reseatId)){
					                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as lom not reachable");
					                    			if(StringUtils.isNotBlank(tranId)) {
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as lom not reachable");
						                    		}else {
					                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
					                    			}
					                    		}
					                    	
				                    		
					                    		try{
						                    		ObjectNode res = PortAutomationManager.instance().getPortStatus(mac.toUpperCase());			            			
							            			String status = JacksonUtil.toJSon(res);
							            			TraceAndSnowService.getService().updateTicket(id, "port status from switch is:<br> "+ status);
							            			if(percent>0){
							            				TraceAndSnowService.getService().updateTicket(id, "not pingable lom on the whole rack is "+ (int)(percent*100)+"%.");
							            			}
					                    		}catch(Exception ignore){}
					                    	}
				                    	}
		                    		}
			                    	
			                    }else if(failPowerOn || (pxelogisnull && failPXE)){
			                    	String reseatId = null;
			                    	String reseatNumber = null;

		                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
		                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
			            			
			                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
			                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);		
			                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		

			                    	}
		                    		
		                    		if(reseatId==null){
		                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
		                    			Thread.sleep(10000);
		                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
		                    			if(StringUtils.isNotBlank(reseatId)){
		                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
		                    			}
		                    		}else{
		                    			if(StringUtils.isNotBlank(reseatId)){
		                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
		                    			}
		                    		}
		                    		if(StringUtils.isNotBlank(reseatId)){		                    			
		                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as "+(failPowerOn?"ipmi power on failed":"pxeboot failed without any console response"));
		                    			if(StringUtils.isNotBlank(tranId)) {
			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as "+(failPowerOn?"ipmi power on failed":"pxeboot failed without any console response"));
			                    		}else {
		                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
			                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
		                    			}
		                    		}
			                    }else if(eth0cableissue){			                    	
		                    		String reseatId = null;
			                    	String reseatNumber = null;

		                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
		                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
			            			
			                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
			                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);	
			                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");				                    		

			                    	}
		                    		
		                    		if(reseatId==null){
		                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
		                    			Thread.sleep(10000);
		                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
		                    			if(StringUtils.isNotBlank(reseatId)){
		                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
		                    			}
		                    		}else{
		                    			if(StringUtils.isNotBlank(reseatId)){
		                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
		                    			}
		                    		}
		                    		if(StringUtils.isNotBlank(reseatId)){
		                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed with media/cable/link issue detected in pxeboot console log");
		                    			if(StringUtils.isNotBlank(tranId)) {
			                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
			                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as pxeboot failed with media/cable/link issue detected in pxeboot console log");
			                    		}else {
		                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
			                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
		                    			}
		                    		}
			                    }else if(eth0dhcpissue){
			                    	
			                    	try{
			                    		String dhcpIssue = null;
			                    		if(jsonResult.containsKey(JobConstants.ETH0_DHCP_ISSUE)){
			                    			dhcpIssue = jsonResult.getString(JobConstants.ETH0_DHCP_ISSUE);
			                    		}		
			                    		boolean vrfFlipIssue = false;
			                    		if(jsonResult.containsKey(JobConstants.FLIPPING_VLAN_EXCEPTION) && jsonResult.getBoolean(JobConstants.FLIPPING_VLAN_EXCEPTION)){
			                    			vrfFlipIssue = true;
			                    		}
			                    		if(dhcpIssue!=null && !vrfFlipIssue && !portDown){
			                    			String vlan = null;
			                    			Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(ethmac, 
			    		                            SOURCE.DEFAULT);
			    		                	if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
			    		                		vlan = vlanEntity.getName();
			    		                		if(vlan!=null && vlan.contains(":")){
			    									vlan = vlan.substring(0, vlan.indexOf(":"));
			    								}
			    		                	}
			    		                	if(StringUtils.isNotBlank(vlan)) {
				                    			if(dhcpIssue.contains("offer not reachable")){
				                    				String netwkId = null;
				                    				String netwkNumber = null;
	
						                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP offer not reachable to server on "+(vlan==null?ethmac:vlan));
						                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
							                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
							                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
							                    		 
							                    	}
						                    		if(netwkId==null){
						                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP offer not reachable to server on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
						                    			Thread.sleep(10000);
						                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
						                    			if(StringUtils.isNotBlank(netwkId)){
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    			}
						                    		}else{
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    		}
						                    		if(StringUtils.isNotBlank(netwkId)){
						                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    			if(StringUtils.isNotBlank(tranId)) {
							                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
							                    		}else {
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
						                    			}
						                    		}
				                    				
				                    			}else if(dhcpIssue.contains("discover not received")){
				                    				String netwkId = null;
				                    				String netwkNumber = null;
	
						                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP discover not received from server on "+(vlan==null?ethmac:vlan));
						                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
							                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
							                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
							                    	}
						                    		if(netwkId==null){
						                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP discover not received from server on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
						                    			Thread.sleep(10000);
						                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
						                    			if(StringUtils.isNotBlank(netwkId)){
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    			}
						                    		}else{
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    		}
						                    		if(StringUtils.isNotBlank(netwkId)){
						                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    			if(StringUtils.isNotBlank(tranId)) {
							                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
							                    		}else {
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
						                    			}
						                    		}
				                    			}else if(dhcpIssue.contains("helper config issue detected")){
				                    				String netwkId = null;
				                    				String netwkNumber = null;
	
						                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP IP helper config issue detected on "+(vlan==null?ethmac:vlan));
						                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
							                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
							                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
	
							                    	}
						                    		if(netwkId==null){
						                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP IP helper config issue detected on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
						                    			Thread.sleep(10000);
						                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
						                    			if(StringUtils.isNotBlank(netwkId)){
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    			}
						                    		}else{
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    		}
						                    		if(StringUtils.isNotBlank(netwkId)){
						                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    			if(StringUtils.isNotBlank(tranId)) {
							                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
							                    		}else {
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
						                    			}
						                    		}
				                    			}else if(dhcpIssue.contains("exhausted")){
				                    				
				                    				String infraOpsId = null;
				                    				String t = "DHCP IP exhausted for subnet of switch "+vlan;
				                    				String d = dhcpIssue + " on subnet of switch "+vlan        		
				                    						+"\nAfter investigating the dhcp log there's recent DHCPDISCOVER found on that mac but no following successful DHCPOFFER detected."
				                    						;
				                                    JiraClient jiraClient = JiraClient.getJiraClient();
				                                    if(jiraClient!=null){
				                                        EntityResult searchResult = jiraClient.findAllOpenTicketsWithKeyword(JiraClient.TYPES.INFRAOPS,t);
				                                        if(searchResult!=null && searchResult.getTotalNum()>0){
				                                            Entity ticket = searchResult.getFirst();
				                                            infraOpsId = ticket.get("jira_id");
				                                            if(StringUtils.isNotBlank(infraOpsId)){
							                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                                                "open infraops ticket find for "+assetid+". set "+id+" pending on "+infraOpsId);
							                    			}
				                                        }else{
				                                        	
				                                        	infraOpsId = jiraClient.createInfraOpsTicket(rackid, assetid, t, d);
							                    			if(StringUtils.isNotBlank(infraOpsId)){
							                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
						                                                "opened a new infraops ticket for "+assetid+". set "+id+" pending on "+infraOpsId);
							                    			}
				                                        }	
				                                        if(StringUtils.isNotBlank(infraOpsId)){
				                                        	String tranId = TraceAndSnowService.getService().updateTicket(id, infraOpsId, "Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
				                                        	if(StringUtils.isNotBlank(tranId)) {
					                                        	ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                        			"Set pending on "+infraOpsId+ " to fix dhcp issue "+dhcpIssue);
					                                        }else {
							                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
								                    					"Set pending on "+infraOpsId+ " failed for "+id);
							                    			}
				                                        }
				                                    }
				                    			}else{
				                    				String netwkId = null;
				                    				String netwkNumber = null;
	
						                    		EntityResult openNetwk = traceService.findOpenTicketByTitle("FIND_NETWK_PPM", "DHCP discover not received from server on "+(vlan==null?ethmac:vlan));
						                    		if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
							                    		 netwkId = openNetwk.getResult().get(0).get(StateConstants.TICKET_ID);
							                    		 netwkNumber = openNetwk.getResult().get(0).get("sctask_id");
							                    	}
						                    		if(netwkId==null){
						                    			netwkId = traceService.createDHCPOfferUnreachableTicket(assetid, "DHCP discover not received from server on "+(vlan==null?ethmac:vlan), traceUser, "julmer");
						                    			Thread.sleep(10000);
						                    			netwkNumber = traceService.getScTaskTicketNumber(netwkId);
						                    			if(StringUtils.isNotBlank(netwkId)){
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                                                "opened a new network ticket for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    			}
						                    		}else{
						                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
				                                                "open network ticket find for "+assetid+". set "+id+" pending on "+(netwkNumber==null?netwkId:netwkNumber));
						                    		}
						                    		if(StringUtils.isNotBlank(netwkId)){
						                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (netwkNumber==null?netwkId:netwkNumber), "Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
						                    			if(StringUtils.isNotBlank(tranId)) {
							                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " to fix network issue first as "+dhcpIssue);
							                    		}else {
						                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
							                    					"Set pending on "+(netwkNumber==null?netwkId:netwkNumber)+ " failed for "+id);
						                    			}
						                    		}
				                    			}
			    		                	}
				                    	}else{
				                    		String reseatId = null;
				                    		String reseatNumber = null;

				                    		String t = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackid+" "+assetid;			                    		
				                    		EntityResult openReseat = traceService.findOpenTicketByTitle("FIND_SITES", t);
					            			
					                    	if(openReseat!=null && openReseat.getResult()!=null && openReseat.getResult().size()>0){
					                    		reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);	
					                    		reseatNumber = openReseat.getResult().get(0).get("sctask_id");

					                    	}
				                    		
				                    		if(reseatId==null){
				                    			reseatId = traceService.createReseatTicket(stype, rackid, assetid, serial, assettag, parenttag, traceUser, "julmer", id, portDown);
				                    			Thread.sleep(10000);
				                    			reseatNumber = traceService.getScTaskTicketNumber(reseatId);
				                    			if(StringUtils.isNotBlank(reseatId)){
				                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "opened a new reseat ticket for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
				                    			}
				                    		}else{
				                    			if(StringUtils.isNotBlank(reseatId)){
				                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
			                                                "open reseat ticket find for "+assetid+". set "+id+" pending on "+(reseatNumber==null?reseatId:reseatNumber));
				                    			}
				                    		}
				                    		if(StringUtils.isNotBlank(reseatId)){
				                    			String tranId = TraceAndSnowService.getService().updateTicket(id, (reseatNumber==null?reseatId:reseatNumber), "Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as eth0 dhcp ip not available during pxeboot");
				                    			if(StringUtils.isNotBlank(tranId)) {
					                    			ctx.changeJobData(JobStatusEnum.EXECUTING,
					                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " to reseat asset first as eth0 dhcp ip not available during pxeboot");
					                    		}else {
				                    				ctx.changeJobData(JobStatusEnum.EXECUTING,
					                    					"Set pending on "+(reseatNumber==null?reseatId:reseatNumber)+ " failed for "+id);
				                    			}
				                    		}
				                    	}
			                    		
			                    		try{
				                    		ObjectNode res = PortAutomationManager.instance().getPortStatus(mac.toUpperCase());			            			
					            			String status = JacksonUtil.toJSon(res);
					            			TraceAndSnowService.getService().updateTicket(id, "port status from switch is:<br> "+ status);
					            			
			                    		}catch(Exception ignore){}
			                    	
			                    	}catch(Exception ignore){}
			                    }else {
			                    	ctx.changeJobData(JobStatusEnum.EXECUTING,
		    		                        "start to scan if need auto create l1 ticket" );
			                    	//l2 auto ticketing for hw issues
			                    	try {
				                    	String tt = "Auto Created IH4WS - "+asset.get(StateConstants.MANUFACTURER)+" - "+asset.getName()+ " - "+asset.get(StateConstants.LOCATIONCODE)+" U"+asset.get(StateConstants.RACKUNITNO)+" - AT# "+asset.get(StateConstants.TAG)+" - SN# "+asset.get(StateConstants.SERIAL);
				                        String desc = "Issue:\n" + 
				                        		report.getHWFaultsDetails()+"\n" + 
				                        		"___\n" + 
				                        		"\n" + 
				                        		"Server info:\n" + 
				                        		"\n" + 
				                        		"Location: "+asset.get(StateConstants.LOCATIONCODE)+" U:"+asset.get(StateConstants.RACKUNITNO)+"\n" + 
				                        		"Asset Tag: "+asset.get(StateConstants.TAG)+"\n" + 
				                        		"Parent Tag: "+asset.get(StateConstants.PARENTTAG)+"\n" + 
				                        		"Serial: "+asset.get(StateConstants.SERIAL)+"\n" + 
				                        		"FQDN: "+asset.get(StateConstants.FQDN)+"\n" + 
				                        		"BMC IP: "+asset.get(StateConstants.BMC_IPADDRESS)+"\n" + 
				                        		"BMC MAC: "+asset.get(StateConstants.MAC)+"\n" + 
				                        		"Prod IP: "+asset.get(StateConstants.IPADDRESS)+"\n" + 
				                        		"Prod MAC: "+asset.get(StateConstants.ETHMAC)+"\n" + 
				                        		"Model: "+asset.get(StateConstants.MANUFACTURER)+" "+asset.get(StateConstants.MODEL)+" "+asset.get(StateConstants.SUBTYPE)+"\n" + 
				                        		"RR-Label: "+asset.get(StateConstants.RESERVED_RESOURCE)+"\n" + 
				                        		"SKU: "+asset.get(StateConstants.SKU)+"\n" + 
				                        		"Address:\n" + 
				                        		"XX\n" + 
				                        		"\n" + 
				                        		"Created by: u_sa_ebay_reparo\n" + 
				                        		"___\n" + 
				                        		"L1 ACTIONS:\n" + 
				                        		"-WORK PERFORMED: \n" + 
				                        		"-AT MiniOS Y/N?: \n" + 
				                        		" \n" + 
				                        		"IPs & MACs (required if MB replaced or server indicated unreachable):\n" + 
				                        		"-BMC IP: \n" + 
				                        		"-BMC MAC: \n" + 
				                        		"-MiniOS IP: \n" + 
				                        		"-MiniOS MAC: \n" + 				                        		 
				                        		"";
	
				            			
				                        List<L1AutoTicketRule> rules = L1AutoTicketRuleAccess.getAllEnabledL1AutoTicketRules();
				                    	if(rules!=null) {
				                        	for (L1AutoTicketRule rule : rules) {
				                        		String faultType = rule.getFault_type();
				                        		if(StringUtils.containsIgnoreCase(report.getFaults(), faultType) && (report.getHWFaultsSize()==1 || (report.getHWFaultsSize()==2 && StringUtils.containsIgnoreCase(report.getFaults(), "HARDWARE")))) {
				                        			String sku = asset.get(StateConstants.SKU);
				                        			if(StringUtils.containsIgnoreCase(rule.getSku_list(),sku)) {
				                        				String vendor = asset.get(StateConstants.MANUFACTURER);
				                            			if(StringUtils.containsIgnoreCase(rule.getVendor_list(),vendor)) {
				                                			if(StringUtils.isBlank(rule.getKeyword()) || StringUtils.containsIgnoreCase(report.getHWFaultsDetails(),rule.getKeyword())) {
				                                				if(StringUtils.isBlank(rule.getNokeyword()) || !StringUtils.containsIgnoreCase(report.getHWFaultsDetails(),rule.getNokeyword())) {
					                                				ctx.changeJobData(JobStatusEnum.EXECUTING,
					            		    		                        "rule matched. start to creating l1 ticket..." );
					                                				String scId = null;
					                                				int retry = 30;
					                                				while(retry>0) {
					                                					Thread.sleep(6000);
					                                					scId = TraceAndSnowService.getService().getScTaskTicketNumber(id);
					                                					if(StringUtils.isNotBlank(scId)) {
					                                						break;
					                                					}
					                                					retry--;
					                                				}
					                                				String l1assignee  = L1AutoTicketAssigneeAccess.getBestMatchAssignee(assetid, rackid, StateServerUtil.getDataCenter(rackid), "L1"); 					                                				
					            			                        if(StringUtils.isBlank(l1assignee)) {
					            			                        	ctx.changeJobData(JobStatusEnum.EXECUTING,
					                		    		                        "l1 ticket creation skipped as no assignee available" );
					                            					}else {
					                            						ctx.changeJobData(JobStatusEnum.EXECUTING,
					                		    		                        "l1 ticket assignee selected "+ l1assignee);
						                                				String tid = SnowClient.getService().createL1Request(id, null, rule.getL1_subtype(), tt, desc, asset.get(StateConstants.TAG), 3, null, l1assignee);
						                                				
						                                				if(SnowClient.isSnowTicket(tid)) {
						                                					String l1ScId = null;
							                                				retry = 30;
							                                				while(retry>0) {
							                                					Thread.sleep(6000);
							                                					l1ScId = TraceAndSnowService.getService().getScTaskTicketNumber(tid);
							                                					if(StringUtils.isNotBlank(l1ScId)) {
							                                						break;
							                                					}
							                                					retry--;
							                                				}
						                                					ctx.changeJobData(JobStatusEnum.EXECUTING,
						                		    		                        "l1 ticket created successfully "+(StringUtils.isNotBlank(l1ScId)?l1ScId:tid));				                                					
						                            						id = TraceAndSnowService.getService().updateL2PendingOnStatus(id, "L1", report.getHWFaultsDetails(), rule.getL1_subtype(), "set pending on to L1 ticket "+ (StringUtils.isNotBlank(l1ScId)?l1ScId:tid));
						                            						if(SnowClient.isSnowTicket(id)) {
							                                					ctx.changeJobData(JobStatusEnum.EXECUTING,
							                		    		                        "set pending on to L1 successfully on "+ (StringUtils.isNotBlank(scId)?scId:id));
						                                					}
						                            						/*
						                                					String assignee = L1AutoTicketAssigneeAccess.getBestMatchAssignee(assetid, rackid, StateServerUtil.getDataCenter(rackid), "L1");
						                                					if(StringUtils.isNotBlank(assignee)) {				                                						
							                                					tid = SnowClient.getService().updateTicket(tid, SnowClient.UpdateType.SCTASK, "\"assigned_to\":\""+assignee+"\"");
							                                					if(SnowClient.isSnowTicket(tid)) {
								                                					ctx.changeJobData(JobStatusEnum.EXECUTING,
								                		    		                        "l1 ticket assigned successfully to "+ assignee);
							                                					}
						                                					}*/
						                                				}else {
						                                					ctx.changeJobData(JobStatusEnum.EXECUTING,
						                		    		                        "l1 ticket created failed." );
						                                				}
					                            					}
					                                			}
				                                			}
				                            			}
				                        			}
				                        		}
				                        	}
				                    	}
			                    	}catch(Exception ignore) {}
			                    }
		                    }else{
		                    	ctx.changeJobData(JobStatusEnum.EXECUTING,
				                        "Breakfix ticket creation failed. Returned ticket id is null.");
		                    }
		                    
	                    }
	                    if(id!=null){
	                    	jsonResult.put(JobConstants.OPEN_TICKET,true);
	                    	jsonResult.put(JobConstants.BF_TICKET_ID,id);	
	                    	ctx.setResult(jsonResult);
//	                    	try {
//	                			DBAccess.updateNewDB("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values (?,?,?,?) ON DUPLICATE KEY UPDATE job_id=?, job_status=?, ticket_id=?", assetid, "FixAssetJob",ctx.getJobId().toString(),"FAILED",ctx.getJobId().toString(),"FAILED",id);
//	                    	}catch(Exception ignore) {}
	                    	
	                    	if(!"None".equalsIgnoreCase(report.getHWFaultsDetails())) {
		                    	try {
			                		JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
			                        if (userData == null) {
			                            userData = new JSONObject();
			                        }
			                        JSONObject breakfixReasonData = new JSONObject();
			                        String reason = report.getHWFaultsDetails();
			                        
			                        breakfixReasonData.put("ticket", id);
			                        breakfixReasonData.put("time", System.currentTimeMillis());
			                        breakfixReasonData.put("reason", reason);
			                        
			                        userData.put("latest_breakfixreason", breakfixReasonData);
				                        StateUpdate.setReparoUserData(assetid, userData, "reparo_admin", "Set latest breakfix reason for "+id);
				                        if (needDualWrite) {
				                        	try {
				                        		StateUpdate.sddzSetReparoUserData(assetid, userData, "reparo_admin", "Set latest breakfix reason for "+id);
				                        	} catch (Exception e) {
				                        		LOG.ERROR(this, e, "sddz setReparoUserData failed for asset " + assetid);
				                        	}
				                        }
			                        ctx.changeJobData(JobStatusEnum.EXECUTING,
		    		                        "update latest breakfix reason for "+id+" succeed." );
		                    	}catch(Exception e) {
		                    		ctx.changeJobData(JobStatusEnum.EXECUTING,
		    		                        "update latest breakfix reason for "+id+" failed." +e.getMessage());
		                    	}
	                    	}
	                    	
	                    	if(jsonResult.containsKey(JobConstants.LOG_KEY) && StringUtils.isNotBlank(jsonResult.getString(JobConstants.LOG_KEY))){
	                    		ReparoLogfile rlf = MongoReparoLogfileDao.getInstance().readByOid(jsonResult.getString(JobConstants.LOG_KEY));
	                			if (rlf!=null){
	                				String consoleLog = rlf.getDetail();
	                				TraceAndSnowService.getService().addAttachment(id, "hw-validation-console.log", consoleLog, "1", false);
		                            LOG.INFO(this, "upload hw validation console log for " + asset + " to ticket " + id);
	                				
	                			}
		                    	
	                    	}
	                    }
	                    String reportFault = report.getFaults();		                   
	                    String health = asset.get(StateConstants.HEALTH);	                    
	                    if ("HEALTHY".equalsIgnoreCase(reportFault)) {
	                    	if (!StringUtil.isBlank(health)){
	                    		jsonResult.put(JobConstants.REASON, health);
	                    	}else{
	                    		jsonResult.put(JobConstants.REASON, "Breakfix fired as the asset is unstable and always down, but more detail reason can be provided from Reparo diagnostic.");
	                    	}	                    	
	                    }else{
	                    	jsonResult.put(JobConstants.REASON, buildFailureReason(ctx, report));
	                    }
	                    ctx.setResult(jsonResult);
	                    if (report.getFaultsSize()>0){
		                    ctx.changeJobData(JobStatusEnum.EXECUTING,
		                        "Asset diagnostic failures prevent health change. Open BF ticket: " + (id==null?"none":id) +". Faults: "+report.getFaults());
	                    }else{
	                    	ctx.changeJobData(JobStatusEnum.EXECUTING,
			                    "Asset is unstable and always down, but more detail reason can be provided from Reparo diagnostic. Open BF ticket: " + (id==null?"none":id));
	                    	
	                    }
	                    return false;
					}else if (report.deduceHardwareFault(!passReboot, initialState, !passFixLom)){
					    List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
					    boolean hasTicket = false;
                        if(null != tickets && !tickets.isEmpty()){
                        	for(Entity ticket : tickets){
    	                		if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
    	                			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
    	                			if(!resolved){
    	                				hasTicket = true;	
    	                				jsonResult.put(JobConstants.BF_TICKET_ID, ticket.get(StateConstants.TICKET_ID));	    	    	                    	
    	                				ctx.setResult(jsonResult);
//    	    	                    	try {
//    	    	                			DBAccess.updateNewDB("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values (?,?,?,?) ON DUPLICATE KEY UPDATE job_id=?, job_status=?, ticket_id=?", assetid, "FixAssetJob",ctx.getJobId().toString(),"FAILED",ctx.getJobId().toString(),"FAILED",ticket.get(StateConstants.TICKET_ID));
//    	    	                    	}catch(Exception ignore) {}
    	                				break;
    	                			}
    	                		}
    	                	}
                            
                        }
					    if(!LCMState.Down.equals(initialState) && !hasTicket) {
					        ctx.setResult(jsonResult);
//                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
//                                    "All Faults detected: "+report.getFaults());
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "HW Faults detected: "+report.getHWFaults());
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "HW Faults details: "+report.getHWFaultsDetails());
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                "BF ticket not filed as asset may still serving traffic.");
                            return true;
					    } else if(!LCMState.Down.equals(initialState)) {
					    	ctx.setResult(jsonResult);
					    	if(report.hasPingFault() && preserveData){
					    		ctx.changeJobData(JobStatusEnum.EXECUTING, 
				                          "HW Faults detected: server not pingable; "+report.getHWFaults());
					    		ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                            "HW Faults details: server is not pingable. but it should (live breakfix or vm detected on this server); "+report.getHWFaultsDetails());
					    		jsonResult.put(JobConstants.REASON,  "HW Faults detected: server not pingable; "+report.getHWFaults());
					    		ctx.setResult(jsonResult);
					    	}else{					        
			                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                            "HW Faults detected: "+report.getHWFaults());
			                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                            "HW Faults details: "+report.getHWFaultsDetails());
			                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                          "ticket already opened on this asset.");
					    	}
		                    return false;
					    } else {
	        					jsonResult.put(JobConstants.REASON, buildFailureReason(ctx, report));
        	                    ctx.setResult(jsonResult);
//        	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
//                                        "All Faults detected: "+report.getFaults());
        	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                        "HW Faults detected: "+report.getHWFaults());
        						ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                        "HW Faults details: "+report.getHWFaultsDetails());
        	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
        	                        "Asset diagnostic failures prevent health status change. not down enough time.");
        	                    return false;
					    }
					}else if(report.hasOldPayloadFault() && LCMState.Repaired.equals(initialState)){
						ctx.setResult(jsonResult);
	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                        "No hardware faults detected but payload is out of date. Fail the job.");
	                    return false;
					}else{
						ctx.setResult(jsonResult);
						
						
						String id = setToExtendedBurnin(assetid, perfIssue && !(ctx instanceof HealthyAssetContext));
						if(StringUtils.isNotBlank(id)){
							
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                        "Repeated performance issue reported by user and set ticket "+id+" pending on to 'Performance Validation'");
							String reason = "HW Faults detected: MAINBOARD{Repeated performance issue reported by user}";
							jsonResult.put(JobConstants.REASON, reason);
		                    ctx.setResult(jsonResult);
		                    try {
		                		JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
		                        if (userData == null) {
		                            userData = new JSONObject();
		                        }
		                        JSONObject breakfixReasonData = new JSONObject();
		                        breakfixReasonData.put("ticket", id);
		                        breakfixReasonData.put("time", System.currentTimeMillis());
		                        breakfixReasonData.put("reason", reason);
		                        
		                        userData.put("latest_breakfixreason", breakfixReasonData);
		                        StateUpdate.setReparoUserData(assetid, userData, "reparo_admin", "Set latest breakfix reason for "+id);
		                        if (needDualWrite) {
		                        	try {
		                        		StateUpdate.sddzSetReparoUserData(assetid, userData, "reparo_admin", "Set latest breakfix reason for "+id);
		                        	} catch (Exception e) {
		                        		LOG.ERROR(this, e, "sddz setReparoUserData failed for asset " + assetid);
		                        	}
		                        }
		                        ctx.changeJobData(JobStatusEnum.EXECUTING,
	    		                        "update latest breakfix reason for "+id+" succeed." );
	                    	}catch(Exception e) {
	                    		ctx.changeJobData(JobStatusEnum.EXECUTING,
	    		                        "update latest breakfix reason for "+id+" failed." +e.getMessage());
	                    	}
							return false;
						}
						
						LCMState state = ctx.getLCMStatus();
						if (LCMState.Registered == state) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                        "Refreshing PSU status for healthy warmcache asset.");
							List<String> assetIdList = new ArrayList<String>();
							assetIdList.add(assetid);
							List<BMCFade> assets = new ArrayList<BMCFade>();
							if(assetIdList.size()>0) {
								assets = HeatMapUtil.loadAssetsBMC(assetIdList);
							}
							SensorCollector sensorCollector = new SensorCollector();
							sensorCollector.bulkRefreshPSUFaults(assets, true);
						}
						
	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
	                        "There are no hardware faults found in the Reparo diagnostic check. Proceeding to the next step.");
	                    if(DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,assetid)){
	                    	NotifyCustomerUtil.notify(ctx, report.getStatus("details"));
	                    }
	                    
	                    try{
	                    	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(asset.get(StateConstants.OWNER))){
	                    		DefaultPerfromRequest request = new DefaultPerfromRequest(assetid, null, "set asset state");
	                			DefaultPerfromResponse response = new DefaultPerfromResponse(assetid,
	                					ProvisionType.SERVER_STATUS);
	                			TessSetStateRequest setStateRequest = new TessSetStateRequest(request);
	                			PerformResponse resp = setStateRequest.perform(response);
	                			if(!resp.getStatus()){
	                				String msg = "Failure set wisb state for asset " + assetid + " : " + resp.getResult().getString("response");    	                    	            	                    
	            	                ctx.changeJobData(JobStatusEnum.EXECUTING, msg);	            	                    
	                			}else{
	                				ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess asset wisb set to healthy for " + assetid);	        	                    	        	                    
	                			}
		                	}	    	                
	                	}catch(Exception ignore){}
	                	
//	                    try {        				            			
//	            			DBAccess.updateNewDB("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values (?,?,?,?) ON DUPLICATE KEY UPDATE job_id=?, job_status=?,ticket_id=null", assetid, "FixAssetJob",ctx.getJobId().toString(),"PASSED",ctx.getJobId().toString(),"PASSED");
//	                	}catch(Exception ignore) {}
	                	
	                    return true;
					}
                } else {
                    
                    ctx.setResult(jsonResult);
                    
                    String id = setToExtendedBurnin(assetid, perfIssue && !(ctx instanceof HealthyAssetContext));
                    if(StringUtils.isNotBlank(id)){
                    	jsonResult.put(JobConstants.BF_TICKET_ID,id);	
                    	ctx.setResult(jsonResult);
//                    	try {
//                			DBAccess.updateNewDB("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values (?,?,?,?) ON DUPLICATE KEY UPDATE job_id=?, job_status=?, ticket_id=?", assetid, "FixAssetJob",ctx.getJobId().toString(),"FAILED",ctx.getJobId().toString(),"FAILED",id);
//                    	}catch(Exception ignore) {}
						ctx.changeJobData(JobStatusEnum.EXECUTING, 
		                        "Repeated performance issue reported by user and set ticket "+id+" pending on to 'Performance Validation'");
						String reason = "HW Faults detected: MAINBOARD{Repeated performance issue reported by user}";
						jsonResult.put(JobConstants.REASON, reason);
	                    ctx.setResult(jsonResult);
	                    try {
	                		JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
	                        if (userData == null) {
	                            userData = new JSONObject();
	                        }
	                        JSONObject breakfixReasonData = new JSONObject();
	                        breakfixReasonData.put("ticket", id);
	                        breakfixReasonData.put("time", System.currentTimeMillis());
	                        breakfixReasonData.put("reason", reason);
	                        
	                        userData.put("latest_breakfixreason", breakfixReasonData);
	                        StateUpdate.setReparoUserData(assetid, userData, "reparo_admin", "Set latest breakfix reason for "+id);
	                        if (needDualWrite) {
	                        	try {
	                        		StateUpdate.sddzSetReparoUserData(assetid, userData, "reparo_admin", "Set latest breakfix reason for "+id);
	                        	} catch (Exception e) {
	                        		LOG.ERROR(this, e, "sddz setReparoUserData failed for asset " + assetid);
	                        	}
	                        }
	                        ctx.changeJobData(JobStatusEnum.EXECUTING,
    		                        "update latest breakfix reason for "+id+" succeed." );
                    	}catch(Exception e) {
                    		ctx.changeJobData(JobStatusEnum.EXECUTING,
    		                        "update latest breakfix reason for "+id+" failed." +e.getMessage());
                    	}
						return false;
					}
					
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "There are no faults found in the Reparo diagnostic check. Proceeding to the next step.");
                    if(DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,assetid)){
                    	NotifyCustomerUtil.notify(ctx, report.getStatus("details"));
                    }
                    
                    try{
                    	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(asset.get(StateConstants.OWNER))){
                    		DefaultPerfromRequest request = new DefaultPerfromRequest(assetid, null, "set asset state");
                			DefaultPerfromResponse response = new DefaultPerfromResponse(assetid,
                					ProvisionType.SERVER_STATUS);
                			TessSetStateRequest setStateRequest = new TessSetStateRequest(request);
                			PerformResponse resp = setStateRequest.perform(response);
                			if(!resp.getStatus()){
                				String msg = "Failure set wisb state for asset " + assetid + " : " + resp.getResult().getString("response");    	                    	            	                    
            	                ctx.changeJobData(JobStatusEnum.EXECUTING, msg);	            	                    
                			}else{
                				ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess asset wisb set to healthy for " + assetid);	        	                    	        	                    
                			}
	                	}	    	                
                	}catch(Exception ignore){}
                    
//                    try {        				            			
//            			DBAccess.updateNewDB("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values (?,?,?,?) ON DUPLICATE KEY UPDATE job_id=?, job_status=?,ticket_id=null", assetid, "FixAssetJob",ctx.getJobId().toString(),"PASSED",ctx.getJobId().toString(),"PASSED");
//                	}catch(Exception ignore) {}

                    return true;
                }
            } catch (Exception xe) {
                LOG.ERROR(this, xe, "Diagnostic check failure on " + asset.getName());                                
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Fault performing diagnostic checks");
                return false;
            }  
        } finally {
            rt.stop();
        }
    }
    
}