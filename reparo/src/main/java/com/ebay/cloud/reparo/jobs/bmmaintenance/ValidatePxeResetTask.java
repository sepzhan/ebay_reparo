package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ValidatePxeResetTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.validatepxereset", "VALIDATE_PXE_RESET");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidatePxeResetTask", Entity.IPMI_SERVICE, "Verify if the asset is in minios and perform health check.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered on");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_PXE_RESET);
			ctx.setResult(jsonResult);

			// ------make sure live server fqdn went down before checking the asset is in minios------
			String fqdn = jsonInput.containsKey(JobConstants.NODE_SERVER) ? jsonInput.getString(JobConstants.NODE_SERVER) : "";
			if (StringUtils.isNotBlank(fqdn)) {
				if (NetworkUtil.ping(fqdn, 1)) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Server did not go down in the process of reset.");
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the server is not pingable");
				}
			}

			BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
					asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
			if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
				// health check
				String mfqdn = jsonResult.getString(JobConstants.MINIOS_FQDN);
				PaasResponse r = new PaasResponse("bmHealthPostPxeReset", mfqdn, null, null, null);
				boolean healthy = ValidateBMRebootTask.checkHealth(r, mfqdn, ctx);
				if (!healthy) {
					String failureMsg = "Health check post pxe-reset failed for: " + mfqdn + " : "
							+ r.getStatus().getMessage();
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Health check post pxe-reset succeeded.");
					return true;
				}
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
				return false;
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while verifying the asset is in minios: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING,
					"Exception occurred while verifying the asset is in minios: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}

}
