package com.ebay.cloud.reparo.heatmap.sensor.pipeline;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerChain;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;

public class TestAlertHandler implements AlertHandler {

	@Override
	public void invoke(EventAlert alert, AlertHandlerChain chain, boolean update) throws Exception {
		System.out.println("test alert handler");
		chain.invoke(alert, update);
	}

	@Override
	public String getInfo() {
		// TODO Auto-generated method stub
		return null;
	}

}
