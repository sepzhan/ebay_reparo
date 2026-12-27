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


public class MarkTechRefreshJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB, MarkTechRefreshContext.Stage.values(),
            "Mark the rack, all the asset servers in the rack in TechRefresh state and disable C3 hypervisors in the rack");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
    	MarkTechRefreshContext markTechRefreshContext;
        try {
        	markTechRefreshContext = new MarkTechRefreshContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing HealthStatusContext", e);
        }

        // Force into cancel/error stage with isDone check
        markTechRefreshContext.isDone();
        final MarkTechRefreshContext.MarkTechRefreshAPI s = markTechRefreshContext.getCurrentStage();
        try {
            if (markTechRefreshContext.isLongRunningPaf()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("paf.job.maxStages", 120) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(markTechRefreshContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "MarkTechRefresh unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = markTechRefreshContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                markTechRefreshContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e, "MarkTechRefresh unexpected exception");
            if (s != MarkTechRefreshContext.Stage.ERROR) {
            	markTechRefreshContext.setCurrentStage(MarkTechRefreshContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
