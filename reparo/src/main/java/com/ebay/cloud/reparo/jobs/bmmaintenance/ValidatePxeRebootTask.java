package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ValidatePxeRebootTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.validatepxereboot", "VALIDATE_PXE_REBOOT");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidatePxeRebootTask", Entity.IPMI_SERVICE, "Verify if the asset is in minios and perform health check.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);
			String type = jsonInput.getString(JobConstants.TYPE);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to verify minios status");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PXE_REBOOT);
			ctx.setResult(jsonResult);

			/*// ------make sure live server fqdn went down before checking the asset is in minios------
			String fqdn = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
			if (StringUtils.isNotBlank(fqdn)) {
				// wait for the server to go down and come up and call health check api
				boolean isAlive = true;
				int timeAlive = 0;
				int maxAlive = 120;
				// wait 1min for server to go down
				while (isAlive && (timeAlive < maxAlive)) {
					Thread.sleep(15000);
					isAlive = NetworkUtil.ping(fqdn, 1);
					LOG.INFO(ValidateBMRebootTask.class, "Waiting for server to go down, isAlive: " + isAlive);
					timeAlive += 15;
				}
				if (isAlive && (timeAlive >= maxAlive)) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Server did not go down in the process of pxe-reboot.");
					return false;
				}
			}*/

			BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
					asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
			if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
				// health check
				String mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
				PaasResponse r = new PaasResponse("bmHealthPostPxeReboot", mfqdn, null, null, null);
				boolean healthy = ValidateBMRebootTask.checkHealth(r, mfqdn, ctx);
				if (!healthy) {
					String failureMsg = "Health check post pxe-reboot failed for: " + mfqdn + " : " + r.getStatus().getMessage();
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check post pxe-reboot succeeded.");
					return true;
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Retrying pxe-reboot.");
				//RETRY PXE-REBOOT							
				//String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOTSKIPREBOOT);
				
				boolean isPxeBoot = false;
	            try {
	            	String sku = asset.get(StateConstants.SKU);
	            	if(StringUtils.containsIgnoreCase(sku, "Dell-DCS7200I")){
	            		ctx.changeJobData(JobStatusEnum.EXECUTING, "sent raw command before proceed pxe for "+sku);            		            		
	    	            bmc.exeCommonIPMICommand("raw 0x00 0x08 0x03 0x08", 15, 2);
	                	boolean rawCommand  = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc,BMCOperation.BMCRAWCOMMAND));
	                	LOG.INFO(this, "pxeboot task raw command send result for asset "+target+":"+rawCommand);
	            	}
	            	
				} catch (Exception ignore) {
				}
	            
	            boolean efi = false;
	    		try{
	    			String assetId = target;
	    			if(StringUtils.isBlank(assetId)) {
	    				assetId = bmc.getAssetId();
	    			}
	    			Boolean cachedEFI = (Boolean)(CacheManager.getInstance().get("efi_"+assetId));
	    			if(cachedEFI==null) {  
	    				String res = StateServer.getInstance().getEFIOfAsset(assetId);
	    				if(StringUtils.isNotBlank(res)) {
	    					efi = Boolean.parseBoolean(res);
	    					CacheManager.getInstance().set("efi_"+assetId, efi, 24*3600);
	    				}
	        		}else {
	        			efi = cachedEFI;
	        		}
	    			
	    		}catch(Exception ignore) {}
	    		
        		ctx.changeJobData(JobStatusEnum.EXECUTING, "pxebooting through ipmi with efi option = "+efi);            		            		

        		try {
		            String localIpmiResp = bmc.exeCommonIPMICommand("chassis bootdev pxe"+(efi?" options=efiboot":""), 15, 2);
		            
		            if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("device to pxe")){
		            	isPxeBoot = true;
		            }
        		}catch(Exception ignore) {}
				
				
        		if(!isPxeBoot){
	        		ctx.changeJobData(JobStatusEnum.EXECUTING, "pxebooting through ipmi failed. failover to spc");            		            		

	        		try {
		            	String spcendpoint =SPCCommonService.spcEndpointByAssetId(target,null,"bmc_fqdn");
		                boolean spcTrigger = false;
		                if(StringUtils.isNotBlank(spcendpoint)){
		                	spcTrigger = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST));
		                }
			            if(spcTrigger){
			            	ctx.changeJobData(JobStatusEnum.EXECUTING, "spc test is ok, proceed pxe boot with spc api");
			            	isPxeBoot = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOTSKIPREBOOT));
			            }else {
			            	ctx.changeJobData(JobStatusEnum.EXECUTING, "spc test failed");
			            }
	        		}catch(Exception ignore) {}
	            }
        		
				//if (StringUtils.equalsIgnoreCase(pxe, "false")) {
        		if(!isPxeBoot) {
					ctx.changeJobData(JobStatusEnum.ERROR, "Failed to set to PXE. Unable to retry pxe-reboot.");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
					boolean ipmireboot = BMRebootTask.powerOffOn(target, rackid, type, ctx, asset);
					jsonResult.put(JobConstants.PXE_SERVER, true);
					ctx.setResult(jsonResult);
					if (ipmireboot) {
						if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
							// health check
							String mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
							PaasResponse r = new PaasResponse("bmHealthPostPxeReboot", mfqdn, null, null, null);
							boolean healthy = ValidateBMRebootTask.checkHealth(r, mfqdn, ctx);
							if (!healthy) {
								String failureMsg = "Health check post pxe-reboot failed for: " + mfqdn + " : " + r.getStatus().getMessage();
								jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
								ctx.setResult(jsonResult);
								LOG.ERROR(this, failureMsg);
								ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
								return false;
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check post pxe-reboot succeeded.");
								return true;
							}
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
						}
					}
				}
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Please boot into minios before resuming the job.");
				return false;
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while verifying the asset is in minios: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING,
					"Exception occurred while verifying the asset is in minios: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}

}