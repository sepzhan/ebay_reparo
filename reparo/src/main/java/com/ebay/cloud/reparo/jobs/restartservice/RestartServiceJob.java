package com.ebay.cloud.reparo.jobs.restartservice;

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
public class RestartServiceJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            RestartServiceContext.Stage.values(),
            "Restart the server via hypervisor.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        RestartServiceContext restartServiceContext;
        try {
            restartServiceContext = new RestartServiceContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing RestartServiceContext", e);
        }

        // Force into cancel/error stage with isDone check
        restartServiceContext.isDone();
        final RestartServiceContext.RestartServiceAPI s = restartServiceContext.getCurrentStage();
        try {
            if (restartServiceContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(restartServiceContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "RestartService unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = restartServiceContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                restartServiceContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Restart Service unexpection exception");
            if (s != RestartServiceContext.Stage.ERROR) {
                restartServiceContext.setCurrentStage(RestartServiceContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
