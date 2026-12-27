package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.helper.Validate;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.multisku.SKUSensorConfig;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;


public class UpdateAssetAttrsTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.fqdnHandler", "UpdateAssetAttrsTask");
    public static Entity describe() {
        return DescribeUtils.describeStage("UpdateAssetAttrsTask",
            Entity.CMS_SERVICE,
            "Update asset details. If the asset has node server, update the relationships of node server. Set the fault domain and then set the asset to healthy");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            String jobType = "";
            if (jsonResult.containsKey(JobConstants.JOB_TYPE)) {
                jobType = jsonResult.getString(JobConstants.JOB_TYPE);
            }
            
            String slist = "";
            if (jsonResult.containsKey(JobConstants.SWITCH_LIST)) {
            	slist = jsonResult.getString(JobConstants.SWITCH_LIST);
            }
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UPDATE_ASSET_ATTRS);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
            String trigger = null;
			try {
				if (ctx!=null && ctx.getJobId()!=null){
	        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	        		String jobOwner = ctx.getJobStateData().getOwner();        		
	        		trigger = jobName+"_"+jobOwner;        		
	        	}
			}catch(Exception ignore) {}
			
            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets found for update asset details");
                return false;
            }
            if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
                jsonResult.put(JobConstants.REASON, tasks[0].getAction());
                ctx.changeJobData(JobStatusEnum.ERROR, 
                        "Register Asset Job Failed.");
                ctx.setResult(jsonResult);
                return false;
            }
            ArrayList<String> faultyAssets = new ArrayList<String>();
            Set<String> faults = new HashSet<String>();
            String faultMsg = "Bootstrap failed";
            
            boolean bootstraprack = false;
            String targetHealthStatus = "Healthy";
            if(jsonInput.containsKey(JobConstants.TARGET_HEALTH_STATUS)) {
            	targetHealthStatus = jsonInput.getString(JobConstants.TARGET_HEALTH_STATUS);
            }
            if("OnProbation".equalsIgnoreCase(targetHealthStatus)) {
            	bootstraprack = true;
            }
            
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                        task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                    String assetid = task.getId();
                    JSONObject result = (JSONObject)task.getResult();
                    try {
                    	EntityResult assetEntity = StateServer.getInstance().asset(null, task.getId(), StateServer.SOURCE.DEFAULT);
                        Validate.isTrue(assetEntity.getTotalNum() == 1, "Asset is not found");
                        Entity asset = assetEntity.getSingle();
                        
                        String rackid = jsonInput.containsKey(JobConstants.PARENT) ? jsonInput.getString(JobConstants.PARENT) : null ;
                    	String payload = null;
                        SKUReport report = new SKUReport(rackid, asset);
                        if (jsonInput.containsKey(JobConstants.PAYLOAD)) {
                            payload = jsonInput.getString(JobConstants.PAYLOAD);
                        }else if(result.containsKey(JobConstants.PAYLOAD)){
                        	payload = result.getString(JobConstants.PAYLOAD);
                        } else {
                            payload = report.loadYamlPayload(report, ctx, null);
                        }
                        
                        JSONArray interfaces = null;
                        if (result.containsKey(JobConstants.NETWORK_INTERFACES) && 
                            (result.get(JobConstants.NETWORK_INTERFACES) instanceof JSONArray)) {
                            interfaces = result.getJSONArray(JobConstants.NETWORK_INTERFACES);
                        }
                        LOG.INFO(this, "asset: " + assetid);
                        String room =  StateServer.getInstance().getRackRoom(assetid, StateServer.SOURCE.DEFAULT);
                        LOG.INFO(this, "rack room for the asset is: " + room);
                        		
                        //update attrs such as maxcapacity, used capacity, reserved capacity, ethmac, mac
                        updateOtherAssetAttributes(assetid, result, interfaces, task, jobStateData.getOwner());
                        
                        //dual write for sddz cms - ResourceCapability 
                        try {
                        	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                        	if(needDualWrite) {            		        			                   			    
                        		sddzUpdateOtherAssetAttributes(assetid, result, interfaces, task, jobStateData.getOwner());
                                task.updateStatus(JobStatusEnum.EXECUTING, 
                                    "sddz Successfully updated lom mac and eth mac for asset "+ assetid);
                        	}
                        }catch(Exception e) {
                        	String errMsg = "sddz Exception occured while updating lom mac and eth mac for asset:" + assetid;
                        	task.updateStatus(JobStatusEnum.EXECUTING, 
                        			errMsg + " "+ e.getMessage());                                	
                            LOG.ERROR(this, errMsg+ " "+ e.getMessage());
                        }
                        
                        
                        
                        String assetLocation = asset.get("locationcode");
                        String racklocation = null;
                        EntityResult rackresult = null;
                        Entity rack = null;
                        
                        if(StringUtils.isBlank(rackid)){
                        	racklocation = asset.contains(StateConstants.LOCATIONCODE) ? asset.get(StateConstants.LOCATIONCODE) : "";
            	            rackresult = StateServer.getInstance().getRackFromLocation(racklocation, StateServer.SOURCE.DEFAULT);
            	            rack = rackresult.getSingle();
            	            rackid = rack.getName();
                        } else {
                        	rackresult = StateServer.getInstance().rack(rackid, false, SOURCE.CMS);
             	            rack = rackresult.getSingle();
             	            rackid = rack.getName();
             	            racklocation = rack.get(StateConstants.LOCATION);
                        }
                        
                        //calculate faultdomain and set the fault domain
                       if( bootstraprack || Validator.isStratusRack(rack.get(StateConstants.OWNER))){
                    	   String tempfd = asset.contains(StateConstants.FAULTDOMAIN)?asset.get(StateConstants.FAULTDOMAIN):null;
                    	   
	                    	//Set<String> switches = NoSManager.getInstance().getValidSwitches(interfaces, slist);
                    	    Set<String> switches = NoSManager.getInstance().getEth0LinkedSwitches(interfaces);
                    	    LOG.DEBUG(this, "linked switch for domain calculation is "+StringUtils.join(switches.iterator(), ","));
                    	    //----logic to get the rack room for asset and switch, and fail the job
	               		    //if they do not match for even one switch
	               		    boolean faultySwitch = false;
	               		    String fswitch = null;
	               		    for (String sw : switches) {
	               		    	String switchRoom = StateServer.getInstance().getRackRoom(sw, StateServer.SOURCE.DEFAULT);
	               		    	if (!StringUtils.equalsIgnoreCase(room, switchRoom)) {
	               		    		faultySwitch = true;
	               		    		fswitch = sw;
	               		    		LOG.ERROR(this, "Asset " + assetid + " and its switch " + sw + " are not in same rack room.");
	               		    		break;
	               		    	}
	               		    }
	               		    if(faultySwitch) {
	               		    	task.setAction(FaultReport.FAULT.NETDB.toString());
	               		    	result.put(JobConstants.REASON, FaultReport.FAULT.NETDB.toString());
	               		    	task.setEndTime(new Date());
	                            task.setResult(result);
	               		    	task.updateStatus(JobStatusEnum.ERROR, "Asset " + assetid + " and its switch " + fswitch + " are not in same rack room. Please contact NOS team to fix this switch data.");
	                            faultyAssets.add(assetid);
	                            faults.add(FaultReport.FAULT.NETDB.toString());
	               		    	continue;
	               		    }
	               		    //------end of switch room validation-----
                    	   if(StringUtils.isBlank(tempfd) || !StringUtils.startsWith(tempfd, racklocation)){
	                           	String faultDomain = getFaultDomain(task.getId(), assetLocation, switches);
	                           	if (StringUtils.isBlank(faultDomain)) {
	                           		String message = "Fault Domain calculation failed";
	                           		StatusUpdateData resp =task.updateStatus(JobStatusEnum.ERROR,message);
	                            	if(resp != null && message.equalsIgnoreCase(resp.getStatusMessage())){
	                        			LOG.INFO(this,"Temporary LOG: Task update succesful."+message);
	                        		} else {
	                        			LOG.ERROR(this,"Temporary LOG: Task update failed."+message);
	                        		}
	                           		task.setEndTime(new Date());
	                           		task.setResult(result);
	                           		faultyAssets.add(assetid);
	                           		faults.add(FaultReport.FAULT.STRATUSERROR.toString());
	                           		faultMsg = "Fault Domain calculation failed";
	                           		StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, faultMsg);
	                           		StateUpdate.setHealthstatus(assetid, "Maintenance", ctx.getJobStateData().getOwner(), "Maintenance asset registration change.");
	                           		StateUpdate.setHealth(assetid, ConverterUtils.getHealthMsg("9999", "Fault Domain calculation failed when registering asset", "HARDWARE", 
	                           				jsonInput.getString(JobConstants.SECURITY_USER_ID)), ctx.getJobStateData().getOwner(),"Maintenance asset registration change");
	                           		continue;
	                           	} else {
	                           		StateUpdate.setFaultDomain(task.getId(), faultDomain, jobStateData.getOwner(), "BootstrapAsset");
	                           		String message = "Fault Domain set to "+faultDomain;
	                           		StatusUpdateData resp = task.updateStatus(JobStatusEnum.EXECUTING,message);
	                            	if(resp != null && message.equalsIgnoreCase(resp.getStatusMessage())){
	                        			LOG.INFO(this,"Temporary LOG: Task update succesful."+message);
	                        		} else {
	                        			LOG.ERROR(this,"Temporary LOG: Task update failed."+message);
	                        		}
	                            	
	                            	//dual write for sddz cms - fault domain 
	                                try {
	                                	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
	                                	if(needDualWrite) {            		        			                   			    
	                                		CMSUpdate.sddzSetFaultDomain(task.getId(), faultDomain, jobStateData.getOwner(), "BootstrapAsset");	    	                           		
	    	                           		task.updateStatus(JobStatusEnum.EXECUTING, "sddz Fault Domain set to "+faultDomain);
	                                	}
	                                }catch(Exception e) {
	                                	String errMsg = "sddz Exception occured while setting fault domain for asset:" + assetid;
	                                	task.updateStatus(JobStatusEnum.EXECUTING, 
	                                			errMsg + " "+ e.getMessage());                                	
	                                    LOG.ERROR(this, errMsg+ " "+ e.getMessage());
	                                }
	                            	
	                           	}  
                           } else {
                        	    String message = "Fault Domain exists: "+tempfd;
                          		StatusUpdateData resp = task.updateStatus(JobStatusEnum.EXECUTING,message);
                          		if(resp != null && message.equalsIgnoreCase(resp.getStatusMessage())){
                          			LOG.INFO(this,"Temporary LOG: Task update succesful."+message);
                          		} else {
                          			LOG.ERROR(this,"Temporary LOG: Task update failed."+message);
                          		}
                           }
                       }
                        

                        if(StringUtils.isNotBlank(payload)){
                        	report.setPayload(payload);	                        
	                        LOG.DEBUG(this, "Checking for SKU report on the payload");
	                        if (!report.run(trigger)) {
	                            task.setEndTime(new Date());
	                            task.setAction(FaultReport.FAULT.PAYLOAD.toString());
	                            task.setResult(jsonResult);
	                            String detail = report.getFaults().toString();
	                            try {
	                            	detail = report.getStatus().get("details");
	                            }catch(Exception ignore) {}
	                            task.updateStatus(JobStatusEnum.ERROR, 
	                                "MultiSKU validation failed for register asset (see Validate SKU): " + detail);
	                            faultMsg = "MultiSKU validation failed for register asset (see Validate SKU): " + detail;
	                            faultyAssets.add(assetid);
	                            faults.add(detail);
	                            continue;
	                        }
	                        String bmcUsers = null;
	                        try{
		                        EntityResult yamlEntityResult = ConverterUtils.convertYaml(payload, assetid);	                                
		                        Entity yamlEntity = yamlEntityResult.getSingle();	                        
		                        bmcUsers = yamlEntity.contains(FactsEnum.BMC_USERS.getKey())?yamlEntity.get(FactsEnum.BMC_USERS.getKey()) : "";
	                        }catch(Exception ignore){}
	                        if(!StringUtils.contains(bmcUsers, "cloudmgr") && !StringUtils.containsIgnoreCase(bmcUsers, "console")){
	                        	task.setEndTime(new Date());
	                            task.setAction(FaultReport.FAULT.PAYLOAD.toString());
	                            task.setResult(jsonResult);
	                            task.updateStatus(JobStatusEnum.ERROR, 
	                                "BMC user validation failed for register asset, both 'cloudmgr' and 'console' missed. here the value in payload: " + bmcUsers);
	                            faultMsg = "BMC user validation failed for register asset, both 'cloudmgr' and 'console' missed. here the value in payload: " + bmcUsers;
	                            faultyAssets.add(assetid);
	                            faults.add(FaultReport.FAULT.PAYLOAD.toString());
	                            continue;
	                        }
                        }
                        
                        
                        //populate other wiri attributes                        
                        if(StringUtils.isNotBlank(payload)){
	                        ProcessPayload converter = new ProcessPayload(payload);
	                        converter.updateRegisterAssetWiriInfo(assetid, jobStateData.getOwner(), result);
	                        
	                        //dual write for sddz cms - update assetserver 
                            try {
                            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                            	if(needDualWrite) {
                            		converter.sddzUpdateRegisterAssetWiriInfo(assetid, jobStateData.getOwner(), result);
	                           		task.updateStatus(JobStatusEnum.EXECUTING, "sddz updated assetserver successfully.");
                            	}
                            }catch(Exception e) {
                            	String errMsg = "sddz Exception occured while updating assetserver for asset:" + assetid;
                            	task.updateStatus(JobStatusEnum.EXECUTING, 
                            			errMsg + " "+ e.getMessage());                                	
                                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
                            }
                        }
                        
                        //If rack level, change the health status to Onprobation. If asset level, check for node server, 
                        //if it does not exist, change it to Healthy, otherwise leave it unchanged
                        if ("OnProbation".equalsIgnoreCase(targetHealthStatus)) {
                        	result.put(StateConstants.HEALTHSTATUS, "OnProbation");
                        	jsonResult.put(StateConstants.HEALTHSTATUS, "OnProbation");
                        	StateUpdate.setHealthstatus(assetid, "OnProbation", ctx.getJobStateData().getOwner(), "OnProbation asset registration change.");
                        	String message = "Register Asset completed. Moving the asset to OnProbation";
                        	StatusUpdateData resp = task.updateStatus(JobStatusEnum.COMPLETED, message);
                        	if(resp != null && message.equalsIgnoreCase(resp.getStatusMessage())){
                    			LOG.INFO(this,"Temporary LOG: Task update succesful."+message);
                    		} else {
                    			LOG.ERROR(this,"Temporary LOG: Task update failed."+message);
                    		}
                        	task.setResult(result);
                        	
                        	
                        	//dual write for sddz cms - update healthstatus
                            try {
                            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                            	if(needDualWrite) {
                            		StateUpdate.sddzSetHealthstatus(assetid, "Healthy", ctx.getJobStateData().getOwner(), "OnProbation asset registration change.");                                	
                                	task.updateStatus(JobStatusEnum.COMPLETED, "sddz set the asset to OnProbation");
                            	}
                            }catch(Exception e) {
                            	String errMsg = "sddz Exception occured while setting health status for asset:" + assetid;
                            	task.updateStatus(JobStatusEnum.COMPLETED, 
                            			errMsg + " "+ e.getMessage());                                	
                                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
                            }
                        	
                        	
                        } else {
                            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, 
                                    StateServer.SOURCE.DEFAULT);
                            if (noderesult == null || noderesult.getTotalNum() == 0) {
                                
                                List<String> errorCodes = PaasContext.getListProperty("iaas.errorcode.testCompute");
                                String health = null;
                                if (asset.contains(StateConstants.HEALTH)) {
                                	health = asset.get(StateConstants.HEALTH);
                                }
                                
                                boolean healthy = true;
                                if (StringUtils.isNotBlank(health) && errorCodes != null)
                            	for (String code: errorCodes){
                            		if (health.contains("\"errorCode\":\""+code+"\"")){
                            			healthy = false;
                            			break;
                            		}
                            	}
                                if (healthy){
                                	
                                	 LCMState lcmState = LifeCycleManager.loadState(assetid);
                                	 if(LCMState.InRepair == lcmState || LCMState.Repaired == lcmState){
                                		 task.updateStatus(JobStatusEnum.COMPLETED, 
                                         "Register Asset completed. Not flip healthy as asset is still in breakfix.");
                                	 }else{
                                		 String healthState = StateServer.getInstance().getAssetHealthState(assetid);
         			              		 if (!"Maintenance".equalsIgnoreCase(healthState) && !"Seedetail".equalsIgnoreCase(healthState)){
         			              			 
         			              			 //////////////
         			              			boolean notFlip = false;
         			              			
         			              			/*
											try {
												String assetSku = null;
												String assetId = ctx.getJsonInput().getString(JobConstants.TARGETS);
												EntityResult indexedResult = IndexManager.getInstance().find(
														IndexManager.getInstance().getMaster(),
														"asset:" + assetId.toLowerCase(), 1, false);
												if (null != indexedResult && indexedResult.getTotalNum() > 0) {
													assetSku = indexedResult.getSingle().get(StateConstants.SKU);
												}
												if (StringUtils.isBlank(assetSku) || StringUtils.equalsIgnoreCase(assetSku, "n/a")) {
													Entity sku = StateServer.getInstance().skuOnAsset(assetId,
															SOURCE.CMS);
													assetSku = sku.getName();
												}
												if (StringUtils.isNotBlank(assetSku)) {
													assetSku = assetSku.trim();
													boolean found = false;
													try {
														Entity r = StateServer.getInstance().getSkuCompotent(assetSku, assetSku+"-PSU");
														if(r!=null && r.get("configurationDetails")!=null && r.get("configurationDetails").length()>5) {
															found = true;
														}
													}catch(Exception ignore) {}
													if(!found) {
														List<SKUSensorConfig> skuList = DBAccess.query(
																SKUSensorConfig.class,
																"select * from reparo_sku_sensor_config where type='PSU' and not config like '%[]%' and sku=?",
																assetSku);
														if (skuList == null || skuList.size() == 0) {
															skuList = DBAccess.query(SKUSensorConfig.class,
																	"select * from reparo_sku_sensor_config where type='PSU'");
															if (skuList != null && skuList.size() > 0) {
																notFlip = true;
																ctx.changeJobData(JobStatusEnum.ERROR,
																		"Asset doesn't have sku PSU sensor definition configured. Not flip healthy."
																				+ assetSku);															
															}
														}
													}
												}

											} catch (Exception ignore) {}
											*/
         			              			 
         			              			 //////////////
         			              			 
         			              			 if(!notFlip) {         			              			 
			                                	 result.put(StateConstants.HEALTHSTATUS, "Healthy");
			                                	 jsonResult.put(StateConstants.HEALTHSTATUS, "Healthy");
			                                	 StateUpdate.setHealthstatus(assetid, "Healthy", 
			                                             ctx.getJobStateData().getOwner(), "Healthy asset registeration change.");
			                                     StateUpdate.setHealth(assetid, null,
			                                             ctx.getJobStateData().getOwner(), "Healthy asset registeration change.");
			                                     task.updateStatus(JobStatusEnum.COMPLETED, 
			                                     "Register Asset completed. Moving the asset to Healthy");
			                                     
			                                     //dual write for sddz cms - update healthstatus
			                                     try {
			                                     	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
			                                     	if(needDualWrite) {
			                                     		StateUpdate.sddzSetHealthstatus(assetid, "Healthy", ctx.getJobStateData().getOwner(), "Healthy asset registration change.");   
			                                     		StateUpdate.sddzSetHealth(assetid, null,
					                                             ctx.getJobStateData().getOwner(), "Healthy asset registeration change.");
			                                         	task.updateStatus(JobStatusEnum.COMPLETED, "sddz set the asset to Healthy");
			                                     	}
			                                     }catch(Exception e) {
			                                     	String errMsg = "sddz Exception occured while setting health status for asset:" + assetid;
			                                     	task.updateStatus(JobStatusEnum.COMPLETED, 
			                                     			errMsg + " "+ e.getMessage());                                	
			                                         LOG.ERROR(this, errMsg+ " "+ e.getMessage());
			                                     }
         			              			 }
         			              		 }else{
         			              			task.updateStatus(JobStatusEnum.COMPLETED, 
         	                                "Register Asset completed. Not flip healthy as asset is in Maintenance or Seedetail.");
         			              		 }
                                	 }
                                } else {
                                	 task.updateStatus(JobStatusEnum.COMPLETED, 
                                     "Register Asset completed. Has boot issues - cannot move this asset to Healthy unless a test compute is performed.");  
                                }
                            	   
                               } 
                
                        	task.setResult(result);
                        }
                        
                    } catch (Exception xe) {
                        String msg = "Exception updating " + assetid + " "+ xe.getMessage();
                        LOG.ERROR(this, msg);
                        jsonResult.put(JobConstants.REASON, 
                            FaultReport.FAULT.CMS.toString());
                        task.setResult(jsonResult);
                        faultMsg =  "Error updating asset attributes";
                        task.updateStatus(JobStatusEnum.ERROR, msg);
                        faultyAssets.add(assetid);
                		faults.add(FaultReport.FAULT.STRATUSERROR.toString());
                    }
                } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
                	faultyAssets.add(task.getId());
                } else {
                	continue;
                }
            }
            
            if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
            	try {
	            	if(StringUtils.containsIgnoreCase(faultMsg, "MultiSKU validation failed")) {
	            		String assetid = tasks[0].getId();
	            		Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(assetid, false);
            		    if(ticket != null) {
            		    	String ticketId = ticket.get(StateConstants.TICKET_ID);            		    	
            		    	if(StringUtils.isNotBlank(ticketId)) {
            		    		StateUpdate.setHealthstatus(assetid,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "sync with raj status, which is failed on sku validation");
            		    		//dual write for sddz cms - update healthstatus
                                try {
                                	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                                	if(needDualWrite) {
                                		StateUpdate.sddzSetHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "sync with raj status, which is failed on sku validation");                                   		                                    	
                                	}
                                }catch(Exception e) {
                                	String errMsg = "sddz Exception occured while setting health status to maintenance for asset:" + assetid;                                	                                
                                    LOG.ERROR(this, errMsg+ " "+ e.getMessage());
                                }
            		    	}
            		    	String pending_status = ticket.get("pending_on");            		    	
            		    	if(StringUtils.equalsIgnoreCase(pending_status, "RESOLUTION")){
            		    		TraceAndSnowService.getService().updateTicket(ticketId, "CLEAR", "RAJ failed on SKU validation");
                                ctx.changeJobData(JobStatusEnum.EXECUTING,
                                                "Clear pending on state 'RESOLUTION' for ticket " + ticketId + " as RAJ failed on SKU validation");
            		    	}            		    	            		   
            		    }
	            	}
            	}catch(Exception ignore) {}
            	StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
        		ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in update asset attrs task: "+ faults.toString());
                return false;
            } else {
            	 if (faultyAssets.size() > 0) {
            		 if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "UpdateAssetAttrsTask-Bootstrap") ) {
            			 ctx.setResult(jsonResult);
                         ctx.changeJobData(JobStatusEnum.EXECUTING, "Updating asset details step completed. Failed for the following assets "+ faultyAssets.toString());
            			 return true;
            		 } else {
                 		 ctx.setResult(jsonResult);
                         ctx.changeJobData(JobStatusEnum.ERROR, "Failed updating aset details. List of assets that failed: " + faultyAssets.toString());
                 		return false;
            		 }
                 } else {
                 	 ctx.setResult(jsonResult);
                 	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Updating asset details step completed.");
                     return true;
                 }
            }
       } finally {
           rt.stop();
       }
    }
    
    private void updateOtherAssetAttributes(String assetid, 
        JSONObject result, JSONArray interfaces, TaskStatusData task, String user) throws Exception {
        String eth0Mac = null;
        String spMac = null;        
        if (interfaces != null) {
            for (int i=0; i< interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                if (InterfaceTags.sp.name().equalsIgnoreCase(
                        assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                    spMac = assetinterface.getString(StateConstants.MAC);
                } else if (String.valueOf(InterfaceTags.eth0.getIdx()).equalsIgnoreCase(
                        assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                    eth0Mac = assetinterface.getString(StateConstants.MAC);
                }
            }
        }             
        if (result.containsKey(JobConstants.NODE_SERVER)) {
            linkInterfaceToNodeAndNodeServer(assetid, result, interfaces, task);
            StateUpdate.registerAssetModel(assetid, eth0Mac, spMac, true, user, task);
        } else {
            StateUpdate.registerAssetModel(assetid, eth0Mac, spMac, false, user, task);
        }
        task.updateStatus(JobStatusEnum.EXECUTING, 
                "Updating asset fields such as maxcapacity,usedcapacity and reservedcapacity");
    }
    
    
    private void sddzUpdateOtherAssetAttributes(String assetid, 
        JSONObject result, JSONArray interfaces, TaskStatusData task, String user) throws Exception {
    	CMSClientContext context = new CMSClientContext();
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getSDDZOnboardAuth();            				    
	    StringBuilder queryStr = new StringBuilder();
		queryStr.append("Asset[@resourceId=\"");
		queryStr.append(assetid).append("\"]");
		String eth0Mac = null;
        String spMac = null;        
        if (interfaces != null) {
            for (int i=0; i< interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                if (InterfaceTags.sp.name().equalsIgnoreCase(
                        assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                    spMac = assetinterface.getString(StateConstants.MAC);
                } else if (String.valueOf(InterfaceTags.eth0.getIdx()).equalsIgnoreCase(
                        assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                    eth0Mac = assetinterface.getString(StateConstants.MAC);
                }
            }
        }  
		ICMSEntity assetEntity2 = cmsClient.getSingleEntity(queryStr.toString(), context);            					
	    if (assetEntity2 == null || eth0Mac == null || spMac == null){
		    throw new Exception("sddz Asset server or other attributes null: " + assetid);
	    }
	    assetEntity2.setFieldValue("macAddress", eth0Mac);
	    assetEntity2.setFieldValue("ilomMacAddress", spMac);
	    cmsClient.updateEntity(assetEntity2, context);			    
	    LOG.DEBUG(CMSUpdate.class, 
    	    "sddz Successfully updated lom mac and eth mac for asset");
    }
    
    //Note : This method applies only to ODB Asset that has nodeserver, Unregister(removes link between nodeserver and interface in ODB)
    //and register asset links nodeserver to interface in this method, this usecase is not applicable to CMS Asset. so, stateserver call
    //use ODB instead of default.
    private void linkInterfaceToNodeAndNodeServer(String assetid, 
        JSONObject result, JSONArray interfaces, TaskStatusData task) throws Exception{

        Map<String, String> ipAddressMap = (Map<String, String>) result
                .getJSONObject(JobConstants.IPADDRESS_MAP);
        if (ipAddressMap.isEmpty())
            return;
        
        if (!PaasContext.getBooleanProperty("odb.enable", true))
        	return;
        
        if (interfaces != null) {
            for (int i=0; i< interfaces.size(); i++) {
                JSONObject assetinterface = interfaces.getJSONObject(i);
                if (InterfaceTags.sp.name().equalsIgnoreCase(
                        assetinterface.getString(StateConstants.INTERFACE_INDEX))) {
                    continue;
                }
                String ifIndex = assetinterface.getString(StateConstants.INTERFACE_INDEX);
                if (ipAddressMap.containsKey(ifIndex)) {
                    String ifName = result.getString(StateConstants.ETHMAC)
                            .replaceAll(":", "").toUpperCase();
                    String ipAddress = ipAddressMap.get(ifIndex);
                    StateUpdate.fetchOrCreateInterface(ifName);
                	List<Entity> nodeServerOdb = StateServer.getInstance().searchObject(ipAddress, 
                        StateServer.SOURCE.ODB);
                    List<Entity> nodeOdb = StateServer.getInstance().searchNode(ipAddress, 
	                    StateServer.SOURCE.ODB);
                    
                    
                    if (nodeOdb == null && nodeServerOdb == null) {
                        continue; // as the ips reported does not exist.
                    }
                    
                    if (nodeServerOdb != null && nodeServerOdb.size() > 0) {
                        if (InterfaceTags.eth0.getIdx() == Integer
                                .parseInt(ifIndex)) { // Node Server is hosted on
                                                        // only the main interface
                            StateUpdate.linkNodeServerToInterface(ipAddress, ifName);
                            task.updateStatus(JobStatusEnum.EXECUTING, 
                                    "Node server "+ ipAddress +" found. Updating interface "+ifName+" to nodeserver relationship");
                        }
                    } else if (nodeOdb != null && nodeOdb.size() > 0) {
                        StateUpdate.linkNodeInterface(ipAddress, ifName);
                        task.updateStatus(JobStatusEnum.EXECUTING, 
                                "Node "+ ipAddress +" found. Updating interface "+ifName+" to node relationship");
                    }
                }
            }
        }
    }
    
    public String getFaultDomain(String assetName, String location, Set<String> assetSwitches) throws Exception{
        try {
            if (assetSwitches != null && assetSwitches.size() == 0) {
                return null;
            }
            String[] assetSwitchesList  = assetSwitches.toArray(new String[assetSwitches.size()]);
            String eth0Switch = assetSwitchesList[0];
            Set<String> switches = StateServer.getInstance().getConnectedRackSwitches(location, 
                StateServer.SOURCE.DEFAULT);
            String[] sortedSwitches = switches.toArray(new String[switches.size()]);
            Arrays.sort(sortedSwitches, Collections.reverseOrder());
            LOG.DEBUG(this, "reverse sorted rack switches from stateserver: " + StringUtils.join(switches.toArray(new String[switches.size()]), ","));
            String assetFd;
            int index = 1;
            boolean found = false;
            for(;index <= sortedSwitches.length ; index++){
            	if(eth0Switch.equalsIgnoreCase(sortedSwitches[index -1])){
            		found = true;
            		break;
            	}
            }
            if(!found){
            	throw new Exception("switch "+eth0Switch +" linked to asset "+assetName +" not matched with  rack linked switch: "+StringUtils.join(switches.toArray(new String[switches.size()]), ","));
            }
            assetFd = location + "-"+index;
            return assetFd;
        } catch (Throwable t) {
            LOG.ERROR(this, t, "Error occured while calculating fault-domain for asset: " + assetName);
            return null;
        }
    }
    
    
}
