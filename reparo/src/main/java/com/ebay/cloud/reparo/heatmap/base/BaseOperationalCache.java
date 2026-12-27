package com.ebay.cloud.reparo.heatmap.base;

import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.InMemoryMapCache;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.disk.DiskCacheFilter;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCacheFilter;
import com.ebay.cloud.reparo.util.LOG;

public abstract class BaseOperationalCache  implements  Metric, OpertionalCache{
	
	private final Cache cache;
	private MetricType type;
	
	public BaseOperationalCache(MetricType type){
		this.type = type;
		cache = type.getCache();
	}
	
	/**
	 * sub class to  manipulate metrics before put it into cache
	 * @param metric
	 * @return
	 */
	public abstract Entity internalCache(Entity metric);
	
	
	/**
	 * sub class to manipulate metric list before put it into cache
	 * @param metricsList
	 * @return
	 */
	public abstract List<Entity> internalBatchCache(List<Entity> metricsList);
	
	@Override
	public void cache(String assetid,Entity metric){
		if(null != cache){
			Entity cachableEntity = internalCache(metric);
			if(null != cachableEntity){
				LOG.DEBUG(this, "cached entity \n "+cachableEntity.expand());
				cache.cache(assetid, cachableEntity);
			}
		}
	}
	
	@Override
	public void batchCache(List<Entity> metricsList) {
		List<Entity> cacheableList = internalBatchCache(metricsList);
		if(null != cache){
			cache.batchCache(cacheableList);
			LOG.INFO(this, "batch added metrics "+metricsList.size());
		}
		
	}
	
	@Override
	public List<Entity> getAllFromCache() {
		Cache cacheWrapper = cache;
		if(type.equals(MetricType.DISK_METRIC)){
			cacheWrapper = new DiskCacheFilter(type,cache);
		}
		if(null != cacheWrapper){
			return cacheWrapper.getAllFromCache();
		}
		return new ArrayList<>();
		
	}
	
	@Override
	public Entity getAssetCache(String assetid){
		if(null != cache){
			return cache.getFromCache(assetid);
		}
		return null;
		
	}
	
	
	/***
	 * for sensor ,if list from in memory cache is less than threshold 70% ,than load from db
	 */
	@Override
	public List<Entity> getListAssetCache(List<String> assetids) {
		Cache cacheWrapper = cache;
		if(type.equals(MetricType.SENSOR_METRIC)){
			cacheWrapper = new SensorCacheFilter(type, cache);
		}
		return cacheWrapper.getListFromCache(assetids);
	}
	
	
	
	@Override
	public String getType() {
		return type.getType();
	}

	@Override
	public List<String> getItems() {
		return type.getItems();
	}

	@Override
	public Cache getCache() {
		return cache;
	}
	
	@Override
	public List<String> getFaultyTypes() {
		return type.getFaultyTypes();
	}
	
	@Override
	public void cleanupCache() {
		if(cache instanceof InMemoryMapCache){
			cache.cleanup();
		}
	}
}
