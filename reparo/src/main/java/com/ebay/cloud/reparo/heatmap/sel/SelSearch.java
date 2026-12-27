package com.ebay.cloud.reparo.heatmap.sel;

import java.util.List;

import com.ebay.cloud.reparo.api.data.Entity;

public interface SelSearch {

	public List<Entity> search(String key);
	
}
