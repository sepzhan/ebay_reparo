package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.action.ActionContext;
import com.ebay.cloud.reparo.jobs.JobsCronManager;

import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;

import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

import com.ebay.cloud.reparo.util.LOG;

public class HeatMapAlertsHandleSharkJob extends CronJob implements SchedulerJob {

	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				PaasContext.getProperty("job.HeatMapAlertsHandleShark.describe"));
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_HEATMAPALERTHANDLESHARK)) {
			return;
		}
		LOG.INFO(this, "heatmap - alerts handler shark start");
		ActionContext actionContext = ActionContext.getInstance();
		actionContext.doAction();
		LOG.INFO(this, "heatmap - alerts handler shark done");
		
	}

}
