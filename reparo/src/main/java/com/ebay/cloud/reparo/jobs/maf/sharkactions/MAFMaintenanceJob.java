package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

public class MAFMaintenanceJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				MAFMaintenanceContext.Stage.values(), "Execute MAF maintenance actions automatically.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		MAFMaintenanceContext context;
		try {
			context = new MAFMaintenanceContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing Context", e);
		}

		// Force into cancel/error stage with isDone check
		context.isDone();
		final MAFMaintenanceContext.MAFMaintenanceAPI s = context.getCurrentStage();
		try {
			s.process(context);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "MAFMaintenanceContext job unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();

			try {
				final JSONObject jsonResult = context.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				context.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e, "Reparo unexpected exception");
			if (s != MAFMaintenanceContext.Stage.ERROR) {
				context.setCurrentStage(MAFMaintenanceContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
