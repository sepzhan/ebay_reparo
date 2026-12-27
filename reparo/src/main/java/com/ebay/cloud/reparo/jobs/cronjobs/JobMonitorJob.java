package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobNotify;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

/**
 * Job Monitor:  Send an email alert if the lastn jobs (5) failed or if any service had
 * more than 3 jobs fail in a row.
 */
public class JobMonitorJob extends CronJob implements SchedulerJob {
    private static JobsManager s_jobsManager = JobsManager.getInstance();
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
        
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Report on all jobs that fail " + 
            PaasContext.getProperty("job.JobMonitor.lastnFailures") + 
            " times consecutively in a period of " +
            PaasContext.getProperty("job.JobMonitor.maxSec") + 
            " seconds.  Notifications are sent to: " +
            PaasContext.getProperty("job.JobMonitor.email") +
            ". " + PaasContext.getProperty("job.JobMonitor.describe"));
    }

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {

        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_MONITOR)) {
            return;
        }

        final JSONObject jsonResult = cronContext.getJsonResult();

        try {

            int jobsCount = JobNotify.notifyConsecutiveJobFailures();

            jsonResult.put("failedJobs", jobsCount);
            if (jobsCount > 0) {
                jsonResult.put("lastAlertTime", DateUtil.now());
            }

        } catch(Exception e) {
            LOG.ERROR(this, e, "JobMonitorJob failed");
            jsonResult.put("error", "JobMonitorJob failed. Cause:" + e.getMessage());
        }
    }
}
