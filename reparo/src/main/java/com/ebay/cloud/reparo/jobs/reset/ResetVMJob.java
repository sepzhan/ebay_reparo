package com.ebay.cloud.reparo.jobs.reset;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.*;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

public class ResetVMJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            ResetVMContext.Stage.values(),
            "Perform a hard reset on the VM via hypervisor.");
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {

        ResetVMContext resetVMContext;
        try {
            resetVMContext = new ResetVMContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing ResetVMAPI", e);
        }

        // Force into cancel/error stage with isDone check
        resetVMContext.isDone();
        final ResetVMContext.ResetVMAPI s = resetVMContext.getCurrentStage();
        try {
            if (resetVMContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" +
                        PaasContext.getIntProperty("job.maxStages", 30) +
                        ") exceeded. Runaway job terminated.");
            }
            s.process(resetVMContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "ResetVM unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = resetVMContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                resetVMContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "ResetVM unexpected exception");
            if (s != ResetVMContext.Stage.ERROR) {
                resetVMContext.setCurrentStage(ResetVMContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
