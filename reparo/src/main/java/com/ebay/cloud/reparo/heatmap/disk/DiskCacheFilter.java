package com.ebay.cloud.reparo.heatmap.disk;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.mongo.data.DiskMetric;
import com.ebay.cloud.reparo.db.mongo.data.DiskMetricDAO;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Cache;
import com.ebay.cloud.reparo.heatmap.base.CacheWrapper;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class DiskCacheFilter extends CacheWrapper {

	private DiskMetricDAO diskMetricDAO = DiskMetricDAO.instance();
	
	private MetricType type = MetricType.DISK_METRIC;
	
	public DiskCacheFilter(MetricType type,Cache cache) {
		super(cache);
		this.type = type;
		
	}
	
	@Override
	public List<Entity> getAllFromCache() {
		List<Entity> cachedEntities = super.getAllFromCache();
		LOG.INFO(this, String.format("loaded %s disk metrics from in-memory cache", cachedEntities.size()));
		List<DiskMetric> mongoDiskMetricsList = diskMetricDAO.queryLatestAssetDiskMetrics();
		JsonParser parser = new JsonParser();
		List<Entity> mongoEntities = new ArrayList<>();
		if(null != mongoDiskMetricsList && !mongoDiskMetricsList.isEmpty()){
			LOG.INFO(this, String.format("loaded %s disk metrics from mongo db", mongoDiskMetricsList.size()));
			for(DiskMetric dMetric : mongoDiskMetricsList){
				String assetid = dMetric.getAssetid();
				String payload = dMetric.getPayload();
				Entity metric = new Entity("heatmap", "disk", assetid);
				Entity currentMetricEntity = new Entity("heatmap", "disk", assetid);
				try {
					JsonObject jsonResult = parser.parse(payload).getAsJsonObject().get("disk_check_result").getAsJsonObject();
					Boolean diskError = jsonResult.get("disk_error").getAsBoolean();
					DiskAlert raidAlert = new DiskAlert(assetid, DISK.RAID.getErrorType());
					DiskAlert smartAlert = new DiskAlert(assetid, DISK.SMART.getErrorType());
					if(diskError){
						String errorDetail = parser.parse(payload).getAsJsonObject().get("disk_error_detail").getAsString();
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
					currentMetricEntity.set(type.getType(), payload);
					metric.addChild(MetricConstants.METRICS_CURRENT, currentMetricEntity);
					mongoEntities.add(metric);
				} catch (Exception e) {
					LOG.ERROR(this, e,"error cache and generate disk alerts for asset "+assetid);
				}
			}
		}
		if(!mongoEntities.isEmpty()){
			cachedEntities.addAll(mongoEntities);
		}

		return cachedEntities;
	}

}
