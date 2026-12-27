package com.ebay.cloud.reparo.heatmap.sensor.pipeline;


import com.ebay.cloud.reparo.heatmap.pipeline.BaseAlertHandlerPipeline;

public class SensorAlertPipeline extends BaseAlertHandlerPipeline {

   
	private static final String INFO = "sensor alert pipeline to do sesor alert calibration.Disgrace false alert if any";
	
	@Override
	public String getInfo() {
		return INFO;
	}

}
