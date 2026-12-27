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


public class PXERebootJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            PXERebootContext.Stage.values(),
            "Reregister the asset including PXE booting to MiniOS.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        PXERebootContext pxeRebootContext;
        try {
            pxeRebootContext = new PXERebootContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing pxeRebootContext", e);
        }

        // Force into cancel/error stage with isDone check
        pxeRebootContext.isDone();
        final PXERebootContext.PXERebootAPI s = pxeRebootContext.getCurrentStage();
        try {
            if (pxeRebootContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(pxeRebootContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "PXEReset job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = pxeRebootContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                pxeRebootContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != PXERebootContext.Stage.ERROR) {
                pxeRebootContext.setCurrentStage(PXERebootContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
