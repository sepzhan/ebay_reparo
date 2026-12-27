package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class DiscoverySharkJob extends CronJob implements SchedulerJob {
    private static IndexManager indexManager = IndexManager.getInstance();
    private static SchedulerManager scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "DiscoveryShark";
    
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager schedulerManager) {
    	scheduler = schedulerManager;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            "Query the user agent of every Stratus Server and VM and retrieve the OS running on the system.  Should the agent not respond, ping the server to determine if it is up." +
            (PaasContext.getBooleanProperty("diagnostics.pingfailed.autorun.enable", false) ?
                "Servers down for " + 
                PaasContext.getProperty("diagnostics.pingfailed.minDays") +
                " will be moved to maintenance for bootstrap diagnostics." :
                "Down servers are not auto-moved to maintenance at this time") +
                ". " + PaasContext.getProperty("job.DiscoveryShark.describe"));
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_DISCOVERYSHARK)) {
            return;
        }

        long lastrunTime = 0;
        final JSONObject jsonResult = cronContext.getJsonResult();
        if (jsonResult.containsKey(JobConstants.START_TIME)) {
            lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
        }

        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        Task task = indexManager.getTask(IndexManager.DISCOVERY_INDEX);
        if (task != null && !task.isRunning()) {
            task.execute((Runnable)task, false);
        } else if (task == null) {
            LOG.INFO(this, "Discovery index task not found.");
        } else {
            LOG.INFO(this, "Discovery index task already running.");
        }

        cronContext.setResult(jsonResult);
        LOG.INFO(this, "DiscoverySharkJob fired, index build fired");
	}
}
