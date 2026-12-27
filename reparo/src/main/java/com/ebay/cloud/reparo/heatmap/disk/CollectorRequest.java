package com.ebay.cloud.reparo.heatmap.disk;

public interface CollectorRequest {

	public String getTarget();
	
	public void performCheck();
	
	public String getCheckResult();
	
	
	
}
