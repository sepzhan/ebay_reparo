package com.ebay.cloud.reparo.jobs.createcompute;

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


public class CreateComputeJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            CreateComputeContext.Stage.values(),
            "Create an individual compute.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CreateComputeContext createComputeContext;
        try {
        	createComputeContext = new CreateComputeContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing CreateComputeContext", e);
        }

        // Force into cancel/error stage with isDone check
        createComputeContext.isDone();
        final CreateComputeContext.CreateComputeAPI s = createComputeContext.getCurrentStage();
        try {
            if (createComputeContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(createComputeContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Create compute job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = createComputeContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                createComputeContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != CreateComputeContext.Stage.ERROR) {
            	createComputeContext.setCurrentStage(CreateComputeContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
