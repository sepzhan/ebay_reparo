package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;


/***
 * different metric collect service , sensor/cronus/system/cms collection
 * @author lege
 *
 */
public interface IMetricManager extends IAlertManger{

	public String getType();
	
	public List<String> getItems();
	
	public String getInfo();
	
	public void loadMetrics();
	
	public void appendMetrics();
	
	public void loadMetricForAsset(List<String> assetids);
	
	public Entity getMetric(String assetid);
	
	public List<Entity> getAllMetric();
	
    public Collector getCollector();
	
	public void setCollector(Collector collector);
	
	public void setStorage(IMetricStorage storage);
	
	public IMetricStorage getStorage();
	
	public void setAlertHandlerPipeline(AlertHandlerPipeline pipeline);
		
	public AlertHandlerPipeline getAlertHandlerPipeline();
	
	public void cleanup();
	
}
