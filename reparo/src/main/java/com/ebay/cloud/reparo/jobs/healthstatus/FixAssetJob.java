package com.ebay.cloud.reparo.jobs.healthstatus;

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
public class FixAssetJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            HealthyAssetContext.Stage.values(),
            "Run through the fix asset flow to do asset automatic remedy and open bf tickets if failed.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        FixAssetContext fixAssetContext;
        try {
        	fixAssetContext = new FixAssetContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing FixAssetContext", e);
        }

        // Force into cancel/error stage with isDone check
        fixAssetContext.isDone();
        final FixAssetContext.FixAssetAPI s = fixAssetContext.getCurrentStage();
        try {
            s.process(fixAssetContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Fixassetjob unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = fixAssetContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, e.getMessage());
                fixAssetContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Fixassetjob unexpection exception");
            if (s != FixAssetContext.Stage.ERROR) {
            	fixAssetContext.setCurrentStage(FixAssetContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
