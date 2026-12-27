package com.ebay.cloud.reparo.jobs.reboot;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

public class RebootVMJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            RebootVMContext.Stage.values(),
            "Perform a reboot on the VM via hypervisor.");
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {

        RebootVMContext rebootVMContext;
        try {
            rebootVMContext = new RebootVMContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing RebootVMAPI", e);
        }

        // Force into cancel/error stage with isDone check
        rebootVMContext.isDone();
        final RebootVMContext.RebootVMAPI s = rebootVMContext.getCurrentStage();
        try {
            if (rebootVMContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" +
                        PaasContext.getIntProperty("job.maxStages", 30) +
                        ") exceeded. Runaway job terminated.");
            }
            s.process(rebootVMContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "RebootVM unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = rebootVMContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                rebootVMContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "RebootVM unexpected exception");
            if (s != RebootVMContext.Stage.ERROR) {
                rebootVMContext.setCurrentStage(RebootVMContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
