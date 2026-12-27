package com.ebay.cloud.reparo.jobs.cronjobs;

import com.ebay.cloud.reparo.api.data.Entity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.sensor.DistributionSensorCollector;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.sensor.SensorManager;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.ChassisLevelCheckHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertActionHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertAnalyzeHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertPipeline;
import com.ebay.cloud.reparo.jobs.JobsCronManager;

import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;

import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

import com.ebay.cloud.reparo.util.LOG;

import java.util.Date;

public class HeatMapSensorMetricsCheckSharkJob extends CronJob implements SchedulerJob {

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

		if (!isValid(ctx, cronContext, JobsCronManager.JOB_HEATMAPSENSORMETRICSSHARK)) {
			return;
		}
		Date start = new Date();
		LOG.INFO(this, "heatmap - sensor metric check job fired");
		IMetricManager sensorMetricManager = new SensorManager();
		DistributionSensorCollector sensorCollector = new DistributionSensorCollector(MetricType.SENSOR_METRIC, null);
		sensorMetricManager.setCollector(sensorCollector);
		sensorMetricManager.loadMetrics();
		Date end = new Date();
		LOG.INFO(this, "heatmap - sensor metric check job done in "+((end.getTime()-start.getTime())/1000/3600)+" hours");
	}

}
