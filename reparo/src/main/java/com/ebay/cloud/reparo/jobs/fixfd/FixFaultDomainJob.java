package com.ebay.cloud.reparo.jobs.fixfd;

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
public class FixFaultDomainJob implements SchedulerJob {

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB,
				FixFaultDomainContext.Stage.values(), "Fix FaultDomains For a Given Rack");
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		FixFaultDomainContext fdContext;
		try {
			fdContext = new FixFaultDomainContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing FixFaultDomainContext", e);
		}

		// Force into cancel/error stage with isDone check
		fdContext.isDone();
		final FixFaultDomainContext.FixFaultDomainApi s = fdContext.getCurrentStage();
		try {
			if (fdContext.isLongRunning()) {
				throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("job.maxStages", 30)
						+ ") exceeded. Runaway job terminated.");
			}
			s.process(fdContext);
		} catch (final Exception e) {
			LOG.ERROR(this, e, "FixFaultDomainContext unexpected exception occurred");
			final JobStateData jobStateData = ctx.getJobStateData();

			try {
				final JSONObject jsonResult = fdContext.getJsonResult();
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				fdContext.setResult(jsonResult);
			} catch (Exception jex) {
				LOG.ERROR(this, jex, "Failure setting reason (internal error)");
			}
			jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "FixFaultDomainContext unexpection exception");
			if (s != FixFaultDomainContext.Stage.ERROR) {
				fdContext.setCurrentStage(FixFaultDomainContext.Stage.ERROR);
			} else {
				ctx.setError();
			}
		}
	}
}
