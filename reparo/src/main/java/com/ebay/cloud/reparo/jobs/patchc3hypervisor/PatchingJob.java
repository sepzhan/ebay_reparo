package com.ebay.cloud.reparo.jobs.patchc3hypervisor;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class PatchingJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				PatchingContext.Stage.values(), "Host patching.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		PatchingContext patchingContext;
		try {
			patchingContext = new PatchingContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing PatchingContext", e);
		}

		// Force into cancel/error stage with isDone check
		patchingContext.isDone();
		final PatchingContext.PatchingAPI s = patchingContext.getCurrentStage();
		try {
			if (patchingContext.isLongRunningPaf()) {
				throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("paf.job.maxStages", 75)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(patchingContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Patching job - unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();
			try {
				final JSONObject jsonResult = patchingContext.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				patchingContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e, "Reparo unexpected exception");
			if (s != PatchingContext.Stage.ERROR) {
				patchingContext.setCurrentStage(PatchingContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
