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
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class MiniosCheckTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.minioscheck", "MINIOS_CHECK");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("MiniosCheckTask", Entity.IPMI_SERVICE,
				"Call SPC API to perform BMC poweron on the asset and verify if the asset is in minios.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);
			String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered on");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_MINIOS_CHECK);
			ctx.setResult(jsonResult);
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				
				String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
				if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
					LOG.INFO(this, "BMC test for " + target + " failed");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed. Lom is not reachable.");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test succeeded");
					int retry = PaasContext.getIntProperty("bmc.retry", 3);
					boolean on = false;
					PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
							bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
					String powerStatus = statusResult.getPowerStatus();
					if (StringUtils.equalsIgnoreCase(powerStatus, "off")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is in OFF state");
						if (!jsonResult.containsKey(JobConstants.INITIAL_POWER_STATUS)) {
							jsonResult.put(JobConstants.INITIAL_POWER_STATUS, "off");
							ctx.setResult(jsonResult);
						}
						//if maintid is #7 or #8, return true (skip poweron+minios check, as next stage is shutdown anyways)
						if (StringUtils.equals(maintId, "7") || StringUtils.equals(maintId, "8")) {
							return true;
						} else {
							Thread.sleep(5000);
							//set to pxe
							//String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
							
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
							
							//if (StringUtils.equalsIgnoreCase(pxe, "false")) {
				            if (!isPxeBoot) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
							}
							PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
									bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
							if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
								LOG.INFO(this, "Starting to power on " + target + " successfully");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset successfully, will wait for few minutes and verify if it is in minios.");
								on = true;
								StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.on.toString(), ctx.getJobStateData().getOwner(), "Powered on the asset to perform the scheduled maintenance");
							} else {
								LOG.INFO(this, "Power on failed");
							}
						}
					} else {
						if (!jsonResult.containsKey(JobConstants.INITIAL_POWER_STATUS)) {
							jsonResult.put(JobConstants.INITIAL_POWER_STATUS, "on");
							ctx.setResult(jsonResult);
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is in ON state");
						if(bmc.inMinios(true,true)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the asset is in minios.");
							return true;
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
							if (StringUtils.equals(maintId, "7") || StringUtils.equals(maintId, "8")) {
								return true;
							}
							//reset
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
							
							//if (StringUtils.equalsIgnoreCase(pxe, "false")) {
				            if (!isPxeBoot) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
								on = true;
								Thread.sleep(60000);
							}
				            
//							boolean reset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
//							if (reset) {
//								ctx.changeJobData(JobStatusEnum.EXECUTING, "Initiated power reset");
//								on = true;
//								Thread.sleep(60000);
//							}
						}
					}
					if(!on) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power on the asset");
					} else {
						if (assetInMinios(bmc, ctx)) {
							return true;
						} else {				
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
							if (StringUtils.equals(maintId, "7") || StringUtils.equals(maintId, "8")) {
								return true;
							}
						}
					}
				}
			}
			return false;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while verifying the asset is in minios: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while verifying the asset is in minios: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}
	
	
	public static boolean assetInMinios(BMC bmc, JobContext ctx) throws InterruptedException {
		//Thread.sleep(PaasContext.getIntProperty("post.poweron.delay", 300) * 1000);
		long wait = System.currentTimeMillis();
		long maxwait = wait + (PaasContext.getIntProperty("post.poweron.extended.delay", 900) * 1000);
		try {
			String ip = bmc.ospLookupIP(bmc.getETHMAC());			
			if(Validator.isIPAddress(ip)) {
				boolean pingable = NetworkUtil.ping(ip, 3);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "minios ip detected: "+ip+", pingable="+pingable);
			}
		}catch(Exception ignore) {}
		while (wait <= maxwait) {
			if(bmc.inMinios(true, true)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the asset is in minios.");
				return true;
			} else {
				Thread.sleep(60000);
				wait = System.currentTimeMillis();
			}
		}
		return false;
	}
}
