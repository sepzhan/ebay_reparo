package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;

public interface Cache {

	/**
	 * add metric into cache
	 * @param assetid
	 * @param metric
	 */
	public void cache(String assetid,Entity metric);
	
	/**
	 * batch add assets metrics into cache
	 * @param metrics
	 */
	public void batchCache(List<Entity> metrics);
	/**
	 * load all data from cache
	 * @return
	 */
	public List<Entity> getAllFromCache();
	
	/**
	 * load data for asset from cache
	 * @param assetid
	 * @return
	 */
	public Entity getFromCache(String assetid);
	
	/***
	 * 
	 * @param assets
	 * @return
	 */
	public List<Entity> getListFromCache(List<String> assets);
	
	public String getInfo();
	
	public void cleanup();
	
	
}
