package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.nova.PhantomManager;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.nova.NovaManagerExtention;
import com.ebay.cloud.reparo.nova.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class NotifyPostRestartTask {
    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.NotifyPostRestartTask", "NOTIFY_POST_RESTART");

    public static Entity describe() {
        return DescribeUtils.describeStage("NotifyPostRestartTask", Entity.JOB_SERVICE, "Post restart of hypervisor check if vms are back up and notify vm owners if up.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, false);
            jsonResult.put(JobConstants.STAGE, JobConstants.VALIDATE_AND_NOTIFY);
                 
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Server not found");
                return false;
			}
            
            String fqdn = jsonInput.containsKey(JobConstants.FQDN) ? jsonInput.getString(JobConstants.FQDN) : 
                (jsonResult.containsKey(JobConstants.FQDN) ? jsonResult.getString(JobConstants.FQDN) : target);


			String assetId = jsonInput.containsKey(JobConstants.ID) ? jsonInput.getString(JobConstants.ID) :
					(jsonResult.containsKey(JobConstants.ID) ? jsonResult.getString(JobConstants.ID) : target);
            
            String ip = jsonInput.containsKey(JobConstants.NODE_SERVER_IP) ? jsonInput.getString(JobConstants.NODE_SERVER_IP) : 
                (jsonResult.containsKey(JobConstants.NODE_SERVER_IP) ? jsonResult.getString(JobConstants.NODE_SERVER_IP) : fqdn);
            
            String nodeServer = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : 
                (jsonResult.containsKey(JobConstants.NODE_SERVER) ? jsonResult.getString(JobConstants.NODE_SERVER) : target);

            if (StringUtils.isBlank(nodeServer)) {
                ctx.changeJobData(JobStatusEnum.ERROR, "There is no target available.");
                return false; 
            }
            //Retrieveing ip if it is an FQDN.
            if ((ip == null || !Validator.isIPAddress(ip) ) && fqdn.contains("ebay.com")) {
            	EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
                if (ipResult == null || ipResult.getTotalNum() == 0) {
                	ctx.changeJobData(JobStatusEnum.ERROR, "Unable to retrieve ip from FQDN.");
                	return false;
                }
                ip = ipResult.getFirst().getName();
            }
           
            try {

                LOG.DEBUG(this, "Skip health status changing for the machine if in seeDetail status");
                String healthStatus =  jsonInput.containsKey(JobConstants.HEALTHSTATUS) ? jsonInput.getString(JobConstants.HEALTHSTATUS) :
                    (jsonResult.containsKey(JobConstants.HEALTHSTATUS) ? jsonResult.getString(JobConstants.HEALTHSTATUS) : "");
                if (!StringUtils.equalsIgnoreCase(LifeCycleManager.AssetHealthStatus.seedetail.toString(), healthStatus)) {
                    StateUpdate.setHealthstatus(target, StateServerUtil.HEALTHSTATUS.Healthy.toString(), ctx.getJobStateData().getOwner(),
                            "hypervisor " + fqdn + " is pingnable after fixc3hypervisor, mark asset to be health ");
                }
            	LOG.DEBUG(this, "record lcm status to good after power cycle successfully");
				LCMState newState = LifeCycleManager.getInstance().getLCMState(target,false,false);
				LifeCycleManager.getInstance().saveState(target, newState, "fixc3hypervisor");
				AssetLifeManager.getInstance().addLifeStatus(target, "fixc3hypervisor", Operation.JOB, newState, true, "record lcm status to "+newState.toString()+" when it's pingable from beginning");

				//mark to normal if lcmState is good
				if(LCMState.Good.equals(newState)){
					StateUpdate.setAdminstatus(nodeServer,LifeCycleManager.AdminStatus.NORMAL.toString(),ctx.getJobStateData().getOwner(),"");
				}
            } catch (Exception e) {
				LOG.DEBUG(this, e,"record lcm status error in fixc3hypervisor for "+fqdn);
			}
            jsonInput.put(StateConstants.PINGSTATUS, true);
            
            try {
            	boolean pingable = false;

				//Find the tenants residing on this hypervisor
				List<Entity> tenants = NotifyPostRestartTask.getTenants(fqdn);
				String bcc = StringUtils.isNotBlank(PaasContext.getProperty("email.notify.bcc"))?PaasContext.getProperty("email.notify.bcc"):"lege@ebay.com";

				//get region info
				String hvregion = PhantomManager.getInstance().hypervisorInfo(fqdn).getAz();
				if (org.apache.commons.lang.StringUtils.isBlank(hvregion)) {
					hvregion = StateServer.getInstance().getAZThroughVCluster(assetId);
				}
				hvregion = hvregion.toLowerCase();
				ctx.changeJobData(JobStatusEnum.EXECUTING, "NotifyPostRestartTask : "+fqdn+" is found in region "+hvregion);
				// NovaRegionInfoExtention regionInfo = NovaManagerExtention.getInstance().getRegionInfo(hvregion);
				// regionInfo.refreshToken();
				
				if (tenants != null && tenants.size() > 0){
					for(Entity tenant: tenants) {
						try{
							String user = null;
							String kvmfqdn = tenant.contains("kvmfqdn") ? (tenant.get("kvmfqdn").equalsIgnoreCase("null")?null:tenant.get("kvmfqdn")):null;
							String kvmip = tenant.contains("ipaddress") ? (tenant.get("ipaddress").equalsIgnoreCase("null")?null:tenant.get("ipaddress")):null;
							String uuid = tenant.contains("id")?(tenant.get("id").equalsIgnoreCase("null")?null:tenant.get("id")):null;
							String zone = tenant.contains(StateConstants.ZONE)?tenant.get(StateConstants.ZONE):null;
							String region = tenant.contains(StateConstants.REGION)?tenant.get(StateConstants.REGION):null;

							/*
							Boolean needToRestart = false;
							JSONObject showResult = regionInfo.getNovaShowResult(uuid,regionInfo.getToken());
							if(showResult!=null){
								String vmtaskStatus = regionInfo.getNovaVMTaskStatusFromJSONObject(showResult);
								String vmStatus = regionInfo.getNovaVMStatusFromJSONObject(showResult);
								if(StringUtils.equalsIgnoreCase(vmStatus,"active") && StringUtils.isBlank(vmtaskStatus)){
									//restart vm only when the vm's previous status is active and no other task on going
									needToRestart = true;
								}
							}
							*/
							
							if (StringUtils.isBlank(kvmip)){
								kvmip = tenant.getName();
							}
							
							if (StringUtils.isBlank(kvmfqdn) && StringUtils.isNotBlank(kvmip)){
								EntityResult tenantEntity = StateServer.getInstance().nodeServer(kvmip, SOURCE.DEFAULT);
								if (tenantEntity != null && tenantEntity.getTotalNum() == 1){
									kvmfqdn = tenantEntity.getSingle().get(StateConstants.FQDN);
								}
							} 
							
							if(StringUtils.isBlank(region)){
								region = StateServerUtil.getFQDNTLA(fqdn);
							}
							
							if(tenant.contains("username")){
								user = tenant.get("username");
							} else if (tenant.contains("user_name")){
								user = tenant.get("user_name");
							} else {
								LOG.INFO(this, "No user info for this tenant skipping: " +kvmfqdn);
								 ctx.changeJobData(JobStatusEnum.EXECUTING, "No user info for this vm to notify "+kvmfqdn);
								 continue;
							}
							
							pingable = NetworkUtil.ping(kvmfqdn);

							/*
							if(!pingable && needToRestart){
								try{
									NovaManager.getInstance().rebootServer(region, zone, uuid);
									ctx.changeJobData(JobStatusEnum.EXECUTING,
											"Nova reboot for " + kvmfqdn + " succeeded");
									//Sleep 50 seconds after reboot vm
									Thread.sleep(50000);
									pingable = NetworkUtil.ping(kvmfqdn, 3);
								} catch(Exception e){
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed rebooting vm via nova region: "+region+" zone: "+zone+" uuidL "+uuid);
								}
							}
							*/
							
							//notify vm user no matter pingable
							
							if(user != null || !StringUtils.equalsIgnoreCase("null", user)){
								//Send notifications
								if( user.startsWith("_")){
									LOG.INFO(this, kvmfqdn+ ":  Owned by service account");
									if(ctx.isDryRun())  {
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Dry run: "+kvmfqdn+": Owned by service account: "+user);
									} else {
										EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), kvmfqdn, 5, false);
					                    if (sresult != null && sresult.getResult() != null) {
					                        for (Entity s : sresult.getResult()) {
					                            if (IndexManager.INSTANCE.equals(s.getType())) {
					                            	String instanceid = URLDecoder.decode(s.get(StateConstants.INSTANCE_ID), "UTF-8");
					                            	StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
					                                EntityResult result = stateApp.serviceInstance(instanceid); 
					                                Entity instance = result.getSingle();
					                                String appService = instance.get(StateConstants.APPSERVICE_ID);
					                                Entity appsvc = StateSearch.getAppServiceDetails(appService);
					                                
					                                boolean isV3 = false;
					                                if (StateConstants.MANAGEDBY_PaaS.equalsIgnoreCase(s.get(StateConstants.MANAGEDBY))) {
					                                	isV3 = false;
					                                	String email = EmailNotifyUtil.getEmail(s, appsvc.get(StateConstants.ODB_ID), isV3);
					                                	if(pingable){
					                                		LOG.INFO(this, "Notified: "+email+" that vm: "+kvmfqdn+" is back up. Owned by service account: "+user);
					                                		EmailNotify.notifyVMUp(kvmfqdn, kvmip, uuid, appService, region, email, null,bcc);
					                                	}else{
					                                		LOG.INFO(this, "Notified: "+email+" that vm: "+kvmfqdn+" is not back up after hypervisor restarted succesfull and vm reboot. Owned by service account: "+user);
					                                		EmailNotify.notifyVMCannotRecover(kvmfqdn, kvmip, uuid, appService, region, email, null,bcc);
					                                	}
					                                } else if ("Production".equalsIgnoreCase(s.get(StateConstants.CLASS_OF_SERVICE)) && 
					                                        StringUtils.isNotEmpty(s.get(StateConstants.NUGGET)) && 
					                                        StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(s.get(StateConstants.MANAGEDBY)) && 
					                                    CLAWManager.getInstance().hasNugget(s.get(StateConstants.NUGGET))) {
					                                	isV3 = true;
					                                	String email = EmailNotifyUtil.getEmail(s, appsvc.get(StateConstants.ODB_ID), isV3);
					                                	if(pingable){
					                                		LOG.INFO(this, "Notified: "+email+" that vm: "+kvmfqdn+" is back up. Owned by service account: "+user);
					                                		EmailNotify.notifyVMUp(kvmfqdn, kvmip, uuid, appService, region, email, null,bcc);
					                                	}else{
					                                		LOG.INFO(this, "Notified: "+email+" that vm: "+kvmfqdn+" is not back up after hypervisor restarted succesfull and vm reboot. Owned by service account: "+user);
					                                		EmailNotify.notifyVMCannotRecover(kvmfqdn, kvmip, uuid, appService, region, email, null,bcc);
					                                	}
					                                	
					                                } else {
					                                	LOG.INFO(this, "Skipping user notification for vm: "+kvmfqdn+": Owned by service account: "+user);
					                                }				                                
					                            }
					                        }
					                    }
									}
									continue;
								}
								String emailList = user.contains("ebay.com")?user:user+"@ebay.com";
								try{
									if(!ctx.isDryRun()) {
										
										//StackStashManager m=StackStashManager.getInstance();
										Entity e = null; //m.getNovaInstanceByFqdn(kvmfqdn);
										String cc = null;
										if(null != e){
											cc = e.get(StateConstants.TENATNS_EMAILS_CC);
										}
										String appName = "";
										EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+kvmip, 1, false);
							            Entity instance = result.getSingle();
							            if (instance != null) {
							            	appName = URLDecoder.decode(instance.get(StateConstants.APPSERVICE_ID));
							            }
							            if(pingable){
							            	LOG.INFO(this, "Notified user: "+emailList+" and cc'ed to: "+cc+" that vm: "+kvmfqdn+" is back up.");
							            	EmailNotify.notifyVMUp(kvmfqdn, kvmip, uuid, appName, region, emailList, cc,bcc);
											
							            }else{
							            	LOG.INFO(this, "Notified user: "+emailList+" and cc'ed to: "+cc+" that vm: "+kvmfqdn+" is not back up.");
	                                		EmailNotify.notifyVMCannotRecover(kvmfqdn, kvmip, uuid, appName, region, emailList, cc,bcc);
							            }
										
									} else {
										LOG.INFO(this, "Dry run:  Notified user: "+emailList+" for up vm: "+kvmfqdn);
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Dry run: Notified user: "+emailList+" for up vm: "+kvmfqdn);
									}
								} catch (Exception e) {
									LOG.ERROR(this, e, "Failed sending email notification to the users: "+emailList);
								}
							} else {
								LOG.INFO(this, "User info EMPTY skipping email notification for up vm: "+kvmfqdn);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "User info EMPTY skipping email notification for vm: "+kvmfqdn+ " coming back up after restart.");
							}
							
						} catch(Exception e) {
							LOG.ERROR(this, e, "Could not send notification for tenant: "+tenant.getName());
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed retrieving tenant info and notification -" +tenant.getName());
						}
					}
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified users of vms back up after hypervisor succesfully restarted.");
					
				} else {
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "No tenants to notify. Completing the job.");
				}
				return true;
			
            } catch (Exception xe) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Failed validating server and notifying users. "+xe.getMessage());
                return false;
            } 
            } finally {
            rt.stop();
        }
        
    }

	public static List<Entity> getTenants(String fqdn) {
		List<Entity> tenants = new ArrayList<Entity>();
		 SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TYPEAHEAD_INDEX);
	        if (sindex != null && sindex.getList() != null) {
	            for (Entity entity: sindex.getList()) {
	            	try{
	            		 if (!IndexManager.KVM.equals(entity.getType())) {
			                    continue;
			                }
			                if(entity.get("servername").equalsIgnoreCase(fqdn)){
			                	tenants.add(entity);
			                }
	            	}catch(Exception e){
	            		LOG.ERROR(NotifyPostRestartTask.class, e, "Failed retrieving tenant information for  - "+fqdn);
	            	}
	            }
	        }
	        return tenants;
	            
	}
}
