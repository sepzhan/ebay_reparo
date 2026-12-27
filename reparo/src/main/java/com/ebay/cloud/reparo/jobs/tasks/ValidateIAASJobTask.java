package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.tess.TessServerStatusRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.SddzDualWriteContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;


public class ValidateIAASJobTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateIAASJob", "VALIDATE_IAAS_JOB");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateIAASJobTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to verify that the IAAS job completed successfully. If there any faults, they are reported.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();

        try {
            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
                    && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
            
            int TIMEOUT = 0;
            if (jsonResult.containsKey(JobConstants.VALIDATE_IAAS_JOB_TIME)) {
                TIMEOUT = jsonResult.getInt(JobConstants.VALIDATE_IAAS_JOB_TIME);
            }

            String jobType = "";
            if (jsonResult.containsKey(JobConstants.JOB_TYPE)) {
                jobType = jsonResult.getString(JobConstants.JOB_TYPE);
            }
            final long activateTime = Long.parseLong(jsonResult.getString(JobConstants.ACTIVATE_TIME));
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_IAAS_JOB);

            String assetId = null;
            if(jsonResult.containsKey(JobConstants.TEST_PROVISION_ID)){
            	assetId = jsonResult.getString(JobConstants.TEST_PROVISION_ID);
            }else if(jsonInput.containsKey(JobConstants.TARGETS)){
            	assetId = jsonInput.getString(JobConstants.TARGETS);
            }else if(jsonInput.containsKey(JobConstants.ID)){
            	assetId = jsonInput.getString(JobConstants.ID);
            }
            
            
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (Validator.isRack(target)) {
            	target = jsonResult.getString(JobConstants.ID);
            }
            
            if (StringUtils.isBlank(target)) {
            	String errorMsg = "create compute test failed. asset not found.";
				String reason = "\"assetfailures\":[";
				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                jsonResult.put(JobConstants.REASON, reason);
				ctx.setResult(jsonResult);
				
				
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                return JobConstants.TASKSTATUS.ERROR;
            }

//            if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
//                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
//                jsonResult.put(JobConstants.TRIGGER_BREAKFIX, true);
//                ctx.setResult(jsonResult);
//                ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for the job to complete");
//                LOG.ERROR(this, jobType + " Job timed out: " + ctx.getJobId());
//                return JobConstants.TASKSTATUS.TIMEOUT;
//            }

            final String jobid = jsonResult.containsKey(JobConstants.JOBID)?jsonResult.getString(JobConstants.JOBID):"";
            if (StringUtils.isBlank(jobid)) {
            	String errorMsg = "No IAAS job ID found to verify";
				String reason = "\"assetfailures\":[";
				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                jsonResult.put(JobConstants.REASON, reason);
				ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "No IAAS job ID found");
                return JobConstants.TASKSTATUS.ERROR;
            }

            PaasResponse r = new PaasResponse("jobResponse", null, null, null, null);
            boolean jobcompleted = false;

            try {
                boolean jobStatus = false;
                if(Validator.isTessJob(jobid)) {
                	assetId = jsonResult.getString(JobConstants.ID);
                	String fqdn = null;
                	
                	if(StringUtils.startsWithIgnoreCase(jobid, "DELETE_SERVER@")) {
                		fqdn = StringUtils.substringAfter(jobid, "@");
                	}
                	
                	if(StringUtils.isBlank(fqdn)) {                	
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
	                	if(StringUtils.isBlank(fqdn)){
	                		fqdn="tess-reparo-"+assetId;
	                	}
                	}
                	DefaultPerfromRequest getStatusRequest = new DefaultPerfromRequest(assetId, fqdn, "get server status");
        			DefaultPerfromResponse getStatusResponse = new DefaultPerfromResponse(jobid,
        					ProvisionType.SERVER_STATUS);
        			TessServerStatusRequest getServerStatusRequest = new TessServerStatusRequest(getStatusRequest);
        			PerformResponse result = getServerStatusRequest.perform(getStatusResponse);
        			if(jobid.toLowerCase().indexOf(ProvisionType.DELETE_SERVER.toString().toLowerCase())>-1){
        				if(!result.getStatus() && result.getResult().getString("response").indexOf("404")>-1){
        					ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" status is '404'");
        					return JobConstants.TASKSTATUS.COMPLETED;
	        			}else if(!result.getStatus() && result.getResult().getString("response").indexOf("endpoint not found")>-1){
	        				ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" endpoint not found, mark as 'Deleted'");
	        				return JobConstants.TASKSTATUS.COMPLETED;
	        			}else if(!result.getStatus() && "Deleted".equalsIgnoreCase(result.getResult().getString("response"))){
	        				ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" status is 'Deleted'");
	        				return JobConstants.TASKSTATUS.COMPLETED;
	        			}
        			}else if(jobid.toLowerCase().indexOf(ProvisionType.REBOOT_SERVER.toString().toLowerCase())>-1){
        				if(result.getStatus() && "completed".equalsIgnoreCase(result.getResult().getString("response"))){
	        				ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" status is 'Completed'");
	        				return JobConstants.TASKSTATUS.COMPLETED;
	        			}else if(!result.getStatus()){
	        				String errorMsg = "reboot failed."+r.getStatus().getMessage()!=null?(r.getStatus().getMessage()):"";
	        				String reason = "\"assetfailures\":[";
	        				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
	                        jsonResult.put(JobConstants.REASON, reason);
	                        ctx.setResult(jsonResult);
	        				ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" check status failed. "+result.getResult().getString("response"));
	        				return JobConstants.TASKSTATUS.ERROR;
	        			}
        			}else{
	        			if(result.getStatus() && "provisiond-ping-success".equalsIgnoreCase(result.getResult().getString("response"))){
	        				ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" status is 'Provisioned'");
	        				return JobConstants.TASKSTATUS.COMPLETED;
	        			}else if(!result.getStatus()){
	        				String errorMsg = "create compute test failed."+r.getStatus().getMessage()!=null?(r.getStatus().getMessage()):"";
	        				String reason = "\"assetfailures\":[";
	        				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
	                        jsonResult.put(JobConstants.REASON, reason);
	                        ctx.setResult(jsonResult);
	        				ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" check status failed. "+result.getResult().getString("response"));
	        				return JobConstants.TASKSTATUS.ERROR;
	        			}
        			}
        			if (((new Date()).getTime() / 1000) > activateTime + 7200) {
        				String errorMsg = "Timeout Waiting for the job to complete.";
        				String reason = "\"assetfailures\":[";
        				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                        jsonResult.put(JobConstants.REASON, reason);                        
                        jsonResult.put(JobConstants.TRIGGER_BREAKFIX, true);
                        ctx.setResult(jsonResult);
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" status is "+result.getResult().getString("response"));
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for the job to complete");
                        
                        LOG.ERROR(this, jobType + " Job timed out: " + ctx.getJobId());
                        return JobConstants.TASKSTATUS.TIMEOUT;
                    }else{
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, jobid+" status is "+result.getResult().getString("response")+". waiting for next check...");
    	                ctx.setResult(jsonResult);
    	                return JobConstants.TASKSTATUS.IN_FLIGHT;
                    }
                }else if(Validator.isReparoJob(jobid)) {
                    jobStatus = JobsManager.getInstance().getReparoJobStatus(r, jobid);
                }else if(StringUtils.equalsIgnoreCase(jobid, "IPMIRebootPASSED")) {
                    jobStatus = true;
                    r.getStatus().setStatusCode(PaasStatus.OK);
                    r.getStatus().setMessage("IPMI reboot succeeded.");
                }else if(StringUtils.equalsIgnoreCase(jobid, "IPMIRebootFAILED")) {
                    jobStatus = true;
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("IPMI reboot failed.");
                } else {
                    jobStatus = IaasManager.getInstance().getJobStatus(r, jobid, false);
                }
                if (!jobStatus) {
                    String jobErrorMsg = jobType + " Job failed. " + r.getStatus().getMessage();
                    LOG.ERROR(this, jobErrorMsg); 
                    if (Validator.isReparoJob(jobid)) {
                    	
                    } else {                      
                        FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                        FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                        if (fmap != null) {
                            fault = fmap.getFault();
                        }
                        String errorMsg = "create compute test failed."+r.getStatus().getMessage()!=null?(r.getStatus().getMessage()):"";
        				String reason = "\"assetfailures\":[";
        				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                        jsonResult.put(JobConstants.REASON, reason);
                        
                    }

                    ctx.changeJobData(JobStatusEnum.EXECUTING, jobErrorMsg);
                    ctx.setResult(jsonResult);
                    if (!JobConstants.REIMAGESERVER.equalsIgnoreCase(jobType) && !JobConstants.INSTANCE_OPERATION.equalsIgnoreCase(jobType)) {
                        StateUpdate.setHealth(target, r.getStatus().getErrorMessage(),
                                ctx.getJobStateData().getOwner(), "Maintenance" + " manual change.");
                        if (needDualWrite) {
							try {
								StateUpdate.sddzSetHealth(target, r.getStatus().getErrorMessage(),
										ctx.getJobStateData().getOwner(), "Maintenance" + " manual change.");
							} catch (Exception e) {
								LOG.ERROR(this, e, "sddz setHealth failed for target " + target);
							}
                        }
                    }
                    
                    return JobConstants.TASKSTATUS.ERROR;
                } else {
                	if (r.getStatus().getStatusCode() == PaasStatus.ERROR) {
                		String jobErrorMsg = jobType + " Job failed. " + r.getStatus().getMessage();
                        LOG.ERROR(this, jobErrorMsg); 
                        jsonResult.put(JobConstants.TRIGGER_BREAKFIX, true);
                        
                        String errorMsg = "create compute test failed."+r.getStatus().getMessage()!=null?(r.getStatus().getMessage()):"";
        				String reason = "\"assetfailures\":[";
        				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                        jsonResult.put(JobConstants.REASON, reason);

                        ctx.changeJobData(JobStatusEnum.EXECUTING, jobErrorMsg);
                        ctx.setResult(jsonResult);
                        if (!JobConstants.REIMAGESERVER.equalsIgnoreCase(jobType) && !JobConstants.INSTANCE_OPERATION.equalsIgnoreCase(jobType)) {
                            StateUpdate.setHealth(target, r.getStatus().getErrorMessage(),
                                    ctx.getJobStateData().getOwner(), "Maintenance" + " manual change.");
                            if (needDualWrite) {
								try {
									StateUpdate.sddzSetHealth(target, r.getStatus().getErrorMessage(),
											ctx.getJobStateData().getOwner(), "Maintenance" + " manual change.");
								} catch (Exception e) {
									LOG.ERROR(this, e, "sddz setHealth failed for target " + target);
								}
                            }
                        }
                        if(StringUtils.equalsIgnoreCase(JobUtil.getJobName(jobid), JobConstants.DELETECOMPUTE)){
                        	removeLeftOverIpxe(target);
                        }
                        return JobConstants.TASKSTATUS.ERROR;
                		
                	}else if (r.getStatus().getStatusCode() == PaasStatus.OK) {
                        if (!JobConstants.REIMAGESERVER.equalsIgnoreCase(jobType) && !JobConstants.CREATE_RESERVED_RESOURCE.equalsIgnoreCase(jobType) 
                        		&& !JobConstants.INSTANCE_OPERATION.equalsIgnoreCase(jobType) && !JobConstants.FIX_LOM.equals(jobType) && !JobConstants.POWER_CYCLE.equals(jobType)) {
                            StateUpdate.setHealth(target, "",
                                    ctx.getJobStateData().getOwner(), "Healthy manual change.");
                            if (needDualWrite) {
                								try {
                									StateUpdate.sddzSetHealth(target, "",
                											ctx.getJobStateData().getOwner(), "Healthy manual change.");
                								} catch (Exception e) {
                									LOG.ERROR(this, e, "sddz setHealth failed for target " + target);
                								}
                            }
                        }    
                        if (JobConstants.REIMAGESERVER.equalsIgnoreCase(jobType)) {
                        	jsonResult.put(JobConstants.REIMAGESERVER, false);
							ctx.setResult(jsonResult);
                        }
                        if (JobConstants.CREATECOMPUTE.equalsIgnoreCase(jobType) ||
                            JobConstants.CREATEVM.equalsIgnoreCase(jobType)) {
                            jsonResult.put(JobConstants.DELETE_IP, r.getId());
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                jobType + " created IP " + r.getId());
                        }
                        
                        if (jsonResult.containsKey(JobConstants.KICKOFFPXEJOB) && jsonResult.getBoolean(JobConstants.KICKOFFPXEJOB)) {
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Kicked off PXE Boot job");
                            r.setUser(PaasContext.getProperty("techrefresh.auto.user", "techrefresh_auto_user"));
                            try {
                                SddzDualWriteContext.setEnabled(needDualWrite);
                                JobsManager.getInstance().pxeboot(r, target, jsonInput.getString(JobConstants.PARENT), 
                                        jsonInput.getString(JobConstants.SERIAL_NUM), 
                                        jsonInput.getString(JobConstants.MAC), 
                                        jsonInput.getString(JobConstants.MANUFACTURER), 
                                        jsonInput.containsKey(JobConstants.BMC_IP) ? jsonInput.getString(JobConstants.BMC_IP) : "", 
                                        jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE) ? jsonInput.getString(JobConstants.CLASS_OF_SERVICE) : "",
                                                true);
                            } finally {
                                SddzDualWriteContext.clear();
                            }
                        }
                        
                        if(StringUtils.equalsIgnoreCase(JobUtil.getJobName(jobid), JobConstants.DELETECOMPUTE)){
                        	removeLeftOverIpxe(target);
                        }
                        
                        jsonResult.put(JobConstants.JOBID, r.getId());
                        ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            jobType + " " +r.getStatus().getMessage());
                        jobcompleted = true;
                    }
                }
            } catch (Exception xe) {
                String validateJobMsg = jobType + " Job failed with Exception:"+ xe.getMessage();
                LOG.ERROR(this, validateJobMsg+":"+target);
                String errorMsg = "create compute test failed. "+xe.getMessage();
				String reason = "\"assetfailures\":[";
				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                jsonResult.put(JobConstants.REASON, reason);
				ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, 
                    jobType + " job exception occured on target:" + target);
                
                if(StringUtils.equalsIgnoreCase(JobUtil.getJobName(jobid), JobConstants.DELETECOMPUTE)){
                	removeLeftOverIpxe(target);
                }
                
                return JobConstants.TASKSTATUS.ERROR;
            }
            
            if (jobcompleted) {
                ctx.setResult(jsonResult);
                return JobConstants.TASKSTATUS.COMPLETED; 
            } else {
            	if (((new Date()).getTime() / 1000) > activateTime + TIMEOUT) {
            		String errorMsg = "Timeout Waiting for the job to complete.";
    				String reason = "\"assetfailures\":[";
    				reason += "{\"assetId\":\""+assetId+"\",\"errorMessage\":\""+errorMsg+"\"}]";	        				
                    jsonResult.put(JobConstants.REASON, reason);    				
                    jsonResult.put(JobConstants.TRIGGER_BREAKFIX, true);
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Timeout Waiting for the job to complete");
                    LOG.ERROR(this, jobType + " Job timed out: " + ctx.getJobId());
                    
                    if(StringUtils.equalsIgnoreCase(JobUtil.getJobName(jobid), JobConstants.DELETECOMPUTE)){
                    	removeLeftOverIpxe(target);
                    }
                    
                    return JobConstants.TASKSTATUS.TIMEOUT;
                }else{
	                ctx.setResult(jsonResult);
	                return JobConstants.TASKSTATUS.IN_FLIGHT;
                }
            }
        } finally {
            rt.stop();
        }
    }
    
    
    public static void removeLeftOverIpxe(String target){
    	String assetId = "";
    	if(Validator.isAsset(target)){
			assetId = target;
		}else if (Validator.isFQDN(target)){
			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+target, 1, false);
			if(null != result && result.getTotalNum() == 1){
				Entity serverEntity = result.getSingle();
				assetId = serverEntity.get(StateConstants.ASSETID);
			}
		}
    	if(StringUtils.isNotBlank(assetId)){
    		String spcEndpoint = SPCCommonService.spcEndpointByAssetId(assetId, null, "tftp_fqdn");
			EntityResult assetResult = StateServer.getInstance().asset(null, assetId, SOURCE.CMS);
			String macAddr = "";
			String lomIp = "";
			if(null != assetResult && assetResult.getTotalNum() == 1){
				Entity asset = assetResult.getSingle();
				macAddr = asset.get(StateConstants.ETHMAC);
				lomIp = asset.get(StateConstants.LOMIP);
			}
			try {
				Validate.isTrue(StringUtils.isNotBlank(spcEndpoint), "spc not found");
				Validate.isTrue(StringUtils.isNotBlank(macAddr), "mac addr not found");
				Validate.isTrue(StringUtils.isNotBlank(lomIp),"lom ip not found");
				BMCSmartProxy.getInstance().deleteIPXE(spcEndpoint, macAddr, lomIp);
			} catch (Exception e) {
				LOG.ERROR(ValidateIAASJobTask.class, e,"failure to delete ipxe for "+target);
			}
    	}
		
    }
}
