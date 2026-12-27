package com.ebay.cloud.reparo.jobs.adminstatus;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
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
public class RackStatusJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            RackStatusContext.Stage.values(),
            "Change the administrative status (adminstatus) of the target.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        RackStatusContext rackStatusContext;
        try {
            rackStatusContext = new RackStatusContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing RackStatusContext", e);
        }

        // Force into cancel/error stage with isDone check
        rackStatusContext.isDone();
        final RackStatusContext.RackStatusAPI s = rackStatusContext.getCurrentStage();
        try {
            if (rackStatusContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(rackStatusContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "RackStatus unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = rackStatusContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                rackStatusContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "RackStatus unexpection exception");
            if (s != RackStatusContext.Stage.ERROR) {
                rackStatusContext.setCurrentStage(RackStatusContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
