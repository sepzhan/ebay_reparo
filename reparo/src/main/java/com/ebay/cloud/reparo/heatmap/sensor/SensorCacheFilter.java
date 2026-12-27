package com.ebay.cloud.reparo.heatmap.sensor;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Cache;
import com.ebay.cloud.reparo.heatmap.base.CacheWrapper;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.util.LOG;

public class SensorCacheFilter extends CacheWrapper{

	private static final String TYPE = "use database  as the internal cache storage";
	
	/**
	 * so for sensor storage ,the storage name should be like this
	 *  reparo_heatmap_sensor_records
	 */
	public static final String CACHE_NAME_PREFIX= "reparo_heatmap_";
	public static final String CACHE_NAME_SUFFIX = "_records";
	
	private StorageManager storageManager = StorageFactory.createStorageManager();
	
	private String cacheName;
	
	public  SensorCacheFilter(MetricType type,Cache cache) {
		super(cache);
		String metricType = type.getType();
		cacheName = CACHE_NAME_PREFIX+""+metricType+CACHE_NAME_SUFFIX;
		
	}

	@Override
	public List<Entity> getListFromCache(List<String> assets) {
		List<Entity> cachedEntities = super.getListFromCache(assets);
		if(null != cachedEntities && !cachedEntities.isEmpty()) {
			int cachedSize = cachedEntities.size();
			int size = assets.size();
			int threshold = PaasContext.getIntProperty("heatmap.db.load.threshold", 70);
			LOG.DEBUG(this, String.format("%s percent assets found in cache", cachedSize *100 / size));
			if(cachedSize *100 / size < threshold){
				List<Entity> dbEntities =  storageManager.getListFromCache(assets, cacheName);
				if(null != dbEntities){
					if(dbEntities.size() *100 / size  >  threshold){
						LOG.INFO(this, "in memory cache num less than threshold "+threshold+"%,loaded from db");
						return dbEntities;
					}
				}
			}
		}
		return cachedEntities;
	}

	@Override
	public String getInfo() {
		
		return TYPE;
	}

}
