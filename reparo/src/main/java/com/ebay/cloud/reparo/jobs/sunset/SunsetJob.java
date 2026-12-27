package com.ebay.cloud.reparo.jobs.sunset;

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

/**
 * Orchestration engine callback module.
 */
public class SunsetJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_JOB, SunsetContext.Stage.values(),
				"Change the administrative status (sunset) of the target.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		SunsetContext sunsetContext;
		try {
			sunsetContext = new SunsetContext(ctx,
					SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing sunsetContext", e);
		}

		// Force into cancel/error stage with isDone check
		sunsetContext.isDone();
		final SunsetContext.SunsetAPI s = sunsetContext.getCurrentStage();
		try {
			if (sunsetContext.isLongRunning()) {
				throw new Exception("Reparo max stages ("
						+ PaasContext.getIntProperty("job.maxStages", 30)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(sunsetContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "SunsetContext unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();

			try {
				final JSONObject jsonResult = sunsetContext.getJsonResult();
				jsonResult.put(JobConstants.REASON,
						FaultReport.FAULT.STRATUSERROR.toString());
				sunsetContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "SunsetContext unexpection exception");
			if (s != SunsetContext.Stage.ERROR) {
				sunsetContext.setCurrentStage(SunsetContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
