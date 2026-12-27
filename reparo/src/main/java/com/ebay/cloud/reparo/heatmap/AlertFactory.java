package com.ebay.cloud.reparo.heatmap;

import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.disk.DiskAlert;
import com.ebay.cloud.reparo.heatmap.lom.LOMAlert;
import com.ebay.cloud.reparo.heatmap.sensor.SensorAlert;

public class AlertFactory {

	public static Alert makeAlert(String type, String item, String target) {
		MetricType metricType = MetricType.parseMetric(type);
		switch (metricType) {
		case SENSOR_METRIC:
			return new SensorAlert(target, item);
		case LOM_METRIC:
			return new LOMAlert(target, item);
		case DISK_METRIC:
			return new DiskAlert(target, item);
		default:
			return new SensorAlert(target, item);
		}
	}
}
