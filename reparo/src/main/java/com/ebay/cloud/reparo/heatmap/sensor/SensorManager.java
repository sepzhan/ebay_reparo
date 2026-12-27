package com.ebay.cloud.reparo.heatmap.sensor;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.MetricManager;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

public class SensorManager extends MetricManager{
	
	private static long lastLoadTime = 0;
	private static Map<String, List<Alert>> cachedAlerts = new HashMap<>();
	
	private static final String SENSOR_INFO_DESC = "load sensor metrics through IPMI and make alerts based on status change of those data";
	
	private MetricType type = MetricType.SENSOR_METRIC;
	
	
	@Override
	public String getType() {
		return  type.getType();
	}
	
	@Override
	public List<String> getItems() {
		return type.getItems();
	}

	@Override
	public String getInfo() {
		
		return (SENSOR_INFO_DESC);
	}
	
	/**
	 * keep cached alerts within 1hr
	 */
	@Override
	public Map<String,List<Alert>> getAllAlerts() {
		if(lastLoadTime == 0 || cachedAlerts.isEmpty() || System.currentTimeMillis()/1000 - lastLoadTime >= CACHED_ALERTS_TIMEOUT){
			lastLoadTime = System.currentTimeMillis()/1000;
			LOG.INFO(this, "reload all alerts at "+ DateUtil.format(new Date()));
			cachedAlerts = super.getAllAlerts();
		}
		return cachedAlerts;
	}
	
	

}
