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

public class FWOOBUpgradeJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				FWOOBUpgradeContext.Stage.values(), "Perform OOB firmware upgrade on the bare metal.");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		FWOOBUpgradeContext fwOOBUpgradeContext;
		try {
			fwOOBUpgradeContext = new FWOOBUpgradeContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing FWOOBUpgradeContext", e);
		}

		// Force into cancel/error stage with isDone check
		fwOOBUpgradeContext.isDone();
		final FWOOBUpgradeContext.FWOOBUpgradeAPI s = fwOOBUpgradeContext.getCurrentStage();
		try {
			if (fwOOBUpgradeContext.isLongRunningPaf()) {
				throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("paf.job.maxStages", 75)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(fwOOBUpgradeContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "FWOOBUpgradeJob - unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();
			try {
				final JSONObject jsonResult = fwOOBUpgradeContext.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				fwOOBUpgradeContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			if (fwOOBUpgradeContext.isMultiAssetJob()) {
				fwOOBUpgradeContext.setCurrentStage(FWOOBUpgradeContext.Stage.ERROR);
				return;
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e, "Reparo unexpected exception");
			if (s != FWOOBUpgradeContext.Stage.ERROR) {
				fwOOBUpgradeContext.setCurrentStage(FWOOBUpgradeContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
