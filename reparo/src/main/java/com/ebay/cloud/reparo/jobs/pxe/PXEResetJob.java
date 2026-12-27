package com.ebay.cloud.reparo.jobs.pxe;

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


public class PXEResetJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            PXEResetContext.Stage.values(),
            "Reregister the asset including PXE booting it to MiniOS.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        PXEResetContext pxeResetContext;
        try {
            pxeResetContext = new PXEResetContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing PXEResetContext", e);
        }

        // Force into cancel/error stage with isDone check
        pxeResetContext.isDone();
        final PXEResetContext.PXEResetAPI s = pxeResetContext.getCurrentStage();
        try {
            if (pxeResetContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(pxeResetContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "PXEReset job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = pxeResetContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                pxeResetContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != PXEResetContext.Stage.ERROR) {
                pxeResetContext.setCurrentStage(PXEResetContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
