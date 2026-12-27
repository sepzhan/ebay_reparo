package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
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

public class RestorePowerStateTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.restorepowerstate", "RESTORE_POWER_STATE");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("RestorePowerStateTask", Entity.IPMI_SERVICE,
				"Call SPC API to restore power state of the asset.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);
			String initialPowerState = jsonResult.getString(JobConstants.INITIAL_POWER_STATUS);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to restore power state");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESTORE_POWER_STATE);
			ctx.setResult(jsonResult);

			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
						asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);

				String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
				if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
					LOG.INFO(this, "BMC test for " + target + " failed");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed. Lom is not reachable.");
				} else {
					int retry = PaasContext.getIntProperty("bmc.retry", 3);
					PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
							bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
					String powerStatus = statusResult.getPowerStatus();
					if (StringUtils.equalsIgnoreCase(powerStatus, "off")) {
						if (StringUtils.equalsIgnoreCase(initialPowerState, powerStatus)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING,
									"Power status was OFF initially, leaving the asset in OFF state.");
							return true;
						} else {
							PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
									bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
							if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset to restore initial power state.");
								StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.on.toString(),
										ctx.getJobStateData().getOwner(), "Powered on the asset post maintenance");
								return true;
							} else {
								LOG.INFO(this, String.format("Power on failed to restore power state of the asset."));
							}
						}
					} else {
						if (StringUtils.equalsIgnoreCase(initialPowerState, powerStatus)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Power status was ON initially, leaving the asset in ON state");
							return true;
						} else {
							PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
									bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
							if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the asset to restore initial power state.");
								StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.off.toString(),
										ctx.getJobStateData().getOwner(), "Powered off the asset post maintenance");
								return true;
							} else {
								LOG.INFO(this, String.format("Power off failed to restore power state of the asset."));
							}
						}
					}
				}
			}
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to restore initial power state of the asset");
			return false;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while restoring the power state of asset: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while restoring the power state of asset: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}

}