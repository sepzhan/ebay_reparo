package com.ebay.cloud.reparo.heatmap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.heatmap.base.Cache;
import com.ebay.cloud.reparo.heatmap.base.Metric;
import com.ebay.cloud.reparo.heatmap.disk.DISK;
import com.ebay.cloud.reparo.heatmap.lom.LOM;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.StorageManager;


public enum MetricType implements Metric {
	POWER_METRIC("power"){
		private static final String INFO = "Using IPMI to collect power usage data.";
		@Override
		public List<String> getItems() {
			return new ArrayList(
					Arrays.asList(new String[]{
							SENSOR.PWR.getName()
					})
			);
		}

		@Override
		public Cache getCache() {
			return new InMemoryMapCache(CacheManager.CACHE_HEATMAP_METRICS);
		}

		@Override
		public List<String> getFaultyTypes(){
			return new ArrayList();
		}

		@Override
		public String getInfo() {
			return INFO;
		}

		@Override
		public boolean enabled() {
			return false;
		}

	},



	SENSOR_METRIC("sensor"){
		private static final String INFO = "Using IPMI to collect sensor status of different types,such as PSU,Volt,Temp,etc.Report sensor alerts if sensor status become abnormal.\n"
				+ "Generate Faulty sensor events if found sensor alerts matched with certain patterns, see <a href='https://wiki.vip.corp.ebay.com/display/CIE/Sensor+Alerts+Calibration'>Sensor Calibration</a>";
		@Override
		public List<String> getItems() {
			return SENSOR.getItemList();
		}

		@Override
		public Cache getCache() {
			return new InMemoryMapCache(CacheManager.CACHE_HEATMAP_METRICS);
		}
		
		@Override
		public List<String> getFaultyTypes(){
			return SENSOR.getFaultyTypes();
		}

		@Override
		public String getInfo() {
			return INFO;
		}

		@Override
		public boolean enabled() {
			return true;
		}
	},
	
	LOM_METRIC("lom"){

		private static final String INFO = "Frequency lom status  collection and generate faulty alerts if found lom is <b>not pingable/not loginable/not exist/not matched</b> with asset's mac address.";
		@Override
		public List<String> getItems() {
			return LOM.getItems();
		}

		@Override
		public Cache getCache() {
			return new InMemoryCache(CacheManager.CACHE_HEATMAP_LOM_METRICS);
		}
		
		@Override
		public List<String> getFaultyTypes(){
			return LOM.getFaultyTypes();
		}

		@Override
		public String getInfo() {
			return INFO;
		}

		@Override
		public boolean enabled() {
			return true;
		}
		
	},
	
	DISK_METRIC("disk"){
		
        private static final String INFO = "check disk health from both  raid  and smart perspective and alert if disk issue detected.";
        
		@Override
		public List<String> getItems() {
			return DISK.getItems();
		}

		@Override
		public Cache getCache() {
			return new InMemoryCache(CacheManager.CACHE_HEATMAP_DISK_METRICS);
		}

		@Override
		public List<String> getFaultyTypes() {
			return DISK.getFaultyTypes();
		}

		@Override
		public String getInfo() {
			return (INFO);
		}

		@Override
		public boolean enabled() {
			return true;
		}
		
	},
	SEL_METRIC("sel"){

		private static final String INFO = "sel data collection";
		
		@Override
		public List<String> getItems() {
			
			return Arrays.asList("sel");
		}

		@Override
		public Cache getCache() {
			return new InMemoryMapCache(CacheManager.CACHE_HEATMAP_METRICS);
		}

		@Override
		public List<String> getFaultyTypes() {
			// TODO Auto-generated method stub
			return null;
		}

		@Override
		public String getInfo() {
			return INFO;
		}

		@Override
		public boolean enabled() {
			return true;
		}
	};
	
	private String type;
	private MetricType(String type){
		this.type = type;
	}
	
	public String getType(){
		return this.type;
	}
	
	public static MetricType parseMetric(String type){
		try {
			for(MetricType metricType : MetricType.values()){
				if(StringUtils.equalsIgnoreCase(type, metricType.getType())){
					return metricType;
				}
			}
		} catch (Exception e) {
			//ignore
		}
		return null;
	}
	
	
}


 
