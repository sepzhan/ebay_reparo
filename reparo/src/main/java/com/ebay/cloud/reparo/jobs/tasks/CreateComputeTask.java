package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.ironic.IronicProvisonService;
import com.ebay.cloud.reparo.bm.management.tess.TessCreateServerRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CreateComputeTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.createCompute.timeout", 120) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.CreateCompute", "IAAS CREATE_COMPUTE");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateComputeTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to create a compute on the asset.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_COMPUTE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.CREATECOMPUTE);
            
            String cos = null;
            String sku = null;
            String assetId = null;
            if(jsonResult.containsKey(JobConstants.TEST_PROVISION_ID)){
            	assetId = jsonResult.getString(JobConstants.TEST_PROVISION_ID);
            }
            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (Validator.isRack(target)) {
            	target = assetId;
            }
            
            String targetHost = target;
            if (StringUtils.isBlank(targetHost)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }
            
            if (StringUtils.isBlank(assetId)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                return false;
            }
            
            if(jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)) {
            	cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
            } else if (jsonResult.containsKey(StateConstants.CLASS_OF_SERVICE)) {
            	cos = jsonResult.getString(JobConstants.CLASS_OF_SERVICE);
            }
            
            if (jsonInput.containsKey(JobConstants.ASSET_TAG)) {
                target = jsonInput.getString(JobConstants.ASSET_TAG);
            } else if (jsonResult.containsKey(JobConstants.ASSET_TAG)) {
            	target = jsonResult.getString(JobConstants.ASSET_TAG);
            }
     
            if (jsonInput.containsKey(JobConstants.SKU)) {
                sku = jsonInput.getString(JobConstants.SKU);
            } else if (jsonResult.containsKey(JobConstants.SKU)) {
            	sku = jsonResult.getString(JobConstants.SKU);
            }
            
            String availabilityZone = null;
            if (jsonInput.containsKey(JobConstants.AVAILABILITY_ZONE)) {
            	availabilityZone = jsonInput.getString(JobConstants.AVAILABILITY_ZONE);
            } else if (jsonResult.containsKey(JobConstants.AVAILABILITY_ZONE)) {
            	availabilityZone = jsonResult.getString(JobConstants.AVAILABILITY_ZONE);
            } 
            
			try {
				PaasResponse r = new PaasResponse("createCompute", target, null, null, null);
				String owner = null;            	
            	try{
	            	EntityResult result = StateServer.getInstance().asset(null, assetId, 
	                        StateServer.SOURCE.DEFAULT);
	                Entity asset = result.getSingle();
                    owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)
                            ? jsonResult.getString(JobConstants.OVERWRITE_OWNER)
                            : asset.get(StateConstants.OWNER);
	                
            	}catch(Exception ignore){}
				if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
					DefaultPerfromRequest createRequest = new DefaultPerfromRequest(assetId, null, "create server");
        			DefaultPerfromResponse createResponse = new DefaultPerfromResponse(assetId,
        					ProvisionType.CREATE_SEVER);
        			TessCreateServerRequest createServerRequest = new TessCreateServerRequest(createRequest);
        			PerformResponse resp = createServerRequest.perform(createResponse);
        			if(!resp.getStatus()){
        				String rebootMsg = "Failure creating server " + assetId + " : " + 
    	                        resp.getResult().getString("response");    	                    
    	                    jsonResult.put(JobConstants.REASON, rebootMsg);
    	                    ctx.setResult(jsonResult);
    	                    LOG.ERROR(this, rebootMsg);
    	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
    	                            rebootMsg);
    	                    return false;
        			}else{
        				ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess create server initiated. Server id:" + resp.getId());
	                    jsonResult.put(JobConstants.JOBID, ProvisionType.CREATE_SEVER+"@"+resp.getId());
	                    ctx.setResult(jsonResult);
	                    return true;
        			}
				}else if ("ironic".equalsIgnoreCase(owner)) {
					IronicProvisonService ironicProvisonService = new IronicProvisonService();
					DefaultPerfromRequest perfromRequest = new DefaultPerfromRequest(assetId, "provision ironic node");
					String userTanent = PaasContext.getProperty("default.ironic.provision.tenant", "test_prod");
					String imageProfile = PaasContext.getProperty("reparo.reimage.ironic.default_test_profile",
							"bm-hardened-centos7-x86_64");
					perfromRequest.setAttribute(BMManageConstants.TENANT, userTanent);
					perfromRequest.setAttribute(BMManageConstants.IMAGE_PROFILE, IronicProvisonService.profileMapping.get(imageProfile));
					perfromRequest.setAttribute(BMManageConstants.SERVER_NAME, target);
					DefaultPerfromResponse perfromResponse = new DefaultPerfromResponse(assetId,
							ProvisionType.CREATE_SEVER);
					ironicProvisonService.createServer(perfromRequest, perfromResponse);
					if (perfromResponse.getStatus()) {
						String serverId = perfromResponse.getId();
						String statusUrl = PaasContext.getProperty("reparo.uri")+"/reparo/servers/serverstatus/"+assetId+"/"+userTanent+"/"+serverId;
						ctx.changeJobData(JobStatusEnum.EXECUTING, "CreateCompute initiated.serverId is : " + serverId+", build status :"+statusUrl);
						jsonResult.put(JobConstants.IRONIC_SERVER_ID, serverId);
						jsonResult.put(JobConstants.IRONIC_TEST_PROVSION_OPERATION,JobConstants.IRONIC_TEST_PROVSION_CREATE);
						ctx.setResult(jsonResult);
						return true;
					} else {
						String message = "Failure in create compute on " + assetId + " : "
								+ perfromResponse.getResult();
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IRONIC);
						ctx.setResult(jsonResult);
						ctx.changeJobData(JobStatusEnum.EXECUTING, message);
						return false;
					}
				} else {
					if (!IaasManager.getInstance().createCompute(r, target, cos, sku, targetHost, availabilityZone)) {
						String message = "Failure in create compute on " + assetId + " : " + r.getStatus().getMessage();
						LOG.ERROR(this, message);
						FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
						FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
						if (fmap != null) {
							fault = fmap.getFault();
						}
						jsonResult.put(JobConstants.REASON, fault.toString());
						ctx.setResult(jsonResult);
						ctx.changeJobData(JobStatusEnum.EXECUTING, message);
						return false;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"CreateCompute initiated. IAAS Job id:" + r.getId() + ", SKU: " + sku
										+ ", Profile name and version: "
										+ IaasManager.getInstance().getProfileNameAndVersion(sku));
						jsonResult.put(JobConstants.JOBID, r.getId());
						ctx.setResult(jsonResult);
						return true;
					}
				}

			} catch (Exception xe) {
                String message = "Failure in create compute on " + assetId;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
