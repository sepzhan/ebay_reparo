package com.ebay.cloud.reparo.jobs.bmmaintenance;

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

public class BMMaintenanceJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				BMMaintenanceContext.Stage.values(), "Perform scheduled maintenance on the bare metal.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		BMMaintenanceContext bmMaintenanceContext;
		try {
			bmMaintenanceContext = new BMMaintenanceContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing BMMaintenanceContext", e);
		}

		// Force into cancel/error stage with isDone check
		bmMaintenanceContext.isDone();
		final BMMaintenanceContext.BMMaintenanceAPI s = bmMaintenanceContext.getCurrentStage();
		try {
			if (bmMaintenanceContext.isLongRunningPaf()) {
				throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("paf.job.maxStages", 75)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(bmMaintenanceContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "BMMaintenanceJob - unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();
			try {
				final JSONObject jsonResult = bmMaintenanceContext.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				bmMaintenanceContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e, "Reparo unexpected exception");
			if (s != BMMaintenanceContext.Stage.ERROR) {
				bmMaintenanceContext.setCurrentStage(BMMaintenanceContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
