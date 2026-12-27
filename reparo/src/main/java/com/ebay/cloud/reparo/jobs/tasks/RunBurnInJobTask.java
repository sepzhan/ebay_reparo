package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.SddzDualWriteContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class RunBurnInJobTask {
	public static final String TASK_NAME = RunBurnInJobTask.class.getName();
	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.fixnodelom.timeout", 60) * 60;
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, "Schedule a BurnIn job as child job");

	public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME, Entity.INDEX_SERVICE, "Schedule a BurnIn job as child job");
	}


	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
				&& jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
		
		
		try {

			rt.start();
			
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
				return false;
			}

			boolean dryRun = jsonResult.containsKey(JobConstants.DRYRUN) ? jsonResult.getBoolean(JobConstants.DRYRUN)
					: false;

			EntityResponse r = new EntityResponse(TASK_NAME,
					target, null, null, null);
			r.setUser(ctx.getJobStateData().getOwner());
			String type = PaasContext.getProperty("reparo.lcm.repaired_check.burnin.type", "remote");
			
			int coverage = jsonResult.containsKey(JobConstants.COVERAGE) ? jsonResult.getInt(JobConstants.COVERAGE) : -1;
			if( coverage < 0) 
			    coverage = jsonInput.containsKey(JobConstants.COVERAGE) ? jsonInput.getInt(JobConstants.COVERAGE) : 0;

			int duration = jsonResult.containsKey(JobConstants.DURATION) ? jsonResult.getInt(JobConstants.DURATION) : -1;
			if( duration < 0)
			    duration = jsonInput.containsKey(JobConstants.DURATION) ? jsonInput.getInt(JobConstants.DURATION) : 0;

			try {
				SddzDualWriteContext.setEnabled(needDualWrite);
				JobsManager.getInstance().burnin(r, target, dryRun, type, coverage, duration, false, false, false);
			} finally {
				SddzDualWriteContext.clear();
			}
			String jobid = r.getId();
			ctx.changeJobData(JobStatusEnum.EXECUTING, 
					String.format("Started the burnin job %s,type = %s,  duration = %d, coverage = %d ",  
							jobid, type, duration, coverage));
			jsonResult.put(JobConstants.CHILD_JOB_ID, jobid);
	        ctx.setResult(jsonResult);
			return true;

		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching a burnin job " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching a burnin job");
			return false;
		} finally {

			rt.stop();
		}

	}
	

}

