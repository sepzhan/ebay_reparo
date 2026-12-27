package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PowercycleBMTask {

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.PowercycleBMTask", "IPMI BM_POWERCYCLE");

    public static Entity describe() {
        return DescribeUtils.describeStage("PowercycleBMTask", Entity.IPMI_SERVICE, "Call IPMI to powercycle BM.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String assetid = jsonInput.getString(JobConstants.ASSET);
        String rackid = jsonInput.getString(JobConstants.RACKID);
        String type = jsonInput.getString(JobConstants.TYPE);
		String owner = null;
		if (jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)) {
			owner = jsonResult.getString(JobConstants.OVERWRITE_OWNER);
		}
        
        EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();   
        BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
				asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
        
        boolean live = false;
        String fqdn = null;
		if (StringUtils.equalsIgnoreCase(type, "C3Hypervisor") || StringUtils.equalsIgnoreCase(type, "Baremetal") 
				|| StringUtils.equalsIgnoreCase(type, "TessNode")) {
			live = true;
			fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
		} else if (StringUtils.equalsIgnoreCase(type, "Warmcache")) {
			live = false;
			String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOTSKIPREBOOT);
			if (StringUtils.equalsIgnoreCase(pxe, "false")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
			}
			String mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
			fqdn = mfqdn;
		}
        
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BM_POWERCYCLE);
            ctx.setResult(jsonResult);
            
            if (StringUtils.isBlank(assetid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for asset");
                return false;
            }
            
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				boolean reset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
				boolean proceed = false;
				if (reset) {
					proceed = true;
				} else {
					LOG.INFO(this, "retrying ipmi reset for: " + assetid);
					Thread.sleep(5000);
					boolean resetRetry = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
					if (resetRetry) {
						proceed = true;
					} else {
						if (live) {
							boolean isAlive = true;
							int timeAlive = 0;
							int maxAlive = 300;
							// wait 5min for server to go down
							while (isAlive && (timeAlive < maxAlive)) {
								isAlive = NetworkUtil.ping(fqdn, 1);
								LOG.INFO(this, "Waiting for server to go down, isAlive: " + isAlive);
								Thread.sleep(30000);
								timeAlive += 30;
							}
							if (isAlive && (timeAlive >= maxAlive)) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset failed, waited 5 mins for server to go down, but the server is still pingable");
								createSASRV(bmc, asset, fqdn, ctx, assetid, rackid);
								return false;
							}
							if (!isAlive) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset failed, server went down, waiting for the server to come up");
								// wait 5min for server to come up
								boolean pingable = false;
								int timeNotAlive = 0;
								int maxNotAlive = 300;
								while (!pingable && (timeNotAlive < maxNotAlive)) {
									pingable = NetworkUtil.ping(fqdn, 1);
									LOG.INFO(this, "Waiting for server to come up post ipmi reset failure, isAlive: " + pingable);
									Thread.sleep(30000);
									timeNotAlive += 30;
								}
								if (!pingable && (timeNotAlive >= maxNotAlive)) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for server to come up, but the server is still not pingable");
									createSASRV(bmc, asset, fqdn, ctx, assetid, rackid);
									return false;
								}
								if (pingable) {
									if (StringUtils.equalsIgnoreCase(type, "Baremetal") || StringUtils.equalsIgnoreCase(type, "TessNode")) {
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for server to come up, server is pingable");
										return true;
									} else if (StringUtils.equalsIgnoreCase(type, "C3Hypervisor")) {
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for server to come up, server is pingable");
										return true;
										/*//health check
										PaasResponse r = new PaasResponse("bmHealthPostPowercycle", fqdn, null, null, null);
										boolean healthy = checkHealth(r, fqdn, ctx);
										if (!healthy) {
											String failureMsg = "Waited 5 mins for server to come up, server is pingable, but health check failed for host: " + fqdn + " : " + ((r != null) ? r.getStatus().getMessage() : null);
											jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
											ctx.setResult(jsonResult);
											LOG.ERROR(this, failureMsg);
											ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
											return false;
										} else {
											ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for server to come up, server is pingable and health check succeeded.");
											return true;
										}*/
									}
								}
							}
						} else {
							//verify if in minios and call health check
							if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
								return true;
								/*//health check
								PaasResponse r = new PaasResponse("bmHealthPostPowercycle", fqdn, null, null, null);
								boolean healthy = checkHealth(r, fqdn, ctx);
								if (!healthy) {
									String failureMsg = "Health check failed for: " + fqdn + " : " + ((r != null) ? r.getStatus().getMessage() : null);
									jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
									ctx.setResult(jsonResult);
									LOG.ERROR(ValidateProctorRebootTask.class, failureMsg);
									ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
									return false;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check succeeded.");
									return true;
								}*/
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
								return false;
							}
						}
					}
				}
				if (proceed) {
					if (live) {
						boolean isAlive = false;
						int timeNotAlive = 0;
						int maxNotAlive = 600;
						// wait 10 mins for server to come up
						while (!isAlive && (timeNotAlive < maxNotAlive)) {
							Thread.sleep(30000);
							timeNotAlive += 30;
							isAlive = NetworkUtil.ping(fqdn, 1);
							LOG.INFO(this, "Waiting for server to come up post ipmi reset, isAlive: " + isAlive);
						}
						if (!isAlive && (timeNotAlive >= maxNotAlive)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable after ipmi reset");
							return false;
						}
						if (isAlive) {
							if (StringUtils.equalsIgnoreCase(type, "Baremetal") || StringUtils.equalsIgnoreCase(type, "TessNode")) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is pingable after ipmi reset");
								return true;
							} else if (StringUtils.equalsIgnoreCase(type, "C3Hypervisor")) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is pingable after ipmi reset");
								return true;
								/*//health check
								PaasResponse r = new PaasResponse("bmHealthPostPowercycle", fqdn, null, null, null);
								boolean healthy = checkHealth(r, fqdn, ctx);
								if (!healthy) {
									String failureMsg = "Server is pingable after ipmi reset, but health check failed for host: " + fqdn + " : " + ((r != null) ? r.getStatus().getMessage() : null);
									jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
									ctx.setResult(jsonResult);
									LOG.ERROR(this, failureMsg);
									ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
									return false;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset on server completed, verified server is pingable and health check succeeded.");
									return true;
								}*/
							}
						}
					} else {
						//verify if in minios and call health check
						if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
							return true;
							/*//health checkpost ipmi powercycle 
							PaasResponse r = new PaasResponse("bmHealthPostPowercycle", fqdn, null, null, null);
							boolean healthy = checkHealth(r, fqdn, ctx);
							if (!healthy) {
								String failureMsg = "Health check post ipmi powercycle failed for: " + fqdn + " : " + ((r != null) ? r.getStatus().getMessage() : null);
								jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
								ctx.setResult(jsonResult);
								LOG.ERROR(ValidateProctorRebootTask.class, failureMsg);
								ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
								return false;
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check post ipmi powercycle succeeded.");
								return true;
							}*/
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios post ipmi powercycle.");
							return false;
						}
					}
				}

			}
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Failure performing ipmi reset on the asset");
			return false;
            
        } catch (Exception xe) {
            String exMsg = "Exception powercycling the BM: " + assetid;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
	private static void createSASRV(BMC bmc, Entity asset, String target, JobContext ctx, String assetid, String rackid) {
		//perform bmc test, open SASRV and pause if it returns false
		String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
		if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
			String user = ctx.getJobStateData().getOwner();
			String title = "LOM is not reachable, please perform a reseat";
			StringBuilder desc = new StringBuilder();
			desc.append("Maintenance on host: " + target + " paused due to ipmi powercycle failure.").append("\n");
			desc.append("Please fix the LOM issue, so the maintenance job can be resumed and the VMs residing on this hypervisor can be accessible.");
			String description = desc.toString();
			String ticket = "";
			try {
				ticket = TraceAndSnowService.getService().createSASRV(rackid, assetid,
						asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
						asset.get(StateConstants.CLASS_OF_SERVICE),
						asset.get(StateConstants.RESERVED_RESOURCE), title, description,
						BuildTickets.TYPE_BREAKFIX, "ILOM", "Other", "LOMIP", user, null, null,
						TicketPriority.STANDARD);
				if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Created " + ticket + " to fix the LOM issue");
					PatchingDao.recordBreakfix(target, ticket);
				}
			} catch (Exception e) {
				LOG.ERROR(PowercycleBMTask.class, e.getMessage());
			}
		}
	}
	
}
