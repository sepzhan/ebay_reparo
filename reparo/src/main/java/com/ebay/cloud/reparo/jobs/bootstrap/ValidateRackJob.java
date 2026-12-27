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

public class ValidateRackJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            ValidateRackContext.Stage.values(),
            "Initiate a job to validate the rack. MORE INFO TO BE ADDED");
    }

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		ValidateRackContext vldtContext;
		try {
			vldtContext = new ValidateRackContext(ctx, SchedulerManager.getInstance());
		} catch (final Exception e) {
			throw new JobException("Failure initializing ValidateRackContext", e);
		}

        // Force into cancel/error stage with isDone check
		vldtContext.isDone();
        final ValidateRackContext.ValidateRackAPI s = vldtContext.getCurrentStage();
        try {
            if (vldtContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(vldtContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Validate Rack unexpected exception occurred:");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = vldtContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                vldtContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != ValidateRackContext.Stage.ERROR) {
            	vldtContext.setCurrentStage(ValidateRackContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
	}
}

