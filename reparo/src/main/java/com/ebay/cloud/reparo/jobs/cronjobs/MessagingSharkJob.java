package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Messaging:  Build the messaging index periodically.
 */
public class MessagingSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "MessagingShark";
    
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            PaasContext.getProperty("job.MessagingShark.describe"));
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_MESSAGINGSHARK)) {
            return;
        }

        long lastrunTime = 0;
        final JSONObject jsonResult = cronContext.getJsonResult();
        if (jsonResult.containsKey(JobConstants.START_TIME)) {
            lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
        }

        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        Task task = IndexManager.getInstance().getTask(IndexManager.MESSAGING_INDEX);
        if (task != null && !task.isRunning()) {
            task.execute((Runnable)task, false);
        } else if (task == null) {
            LOG.INFO(this, "Index task not found.");
        } else {
            LOG.INFO(this, "Index task already running.");
        }

        cronContext.setResult(jsonResult);
        LOG.INFO(this, "MessagingSharkJob fired, index build fired");
	}
}
