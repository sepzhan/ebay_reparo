package com.ebay.cloud.reparo.heatmap.sel;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.util.LOG;

public class SelOtherSearch implements SelSearch {

	private MongoStorageManager mongoStorageManager = new MongoStorageManager();

	@Override
	public List<Entity> search(String key) {
		LOG.INFO(this, "sel search by other "+key);
		return mongoStorageManager.searchSELByKeyword(key);
	}

}
