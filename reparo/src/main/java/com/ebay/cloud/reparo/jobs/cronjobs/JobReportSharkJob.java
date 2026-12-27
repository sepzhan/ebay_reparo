package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobNotify;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
/**
 * Job Report:  Send a daily email to PAAS team with the list of decommission jobs both
 * failed and succeeded
 */
public class JobReportSharkJob extends CronJob implements SchedulerJob {
    private static JobsManager s_jobsManager = JobsManager.getInstance();
    private static SchedulerManager scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "JobReportShark";
    
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager schedulerManager) {
    	scheduler = schedulerManager;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Build a nightly job report with identifying the activity of dependent systems. Email notification sent to: " +
            PaasContext.getProperty("job.JobReportShark.email") + ". " +
            PaasContext.getProperty("job.JobReportShark.describe"));
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_REPORT)) {
            return;
        }

        long lastrunTime = 0;
        final JSONObject jsonResult = cronContext.getJsonResult();
        if (jsonResult.containsKey(JobConstants.START_TIME)) {
            lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
        }

        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);
        try {
        	JobNotify.notifyMetricsAndJobs();
        } catch(Exception e) {
            LOG.ERROR(this, e, "JobReportShark failed");
            jsonResult.put("error", "JobReportShark failed. Cause:" + e.getMessage());
        }
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "JobReportShark fired");
	}
}
