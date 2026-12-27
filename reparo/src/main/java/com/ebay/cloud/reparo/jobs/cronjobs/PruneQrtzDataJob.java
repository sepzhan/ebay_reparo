package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

import java.util.Date;

/**
 * Delete the jobs and associated triggers data that are older than the given
 * number of days.
 */
public class PruneQrtzDataJob extends CronJob implements SchedulerJob {

    private static JobsManager s_jobsManager = JobsManager.getInstance();
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "PruneQrtzData";

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Prune the Quartz database of all jobs older than " +
            PaasContext.getProperty("job.prune.maxDays") +
            " days old. " +
            PaasContext.getProperty("job.PruneQrtzData.describe"));
    }
    
    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_PRUNE_QRTZ_DATA)) {
            return;
        }

        final JSONObject jsonResult = cronContext.getJsonResult();
        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        int deleted = 0;
        try {
            LOG.INFO(this, "PruneQrtzDataJob started :" + new Date());

            deleted = s_jobsManager.pruneJobs();
        } catch (Exception e) {
            LOG.ERROR(this, e, "PruneQrtzDataJob failed");
            jsonResult.put("error", "PruneQrtzDataJob failed. Cause:" + e.getMessage());
        }
        jsonResult.put("numOfJobsDeleted", deleted);
        cronContext.setResult(jsonResult);
	}
}
