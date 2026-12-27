package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapContext;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT.STRATUSERROR;

public class CreateReservedResourceTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.reservedresources.timeout", 600);
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.CreateReservedResources", "IAAS CREATE_RESERVED_RESOURCE");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateReservedResourceTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to add asset/assets of the rack to a given reserved resource.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        boolean completed = false;
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.CREATE_RESERVED_RESOURCE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.CREATE_RESERVED_RESOURCE);
            
            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for create reserved resource relationships");
                return false;
            } 
            boolean assetJob = false;
            if (ctx.getJobId().getName().contains("RegisterAssetJob") || ctx.getJobId().getName().contains("UpdateAssetJob")) {
            	assetJob = true;
            } 
            
            if (assetJob) {
            	for (TaskStatusData task : tasks) {
                    if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                        task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                        String assetid = task.getId();
                        JSONObject result = (JSONObject) task.getResult();
                       
                        try {
                        	String rrName  = null;
                        	if (jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)) {
                        		rrName = jsonInput.getString(StateConstants.RESERVED_RESOURCE);
                        	}
                        	Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(assetid, 
                        			StateServer.SOURCE.DEFAULT);
                        	if (reservedResource == null && rrName == null) {
                        		result.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                        		task.setResult(result);
                        		task.setEndTime(new Date());
                                task.setAction(FaultReport.FAULT.CMS.toString());
                        		task.updateStatus(JobStatusEnum.ERROR, "Reserved Resource does not exist. Failed adding asset to reserved resource -none passed.");
                        		completed = false;
                        		continue;
                        	} else if (reservedResource != null && (rrName == null || (rrName!=null && reservedResource.getName().equalsIgnoreCase(rrName)))) {
                        		task.updateStatus(JobStatusEnum.EXECUTING,
                        				"Reserved Resource already exists on this asset "+ reservedResource.get(StateConstants.LABEL));
                        		completed = true;
                        		//dual write for sddz cms - RR link                        	
                            	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                            	if(needDualWrite) {                          	                        	
                            		try {
                            			sddzCreateReservedResources(assetid, reservedResource.getName(), ctx);
                            			task.updateStatus(JobStatusEnum.EXECUTING,
                                				"sddz Reserved Resource link created successfully on this asset "+ reservedResource.get(StateConstants.LABEL));                        			                                
                                    } catch (Exception xe) {                                	
                                    	String createRelationshipsMsg = "sddz Exception occured while creating Reserved resources:" + assetid;
                                    	task.updateStatus(JobStatusEnum.EXECUTING, 
                                                createRelationshipsMsg + " "+ xe.getMessage());                                	
                                        LOG.ERROR(this, createRelationshipsMsg+ " "+ xe.getMessage());
                                    }                        		
                            	}
                        		continue;
                        	}
                        	List<String> assetsList = new ArrayList<String>();
                        	assetsList.add(assetid);
                        	completed = createReservedResources(assetsList, rrName, ctx, jsonResult);
                        	
                        	//dual write for sddz cms - RR link                        	
                        	boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE) && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
                        	if(needDualWrite) {                          	                        	
                        		try {
                        			sddzCreateReservedResources(assetid, rrName, ctx);
                        			task.updateStatus(JobStatusEnum.EXECUTING,
                            				"sddz Reserved Resource link created successfully on this asset "+ reservedResource.get(StateConstants.LABEL));                        			                                
                                } catch (Exception xe) {                                	
                                	String createRelationshipsMsg = "sddz Exception occured while creating Reserved resources:" + assetid;
                                	task.updateStatus(JobStatusEnum.EXECUTING, 
                                            createRelationshipsMsg + " "+ xe.getMessage());                                	
                                    LOG.ERROR(this, createRelationshipsMsg+ " "+ xe.getMessage());
                                }                        		
                        	}
                        	
                        	
                        } catch (Exception xe) {
                           String createRelationshipsMsg = "Exception occured while creating Reserved resources:" + assetid;
                           LOG.ERROR(this, createRelationshipsMsg);
                           result.put(JobConstants.REASON, STRATUSERROR.toString());
                           task.setEndTime(new Date());
                           task.setAction(STRATUSERROR.toString());
                           task.setResult(result);
                           task.updateStatus(JobStatusEnum.ERROR, 
                                   createRelationshipsMsg + " "+ xe.getMessage());
                        }
                    }
                }
            } else {
            	List<String> assetsList = new ArrayList<String>();
            	for (TaskStatusData task : tasks) {
            		 if (task.getExecutionStatus() != JobStatusEnum.ERROR) {
            			 assetsList.add(task.getId());
            		 }
            	}
            	String rrName = null;
            	if (jsonInput.containsKey(JobConstants.RESERVED_RESOURCE)) {
            		rrName = jsonInput.getString(StateConstants.RESERVED_RESOURCE);
            	}
            	if (StringUtils.isNotBlank(rrName)) {
            		completed = createReservedResources(assetsList, rrName, ctx, jsonResult);
            	} else{
            		ctx.changeJobData(JobStatusEnum.ERROR, "Failed adding rack to reserved resource. No RR provided");
            		return false; 
            	}
            }
            ctx.setResult(jsonResult); 
        } finally {
            rt.stop();
        }
        return completed;
    }
    
    private boolean createReservedResources(List assetsList, String rrName, JobContext ctx, JSONObject jsonResult) throws Exception {
   	 try{
            PaasResponse r = new PaasResponse("changeReservedResource", null, null, null, null);
            Map<String,String> updateResult = StateUpdate.addOrUpdateReservedResource(assetsList, rrName, r.getUser());            
            if(updateResult==null || updateResult.toString().contains("failed.")) {
            //if (!IaasManager.getInstance().assetsReservedResource(r, assetsList, rrName)) {
                String createRRMsg = "Failure creating reserved resource"+ (updateResult==null?"":(" : "+updateResult.toString()));
                LOG.ERROR(this, createRRMsg);
                FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                FaultReport.FAULT fault = FaultReport.FAULT.CMS;
                if (fmap != null) {
                    fault = fmap.getFault();
                }
                jsonResult.put(JobConstants.REASON, fault.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                		createRRMsg);                   
                return false;
            } else {
            	 ctx.changeJobData(JobStatusEnum.EXECUTING, "CreateReservedResources for rack initiated. RRName: " + rrName);
                 jsonResult.put(JobConstants.JOBID, r.getId());
                 ctx.setResult(jsonResult);
                 return true;
            }  
             
        } catch (Exception e){
        	String message = "Failure in create reserved resources for rack" + ctx.getTarget();
            LOG.ERROR(this, e, message);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
            ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
            return false;
        }
  
    }  
    
    
    private boolean sddzCreateReservedResources(String assetid, String rrName, JobContext ctx) throws Exception {    	
    	CMSUpdate.sddzAddOrUpdateReservedResourcesForAssetServer(assetid, rrName, ctx.getJobStateData().getOwner());
		CMSUpdate.sddzAddOrUpdateReservedResourcesForAsset(assetid, rrName, ctx.getJobStateData().getOwner());		
		return true;
    }  
}
