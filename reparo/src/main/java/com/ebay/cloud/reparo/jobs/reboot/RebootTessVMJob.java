package com.ebay.cloud.reparo.jobs.reboot;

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

import net.sf.json.JSONObject;


public class RebootTessVMJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            RebootTessVMContext.Stage.values(),
            "Reboot VM for a tess node.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        RebootTessVMContext rebootTessVmContext;
        try {
        	rebootTessVmContext = new RebootTessVMContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing RebootTessVMContext", e);
        }

        // Force into cancel/error stage with isDone check
        rebootTessVmContext.isDone();
        final RebootTessVMContext.RebootTessVMAPI s = rebootTessVmContext.getCurrentStage();
        try {
            if (rebootTessVmContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(rebootTessVmContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "RebootTessVM job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = rebootTessVmContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                rebootTessVmContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpection exception");
            if (s != RebootTessVMContext.Stage.ERROR) {
            	rebootTessVmContext.setCurrentStage(RebootTessVMContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
