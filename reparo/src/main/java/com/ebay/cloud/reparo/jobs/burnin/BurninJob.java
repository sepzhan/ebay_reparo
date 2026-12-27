package com.ebay.cloud.reparo.jobs.burnin;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;


public class BurninJob implements SchedulerJob {

    public static int getBurninJobDefaultDuration() {
        return PaasContext.getIntProperty("job.burnin.delay", 86400);
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            BurninContext.Stage.values(),
            "Execute a series of flask commands against the mini os.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        BurninContext context;
        try {
            context = new BurninContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing BurninContext", e);
        }

        // Force into cancel/error stage with isDone check
        context.isDone();
        final BurninContext.BurninAPI s = context.getCurrentStage();
        try {
            if (context.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(context);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "BurninContext job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = context.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                context.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != BurninContext.Stage.ERROR) {
                context.setCurrentStage(BurninContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
