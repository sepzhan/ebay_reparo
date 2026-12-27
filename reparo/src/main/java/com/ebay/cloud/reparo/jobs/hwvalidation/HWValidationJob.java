package com.ebay.cloud.reparo.jobs.hwvalidation;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

/**
 * Created by jingzhang1 on 5/4/17.
 */
public class HWValidationJob implements SchedulerJob {

        public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            HWValidationContext.Stage.values(),
            "Execute a series of flask commands against the mini os.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        HWValidationContext context;
        try {
            context = new HWValidationContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing Context", e);
        }

        // Force into cancel/error stage with isDone check
        context.isDone();
        final HWValidationContext.HWValidationAPI s = context.getCurrentStage();
        try {            
            s.process(context);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "HWValidationContext job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = context.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                context.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != HWValidationContext.Stage.ERROR) {
                context.setCurrentStage(HWValidationContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
