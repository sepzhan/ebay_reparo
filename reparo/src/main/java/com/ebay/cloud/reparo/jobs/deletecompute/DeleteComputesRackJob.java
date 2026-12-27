package com.ebay.cloud.reparo.jobs.deletecompute;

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


public class DeleteComputesRackJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            DeletecomputeContext.Stage.values(),
            "Deletes all the computes inside a rack");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        DeleteComputesRackContext deletecomputesRackContext;
        try {
            deletecomputesRackContext = new DeleteComputesRackContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing DeleteComputesRackContext", e);
        }

        // Force into cancel/error stage with isDone check
        deletecomputesRackContext.isDone();
        final DeleteComputesRackContext.DeleteComputesRackAPI s = deletecomputesRackContext.getCurrentStage();
        try {
            if (deletecomputesRackContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(deletecomputesRackContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "DeleteComputesRack job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = deletecomputesRackContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                deletecomputesRackContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != DeleteComputesRackContext.Stage.ERROR) {
                deletecomputesRackContext.setCurrentStage(DeleteComputesRackContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
