package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkController;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.multisku.InterfaceTags;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;


public class CreateRelationshipsTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.createrelationshipts", "CreateRelationshipsTask");
    
    public static Entity describe() {
        return DescribeUtils.describeStage("CreateRelationshipsTask",
            Entity.CMS_SERVICE,
            "Create relationships from asset to SKU Configuration and Interfaces.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
	        try {
	            rt.start();
	            final JobStateData jobStateData = ctx.getJobStateData();
	            final JSONObject jsonResult = ctx.getJsonResult();
	            final JSONObject jsonInput = ctx.getJsonInput();
	            
	            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_RELATIONSHIPS);
	            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
	            try
	            {  
		            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
		            if (tasks == null || tasks.length == 0) {
		                jsonResult.put(JobConstants.REASON, 
		                    FaultReport.FAULT.STRATUSERROR.toString());
		                ctx.setResult(jsonResult);
		                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for create relationships");
		                return false;
		            } 
		                
		            ArrayList<String> faultyAssets = new ArrayList<String>();
		            Set<String> faults = new HashSet<String>();
		            String faultMsg = "Bootstrap failed";
		            
		            String trigger = null;
					try {
						if (ctx!=null && ctx.getJobId()!=null){
			        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
			        		String jobOwner = ctx.getJobStateData().getOwner();        		
			        		trigger = jobName+"_"+jobOwner;        		
			        	}
					}catch(Exception ignore) {}
		            
		            for (TaskStatusData task : tasks) {
		                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
		                    task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
		                    String assetid = task.getId();
		                    JSONObject result = (JSONObject) task.getResult();
		                   
		                    try {
		                        EntityResult assetresult = StateServer.getInstance().asset(
		                                jsonInput.getString(JobConstants.PARENT), assetid, 
		                                StateServer.SOURCE.DEFAULT);
		                        Validate.isTrue((assetresult.getTotalNum() == 1),
		                            String.format("Asset '%s' doesn't exist", assetid));
		                        Entity asset = assetresult.getSingle();
		                      //load payload
		                        String payload = null;
		                        SKUReport report = new SKUReport(asset.get(StateConstants.RACKID), asset);
		                        if (jsonInput.containsKey(JobConstants.PAYLOAD)) {
		                            payload = jsonInput.getString(JobConstants.PAYLOAD);
		                        } else if(result.containsKey(JobConstants.PAYLOAD)){
		                        	payload = result.getString(JobConstants.PAYLOAD);
		                        }else {
		                            payload = report.loadYamlPayload(report, ctx, trigger);
		                        }
		                        if(StringUtils.isNotBlank(payload)){
		                        	 report.setPayload(payload);
		                        	 report.run(trigger);
		                        	 //if (!report.run()) {
//				                            task.setEndTime(new Date());
//				                            task.setAction(FaultReport.FAULT.PAYLOAD.toString());
//				                            task.setResult(jsonResult);
//				                            task.updateStatus(JobStatusEnum.ERROR, 
//				                                "MultiSKU validation failed for register asset (see Validate SKU): " + report.getFaults());
//				                            faultMsg = "MultiSKU validation failed for register asset (see Validate SKU): " + report.getFaults();
//				                            faultyAssets.add(assetid);
//				                            faults.add(FaultReport.FAULT.PAYLOAD.toString());
//				                            StateServerUtil.changeHealthAndHealthStatus(assetid, 
//				                                ctx, jsonInput, faultMsg);
//				                            continue;
				                       // } else {
				                            task.setResult(result);
				                            
				                            // ClassOfService
				                            updateResourceCapability(assetid, task, jsonInput, ctx);
				
				                            //SKU Config relationship
				                            try{
				                            	createAssetToConfigurationRelationShip(assetid, report, task, ctx);
				                            }catch(Exception e){
				                            	task.updateStatus(JobStatusEnum.EXECUTING, 
						                                "create asset to configuration relationship failed: "+e.getMessage());
				                            }
				                            
				                            //Interfaces relationship
				                            createNonLinkedUpInterfaces(assetid, report, task, ctx);
				                       // }
		                        }else{
		                        	task.setEndTime(new Date());
		                            task.setAction(FaultReport.FAULT.PAYLOAD.toString());
		                            task.setResult(jsonResult);
		                            task.updateStatus(JobStatusEnum.ERROR, 
		                                "MultiSKU validation failed for register asset,payload not found (see Validate SKU): " + FaultReport.FAULT.PAYLOAD.toString());
		                            faultMsg = "MultiSKU validation failed for register asset ,payload not found (see Validate SKU): " + FaultReport.FAULT.PAYLOAD.toString();
		                            faultyAssets.add(assetid);
		                            faults.add(FaultReport.FAULT.PAYLOAD.toString());
		                            StateServerUtil.changeHealthAndHealthStatus(assetid, 
		                                ctx, jsonInput, faultMsg);
		                            continue;
		                        }
		                       
		                        
		                    } catch (Exception xe) {
		                       String createRelationshipsMsg = "Exception occured while creating relationships:" + assetid;
		                       LOG.ERROR(this, createRelationshipsMsg);
		                       task.setEndTime(new Date());
		                       task.setAction(FaultReport.FAULT.PAYLOAD.toString());
		                       task.setResult(jsonResult);
		                       task.updateStatus(JobStatusEnum.ERROR, 
		                               createRelationshipsMsg + " "+ xe.getMessage());
		                       faultMsg = createRelationshipsMsg;
		                       faultyAssets.add(assetid);
		                       faults.add(FaultReport.FAULT.PAYLOAD.toString());
		                    }
		                } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
		                	faultyAssets.add(task.getId());
		                } else {
		                	continue;
		                }
		            } 
		            
		            if (tasks.length == 1 && tasks[0].getExecutionStatus() == JobStatusEnum.ERROR) {
                		ctx.setResult(jsonResult);
		                ctx.changeJobData(JobStatusEnum.ERROR, "Job Failed in creating relationships: "+faults.toString());
		                try {
		            		StateServerUtil.changeHealthAndHealthStatus(tasks[0].getId(), ctx, jsonInput, faultMsg);
		            	}catch(Exception ignore) {}
		                return false;
		            } else {
		            	 if (faultyAssets.size() > 0) {
		            		 if (StrategyCheckUtil.bootStrapProceed(ctx, JobStatusEnum.ERROR, "CreateRelationshipsTask-Bootstrap")) {
		            			 ctx.setResult(jsonResult);
		                         ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed creating relationships. Failed for the following assets: "+ faultyAssets.toString());
		            			 return true;
		            		 } else {
		                 		 ctx.setResult(jsonResult);
		                         ctx.changeJobData(JobStatusEnum.ERROR, "Failed creating relationships. List of assets that failed: " + faultyAssets.toString());
		                 		return false;
		            		 }
		                 } else {
		                 	ctx.setResult(jsonResult);
		                 	ctx.changeJobData(JobStatusEnum.EXECUTING, 
		                    "Completed creating relationships - sku, rr, interfaces, capabilities");
		                     return true;
		                 }
		            }
	        } catch (Exception xe) {
	            String errMsg = "Exception occured while creating relationships: " + xe.getMessage();
	            LOG.ERROR(this, errMsg);
	            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
	            ctx.setResult(jsonResult);
	            ctx.changeJobData(JobStatusEnum.ERROR, xe, errMsg);
	            return false;
	        }
        } finally {
            rt.stop();
        }
    }

    private void updateResourceCapability(String assetid, 
        TaskStatusData task, JSONObject input, JobContext ctx) throws Exception {
        String resourceCapability = input.containsKey(JobConstants.RESOURCE_CAPABILITY) ? input.getString(JobConstants.RESOURCE_CAPABILITY) : "";
        
        //if resource capability does not exist(for legacy gear), see if reserved resources exist. 
        // If yes, get the resource capability to determin cos
        if (StringUtils.isBlank(resourceCapability)) {
            Entity reservedResourceEntity = StateServer.getInstance().reservedResourceOnAsset(assetid, StateServer.SOURCE.DEFAULT);
            if (reservedResourceEntity != null) {
                String resourceCapabilityString = reservedResourceEntity.get(StateConstants.RESOURCECAPABILITY);
                JSONObject resourceCapabilityJSON = ConverterUtils.convertToJSONObject(resourceCapabilityString);                
                if (resourceCapabilityJSON != null && resourceCapabilityJSON.containsKey("cos")) {
                    JSONArray cosArray = resourceCapabilityJSON.getJSONArray("cos");                   
                    String resource = cosArray.get(0).toString();
                    if (!StringUtils.isBlank(resource) && !resource.equals("-1")) {
                        resourceCapability = PaasContext.getProperty("ResourceCapability." + 
                                resource + ".description");
                    } 
                }
                
            }         
        }

        if (StringUtils.isNotBlank(resourceCapability)) {
            StateUpdate.updateResourceCapability(assetid, resourceCapability, ctx.getJobStateData().getOwner());
            task.updateStatus(JobStatusEnum.EXECUTING, 
                "Asset updated with resource capability "+ resourceCapability);
            
            //dual write for sddz cms - ResourceCapability 
            try {
            	JSONObject jsonResult = ctx.getJsonResult();
            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            	if(needDualWrite) {            		        			   
            		CMSUpdate.sddzSetResourceCapability(assetid, resourceCapability, ctx.getJobStateData().getOwner());      			 
                    task.updateStatus(JobStatusEnum.EXECUTING, 
                        "sddz Asset updated with resource capability "+ resourceCapability);
            	}
            }catch(Exception e) {
            	String errMsg = "sddz Exception occured while creating ResourceCapability:" + assetid;
            	task.updateStatus(JobStatusEnum.EXECUTING, 
            			errMsg + " "+ e.getMessage());                                	
                LOG.ERROR(this, errMsg+ " "+ e.getMessage());
            }
        }
    }
    
    public void createNonLinkedUpInterfaces(final String assetid, 
        final SKUReport report, TaskStatusData task, JobContext ctx) throws Exception {
        ProcessPayload converter = new ProcessPayload(report.getPayload());
        StateUpdate.addNonLinkedUpInterfaces(assetid, converter.getAssetNetworkInfo(), ctx.getJobStateData().getOwner());
        task.updateStatus(JobStatusEnum.EXECUTING, 
            "Created asset to interface relationship.");
        
        //dual write for sddz cms - Interfaces links 
        try {
        	JSONObject jsonResult = ctx.getJsonResult();
        	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
        	if(needDualWrite) {            		        			   			    
        		CMSUpdate.sddzCreateNonLinkedUpInterfaces(assetid, converter.getAssetNetworkInfo(), ctx.getJobStateData().getOwner());								
                task.updateStatus(JobStatusEnum.EXECUTING, 
                    "sddz Created asset to interface relationship.");
        	}
        }catch(Exception e) {
        	String errMsg = "Exception occured while creating SDDZ asset to interface relationship:" + assetid;
        	task.updateStatus(JobStatusEnum.EXECUTING, 
        			errMsg + " "+ e.getMessage());                                	
            LOG.ERROR(this, errMsg+ " "+ e.getMessage());
        }
    }
    
    public void createAssetToConfigurationRelationShip(final String assetid, 
        final SKUReport report, TaskStatusData task, JobContext ctx) throws Exception {
        String assetSerial = report.getSerial();
        String skuConfig = report.getStatus().get("skuname");
        Entity skuconfigEntity = new Entity("skuconfig", null, skuConfig);
        StateServer.getInstance().SKUInfo(skuconfigEntity, StateServer.SOURCE.DEFAULT);
        String hwModel = skuconfigEntity.get(StateConstants.HW_MODEL);
        StateUpdate.addOrUpdateConfigurationRelationship(assetSerial, hwModel, skuConfig, assetid, ctx.getJobStateData().getOwner());
        task.updateStatus(JobStatusEnum.EXECUTING, 
            "Created asset to configuration relationship. HWModel is "+ hwModel + " and skuconfig is " + skuConfig);
        
        //dual write for sddz cms - sku link 
        try {
        	JSONObject jsonResult = ctx.getJsonResult();
        	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
        	if(needDualWrite) {            		        			   
        		CMSUpdate.sddzAddOrUpdateConfigurationRelationship(assetSerial, hwModel, skuConfig, assetid, ctx.getJobStateData().getOwner());							
                task.updateStatus(JobStatusEnum.EXECUTING, 
                		"sddz Created asset to configuration relationship. HWModel is "+ hwModel + " and skuconfig is " + skuConfig);
        	}
        }catch(Exception e) {
        	String errMsg = "Exception occured while creating SDDZ sku link:" + assetid;
        	task.updateStatus(JobStatusEnum.EXECUTING, 
        			errMsg + " "+ e.getMessage());                                	
            LOG.ERROR(this, errMsg+ " "+ e.getMessage());
        }
    }
}
