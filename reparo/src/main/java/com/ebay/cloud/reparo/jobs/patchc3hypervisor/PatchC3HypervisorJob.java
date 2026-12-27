package com.ebay.cloud.reparo.jobs.patchc3hypervisor;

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


public class PatchC3HypervisorJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            PatchC3HypervisorContext.Stage.values(),
            "Patch C3 Hypervisor.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        ctx.getJobStateData().changeJobData(JobStatusEnum.ERROR, null, "this job is disabled");
        ctx.setError();
        // PatchC3HypervisorContext patchc3HypervisorContext;
        // try {
        // 	patchc3HypervisorContext = new PatchC3HypervisorContext(ctx, SchedulerManager.getInstance());
        // } catch (final Exception e) {
        //     throw new JobException("Failure initializing PatchC3HypervisorContext", e);
        // }
        // patchc3HypervisorContext.isDone();
        // final PatchC3HypervisorContext.PatchC3HypervisorAPI s = patchc3HypervisorContext.getCurrentStage();
        // try {
        //     if (patchc3HypervisorContext.isLongRunningPaf()) {
        //         throw new Exception("Reparo max stages (" + 
        //             PaasContext.getIntProperty("paf.job.maxStages", 75) +
        //             ") exceeded. Runaway job terminated.");
        //     }
        //     s.process(patchc3HypervisorContext);
        // } catch (final Exception e) {
        //     LOG.ERROR(this, e, "PatchC3Hypervisor job - unexpected exception occurred");
        //     final JobStateData jobStateData = ctx.getJobStateData();
        //     try {
        //         final JSONObject jsonResult = patchc3HypervisorContext.getJsonResult();
        //         jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
        //         patchc3HypervisorContext.setResult(jsonResult);
        //     } catch (Exception jex) {
        //         LOG.ERROR(this, jex, "Failure setting reason (internal error)");
        //     }
        //     jobStateData.changeJobData(JobStatusEnum.ERROR, e,
        //         "Reparo unexpected exception");
        //     if (s != PatchC3HypervisorContext.Stage.ERROR) {
        //     	patchc3HypervisorContext.setCurrentStage(PatchC3HypervisorContext.Stage.ERROR);
        //     } else {
        //         ctx.setError();
        //     }
        // }
        return;
    }
}
