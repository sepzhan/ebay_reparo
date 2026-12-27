package com.ebay.cloud.reparo.heatmap.deprecate;

import java.util.List;

/**
 * 
 * @author lege
 *
 */
@Deprecated
public abstract class HeatMapComponentMetrics {

	public static String HEATMAP_METRICS_SERVICE = "heatMap_Metrics_Service";

	
	protected String componentType;

	public HeatMapComponentMetrics(HeatMapComponentCheck type) {
		this.componentType = type.getComponent();
	}
	
	public abstract void loadComponentMetrics();


	public String getComponetType() {
		return this.componentType;
	}
	
	public abstract List<String> getItems();
	
	public abstract void setModel(boolean scanAll);
	
	public abstract void setTargets(List<String> assetid);

}
