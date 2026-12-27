package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.sel.DistributionSELCollector;
import com.ebay.cloud.reparo.heatmap.sel.SelManager;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

public class HeatMapSelMetricsCheckSharkJob extends CronJob implements SchedulerJob {

	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();

	// Used with unit tests only!
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				PaasContext.getProperty("job.HeatMapSensorMetricsCheckShark.describe"));
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_HEATMAPSELMETRICSSHARK)) {
			return;
		}
		Date start = new Date();
		LOG.INFO(this, "heatmap - sel metric check job fired");
		IMetricManager selMetricManager = new SelManager();
		DistributionSELCollector sensorCollector = new DistributionSELCollector();
		selMetricManager.setCollector(sensorCollector);
		selMetricManager.loadMetrics();
		Date end = new Date();
		LOG.INFO(this, "heatmap - sel metric check job done in "+((end.getTime()-start.getTime())/1000/3600)+" hours");
		
	}

}
