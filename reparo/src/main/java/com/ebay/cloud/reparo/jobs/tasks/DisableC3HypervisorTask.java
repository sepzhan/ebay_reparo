package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DisableC3HypervisorTask {

	public static final int TIMEOUT = PaasContext.getIntProperty("phantom.disablehypervisor.timeout", 120 * 60);
	private static final RollingTimer Task = RollingTimer.getTimer(
		"JobsManager.disableC3Hypervisor", "PHANTOM DISABLE HYPERVISOR");

	public static Entity describe() {
		return DescribeUtils.describeStage("DisableC3HypervisorTask",
			Entity.PHANTOM_SERVICE,
			"Call PHANTOM to disable hypervisor");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			jsonResult.put(JobConstants.STAGE, JobConstants.DISABLE_C3_HYPERVISOR);
			jsonResult.put(JobConstants.VALIDATE_PHANTOM_JOB_TIME, TIMEOUT);
			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);

			jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_OPERATION, "disable hypervisor");
			jsonResult.put(JobConstants.REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY, true);
			String fqdn = null;
			boolean novaDisable = false;
			String reason = null;
			String errorCode = null;
			String crTicket = null;
			if (jsonInput.containsKey(JobConstants.NODE_SERVER)) {
				fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
			}
			if (jsonInput.containsKey(JobConstants.NOVA_DISABLE)) {
			    novaDisable = jsonInput.getBoolean(JobConstants.NOVA_DISABLE);
			} else if (jsonResult.containsKey(JobConstants.NOVA_DISABLE)) {
			    novaDisable = jsonResult.getBoolean(JobConstants.NOVA_DISABLE);
			}
			
			if (jsonInput.containsKey(JobConstants.REASON)) {
				reason = jsonInput.getString(JobConstants.REASON);
			} else if(jsonResult.containsKey(JobConstants.REASON)){
				reason = jsonResult.getString(JobConstants.REASON);
			}
			
			if (jsonInput.containsKey(JobConstants.ERROR_CODE)) {
				errorCode = jsonInput.getString(JobConstants.ERROR_CODE);
			} else if(jsonResult.containsKey(JobConstants.ERROR_CODE)){
				errorCode = jsonResult.getString(JobConstants.ERROR_CODE);
			}
			
			if (jsonInput.containsKey(JobConstants.CR_TICKET)) {
				crTicket = jsonInput.getString(JobConstants.CR_TICKET);
			}

			try {
				PaasResponse r = new PaasResponse("disablehypervisor", fqdn, null, null, null);
				String reasonWithTicket = StringUtils.isBlank(crTicket) ? reason : reason + ". [Associated CR ticket: " + crTicket + "]";
				if (!PhantomManager.getInstance().disableC3Hypervisor(r, fqdn, reasonWithTicket, errorCode, novaDisable)) {
					String message = "Failure disabling c3 hypervisor : " + r.getStatus().getMessage();
					LOG.ERROR(this, message);
					FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
					jsonResult.put(JobConstants.REASON, fault.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING,
						message);
					return false;
				} else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Disable C3 hypervisor initiated. Phantom Job id:" + r.getId());
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    if (StringUtils.isBlank(crTicket)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"The reason provided by the user: " + reason);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"The reason provided by the user: " + reasonWithTicket);
					}
                    ctx.setResult(jsonResult);
                    return true;
				}
			} catch (Exception e) {
				String message = "Failure disable c3 hypervisor";
				LOG.ERROR(this, e, message);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
				return false;
			}

		} finally {
			rt.stop();
		}
	}
}