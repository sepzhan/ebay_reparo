package com.ebay.cloud.reparo.jobs.test;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.tickets.TicketsContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.ImmediateFailoverJob;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

@ImmediateFailoverJob
public class PressureTestJob implements SchedulerJob {

	public Entity describe() {
		Entity entity = DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				TicketsContext.Stage.values(), "This job is used for pressure testing for the job system of Reparo.");
		entity.set(DescribeUtils.JOB_CLASS_NAME, this.getClass().getName());
		return entity;
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		PressureTestContext pressureTestContext;
		try {
			pressureTestContext = new PressureTestContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing PressureTestContext", e);
		}

		// Force into cancel/error stage with isDone check
		pressureTestContext.isDone();
		final PressureTestContext.PressureTestAPI s = pressureTestContext.getCurrentStage();
		try {
			if (pressureTestContext.isLongRunning()) {
				throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("job.maxStages", 30)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(pressureTestContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "PressureTest job unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();

			try {
				final JSONObject jsonResult = pressureTestContext.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				pressureTestContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e, "Reparo unexpected exception");
			if (s != PressureTestContext.Stage.ERROR) {
				pressureTestContext.setCurrentStage(PressureTestContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}