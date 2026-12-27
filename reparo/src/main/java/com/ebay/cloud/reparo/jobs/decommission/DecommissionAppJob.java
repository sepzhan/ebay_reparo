package com.ebay.cloud.reparo.jobs.decommission;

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


public class DecommissionAppJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            DecommissionAppContext.Stage.values(),
            "Decommission an application service, removing all service instances, the application service and the environment if there are no additional application serivces associated with it.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        ctx.getJobStateData().changeJobData(JobStatusEnum.ERROR, null, "this job is disabled");
        ctx.setError();

        // DecommissionAppContext decommissionAppContext;
        // try {
        //     decommissionAppContext = new DecommissionAppContext(ctx, SchedulerManager.getInstance());
        // } catch (final Exception e) {
        //     throw new JobException("Failure initializing DecommissionAppContext", e);
        // }

        // // Force into cancel/error stage with isDone check
        // decommissionAppContext.isDone();
        // final DecommissionAppContext.DecommissionAppAPI s = decommissionAppContext.getCurrentStage();
        // try {
        //     if (decommissionAppContext.isLongRunning()) {
        //         throw new Exception("Reparo max stages (" + 
        //             PaasContext.getIntProperty("job.maxStages", 30) +
        //             ") exceeded. Runaway job terminated.");
        //     }
        //     s.process(decommissionAppContext);
        // } catch (final Exception e) {
        //     LOG.ERROR(this, e, "DecommissionApp job unexpected exception occurred");
        //     final JobStateData jobStateData = ctx.getJobStateData();
        //     try {
        //         final JSONObject jsonResult = decommissionAppContext.getJsonResult();
        //         jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
        //         decommissionAppContext.setResult(jsonResult);
        //     } catch (Exception jex) {
        //         LOG.ERROR(this, jex, "Failure setting reason (internal error)");
        //     }
        //     jobStateData.changeJobData(JobStatusEnum.ERROR, e,
        //         "Reparo unexpected exception");
        //     if (s != DecommissionAppContext.Stage.ERROR) {
        //         decommissionAppContext.setCurrentStage(DecommissionAppContext.Stage.ERROR);
        //     } else {
        //         ctx.setError();
        //     }
        // }
        return;
    }
}
