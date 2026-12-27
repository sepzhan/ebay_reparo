package com.ebay.cloud.reparo.heatmap.sel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.util.LOG;

public class SelAssetSearch implements SelSearch {

	private MongoStorageManager mongoStorageManager = new MongoStorageManager();
	
	public List<Entity> search(String key){
		LOG.INFO(this, "search sel logs by asset id "+key);
		String[] assets = key.split(",|\\n");
		if(assets.length > 1){
			return mongoStorageManager.getListFromCache(Arrays.asList(assets), null);
		}
		Entity assetSelEntity = mongoStorageManager.getFromCache(key, null);
		if(null != assetSelEntity){
			return Arrays.asList(assetSelEntity);
		}
		return new ArrayList<>(0);
	}
	
}
