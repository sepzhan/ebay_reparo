package com.ebay.cloud.reparo.heatmap;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.Cache;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.map.IMap;

public class InMemoryCache implements Cache{

	private final IMap<String, Entity> hazeCache;
	
	private static final String TYPE = "use hazelcast as the internal cache";
	
	private String cacheName = CacheManager.CACHE_HEATMAP_METRICS;
	
	@SuppressWarnings("unchecked")
	public  InMemoryCache(String cacheName) {
		if(!StringUtils.isBlank(cacheName)){
			this.cacheName = cacheName;
		}
		hazeCache = CacheManager.getInstance().getMap(this.cacheName);
	}
	@Override
	public void cache(String assetid, Entity metric) {
		hazeCache.set(assetid, metric);
	}

	@Override
	public List<Entity> getAllFromCache() {
		
		return parallelLoadFromCache();
	}
	
	@Override
	public Entity getFromCache(String assetid) {
		return hazeCache.get(assetid);
	}
	
	@Override
	public void batchCache(List<Entity> metrics) {
		for(Entity entity : metrics){
			hazeCache.set(entity.getName(), entity);
		}
		
	}
	@Override
	public List<Entity> getListFromCache(List<String> assets) {
		List<Entity> metricsList = new ArrayList<>();
		for(String assetid : assets){
			Entity cachedMetric = hazeCache.get(assetid);
			if(null != cachedMetric){
				metricsList.add(cachedMetric);
			}
		}
		return metricsList;
	}
	
	
	@Override
	public String getInfo() {
		return TYPE+","+cacheName;
	}

	/**
	 * 
	 * @return
	 */
	private List<Entity> parallelLoadFromCache(){
		int groupSize= PaasContext.getIntProperty("heatmap.querycache.groups", 100);
		Map<String, List<String>> groups = DBStorageManager.groupQuery(groupSize);
		ExecutorService executorService = PaasContext.newBlockingThreadPool(groupSize, 2000);
		List<Future<List<Entity>>> futures = new ArrayList<>();
		for(final Map.Entry<String, List<String>> entry : groups.entrySet()){
			Future<List<Entity>> future = executorService.submit(new Callable<List<Entity>>() {			
				@Override
				public List<Entity> call() throws Exception {
					List<String> assetids = entry.getValue();
					List<Entity> result = new ArrayList<>();
					for(String asset : assetids){
						Entity cachedEntity = hazeCache.get(asset);
						if(null != cachedEntity){
							result.add(cachedEntity);
						}
					}
					return result;
				}
			});
			futures.add(future);
		}
		executorService.shutdown();
		List<Entity> allCachedData = new ArrayList<>();
		for(Future<List<Entity>> future : futures){
			try {
				allCachedData.addAll(future.get(5, TimeUnit.MINUTES));
			} catch (Exception e) {
				LOG.ERROR(this, e,"parallel loading from in memory cache error");
			}
		}
		return allCachedData;
	}
	@Override
	public void cleanup() {
		// TODO Auto-generated method stub
		
	}
}
