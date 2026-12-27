package com.ebay.cloud.reparo.jobs.cleanup;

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

public class CleanupJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				CleanupContext.Stage.values(), "Power off and exit if the asset is pingable. If the asset is down for a week, wipe the disk and cleanup asset and CMS records.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		CleanupContext cleanupContext;
		try {
			cleanupContext = new CleanupContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing CleanupContext", e);
		}

		// Force into cancel/error stage with isDone check
		cleanupContext.isDone();
		final CleanupContext.CleanupAPI s = cleanupContext.getCurrentStage();
		try {
			if (cleanupContext.isLongRunningCleanup()) {
				throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("job.maxStages", 50)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(cleanupContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Cleanup job - unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();
			try {
				final JSONObject jsonResult = cleanupContext.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				cleanupContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e, "Reparo unexpected exception");
			if (s != CleanupContext.Stage.ERROR) {
				cleanupContext.setCurrentStage(CleanupContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
