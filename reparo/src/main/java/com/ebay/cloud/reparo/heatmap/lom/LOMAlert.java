package com.ebay.cloud.reparo.heatmap.lom;

import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Alert;

public class LOMAlert extends Alert{

	public LOMAlert(String target, String item) {
		super(target, MetricType.LOM_METRIC.getType(), item);
	}
	
	

}
