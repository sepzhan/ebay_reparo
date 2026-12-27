package com.ebay.cloud.reparo.jobs.tasks;

import java.util.*;

import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.register.RegisterAssetContext.Stage;
import com.ebay.cloud.reparo.lcm.LifeCycleManager.AdminStatus;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.net.NOSLookupException;
import com.ebay.cloud.reparo.net.NetDBLookupException;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class AssetNetworkingTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.networking", "NETDB NetworkingTask");

	public static Entity describe() {
		return DescribeUtils.describeStage("NetworkingTask", Entity.NETDB_SERVICE,
				"Read Vlan & Port from NETDB for a given interface mac & update the respective relationships.");
	}

	public final boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		rt.start();
		final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
		try {   		
    		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_NETWORK_INTERFACES);
    		jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
    		
    		//----get the rack switches to use in the netdb port query
    		String rackid = jsonInput.getString(JobConstants.PARENT);
    		boolean isFixNodeLom = StringUtils.containsIgnoreCase(ctx.getJobId().getName(), "FixNodeLomJob");
    		
            Set<String> switches = StateServer.getInstance().getSwitchesByRackid(rackid, StateServer.SOURCE.DEFAULT);
            StringBuilder sb = new StringBuilder();
            String switchlist = StringUtils.substring(switches.toString(), 1, switches.toString().length()-1);
            for (String s : switchlist.split("[\\s,]+")) {
            	sb.append("'" + s + "',");
            }
            String slist = StringUtils.substring(sb.toString(), 0, sb.toString().length()-1);
            LOG.DEBUG(this, "switches list: " + slist);
            jsonResult.put(JobConstants.SWITCH_LIST, slist);
            ctx.setResult(jsonResult);
            //-----

		    TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for update wiri");
                return false;
            }
           
            ArrayList<String> faultyAssets = new ArrayList<String>();
            Set<String> faults = new HashSet<String>();
            String faultMsg = "asset network fix failed";
            String trigger = null;
			try {
				if (ctx!=null && ctx.getJobId()!=null){
	        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	        		String jobOwner = ctx.getJobStateData().getOwner();        		
	        		trigger = jobName+"_"+jobOwner;        		
	        	}
			}catch(Exception ignore) {}
			boolean needPxe = false;
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
					String assetid = task.getId();
                    JSONObject result = (JSONObject) task.getResult();
                    try {
                        JSONArray interfaces = null;
                        if (result.containsKey(JobConstants.NETWORK_INTERFACES) &&
                            (result.get(JobConstants.NETWORK_INTERFACES) instanceof JSONArray)) {
                            interfaces = result.getJSONArray(JobConstants.NETWORK_INTERFACES);
                        }else if(result.containsKey(JobConstants.PAYLOAD) && StringUtils.isNotBlank(result.getString(JobConstants.PAYLOAD))){
                        	ProcessPayload converter = new ProcessPayload(result.getString(JobConstants.PAYLOAD));
    						interfaces = converter.getAssetNetworkInfo();
                        }else{
                        	EntityResult assetresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
                        	SKUReport report = new SKUReport(rackid, assetresult.getSingle());
                        	
                        	String payload = report.loadYamlPayload(report, ctx, trigger);
                        	if(StringUtils.isNotBlank(payload)){
                        		ProcessPayload converter = new ProcessPayload(payload);
        						interfaces = converter.getAssetNetworkInfo();
                        	}
                        }
                        if (interfaces == null) {
                        	if(!isFixNodeLom){
                        		result.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                        		task.setResult(result);
                        		task.setEndTime(new Date());
                        		task.setAction(FaultReport.FAULT.MINIOS.toString());
                        		task.updateStatus(JobStatusEnum.ERROR, "Unable to get assets network information");
    							LOG.ERROR(this, "Unable to get the network information for asset : "+ assetid);
    							faultyAssets.add(assetid);
    							continue;
                        	}else{
                        		interfaces = new JSONArray();
                        		JSONObject spObject = new JSONObject();
                        		EntityResult re = StateServer.getInstance().asset(rackid, assetid, 
                                        StateServer.SOURCE.DEFAULT);
                                if(re!=null && re.getTotalNum()==1){  
	                                Entity asset = re.getSingle();
	                                String bmcmac = asset.get(StateConstants.MAC);
	                                String bmcip = asset.get(StateConstants.BMC_IPADDRESS);
	                                spObject.put(StateConstants.MAC, bmcmac.toUpperCase());
	                                spObject.put(StateConstants.IP, bmcip);
	                                spObject.put(StateConstants.INTERFACE_INDEX, InterfaceTags.sp.name());
	                                if(StringUtils.isNotBlank(bmcmac)&&StringUtils.isNotBlank(bmcip)){
	                                	interfaces.add(spObject);
	                                }
                                }
                                
                        		if(interfaces.size()>0){
                        			ctx.changeJobData(JobStatusEnum.EXECUTING, "Loaded bmc mac from CMS to fixlom as Payload is empty.");
                        		}else{
                        			ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped cms model fix for bmc interface as Payload is empty.");
                        			continue;
                        		}
                        	}
                        	
                    		
						}
						//NoSManager.getInstance().relateIfaceValidPortVlan(result, slist, interfaces, task, ctx.getJobStateData().getOwner());
                        try {
                        	NoSManager.getInstance().relateIfacePortVlan(result, interfaces, task, ctx.getJobStateData().getOwner(),isFixNodeLom);
                        }catch(NOSLookupException e) {
                        	ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception detected: " +e.getMessage()+". Sleep 5 mins to retry.");
                        	Thread.sleep(5*60*1000);
                        	try {
                            	NoSManager.getInstance().relateIfacePortVlan(result, interfaces, task, ctx.getJobStateData().getOwner(),isFixNodeLom);
                            }catch(NOSLookupException e2) {
                            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception detected: "+e2.getMessage()+". Sleep 5 mins to retry the 2nd time.");
                            	Thread.sleep(5*60*1000);
                            	NoSManager.getInstance().relateIfacePortVlan(result, interfaces, task, ctx.getJobStateData().getOwner(),isFixNodeLom);
                            }                        	
                        }
                        
                    } catch (NOSLookupException xe) {  
                    	
                    	boolean needSkip = false;
                    	try {
                    		String jobOwner = ctx.getJobStateData().getOwner();
                    		if (StringUtils.equalsIgnoreCase("_FOREMAN_HOOKS",jobOwner)){        			
                    			needSkip = true;
                    		}
                    	}catch(Exception ignore) {}
                    	
                    	try {
                    		String ns = null;
							try {
								ns = StateServer.getInstance().getNodeServer(assetid, StateServer.SOURCE.DEFAULT);
							} catch (Exception e) {
								needSkip = true;
							}
							if(StringUtils.isNotBlank(ns)) {
								needSkip = true;
							}
							
							EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "server*" + assetid.toUpperCase(), 1, false);	            
				            if (sresult != null && sresult.getResult() != null && sresult.getResult().size()>0) {
				            	needSkip = true;
				            }		                        		
                    	}catch(Exception ignore) {}
                    	     
                        if((!jsonResult.containsKey(JobConstants.RUN_PXE) || !jsonResult.getBoolean(JobConstants.RUN_PXE)) && !needSkip){
                        	ctx.changeJobData(JobStatusEnum.EXECUTING, "Triggering Pxeboot to fix port issue:"+xe.getMessage());
                        	
                        	jsonResult.put(JobConstants.NO_PORT, true);
                            ctx.setResult(jsonResult);
                    		return false;
                        }else {
                        	String tid = null; 
                        	try {
	                        	EntityResponse r = new EntityResponse("asset", assetid, null, null, null);
	                        	Assets.loadAsset(r, rackid.trim(), assetid.trim(), false, false, false);
	                            EntityResult result1 = r.getResult();
	                            Entity asset = result1.getSingle();
	                            if (asset!=null && !asset.hasSingleChild("phy_server")) {
	                            	boolean needOpen = true;
	                            	IndexManager indexManager = IndexManager.getInstance();
	    							EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
	    							if (tresult != null && tresult.getTotalNum() > 0) {
	    								for (Entity ticket : tresult.getResult()) {
	    									if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))) {
	    										needOpen = false;
	    									}
	    								}
	    							}
	    							String rresource = asset.get(StateConstants.RESERVED_RESOURCE);
	    							String healthstatus = asset.get(StateConstants.HEALTHSTATUS);
	    							if(StringUtils.equalsIgnoreCase(rresource, "RR-Eval") || StringUtils.equalsIgnoreCase(healthstatus, "OnProbation") || StringUtils.isBlank(healthstatus)) {
	    								needOpen = false;
	    							}
									String region = StateServerUtil.getRegion(rackid);
									if (StringUtils.isNotBlank(region) && StringUtils.equalsIgnoreCase(region, "SJC01")) {
										needOpen = false;
									}
									if(needOpen && (StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "SUN") || StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "ORACLE"))) {
				                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
			                                    "Not creating new breakfix ticket on manufacturer 'SUN' or 'ORACLE' automatically as the request from DCTS.");
			                			needOpen=false;
				                    }

									if (needOpen) {
										List<Entity> tickets = SnowClient.getService().queryActiveOnboardTicketsByLocation(Validator.getRackLocation(rackid));
										if (tickets != null && !tickets.isEmpty()) {
											needOpen = false;
											LOG.INFO(this, String.format("Skipping new ticket creation as an active onboarding ticket exists for rack: %s", rackid));
										}
									}

	    							if(needOpen) {    								
		                            	String subtype = "WarmCache";
			                            String assettag = asset.get(StateConstants.TAG);
										String cos = asset.get(StateConstants.CLASS_OF_SERVICE);										
										String ip = null;
										String fqdn = null;
										String app = null;									
										String title = "RAJ failed with port/vlan data issue in cms";
										StringBuilder des = new StringBuilder();
										des.append(" Rack:").append(rackid).append("\n").append("Asset:").append(assetid).append("\n");
										if (!StringUtils.isBlank(cos)) {
											des.append("COS: ").append(cos).append("\n");
										}
										if (!StringUtils.isBlank(rresource)) {
											des.append("Resource: ").append(rresource).append("\n");
										}
										if (!StringUtils.isBlank(ip)) {
											des.append("IP: ").append(ip).append("\n");
										}
										if (!StringUtils.isBlank(fqdn)) {
											des.append("Server: ").append(fqdn).append("\n");
										}
										if (!StringUtils.isBlank(app)) {
											des.append("Application: ").append(app).append("\n");
										}
										if (!StringUtils.isBlank(assettag)) {
											des.append("Tag: ").append(assettag).append("\n");
										}
										des.append("After Pxeboot and NOS sync RAJ still failed. "+xe.getMessage()).append("\n");
										String description = des.toString();
			                            TraceAndSnowService traceService = TraceAndSnowService.getService();
					                    tid = traceService.createBreakfix(rackid, assetid, assettag, 
					                        ip, cos, rresource, title, description, BuildTickets.TYPE_BREAKFIX.toString(), subtype, null, app, null, 
					                        null, null, null, null, null);				                    				                    
	    							}
	                            }
	                            if(StringUtils.isNotBlank(tid) && !StringUtils.startsWithIgnoreCase(tid, "Failure creating ticket")) {	                            	
	                            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Created breakfix ticket for it: "+ tid);
	                            	try {
	                            		StateUpdate.setHealthstatus(assetid,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "flip to maintenance, ticket opened in RAJ "+tid);
	                            		ctx.changeJobData(JobStatusEnum.EXECUTING, "set health status to Maintenance");
	                            		Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
	                                            StateServer.SOURCE.DEFAULT).getFirst();	                            		
	                            		if(null != nodeServer){
	                            			StateUpdate.setAdminstatus(nodeServer.getName(), AdminStatus.SACHECK.toString(), ctx.getJobStateData().getOwner(), "flip to sacheck, ticket opened in RAJ "+tid);
	                            			ctx.changeJobData(JobStatusEnum.EXECUTING, "set admin status to SACHECK");
	                            		}
	                    			} catch (Exception e) {
	                    				LOG.ERROR(this, String.format("healthstatus %s or admin status %s written failed",StateServerUtil.HEALTHSTATUS.Maintenance.toString(), AdminStatus.SACHECK.toString()));
	                    			}
	    	                    }
	                            
                        	}catch(Exception ignore) {}
                            
                            
                            String createRelationshipsMsg = "Error occured while updating interfaces on asset: " + assetid;
                            LOG.ERROR(this, createRelationshipsMsg);
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.NOS.toString());
                            task.setResult(jsonResult);
                            task.updateStatus(JobStatusEnum.ERROR, 
                                    createRelationshipsMsg +"; "+ xe.getMessage());
                            faultMsg =  createRelationshipsMsg;
                            faultyAssets.add(assetid);
                            faults.add(FaultReport.FAULT.NOS.toString());
                            //StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, "Upserting interfaces task Failed");
		                    
                        }
                        
                     } catch (Exception xe) {
                        String createRelationshipsMsg = "Exception occured while updating interfaces: " + assetid;
                        LOG.ERROR(this, xe, createRelationshipsMsg);
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.PAYLOAD.toString());
                        task.setResult(jsonResult);
                        task.updateStatus(JobStatusEnum.ERROR, 
                            createRelationshipsMsg + xe.getMessage());
                        faultMsg =  createRelationshipsMsg;
                        faultyAssets.add(assetid);
                        faults.add(FaultReport.FAULT.PAYLOAD.toString());
                        //StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, 
                        //    jsonInput, "Upserting interfaces task Failed");
                     }
                } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
                	faultyAssets.add(task.getId());
                } else {
                	continue;
                }
            }
            
            if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
            	//StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
        		ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "Job Failed in asset networking task: "+ faults.toString());
                return false;
            } else {
            	 if (faultyAssets.size() > 0) {
            		 if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "AssetNetworkingTask-Bootstrap") ) {
            			 //TODO: Should we set any fault codes in jsonResult yet?
            			 ctx.setResult(jsonResult);
                         ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed asset networking task. Failed for the following assets "+ faultyAssets.toString());
            			 return true;
            		 } else {
                 		 ctx.setResult(jsonResult);
                         ctx.changeJobData(JobStatusEnum.ERROR, "Failed in asset networking task. List of assets that failed: " + faultyAssets.toString());
                 		return false;
            		 }
                 } else {
                 	 ctx.setResult(jsonResult);
                 	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Completed asset networking task.");
                     return true;
                 }
            }
		} catch (Throwable t) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETDB.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.ERROR, t, "Unexpected exception");
			return false;
		} finally {
			rt.stop();
		}
		
	}
	
}
