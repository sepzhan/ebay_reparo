package com.ebay.cloud.reparo.jobs.tasks;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;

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

public class NotifyRebootFailureTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.NotifyPostRestartTask", "NOTIFY_POST_RESTART");

	public static Entity describe() {
		return DescribeUtils.describeStage("NotifyRebootFailureTask", Entity.JOB_SERVICE, "Notify vm owners that hypervisor reboot failed, so proceeding with remediation.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();

			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, false);

			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Server not found");
				return false;
			}

			String fqdn = jsonInput.containsKey(JobConstants.FQDN) ? jsonInput.getString(JobConstants.FQDN) :
					(jsonResult.containsKey(JobConstants.FQDN) ? jsonResult.getString(JobConstants.FQDN) : target);

			String ip = jsonInput.containsKey(JobConstants.NODE_SERVER_IP) ? jsonInput.getString(JobConstants.NODE_SERVER_IP) :
					(jsonResult.containsKey(JobConstants.NODE_SERVER_IP) ? jsonResult.getString(JobConstants.NODE_SERVER_IP) : fqdn);

			String nodeServer = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) :
					(jsonResult.containsKey(JobConstants.NODE_SERVER) ? jsonResult.getString(JobConstants.NODE_SERVER) : target);

			String healthStatus =  jsonInput.containsKey(JobConstants.HEALTHSTATUS) ? jsonInput.getString(JobConstants.HEALTHSTATUS) :
					(jsonResult.containsKey(JobConstants.HEALTHSTATUS) ? jsonResult.getString(JobConstants.HEALTHSTATUS) : "");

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

			LOG.DEBUG(this, "record lcm status to down after failed to power cycle");
			try {
				LOG.DEBUG(this, "Skip health status changing for the machine in seeDetail status");
				/*if (!StringUtils.equalsIgnoreCase(LifeCycleManager.AssetHealthStatus.seedetail.toString(), healthStatus)) {
					StateUpdate.setHealthstatus(target, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(),
							"hypervisor " + fqdn + " is still not unpingnable after fixc3hypervisor, mark asset to be  maintenance ");
				}*/
				LCMState newState = LifeCycleManager.getInstance().getLCMState(target,false,false);
				LifeCycleManager.getInstance().saveState(target, newState, "fixc3hypervisor");
				AssetLifeManager.getInstance().addLifeStatus(target, "fixc3hypervisor", Operation.JOB, newState, true, "record lcm status to down after failed to power cycle");
				//update cms userdata if lcmState is different with old data
			} catch (Exception e) {
				LOG.DEBUG(this, e,"record lcm status error in fixc3hypervisor for "+fqdn);
			}
			if(jsonResult.containsKey(JobConstants.REMEDIATE_C3_HYPERVISOR_SKIP_NOTIFICATION) && jsonResult.getBoolean(JobConstants.REMEDIATE_C3_HYPERVISOR_SKIP_NOTIFICATION)){
				ctx.changeJobData(JobStatusEnum.EXECUTING, "skip notify end users as already notified");
				return true;
			}else{
				JSONObject userData = StateServer.getInstance().getReparoUserData(target);
				if(null == userData){
					userData = new JSONObject();
				}
				JSONObject fixc3FailureNotification = null;
				try {
					fixc3FailureNotification = userData.getJSONObject("fixc3FailureNotification");
				} catch(Exception e) {

				}
				if(null == fixc3FailureNotification || fixc3FailureNotification.isNullObject()){
					LOG.INFO(this, "null object of notification");
					fixc3FailureNotification = new JSONObject();
				}
				fixc3FailureNotification.put("notification_time", System.currentTimeMillis()/1000);
				userData.put("fixc3FailureNotification", fixc3FailureNotification);
				StateUpdate.setReparoUserData(target, userData, "reparo_admin", "Set lastest failure notification of fixc3hypervisor");
			}
			try {
				//Find the tenants residing on this hypervisor
				List<Entity> tenants = NotifyRebootFailureTask.getTenants(fqdn);
				String bcc = StringUtils.isNotBlank(PaasContext.getProperty("email.notify.bcc"))?PaasContext.getProperty("email.notify.bcc"):"lege@ebay.com";

				if (tenants != null && tenants.size() > 0){
					for(Entity tenant: tenants) {
						try{
							String user = null;
							String kvmfqdn = tenant.contains("kvmfqdn") ? (tenant.get("kvmfqdn").equalsIgnoreCase("null")?null:tenant.get("kvmfqdn")):null;
							String kvmip = tenant.contains("ipaddress") ? (tenant.get("ipaddress").equalsIgnoreCase("null")?null:tenant.get("ipaddress")):null;
							String uuid = tenant.contains("id")?(tenant.get("id").equalsIgnoreCase("null")?null:tenant.get("id")):null;
							String zone = tenant.contains(StateConstants.ZONE)?tenant.get(StateConstants.ZONE):null;
							String region = tenant.contains(StateConstants.REGION)?tenant.get(StateConstants.REGION):null;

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
							LOG.DEBUG(this, "reach email notify");
							//-----send notifications that the vm cannot be restored-----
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
														EmailNotify.notifyRebootFailure(kvmfqdn, kvmip, uuid, appService, region,null, email, null,bcc);
														LOG.INFO(this, "Notified: "+email+" that vm: "+kvmfqdn+" cannot be restored. Owned by service account: "+user);
													} else if ("Production".equalsIgnoreCase(s.get(StateConstants.CLASS_OF_SERVICE)) &&
															StringUtils.isNotEmpty(s.get(StateConstants.NUGGET)) &&
															StateConstants.MANAGEDBY_CLAW.equalsIgnoreCase(s.get(StateConstants.MANAGEDBY)) &&
															CLAWManager.getInstance().hasNugget(s.get(StateConstants.NUGGET))) {
														isV3 = true;
														String email = EmailNotifyUtil.getEmail(s, appsvc.get(StateConstants.ODB_ID), isV3);
														EmailNotify.notifyRebootFailure(kvmfqdn, kvmip, uuid, appService, region, null,email,null, bcc);
														LOG.INFO(this, "Notified: "+email+" that vm: "+kvmfqdn+" cannot be restored. Owned by service account: "+user);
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
										LOG.INFO(this, "Notified user: "+emailList+" and cc'ed to: "+cc+" that vm: "+kvmfqdn+" cannot be restored.");
										EmailNotify.notifyRebootFailure(kvmfqdn, kvmip, uuid, appName, region, null,emailList, cc,bcc);

									} else {
										LOG.INFO(this, "Dry run:  Notified user: "+emailList+" for down vm: "+kvmfqdn);
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Dry run: Notified user: "+emailList+" for down vm: "+kvmfqdn);
									}
								} catch (Exception e) {
									LOG.ERROR(this, e, "Failed sending email notification to the users: "+emailList);
								}
							} else {
								LOG.INFO(this, "User info EMPTY skipping email notification for down vm: "+kvmfqdn);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "User info EMPTY skipping email notification for vm: "+kvmfqdn+ " which could not be restored.");
							}//-------------				

						} catch(Exception e) {
							LOG.ERROR(this, e, "Could not send notification for tenant: "+tenant.getName());
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed retrieving tenant info and notification -" +tenant.getName());
						}
					}
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Notified users of down vms, after hypervisor reboot failure.");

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
					LOG.ERROR(NotifyRebootFailureTask.class, e, "Failed retrieving tenant information for  - "+fqdn);
				}
			}
		}
		return tenants;

	}
}
