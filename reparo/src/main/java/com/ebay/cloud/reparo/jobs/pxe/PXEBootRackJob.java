package com.ebay.cloud.reparo.jobs.pxe;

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


public class PXEBootRackJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            PXEBootContext.Stage.values(),
            "PXE boot all the assets in a rack to MiniOS and reregister the asset.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        PXEBootRackContext pxeBootRackContext;
        try {
            pxeBootRackContext = new PXEBootRackContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing pxeBootRackContext", e);
        }

        // Force into cancel/error stage with isDone check
        pxeBootRackContext.isDone();
        final PXEBootRackContext.PXEBootRackAPI s = pxeBootRackContext.getCurrentStage();
        try {
            if (pxeBootRackContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(pxeBootRackContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "PXEBootRack job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = pxeBootRackContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                pxeBootRackContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != PXEBootRackContext.Stage.ERROR) {
                pxeBootRackContext.setCurrentStage(PXEBootRackContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
