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


public class BiosBootJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            BiosBootContext.Stage.values(),
            "Boot the server to BIOS and leave it there for debugging.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        BiosBootContext biosBootContext;
        try {
            biosBootContext = new BiosBootContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing biosBootContext", e);
        }

        // Force into cancel/error stage with isDone check
        biosBootContext.isDone();
        final BiosBootContext.BiosBootAPI s = biosBootContext.getCurrentStage();
        try {
            if (biosBootContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(biosBootContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "BiosBoot job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = biosBootContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                biosBootContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != BiosBootContext.Stage.ERROR) {
                biosBootContext.setCurrentStage(BiosBootContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
