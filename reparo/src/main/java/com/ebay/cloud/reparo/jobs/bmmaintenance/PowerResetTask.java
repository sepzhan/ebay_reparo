package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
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
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class PowerResetTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.powerreset", "POWER_RESET");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("PowerResetTask", Entity.IPMI_SERVICE, "Call SPC API to verify current status of the asset.");
	}

	public JobConstants.POWERSTATUS execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWER_RESET);
			ctx.setResult(jsonResult);
			
			BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
					asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
					asset.get(StateConstants.BMC_IPADDRESS), null);
			//bmctest and fail testcase to pause and loop back to power-reset
			String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
			if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
				LOG.INFO(this, "BMC test for " + target + " failed");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed. Lom is not reachable.");
				return JobConstants.POWERSTATUS.UNREACHABLE_LOM;
			} else {
				PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
						bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
				String powerStatus = statusResult.getPowerStatus();
				if (StringUtils.equalsIgnoreCase(powerStatus, "off")) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Current power status of asset: " + JobConstants.POWERSTATUS.OFF);
					return JobConstants.POWERSTATUS.OFF;
				} else {
					String fqdn = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
					if (StringUtils.isNotBlank(fqdn)) {
						if (NetworkUtil.ping(fqdn, 1)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Current status of asset: " + JobConstants.POWERSTATUS.LIVE);
							return JobConstants.POWERSTATUS.LIVE;
						} 
					}
					if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Current status of asset: " + JobConstants.POWERSTATUS.IN_MINIOS);
						return JobConstants.POWERSTATUS.IN_MINIOS;
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Current status of asset: " + JobConstants.POWERSTATUS.NOT_IN_MINIOS);
						return JobConstants.POWERSTATUS.NOT_IN_MINIOS;
					}
				}
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while verifying the current status of asset: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while verifying the current status of asset: " + e.getMessage());
			return JobConstants.POWERSTATUS.OFF;
		} finally {
			rt.stop();
		}
	}
	
}