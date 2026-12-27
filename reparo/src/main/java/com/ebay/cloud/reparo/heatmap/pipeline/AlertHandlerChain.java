package com.ebay.cloud.reparo.heatmap.pipeline;

public interface AlertHandlerChain {
	
	public void invoke(EventAlert alert, boolean update) throws Exception;
	
}
