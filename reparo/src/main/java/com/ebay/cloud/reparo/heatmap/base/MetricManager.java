package com.ebay.cloud.reparo.heatmap.base;

import java.util.Arrays;

import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.pipeline.IMetricManagerContained;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;

public abstract class MetricManager implements IMetricManager{
	
	/**
	 * used to collect metric data
	 */
	private Collector collector;
	
	/***
	 * used to persist metrics data
	 */
	private IMetricStorage storage;
	
	/**
	 * used to do metrics calibration
	 */
	private AlertHandlerPipeline handlerPipeline;
	
	
	
	@Override
	public void setAlertHandlerPipeline(AlertHandlerPipeline pipeline) {
		this.handlerPipeline = pipeline;
		if(this.handlerPipeline instanceof IMetricManagerContained){
			((IMetricManagerContained)this.handlerPipeline).setMetricManager(this);
		}
	}
	
	@Override
	public AlertHandlerPipeline getAlertHandlerPipeline(){
		return this.handlerPipeline;
	}
	
	@Override
	public Collector getCollector(){
		return this.collector;
	}
	
	@Override
	public void setCollector(Collector collector){
		this.collector = collector;
		if(this.collector instanceof IMetricManagerContained){
			((IMetricManagerContained)this.collector).setMetricManager(this);
		}
	}
	
	@Override
	public void loadMetrics() {
		if(null != collector){
			collector.setModal(true);
			collector.load();
		}
		
	}
	
	@Override
	public void appendMetrics() {
		if(null != collector && collector instanceof SensorCollector){			
			collector.setModal(true);
			((SensorCollector)collector).appendComponentMetrics();
		}
		
	}
	
	@Override
	public void loadMetricForAsset(List<String> assetids) {
		if(null != collector){
			collector.setModal(false);
			collector.setCollectorTargets(assetids);
			collector.load();
		}
	}
	
	@Override
	public Entity getMetric(String assetid){
		if(null != storage){
			return storage.getAssetCacheMetric(assetid);
		}
		
		return null;
	}
	
	@Override
	public List<Entity> getAllMetric() {
		if(null != storage){
			return storage.getAllCacheMetric();
		}
		return null;
	}
	
	@Override
	public List<Alert> reloadAssetAlerts(String assetid) {
		loadMetricForAsset(Arrays.asList(assetid));
		return getAssetAlerts(assetid);
	}
	
	@Override
	public Map<String,List<Alert>> getAllAlerts() {
		if(null != storage){
			return storage.getAllAlerts();
		}
		return null;
	}

	@Override
	public List<Alert> getAssetAlerts(String assetid) {
		if(null != storage){
			return storage.getAssetAlerts(assetid);
		}
		return null;
	}
	
	@Override
	public List<Alert> getAssetAlarmAlerts(String assetid){
		if(null != storage){
			return storage.getAssetAlarmAlerts(assetid);
		}
		return null;
	}
	
	@Override
	public Map<String, List<Alert>> getAllAlarmAlerts() {   
		if(null != storage){
			return storage.getAllAlarmAlerts();
		}
	   return null;
	}
	
	@Override
	public void setStorage(IMetricStorage storage) {
		this.storage = storage;
		if(this.storage instanceof IMetricManagerContained){
			((IMetricManagerContained)this.storage).setMetricManager(this);
		}
	}

	@Override
	public IMetricStorage getStorage() {
		
		return this.storage;
	}
	
	@Override
	public void cleanup() {
		//do some cleanup
		if(null != collector){
			collector.getMetricCache().cleanupCache();
		}
	}
}
