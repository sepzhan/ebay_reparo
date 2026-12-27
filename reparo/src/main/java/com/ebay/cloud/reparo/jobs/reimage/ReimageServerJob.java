package com.ebay.cloud.reparo.jobs.reimage;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

public class ReimageServerJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            ReimageServerContext.Stage.values(),
            "Reimage a server.");
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {

        ReimageServerContext reimageServerContext;
        try {
            reimageServerContext = new ReimageServerContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing ReimageServerContext", e);
        }

        // Force into cancel/error stage with isDone check
        reimageServerContext.isDone();
        final ReimageServerContext.ReimageServerAPI s = reimageServerContext.getCurrentStage();
        try {
            if (reimageServerContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" +
                        PaasContext.getIntProperty("job.maxStages", 30) +
                        ") exceeded. Runaway job terminated.");
            }
            s.process(reimageServerContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "ReimageServer unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = reimageServerContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                reimageServerContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "ReimageServer unexpection exception");
            if (s != ReimageServerContext.Stage.ERROR) {
                reimageServerContext.setCurrentStage(ReimageServerContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
