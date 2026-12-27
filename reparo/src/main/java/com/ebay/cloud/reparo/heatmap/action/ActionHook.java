package com.ebay.cloud.reparo.heatmap.action;

import java.util.Map;

import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;

public interface ActionHook {

	public void processEvent(Map<String, EventAlert> eMap, boolean checkExisting, boolean manual);
	
}
