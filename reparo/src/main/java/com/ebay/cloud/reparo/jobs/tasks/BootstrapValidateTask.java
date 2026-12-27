package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Map;
import java.util.Set;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateValidate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class BootstrapValidateTask {
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.BootstrapValidateTask", "Initialize Bootstrap Validate Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("BootstrapValidateTask", 
            Entity.CMS_SERVICE,
		    "Validate that all assets in the rack have been bootstrapped and our minimum criterial for success has been met");
	}

	public boolean execute(JobContext ctx) throws Exception {
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JobStateData jobStateData = ctx.getJobStateData();
		RollingTimer rt = Task.copy();
			try {
				rt.start();
	
				jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BOOTSTRAP_VALIDATE);
				// Only a single target (rackid) is expected for bootstrap rack
				final String target = jsonInput.getString(JobConstants.TARGETS);
				if (StringUtils.isBlank(target)) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString()+". There is no rack to bootstrap");
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING,
							"There is no rack to bootstrap");
					return false;
				}
	
				Set<String> unregisteredAssetList = StateValidate.getUnbootstrappedAssets(target, ctx.getJobStateData().getOwner());
				if(ctx.isIronic()){
					EntityResult assets = StateServer.getInstance().assets(target, true, StateServer.SOURCE.DEFAULT);
					if(null != assets && assets.getTotalNum() > 0){
						for(Entity entity: assets.getResult()){
							String assetId = entity.getName();
							Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
							if(null == ironicNodeInfo){
								if(!unregisteredAssetList.contains(assetId)){
									unregisteredAssetList.add(assetId);
								}
							}
							
						}
					}
				}
	
				int bootstrapPassCriteria = 0;
				if(jsonInput.containsKey("bootstrapPassCriteria")){
					String val = jsonInput.getString("bootstrapPassCriteria");
					if(StringUtils.isNotBlank(val)){
						try{
							bootstrapPassCriteria = Integer.parseInt(val);
						}catch(Exception e){
							LOG.ERROR(this, e, "Bootstrap pass criteria: "+val+" is invalid "+e.getMessage());
						}
					}
				}
				if(bootstrapPassCriteria<=0 || bootstrapPassCriteria>100){
					LOG.INFO(this, "Bootstrap pass crrietria passed by user: "+bootstrapPassCriteria + " out of range");
					bootstrapPassCriteria = PaasContext.getIntProperty("bootstrap.pass.percent", 90);
				} else {
					LOG.INFO(this, "Bootstrap pass crrietria passed by user: "+bootstrapPassCriteria);
				}
				
							int totalAssets = 0;
				int registeredAssets = 0;
				int percentage = 0;
				if (!jsonResult.containsKey(JobConstants.RACK_SIZE)) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Rack size is not set");
					return false;
				}
				totalAssets = Integer.parseInt(jsonResult.getString(JobConstants.RACK_SIZE));
				
				boolean emulateFailure = jsonInput.containsKey(StateConstants.EMULATE_FAILURE) ? jsonInput.getBoolean(StateConstants.EMULATE_FAILURE):false;
				if(emulateFailure && (Math.round((totalAssets-unregisteredAssetList.size())*100/totalAssets)>=bootstrapPassCriteria)){
					EntityResult assets = StateServer.getInstance().assets(target, true, StateServer.SOURCE.DEFAULT);
					for(Entity entity: assets.getResult()){
						String assetId = entity.getName();
						if(!unregisteredAssetList.contains(assetId)){
							unregisteredAssetList.add(assetId);
						}
					}
				}
				
				
				registeredAssets = totalAssets - unregisteredAssetList.size();
				percentage = Math.round(registeredAssets * 100/totalAssets);
				if(percentage < bootstrapPassCriteria) {
					String reason = "\"assetfailures\":[";
					for (String assetId : unregisteredAssetList) {
						reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\"register asset failed\"},";
						
					}
					if(reason.endsWith(",")){
						reason=reason.substring(0, reason.length()-1);
						reason+="]";
					}else{
						reason+="]";
					}
					jsonResult.put(JobConstants.REASON, reason);
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING,
							"Assets not completely bootstrapped after running bootstrap job : "
							+ unregisteredAssetList.toString());
					return false;
				}
	
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"More than "+bootstrapPassCriteria+"% of Assets have been bootstrapped, Assets Registered - "+registeredAssets
						+" Unregistered Assets - "+unregisteredAssetList.size());
	
				try {
					TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
					if (tasks == null || tasks.length == 0) {
						jsonResult.put(JobConstants.REASON, 
								FaultReport.FAULT.STRATUSERROR.toString()+". No assets found for update asset details");
						ctx.setResult(jsonResult);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "No assets found for update asset details");
						return false;
					}
					for (TaskStatusData task : tasks) {
						if (task.getExecutionStatus() == JobStatusEnum.COMPLETED) {
							JSONObject result = (JSONObject)task.getResult();
							String assetid = task.getId();
							if (result.containsKey(StateConstants.HEALTHSTATUS) && 
                                ("OnProbation".equalsIgnoreCase(result.getString(StateConstants.HEALTHSTATUS)) ||
                                "probation".equalsIgnoreCase(result.getString(StateConstants.HEALTHSTATUS)))) {
								StateUpdate.setHealthstatus(assetid, "Healthy", 
                                    ctx.getJobStateData().getOwner(), 
                                    "Bootstrap rack validation.");
								StateUpdate.setHealth(assetid, null,
                                        ctx.getJobStateData().getOwner(), "Healthy asset registration change.");
							}
						} else {
							try{
								String assetid = task.getId();
								StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, 
		                                    jsonInput, "Bootstrap Failed.");
							} catch (Exception e) {
								task.updateStatus(JobStatusEnum.ERROR, "Failed moving asset to Maintenance: "+e.getMessage());
							}
							
						}
					}
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Moved all the bootstrapped assets with OnProbation status to Healthy");
				} catch (Exception xe) {
					String msg = "Error bootstrap target " + target+" assets,"+xe.getMessage();
					LOG.ERROR(this, xe, msg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
					return false;
				}

				Boolean isPredefinedCloudNativeRack = false;
				try {
					CloudNativeTagType cloudNativeTagType = CloudNativeRackManager.instance()
							.getRackCloudNativeStatus(target);
					if (CloudNativeTagType.PREDEFINEDCLOUDNATIVE == cloudNativeTagType) {
						isPredefinedCloudNativeRack = true;
						EntityResponse r = new EntityResponse("CloudNative", target, null, null, null);
						CloudNativeRackManager.instance().updateRackCloudNative(r, target, CloudNativeTagType.CLOUDNATIVE);
	
						if (MessagingManager.isAvailable()) {
							MessagingManager.getInstance()
									.send(MessagingManager.CATEGORY.cloudnative, MessagingManager.TYPE.RACK, target,
											String.format(
													"Predefined Cloud Native Rack[ %s ] is registered to Cloud Native",
													target),
											"");
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to update rack from predefined to cloud native: " + target);
					if(isPredefinedCloudNativeRack) {
						try {
							if (MessagingManager.isAvailable()) {
								MessagingManager.getInstance().send(MessagingManager.CATEGORY.cloudnative,
										MessagingManager.TYPE.RACK, target,
										String.format(
												"Predefined Cloud Native Rack[ %s ] failed to Registered to Cloud Native due to %s",
												target, e.getMessage()),
										"");
							}
						} catch (Exception e2) {
						}
					}
				}

				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Bootstrap Validate Task Complete ");
	
			} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString()+". Exception happened: "+e.getMessage());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Rack bootstrap validation failure: " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.EXECUTING, e,
					"Rack bootstrap validation failure");
			return false;
		} finally {
			rt.stop();
		}
		return true;
	}
}
