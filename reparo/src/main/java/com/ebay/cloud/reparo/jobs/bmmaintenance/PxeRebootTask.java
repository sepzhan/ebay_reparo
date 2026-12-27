package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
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
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class PxeRebootTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PxeRebootTask", "PXE_REBOOT_ASSET");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("PxebootTask", Entity.IPMI_SERVICE, "Call SPC API to set to pxe and reboot the asset using Salt API.");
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
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered on");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PXE_REBOOT);
			ctx.setResult(jsonResult);
			
			String owner = null;
			if (jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)) {
				owner = jsonResult.getString(JobConstants.OVERWRITE_OWNER);
			}
			
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
						asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);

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
					ctx.changeJobData(JobStatusEnum.ERROR, "Failed to set to PXE.");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
					if (!jsonResult.containsKey(JobConstants.PXE_SERVER) && (StringUtils.equalsIgnoreCase(type, "TessNode") || 
							(StringUtils.equalsIgnoreCase(type, "Baremetal") && StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)))) {
						
						//-----ADD TESS REBOOT API later, if it fails, try ipmi powerOff+powerOn like below
						boolean ipmireboot = BMRebootTask.powerOffOn(target, rackid, type, ctx, asset);
						jsonResult.put(JobConstants.PXE_SERVER, true);
						ctx.setResult(jsonResult);
						return ipmireboot;
					} else {
						// salt reboot
						String mfqdn = null;
						if (StringUtils.equalsIgnoreCase(type, "Warmcache") || jsonResult.containsKey(JobConstants.PXE_SERVER)) {
							mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
						} else {
							mfqdn = jsonInput.getString(JobConstants.NODE_SERVER);
						}
						jsonResult.put(JobConstants.PXE_SERVER, true);
						ctx.setResult(jsonResult);
						
						PaasResponse r = null;
						boolean succeed = false;
						SaltManager salt = SaltManager.getInstance();
						int counter = 0;
						boolean failed = false;
						do {
							if (counter > 0) {
								Thread.sleep(SaltManager.RETRY_SEC * 1000);
							}
							counter++;
							String sjid = salt.getJobId(mfqdn, PaasContext.getProperty("salt.cmd.maf.bm.noscript.reboot"));
							if (sjid != null) {
								Thread.sleep(PaasContext.getIntProperty("salt.reboot.delay", 5) * 1000);
								r = new PaasResponse("bmReboot", mfqdn, null, null, null);
								succeed = salt.checkHostRebootStatus(r, mfqdn, sjid);
								if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
									failed = true;
								} else {
									break;
								}
							} else {
								failed = true;
							}
							if (failed) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot attempt: " + counter + ". No response received from salt job: " + sjid);
							}
						} while (counter < SaltManager.RETRIES && failed);

						if (!succeed) {
							String failureMsg = "Failure executing BM reboot through salt api for host: " + mfqdn + " : " + ((r != null) ? r.getStatus().getMessage() : null);
							ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
							LOG.ERROR(this, failureMsg);
							//-------try set pxe + ipmi reset--------
							
							//String pxeretry = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOTSKIPREBOOT);
							//if (StringUtils.equalsIgnoreCase(pxeretry, "false")) {							
							//	ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE, skipping ipmi reset.");
							//	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
							//	ctx.setResult(jsonResult);
							//} else {
								boolean reset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
								if (reset) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE and initiated ipmi reset.");
									Thread.sleep(60000);
									return true;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE, ipmi reset failed.");
									jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
									ctx.setResult(jsonResult);
									return false;
								}
							//}
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted BM reboot through salt api.");
							Calendar calendar = Calendar.getInstance();
							Date curDate = calendar.getTime();
							SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
							String curDateStr = formatter.format(curDate);
							jsonResult.put(JobConstants.POWEREDON_DATE, curDateStr);
							
							//If OFF – power on (noticed that assets are going off after bios upgrades)
							Thread.sleep(60000);
							PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
									bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
							String powerStatus = statusResult.getPowerStatus();
							if (StringUtils.equalsIgnoreCase(powerStatus, "off")) {
								LOG.INFO(this, "Power status is OFF, powering ON before verifying if the asset is in minios");
								PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
										bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
								if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
									LOG.INFO(this, "Powered on " + target + " successfully in the process of pxereboot");
								}
							}
							return true;
						}
					}
				}
			}
			return false;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while trying to pxe-reboot the asset: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while trying to pxe-reboot the asset: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}

}