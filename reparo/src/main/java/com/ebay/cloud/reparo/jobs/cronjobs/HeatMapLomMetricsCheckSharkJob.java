package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import com.ebay.cloud.reparo.api.data.Entity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.lom.LomMetricManager;
import com.ebay.cloud.reparo.heatmap.lom.pipeline.LomAlertPipeline;
import com.ebay.cloud.reparo.heatmap.lom.pipeline.LomEventHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.lom.LomCache;
import com.ebay.cloud.reparo.heatmap.lom.LomCollector;
import com.ebay.cloud.reparo.jobs.JobsCronManager;

import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;

import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

import com.ebay.cloud.reparo.util.LOG;

public class HeatMapLomMetricsCheckSharkJob extends CronJob implements SchedulerJob {

	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
				PaasContext.getProperty("job.HeatMapLomMetricsCheckShark.describe"));
	}

	@Override
	public void execute(final ExecutionContext ctx) throws JobException {
		CronContext cronContext;
		try {
			cronContext = new CronContext(ctx, s_scheduler);
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_HEATMAPLOMMETRICSSHARK)) {
			return;
		}
		Date start = new Date();
		LOG.INFO(this, "heatmap - lom metric check job fired");
		IMetricManager lomMetricManager = new LomMetricManager();
		Collector lomCollector = new LomCollector();
		lomMetricManager.setCollector(lomCollector);
		BaseOperationalCache lomCache = new LomCache();
		lomCollector.setCache(lomCache);
		lomMetricManager.setStorage(new MetricsStorage(MetricType.LOM_METRIC));
		AlertHandlerPipeline pipeline = new LomAlertPipeline();
		pipeline.addAlertHandler(new LomEventHandler());
		lomMetricManager.setAlertHandlerPipeline(pipeline);
		lomMetricManager.loadMetrics();
		Date end = new Date();
		LOG.INFO(this, "heatmap - lom metric check job done in "+((end.getTime()-start.getTime())/1000/3600)+" hours");
	}

}
