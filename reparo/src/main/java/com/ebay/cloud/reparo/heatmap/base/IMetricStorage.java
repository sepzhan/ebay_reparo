package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.payload.StorageManager;

public interface IMetricStorage extends IAlertManger {

	/**
	 * sync from in memory cache to db
	 */
	public void syncCache();
	
	public void appendCache();
	
	public  void syncAssetCache(String assetid,Entity metric);
	
	public void syncAssestsCache(List<Entity> metrics);
	
	public Entity getAssetCacheMetric(String assetid);
	
	/**
	 * get metrcs only for an assets list
	 * @param assets
	 * @return
	 */
	public Map<String, Entity> getListAssetCacheMetric(List<String> assets);
	
	/**
	 * get metric entities only
	 * @return
	 */
	public List<Entity> getAllCacheMetric();
	
	
	public StorageManager getStorageManager();
}
