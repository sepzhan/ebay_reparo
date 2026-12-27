package com.ebay.cloud.reparo.heatmap.sel;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.payload.StorageManager;

public enum SearchType {

	SEARCH_BY_ASSET("asset",new SelAssetSearch()),
	SEARCH_BY_ERROR("error",new SelErrorSearch()),
	SEARCH_BY_OTHERS("other",new SelOtherSearch());
	
	private String type;
	private SelSearch search;
	
	private SearchType(String type,SelSearch search){
		this.type = type;
		this.search = search;
	}
	
	public List<Entity> search(String key){
		return search.search(key);
	}
	
	public String getType(){
		return this.type;
	}
	
}
