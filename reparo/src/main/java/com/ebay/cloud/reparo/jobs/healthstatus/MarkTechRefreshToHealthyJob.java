package com.ebay.cloud.reparo.jobs.healthstatus;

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


public class MarkTechRefreshToHealthyJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB, MarkTechRefreshToHealthyContext.Stage.values(),
            "Mark the rack, all the asset servers in the rack from TechRefresh state to Healthy state and enable C3 hypervisors in the rack");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
    	MarkTechRefreshToHealthyContext markTechRefreshToHealthyContext;
        try {
        	markTechRefreshToHealthyContext = new MarkTechRefreshToHealthyContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing MarkTechRefreshToHealthyContext", e);
        }

        // Force into cancel/error stage with isDone check
        markTechRefreshToHealthyContext.isDone();
        final MarkTechRefreshToHealthyContext.MarkTechRefreshToHealthyAPI s = markTechRefreshToHealthyContext.getCurrentStage();
        try {
            if (markTechRefreshToHealthyContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(markTechRefreshToHealthyContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "MarkTechRefreshToHealthy unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = markTechRefreshToHealthyContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                markTechRefreshToHealthyContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e, "MarkTechRefreshToHealthy unexpected exception");
            if (s != MarkTechRefreshToHealthyContext.Stage.ERROR) {
            	markTechRefreshToHealthyContext.setCurrentStage(MarkTechRefreshToHealthyContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
