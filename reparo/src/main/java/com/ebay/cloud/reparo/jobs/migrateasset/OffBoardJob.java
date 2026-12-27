package com.ebay.cloud.reparo.jobs.migrateasset;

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


public class OffBoardJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            OffBoardContext.Stage.values(),
            "Migrate all the VMs off a faulty production and delete the node server.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        OffBoardContext offBoardContext;
        try {
        	offBoardContext = new OffBoardContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing OffBoardContext", e);
        }

        // Force into cancel/error stage with isDone check
        offBoardContext.isDone();
        final OffBoardContext.OffBoardAPI s = offBoardContext.getCurrentStage();
        try {
            if (offBoardContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(offBoardContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Offboard job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = offBoardContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                offBoardContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpection exception");
            if (s != OffBoardContext.Stage.ERROR) {
            	offBoardContext.setCurrentStage(OffBoardContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
