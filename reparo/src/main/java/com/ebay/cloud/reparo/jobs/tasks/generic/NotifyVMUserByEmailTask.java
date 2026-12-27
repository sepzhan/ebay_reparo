package com.ebay.cloud.reparo.jobs.tasks.generic;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.EmailNotifyUtil;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class NotifyVMUserByEmailTask {
	private String template;
    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.Tasks.C3.NotifyVMUserByEmailTask", 
    		"JobsManager.Tasks.C3.NotifyVMUserByEmailTask");

    public static Entity describe() {
        return DescribeUtils.describeStage(NotifyVMUserByEmailTask.class.getName(), 
        		Entity.JOB_SERVICE,
        		"Notify VMUser with emails");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.VALIDATE_AND_NOTIFY);
                 
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Server not found");
                return false;
			}
            
            final String tplPath = template;
            if (StringUtils.isBlank(tplPath)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Not Email Template defined.");
                return false;
			}
            
            String fqdn = jsonInput.containsKey(JobConstants.FQDN) ? jsonInput.getString(JobConstants.FQDN) : 
                (jsonResult.containsKey(JobConstants.FQDN) ? jsonResult.getString(JobConstants.FQDN) : target);
            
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

				//Find the tenants residing on this hypervisor
				List<Entity> tenants = NotifyVMUserByEmailTask.getTenants(fqdn);
				if (tenants != null && tenants.size() > 0){
					for(Entity tenant: tenants) {
						try{
							String user = null;
							String kvmfqdn = tenant.contains("kvmfqdn") ? (tenant.get("kvmfqdn").equalsIgnoreCase("null")?null:tenant.get("kvmfqdn")):null;
							String kvmip = tenant.contains("ipaddress") ? (tenant.get("ipaddress").equalsIgnoreCase("null")?null:tenant.get("ipaddress")):null;
							String uuid = tenant.contains("id")?(tenant.get("id").equalsIgnoreCase("null")?null:tenant.get("id")):null;
							
							
							
							if (StringUtils.isBlank(kvmip)){
								kvmip = tenant.getName();
							}
							
							if (StringUtils.isBlank(kvmfqdn) && StringUtils.isNotBlank(kvmip)){
								EntityResult tenantEntity = StateServer.getInstance().nodeServer(kvmip, SOURCE.DEFAULT);
								if (tenantEntity != null && tenantEntity.getTotalNum() == 1){
									kvmfqdn = tenantEntity.getSingle().get(StateConstants.FQDN);
								}
							} 
							
							
							String region = StateServerUtil.getFQDNTLA(fqdn);
							
							if(tenant.contains("username")){
								user = tenant.get("username");
							} else if (tenant.contains("user_name")){
								user = tenant.get("user_name");
							} else {
								LOG.INFO(this, "No user info for this tenant skipping: " +kvmfqdn);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "No user info for this vm to notify "+kvmfqdn);
								continue;
							}
							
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
					                                
					                                
					                                String subject = "C3 VM restart notification for "+fqdn;
					                                String message_info = "We are sorry to notify you that your VM will be rebooted due to a requirement to reboot the hypervisor";
					                    			Map<String, String> properties = new HashMap<String, String>();
					                    			properties.put("fqdn", fqdn);
					                    			properties.put("ipaddress", ip);
					                    			properties.put("appName", appService);
					                    			properties.put("subject", subject);
					                    			properties.put("uuid", uuid);
					                    			properties.put("region", region);
					                    			properties.put("message_info", message_info);
					                    			properties.put("title", "C3 VM Restart Notification");
					                    			
					                    			
					                                if (StateConstants.MANAGEDBY_PaaS.equalsIgnoreCase(s.get(StateConstants.MANAGEDBY))) {
					                                	isV3 = false;
					                                	String email = EmailNotifyUtil.getEmail(s, appsvc.get(StateConstants.ODB_ID), isV3);

						                                EmailNotify.notifyByTemplate(tplPath, subject, properties, email, null);
														LOG.INFO(this, "Notified: "+email+" for restarting vm: "+kvmfqdn+". Owned by service account: "+user);
														ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified: "+email+" for restarting vm: "+kvmfqdn+". Owned by service account: "+user);
					                                } else if ("Production".equalsIgnoreCase(s.get(StateConstants.CLASS_OF_SERVICE)) && 
					                                        StringUtils.isNotEmpty(s.get(StateConstants.NUGGET)) && 
					                                        StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(s.get(StateConstants.MANAGEDBY)) && 
					                                    CLAWManager.getInstance().hasNugget(s.get(StateConstants.NUGGET))) {
					                                	isV3 = true;
					                                	String email = EmailNotifyUtil.getEmail(s, appsvc.get(StateConstants.ODB_ID), isV3);
					                                	EmailNotify.notifyByTemplate(tplPath, subject, properties, email, null);
														LOG.INFO(this, "Notified: "+email+" for restarting vm: "+kvmfqdn+". Owned by service account: "+user);
														ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified: "+email+" for restarting vm: "+kvmfqdn+". Owned by service account: "+user);
					                                } else {
					                                	ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipping user notification for vm: "+kvmfqdn+": Owned by service account: "+user);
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
										
										//StackStashManager m = StackStashManager.getInstance();
										Entity e = null; //m.getNovaInstanceByFqdn(kvmfqdn);
										
										String cc;
										if(e != null)
											cc = e.get(StateConstants.TENATNS_EMAILS_CC);
										else
											cc = null;
										String appName = "";
										EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+kvmip, 1, false);
							            Entity instance = result.getSingle();
							            if (instance != null) {
							            	appName = URLDecoder.decode(instance.get(StateConstants.APPSERVICE_ID));
							            }
							            
		                                String subject = "C3 VM restart notification for "+fqdn;
		                                String message_info = "We are sorry to notify you that your VM will be rebooted due to a requirement to reboot the hypervisor";
		                    			Map<String, String> properties = new HashMap<String, String>();
		                    			properties.put("fqdn", fqdn);
		                    			properties.put("ipaddress", ip);
		                    			properties.put("appName", appName);
		                    			properties.put("subject", subject);
		                    			properties.put("uuid", uuid);
		                    			properties.put("region", region);
		                    			properties.put("message_info", message_info);
		                    			properties.put("title", "C3 VM Restart Notification");

		                    			EmailNotify.notifyByTemplate(tplPath, subject, properties, emailList, null);
										LOG.INFO(this, "Notified user: "+emailList+" and cc'ed to: "+cc+" for down vm: "+kvmfqdn);
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified user: "+emailList+" and cc'ed to: "+cc+ " for down vm: "+kvmfqdn);
									} else {
										LOG.INFO(this, "Dry run:  Notified user: "+emailList+" for down vm: "+kvmfqdn);
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Dry run: Notified user: "+emailList+" for down vm: "+kvmfqdn);
									}
								} catch (Exception e) {
									LOG.ERROR(this, e, "Failed sending email notification to the users: "+emailList);
								}
							} else {
								LOG.INFO(this, "User info EMPTY skipping email notification for down vm: "+kvmfqdn);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "User info EMPTY skipping email notification for down vm: "+kvmfqdn);
							}
						
						} catch(Exception e) {
							LOG.ERROR(this, e, "Could not send notification for tenant: "+tenant.getName());
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed retrieving tenant info and notification -" +tenant.getName());
						}
					}
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified users of down vms.");
					
				} else {
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "No tenants to notify.");
				}
				
				return true;
            } catch (Exception xe) {
            	LOG.ERROR(this, xe,"Error in stage.");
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
	            		LOG.ERROR(NotifyVMUserByEmailTask.class, e, "Failed retrieving tenant information for  - "+fqdn);
	            	}
	            }
	        }
	        return tenants;
	            
	}

	public String getTemplate() {
		return template;
	}

	public void setTemplate(String template) {
		this.template = template;
	}
}
