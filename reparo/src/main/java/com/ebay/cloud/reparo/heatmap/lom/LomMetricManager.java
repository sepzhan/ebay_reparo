package com.ebay.cloud.reparo.heatmap.lom;

import java.util.List;

import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.MetricManager;

public class LomMetricManager extends MetricManager {

	private MetricType type = MetricType.LOM_METRIC;
	
	private static final String INFO = "lom metrics collection and alert generation.A healthy Lom should be pingable,loginable and also tied with current asset's bmc mac address,so if violate one of those rules,there should be an alert of lom health.";
	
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
