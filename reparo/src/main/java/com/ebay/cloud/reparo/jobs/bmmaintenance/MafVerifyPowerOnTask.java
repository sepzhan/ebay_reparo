package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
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
import com.ebay.cloud.reparo.util.NetworkUtil;

public class MafVerifyPowerOnTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.mafpoweron", "POWERON_ASSET");
	private static final int LOCAL_IPMI_POWER_ON_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_ON_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("MafPowerOnTask", Entity.IPMI_SERVICE,
				"Call SPC API to verify if the asset is powered on and if the server is pingable.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
			final String rackid = jsonInput.getString(JobConstants.RACKID);
			String type = jsonInput.getString(JobConstants.TYPE);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to verify");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWERON);
			ctx.setResult(jsonResult);
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				
				String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
				if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
					LOG.INFO(this, "BMC test for " + target + " failed");
					if (NetworkUtil.ping(fqdn, 1)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed but server is already pingable.");
						return true;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed. Lom is not reachable. Server is down.");
					}
				} else {
					int retry = PaasContext.getIntProperty("bmc.retry", 3);
					boolean on = false;
					PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
							bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_POWER_ON_TIMEOUT, LOCAL_IPMI_POWER_ON_RETRY);
					String powerStatus = statusResult.getPowerStatus();
					if (StringUtils.equalsIgnoreCase(powerStatus, "off")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset found in OFF state");
						PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
								bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_ON_TIMEOUT, LOCAL_IPMI_POWER_ON_RETRY);
						if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
							if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOnResult.getMethod())
									&& powerOnResult.isPowerCommandAccepted()) {
								LOG.INFO(this, "Starting to power on " + target + " using BMC SPC api");
							}
							LOG.INFO(this, "Powered on " + target + " successfully");
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset successfully.");
							on = true;
							StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.on.toString(),
									ctx.getJobStateData().getOwner(), "Powered on the asset post maintenance");
						} else {
							LOG.INFO(this, "Power on failed");
						}
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is already in ON state");
						on = true;
					}
					if(!on) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power on the asset");
						//perform ipmi reset?
					} else {
						boolean isAlive = false;
						int timeNotAlive = 0;
						int maxNotAlive = 600;
						// wait 10 mins for server to come up
						while (!isAlive && (timeNotAlive < maxNotAlive)) {
							Thread.sleep(60000);
							timeNotAlive += 60;
							isAlive = NetworkUtil.ping(fqdn, 1);
							LOG.INFO(this, "Waiting for server to come up, isAlive: " + isAlive);
						}
						if (isAlive) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the server is pingable: " + fqdn);
							if (StringUtils.equalsIgnoreCase(type, "Baremetal")) {
								return true;
							} else {
								return true;
								/*PaasResponse r = new PaasResponse("bmHealthCheck", fqdn, null, null, null);
								boolean healthy = ValidateBMRebootTask.checkHealth(r, fqdn, ctx);
								if (!healthy) {
									String failureMsg = "Health check failed for: " + fqdn + " : " + r.getStatus().getMessage();
									jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
									ctx.setResult(jsonResult);
									LOG.ERROR(this, failureMsg);
									ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
									return false;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check succeeded.");
									return true;
								}*/
							}
						}
						if (!isAlive && (timeNotAlive >= maxNotAlive)) {
							//ipmi reset
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable, proceeding with ipmi reset: " + fqdn);
							boolean reset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCPOWERRESET));
							if (reset) {
								boolean isAliveReset = false;
								int timeNotAliveReset = 0;
								int maxNotAliveReset = 600;
								// wait 10 mins for server to come up
								while (!isAliveReset && (timeNotAliveReset < maxNotAliveReset)) {
									Thread.sleep(30000);
									timeNotAliveReset += 30;
									isAliveReset = NetworkUtil.ping(fqdn, 1);
									LOG.INFO(this, "Waiting for server to come up post ipmi reset, isAlive: " + isAliveReset);
								}
								if (!isAliveReset && (timeNotAliveReset >= maxNotAliveReset)) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is not pingable after ipmi reset");
									return false;
								}
								if (isAliveReset) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is pingable after ipmi reset"); 
									if (StringUtils.equalsIgnoreCase(type, "Baremetal") || StringUtils.equalsIgnoreCase(type, "TessNode")) {
										return true;
									} else {
										return true;
										/*PaasResponse r = new PaasResponse("bmHealthCheck", fqdn, null, null, null);
										boolean healthy = ValidateBMRebootTask.checkHealth(r, fqdn, ctx);
										if (!healthy) {
											String failureMsg = "Health check failed for: " + fqdn + " : " + r.getStatus().getMessage();
											jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
											ctx.setResult(jsonResult);
											LOG.ERROR(this, failureMsg);
											ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
											return false;
										} else {
											ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check succeeded.");
											return true;
										}*/
									}
								}
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to perform ipmi reset");
							}
						}
					}
				}
			}
			return false;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while verifying the asset is powered on: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while verifying the asset is powered on: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}

}