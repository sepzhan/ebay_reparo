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

public class ChangeStatusJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            ChangeStatusContext.Stage.values(),
            "Change the health status of an asset.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        ChangeStatusContext changeStatusContext;
        try {
            changeStatusContext = new ChangeStatusContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing ChangeStatusContext", e);
        }

        // Force into cancel/error stage with isDone check
        changeStatusContext.isDone();
        final ChangeStatusContext.ChangeStatusAPI s = changeStatusContext.getCurrentStage();
        try {
            if (changeStatusContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(changeStatusContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "ChangeStatus unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = changeStatusContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                changeStatusContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "ChangeStatus unexpection exception");
            if (s != ChangeStatusContext.Stage.ERROR) {
                changeStatusContext.setCurrentStage(ChangeStatusContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
