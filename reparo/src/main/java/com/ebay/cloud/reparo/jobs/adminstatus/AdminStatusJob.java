package com.ebay.cloud.reparo.jobs.adminstatus;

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

/**
 * Orchestration engine callback module.
 */
public class AdminStatusJob implements SchedulerJob {

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_JOB,
            AdminStatusContext.Stage.values(),
            "Change the administrative status (adminstatus) of the target.");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        AdminStatusContext adminStatusContext;
        try {
            adminStatusContext = new AdminStatusContext(ctx, SchedulerManager.getInstance());
        } catch (final Exception e) {
            throw new JobException("Failure initializing AdminStatusContext", e);
        }

        // Force into cancel/error stage with isDone check
        adminStatusContext.isDone();
        final AdminStatusContext.AdminStatusAPI s = adminStatusContext.getCurrentStage();
        try {
            if (adminStatusContext.isLongRunning()) {
                throw new Exception("Reparo max stages (" + 
                    PaasContext.getIntProperty("job.maxStages", 30) +
                    ") exceeded. Runaway job terminated.");
            }
            s.process(adminStatusContext);
        } catch (final Exception e) {
            LOG.ERROR(this, e, "HealthStatus unexpected exception occurred");
            final JobStateData jobStateData = ctx.getJobStateData();

            try {
                final JSONObject jsonResult = adminStatusContext.getJsonResult();
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                adminStatusContext.setResult(jsonResult);
            } catch (Exception jex) {
                LOG.ERROR(this, jex, "Failure setting reason (internal error)");
            }
            jobStateData.changeJobData(JobStatusEnum.ERROR, e,
                "HealthStatus unexpection exception");
            if (s != AdminStatusContext.Stage.ERROR) {
                adminStatusContext.setCurrentStage(AdminStatusContext.Stage.ERROR);
            } else {
                ctx.setError();
            }
        }
    }
}
