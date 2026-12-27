package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCDHCPClient;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class PxebootTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PxebootTask", "PXEBOOT_ASSET");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("PxebootTask", Entity.IPMI_SERVICE, "Call SPC API to pxeboot the asset.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered on");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PXE_BOOT);
			ctx.setResult(jsonResult);
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				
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
		            	localIpmiResp = bmc.exeCommonIPMICommand("chassis power reset", 15, 1);
		            	if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("control: reset")){
		            		isPxeBoot = true;
		            	}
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
			            	isPxeBoot = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT));
			            }else {
			            	ctx.changeJobData(JobStatusEnum.EXECUTING, "spc test failed");
			            }
	        		}catch(Exception ignore) {}
	            }
				
				
				
				
				
				
				//if previous stage is shutdown and pause, check if lom is reachable and powered on?
				//String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
	            
	            
				if (!isPxeBoot) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
					PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
							bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
					if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
						LOG.INFO(this, "Powered on " + target + " successfully after setting to PXE");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset successfully to boot into minios.");
						StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.on.toString(),
								ctx.getJobStateData().getOwner(), "Powered on the asset to boot into minios");
					}
					jsonResult.put(JobConstants.PXE_SERVER, true);
					ctx.setResult(jsonResult);
					return true;
				}
			}
			return false;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while trying to pxeboot the asset: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while trying to pxeboot the asset: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}
	
}