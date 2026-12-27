package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class MafForceVMShutdownTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.MafForceVMShutdownTask", "FORCE_VM_SHUTDOWN");

	public static Entity describe() {
		return DescribeUtils.describeStage("MafForceVMShutdownTask", Entity.SALT_SERVICE,
				"Call Salt to force shutdown VMs on a HV. Also checks if the LOM is reachable.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String target = jsonInput.getString(JobConstants.NODE_SERVER);
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_FORCE_VM_SHUTDOWN);
			ctx.setResult(jsonResult);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + target);
				return false;
			}

			if (jsonResult.containsKey(JobConstants.PING_MAP)) {
				PaasResponse r = null;
				boolean success = false;
				SaltManager salt = SaltManager.getInstance();
				int counter = 0;
				boolean failed = false;
				do {
					if (counter > 0) {
						Thread.sleep(SaltManager.RETRY_SEC * 1000);
					}
					counter++;
					String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.maf.vm.shutdown"));
					if (sjid != null) {
						Thread.sleep(PaasContext.getIntProperty("salt.vm.shutdown.delay", 5) * 1000);
						r = new PaasResponse("forceVmShutdown", target, null, null, null);
						success = salt.checkVMShutdownStatus(r, target, sjid);
						if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
							failed = true;
						} else {
							break;
						}
					} else {
						failed = true;
					}
					if (failed) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Force VM shutdown attempt: " + counter + ". No response received from salt job: " + sjid);
					}
				} while (counter < SaltManager.RETRIES && failed);
				
				if (!success) {
					String failureMsg = "Failure submitting force VM shutdown through salt api on HV: " + target + " : " + ((r != null) ? r.getStatus().getMessage() : null);
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
					ctx.setResult(jsonResult);
					LOG.ERROR(this, failureMsg);
					ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
					return false;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Triggered force shutdown on all VMs on HV.");
				}
			}
			return true;

		} catch (Exception xe) {
			String exMsg = "Exception submitting force VM shutdown on HV: " + target;
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
			return false;
		} finally {
			rt.stop();
		}
	}

}
