package com.ebay.cloud.reparo.jobs.powercycle;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;


public class PoweroffJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            PoweroffContext.Stage.values(),
            "Power off the server.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        PoweroffContext poweroffContext;
        try {
            poweroffContext = new PoweroffContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing PoweroffContext", e);
        }

        // Force into cancel/error stage with isDone check
        poweroffContext.isDone();
        final PoweroffContext.PoweroffAPI s = poweroffContext.getCurrentStage();
        try {
            if (poweroffContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(poweroffContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Powercycle job unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = poweroffContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                poweroffContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Reparo unexpected exception");
            if (s != PoweroffContext.Stage.ERROR) {
                poweroffContext.setCurrentStage(PoweroffContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
