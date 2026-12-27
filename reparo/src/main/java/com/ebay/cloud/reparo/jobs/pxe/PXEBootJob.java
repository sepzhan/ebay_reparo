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


public class PXEBootJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            PXEBootContext.Stage.values(),
            "PXE boot the server to MiniOS and reregister the asset.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        PXEBootContext pxeBootContext;
        try {
            pxeBootContext = new PXEBootContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing pxeBootContext", e);
        }

        // Force into cancel/error stage with isDone check
        pxeBootContext.isDone();
        final PXEBootContext.PXEBootAPI s = pxeBootContext.getCurrentStage();
        try {
            if (pxeBootContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(pxeBootContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "PXEReset job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = pxeBootContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                pxeBootContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != PXEBootContext.Stage.ERROR) {
                pxeBootContext.setCurrentStage(PXEBootContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
