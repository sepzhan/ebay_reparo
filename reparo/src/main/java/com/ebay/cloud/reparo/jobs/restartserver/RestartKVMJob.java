package com.ebay.cloud.reparo.jobs.restartserver;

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

public class RestartKVMJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            RestartKVMContext.Stage.values(),
            "Restart the KVM.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        RestartKVMContext restartKVMContext;
        try {
            restartKVMContext = new RestartKVMContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing RestartKVMContext", e);
        }

        // Force into cancel/error stage with isDone check
        restartKVMContext.isDone();
        final RestartKVMContext.RestartKVMAPI s = restartKVMContext.getCurrentStage();
        try {
            if (restartKVMContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(restartKVMContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "RestartKVM unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = restartKVMContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                restartKVMContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Restart Server unexpection exception");
            if (s != RestartKVMContext.Stage.ERROR) {
                restartKVMContext.setCurrentStage(RestartKVMContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
