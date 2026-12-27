package com.ebay.cloud.reparo.heatmap.lom.pipeline;

import com.ebay.cloud.reparo.heatmap.pipeline.BaseAlertHandlerPipeline;

public class LomAlertPipeline extends BaseAlertHandlerPipeline{

	private static final String INFO = "lom alert pipeline to persist lom alert directly";
	
	@Override
	public String getInfo() {
		return (INFO);
	}

}
