package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;

public class CacheWrapper implements Cache {

	private Cache internalCache;
	
	public CacheWrapper(Cache cache) {
		this.internalCache = cache;
	}
	
	@Override
	public void cache(String assetid, Entity metric) {
		internalCache.cache(assetid, metric);
		
	}

	@Override
	public void batchCache(List<Entity> metrics) {
		internalCache.batchCache(metrics);
		
	}

	@Override
	public List<Entity> getAllFromCache() {
		return internalCache.getAllFromCache();
	}

	@Override
	public Entity getFromCache(String assetid) {
		return internalCache.getFromCache(assetid);
	}

	@Override
	public List<Entity> getListFromCache(List<String> assets) {
		return internalCache.getListFromCache(assets);
	}

	
	@Override
	public String getInfo() {
		return internalCache.getInfo();
	}

	@Override
	public void cleanup() {
		internalCache.cleanup();
		
	}

}
