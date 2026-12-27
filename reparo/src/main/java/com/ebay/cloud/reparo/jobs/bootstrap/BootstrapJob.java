package com.ebay.cloud.reparo.jobs.bootstrap;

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

public class BootstrapJob implements SchedulerJob {
	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), 
				DescribeUtils.JOB_TYPE_JOB,
				BootstrapContext.Stage.values(),
				"TOBe filled");
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		BootstrapContext bsContext;
		try {
			bsContext = new BootstrapContext(ctx, SchedulerManager.getInstance());
		} catch(final Exception e) {
			throw new JobException("Failure initializing BootstrapContext", e);
		}
		
		// Force into cancel/error stage with isDone check
		bsContext.isDone();
		final BootstrapContext.BootstrapAPI s = bsContext.getCurrentStage();
		try {
			if (bsContext.isLongRunning()) {
				throw new Exception("Reparo max stages (" +
						PaasContext.getIntProperty("job.maxStages", 30) +
						") exceeded. Runaway job terminated.");
			}
			s.process(bsContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Bootstrap unexpected exception occured:");
			final JobStateData jobStateData = ctx.getJobStateData();
			try {
					final JSONObject jsonResult = bsContext.getJsonResult();
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR);
					bsContext.setResult(jsonResult);
			} catch (Exception ex) {
				LOG.ERROR(this, ex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
			if (s != BootstrapContext.Stage.ERROR) {
				bsContext.setCurrentStage(BootstrapContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
