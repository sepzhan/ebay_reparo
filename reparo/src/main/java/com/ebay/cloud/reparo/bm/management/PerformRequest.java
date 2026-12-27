package com.ebay.cloud.reparo.bm.management;

import java.util.Map;

public interface PerformRequest {
	
	public void setAttribute(String key,Object value);
	
	public Object getKey(String key);
	
	public String getStringValue(String key);
	
	public  PerformResponse perform(PerformResponse response);
	
	public  PerformResponse perform();
	
	public  PerformResponse perform(int tryTimes, int sleepSec);
	
	public String getTarget();
	
	public String getAssetId();
	
	public String getDesc();
	
	public Map<String, Object> getAttributes();
	
	
}
