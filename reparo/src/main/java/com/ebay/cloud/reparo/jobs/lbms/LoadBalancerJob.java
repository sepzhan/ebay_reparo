package com.ebay.cloud.reparo.jobs.lbms;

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

public class LoadBalancerJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            LoadBalancerContext.Stage.values(),
            "Enables or disables service instance in LB.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        LoadBalancerContext loadBalancerContext;
        try {
            loadBalancerContext = new LoadBalancerContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing LoadBalancerContext", e);
        }

        // Force into cancel/error stage with isDone check
        loadBalancerContext.isDone();
        final LoadBalancerContext.LoadBalancerAPI s = loadBalancerContext.getCurrentStage();
        try {
            if (loadBalancerContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + PaasContext.getIntProperty("job.maxStages", 30) + ") exceeded. Runaway job terminated.");
            }
            s.process(loadBalancerContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "LoadBalancer unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = loadBalancerContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                loadBalancerContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "Load Balancer unexpection exception");
            if (s != LoadBalancerContext.Stage.ERROR) {
                loadBalancerContext.setCurrentStage(LoadBalancerContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
