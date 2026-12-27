package com.ebay.cloud.reparo.heatmap.disk;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;


public class DiskMetricCache extends BaseOperationalCache{

	private static final String INFO = "disk metrics cache used to generate disk alerts";
	
	private JsonParser parser = new JsonParser();
	
	public DiskMetricCache() {
		super(MetricType.DISK_METRIC);
	}

	@Override
	public String getInfo() {
		return (INFO);
	}

	@Override
	public boolean enabled() {
		return true;
	}

	@Override
	public Entity internalCache(Entity metric) {
		return generateDiskAlert(metric);
	}

	@Override
	public List<Entity> internalBatchCache(List<Entity> metricsList) {
		for(Entity entity : metricsList){
			generateDiskAlert(entity);
		}
		return metricsList;
	}

	private Entity generateDiskAlert(Entity metric){
		String assetid = metric.getName();
		Entity currentMetricEntity = new Entity("heatmap", "disk", assetid);
		String diskMetric = metric.get(MetricConstants.METRIC_DISK);
		try {
			JsonObject jsonResult = parser.parse(diskMetric).getAsJsonObject().get("disk_check_result").getAsJsonObject();
			Boolean diskError = jsonResult.get("disk_error").getAsBoolean();
			DiskAlert raidAlert = new DiskAlert(assetid, DISK.RAID.getErrorType());
			DiskAlert smartAlert = new DiskAlert(assetid, DISK.SMART.getErrorType());
			if(diskError){
				String errorDetail = parser.parse(diskMetric).getAsJsonObject().get("disk_error_detail").getAsString();
				errorDetail = errorDetail.trim();
				
				//handle script check result for hadoop and c3 respectively, if same script deployed, need to refine the code here.
				String splitMark = "";
				if(StringUtils.containsIgnoreCase(errorDetail, "&")){
					splitMark = "&";
					errorDetail = errorDetail.substring(0, errorDetail.lastIndexOf("&"));
				}else{
					splitMark = ",";
					errorDetail = errorDetail.substring(0, errorDetail.lastIndexOf(","));
				}
				String[] errorArray = errorDetail.split(splitMark);
				int smartErrorCount = 0;
				int errorCount = 0;
				for(String error : errorArray){
					if(StringUtils.isBlank(error)) continue;
					errorCount ++;
					if(StringUtils.containsIgnoreCase(error, "smart")){
						smartErrorCount ++;
					}
				}
				if(smartErrorCount == 0){
					//only found raid error in error message
					raidAlert.setAlertStatus("true");
				}else if (smartErrorCount  == errorCount){
					//only found smart error in error message
					smartAlert.setAlertStatus("true");
				}else{
					//found both raid and smart error in error message
					raidAlert.setAlertStatus("true");
					smartAlert.setAlertStatus("true");
				}
			}			
			metric.set(raidAlert.alertName(), String.valueOf(raidAlert.isAlert()));
			metric.set(smartAlert.alertName(), String.valueOf(smartAlert.isAlert()));
			currentMetricEntity.set(getType(), diskMetric);
			metric.addChild(MetricConstants.METRICS_CURRENT, currentMetricEntity);
			
		} catch (Exception e) {
			LOG.ERROR(this, e,"error cache and generate disk alerts for asset "+assetid);
		}
		return metric;
	
	}
}
