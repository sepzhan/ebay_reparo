package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;

/**
 * this class is used for caching both metric and alerts,
 * @author lege
 *
 */
public interface OpertionalCache {
	
	/**
	 * add metric into cache
	 * @param assetid
	 * @param metric
	 */
	public void cache(String assetid,Entity metric);
	
	/**
	 * batch add metrics into cache
	 * @param metrics
	 */
	
	public void batchCache(List<Entity> metrics);
	
	
	
	public List<Entity> getAllFromCache();
	
	public Entity getAssetCache(String assetid);
	
	public List<Entity> getListAssetCache(List<String> assetids);
	
	
	public void cleanupCache();
	
	
}
