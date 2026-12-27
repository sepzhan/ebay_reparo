package com.ebay.cloud.reparo.jobs.tasks;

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
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PowercycleHVTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.PowercycleHVTask", "IPMI HV_POWERCYCLE");

    public static Entity describe() {
        return DescribeUtils.describeStage("RebootHypervisorTask",
            Entity.IPMI_SERVICE, "Call IPMI to powercycle HV.");
    }

    private static String fault = FaultReport.FAULT.PROCTOR.toString();
    private static String tool = "Proctor";
    
    public boolean execute(JobContext ctx) throws Exception {
		if (ctx != null) {
			ctx.changeJobData(com.ebay.cloud.reparo.scheduler.JobStatusEnum.ERROR, "this task is disabled");
			return false;
		}
		RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        String target = jsonInput.getString(JobConstants.TARGETS);
        String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
        String assetid = jsonInput.getString(JobConstants.ASSET);
        String rackid = jsonInput.getString(JobConstants.RACKID);
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HV_POWERCYCLE);
            ctx.setResult(jsonResult);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no target(s) available for "+target);
                return false;
            }
            
            EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
            Entity asset = result.getSingle();            
            
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
						asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
				boolean reset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
				boolean proceed = false;
				if (reset) {
					proceed = true;
				} else {
					LOG.INFO(this, "retrying ipmi reset for: " + target);
					Thread.sleep(5000);
					boolean resetRetry = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
					if (resetRetry) {
						proceed = true;
					} else {
						boolean isAlive = true;
						int timeAlive = 0;
						int maxAlive = 300;
						// wait 5min for HV to go down
						while (isAlive && (timeAlive < maxAlive)) {
							isAlive = NetworkUtil.ping(target, 1);
							LOG.INFO(this, "Waiting for HV to go down, isAlive: " + isAlive);
							Thread.sleep(30000);
							timeAlive += 30;
						}
						if (isAlive && (timeAlive >= maxAlive)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset failed, waited 5 mins for HV to go down, but the HV is still pingable");
							createSASRV(bmc, asset, target, ctx, assetid, rackid);
							return false;
						}
						if (!isAlive) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset failed, HV went down, waiting for the HV to come up");
							// wait 5min for HV to come up
							boolean pingable = false;
							int timeNotAlive = 0;
							int maxNotAlive = 300;
							while (!pingable && (timeNotAlive < maxNotAlive)) {
								pingable = NetworkUtil.ping(target, 1);
								LOG.INFO(this, "Waiting for HV to come up post ipmi reset failure, isAlive: " + pingable);
								Thread.sleep(30000);
								timeNotAlive += 30;
							}
							if (!pingable && (timeNotAlive >= maxNotAlive)) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for HV to come up, but the HV is still not pingable");
								createSASRV(bmc, asset, target, ctx, assetid, rackid);
								return false;
							}
							if (pingable) {
								/*//health check
								PaasResponse r = new PaasResponse("hvHealthPostReboot", target, null, null, null);
								boolean healthy = checkHealth(r, target, ctx);
								if (!healthy) {
									String failureMsg = "Waited 5 mins for HV to come up, HV is pingable, but health check failed for host: " + target + " : " + r.getStatus().getMessage();
									jsonResult.put(JobConstants.REASON, fault);
									ctx.setResult(jsonResult);
									LOG.ERROR(PowercycleHVTask.class, failureMsg);
									ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
									return false;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for HV to come up, HV is pingable and " + tool + " returned HV is healthy.");
									return true;
								}*/
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Waited 5 mins for HV to come up, HV is pingable.");
								return true;
							}
						}
					}
				}
				if (proceed) {
					boolean isAlive = false;
					int timeNotAlive = 0;
					int maxNotAlive = 600;
					// wait 10 mins for HV to come up
					while (!isAlive && (timeNotAlive < maxNotAlive)) {
						Thread.sleep(30000);
						timeNotAlive += 30;
						isAlive = NetworkUtil.ping(target, 1);
						LOG.INFO(this, "Waiting for HV to come up post ipmi reset, isAlive: " + isAlive);
					}
					if (!isAlive && (timeNotAlive >= maxNotAlive)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Hv is not pingable after ipmi reset");
						return false;
					}
					if (isAlive) {
						/*//health check
						PaasResponse r = new PaasResponse("hvHealthPostReboot", target, null, null, null);
						boolean healthy = checkHealth(r, target, ctx);
						if (!healthy) {
							String failureMsg = "HV is pingable after ipmi reset, but health check failed for host: " + target + " : " + r.getStatus().getMessage();
							jsonResult.put(JobConstants.REASON, fault);
							ctx.setResult(jsonResult);
							LOG.ERROR(PowercycleHVTask.class, failureMsg);
							ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
							return false;
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset on HV completed and " + tool + " returned HV is healthy.");
							return true;
						}*/
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Ipmi reset on HV completed and verified HV is pingable.");
						return true;
					}
				}

			}
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Failure performing ipmi reset on the server");
			return false;
            
        } catch (Exception xe) {
            String exMsg = "Exception powercycling the HV: " + target;
            LOG.ERROR(this, xe, exMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IPMI.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, exMsg);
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
			desc.append("PatchC3HypervisorJob on host: " + target + " paused due to ipmi powercycle failure.").append("\n");
			desc.append("Please fix the LOM access, so the patching job can be resumed and the VMs residing on this hypervisor can be accessible.");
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
					StateUpdate.setHealthstatus(assetid,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), user, "PatchC3Hypervisor job paused due to LOM issue");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Created " + ticket + " to fix the LOM issue and moved the asset to maintenance.");
					PatchingDao.recordBreakfix(target, ticket);
				}
			} catch (Exception e) {
				LOG.ERROR(PowercycleHVTask.class, e.getMessage());
			}
		}
	}
	
}
