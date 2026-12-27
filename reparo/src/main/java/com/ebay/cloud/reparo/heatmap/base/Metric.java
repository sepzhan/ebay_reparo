package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;


public interface Metric {

	public String getType();
	
	public List<String> getItems();
	
	public Cache getCache();
	
	public List<String> getFaultyTypes();
	
	public String getInfo();
	
	public boolean enabled();
	
}
