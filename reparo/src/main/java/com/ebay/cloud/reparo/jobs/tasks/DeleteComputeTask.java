package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionService;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.ironic.IronicProvisonService;
import com.ebay.cloud.reparo.bm.management.tess.TessDeleteServerRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DeleteComputeTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.deleteCompute.timeout", 180) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.DeleteCompute", "IAAS DELETE_COMPUTE");

    public static Entity describe() {
        return DescribeUtils.describeStage("DeleteComputeTask",
            Entity.IAAS_SERVICE,
            "Call IAAS/IRONIC to delete the compute; used for both node servers and VMs.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            int retries = PaasContext.getIntProperty("iaas.deleteCompute.retries", 3);
            int retryMsec = PaasContext.getIntProperty("iaas.deleteCompute.retrySec", 60) * 60;
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            String assetId = null;
            if(jsonResult.containsKey(JobConstants.TEST_PROVISION_ID)){
            	assetId = jsonResult.getString(JobConstants.TEST_PROVISION_ID);
            }
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DELETE_COMPUTE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "DeleteCompute");

            boolean force = false;
            if (jsonInput.containsKey(JobConstants.FORCE) || jsonResult.containsKey(JobConstants.FORCE)) {
                force = jsonInput.containsKey(JobConstants.FORCE) ? 
                		jsonInput.getBoolean(JobConstants.FORCE) : jsonResult.getBoolean(JobConstants.FORCE);
            }

            // Only a single target is expected for delete compute
            String target = jsonInput.getString(JobConstants.TARGETS);
            if(Validator.isRack(target)) {
            	target = jsonResult.getString(JobConstants.ASSET_TAG);
            }
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }

            if(StringUtils.isBlank(assetId)){
            	assetId = jsonResult.getString(JobConstants.ID);
            }
            if (StringUtils.isBlank(assetId)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                return false;
            }

            try {
            	String owner = null;
            	
            	try{
	            	EntityResult result = StateServer.getInstance().asset(null, assetId, 
	                        StateServer.SOURCE.DEFAULT);
	                Entity asset = result.getSingle();
	                owner = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)
                            ? jsonResult.getString(JobConstants.OVERWRITE_OWNER)
                            : asset.get(StateConstants.OWNER);
            	}catch(Exception ignore){}
            	if(StringUtils.equalsIgnoreCase(owner, "ironic")){
            		//IAAS can also be used to delete ironic server
            		owner = "stratus";
            	}
            	jsonResult.put(JobConstants.MANAGED_BY, owner);
            	
            	if(StateConstants.MANAGEDBY_Tess.equalsIgnoreCase(owner)){
            		String fqdn = null;
            		try{
	                	EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, StateServer.SOURCE.DEFAULT);
	                    Entity nodeServer = noderesult.getFirst();
	                    if (nodeServer != null) {
	                    	fqdn = nodeServer.get(StateConstants.FQDN);
	                    }   
            		}catch(Exception ignore){}
                	if(fqdn!=null && fqdn.indexOf(".")>0){
                		fqdn=fqdn.substring(0, fqdn.indexOf("."));
                		String[] arr = fqdn.split("-");
                		if(arr!=null && arr.length>3 && arr[3].toLowerCase().startsWith("tess")){
                			fqdn=arr[0]+"-"+arr[1]+"-"+arr[2];
                		}
                	}
                	if(fqdn==null){
                		fqdn="tess-reparo-"+assetId;
                	}
            		DefaultPerfromRequest deleteRequest = new DefaultPerfromRequest(assetId, fqdn, "delete server");
        			DefaultPerfromResponse deleteResponse = new DefaultPerfromResponse(fqdn,
        					ProvisionType.DELETE_SERVER);
        			TessDeleteServerRequest deleteServerRequest = new TessDeleteServerRequest(deleteRequest);
        			PerformResponse resp = deleteServerRequest.perform(deleteResponse);
        			if(!resp.getStatus()){
        				String rebootMsg = "Failure deleteing server " + target + " : " + 
    	                        resp.getResult().getString("response");    	                    
    	                    jsonResult.put(JobConstants.REASON, rebootMsg);
    	                    ctx.setResult(jsonResult);
    	                    LOG.ERROR(this, rebootMsg);
    	                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
    	                            rebootMsg);
    	                    return false;
        			}else{
        				ctx.changeJobData(JobStatusEnum.EXECUTING, "Tess delete server initiated. FQDN id:" + resp.getId()+" , Asset id: "+deleteServerRequest.getAssetId()+" , Endpoint: "+deleteServerRequest.getEndPoint());
	                    jsonResult.put(JobConstants.JOBID, ProvisionType.DELETE_SERVER+"@"+resp.getId());
	                    ctx.setResult(jsonResult);
	                    return true;
        			}
	            }else{
	                PaasResponse r = new PaasResponse("deleteCompute", target, null, null, null);
                    //	 though asset's managedBy is *ironic* ,it's not an ironic node for sure. need double check from ironic side.
	                Map<String, ?> ironicNodeInfo = null;
	                try {
	                    ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(assetId);
	                } catch (Exception exception) {
	                    if (!PaasContext.getBooleanProperty("auth.keystone.disabled", false)) {
	                        throw exception;
	                    }
	                    LOG.WARN(this, exception, "Ironic discovery disabled; use IAAS delete path for " + assetId);
	                }
	                if("ironic".equalsIgnoreCase(owner) && null != ironicNodeInfo){
						ProvisionService provisionService = new IronicProvisonService();
						PerformRequest pRequest = new DefaultPerfromRequest(assetId, "");
						PerformResponse pResponse = new DefaultPerfromResponse(assetId, ProvisionType.DELETE_SERVER);
						LOG.INFO(this, "load provision nodeserver for asset "+assetId);
						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, SOURCE.CMS);
						String ipAddress = null;
						String serverId = null;
						String tenant = null;
						if (null != noderesult && noderesult.getTotalNum() == 1) {
							Entity nodeserver = noderesult.getSingle();
							ipAddress = nodeserver.get(StateConstants.IPADDRESS);
							serverId = nodeserver.get("uuid");
							ICMSEntity tenantEntity = StateServer.getInstance().getTenantOfNodeServerByIP(ipAddress);
							tenant = (String)tenantEntity.getFieldValue("label");
							pRequest.setAttribute(BMManageConstants.IP_ADDRESS, ipAddress);
						} 
						provisionService.deleteServer(pRequest, pResponse);
						if (pResponse.getStatus()) {
							if(StringUtils.isNotBlank(ipAddress)){
								ctx.changeJobData(JobStatusEnum.EXECUTING,"delete server with ip " + ipAddress+". Detail :"+pResponse.getResult().toString());
							}else{
								ctx.changeJobData(JobStatusEnum.EXECUTING, "delete server with uuid " + serverId+". Detail : "+pResponse.getResult().toString());
							}
							jsonResult.put(JobConstants.IRONIC_TEST_PROVSION_OPERATION,JobConstants.IRONIC_TEST_PROVSION_DELETE);
							jsonResult.put(JobConstants.TEST_PROVISION_ID, assetId);
							jsonResult.put(JobConstants.IRONIC_SERVER_ID, serverId);
							jsonResult.put(JobConstants.IRONIC_TENANT, tenant);
							ctx.setResult(jsonResult);
							return true;
						}else {
							jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IRONIC);
							ctx.setResult(jsonResult);
							ctx.changeJobData(JobStatusEnum.ERROR, pResponse.getResult().toString());
							return false;
						}
	                }else{
	                	String computeip;
	                    if (jsonResult.containsKey(JobConstants.DELETE_IP)) {
	                        computeip = jsonResult.getString(JobConstants.DELETE_IP);
	                    } else if (jsonInput.containsKey(JobConstants.COMPUTE_IP)) {
	                        computeip = jsonInput.getString(JobConstants.COMPUTE_IP);
	                    } else {
	                        computeip = jsonResult.getString(JobConstants.JOBID);
	                    }                
	                    if (StringUtils.isEmpty(computeip)) {               
	                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
	                        ctx.setResult(jsonResult);
	                        ctx.changeJobData(JobStatusEnum.ERROR,
	                                "No IP address found for the node server");
	                        return false;
	                    }
	                    if (jsonInput.containsKey(JobConstants.REASON) && StringUtils.isNotBlank(jsonInput.getString(JobConstants.REASON))) {
	                        ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                String.format("Reason for Delete Compute: %s", jsonInput.getString(JobConstants.REASON)));
	                    }
	                    // Allow IP or FQDN of compute host
	                    
	                    //retry 3 times if delete compute fails
	                    int tries = 0;
	                    boolean ok = false;
	                    while (tries < retries && !ok) {
	                        tries++;
	                        ok = IaasManager.getInstance().deleteCompute(r, target, computeip, force);
	                        if (!ok) {
	                            try {
	                                Thread.sleep(retryMsec);
	                            } catch (Exception e) {
	                                //ignore
	                            }
	                        }
	                    }
	                    if (!ok) {
	                        String message = "Failure in delete compute on " + assetId + 
	                            " [" + computeip + "] : " + r.getStatus().getMessage();
	
	                        LOG.ERROR(this, message);
	                        FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
	                        FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
	                        if (fmap != null) {
	                            fault = fmap.getFault();
	                        }
	                        jsonResult.put(JobConstants.REASON, fault.toString());
	                        ctx.setResult(jsonResult);
	                        ctx.changeJobData(JobStatusEnum.EXECUTING,
	                                message);
	                        return false;
	                    } else {
	                        ctx.changeJobData(JobStatusEnum.EXECUTING,
	                            "DeleteCompute initiated on " + computeip + 
	                            ". IAAS Job id:" + r.getId());
	                        jsonResult.put(JobConstants.JOBID, r.getId());
	                        ctx.setResult(jsonResult);
	                        return true;
	                    }
	                }
	            }
                
            } catch (Exception xe) {
                String message = "Failure in delete compute on " + assetId;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
