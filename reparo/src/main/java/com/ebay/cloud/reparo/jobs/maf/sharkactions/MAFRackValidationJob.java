package com.ebay.cloud.reparo.jobs.maf.sharkactions;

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

public class MAFRackValidationJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            MAFRackValidationContext.Stage.values(),
            "MAFValidate health of the target.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        MAFRackValidationContext mafRackValidationContext;
        try {
        		mafRackValidationContext = new MAFRackValidationContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing MAFRackValidationContext", e);
        }

        // Force into cancel/error stage with isDone check
        mafRackValidationContext.isDone();
        final MAFRackValidationContext.MAFRackValidationAPI s = mafRackValidationContext.getCurrentStage();
        try {
            if (mafRackValidationContext.isLongRunningPaf()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("paf.job.maxStages", 140) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(mafRackValidationContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "MAFRackValidation unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = mafRackValidationContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                mafRackValidationContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "MAFRackValidation unexpection exception");
            if (s != MAFRackValidationContext.Stage.ERROR) {
            		mafRackValidationContext.setCurrentStage(MAFRackValidationContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
