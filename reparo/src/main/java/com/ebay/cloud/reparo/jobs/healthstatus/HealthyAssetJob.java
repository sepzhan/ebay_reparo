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
public class HealthyAssetJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            HealthyAssetContext.Stage.values(),
            "Run through the healthy diagnostics associated with an asset and return it to cache.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        HealthyAssetContext healthyAssetContext;
        try {
            healthyAssetContext = new HealthyAssetContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing HealthyAssetContext", e);
        }

        // Force into cancel/error stage with isDone check
        healthyAssetContext.isDone();
        final FixAssetContext.FixAssetAPI s = healthyAssetContext.getCurrentStage();
        try {
            if (healthyAssetContext.isFAJLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(healthyAssetContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "HealthyAsset unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = healthyAssetContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, e.getMessage());
                healthyAssetContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "HealthyAsset unexpection exception");
            if (s != HealthyAssetContext.Stage.ERROR) {
                healthyAssetContext.setCurrentStage(HealthyAssetContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
