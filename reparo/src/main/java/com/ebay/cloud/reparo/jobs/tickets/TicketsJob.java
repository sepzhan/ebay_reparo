package com.ebay.cloud.reparo.jobs.tickets;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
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


public class TicketsJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            TicketsContext.Stage.values(),
            "Create an SASRV or Trace ticket. This job is used for tracking purposes to diagnose issues with the ticketing system.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        TicketsContext ticketsContext;
        try {
            ticketsContext = new TicketsContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing TicketsContext", e);
        }

        // Force into cancel/error stage with isDone check
        ticketsContext.isDone();
        final TicketsContext.TicketsAPI s = ticketsContext.getCurrentStage();
        try {
            if (ticketsContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(ticketsContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Tickets job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = ticketsContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ticketsContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != TicketsContext.Stage.ERROR) {
                ticketsContext.setCurrentStage(TicketsContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
