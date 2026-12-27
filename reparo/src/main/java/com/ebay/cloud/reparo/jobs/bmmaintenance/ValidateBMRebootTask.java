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
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ValidateBMRebootTask {

    private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.ValidateBMRebootTask", "VALIDATE_BM_REBOOT");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateBMRebootTask", Entity.IPMI_SERVICE, "Verify if the server is pingable or in minios if pxebooted/warmcache.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String assetid = jsonInput.getString(JobConstants.TARGETS);
        String rackid = jsonInput.getString(JobConstants.RACKID);
        String type = jsonInput.getString(JobConstants.TYPE);
        String lomip = jsonResult.containsKey(JobConstants.DHCP_LOM_IP) ? jsonResult.getString(JobConstants.DHCP_LOM_IP) : null;
        
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_BM_REBOOT);
            ctx.setResult(jsonResult);
            
            if (StringUtils.isBlank(assetid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for asset");
                return false;
            }
            
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

			if (StringUtils.equalsIgnoreCase(type, "C3Hypervisor") || StringUtils.equalsIgnoreCase(type, "Baremetal") || StringUtils.equalsIgnoreCase(type, "TessNode")) {
				String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
				
				if (jsonResult.containsKey(JobConstants.PXE_SERVER)) {
					return verifyServerUp(fqdn, ctx, lomip, type);
				} else {
					// wait for the server to go down and come up and call health check api
					boolean isAlive = true;
					int timeAlive = 0;
					int maxAlive = 60;
					// wait 1min for server to go down
					while (isAlive && (timeAlive < maxAlive)) {
						Thread.sleep(15000);
						isAlive = NetworkUtil.ping(fqdn, 1);
						LOG.INFO(ValidateBMRebootTask.class, "Waiting for server to go down, isAlive: " + isAlive);
						timeAlive += 15;
					}
					if (isAlive && (timeAlive >= maxAlive)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Server did not go down in the process of reboot. Proceeding with ipmi reset. "
								+ "LOM ip: " + lomip);
						return false;
					} else {
						return verifyServerUp(fqdn, ctx, lomip, type);
					}
				}
						
			} else if (StringUtils.equalsIgnoreCase(type, "Warmcache")) {
				//verify if the asset is in minios and call health check
				EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
				Entity asset = result.getSingle();				
				BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
					return true;
					/*//health check
					String mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
					PaasResponse r = new PaasResponse("bmHealthPostReboot", mfqdn, null, null, null);
					boolean healthy = checkHealth(r, mfqdn, ctx);
					if (!healthy) {
						String failureMsg = "Health check post reboot failed for: " + mfqdn + " : " + r.getStatus().getMessage();
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
						ctx.setResult(jsonResult);
						LOG.ERROR(ValidateBMRebootTask.class, failureMsg);
						ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
						return false;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check post reboot succeeded.");
						return true;
					}*/
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Proceeding with ipmi reset.");
					return false;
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
		return false;
    }
    
    public static boolean checkHealth(PaasResponse r, String target, JobContext ctx) throws Exception {
		boolean healthCheck = false;
		SaltManager salt = SaltManager.getInstance();
		int counter = 0;
		boolean failed = false;
		
		String maintId = ctx.getJsonInput().getString(JobConstants.MAINTENANCE_ID);
		String cmd = PaasContext.getProperty("salt.cmd.maf.health.check");
		if (StringUtils.equals(maintId, "3") || StringUtils.equals(maintId, "6")) {
			String cloudmgrLatest = BMC.getLatestIPMIPassword("root", 2);
			cmd = "echo \'" + cloudmgrLatest + "\' > /var/tmp/.pass; " + cmd;
		}
		do {
			if (counter > 0) {
				Thread.sleep(SaltManager.RETRY_SEC * 1000);
			}
			counter++;
			String sjid = salt.getJobId(target, cmd);
			if (sjid != null) {
				Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
				r = new PaasResponse("bmHealthPostReboot", target, null, null, null);
				Entity ent = salt.checkHealthStatus(r, target, sjid);
				if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
					failed = true;
				} else if (ent.contains("status")) {
					healthCheck = StringUtils.equals(ent.get("status"), "ok");
					break;
				}
			} else {
				failed = true;
			}
			if(failed) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Post-reboot health check attempt: " + counter + ". No response received from salt job: " + sjid);
			}
		} while (counter<SaltManager.RETRIES && failed);
		return healthCheck;
	}
    
	private boolean verifyServerUp(String fqdn, JobContext ctx, String lomip, String type) throws Exception {
		int timeNotAlive = 0;
		int maxNotAlive = PaasContext.getIntProperty("hv.post.reboot.delay", 600);
		boolean pingable = false;
		// wait 10min for server to come up
		while (!pingable && (timeNotAlive < maxNotAlive)) {
			Thread.sleep(30000);
			pingable = NetworkUtil.ping(fqdn, 1);
			LOG.INFO(ValidateBMRebootTask.class, "Waiting for server to come up, pingable: " + pingable);
			timeNotAlive += 30;
		}
		if (!pingable && (timeNotAlive >= maxNotAlive)) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable after reboot. Proceeding with ipmi reset. LOM ip: " + lomip);
			return false;
		} else {
			if (StringUtils.equalsIgnoreCase(type, "Baremetal")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot completed and server is pingable.");
				return true;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot completed and server is pingable.");
				return true;
				/*// health check
				PaasResponse r = new PaasResponse("bmHealthPostReboot", fqdn, null, null, null);
				boolean healthy = checkHealth(r, fqdn, ctx);
				if (!healthy) {
					String failureMsg = "Server is pingable after reboot, but health check failed for: " + fqdn + " : "
							+ r.getStatus().getMessage();
					JSONObject jsonResult = ctx.getJsonResult();
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(ValidateBMRebootTask.class, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Reboot completed and health check succeeded.");
					return true;
				}*/
			}
		}
	}

}