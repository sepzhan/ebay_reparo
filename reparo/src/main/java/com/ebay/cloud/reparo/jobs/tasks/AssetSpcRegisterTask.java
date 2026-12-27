package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

public class AssetSpcRegisterTask {
	
	private static final RollingTimer ROLLING_TIMER = RollingTimer.getTimer("AssetSpcRegisterTask", "register spc pg object for asset");
	
	public static Entity describe(){
		return DescribeUtils.describeStage("AssetSpcRegisterTask", Entity.CMS_SERVICE, "fetch spc_ep url from asset payload & get sp pg object from cms &"
				+ " update sp pg-> subnet if found, otherwise create new links  ");
	}
	
	public boolean execute(JobContext context) throws Exception{
		
		LOG.INFO(AssetSpcRegisterTask.class, "start AssetSpcRegisterTask");
		RollingTimer rTimer = ROLLING_TIMER.copy();
		JobStateData jobStateData = context.getJobStateData();
		JSONObject jsonInput = context.getJsonInput();
		JSONObject jsonResult = context.getJsonResult();
		jsonResult.put(JobConstants.STAGE, "AssetSpcRegisterTask");
		jsonResult.put(JobConstants.ACTIVATE_TIME, new Date().getTime());
		final String target = jsonInput.getString(JobConstants.TARGETS);
		try {
			rTimer.start();
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				context.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
				context.setResult(jsonResult);
				return false;
			}
			TaskStatusData[] taskStatusDatas = jobStateData.getAllTaskStatuses();
			if(null == taskStatusDatas || taskStatusDatas.length == 0){
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				context.setResult(jsonResult);
				context.changeJobData(JobStatusEnum.ERROR, "No assets for register spc");	
				return false;
			}
			
			for(TaskStatusData task : taskStatusDatas){
				if(task.getExecutionStatus() == JobStatusEnum.EXECUTING){
					JSONObject taskResult = (JSONObject)task.getResult();
					String spcEpUrl = taskResult.getString(JobConstants.ASSET_SPC_URL);
					String mainNicSubnetRescourceId = taskResult.getString(JobConstants.ASSET_MAINNIC_SUBNET);
					String linkedSubnets = taskResult.getString(JobConstants.ASSET_LINKED_SUBNETS);
					String assetId = task.getId();
					List<String> addedSubnets = new ArrayList<>();
					List<String> sddzAddedSubnets = new ArrayList<>();
					try{
						if(StringUtils.isNotBlank(spcEpUrl) && StringUtils.isNotBlank(linkedSubnets)){
							List<String> subnets = Arrays.asList(StringUtils.split(linkedSubnets, ","));
							for(String subnet : subnets){
								try {
									boolean isMain = subnets.size() == 1? true:StringUtils.equalsIgnoreCase(mainNicSubnetRescourceId, subnet);
									String addedSubnet = CMSUpdate.createOrUpdateAssetSpcRelationship(assetId, spcEpUrl, subnet,jobStateData.getOwner(),isMain);
									if(StringUtils.isNotBlank(addedSubnet)){
										addedSubnets.add(addedSubnet);
										
										//dual write for sddz cms - spc register 
							            try {							            	
							            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
							            	if(needDualWrite) {            		        			   
							            		String sddzAddedSubnet = CMSUpdate.sddzCreateOrUpdateAssetSpcRelationship(assetId, spcEpUrl, subnet,jobStateData.getOwner(),isMain);
							            		if(StringUtils.isNotBlank(sddzAddedSubnet)){
							            			sddzAddedSubnets.add(sddzAddedSubnet);
							            		}
							            	}
							            }catch(Exception e) {
							            	String errMsg = "Exception occured while creating SDDZ spc registry: " + addedSubnet;							            	                                
							                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
							            }
									}									
								} catch (Exception e) {
									LOG.ERROR(this, e,"error add subnet "+subnet+" into policyGroup "+spcEpUrl);
								}
							}
							String mString = "added subnets "+StringUtils.join(addedSubnets, ",") +" into spc "+spcEpUrl;
							task.updateStatus(JobStatusEnum.EXECUTING, mString);
							if(sddzAddedSubnets.size()>0) {
								mString = "sddz added subnets "+StringUtils.join(sddzAddedSubnets, ",") +" into spc "+spcEpUrl;
								task.updateStatus(JobStatusEnum.EXECUTING, mString);
							}
							
							
						}else if(StringUtils.isBlank(spcEpUrl)){
							List<String> subnets = Arrays.asList(StringUtils.split(linkedSubnets, ","));
							for(String subnet: subnets){
								if(CMSUpdate.removeAssetSpcRelationship(assetId,subnet,jobStateData.getOwner())){
									task.updateStatus(JobStatusEnum.EXECUTING, "no spc_ep reported in asset "+assetId+" payload, delete original spc relationship for asset "+assetId+" success");
								}else{
									task.updateStatus(JobStatusEnum.EXECUTING, "no spc_ep reported in asset "+assetId+" payload, delete original spc relationship for asset "+assetId+" failure");
								}
							}
						}
						else{
							task.updateStatus(JobStatusEnum.EXECUTING, "no spc_ep or mainnic subnet found in asset "+assetId+" payload, skip register spc info");
						}
					}catch(Exception exception){
						String errorMsg = "Exception occurs when register spc info of asset: "+assetId+",Exception is: "+exception;
						LOG.ERROR(AssetSpcRegisterTask.class, errorMsg);
						task.setResult(taskResult);
						task.updateStatus(JobStatusEnum.EXECUTING, exception.getMessage()+",fail to register spc object for asset "+ assetId + " with spc url "+ spcEpUrl);
						continue;
					}
				} else {
                	continue;
                }
				
			}
			context.changeJobData(JobStatusEnum.EXECUTING, 
                    "Completed asset spc register task.");
			return true;

		} catch (Exception xe) {
			String errMsg = "Exception occured while registering asset spc : " + xe.getMessage();
            LOG.ERROR(this, errMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            context.setResult(jsonResult);
            context.changeJobData(JobStatusEnum.EXECUTING, xe, errMsg);
            return false;
		}
		finally {
			rTimer.stop();
		}
		
		
	}
}
