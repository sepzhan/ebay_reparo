package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.disk.DiskCollector;
import com.ebay.cloud.reparo.heatmap.disk.DiskMetricCache;
import com.ebay.cloud.reparo.heatmap.disk.DiskMetricManager;
import com.ebay.cloud.reparo.heatmap.disk.pipeline.DiskAlertPipeline;
import com.ebay.cloud.reparo.heatmap.disk.pipeline.DiskEventHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.jobs.JobsCronManager;

import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;

import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

import com.ebay.cloud.reparo.util.LOG;

public class HeatMapDiskMetricsCheckSharkJob extends CronJob implements SchedulerJob {

	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				PaasContext.getProperty("job.HeatMapDiskMetricsCheckShark.describe"));
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_HEATMAPDISKMETRICSSHARK)) {
			return;
		}
		LOG.INFO(this, "heatmap - disk metric check job fired");
		IMetricManager diskMetricManager = new DiskMetricManager();
		Collector diskCollector = new DiskCollector();
		diskMetricManager.setCollector(diskCollector);
		diskCollector.setCache(new DiskMetricCache());
		diskMetricManager.setStorage(new MetricsStorage(MetricType.DISK_METRIC));
		AlertHandlerPipeline pipeline = new DiskAlertPipeline();
		diskMetricManager.setAlertHandlerPipeline(pipeline);
		pipeline.addAlertHandler(new DiskEventHandler());
		diskMetricManager.loadMetrics();
		
	}

}
