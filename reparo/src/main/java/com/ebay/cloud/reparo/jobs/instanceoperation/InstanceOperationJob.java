package com.ebay.cloud.reparo.jobs.instanceoperation;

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

/**
 * Orchestration engine callback module.
 */
public class InstanceOperationJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            InstanceOperationContext.Stage.values(),
            "Perform an operation on a single service instance.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        InstanceOperationContext instanceOperationContext;
        try {
            instanceOperationContext = new InstanceOperationContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing InstanceOperationContext", e);
        }

        // Force into cancel/error stage with isDone check
        instanceOperationContext.isDone();
        final InstanceOperationContext.InstanceOperationAPI s = instanceOperationContext.getCurrentStage();
        try {
            if (instanceOperationContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(instanceOperationContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "InstanceOperation unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = instanceOperationContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                instanceOperationContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Instance Operation unexpected exception");
            if (s != InstanceOperationContext.Stage.ERROR) {
                instanceOperationContext.setCurrentStage(InstanceOperationContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
