package com.ebay.cloud.reparo.heatmap.disk.pipeline;

import com.ebay.cloud.reparo.heatmap.pipeline.BaseAlertHandlerPipeline;

public class DiskAlertPipeline extends BaseAlertHandlerPipeline{

	private static final String INFO = "disk alert pipeline to persist disk alert as faulty alert directly";
	
	@Override
	public String getInfo() {
		return INFO;
	}

}
