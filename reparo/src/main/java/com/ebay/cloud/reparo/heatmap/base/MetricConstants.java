package com.ebay.cloud.reparo.heatmap.base;

import com.ebay.cloud.reparo.config.PaasContext;

public interface MetricConstants {

	public static String HEATMAP_METRICS_SERVICE = "heatMap_Metrics_Service";
	public static final String METRICS_CURRENT = "current";
	public static final String METRICS_PREVIOUS = "previous";
	public static final String METRICS_NEED_ALERT = ".needalert";
	
	public static final String RETRIEVED_FLAG = "_retrieved";
	public static final String COMPONENT_TOTAL_METRICS = "_totalmetrics";

	public static final Integer GROUP_COUNT = PaasContext.getIntProperty("heatmap.groups", 100);
	public static final Integer POWER_GROUP_COUNT = PaasContext.getIntProperty("heatmap.power.groups",20);
	public static final Boolean BY_PASS_SPC = PaasContext.getBooleanProperty("heatmap.check.bypassspc",true);
	public static final Integer SENSOR_GROUP_COUNT = PaasContext.getIntProperty("heatmap.sensor.groups", 100);
	
	public static final String GROUP_PREFIX = "parallel_group_";
	
	public static final int CACHED_ALERTS_TIMEOUT = PaasContext.getIntProperty("cached.alters.timeout", 3600);
	
	public static final String FAULTY_ITEMS = "faulty_items";
	
	//define for sensor metrics when found its error value
	public static final String METRICS_ERROR = "er";
	
	public static Integer CMS_BATCHQUERY_TIMEOUT = 30000;
	
	public static final String METRIC_DISK = "disk_check_result";
	
	public static final String FINISHED_KEY = "finished_key";
	
	public static final Integer DISTRIBUTION_TIME_OUT = 3600;
}
