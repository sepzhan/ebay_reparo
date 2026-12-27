package com.ebay.cloud.reparo.jobs.heatmap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthStatusContext;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

public class PowerReadingJob implements SchedulerJob {
    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        PowerReadingContext context;
        try {
            context = new PowerReadingContext(ctx,SchedulerManager.getInstance());
        } catch (Exception e) {
            throw new JobException("Failure initializing PowerReadingContext", e);
        }

        context.isDone();

        final PowerReadingContext.PowerReadingAPI s = context.getCurrentStage();
        try {
            if (context.isLongRunning()) {
                throw new Exception("Reparo max stages (" +
                        PaasContext.getIntProperty("job.maxStages", 30) +
                        ") exceeded. Runaway job terminated.");
            }
            s.process(context);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "PowerReading unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = context.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                context.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                    "PowerReading unexpection exception");
            if (s != PowerReadingContext.Stage.ERROR) {
                context.setCurrentStage(PowerReadingContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }

    @Override
    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
                DescribeUtils.JOB_TYPE_JOB,
                HealthStatusContext.Stage.values(),
                "Check realtime power consumption for a set of assets described by asset id");
    }
}
