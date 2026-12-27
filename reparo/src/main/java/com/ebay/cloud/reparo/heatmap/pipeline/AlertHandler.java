package com.ebay.cloud.reparo.heatmap.pipeline;


public interface AlertHandler {
	
	public void invoke(EventAlert alert,AlertHandlerChain chain, boolean update) throws Exception;
	
	public String getInfo();
	
	
}
