package com.ebay.cloud.reparo.heatmap.disk;

import java.util.List;

import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.MetricManager;

public class DiskMetricManager extends MetricManager {

	private MetricType type = MetricType.DISK_METRIC;
	
	private static final String INFO = "Disk metrics collection which includes raid controller and smart health status.If disk issue detected from either , a disk alert should be raised up";
	
	@Override
	public String getType() {
		return type.getType();
	}

	@Override
	public List<String> getItems() {
		
		return type.getItems();
	}

	@Override
	public String getInfo() {
		return (INFO);
	}

}
