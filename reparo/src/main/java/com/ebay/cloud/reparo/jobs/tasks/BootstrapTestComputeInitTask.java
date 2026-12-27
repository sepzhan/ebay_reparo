package com.ebay.cloud.reparo.jobs.tasks;

import java.util.List;

import org.apache.commons.lang3.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class BootstrapTestComputeInitTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.BootstrapEnvironmentInitTask", "Initialize BootstrapTestCompute init task");

    public static Entity describe() {
        return DescribeUtils.describeStage("BootstrapEnvironmentInitTask",
            Entity.CMS_SERVICE,
            "Verfies if nodeserver exists on any of the assets and picks up a random asset to run create compute.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        final String target = jsonInput.getString(JobConstants.TARGETS);

        RollingTimer rt = Task.copy();
        try {
            rt.start();

            //checks if nodeserver exists and pick one healthy asset to test create compute
            EntityResult assets = StateServer.getInstance().assets(target.trim(),
                true, StateServer.SOURCE.DEFAULT);
            String assetToTestCompute = null;
            String assetBestToTestCompute = null;
            long maxTryInterval = -1;
            long tryTime = System.currentTimeMillis();
            JSONObject userDataJSON = null;
            for (Entity entity: assets.getResult()) {
            	String sku = entity.get(StateConstants.SKU);
            	if(StringUtils.isNotBlank(sku)){
            		int idx = sku.indexOf("-");
            		if(idx != -1){
            			idx = sku.indexOf("-",idx+1);
            			if (idx != -1){
            				String serverModel = sku.substring(0, idx);
            				if(PaasContext.getListProperty("iaas.createCompute.exclude.skus").contains(serverModel)){
            					 jsonResult.put(JobConstants.SKIP_CREATE_COMPUTE, true);
            	                 ctx.setResult(jsonResult);
            	                 // CLCM-4972
            	                 ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped test create compute, " +sku +
       			                         " has no configured image profile");
							   	 return true;
            				}
            			}
            		}
            	}
                EntityResult nresult = StateServer.getInstance().nodeServerLogicalOnAsset(entity.getName(), StateServer.SOURCE.DEFAULT);
                if (nresult != null && nresult.getTotalNum() == 1) {
                    Entity nodeServer = nresult.getSingle();
                    jsonResult.put(JobConstants.NODE_SERVER_IP, nodeServer.getName());
                    ctx.setResult(jsonResult);
                    List<String> errorCodes = PaasContext.getListProperty("iaas.errorcode.testCompute");
                    String health = null;
                    if (entity.contains(StateConstants.HEALTH)) {
                    	health = entity.get(StateConstants.HEALTH);
                    }
                    boolean good = true;
                    if (StringUtils.isNotBlank(health) && errorCodes != null){
                    	for (String code: errorCodes){
                    		if (health.contains("\"errorCode\":\""+code+"\"")){
                    			good = false;
                    			ctx.changeJobData(JobStatusEnum.EXECUTING, "Previous test compute operation failed or server has a failed provisioning/deprovisioning error message on : " + entity.getName() +
                                        " It has a node server: " + nodeServer.getName());
                                    LOG.INFO(this, "Previous test compute operation failed or server has a failed provisioning/deprovisioning error message on : " + entity.getName() + ". It has a node server " + nodeServer.getName());
                    		}
                    	}
                    }
                    
                    if(good){
                    	 ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped test create compute, " + entity.getName() +
                    			                         " has node::server " + nodeServer.getName());
                    	 LOG.INFO(this, entity.getName() + " has node::server " + nodeServer.getName());
                    	 return true;
                    }
                } else {
                    if (!StringUtils.isBlank(entity.get(StateConstants.HEALTHSTATUS)) && 
                    		entity.get(StateConstants.HEALTHSTATUS).equalsIgnoreCase("Healthy")) {
                    	String userData = entity.get(StateConstants.USERDATA);
                    	assetToTestCompute = entity.getName();
                    	
                    	if(StringUtils.isNotBlank(userData)){
                    		try {
                    			userDataJSON = JSONObject.fromObject(userData);
							} catch (Exception e) {
								LOG.DEBUG(this, "not correct format userData for asset :"+entity.getName());
							}
                    		if(null == userDataJSON){
                    			userDataJSON = new JSONObject();
                    		}
                    	}else{
                    		userDataJSON = new JSONObject();
                    	}
                    	if(userDataJSON.containsKey(JobConstants.LATEST_TESTCREATECOMPUTE)){
                    		JSONObject testCreateCompute = userDataJSON.getJSONObject(JobConstants.LATEST_TESTCREATECOMPUTE);
                    		long lastTryTime = testCreateCompute.getLong(JobConstants.TRY_CREATECOMPUTE_TIME);
                    		long interval = tryTime - lastTryTime;
                    		if(interval > maxTryInterval){
                    			maxTryInterval = interval;
                    			assetToTestCompute = entity.getName();
                    			if(testCreateCompute.containsKey(JobConstants.TRY_CREATECOMPUTE_RESULT) && testCreateCompute.getBoolean(JobConstants.TRY_CREATECOMPUTE_RESULT)){
                    				assetBestToTestCompute = entity.getName();
                    			}
                    		}
                    		
                    	}else{
                    		 assetToTestCompute = entity.getName();
                             ctx.changeJobData(JobStatusEnum.EXECUTING, "Healthy asset found for test provisioning: " + entity.getName());
                             break;
                    	}
                       
                    }
                }
            }

            if(StringUtils.isNotBlank(assetBestToTestCompute)){
            	assetToTestCompute = assetBestToTestCompute;
            }
            if(StringUtils.isBlank(assetToTestCompute)){
            	 jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                 ctx.setResult(jsonResult);
                 ctx.changeJobData(JobStatusEnum.ERROR, "No healthy asset found to test create compute in rack - " + target);
                 return false;
            }
            
            JSONObject testCreateCompute = new JSONObject();
            testCreateCompute.put(JobConstants.TRY_CREATECOMPUTE_TIME, tryTime);
            testCreateCompute.put(JobConstants.TRY_CREATECOMPUTE_RESULT, false);
            userDataJSON.put(JobConstants.LATEST_TESTCREATECOMPUTE, testCreateCompute);
            StateUpdate.setReparoUserData(assetToTestCompute, userDataJSON, ctx.getJobStateData().getOwner(), "record detail info for latest test create compute with asset "+assetToTestCompute);

            //get all required input fields for create/delete/validate compute and save them in jsonResult
            jsonResult.put(JobConstants.ID, assetToTestCompute);
            jsonResult.put(JobConstants.TEST_PROVISION_ID, assetToTestCompute);
            jsonResult.put(JobConstants.LATEST_TESTCREATECOMPUTE_ASSET, assetToTestCompute);
            EntityResult result = StateServer.getInstance().asset(target, assetToTestCompute,
                StateServer.SOURCE.DEFAULT);
            Entity asset = result.getSingle();
            String sku = asset.get(StateConstants.SKU);
            String accountLabel = asset.get(StateConstants.ACCOUNT_LABEL);
            String accountOdbId = asset.get(StateConstants.ACCOUNT_ODB_ID);
            String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
            String tag = asset.get(StateConstants.TAG);

            if (StringUtils.isNotBlank(sku) && 
                StringUtils.isNotBlank(accountLabel) && 
            	StringUtils.isNotBlank(accountOdbId) && 
                StringUtils.isNotBlank(cos) &&
            	StringUtils.isNotBlank(tag)) {
                jsonResult.put(JobConstants.SKU, sku);
                jsonResult.put(JobConstants.ACCOUNT_LABEL, accountLabel);
                jsonResult.put(JobConstants.ACCOUNT_ODB_ID, accountOdbId);
                jsonResult.put(JobConstants.CLASS_OF_SERVICE, cos);
                jsonResult.put(JobConstants.ASSET_TAG, tag);
            } else {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString()); //TODO: check with TOD if this is hard failure or soft failure
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "one or more required fields to create compute is null for rack - " + target);
                return false;
            }
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, 
                "Bootstrap rack test compute initialization failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Bootstrap rack test compute initialization failure");
            return false;
        } finally {
            rt.stop();
        }

        ctx.setResult(jsonResult);
        return true;
    }
}
