package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.Date;
import net.sf.json.JSONObject;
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
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class BMRebootTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.BMRebootTask", "BM_REBOOT");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("BMRebootTask", Entity.SALT_SERVICE, "Call Salt to reboot BM.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String assetid = jsonInput.getString(JobConstants.TARGETS);
		String rackid = jsonInput.getString(JobConstants.RACKID);
		String type = jsonInput.getString(JobConstants.TYPE);
		EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
		Entity asset = result.getSingle();
		String lomip = asset.get(StateConstants.BMC_IPADDRESS);
		jsonResult.put(JobConstants.DHCP_LOM_IP, lomip);
		jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BM_REBOOT);
		ctx.setResult(jsonResult);

		try {
			rt.start();

			if (StringUtils.isBlank(assetid)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for asset");
				return false;
			}

			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
			String owner = null;
			if (jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)) {
				owner = jsonResult.getString(JobConstants.OVERWRITE_OWNER);
			}

			// salt reboot (graceful) for live or WC
			String fqdn = null;
			if (StringUtils.equalsIgnoreCase(type, "Warmcache") || jsonResult.containsKey(JobConstants.PXE_SERVER)) {
				fqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
				if (StringUtils.equalsIgnoreCase(type, "Warmcache")) {
					BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),
							asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
							asset.get(StateConstants.BMC_IPADDRESS), null);

					//String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOTSKIPREBOOT);
					boolean isPxeBoot = false;
		            try {
		            	String sku = asset.get(StateConstants.SKU);
		            	if(StringUtils.containsIgnoreCase(sku, "Dell-DCS7200I")){
		            		ctx.changeJobData(JobStatusEnum.EXECUTING, "sent raw command before proceed pxe for "+sku);            		            		
		    	            bmc.exeCommonIPMICommand("raw 0x00 0x08 0x03 0x08", 15, 2);
		                	boolean rawCommand  = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc,BMCOperation.BMCRAWCOMMAND));
		                	LOG.INFO(this, "pxeboot task raw command send result for asset "+assetid+":"+rawCommand);
		            	}
		            	
					} catch (Exception ignore) {
					}
		            
		            boolean efi = false;
		    		try{
		    			String assetId = assetid;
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
			            	String spcendpoint =SPCCommonService.spcEndpointByAssetId(assetid,null,"bmc_fqdn");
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
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
					}
				}
			} else {
				fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
			}
			
			if (!jsonResult.containsKey(JobConstants.PXE_SERVER) && (StringUtils.equalsIgnoreCase(type, "TessNode") || 
					(StringUtils.equalsIgnoreCase(type, "Baremetal") && StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)))) {
				//-----ADD TESS REBOOT API later, if it fails, try ipmi powerOff+powerOn like below
				return powerOffOn(assetid, rackid, type, ctx, asset);
			} else {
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
					String sjid = salt.getJobId(fqdn, PaasContext.getProperty("salt.cmd.maf.bm.reboot"));
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.reboot.delay", 5) * 1000);
						r = new PaasResponse("bmReboot", fqdn, null, null, null);
						succeed = salt.checkHostRebootStatus(r, fqdn, sjid);
						if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else {
							break;
						}
					} else {
						failed = true;
					}
					if (failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Reboot attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter < SaltManager.RETRIES && failed);

				if (!succeed) {
					String failureMsg = "Failure executing BM reboot through salt api for host: " + fqdn + " : "
							+ ((r != null) ? r.getStatus().getMessage() : null);
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);

					if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
						//------ipmi off and on
						return powerOffOn(assetid, rackid, type, ctx, asset);
					}
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted BM reboot through salt api.");
					return true;
				}
			}

		} catch (Exception xe) {
			String exMsg = "Exception while rebooting the asset";
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	public static boolean powerOffOn(String assetid, String rackid, String type, JobContext ctx, Entity asset) throws Exception {
		
		BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),
				asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
				asset.get(StateConstants.BMC_IPADDRESS), null);
		boolean off = false;
		boolean on = false;
		PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
				bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
		if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
			LOG.INFO(BMRebootTask.class, "Powered off " + assetid + " successfully in the process of reboot");
			ctx.changeJobData(JobStatusEnum.EXECUTING,
					"Powered off the asset successfully in the process of reboot.");
			off = true;
			// write to CMS
			StateUpdate.setPowerStatus(assetid, StateServerUtil.POWERSTATUS.off.toString(),
					ctx.getJobStateData().getOwner(),
					"Powered off the asset in the process of reboot during BM maintenance");
		} else {
			LOG.INFO(BMRebootTask.class, "Power off failed for " + assetid + " in the process of reboot");
		}
		if (!off) {
			ctx.changeJobData(JobStatusEnum.EXECUTING,
					"Failed to power off the asset in the process of reboot.");
			return false;
		} else {
			/*
			if (StringUtils.equalsIgnoreCase(type, "Warmcache")) {
				Thread.sleep(5000);
				// set to pxe
				String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
				if (StringUtils.equalsIgnoreCase(pxe, "false")) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
				}
			}*/
			PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
					bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
			if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
				LOG.INFO(BMRebootTask.class, "Powered on " + assetid + " successfully in the process of reboot");
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"Powered on the asset successfully in the process of reboot.");
				on = true;
				// write to CMS
				StateUpdate.setPowerStatus(assetid, StateServerUtil.POWERSTATUS.on.toString(),
						ctx.getJobStateData().getOwner(),
						"Powered on the asset in the process of reboot during BM maintenance");
				return true;

			} else {
				LOG.INFO(BMRebootTask.class, "Power on failed for " + assetid + " in the process of reboot");
			}
		}
		if (!on) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power on the asset in the process of reboot.");
			return false;
		}
		return false;
	}

}