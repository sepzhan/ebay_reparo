package com.ebay.cloud.reparo.jobs.createvendorrma;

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


public class CreateVendorRMAJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            CreateVendorRMAContext.Stage.values(),
            "Create an vendor RMA ticket for this asset");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
    	CreateVendorRMAContext createVendorRMAContext;
        try {
        	createVendorRMAContext = new CreateVendorRMAContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing CreateVendorRMAContext", e);
        }

        // Force into cancel/error stage with isDone check
        createVendorRMAContext.isDone();
        final CreateVendorRMAContext.CreateVendorRMAAPI s = createVendorRMAContext.getCurrentStage();
        try {
            if (createVendorRMAContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(createVendorRMAContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Create compute job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();
            try {
                final JSONObject jsonResult = createVendorRMAContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                createVendorRMAContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != CreateVendorRMAContext.Stage.ERROR) {
            	createVendorRMAContext.setCurrentStage(CreateVendorRMAContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
