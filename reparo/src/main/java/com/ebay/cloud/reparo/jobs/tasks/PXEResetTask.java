package com.ebay.cloud.reparo.jobs.tasks;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.auth.EbayLdap;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.helpers.JobReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCDHCPClient;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.ironic.IronicObjects.Node;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.healthstatus.FixAssetContext.Stage;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;



public class PXEResetTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.PXEReset", "IAAS PXE_RESET");

    public static Entity describe() {
        return DescribeUtils.describeStage("PXEResetTask",
            Entity.IPMI_SERVICE,
            "Call IPMI to PXE boot the asset to the MiniOS. If the PXE boot fails, a set of diagnostics is performed (LOM IP check, ping, port active) and reported.");
    }

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JobContext jobContext = ctx;

			final ExecutorService executorService = Executors.newSingleThreadExecutor();
			Future<Boolean> future = executorService.submit(new Callable<Boolean>() {
				public Boolean call() throws Exception {
					return executeAsync(jobContext);
				}
			});
			try {
				return future.get(PaasContext.getIntProperty("pxeboot.trigger.timeout", 2400)+1200, TimeUnit.SECONDS);
			} catch (TimeoutException ex) {
				String message = "Timeout while pxe booting asset";
				jobContext.setInResult(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
				jobContext.changeJobData(JobStatusEnum.EXECUTING, message);
			} catch (InterruptedException ex) {
				String message = "Interrupted while pxe booting asset";
				jobContext.setInResult(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
				jobContext.changeJobData(JobStatusEnum.EXECUTING, message);
			} catch (Exception ex) {
				String message = "Exception while pxe booting asset";
				jobContext.setInResult(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
				jobContext.changeJobData(JobStatusEnum.EXECUTING, message);
			} finally {
				if (future != null && !future.isDone()) {
					future.cancel(true);
				}
				executorService.shutdownNow();
			}
			return false;

		} finally {

			rt.stop();
		}
	}

    public boolean executeAsync(JobContext ctx) throws Exception {
    	final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_PXE_BOOT);
        jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
        jsonResult.put(JobConstants.ACTIVATE_TIME_MST, getGMTTime());
        
        String rackid = "";
        if(jsonInput.containsKey(JobConstants.PARENT)) {
            rackid = jsonInput.getString(JobConstants.PARENT);
        } else if(jsonResult.containsKey(JobConstants.PARENT)){
            rackid = jsonResult.getString(JobConstants.PARENT);
        }
        // Only a single target is expected for reboot
        final String target = jsonInput.getString(JobConstants.TARGETS);
        if (StringUtils.isBlank(target)) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
            return false;
        }
        
        String mac = null;
        if (jsonInput.containsKey(JobConstants.MAC)) {
            mac = jsonInput.getString(JobConstants.MAC);
        }
        if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
        	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
        }
        String manufacturer = null;
        if (jsonInput.containsKey(JobConstants.MANUFACTURER)) {
            manufacturer = jsonInput.getString(JobConstants.MANUFACTURER);
        }
        String bmc_ip = null;
        if (jsonInput.containsKey(JobConstants.BMC_IP)) {
            bmc_ip = jsonInput.getString(JobConstants.BMC_IP);
        }
        String serial = null;
        if (jsonInput.containsKey(JobConstants.SERIAL_NUM)) {
        	serial = jsonInput.getString(JobConstants.SERIAL_NUM);
        }
        String ethmac = null;
        if(jsonInput.containsKey(JobConstants.ETHMAC)){
        	ethmac = jsonInput.getString(JobConstants.ETHMAC);
        }
        String sku = null;
        if(jsonInput.containsKey(JobConstants.SKU)){
        	sku = jsonInput.getString(JobConstants.SKU);
        }
        
        if(StringUtils.isBlank(mac) || StringUtils.isBlank(manufacturer) || StringUtils.isBlank(bmc_ip) || StringUtils.isBlank(serial) || StringUtils.isBlank(ethmac) || StringUtils.isBlank(sku)){
        	EntityResult result = StateServer.getInstance().asset(rackid, target, 
                    StateServer.SOURCE.DEFAULT);
        	if(null == result || result.getTotalNum() != 1){
        		jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found in CMS");
                return false;
        	}
        	Entity asset = result.getSingle();
        	mac =  asset.get(StateConstants.MAC);
        	manufacturer = asset.get(StateConstants.MANUFACTURER);
        	bmc_ip = asset.get(StateConstants.BMC_IPADDRESS);
        	ethmac = asset.get(JobConstants.ETHMAC);
        	serial = asset.get(StateConstants.SERIAL);
        	sku = asset.get(StateConstants.SKU);
        	
        	jsonResult.put(JobConstants.SERIAL_NUM, serial);
        }
        
        
        int attempt = 0;
        if (jsonResult.containsKey("attempt")) {
        	attempt = jsonResult.getInt("attempt") + 1;
        }
        jsonResult.put("attempt", attempt);
        ctx.setResult(jsonResult);

		Boolean result = false;
       try {
	    	// Ironic VLAN handling is disabled.
	    	// if(!flippingVlanForIronicVrfNodeBeforePXE(ctx, target, jsonResult)) {
	    	// 	return false;
	    	// }

            PaasResponse r = new PaasResponse("pxeBootAsset", target, null, null, null);
           
            BMC bmc = new BMC(rackid, target, manufacturer, 
                mac, ethmac, null, bmc_ip, null);
            String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
            boolean skipMacCheck = jsonResult.containsKey(StateConstants.SKIP_MAC_CHECK)?jsonResult.getBoolean(StateConstants.SKIP_MAC_CHECK):false;
            if(StringUtils.isNotBlank(lomIP)){
            	bmc.setLomIp(lomIP);
            }
            
            if(!skipMacCheck){
	            String checkedMac = bmc.bmcMacAddressCheck(null, false);
	            boolean macMissMatch = false;
	            if(StringUtils.isNotBlank(checkedMac) && Validator.isMacAddress(checkedMac) && !StringUtils.equalsIgnoreCase(checkedMac, mac)){
	            	macMissMatch = true;
	            }
	            if(macMissMatch){
	            	ctx.changeJobData(JobStatusEnum.EXECUTING, "retrieved mac address ["+checkedMac.toUpperCase()+"] for lomip ["+bmc.getLOMIP()+"] not matched with current asset ilomMacAddress ["+mac.toUpperCase()+"],fail to perform pxe on this asset" );
	            	return false;
	            }
            }
            
            try{
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "start to remove existing 01-mac if any" );
            	ValidateIAASJobTask.removeLeftOverIpxe(target);            	
            }catch(Exception ignore){}
            
            
            
            boolean isPxeBoot = false;
            
            try {
            	if(StringUtils.containsIgnoreCase(sku, "Dell-DCS7200I")){
            		ctx.changeJobData(JobStatusEnum.EXECUTING, "sent raw command before proceed pxe");            		            		
    	            bmc.exeCommonIPMICommand("raw 0x00 0x08 0x03 0x08", 15, 2);
                	boolean rawCommand  = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc,BMCOperation.BMCRAWCOMMAND));
                	LOG.INFO(this, "raw command send result for asset "+target+":"+rawCommand);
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
            String localIpmiResp = bmc.exeCommonIPMICommand("chassis bootdev pxe"+(efi?" options=efiboot":""), 15, 2);
            
            if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("device to pxe")){
            	localIpmiResp = bmc.exeCommonIPMICommand("chassis power reset", 15, 1);
            	if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("control: reset")){
            		isPxeBoot = true;
            	}
            }
            if(!isPxeBoot){
            	String spcendpoint =SPCCommonService.spcEndpointByAssetId(target,null,"bmc_fqdn");
            	
                LOG.DEBUG(this, "spc endpoint :"+spcendpoint);
                boolean spcTrigger = false;
                if(StringUtils.isNotBlank(spcendpoint)){
                	spcTrigger = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST));
                }
                jsonResult.put(JobConstants.SPC_TRIGGER, spcTrigger);
	            if(spcTrigger){
	            	ctx.changeJobData(JobStatusEnum.EXECUTING, "spc test is ok, proceed pxe boot with spc api");
	            	isPxeBoot = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT));
	            }else{
	            	ctx.changeJobData(JobStatusEnum.EXECUTING, StringUtils.isNotBlank(spcendpoint)?"spc test is not ok, fall back to proceed pxe boot by ssh to dhcp server":"no spc found,proceed pxe boot by ssh to dhcp server");
	            	isPxeBoot = Boolean.valueOf(BMCDHCPClient.getInstance().performCmd(bmc, BMCOperation.PXEBOOT, null));
	            }
            }
            ctx.setResult(jsonResult);
           
//            if (!bmc.bmcPXEBoot()) {
            if (!isPxeBoot) {
                String message = "Failure to pxe boot asset (IPMI pxe command failed): " + 
                    target + ". " + diagnoseFault(bmc.getLOMIP());
                FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                FaultReport.FAULT fault = FaultReport.FAULT.MINIOS;
                if (fmap != null) {
                    fault = fmap.getFault();
                }
                jsonResult.put(JobConstants.REASON, fault.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, message);
                ctx.setResult(jsonResult);
                result = false;
                return result;
            } else {
            	
            	jsonResult.put(StateConstants.LOMIP, bmc.getLOMIP()==null?bmc.getAltLOMIP():bmc.getLOMIP());
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    jsonResult.containsKey(JobConstants.SPC_TRIGGER) && jsonResult.getBoolean(JobConstants.SPC_TRIGGER)?"PXE boot initiated, awaiting boot into minios and trigger asset registration.":"PXE boot initiated, awaiting minios log creation.");
                ctx.setResult(jsonResult);
                markSkipLockAssetWhenPxe(target,ctx);
                result = true;
                
            	if(PaasContext.getBooleanProperty("consolelogging.enable", false)) {
            		try{            			
            			bmc.changeAllPasswords();
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials to temporary ones succeeded");
                        
            			Thread.sleep(10*1000);
            			String logString = bmc.solActivate(2400, false, "rex:(.*)minios-[a-zA-Z0-9]+ login(.*)", "reparo_admin1");
            			
            			///
            			if(StringUtils.isNotBlank(logString)){
	            			LOG.DEBUG(this, "pxeboot log for asset "+target+" is >>>"+ logString);
	                		
//	                		JSONObject userData = StateServer.getInstance().getReparoUserData(target);
//	                        if (userData == null) {
//	                            userData = new JSONObject();
//	                        }
	                        JSONObject pxebootLogData = new JSONObject();
	                        Pattern pattern = Pattern.compile("(.*)minios-[a-zA-Z0-9]+ login(.*)", Pattern.DOTALL);
	                        Matcher match = pattern.matcher(logString);
	                        pxebootLogData.put("result", match.matches());
	                        pxebootLogData.put("time", System.currentTimeMillis());
	                        pxebootLogData.put("details", logString);
	                        
//	                        userData.put("latest_pxebootlog", pxebootLogData);
//	                        StateUpdate.setReparoUserData(target, userData, "reparo_admin", "Set latest pxeboot log");
	                        
	                        //CLCM-5869 Stop Reparo form attaching pxeboot.log files to SNow tickets
	                        /*
	                        try {
	                            Entity ticket = LifeCycleManager.getInstance().checkBreakfixTicket(target, false);
	                            if(ticket != null) {
	                                String ticketId = ticket.get(StateConstants.ID);
	                                boolean rt = TraceAndSnowService.getService().addAttachment(ticketId, "pxeboot.log", logString, "0", false);
	                                if(rt) {
	                                	LOG.INFO(this, "success upload pxe boot log for " + target + " to ticket " + ticketId);
	                                }else {
	                                	LOG.INFO(this, "fail upload pxe boot log for " + target + " to ticket " + ticketId);
	                                }
	                            }
	                        } catch (Exception e) {
	                            LOG.ERROR(this, "error happens during upload log to trace ticket");
	                        }
	                        */
	                        
	                        try {
	                            MongoReparoLogfileDao.getInstance().createEntry(target, "", "pxe-boot", match.matches() ? "":"error boot into minios", logString, match.matches(), null);
	                        } catch (Exception e) {
	                            LOG.ERROR(this, "error happens during write log to mongodb");
	                        }
            			}else{
            				jsonResult.put(JobConstants.FIXASSET_PXE_LOG_NULL, true);
            	            ctx.setResult(jsonResult);
            	            
            	            try {
	                            MongoReparoLogfileDao.getInstance().createEntry(target, "", "pxe-boot", "error boot into minios", "error boot into minios, didn't get any response from pxeboot console", false, null);
	                        } catch (Exception e) {
	                            LOG.ERROR(this, "error happens during write log to mongodb");
	                        }
            			}
                        ///
            			
            			if(StringUtils.isNotBlank(logString) && logString.length()>600){
            				logString = "..."+logString.substring(logString.length()-600);
            			}
            			ctx.changeJobData(JobStatusEnum.EXECUTING, "pxeboot console log is:" + logString);
            			
            			
            			
            		} catch(Exception e){
            			LOG.ERROR(this, "Failed initiating sol activation: "+e.getMessage());
            		}finally {
            			try {
        	            	String credential = "console___reparo_admin1";                    
        	        		String consoleLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.console.username"), 2);
        	        		String cloudmgrLatest = BMC.getLatestIPMIPassword(PaasContext.getProperty("ipmi.username"), 2);
        	        		String rootLatest = BMC.getLatestIPMIPassword("root", 2);
        	        		BMC.enableIPMIUsers(credential, bmc.getLOMIP(), PaasContext.getProperty("ipmi.username"), cloudmgrLatest==null?PaasContext.getProperty("ipmi.password"):cloudmgrLatest);    		
        	        		BMC.enableIPMIUsers(credential, bmc.getLOMIP(), "root", rootLatest==null?PaasContext.getProperty("ipmi.console.password"):rootLatest);
        	        		BMC.enableIPMIUsers(credential, bmc.getLOMIP(), PaasContext.getProperty("ipmi.console.username"), consoleLatest==null?PaasContext.getProperty("ipmi.console.password"):consoleLatest);
        	        		ctx.changeJobData(JobStatusEnum.EXECUTING, "set lom credentials back to standard succeeded");
                    	}catch(Exception ignore) {}
            		}
            	}
            	
                
                return result;
            }
        } catch (Exception xe) {
            String message = "Exception occured while pxe booting asset:" + target;
            LOG.ERROR(this, xe, message);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
            result = false;
            return result;
        } finally {
        	if(!result) {
	        		// rollbackVlanForIronicVrfNodeAfterPXE(ctx, target);
        	}
		}
    }
    
    private String diagnoseFault(String ip) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.isBlank(ip)) {
            return sb.append("No LOM IP found").toString();
        }       
        sb.append("LOM IP is " + ip + ".");
        
        //check for ping
        if (!NetworkUtil.ping(ip)) {
            sb.append(" Ping failed.");
            return sb.toString();
        }        
        sb.append(" Ping successful.");
        return sb.toString();
    }

    public String getGMTTime() {
        Date date = new Date();
        DateFormat df = new SimpleDateFormat("yyyy-MM-dd-HH-mm");
        df.setTimeZone(TimeZone.getTimeZone("MST"));
        return df.format(date);
    }
    
    private void markSkipLockAssetWhenPxe(String assetid,JobContext context){
    	CacheManager cache = CacheManager.getInstance();
    	if(null != cache && cache.isRunning()){
    		LOG.INFO(this, "debug - pxe lock asset "+assetid);
    		if(null == cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE+assetid)){
    			String jobName = context.getJobId().toString();
    			LOG.INFO(this, "debug-lock asset with key "+ (JobConstants.SKIP_LOCKASSET_WHENPXE + assetid)+" and jobname "+jobName);
        		cache.set(JobConstants.SKIP_LOCKASSET_WHENPXE+assetid, jobName, CacheManager.ADVISORYLOCK_PXE_TIMEOUT);
        		LOG.INFO(this, "debug-marked key "+ (String)cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE + assetid));
    		}else{
    			LOG.INFO(this, "debug-skip lock already exist "+cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE+assetid));
    		}
    	}
    }

	public static Boolean flippingVlanForIronicVrfNodeBeforePXE(JobContext ctx, String target, final JSONObject jsonResult) throws JobException {
		try {
			final JSONObject jsonInput = ctx.getJsonInput();
			if (jsonInput.containsKey(JobConstants.SKIP_NETWORK_FLAPPING_WHEN_PXE)
					&& jsonInput.getBoolean(JobConstants.SKIP_NETWORK_FLAPPING_WHEN_PXE)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"Skip flipping VLAN for SKIP_NETWORK_FLAPPING_WHEN_PXE flag found in job inputs: " + target);
				return true;
			}
			
			if (!Validator.isAsset(target)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"Flipping VLAN for Ironic VRF node abundon, due to not valid assetid: "
								+ target);
				return true;
			}

			EntityResult nodeResult = StateServer.getInstance().asset(null, target, StateServer.SOURCE.DEFAULT);
			Entity nodeServer = nodeResult.getFirst();

			if (nodeServer != null) {
				String owner = nodeServer.get(StateConstants.OWNER);
				//if (StringUtils.equalsIgnoreCase("ironic", owner)) {
					try {
						Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(target);
						if (ironicNodeInfo != null) {
							try {
								String region = (String) ironicNodeInfo.get("region");
								Node node = (Node) ironicNodeInfo.get("node");
								if (node.getProperties() == null || !node.getProperties().isFlipVlan()) {
									String message = "Not Ironic VRF node, operation flipping vlan abandon: " + target;
									ctx.changeJobData(JobStatusEnum.EXECUTING, message);
								} else {
									try {
										Map res = IronMan.getInstance().enableProvisioningNetwork(region, target);
										if (res != null) {
											if(jsonResult!=null){
												jsonResult.put(JobConstants.FLIPPING_VLAN, true);
												ctx.setResult(jsonResult);
											}
											ctx.changeJobData(JobStatusEnum.EXECUTING,
													"Flipping VLAN for Ironic VRF node is done: " + target);
										}else {
											ctx.changeJobData(JobStatusEnum.EXECUTING,
													"No need change. Flipping VLAN for Ironic VRF node is already done: " + target);
										}
									} catch (Exception e) {
										String message = "Failed to enable provisioning network, details:" + e.getMessage();
										LOG.ERROR(PXEResetTask.class, e, message);
										if(jsonResult!=null){
											jsonResult.put(JobConstants.FLIPPING_VLAN_EXCEPTION, true);
											jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NEUTRON.toString());
											ctx.setResult(jsonResult);
										}
										ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
										return false;
									}
								}
							} catch (Exception e) {
								String message = "Failed to get ironic node vrf information, details:" + e.getMessage();
								LOG.ERROR(PXEResetTask.class, e, message);
								ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
								return true;
							}
						} else {
							String message = "Skip as not an ironic node";
							LOG.ERROR(PXEResetTask.class, message);
							ctx.changeJobData(JobStatusEnum.EXECUTING, message);
							return true;
						}
					} catch (Exception e) {
						String message = "Failed to get ironic node information";
						LOG.ERROR(PXEResetTask.class, e, message);
						ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
						return true;
					}
				//}
			}
		} catch (Exception e) {
			String message = "Failed to get ironic node information";
			LOG.ERROR(PXEResetTask.class, e, message);
			ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
		}
		return true;
	}

	public static void rollbackVlanForIronicVrfNodeAfterPXE(JobContext ctx, String target) {
		final JSONObject jsonResult = ctx.getJsonResult();
		if (jsonResult.containsKey(JobConstants.FLIPPING_VLAN) && jsonResult.getBoolean(JobConstants.FLIPPING_VLAN)) {
			switchVpcVlan(ctx, target);
		}
	}

	public static void switchVpcVlan(JobContext ctx, String target) {
		try {
			final JSONObject jsonInput = ctx.getJsonInput();
			if (jsonInput.containsKey(JobConstants.SKIP_NETWORK_FLAPPING_WHEN_PXE)
					&& jsonInput.getBoolean(JobConstants.SKIP_NETWORK_FLAPPING_WHEN_PXE)) {
				ctx.changeJobData(JobStatusEnum.EXECUTING,
						"Skip flipping VLAN for SKIP_NETWORK_FLAPPING_WHEN_PXE flag found in job input: " + target);
				return;
			}

			EntityResult nodeResult = StateServer.getInstance().asset(null, target, StateServer.SOURCE.DEFAULT);
			Entity nodeServer = nodeResult.getFirst();
			if (nodeServer != null) {
				String owner = nodeServer.get(StateConstants.OWNER);
				if (StringUtils.equalsIgnoreCase("ironic", owner)) {
					try {
						Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(target);
						if (ironicNodeInfo != null) {
							try {
								String region = (String) ironicNodeInfo.get("region");
								Node node = (Node) ironicNodeInfo.get("node");
								if (node.getProperties() == null || !node.getProperties().isFlipVlan()) {
									String message = "Not Ironic VRF node, operation rollback vlan abandon: " + target;
									ctx.changeJobData(JobStatusEnum.EXECUTING, message);
								} else {
									Map res = IronMan.getInstance().disableProvisioningNetwork(region, target);
									if (res != null) {
										ctx.changeJobData(JobStatusEnum.EXECUTING,
												"Disable provisioning network for Ironic VRF node is done: " + target);
									}
								}
							} catch (Exception e) {
								String message = "Failed to disable provisioning network, details:" + e.getMessage();
								LOG.ERROR(PXEResetTask.class, e, message);
								ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
							}
						} else {
							String message = "Failed to get ironic node information";
							LOG.ERROR(PXEResetTask.class, message);
							ctx.changeJobData(JobStatusEnum.EXECUTING, message);
						}
					} catch (Exception e) {
						String message = "Failed to get ironic node information";
						LOG.ERROR(PXEResetTask.class, e, message);
						ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
					}
				}
			}
		} catch (Exception e) {
		}
	}
	
	public static void switchVpcVlan(String target) {
        try {

            EntityResult nodeResult = StateServer.getInstance().asset(null, target, StateServer.SOURCE.DEFAULT);
            Entity nodeServer = nodeResult.getFirst();
            if (nodeServer != null) {
                String owner = nodeServer.get(StateConstants.OWNER);
                if (StringUtils.equalsIgnoreCase("ironic", owner)) {
                    try {
                        Map<String, ?> ironicNodeInfo = IronMan.getInstance().getIronicNodeInformation(target);
                        if (ironicNodeInfo != null) {
                            try {
                                String region = (String) ironicNodeInfo.get("region");
                                Node node = (Node) ironicNodeInfo.get("node");
                                if (node.getProperties() == null || !node.getProperties().isFlipVlan()) {
                                    String message = "Not Ironic VRF node, operation rollback vlan abandon: " + target;
                                    LOG.INFO(PXEResetTask.class, message);
                                } else {
                                    Map res = IronMan.getInstance().disableProvisioningNetwork(region, target);
                                    if (res != null) {
                                        LOG.INFO(PXEResetTask.class, "Disable provisioning network for Ironic VRF node is done: " + target);
                                    }
                                }
                            } catch (Exception e) {
                                String message = "Failed to disable provisioning network, details:" + e.getMessage();
                                LOG.ERROR(PXEResetTask.class, e, message);
                            }
                        } else {
                            String message = "Failed to get ironic node information";
                            LOG.ERROR(PXEResetTask.class, message);
                        }
                    } catch (Exception e) {
                        String message = "Failed to get ironic node information";
                        LOG.ERROR(PXEResetTask.class, e, message);
                    }
                }
            }
        } catch (Exception e) {
        }
    }
}
