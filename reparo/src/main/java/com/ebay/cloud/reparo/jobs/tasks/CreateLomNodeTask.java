package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.cms.cmsmodel.FQDN;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.dns.CNameRecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.dns.DnsSddzClient;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.diskcleanup.SSHManagerUtil;
import com.ebay.cloud.reparo.odb.ODBException;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.SSHManager.SSHResponse;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;

public class CreateLomNodeTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.fixFaultyLom", "Fix Node Lom");

	private static final String regex = "[0-9]{1}[a-z]{3}-sp";
	private static final Integer SSH_EXECUTION_TIME_OUT = 120;
	
	public static Entity describe() {
		return DescribeUtils.describeStage("CreateNodeLom",
            Entity.CMS_SERVICE,
            "Checks if the new dhcp ip exists in CMS, " +
		    "and creates the node lom object and attaches it to the asset.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		LOG.INFO(this, "CreateLomNodeTask begins." + ctx.getJobId().toString());
		RollingTimer rt = Task.copy();
		final JobStateData jobStateData = ctx.getJobStateData();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		ExecutorService taskExecutor = Executors.newFixedThreadPool(32);
		try {
			
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_NODE_LOM);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            
			final String rack = jsonInput.containsKey(JobConstants.PARENT) ?
					jsonInput.getString(JobConstants.PARENT) : null;
					final String user = jsonInput.containsKey(JobConstants.SECURITY_USER_ID) ? 
							jsonInput.getString(JobConstants.SECURITY_USER_ID):null;

							TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
							if (tasks == null || tasks.length == 0) {
								jsonResult.put(JobConstants.REASON, 
										FaultReport.FAULT.STRATUSERROR.toString());
								ctx.setResult(jsonResult);
								ctx.changeJobData(JobStatusEnum.ERROR, "No assets for creating node lom's");
								return false;
							} 
							
							ArrayList<String> faultyAssets = new ArrayList<String>();
							ArrayList<String> timedoutAssets = new ArrayList<String>();
					        Set<String> faults = new HashSet<String>();
					        String faultMsg =  "Bootstrap failed at createnodelom task";
					        
					        List<Future<LomNodeCreationResponse>> futureList = new ArrayList<Future<LomNodeCreationResponse>>();
					        List<Callable<LomNodeCreationResponse>> executableTasks = new ArrayList<Callable<LomNodeCreationResponse>>();
							List<String> assets = new ArrayList<String>();
							LOG.INFO(this, "LomNode creation for " + tasks.length + " begins: " + ctx.getJobId().toString());
					        for (TaskStatusData task : tasks) {
								if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
										task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
									Callable temp = new LomNodeCreation(ctx, task);
									executableTasks.add(temp);
									assets.add(task.getId());
								} else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
				                	faultyAssets.add(task.getId());
				                } else {
				                	continue;
				                }
							}

					        if(tasks.length == 1){
					        	LOG.DEBUG(this, "Invoking thread for Asset Level Job.");
					        	futureList = taskExecutor.invokeAll(executableTasks, PaasContext.getIntProperty("LomNodeTask.thread.join.timeout", 30), 
					        			TimeUnit.MINUTES);
					        } else {
					        	LOG.DEBUG(this, "Invoking threads in parallel with 30 min timeout");
					        	futureList = taskExecutor.invokeAll(executableTasks, PaasContext.getIntProperty("LomNodeTask.thread.join.timeout", 30), 
					        			TimeUnit.MINUTES);
					        }
					        
							LOG.DEBUG(this, "Futures list generated for target - "+ rack);
							try{
								//If just 1 task wait for its termination.
								if(tasks.length == 1){
									LOG.DEBUG(this, "Asset level Job - Waiting for thread to finish");
									
									LomNodeCreationResponse response = null;
									try {
										response = futureList.get(0).get();
									} catch (Exception e) {
										LOG.ERROR(this, "Timeout to create lom: " + e.getMessage()+ ">>>"+ ctx.getJobId().toString());
									}
									
									if(response == null){
										timedoutAssets.add(tasks[0].getId());
										faultyAssets.add(tasks[0].getId());
										faults.add(FAULT.STRATUSERROR.toString());
									} else if(response != null && !response.isResult()){
										faultyAssets.add(response.getAsset());
										faults.add(response.faultCode);
									} 
									
									LOG.DEBUG(this, "Asset level Job -"+tasks[0].getId()+" Thread finished with response: "+response==null?"null":response.toString());
									
								} else {
									//Bootstrap Job
									LOG.INFO(this, "Create nodelom task reading response from futre threads : "+rack);
									for(int i=0;i<futureList.size();i++){
										try{
											Future<LomNodeCreationResponse> future = futureList.get(i);
											LomNodeCreationResponse response = future.get();
											if(!response.isResult()){
												faultyAssets.add(response.getAsset());
												faults.add(response.faultCode);
											}
											LOG.DEBUG(this, "Create NodeLOM - Thread finished with response: "+response.toString());
										} catch(Exception ex){
											timedoutAssets.add(assets.get(i));
											faultyAssets.add(assets.get(i));
											faults.add(FAULT.STRATUSERROR.toString());
										}
									}
								}
								
								LOG.INFO(this, "LomNode creation for " + tasks.length + " is completed: " + ctx.getJobId().toString());
								
								//This is to kill all the threads that could be still running.
								taskExecutor.shutdownNow();
								
							} catch(Exception e) {
								LOG.ERROR(this, e, "Error creating node lom future threads for rack - "+ rack + ": " + ctx.getJobId().toString());
								//ignore exception 
							}
							
							LOG.INFO(this, "End of node lom multitasking for target - "+rack + ": " + ctx.getJobId().toString());
							
							//End the task if its timedout
							for (TaskStatusData task : tasks) {
								if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
										task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
									String  timeoutasset = task.getId();
									if(timedoutAssets.contains(timeoutasset)) {
										JSONObject result = (JSONObject) task.getResult();
										result.put(JobConstants.REASON, FaultReport.FAULT.LOM.toString());
										String errorMsg = "Create NodeLom task timed out";
										LOG.ERROR(CreateLomNodeTask.class, errorMsg);
										task.setEndTime(new Date());
										task.setAction(FaultReport.FAULT.LOM.toString());
										task.setResult(result);
										task.updateStatus(JobStatusEnum.ERROR, 
												errorMsg);
									}
								}
							}
							
							if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
								jsonResult.put(JobConstants.REASON, faults.toString());
								/*
								 * create lom failure is kind of downgrade instead of marking the asset as maintenance
								 * StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
								 */
								
		                 		ctx.setResult(jsonResult);
								ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in Create Lom Node task: "+ faults.toString());
				                return false;
				            } else {
				            	 if (faultyAssets.size() > 0) {
				            		 LOG.DEBUG(this, "create node lom task - faulty assets size "+faultyAssets.size()+" "+rack);
				            		 if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "CreateNodeLomTask-Bootstrap") ) {
				            			 ctx.setResult(jsonResult);
				                         ctx.changeJobData(JobStatusEnum.EXECUTING, "Create/Update of node lom task completed. Failed for the following assets "+ faultyAssets.toString());
				            			 return true;
				            		 } else {
				            			 jsonResult.put(JobConstants.REASON, faults.toString());
				                 		 ctx.setResult(jsonResult);
				                         ctx.changeJobData(JobStatusEnum.ERROR, "Failed in Create/Update of node lom task. List of assets that failed: " + faultyAssets.toString());
				                 		return false;
				            		 }
				                 } else {
				                 	 ctx.setResult(jsonResult);
				                 	ctx.changeJobData(JobStatusEnum.EXECUTING, 
				                    "Create/Update of node lom task completed.");
				                     return true;
				                 }
				            }
		} catch(Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed to create new node lom: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed to create new node lom");
			return false;
		}finally{
			taskExecutor.shutdownNow();
			rt.stop();
		}

	}

	

	static class LomNodeCreationResponse{
		boolean result;
		String faultCode;
		String action;
		String asset;
		String faultMessage;
		
		LomNodeCreationResponse(String asset){
			this.asset = asset;
			this.faultCode = "N/A";
			this.faultMessage ="";
			this.action = "N/A";
			this.result = false;
		}
		@Override
		public String toString(){
			return asset+" : Result: "+result+", Fault Code: "+ faultCode+", Fault Message: "+faultMessage+" "; 
		}
		public boolean isResult() {
			return result;
		}
		public void setResult(boolean result) {
			this.result = result;
		}
		public String getFaultCode() {
			return faultCode;
		}
		public void setFaultCode(String faultCode) {
			this.faultCode = faultCode;
		}
		public String getAction() {
			return action;
		}
		public void setAction(String action) {
			this.action = action;
		}
		public String getAsset() {
			return asset;
		}
		public void setAsset(String asset) {
			this.asset = asset;
		}
		public String getFaultMessage() {
			return faultMessage;
		}
		public void setFaultMessage(String faultMessage) {
			this.faultMessage = faultMessage;
		}
	}
	public static class LomNodeCreation implements Callable{
		
		final JobStateData jobStateData;
		final JSONObject jsonResult;
		final JSONObject jsonInput;
		JobContext ctx;
		TaskStatusData task;
		LomNodeCreation(JobContext ctx, TaskStatusData task){
			this.task = task;
			this.jobStateData = ctx.getJobStateData();
			this.jsonResult = ctx.getJsonResult();
			this.jsonInput = ctx.getJsonInput();
			this.ctx = ctx;
			
		}
		
		@Override
		public LomNodeCreationResponse call() throws Exception {
			LomNodeCreationResponse response = new LomNodeCreationResponse(task.getId());
			LOG.DEBUG(this, "Create node lom task reached");
			String assetid = task.getId();
			JSONObject result = (JSONObject) task.getResult();
			String serial_num = getAttribute(StateConstants.SERIAL, 
					jsonInput, result);
			final String rack = jsonInput.containsKey(JobConstants.PARENT) ?
					jsonInput.getString(JobConstants.PARENT) : null;
			final String user = jsonInput.containsKey(JobConstants.SECURITY_USER_ID) ? 
					jsonInput.getString(JobConstants.SECURITY_USER_ID):null;
			try {
				String dhcpLomIp = getAttribute(JobConstants.DHCP_LOM_IP, 
						jsonInput, result);
				final String mac = getAttribute(JobConstants.MAC, 
						jsonInput, result);
				final String ethMac = getAttribute(JobConstants.ETHMAC, 
						jsonInput, result);
				final String mfg = getAttribute(JobConstants.MANUFACTURER, 
						jsonInput, result);

				if (StringUtils.isNotBlank(dhcpLomIp) && StringUtils.containsIgnoreCase(ctx.getJobId().getName(),"RegisterAssetJob")) {
					for (String invalidPattern : PaasContext.getListByComma("invalid.lomip.patterns")) {
						if (StringUtils.startsWith(dhcpLomIp, invalidPattern)) {
							String errorMsg = "Fix Node Lom:Create node lom Stage, lom ip "+dhcpLomIp+" reported in payload is not valid";
							response.setResult(false);
							response.setFaultMessage(errorMsg);
							response.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
							response.setFaultCode(FaultReport.FAULT.STRATUSMODEL.toString());
							task.updateStatus(JobStatusEnum.ERROR, errorMsg);
							return response;
						}
					}
				}
				BMC bmc = new BMC(rack, assetid, mfg, mac,ethMac,null,null,null);
				if (StringUtils.isBlank(dhcpLomIp)) {
					dhcpLomIp = bmc.getOSPIP();
					task.updateStatus(JobStatusEnum.EXECUTING, "retrieve lom ip from dhcp server for mac " + mac
							+ " and retrieved ip is " + (StringUtils.isBlank(dhcpLomIp) ? "not exist" : dhcpLomIp));
				}else{
					bmc.setLomIp(dhcpLomIp);
				}
				if(StringUtils.containsIgnoreCase(ctx.getJobId().getName(),"FixNodeLom")){
					LOG.DEBUG(this, String.format("Perform bmc reset for asset %s when fixing node lom", assetid));
					dhcpLomIp = nodelomCreationPrepare(bmc,task);
				}
				
				if (StringUtils.isBlank(ethMac) || 
						StringUtils.isBlank(rack) || 
						StringUtils.isBlank(dhcpLomIp) ||
						StringUtils.isBlank(mac)){
					result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
					String errorMsg = "Fix Node Lom:Create node lom Stage, DHCP Lom IP, mfg, ethmac or rack not available";
					if (StringUtils.isBlank(dhcpLomIp) && StringUtils.isNotBlank(mac)) {
						errorMsg = "Create node lom Stage : LomIp not found in dhcp server for mac " + mac;
					}
					updateBMCAttribute(ctx.getJobStateData().getOwner(), rack, assetid, "");
					LOG.ERROR(CreateLomNodeTask.class, errorMsg);
					task.setEndTime(new Date());
					task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
					task.setResult(result);
					response.setResult(false);
					response.setFaultMessage(errorMsg);
					response.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
					response.setFaultCode(FaultReport.FAULT.STRATUSMODEL.toString());
					task.updateStatus(JobStatusEnum.ERROR, errorMsg);
					return response;
				}
				task.updateStatus(JobStatusEnum.EXECUTING, "retrieved valid lom ip is :"+dhcpLomIp);
				
				LOG.DEBUG(this, "assetOnLom begins for " + dhcpLomIp);
				EntityResult assets = StateServer.getInstance().assetOnLom(dhcpLomIp, StateServer.SOURCE.DEFAULT);
				if(assets.getTotalNum() > 0) {
					for(Entity asset : assets.getResult()) {
						String assetName = asset.getName();
						LOG.DEBUG(this, "assetOnLom is finished for " + dhcpLomIp + ".\nassetName: " + assetName + " | assetId: " + assetid);
						if (StringUtils.isNotBlank(assetName) && !(assetid.equalsIgnoreCase(assetName))) {
							CMSUpdate.removeNodeLomRelationship(assetName, user);
							
							
							//dual write for sddz cms - remove NodeLomRelationship 
				            try {
				            	JSONObject jsonResult = ctx.getJsonResult();
				            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
				            	if(needDualWrite) {            		        			   
				            		CMSUpdate.sddzRemoveNodeLomRelationship(assetName, user);   			 
				                    task.updateStatus(JobStatusEnum.EXECUTING, 
				                        "sddz successfully removed NodeLomRelationship for " +assetName);
				            	}
				            }catch(Exception e) {
				            	String errMsg = "sddz failed removed NodeLomRelationship for " +assetName;
				            	task.updateStatus(JobStatusEnum.EXECUTING, 
				            			errMsg + " "+ e.getMessage());                                	
				                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
				            }
						}
					}
				}
				LOG.DEBUG(CreateLomNodeTask.class, "reached fqdn part: "+dhcpLomIp);
				List<Entity> entitiesList = StateServer.getInstance().searchLomip(dhcpLomIp, StateServer.SOURCE.DEFAULT);
				if (entitiesList != null && entitiesList.size() ==1) {
					task.updateStatus(JobStatusEnum.EXECUTING, "node lom found in CMS for ip:"+dhcpLomIp);
					Entity node = entitiesList.get(0);
					//It looks like it is just dangling; associate it back with asset and call it done
					String type = node.getType();
					if (StringUtils.isNotBlank(type) && (StringUtils.containsIgnoreCase(type, "ODB::Node::LOM") 
							|| StringUtils.containsIgnoreCase(type, "NodeLom"))) {
						String oldLomIp = StateUpdate.createNodeLomtoAssetRelationship(dhcpLomIp, assetid, mac, ctx.getJobStateData().getOwner());
						
						//dual write for sddz cms - remove NodeLomRelationship 
			            try {
			            	JSONObject jsonResult = ctx.getJsonResult();
			            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
			            	if(needDualWrite) {            		        			   
			            		CMSUpdate.createNodeLomtoAssetServerRelationship(dhcpLomIp, assetid, mac, ctx.getJobStateData().getOwner());   			 
			                    task.updateStatus(JobStatusEnum.EXECUTING, 
			                        "sddz successfully created NodeLomRelationship for " +assetid +" - "+dhcpLomIp);
			            	}
			            }catch(Exception e) {
			            	String errMsg = "sddz failed created NodeLomRelationship for " +assetid+" - "+dhcpLomIp;
			            	task.updateStatus(JobStatusEnum.EXECUTING, 
			            			errMsg + " "+ e.getMessage());                                	
			                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
			            }
						
						if(oldLomIp != null) {
							if(!cleanuplomDnsAndDhcpRecord(task, oldLomIp, rack, mfg, mac, ethMac, assetid, result, response)){
								LOG.ERROR(this, "DNS/DHCP delete failed");
								return response;
							}
							task.updateStatus(JobStatusEnum.EXECUTING, "Cleanuped up DNS/DHCP record for old nodelom ");
						}else{
							LOG.DEBUG(this, "LOM IP not changed, keep lom FQDN");
							EntityResult aresult = StateServer.getInstance().lomOnAsset(assetid, SOURCE.DEFAULT);
							if (aresult != null && aresult.getResult() != null) {
				                Entity lom = aresult.getSingle();
				                if (lom != null) {
				                	result.put(StateConstants.FQDN, lom.get(StateConstants.FQDN));
				                }
				            }
						}
						String lomFqdn = result.containsKey(StateConstants.FQDN) ? result.getString(StateConstants.FQDN) : null;
						lomFqdn = generateFQDN(task,user, rack, assetid, ethMac, lomFqdn, serial_num);
						BMC updatedLom = new BMC(rack, assetid, mfg, mac, ethMac, dhcpLomIp, dhcpLomIp, lomFqdn);
						try {
							result.put(StateConstants.FQDN, lomFqdn);
							response = updateDNSAndDHCPRecord(dhcpLomIp, lomFqdn, assetid, result,rack,mac,updatedLom,true, task, response);
							if(!response.isResult()){
								response.setFaultMessage("Fail to update update dns and dhcp record for lom "+dhcpLomIp+":"+lomFqdn);
								return response;
							}else{
								task.updateStatus(JobStatusEnum.EXECUTING, "Updated dns and dhcp record for lom "+dhcpLomIp+":"+lomFqdn);
							}
							
							
						} catch (Exception e) {
							task.setEndTime(new Date());
							task.setAction(FaultReport.FAULT.CMS.toString());
							task.setResult(result);
							task.updateStatus(JobStatusEnum.ERROR, 
									e.getMessage());
							response.setResult(false);
							response.setFaultMessage(e.getMessage());
							response.setAction(FaultReport.FAULT.CMS.toString());
							response.setFaultCode(FaultReport.FAULT.CMS.toString());
							return response;
						}
						
						/* removed this per CLCM-5549, lom user creation logic has been done in minios
						if (!updatedLom.createLomUser(task)) {
							result.put(JobConstants.REASON, FaultReport.FAULT.LOM.toString());
							String errorMsg = "Unable to create lom cloud user: " +
							" DHCP ip: " + dhcpLomIp + ", LOM is not responsive";
							LOG.ERROR(CreateLomNodeTask.class, errorMsg);
							task.setEndTime(new Date());
							task.setAction(FaultReport.FAULT.LOM.toString());
							task.setResult(result);
							task.updateStatus(JobStatusEnum.ERROR, 
									errorMsg);
							response.setResult(false);
							response.setFaultMessage(errorMsg);
							response.setAction(FaultReport.FAULT.LOM.toString());
							response.setFaultCode(FaultReport.FAULT.LOM.toString());
							
							 //CLCM-3616 create lom failure is kind of downgrade instead of marking the asset as maintenance
							 //StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, "Unable to create lom cloud user");
							 
							
							return response;
						}*/
						task.setResult(result);
						StatusUpdateData resp = task.updateStatus(JobStatusEnum.EXECUTING, 
						"Fixed node lom relationship and created lom cloud user successfully");
						if(resp != null && "Fixed node lom relationship and created lom cloud user.".equalsIgnoreCase(resp.getStatusMessage())){
							LOG.INFO(CreateLomNodeTask.class,"Temporary LOG: Task update succesfull.");
						} else {
							LOG.ERROR(CreateLomNodeTask.class,"Temporary LOG: Task update failed.");
						}
						response.setResult(true);
						return response;
					} else if (StringUtils.isNotBlank(type) && !StringUtils.equalsIgnoreCase(type, "ODB::Node")) {
						result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
						String errorMsg = dhcpLomIp + " is already qualified as a: " + type + 
						". Please downgrade it to node and re-run the job";
						LOG.ERROR(CreateLomNodeTask.class, errorMsg);
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
						task.setResult(result);
						task.updateStatus(JobStatusEnum.ERROR, 
								errorMsg);
						response.setResult(false);
						response.setFaultMessage(errorMsg);
						response.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
						response.setFaultCode(FaultReport.FAULT.STRATUSMODEL.toString());
						StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, dhcpLomIp + " is already qualified as a: " + type + 
								". Please downgrade it to node and re-run the job");
						return response;
					}
				} else if (entitiesList.size() > 1){
					//More than one node found for the ip. This should never happen, 
					result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
					String errorMsg = "More than 1 nodes found with ip: "+dhcpLomIp+". Aborting job";
					LOG.ERROR(CreateLomNodeTask.class, errorMsg);
					task.setEndTime(new Date());
					task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
					task.setResult(result);
					task.updateStatus(JobStatusEnum.ERROR, 
							errorMsg);
					response.setResult(false);
					response.setFaultMessage(errorMsg);
					response.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
					response.setFaultCode(FaultReport.FAULT.STRATUSMODEL.toString());
					StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, "More than 1 node found with dhcp ip: "+dhcpLomIp);
					return response;
				}else{
					//retrieve old lom first
					EntityResult assetOldLom = StateServer.getInstance().lomOnAsset(assetid, SOURCE.CMS);
					task.updateStatus(JobStatusEnum.EXECUTING, "Creating a new NodeLom with ip :"+dhcpLomIp);
					//generate fqdn if doesnt exist
					String fqdn = null;
					if (!result.containsKey(StateConstants.FQDN)) {
						try {
							fqdn = generateFQDN(task,user, rack, assetid, ethMac, null, serial_num);
							result.put(StateConstants.FQDN, fqdn);
						} catch (Exception e) {
							task.setEndTime(new Date());
							task.setAction(FaultReport.FAULT.CMS.toString());
							task.setResult(result);
							task.updateStatus(JobStatusEnum.ERROR, 
									e.getMessage());
							response.setResult(false);
							response.setFaultMessage(e.getMessage());
							response.setAction(FaultReport.FAULT.CMS.toString());
							response.setFaultCode(FaultReport.FAULT.CMS.toString());
							return response;
						}
					} else {
						fqdn = result.getString(StateConstants.FQDN);
					}

					BMC lomDetails = new BMC(rack, assetid, mfg, mac, ethMac, dhcpLomIp, dhcpLomIp, fqdn);
					try {
						
						//remove old lom dns/dhcp record
						if(null != assetOldLom && assetOldLom.getTotalNum() > 0){
							Entity lom = assetOldLom.getSingle();
							String lomip = lom.getName();
							if(!StringUtils.equalsIgnoreCase(lomip, dhcpLomIp)){
								if(!cleanuplomDnsAndDhcpRecord(task, lomip, rack, mfg, mac, ethMac, assetid, result, response)){
									LOG.ERROR(this, "DNS/DHCP delete failed");
									return response;
								}
							}
							
						}
						
						response = updateDNSAndDHCPRecord(dhcpLomIp, fqdn, assetid, result, rack,mac,lomDetails, false,task, response);
						if (response.isResult()==false){
							//error n this step return
							return response;
						}
						task.updateStatus(JobStatusEnum.EXECUTING, "Created Nodelom Model in CMS and Completed DHCP/DNS cleanup/creation");
					} catch (Exception e) {
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.CMS.toString());
						task.setResult(result);
						task.updateStatus(JobStatusEnum.ERROR, 
								e.getMessage());
						response.setResult(false);
						response.setFaultMessage(e.getMessage());
						response.setAction(FaultReport.FAULT.CMS.toString());
						response.setFaultCode(FaultReport.FAULT.CMS.toString());
						return response;
					}

					//upgrade node to nodelom and create appropriate relationships & update attrs
					//no create dns record directly from reparo
					//StateUpdate.updateFQDNType(fqdn, "A", dhcpLomIp, ctx.getJobStateData().getOwner());
					if (PaasContext.getBooleanProperty("odb.enable", true)) {
						StateUpdate.upgradeNodetoNodeLom(dhcpLomIp);
						//no need to do sddz cms dual write here
					}
					

					// Create user credentials last so in the case of LOM Fixup, all other
					// steps are complete, just need an ILOM reset
					/* removed this per CLCM-5549, lom user creation logic has been done in minios
					if (!lomDetails.createLomUser(task)) {
						result.put(JobConstants.REASON, FaultReport.FAULT.LOM.toString());
						String errorMsg = "Unable to create lom console/cloudmgr user: " +
						" DHCP lom ip: " + dhcpLomIp + ", LOM is not responsive";
						LOG.ERROR(CreateLomNodeTask.class, errorMsg);
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.LOM.toString());
						task.setResult(result);
						task.updateStatus(JobStatusEnum.ERROR, 
								errorMsg);
						response.setResult(false);
						response.setFaultMessage(errorMsg);
						response.setAction(FaultReport.FAULT.LOM.toString());
						response.setFaultCode(FaultReport.FAULT.LOM.toString());
						//CLCM-3616 create lom failure is kind of downgrade instead of marking the asset as maintenance
						//StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, "Unable to create lom cloud user");
						return response;
					}*/
					result.put(JobConstants.DHCP_LOM_IP, dhcpLomIp);
					task.setResult(result);
					StatusUpdateData resp = task.updateStatus(JobStatusEnum.EXECUTING, 
					"Create/Update of node lom completed");
					if(resp != null && "Create/Update of node lom completed".equalsIgnoreCase(resp.getStatusMessage())){
						LOG.INFO(CreateLomNodeTask.class,"Temporary LOG: Task update succesful."+"Create/Update of node lom completed");
					} else {
						LOG.ERROR(CreateLomNodeTask.class,"Temporary LOG: Task update failed."+"Create/Update of node lom completed");
					}
					response.setResult(true);
					return response;
				}
				
				
			} catch (InterruptedException xe) {
				String createRelationshipsMsg = "Node lom task timedout for :" + xe.getMessage();
				LOG.ERROR(CreateLomNodeTask.class, createRelationshipsMsg);
				result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				task.setEndTime(new Date());
				task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
				task.setResult(result);
				task.updateStatus(JobStatusEnum.ERROR, 
						createRelationshipsMsg);
				response.setResult(false);
				response.setFaultMessage(createRelationshipsMsg);
				response.setAction(FaultReport.FAULT.STRATUSERROR.toString());
				response.setFaultCode(FaultReport.FAULT.STRATUSERROR.toString());
			} catch (Exception xe) {
				String createRelationshipsMsg = "Exception occured in node lom task: " + xe.getMessage();
				LOG.ERROR(CreateLomNodeTask.class, createRelationshipsMsg);
				result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				task.setEndTime(new Date());
				task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
				task.setResult(result);
				task.updateStatus(JobStatusEnum.ERROR, 
						createRelationshipsMsg);
				response.setResult(false);
				response.setFaultMessage(createRelationshipsMsg);
				response.setAction(FaultReport.FAULT.STRATUSERROR.toString());
				response.setFaultCode(FaultReport.FAULT.STRATUSERROR.toString());
			} 
		
			return response;
		}
		
		private LomNodeCreationResponse updateDNSAndDHCPRecord(String dhcpLomIp,String fqdn,String assetid,JSONObject result,String rack,String mac,BMC bmc,Boolean update,TaskStatusData task,LomNodeCreationResponse response){
			String faultMsg = "";
			if(StringUtils.isBlank(dhcpLomIp) || StringUtils.isBlank(fqdn)){
				faultMsg = "dhcp lom ip or fqdn is not availiable when update dns and dhcp record";
				response.setResult(false);
				response.setFaultMessage(faultMsg);
				return response;
			}
			try {
				
				response = updateDNS(dhcpLomIp, fqdn, assetid, result, response);
				Thread.sleep(5*1000);
				if(response.isResult()){
					if(update){
						// lom exist,need to update
						StateUpdate.updateNode(dhcpLomIp, fqdn, assetid, ctx.getJobStateData().getOwner());
						updateBMCAttribute(ctx.getJobStateData().getOwner(), rack, assetid, dhcpLomIp);
						
						//dual write for sddz cms - update lom
			            try {							            	
			            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
			            	if(needDualWrite) {            		        			   
			            		 CMSUpdate.sddzUpdateNode(dhcpLomIp, fqdn, assetid, ctx.getJobStateData().getOwner());
			            		 sddzUpdateBMCAttribute(ctx.getJobStateData().getOwner(), rack, assetid, dhcpLomIp);
			            	}
			            }catch(Exception e) {
			            	String errMsg = "sddz Exception occured while updating lom: " + dhcpLomIp ;							            	                                
			                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
			            }
						
					}else{
						//means node is not found and create a new one 
						StateUpdate.createNode(dhcpLomIp, fqdn, assetid, ctx.getJobStateData().getOwner());
						//dual write for sddz cms - create lom
			            try {							            	
			            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
			            	if(needDualWrite) {            		        			   
			            		 CMSUpdate.sddzCreateNode(dhcpLomIp, fqdn, assetid, ctx.getJobStateData().getOwner());			            		 
			            	}
			            }catch(Exception e) {
			            	String errMsg = "sddz Exception occured while creating lom: " + dhcpLomIp ;							            	                                
			                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
			            }
						//wait for a while to create relations to lom after creation
						Thread.sleep(1000*15);
						createLomRelationships(dhcpLomIp, assetid, fqdn, mac, ctx.getJobStateData().getOwner());
						updateBMCAttribute(ctx.getJobStateData().getOwner(), rack, assetid, dhcpLomIp);
						//dual write for sddz cms - create lom link
			            try {							            	
			            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
			            	if(needDualWrite) {            		        			   
			            		CMSUpdate.sddzCreateNodeLomtoAssetServerRelationship(dhcpLomIp, assetid, mac, ctx.getJobStateData().getOwner());
			            		sddzUpdateBMCAttribute(ctx.getJobStateData().getOwner(), rack, assetid, dhcpLomIp);
			            	}
			            }catch(Exception e) {
			            	String errMsg = "sddz Exception occured while creating lom link: " + dhcpLomIp ;							            	                                
			                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
			            }
					}
					
					String mString = "node lom in CMS for ip :"+dhcpLomIp;
					task.updateStatus(JobStatusEnum.EXECUTING, update?"updated "+ mString:"created " + mString);
	
					//retrieve dhcp record by lom mac address and remove if found
					try {
						String oldDhcpRecord = DHCPSPCIntegrationService.getInstance().searchHRFirst(bmc, mac);
						JSONObject dhcpResJSONObject = null;
						if(StringUtils.isNotBlank(oldDhcpRecord)){
							try {
								dhcpResJSONObject = JSONObject.fromObject(oldDhcpRecord);
							} catch (Exception ignore) {
								
							}
							if(null != dhcpResJSONObject){
								if (dhcpResJSONObject.containsKey("mac") && dhcpResJSONObject.containsKey("ip") && dhcpResJSONObject.containsKey("hostname") && !(dhcpResJSONObject.containsKey("islease") && dhcpResJSONObject.getBoolean("islease")==true)) {
									LOG.DEBUG(this, "old reservation found for mac ("+dhcpResJSONObject.getString("hostname")+","+mac+")");
									String reservationIp = dhcpResJSONObject.getString("ip");
									String reservationfqdn = dhcpResJSONObject.getString("hostname");
									String macReservation = dhcpResJSONObject.getString("mac");
									if(StringUtils.equalsIgnoreCase(macReservation, mac)){
										if(StringUtils.equalsIgnoreCase(reservationfqdn, fqdn) && StringUtils.equalsIgnoreCase(dhcpLomIp,reservationIp)){
											task.updateStatus(JobStatusEnum.EXECUTING, "DHCP entry found : ("+reservationfqdn+","+mac+","+reservationIp+") and not changed,Skip DHCP reservation creation");
											response.setResult(true);
											return response;
										}else{
											task.updateStatus(JobStatusEnum.EXECUTING, "DHCP entry found : ("+reservationfqdn+","+mac+","+reservationIp+") ,need to be removed as entry changed");
											String subnet = DHCPSPCIntegrationService.findSubnetByIp(reservationIp);											
											if(!DHCPSPCIntegrationService.getInstance().deleteReservation(subnet, bmc, bmc.getMAC())){
												if(!bmc.removeDHCP(reservationfqdn)){
													task.updateStatus(JobStatusEnum.ERROR, "Fail to remove old DHCP entry of mac: "+mac);
													response.setResult(false);
													response.setFaultCode(FaultReport.FAULT.DHCP.toString());
													return response;
												}
											}
											
											
											task.updateStatus(JobStatusEnum.EXECUTING, "Removed old DHCP entry of mac: "+mac);
											
											try {
												if(StringUtils.containsIgnoreCase(reservationfqdn, "-sp")){
													
	
													if (!DnsClient.getInstance().removeDns(reservationfqdn, reservationIp)) {
														task.updateStatus(JobStatusEnum.EXECUTING, 
																"Failure removing LOM DNS entry: " + reservationfqdn);
													}else {
														task.updateStatus(JobStatusEnum.EXECUTING, 
																"Removed DNS entry for LOM "+reservationfqdn);
													}
													
													//dual write for sddz dns - remove
													try {
														boolean needDualWrite = result.containsKey(JobConstants.SDDZ_DUALWRITE) && result.getBoolean(JobConstants.SDDZ_DUALWRITE);
										            	if(needDualWrite) {
										            		if(PaasContext.getBooleanProperty("dns.sddz.dualwrite", false)) {										            			
									    						if(DnsSddzClient.getInstance().removeDns(reservationfqdn, reservationIp)){
									    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz Removed DNS entry for old LOM fqdn (" +reservationfqdn+")");
									    						}else{
									    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz failure removing DNS entry for old LOM fqdn (" +reservationfqdn+")");		    								
									    						}										    					
										            		}
										            	}
													}catch(Exception e) {
														task.updateStatus(JobStatusEnum.EXECUTING, "sddz exception removing DNS entry for old LOM fqdn (" +reservationfqdn+"). "+e.getMessage());
													}
													
	
													List<Entity> fqdnEntityList = StateServer.getInstance().searchFqdn(reservationfqdn, StateServer.SOURCE.DEFAULT);
													if (fqdnEntityList !=null && fqdnEntityList.size() > 0) {
														if (!FQDNManager.getInstance().deleteFqdn(reservationfqdn, reservationIp, ctx.getJobStateData().getOwner())){
															task.updateStatus(JobStatusEnum.ERROR, 
																	"Failure removing LOM FQDN entry: " + reservationfqdn);
														}else{
															task.updateStatus(JobStatusEnum.EXECUTING, 
																	"Removed fqdn entry for LOM: "+ reservationfqdn);
														}
														
														//dual write for sddz cms - remove fqdn
											            try {							            	
											            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
											            	if(needDualWrite) {            		        			   
											            		CMSUpdate.sddzRemoveFqdn(reservationfqdn, reservationIp, ctx.getJobStateData().getOwner());
											            		task.updateStatus(JobStatusEnum.EXECUTING, 
																		"sddz Removed fqdn entry for LOM: "+ reservationfqdn);
											            	}
											            }catch(Exception e) {
											            	String errMsg = "sddz Exception occured while deleting fqdn: " + reservationfqdn ;							            	                                
											                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
											            }
														
													}
												}
											}catch(Exception ignore) {}
										}
									}else{
										task.updateStatus(JobStatusEnum.ERROR, "mac address not matched :("+mac+","+macReservation+")");
										response.setResult(false);
										response.setFaultCode(FaultReport.FAULT.DHCP.toString());
										return response;
									}

								}
							}else{
								task.updateStatus(JobStatusEnum.EXECUTING, "response of search dhcp entry :"+oldDhcpRecord);
							}
							
							
						}
					} catch (Exception e) {
						task.updateStatus(JobStatusEnum.EXECUTING, "Failed to find old dhcp entry,skip removed the old one,reason is "+e.getMessage());
					}
					
					
					
					
					//retrieve dhcp record by lom ip address and remove if found
					try {
						String oldDhcpRecord = DHCPSPCIntegrationService.getInstance().searchHRFirst(bmc, dhcpLomIp);
						JSONObject dhcpResJSONObject = null;
						if(StringUtils.isNotBlank(oldDhcpRecord)){
							try {
								dhcpResJSONObject = JSONObject.fromObject(oldDhcpRecord);
							} catch (Exception ignore) {
								
							}
							if(null != dhcpResJSONObject){
								if (dhcpResJSONObject.containsKey("mac") && dhcpResJSONObject.containsKey("ip") && dhcpResJSONObject.containsKey("hostname") && !(dhcpResJSONObject.containsKey("islease") && dhcpResJSONObject.getBoolean("islease")==true)) {
									LOG.DEBUG(this, "old reservation found for lomip ("+dhcpResJSONObject.getString("hostname")+","+dhcpLomIp+")");
									String reservationIp = dhcpResJSONObject.getString("ip");
									String reservationfqdn = dhcpResJSONObject.getString("hostname");
									String macReservation = dhcpResJSONObject.getString("mac");
									
									if(StringUtils.equalsIgnoreCase(macReservation, mac) && StringUtils.equalsIgnoreCase(reservationfqdn, fqdn) && StringUtils.equalsIgnoreCase(dhcpLomIp,reservationIp)){
										task.updateStatus(JobStatusEnum.EXECUTING, "DHCP entry found : ("+reservationfqdn+","+macReservation+","+reservationIp+") and not changed,Skip DHCP reservation creation");
										response.setResult(true);
										return response;
									}else{
										task.updateStatus(JobStatusEnum.EXECUTING, "Duplicate DHCP entry found : ("+reservationfqdn+","+macReservation+","+reservationIp+"), need to be removed as entry changed");
										
										String assetId = null;
										try {
											assetId = StateServer.getInstance().getAnyAssetByLomMac(macReservation).getName();
											LOG.INFO(this,"assetId found for deleteReservation "+assetId);
										}catch(Exception ignore) {}
										if(PaasContext.isDev() && assetId == null) {
											assetId = assetid;
										}
										if(StringUtils.isNotBlank(assetId)) {
											String rackid = StateServer.getInstance().getRack(assetId, SOURCE.CMS);
											EntityResult sresult = StateServer.getInstance().asset(rackid, assetId,
													SOURCE.CMS);
											Entity asset1 = sresult.getSingle();
											String macadd = asset1.get(StateConstants.MAC);
											if(PaasContext.isDev()) {
												macadd = macReservation;
												LOG.INFO(this,"lom mac use to deleteReservation "+macadd);
											}
											BMC bmc2 = new BMC(rackid, assetId, asset1.get(StateConstants.MANUFACTURER),
													macadd, asset1.get(StateConstants.ETHMAC),
													asset1.get(StateConstants.LOMIP), null, null);
											
											bmc2.setLomfqdn(reservationfqdn);
											
											String subnet = null;
											try {
												subnet = DHCPSPCIntegrationService.findSubnetByIp(reservationIp);
												LOG.INFO(this,"subnet found for deleteReservation "+subnet);
											}catch(Exception ignore) {}
											if(!DHCPSPCIntegrationService.getInstance().deleteReservation(subnet, bmc2, bmc2.getMAC())){
												if(!bmc2.removeDHCP(reservationfqdn)){
													task.updateStatus(JobStatusEnum.ERROR, "Fail to remove old DHCP entry of ip address: "+reservationIp +" on mac: "+macReservation);
													response.setResult(false);
													response.setFaultCode(FaultReport.FAULT.DHCP.toString());
													return response;
												}
											}
										}else {
											task.updateStatus(JobStatusEnum.ERROR, "No related asset found. Fail to remove old DHCP entry of ip address: "+reservationIp +" on mac: "+macReservation);
											response.setResult(false);
											response.setFaultCode(FaultReport.FAULT.DHCP.toString());
											return response;
										}
										
										
										task.updateStatus(JobStatusEnum.EXECUTING, "Removed invalid old DHCP entry of ip address: "+dhcpLomIp +" on mac "+macReservation +" of asset "+assetId);
										
										try {
											if(StringUtils.containsIgnoreCase(reservationfqdn, "-sp")){
												

												if (!DnsClient.getInstance().removeDns(reservationfqdn, reservationIp)) {
													task.updateStatus(JobStatusEnum.EXECUTING, 
															"Failure removing LOM DNS entry: " + reservationfqdn);
												}else {
													task.updateStatus(JobStatusEnum.EXECUTING, 
															"Removed DNS entry for LOM "+reservationfqdn);
												}
												
												//dual write for sddz dns - remove
												try {
													boolean needDualWrite = result.containsKey(JobConstants.SDDZ_DUALWRITE) && result.getBoolean(JobConstants.SDDZ_DUALWRITE);
									            	if(needDualWrite) {
									            		if(PaasContext.getBooleanProperty("dns.sddz.dualwrite", false)) {										            			
								    						if(DnsSddzClient.getInstance().removeDns(reservationfqdn, reservationIp)){
								    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz Removed DNS entry for old LOM fqdn (" +reservationfqdn+")");
								    						}else{
								    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz failure removing DNS entry for old LOM fqdn (" +reservationfqdn+")");		    								
								    						}										    					
									            		}
									            	}
												}catch(Exception e) {
													task.updateStatus(JobStatusEnum.EXECUTING, "sddz exception removing DNS entry for old LOM fqdn (" +reservationfqdn+"). "+e.getMessage());
												}
												

												List<Entity> fqdnEntityList = StateServer.getInstance().searchFqdn(reservationfqdn, StateServer.SOURCE.DEFAULT);
												if (fqdnEntityList !=null && fqdnEntityList.size() > 0) {
													if (!FQDNManager.getInstance().deleteFqdn(reservationfqdn, reservationIp, ctx.getJobStateData().getOwner())){
														task.updateStatus(JobStatusEnum.ERROR, 
																"Failure removing LOM FQDN entry: " + reservationfqdn);
													}else{
														task.updateStatus(JobStatusEnum.EXECUTING, 
																"Removed fqdn entry for LOM: "+ reservationfqdn);
													}
													
													//dual write for sddz cms - remove fqdn
										            try {							            	
										            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
										            	if(needDualWrite) {            		        			   
										            		CMSUpdate.sddzRemoveFqdn(reservationfqdn, reservationIp, ctx.getJobStateData().getOwner());
										            		task.updateStatus(JobStatusEnum.EXECUTING, 
																	"sddz Removed fqdn entry for LOM: "+ reservationfqdn);
										            	}
										            }catch(Exception e) {
										            	String errMsg = "sddz Exception occured while deleting fqdn: " + reservationfqdn ;							            	                                
										                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
										            }
												}
											}
										}catch(Exception ignore) {}
									}									
								}
							}else{
								task.updateStatus(JobStatusEnum.EXECUTING, "response of search dhcp entry :"+oldDhcpRecord);
							}
							
							
						}
					} catch (Exception e) {
						task.updateStatus(JobStatusEnum.EXECUTING, "Failed to find old dhcp entry, skip to remove the old one, reason is "+e.getMessage());
					}
					
					Map<String, String> attributes = new HashMap<String, String>();
					attributes.put("ip", dhcpLomIp);
					attributes.put("mac", bmc.getMAC());
					attributes.put("hostname", fqdn);
					attributes.put("group", "ilom");
					bmc.setLomfqdn(fqdn);
					boolean isCreated = DHCPSPCIntegrationService.getInstance().createReservation(null, bmc, attributes, task);
					if (!isCreated) {
						task.updateStatus(JobStatusEnum.EXECUTING, 
								"DHCP entry creation failed and try the DHCP command.");
						LOG.ERROR(this, "DHCP entry creation failed and try the DHCP command.");
						isCreated = bmc.createDHCP(fqdn);
					}
					if (!isCreated) {
						String dupMessage = null;
						try {
							String oldDhcpRecord = DHCPSPCIntegrationService.getInstance().searchHRFirst(bmc, dhcpLomIp);
							JSONObject dhcpResJSONObject = null;
							if(StringUtils.isNotBlank(oldDhcpRecord)){
								try {
									dhcpResJSONObject = JSONObject.fromObject(oldDhcpRecord);
								} catch (Exception ignore) {
									
								}
								if(null != dhcpResJSONObject){
									if (dhcpResJSONObject.containsKey("mac") && dhcpResJSONObject.containsKey("ip") && dhcpResJSONObject.containsKey("hostname") && !(dhcpResJSONObject.containsKey("islease") && dhcpResJSONObject.getBoolean("islease")==true)) {										
										String macReservation = dhcpResJSONObject.getString("mac");
										dupMessage = "Dup reservation found for this ip("+dhcpResJSONObject.getString("ip")+") with mac "+mac+" and host name" + dhcpResJSONObject.getString("hostname");
										String assetId = StateServer.getInstance().getAssetByLomMac(macReservation).getName();
										if(StringUtils.isNotBlank(assetId)) {
											dupMessage += ". Please run fixnodelom job on "+assetId+" first and retry this job.";										
										}										
									}
								}
							}
						}catch(Exception ignore) {}
						
						result.put(JobConstants.REASON, FaultReport.FAULT.DHCP.toString());
						String errorMsg = "Unable to add entry into dhcp: (" + fqdn +", " + dhcpLomIp+"). "+dupMessage;						
						LOG.ERROR(null, "Unable to add entry into dhcp: (" + fqdn +", " + dhcpLomIp+").");
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.DHCP.toString());
						task.setResult(result);
						task.updateStatus(JobStatusEnum.ERROR,
								errorMsg);
						response.setResult(false);
						response.setFaultMessage(errorMsg);
						response.setAction(FaultReport.FAULT.DHCP.toString());
						response.setFaultCode(FaultReport.FAULT.DHCP.toString());
						return response;
					}else{
						task.updateStatus(JobStatusEnum.EXECUTING, 
								"Added DHCP entry for the new nodelom.");
					}
				}
				
			} catch (Exception e) {
				faultMsg = "exception happen when update dns and dhcp record for lom "+ dhcpLomIp+":"+e.getMessage();
				response.setResult(false);
				task.updateStatus(JobStatusEnum.ERROR, 
						faultMsg);
				response.setFaultMessage(faultMsg);
			}
			return response;
		}
		
		private LomNodeCreationResponse updateDNS(String dhcpLomIp, String fqdn,String assetid,JSONObject result,LomNodeCreationResponse response) throws Exception {
			String faultMsg=null;
			 if (fqdn == null) {
	            	String errorMsg = "FQDN not available: " +assetid ;
	            	faultMsg = "FQDN not available";
	            	LOG.ERROR(null, errorMsg);
	            	updateTask(errorMsg, true, task,FaultReport.FAULT.STRATUSERROR.toString(),result);
	            	response.setResult(false);
	            	response.setFaultMessage(faultMsg);
	            	response.setFaultCode(FaultReport.FAULT.STRATUSERROR.toString());
	            	StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, faultMsg);
	            	return response;
	            }

	            if (dhcpLomIp == null) {
	            	String errorMsg = "DHCP lom ip  not available: " +assetid ;
	            	faultMsg = "FQDN or DHCP lom ip not available";
	            	LOG.ERROR(null, errorMsg);
	            	updateTask(errorMsg, true, task,FaultReport.FAULT.STRATUSERROR.toString(),result);
	            	response.setResult(false);
	            	response.setFaultMessage(faultMsg);
	            	response.setFaultCode(FaultReport.FAULT.STRATUSERROR.toString());
	            	StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, faultMsg);
	            	return response;
	            }

	            DnsClient.UpdateARecStatus status = DnsClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);
	            if (status == DnsClient.UpdateARecStatus.SUCCESS) {
	            	String msg = "Successfully updated DNS for: "+assetid+" with FQDN: "+fqdn;
	            	updateTask(msg,false,task,null,result);
	            	LOG.DEBUG(this, "Successfully updated A Record with: "+dhcpLomIp+" for: "+assetid);
	            } else if (status == DnsClient.UpdateARecStatus.CNAME_EXISTS) {
	            	task.updateStatus(JobStatusEnum.EXECUTING, "CName record exists for: " + fqdn);
	            	if (!findDeleteCNameRecord(fqdn)) {
	            		String errorMsg = "CName record exists for: " + fqdn +"; Attempted to delete it but failed.";
	            		updateTask(errorMsg, true, task, FaultReport.FAULT.DNS.toString(), result);
	            		LOG.ERROR(null, errorMsg);
	            		response.setResult(false);
	                	response.setFaultMessage(faultMsg);
	                	response.setFaultCode(FaultReport.FAULT.DNS.toString());
	            		StateServerUtil.changeHealthAndHealthStatus(assetid,ctx,jsonInput,"Failed to delete CNAME record for lom FQDN: "+fqdn);
	            		return response;
	            	}
	            	DnsClient.UpdateARecStatus retryStatus = DnsClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);

	            	if (retryStatus != DnsClient.UpdateARecStatus.SUCCESS) {	
	            		String errorMsg = "Failed to create A Record for: " + fqdn;
	            		updateTask(errorMsg, true, task, FaultReport.FAULT.DNS.toString(), result);
	            		jsonResult.put(JobConstants.REASON, FaultReport.FAULT.DNS.toString());
	            		LOG.ERROR(null, errorMsg);
	            		response.setResult(false);
	                	response.setFaultMessage(faultMsg);
	                	response.setFaultCode(FaultReport.FAULT.DNS.toString());
	            		StateServerUtil.changeHealthAndHealthStatus(assetid,ctx,jsonInput,"Failed to create A record for lom FQDN: "+fqdn);
	            		return response;
	            	}
	            	
	            } else {
	            	String errorMsg = "Failed to create A Record for: " + fqdn;
	            	updateTask(errorMsg, true, task, FaultReport.FAULT.DNS.toString(), result);
	            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.DNS.toString());
	            	LOG.ERROR(null, errorMsg);
	            	response.setResult(false);
	            	response.setFaultMessage(faultMsg);
	            	response.setFaultCode(FaultReport.FAULT.DNS.toString());
	            	StateServerUtil.changeHealthAndHealthStatus(assetid,ctx,jsonInput,"Failed to create A record for lom FQDN: "+fqdn);
	            	return response;
	            }
	            response.setResult(true);
	            task.updateStatus(JobStatusEnum.EXECUTING, "Update DNS stage completed.");
	            
	            //dual write for sddz dns - update
				try {
					boolean needDualWrite = result.containsKey(JobConstants.SDDZ_DUALWRITE) && result.getBoolean(JobConstants.SDDZ_DUALWRITE);
	            	if(needDualWrite) {
	            		if(PaasContext.getBooleanProperty("dns.sddz.dualwrite", false)) {
	            			DnsSddzClient.UpdateARecStatus status2 = DnsSddzClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);
    						if(status2 == DnsSddzClient.UpdateARecStatus.SUCCESS){
    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz Successfully updated DNS for: "+assetid+" with FQDN: "+fqdn);
    						}else if (status2 == DnsSddzClient.UpdateARecStatus.CNAME_EXISTS) {
    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz CName record exists for: " + fqdn);
    							CNameRecord cnameRec = DnsSddzClient.getInstance().getCNamebyFQDN(fqdn);
    							if (cnameRec != null && cnameRec.canonicalName != null) {
    								if(DnsSddzClient.getInstance().deleteCNameRecord(fqdn, cnameRec.canonicalName)) {
    									DnsSddzClient.getInstance().updateForwardDnsRecord(fqdn, dhcpLomIp);
    								}
    							}
    						}else {
    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz failure updating DNS entry for LOM fqdn (" +fqdn+")");		    								
    						}	    					
	            		}
	            	}
				}catch(Exception e) {
					task.updateStatus(JobStatusEnum.EXECUTING, "sddz exception updating DNS entry for LOM fqdn/ip (" +fqdn+"/"+dhcpLomIp+"). "+e.getMessage());
				}
	            
	            
	            return response;
			
		}

		
		private String getAttribute(final String key, final JSONObject jsonInput, 
				final JSONObject taskResult) {
			if (jsonInput.containsKey(key)) {
				return jsonInput.getString(key);
			}
			if (taskResult.containsKey(key)) {
				return taskResult.getString(key);
			}
			return null;
		}

		 public static boolean findDeleteCNameRecord (String fqdn) {
				
	        	CNameRecord cnameRec = DnsClient.getInstance().getCNamebyFQDN(fqdn);
			
	        	if (cnameRec == null || cnameRec.canonicalName == null) {
	        		LOG.ERROR(fqdn, "Unable to find CName for fqdn: "+fqdn+(cnameRec!=null?cnameRec.toString():""));
	        		return false;
	        	}
			
	        	if (!DnsClient.getInstance().deleteCNameRecord(fqdn, cnameRec.canonicalName)) {
	        		LOG.ERROR(fqdn, "Failed to delete CName for: "+fqdn+" "+cnameRec.toString());
	        		return false;
	        	}
			
	        	return true;
	        }
		 
		private void createLomRelationships(String lomip, String assetid, String fqdn, String mac, String user) throws Exception{
			//Node lom to asset
			//Node lom to interface
			//Node lom to fqdn
			LOG.DEBUG(CreateLomNodeTask.class, "Reached create lom relationships part");
			StateUpdate.createNodeLomtoAssetRelationship(lomip, assetid, mac, user);
			if (PaasContext.getBooleanProperty("odb.enable", true)) {
				StateUpdate.createLomInterfaceConfiguredOnNodeRelationship(lomip, mac);
				StateUpdate.createFQDNReferstoNodeLomRelationship(fqdn, lomip);
				StateUpdate.updateFQDNAttributeonNodeLom(fqdn, lomip);
			}

		}
		
		public static void updateBMCAttribute(String user, String rack, 
				String asset, String dhcpip) {

			try{
				EntityResult assetEntity = StateServer.getInstance().asset(rack, asset, SOURCE.DEFAULT);
				String bmc = assetEntity.getTotalNum() == 1 ? assetEntity.getSingle().get("bmc") : null;

				if (bmc == null) {
					return;
				} else{
					JsonElement bmcDetails = new JsonParser().parse(bmc);
					JsonObject bmcJson = bmcDetails == null ? null : bmcDetails.getAsJsonObject();
					if(bmcJson!=null){
						bmcJson.addProperty("bmc_ipaddress",dhcpip);
						bmc = bmcJson.toString();
						StateUpdate.updateBMCDetails(asset, bmc,
								user, "Create LOM workflow for " + asset);
					}
				}

			} catch(Exception e) {
				LOG.WARN(CreateLomNodeTask.class, "Unable to update the ip address in the bmc attribute on the asset");

			}
		}
		
		public static void sddzUpdateBMCAttribute(String user, String rack, 
				String asset, String dhcpip) {

			try{
				EntityResult assetEntity = StateServer.getInstance().sddzAsset(rack, asset, SOURCE.DEFAULT);
				String bmc = assetEntity.getTotalNum() == 1 ? assetEntity.getSingle().get("bmc") : null;

				if (bmc == null) {
					return;
				} else{
					JsonElement bmcDetails = new JsonParser().parse(bmc);
					JsonObject bmcJson = bmcDetails == null ? null : bmcDetails.getAsJsonObject();
					if(bmcJson!=null){
						bmcJson.addProperty("bmc_ipaddress",dhcpip);
						bmc = bmcJson.toString();
						StateUpdate.sddzUpdateBMCDetails(asset, bmc,
								user, "Create LOM workflow for " + asset);
					}
				}

			} catch(Exception e) {
				LOG.WARN(CreateLomNodeTask.class, "sddz Unable to update the ip address in the bmc attribute on the asset");

			}
		}
		
		 private void updateTask (String message, boolean failed, TaskStatusData task, String action, JSONObject result) throws JobException {
				
		     	if (task == null) {
		     		return;
		     	}
				
		     	task.setEndTime(new Date());
		     	StatusUpdateData resp = null;
		     	if (failed) {
		     		resp = task.updateStatus(JobStatusEnum.ERROR, message);
		     		task.setAction(action);
		     	} else {
		     		resp = task.updateStatus(JobStatusEnum.EXECUTING, message);
		     	}
				
		     	if(resp != null && message.equalsIgnoreCase(resp.getStatusMessage())){
		     		LOG.INFO(this,"Temporary LOG: Task update succesful."+message);
		     	} else {
		     		LOG.ERROR(this,"Temporary LOG: Task update failed."+message);
		     	}
		     	task.setResult(result);
		     }
		 
		 
		 private boolean cleanuplomDnsAndDhcpRecord(TaskStatusData task,String lomip,String rack,String mfg,String mac,String ethMac,String assetid,JSONObject result,LomNodeCreationResponse response) throws Exception{
			
			EntityResult assets = StateServer.getInstance().assetOnLom(lomip, StateServer.SOURCE.DEFAULT);
			boolean removeDns = true;
			String anotherAsset = "";
			if(null != assets && assets.getTotalNum() != 0){
				for(Entity asset : assets.getResult()){
					String assetName = asset.getName();
					if(!assetName.equalsIgnoreCase(assetid)){
						anotherAsset = assetName;
						removeDns = false;
						break;
					}
				}
			}
			
			List<Entity> lomFqdns = StateServer.getInstance().fqdnOnLom(lomip,StateServer.SOURCE.DEFAULT);
			String fqdnToRemove = "";
			if(removeDns){
				//Lom not used by any asset
				if(lomFqdns!= null && lomFqdns.size() == 1){
					fqdnToRemove = lomFqdns.get(0).getName();
					LOG.DEBUG(this, "Attempting to delete lom fqdn from odb and dns");
					if(null != DnsClient.getInstance().getForwardDnsRecord(fqdnToRemove)){
						if(DnsClient.getInstance().removeDns(fqdnToRemove, lomip)){
							task.updateStatus(JobStatusEnum.EXECUTING, "Removed DNS entry for old LOM fqdn (" +fqdnToRemove+")");
						}else{
							task.setEndTime(new Date());
							task.setAction(FaultReport.FAULT.DNS.toString());
							task.updateStatus(JobStatusEnum.ERROR, 
									"Failure removing LOM DNS entry: " + fqdnToRemove);
							task.setResult(result);
							response.setResult(false);
							response.setFaultCode(FaultReport.FAULT.DNS.toString());
							return false;

						}
					}
					
					//dual write for sddz dns - remove
					try {
						boolean needDualWrite = result.containsKey(JobConstants.SDDZ_DUALWRITE) && result.getBoolean(JobConstants.SDDZ_DUALWRITE);
		            	if(needDualWrite) {
		            		if(PaasContext.getBooleanProperty("dns.sddz.dualwrite", false)) {
		            			if(null != DnsSddzClient.getInstance().getForwardDnsRecord(fqdnToRemove)){
		    						if(DnsSddzClient.getInstance().removeDns(fqdnToRemove, lomip)){
		    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz Removed DNS entry for old LOM fqdn (" +fqdnToRemove+")");
		    						}else{
		    							task.updateStatus(JobStatusEnum.EXECUTING, "sddz failure removing DNS entry for old LOM fqdn (" +fqdnToRemove+")");		    								
		    						}
		    					}
		            		}
		            	}
					}catch(Exception e) {
						task.updateStatus(JobStatusEnum.EXECUTING, "sddz exception removing DNS entry for old LOM fqdn (" +fqdnToRemove+"). "+e.getMessage());
					}
					
				}
				
			}else{
				task.updateStatus(JobStatusEnum.EXECUTING, "should not delete fqdn from dns as asset:"+anotherAsset+" still use the old lom");
			}
			
			BMC bmc = new BMC(rack, assetid, mfg, mac, ethMac,lomip, lomip, fqdnToRemove);
			// should remove old dhcp record with old lomip
			bmc.setLomIp(lomip);
			bmc.setLomfqdn(fqdnToRemove);
			if(StringUtils.isNotBlank(fqdnToRemove)){
				if(!bmc.removeDHCP(fqdnToRemove)){
					if(StringUtils.isNotBlank(bmc.getSpcEndPoint())){
						if(!DHCPSPCIntegrationService.getInstance().deleteReservation(null, bmc, bmc.getMAC())){
							task.setEndTime(new Date());
							task.setAction(FaultReport.FAULT.DHCP.toString());
							task.updateStatus(JobStatusEnum.ERROR, 
									"Failure removed old LOM DHCP entry: " + bmc.getLOMFQDN());
							task.setResult(result);
							response.setResult(false);
							response.setFaultCode(FaultReport.FAULT.DHCP.toString());
							return false;
						}
					}
				}
				task.updateStatus(JobStatusEnum.EXECUTING, 
						"Removed DHCP entry for old LOM");

			}
			// try to reset old lom if not used any more
			if(removeDns){
				boolean isReset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCRESET));
				 if (!isReset) {
					task.updateStatus(JobStatusEnum.EXECUTING, 
							"Failure doing bmc reset.");
				} else {
					task.updateStatus(JobStatusEnum.EXECUTING, 
							"BMC reset performed.");
				}
			}
			response.setResult(true);
			return true;
			
		}
		 
		 /**
		  * determine whether lomip retrieve from dhcp is available to use
		  * @param dhcpLomip
		  */
		 
		 public String nodelomCreationPrepare(BMC bmc, TaskStatusData task){
			 
			String mac = bmc.getMAC();
			String dhcpLomIp = bmc.getLOMIP();
			String duplictionMac = "";
			try {
				String macResult = bmc.bmcMacAddressCheck(null,false);
				if(StringUtils.isNotBlank(macResult) && Validator.isMacAddress(macResult)){
					macResult = macResult.toUpperCase();
					if(mac.equalsIgnoreCase(macResult)){
						LOG.INFO(this, "lan print result:"+macResult+",matched with current mac: "+mac);
						task.updateStatus(JobStatusEnum.EXECUTING, "lom ip is valid :"+"["+dhcpLomIp+":"+ macResult+"]");
						return dhcpLomIp;
					}else{
						LOG.INFO(this, "lan print result:"+macResult+",not matched with current mac: "+mac);
						duplictionMac = macResult;
						task.updateStatus(JobStatusEnum.EXECUTING, "reverse check show lom ip bounding to another mac  ["+dhcpLomIp+":"+macResult+"]");
						try {
							String oldDhcpRecord = DHCPSPCIntegrationService.getInstance().searchHRFirst(bmc, mac);
							JSONObject dhcpResJSONObject = null;
							if(StringUtils.isNotBlank(oldDhcpRecord)){
								try {
									dhcpResJSONObject = JSONObject.fromObject(oldDhcpRecord);
								} catch (Exception ignore) {}
								if(null != dhcpResJSONObject){
									if (dhcpResJSONObject.containsKey("mac") && dhcpResJSONObject.containsKey("ip") && dhcpResJSONObject.containsKey("hostname") && !(dhcpResJSONObject.containsKey("islease") && dhcpResJSONObject.getBoolean("islease")==true)) {
										LOG.INFO(this, "old reservation found for mac ("+dhcpResJSONObject.getString("hostname")+","+bmc.getMAC()+")");
										String reservationIp = dhcpResJSONObject.getString("ip");
										String reservationFqdn = dhcpResJSONObject.getString("hostname");
										String reservationMac = dhcpResJSONObject.getString("mac");
										if(StringUtils.equalsIgnoreCase(mac, reservationMac)){
											LOG.INFO(this, "invalid DHCP entry found : ("+reservationFqdn+","+reservationMac+","+reservationIp+") ,need to be removed");
											
											task.updateStatus(JobStatusEnum.EXECUTING, "DHCP entry found : ("+reservationFqdn+","+mac+","+reservationIp+") ,need to be removed as entry changed");
											bmc.setLomfqdn(reservationFqdn);
											String subnet = DHCPSPCIntegrationService.findSubnetByIp(reservationIp);	
											if(!DHCPSPCIntegrationService.getInstance().deleteReservation(subnet, bmc, bmc.getMAC())){
												if(!bmc.removeDHCP(reservationFqdn)){
													task.updateStatus(JobStatusEnum.EXECUTING, "Fail to remove old DHCP entry of mac: "+mac);
												}else{
													task.updateStatus(JobStatusEnum.EXECUTING, "Removed invalid DHCP entry of mac: "+mac);
												}
											}else{
												task.updateStatus(JobStatusEnum.EXECUTING, "Removed invalid DHCP entry of mac: "+mac);
											}
										}
									}
								}else{
									task.updateStatus(JobStatusEnum.EXECUTING, "DHCP entry search response:"+oldDhcpRecord);
								}
							}
							
							if(bmcResetToRegainLomIp(bmc, false)){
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
								if(StringUtils.isNotBlank(newLomIp) && !newLomIp.equalsIgnoreCase(dhcpLomIp)){
									task.updateStatus(JobStatusEnum.EXECUTING, "valid lom ip :"+newLomIp);
									return newLomIp;
								}else if(StringUtils.equalsIgnoreCase(newLomIp, dhcpLomIp)){
									task.updateStatus(JobStatusEnum.EXECUTING, "invalid lom ip :"+newLomIp);
								}
							}
						} catch (Exception e) {
							task.updateStatus(JobStatusEnum.EXECUTING, "DHCP record query result:  "+e.getMessage());
						}
						
					}
				}else{
					if(bmcResetToRegainLomIp(bmc, false)){
						String status = null;
						long currentTime = System.currentTimeMillis()/1000;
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
						if(StringUtils.isNotBlank(newLomIp)){
							return newLomIp;
						}
					}
					return dhcpLomIp;
				}
				
			} catch (Exception e) {
				LOG.ERROR(this, "exception happens when perpare nodelom creation,"+e.getMessage());
			}
			String msg = "invalid lom ip "+dhcpLomIp+" , matched with a different mac :"+duplictionMac+ " in dhcp server ,Fail the job as not able to fix nodelom.";
			task.updateStatus(JobStatusEnum.EXECUTING, msg);
			return null;
		 }
		 
		 
		 public static boolean bmcResetToRegainLomIp(BMC bmc, boolean skipLomIp){
			 EntityResult result = StateServer.getInstance().nodeServerLogicalOnAsset(bmc.getAssetId(), SOURCE.CMS);
			 String command = "";
			 try {
				 if(null != result && result.getTotalNum() == 1){
						Entity nodeServer = result.getSingle();
						String nodeServerFqdn = nodeServer.get(StateConstants.FQDN);
						command = "ipmitool bmc reset cold";
						if(!skipLomIp){
							try{
								String res = bmc.exeCommonIPMICommand("bmc reset cold", 15, 2);
								if(StringUtils.containsIgnoreCase(res, "Sent cold reset")){
									return true;
								}
							}catch(Exception ignore){}
						}
						if(StringUtils.isNotBlank(nodeServerFqdn)){
							SSHManager sshManager = SSHManagerUtil.getBMCRestSSHManager(nodeServerFqdn);
							if(null != sshManager){
								SSHResponse response = sshManager.sendCommand("ipmitool lan set 1 ipsrc dhcp", SSH_EXECUTION_TIME_OUT,true);
								response = sshManager.sendCommand(command, SSH_EXECUTION_TIME_OUT,true);
								if(null != response && StringUtils.isNotBlank(response.getResponse())){
									String resBody = response.getResponse();
									LOG.INFO(CreateLomNodeTask.class, "bmc reset response through nodesever:"+resBody);
									if(response.getExitStatus() == 0){
										return true;
									}
								}
								
							}
						}
							
					}
			} catch (Exception ignore) {
				LOG.ERROR(CreateLomNodeTask.class,"exception happens when bmc reset on nodeserver,"+ignore.getMessage());
			}
			try {
				String resBody = bmc.miniosCommand(bmc.getETHMACIP(), "local", "ipmitool lan set 1 ipsrc dhcp", "");
				command = "bmc_reset.sh";
				resBody = bmc.miniosCommand(bmc.getETHMACIP(), "remote", command, "");
				if(StringUtils.isNotBlank(resBody)){
					LOG.INFO(CreateLomNodeTask.class,"bmc reset :"+resBody);
					return true;
				}
			} catch (Exception ignore) {
				LOG.ERROR(CreateLomNodeTask.class, "exception happens when bmc reset through flask,"+ignore.getMessage());
			}
			
			return false;
		 }
		 
	}
	
	private static String getDomain(String rack, String assetId){

		String domain = null;
		EntityResult assetEntity = StateServer.getInstance().asset(rack, assetId, SOURCE.DEFAULT);
		String cos = assetEntity.getTotalNum() == 1 ? assetEntity.getSingle().get("resourcecapability") : null;
//		String location = assetEntity.getTotalNum() == 1 ? assetEntity.getSingle().get("locationcode") : null;
		String tla = StateServerUtil.getRackTLA(rack);
		if( StringUtils.contains(cos, "QA")) {
			//domain = "stratus." + tla + ".qa." + 
			domain = tla + ".qa." + 
                PaasContext.getProperty("dns.domain", "ebay.com");
		} else if(StringUtils.isBlank(cos) || StringUtils.containsIgnoreCase(cos, "Production") 
				|| StringUtils.containsIgnoreCase(cos, "Sandbox") 
				|| StringUtils.containsIgnoreCase(cos, "Secure")) {
			domain = StateServerUtil.getTLADomain(rack, tla);
			//domain = tla + "." + PaasContext.getProperty("dns.domain", "ebay.com");
        }
		return domain;

	}

	private static String getBubble(String mac, String assetId){

		String bubble = null;
		
		int max_retries = 3;
		
		while(max_retries > 0){
			Entity nd = StateServer.getInstance().nodeDeviceByInterface(mac, 
		            StateServer.SOURCE.DEFAULT, assetId);
				if (nd != null) {
					bubble = nd.get("bubble");
				}
				
				Random rand = new Random();
				int sleepTime = rand.nextInt(10);
				try {
					Thread.sleep((sleepTime+1)*1000);
				} catch (InterruptedException e) {
					
				}
				max_retries--;
				if(bubble != null){
					break;
				}
		}
		
		return bubble;
	}
	
    public static Set<String> getBubblesOfAsset(String assetId){
		
		Set<String> bubbles = new HashSet<>();
		int max_retries = 3;
		while(max_retries > 0){
			List<Entity> nds = StateServer.getInstance().nodeDeviceByAsset(StateServer.SOURCE.DEFAULT, assetId);
				if (nds != null) {
					for(Entity nd: nds){
						bubbles.add(nd.getName());
					}
				}
				
				Random rand = new Random();
				int sleepTime = rand.nextInt(10);
				try {
					Thread.sleep((sleepTime+1)*1000);
				} catch (InterruptedException e) {
					
				}
				max_retries--;
				if(!bubbles.isEmpty()){
					break;
				}
		}
		
		return bubbles;
    }
	
    /**
     * generate lom fqdn based on bubble of eth0 mac in order to solve dual fqdn of nodeserver.Please refer to 
	 * https://wiki.vip.corp.ebay.com/display/CIE/BP%3A+Redefine+BMC+FQDN+Naming+Convention
     * @param task
     * @param user
     * @param rack
     * @param assetId
     * @param ethmac
     * @return
     * @throws Exception
     * @throws ODBException
     */
	public  static String generateFQDN(TaskStatusData task, String user,String rack, String assetId,String ethmac,String existingFqdn, String serial) 
	throws Exception, ODBException{

		String fqdn = null;

		// Derive fqdn from node server if present

		EntityResult ns = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, SOURCE.DEFAULT);
		String bubble = getBubble(ethmac, assetId);
		if (ns != null && ns.getTotalNum() == 1) {
			String nsFqdn = ns.getSingle().get("fqdn");
			if ( nsFqdn != null && StringUtils.containsIgnoreCase(nsFqdn, ".") && needResuseFqdn(nsFqdn, bubble, serial) ) {
				String hostname = nsFqdn.substring(0, nsFqdn.indexOf('.'));
				String domain = nsFqdn.substring(nsFqdn.indexOf('.') + 1, nsFqdn.length());
				// Note: we allow this FQDN to exist in case we're retrying node
				// lom fixup to
				// fix issues such as user credentials
				String mayExistLomFqdn = hostname+"-sp"+"."+domain;
				List<Entity> associatedAssets=  StateServer.getInstance().getAssetsFromLomFQDN(mayExistLomFqdn);
				boolean needRegenerate = false;
				if(null != associatedAssets && !associatedAssets.isEmpty()){
					for(Entity lomasset : associatedAssets){
						if(!StringUtils.equalsIgnoreCase(lomasset.getName(), assetId)){
							needRegenerate = true;
							break;
						}
					}
				}
				if(needRegenerate){
					fqdn = generateFQDNWithBubble(rack,assetId,bubble,ethmac,user);
				}else{
					fqdn = FQDNManager.getInstance().generateFQDN(hostname + "-sp", domain, user, true);
				}
			}else{
				if(StringUtils.isNotBlank(existingFqdn) && needResuseFqdn(existingFqdn, bubble, serial)){
					LOG.INFO(CreateLomNodeTask.class, "keep fqdn "+existingFqdn);
					fqdn = existingFqdn;
				}else{
					LOG.INFO(CreateLomNodeTask.class, "need to re-generate fqdn for asset "+assetId);
					fqdn = generateFQDNWithSerial(rack, assetId, serial);
				}
			}
		} else {

			// Test: Adding delay for CMS updates to propagate, one of the
			// places where most of the bootstrap jobs fail
			Thread.sleep(PaasContext.getIntProperty("cms.consistency.delay", 10) * 1000);
			if(StringUtils.isNotBlank(existingFqdn) && needResuseFqdn(existingFqdn, bubble, serial)){
				LOG.INFO(CreateLomNodeTask.class, "keep fqdn "+existingFqdn);
				fqdn = existingFqdn;
			}else{
				LOG.INFO(CreateLomNodeTask.class, "need to re-generate fqdn for asset "+assetId);
				fqdn = generateFQDNWithSerial(rack, assetId, serial);
			}
			
		}

		if (fqdn == null) {
			throw new Exception("Unable to generate FQDN for lom");
		} else {
			if(task!=null){
				task.updateStatus(JobStatusEnum.EXECUTING, "generated fqdn is " + fqdn);
			}
		}
		String rr = StateServer.getInstance().getRRByAsset(assetId);
		if(PaasContext.isDev() && StringUtils.containsIgnoreCase(rr, "-ISO")) {
			return StringUtils.replace(fqdn, "lvs", "sddz");
		}

		return fqdn;

	}
	
	/**
	 * re-generate lom fqdn when bubble changes to prevent dual nodeserver issue
	 * @param fqdn
	 * @param bubble
	 * @return
	 */
	private static boolean needResuseFqdn(String fqdn,String bubble, String serial){
		
		if(StringUtils.containsIgnoreCase(fqdn, serial)) {
			return true;
		}
		Pattern pattern = Pattern.compile("c-[0-9]{1}[a-z]{3}");
		Matcher matcher = pattern.matcher(fqdn);
		if(matcher.find()){
			String bubbleInNodeServer = fqdn.substring(0,fqdn.indexOf("c-"));
			if(StringUtils.isNotBlank(bubble) && !StringUtils.equalsIgnoreCase(bubbleInNodeServer, bubble)){
				LOG.INFO(CreateLomNodeTask.class,String.format("bubble change from %s to %s", bubbleInNodeServer,bubble));
				return false;
			}
			return true;
		}else{
			LOG.INFO(CreateLomNodeTask.class,String.format("fqdn : %s  not follow traditional name convention,need to regenerate", fqdn));
			return false;
		}
		
	}
	
	private static String generateFQDNWithBubble(String rack,String assetid,String bubble,String ethmac,String user) throws Exception{
		LOG.INFO(CreateLomNodeTask.class, String.format("generate asset %s lom fqdn with bubble %s", assetid,bubble));
		if (bubble == null) {
			throw new ODBException(
					"Unable to retrieve bubble for eth0. Please verify that the data model is complete in CMS/ODB for interface: "
							+ ethmac + " Timestamp: " + (new Date().toString()));
		}

		String domain = getDomain(rack, assetid);
		// this should have created the FQDN object in ODB as well.
		if (domain == null) {
			throw new ODBException(
					"Unable to retrieve domain for FQDN generation. Please verify that the location code and resource capability are properly set for the asset in odb.");
		}
		return FQDNManager.getInstance().generateFQDN(bubble + "c-" + regex, domain, user, false);
	}
	
	private static String generateFQDNWithSerial(String rack, String assetid, String serial) throws Exception{
		String domain = getDomain(rack, assetid);
		// this should have created the FQDN object in ODB as well.
		if (domain == null) {
			throw new ODBException(
					"Unable to retrieve domain for FQDN generation. Please verify that the location code and resource capability are properly set for the asset in odb.");
		}
		String result =  "bmc-"+serial+"."+domain;
		return result;
	}
}
