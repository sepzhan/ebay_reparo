package com.ebay.cloud.reparo.heatmap.pipeline;

import com.ebay.cloud.reparo.heatmap.base.IMetricManager;

public interface IMetricManagerContained {

	public IMetricManager getMetricManager();
	
	public void setMetricManager(IMetricManager metricsManager);
	
}
