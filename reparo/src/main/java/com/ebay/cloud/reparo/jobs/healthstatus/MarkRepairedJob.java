package com.ebay.cloud.reparo.jobs.healthstatus;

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

import net.sf.json.JSONObject;

public class MarkRepairedJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            MarkRepairedContext.Stage.values(),
            "Mark an asset as repaired.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        MarkRepairedContext context;
        try {
            context = new MarkRepairedContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing MarkRepairedContext", e);
        }

        // Force into cancel/error stage with isDone check
        context.isDone();
        final MarkRepairedContext.MarkRepairedAPI s = context.getCurrentStage();
        try {
            if (context.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(context);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "MarkRepaired unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = context.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                context.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure marking repaired (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "MarkRepaired unexpection exception");
            if (s != MarkRepairedContext.Stage.ERROR) {
                context.setCurrentStage(MarkRepairedContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
