package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.dns.ARecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.fqdn.DNSException;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask.LomNodeCreationResponse;
import com.ebay.cloud.reparo.jobs.tasks.UnregisterAssetsTask.UnregisterAsset;
import com.ebay.cloud.reparo.payload.Foreman;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.spc.dhcp.DHCPSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateValidate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class UnregisterAssetsTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.UnregisterAssets", "Rollback network configs and delete the CMS model of an asset.");

	public static Entity describe() {
		return DescribeUtils.describeStage("UnregisterAssetsTask",
				Entity.CMS_SERVICE,
				"Remove DHCP and DNS entries and delete the CMS model of the asset(s).");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JobStateData jobStateData = ctx.getJobStateData();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		ExecutorService taskExecutor = Executors.newFixedThreadPool(32);
		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UNREGISTER_ASSET);

		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UNREGISTER_ASSET);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
				ctx.setResult(jsonResult);
				return false;
			}

			String rackid = jsonInput.getString(JobConstants.PARENT);
			String faultMsg = "Bootstrap failed";
			try {
				TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
				if (tasks == null || tasks.length == 0) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, "No assets for unregister");
							return false;
				}
				ArrayList<String> faultyAssets = new ArrayList<String>();
				Set<String> faults = new HashSet<String>();
				List<Future<UnregisterAssetResponse>> futureList = new ArrayList<Future<UnregisterAssetResponse>>();
				List<Callable<UnregisterAssetResponse>> executableTasks = new ArrayList<Callable<UnregisterAssetResponse>>();
				List<String> assets = new ArrayList<String>();
				for (TaskStatusData task : tasks) {
					if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
							task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
						Callable temp = new UnregisterAsset(ctx, task);
						executableTasks.add(temp);
						String assetid = task.getId();
						assets.add(assetid);
					} else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
						faultyAssets.add(task.getId());
					} else {
						continue;
					}
				}

				if(tasks.length == 1){
					LOG.DEBUG(this, "Invoking thread for Asset Level Job.");
							futureList = taskExecutor.invokeAll(executableTasks);
				} else {
					LOG.DEBUG(this, "Invoking threads in parallel with 10 min timeout");
					//Todo: rpunati. Is 10 min time out sufficient? Do I need another property?
					futureList = taskExecutor.invokeAll(executableTasks, PaasContext.getIntProperty("LomNodeTask.thread.join.timeout", 5), TimeUnit.MINUTES);
				}

				try{
					//If just 1 task wait for its termination.
					if(tasks.length == 1){
						LOG.DEBUG(this, "Asset level Job - Waiting for thread to finish");

						UnregisterAssetResponse response = futureList.get(0).get();
						if(response == null){
							faultyAssets.add(tasks[0].getId());
							faults.add(FAULT.STRATUSERROR.toString());
						} else if(response != null && !response.isResult()){
							faultyAssets.add(response.getAsset());
							faults.add(response.faultCode);
						} 

						LOG.DEBUG(this, "Asset level Job -"+tasks[0].getId()+" Thread finished with response: "+response==null?"null":response.toString());

					} else {
						//Bootstrap Job
						for(int i=0;i<futureList.size();i++){
							try{
								Future<UnregisterAssetResponse> future = futureList.get(i);
								UnregisterAssetResponse response = future.get();
								if(!response.isResult()){
									faultyAssets.add(response.getAsset());
									faults.add(response.faultCode);
								}
								LOG.DEBUG(this, "Asset level Job - Thread finished with response: "+response.toString());
							} catch(Exception ex){
								faultyAssets.add(assets.get(i));
								faults.add(FAULT.STRATUSERROR.toString());
							}
						}
					}

					//This is to kill all the threads that could be still running.
					taskExecutor.shutdownNow();

				}catch(Exception e){
					//ignore exception 
				}

				if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
					StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in UnregisterAsset task: "+faults.toString());
					return false;
				} else {
					if (faultyAssets.size() > 0) {
						if ( StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "UnregisterAssetTask-Bootstrap") ) {
							ctx.setResult(jsonResult);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed Unregistering assets. Failed for the following assets "+ faultyAssets.toString());
							return true;
						} else {
							ctx.setResult(jsonResult);
							ctx.changeJobData(JobStatusEnum.ERROR, "Failed unregistering assets. List of assets that failed: " + faultyAssets.toString());
							return false;
						}
					} else {
						ctx.setResult(jsonResult);
						ctx.changeJobData(JobStatusEnum.EXECUTING, 
								"Completed Unregistering assets.");
						return true;
					}
				}
			} catch (Exception xe) {
				String message = "Failure in unregister asset(s) of " + target;
				LOG.ERROR(this, xe, message);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
				ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
				return false;
			}

		} finally {
			taskExecutor.shutdownNow();
			rt.stop();
		}
	}   

	static class UnregisterAssetResponse{
		boolean result;
		String faultCode;
		String action;
		String asset;
		String faultMessage;

		UnregisterAssetResponse(String asset){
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

	static class UnregisterAsset implements Callable {
		final JobStateData jobStateData;
		final JSONObject jsonResult;
		final JSONObject jsonInput;
		JobContext ctx;
		TaskStatusData task;

		UnregisterAsset(JobContext ctx, TaskStatusData task){
			this.task = task;
			this.jobStateData = ctx.getJobStateData();
			this.jsonResult = ctx.getJsonResult();
			this.jsonInput = ctx.getJsonInput();
			this.ctx = ctx;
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

		@Override
		public UnregisterAssetResponse call() throws Exception {
			UnregisterAssetResponse response = new UnregisterAssetResponse(task.getId());
			JSONObject result = (JSONObject)task.getResult();
			String assetid = task.getId();
			final String rackid = jsonInput.containsKey(JobConstants.PARENT) ?
					jsonInput.getString(JobConstants.PARENT) : null;
					final String user = jsonInput.containsKey(JobConstants.SECURITY_USER_ID) ? 
							jsonInput.getString(JobConstants.SECURITY_USER_ID):null;		
							String faultMsg = null;
							try{
								List<String> l = new ArrayList<String>();
								l.add(assetid);
								Foreman.removeAssetsFromDiscoverlist(l);
								task.updateStatus(JobStatusEnum.EXECUTING, 
										"Foreman discovered host record clean up secceed for "+assetid);
							}catch(Exception e){
								task.updateStatus(JobStatusEnum.EXECUTING, 
										"Foreman discovered host record clean up failed for "+assetid+". "+e.getMessage());
							}
							try {
								String lomip = getAttribute(JobConstants.DHCP_LOM_IP, jsonInput, result);
								if(StringUtils.isBlank(lomip)){
									EntityResult lomResult = StateServer.getInstance().lomOnAsset(assetid, SOURCE.CMS);
									if(null != lomResult && lomResult.getTotalNum() == 1){
										lomip = lomResult.getSingle().getName();
									}
								}
								final String mac = getAttribute(JobConstants.MAC, jsonInput, result);
								final String ethmac = getAttribute(JobConstants.ETHMAC, jsonInput, result);
								final String mfg = getAttribute(JobConstants.MANUFACTURER, jsonInput, result);

								BMC bmc = new BMC(rackid, assetid,mfg,mac,ethmac, null, null, null);

								EntityResult ns = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, SOURCE.DEFAULT);

								
								String lomfqdn = null;
								try {
									String r = DHCPSPCIntegrationService.getInstance().searchHRFirst(bmc, bmc.getMAC());
									JSONObject dhcpResJSONObject = null;
									if(StringUtils.isNotBlank(r)){
										try {
											dhcpResJSONObject = JSONObject.fromObject(r);
										} catch (Exception ignore) {
											
										}
										if(null != dhcpResJSONObject){
											if (dhcpResJSONObject.containsKey("hostname")) {
												lomfqdn = dhcpResJSONObject.getString("hostname");
											}
										}
									}
									boolean isDeleted = DHCPSPCIntegrationService.getInstance().deleteReservation(null, bmc, bmc.getMAC());
									
									if (!isDeleted) {
										task.setEndTime(new Date());
										task.setAction(FaultReport.FAULT.DHCP.toString());
										task.updateStatus(JobStatusEnum.ERROR, 
												"Failure removing LOM DHCP entry: " + bmc.getMAC());
										faultMsg = "Failure removing LOM DHCP entry";
										task.setResult(result);
										response.setFaultMessage(faultMsg);
										response.setFaultCode(FaultReport.FAULT.DHCP.toString());
										task.updateStatus(JobStatusEnum.ERROR, faultMsg);
									}else {
	
										task.updateStatus(JobStatusEnum.EXECUTING, 
												"Removed DHCP entry for LOM");
		
										//Added on Braden/KOs request to reset after clearing dhcp entries.
										//It will be a best effort for now. - May 04, 2015
										boolean isReset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCRESET));
										if (!isReset) {
											task.updateStatus(JobStatusEnum.EXECUTING, 
													"Failure doing bmc reset.");
										} else {
											task.updateStatus(JobStatusEnum.EXECUTING, 
													"BMC reset performed.");
										}
									}
								}catch(Exception ignore) {}
								
								
								final String fqdnattr = bmc.getLOMFQDN();
								//TODO: Should do both ways... we used attr earlier thinking we might miss the link
								//but now we are only going by link..
								//what is FQDN is dangling and only way you can find is through fqdn attr??
								try {
									if(StringUtils.containsIgnoreCase(lomfqdn, "-sp")){
										task.setAction(JobConstants.STAGE_UNREGISTER_ASSET);
										task.updateStatus(JobStatusEnum.EXECUTING, 
												"LOM FQDN/IP found for " + bmc.getMAC() + 
												" : " + lomfqdn + " : " + lomip);

										if (!DnsClient.getInstance().removeDns(lomfqdn, lomip)) {
											task.setEndTime(new Date());
											task.setAction(FaultReport.FAULT.DNS.toString());
											task.updateStatus(JobStatusEnum.ERROR, 
													"Failure removing LOM DNS entry: " + lomfqdn);
											faultMsg = "Failure removing LOM DNS entry";
											task.setResult(result);
											response.setResult(false);
											response.setFaultMessage(faultMsg);
											response.setFaultCode(FaultReport.FAULT.DNS.toString());
											task.updateStatus(JobStatusEnum.ERROR, faultMsg);
										}else {
											task.updateStatus(JobStatusEnum.EXECUTING, 
													"Removed DNS entry for LOM "+lomfqdn);
										}

										List<Entity> fqdnEntityList = StateServer.getInstance().searchFqdn(lomfqdn, StateServer.SOURCE.DEFAULT);
										if (fqdnEntityList !=null && fqdnEntityList.size() > 0) {
											if (!FQDNManager.getInstance().deleteFqdn(lomfqdn, lomip, ctx.getJobStateData().getOwner())){
												task.setEndTime(new Date());
												task.setAction(FaultReport.FAULT.LOM.toString());
												task.updateStatus(JobStatusEnum.ERROR, 
														"WARNING! REPARO Failure removing LOM FQDN entry: " + lomfqdn);
												faultMsg = "REPARO Failure removing LOM FQDN entry";
												task.setResult(result);
												response.setFaultMessage(faultMsg);
												response.setFaultCode(FaultReport.FAULT.LOM.toString());
												task.updateStatus(JobStatusEnum.ERROR, faultMsg);
											}else{
												task.updateStatus(JobStatusEnum.EXECUTING, 
														"WARNING! REPARO Removed fqdn entry for LOM: "+ lomfqdn);
											}
										}
									}else {
									
									
										List<Entity> fqdnsOnNodeLom = StateServer.getInstance().fqdnOnLom(lomip, StateServer.SOURCE.DEFAULT);
										if (fqdnsOnNodeLom != null && fqdnsOnNodeLom.size() > 0 ) { 
											//(!StringUtils.isBlank(lomfqdn) && !StringUtils.isBlank(lomip))) {
											boolean removed = false;
											for(Entity fqdnEntity: fqdnsOnNodeLom){
												lomfqdn = fqdnEntity.getName();
												if(lomfqdn.contains("-sp")){
													task.setAction(JobConstants.STAGE_UNREGISTER_ASSET);
													task.updateStatus(JobStatusEnum.EXECUTING, 
															"LOM FQDN/IP found for " + bmc.getMAC() + 
															" : " + lomfqdn + " : " + lomip);
		
													if (!DnsClient.getInstance().removeDns(lomfqdn, lomip)) {
														task.setEndTime(new Date());
														task.setAction(FaultReport.FAULT.DNS.toString());
														task.updateStatus(JobStatusEnum.ERROR, 
																"Failure removing LOM DNS entry: " + lomfqdn);
														faultMsg = "Failure removing LOM DNS entry";
														task.setResult(result);
														response.setResult(false);
														response.setFaultMessage(faultMsg);
														response.setFaultCode(FaultReport.FAULT.DNS.toString());
														task.updateStatus(JobStatusEnum.ERROR, faultMsg);
														continue;
													}else {
														task.updateStatus(JobStatusEnum.EXECUTING, 
																"Removed DNS entry for LOM "+lomfqdn);
													}
		
											
													List<Entity> fqdnEntityList = StateServer.getInstance().searchFqdn(lomfqdn, StateServer.SOURCE.DEFAULT);
													//10-03-2016 jizou should alwary return null,since dns call should delete them in cms already, keep here for safe
													if (fqdnEntityList !=null && fqdnEntityList.size() > 0) {
														if (!FQDNManager.getInstance().deleteFqdn(lomfqdn, lomip, ctx.getJobStateData().getOwner())){
															task.setEndTime(new Date());
															task.setAction(FaultReport.FAULT.LOM.toString());
															task.updateStatus(JobStatusEnum.ERROR, 
																	"WARNING! REPARO Failure removing LOM FQDN entry: " + lomfqdn);
															faultMsg = "REPARO Failure removing LOM FQDN entry";
															task.setResult(result);
															response.setFaultMessage(faultMsg);
															response.setFaultCode(FaultReport.FAULT.LOM.toString());
															task.updateStatus(JobStatusEnum.ERROR, faultMsg);
															continue;
														}else{
															removed = true;
															task.updateStatus(JobStatusEnum.EXECUTING, 
																	"WARNING! REPARO Removed fqdn entry for LOM: "+ lomfqdn);
														}
													}
												}
											}
											if(!removed){
												task.updateStatus(JobStatusEnum.EXECUTING, 
													"Removed fqdn entry for LOM failed.");
											}
		
										} else if (( ns = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, SOURCE.DEFAULT)).getTotalNum() == 1){
		
											LOG.INFO(ns, "No Node lom but there is a node server, " +
													"will attempt to delete the Lom FQDN derived from Node servers FQDN in DNS: "+assetid);
											String nsFqdn = ns.getSingle().get("fqdn");
											if(nsFqdn != null && StringUtils.containsIgnoreCase(nsFqdn, ".")){
												String hostname = nsFqdn.substring(0, nsFqdn.indexOf('.'));
												String domain = nsFqdn.substring(nsFqdn.indexOf('.')+1, nsFqdn.length());	
												String nlHostName = hostname+"-sp";
												ARecord nlARec = DnsClient.getInstance().getForwardDnsRecord(nlHostName+"."+domain);
		
												if(nlARec != null && nlARec.getIpAddresses() !=null && nlARec.getIpAddresses().length >0){
													if(!DnsClient.getInstance().removeDns(nlHostName+"."+domain, nlARec.getIpAddresses()[0])){
														LOG.ERROR(nlHostName+"."+domain, "Failed to delete FQDN from UDNS");
														task.setEndTime(new Date());
														task.setAction(FaultReport.FAULT.LOM.toString());
														task.updateStatus(JobStatusEnum.ERROR, 
																"Failure removing LOM FQDN entry: " + fqdnattr);
														faultMsg = "Failure removing LOM FQDN entry";
														task.setResult(result);
														response.setFaultMessage(faultMsg);
														response.setFaultCode(FaultReport.FAULT.LOM.toString());
														task.updateStatus(JobStatusEnum.ERROR, faultMsg);
														//continue;
														//throw new DNSException(nlHostName+"."+domain+": Failed to delete FQDN from UDNS");
													}else {
														task.updateStatus(JobStatusEnum.EXECUTING, 
																"Removed LOM FQDN entry: " + fqdnattr);
													}
												}
											}else {
												task.updateStatus(JobStatusEnum.EXECUTING, 
														"No LOM DNS/DHCP entry found for " + bmc.getMAC() + 
														" : " + fqdnattr + " : " + lomip);
											}
										} else {
											task.updateStatus(JobStatusEnum.EXECUTING, 
													"No LOM DNS/DHCP entry found for " + bmc.getMAC() + 
													" : " + fqdnattr + " : " + lomip);
										}
									}
								}catch(Exception ignore) {}
								
								
								
								// Record SKU Information
								String skutrackInfo = null;
								try {
									skutrackInfo = StateUpdate.addSKUChangeHistory(assetid, user);
								} catch (Exception e) {
									skutrackInfo = "SKU track failed.";
									LOG.ERROR(this, e, skutrackInfo);
								}
								task.updateStatus(JobStatusEnum.EXECUTING, skutrackInfo);

								StateDelete.unregisterAssetModel(assetid, jsonInput.containsKey(JobConstants.REMOVE_FAULT_DOMAIN),
										ctx.getJobStateData().getOwner(), jsonInput.getString(JobConstants.TARGETS));
								task.updateStatus(JobStatusEnum.EXECUTING, 
										"Asset model removed from CMS");

								//Adding delay for CMS updates to propagate
								Thread.sleep(PaasContext.getIntProperty("cms.consistency.delay", 10)*1000);

								StringBuilder fault = new StringBuilder();
								if (!StateValidate.validateAssetUnregistered(assetid, fault)) {
									task.setEndTime(new Date());
									task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
									task.updateStatus(JobStatusEnum.ERROR, 
											"Unregister of asset failed: " + fault.toString());
									faultMsg = "STRATUSMODEL failure";
									task.setResult(result);
									response.setFaultMessage(faultMsg);
									response.setFaultCode(FaultReport.FAULT.STRATUSMODEL.toString());
									task.updateStatus(JobStatusEnum.ERROR, faultMsg);
								}
							} catch (Exception e) {
								LOG.ERROR(this, e, "Failure removing network configuration " +
										" : " + assetid);
								task.setEndTime(new Date());
								task.setAction(FaultReport.FAULT.IPMI.toString());
								task.updateStatus(JobStatusEnum.ERROR, 
										"Failure removing network configuration: " + e.getMessage());
								faultMsg = "Failure removing network configuration";
								task.setResult(result);
								response.setFaultMessage(faultMsg);
								response.setFaultCode(FaultReport.FAULT.IPMI.toString());
								task.updateStatus(JobStatusEnum.ERROR, faultMsg); 
							}
							response.setResult(true);
							return response;
		}  
	}
}
