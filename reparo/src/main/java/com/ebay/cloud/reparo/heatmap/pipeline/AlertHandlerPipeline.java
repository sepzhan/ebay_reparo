package com.ebay.cloud.reparo.heatmap.pipeline;

import java.util.List;


public interface AlertHandlerPipeline  extends IMetricManagerContained{

	public void addAlertHandler(AlertHandler handler);
	
	public void removeAlertHandler(AlertHandler handler);
	
	public List<AlertHandler> getAllHandlers();
	
	public void invoke(EventAlert alert, boolean update) throws Exception;
	
	public String getInfo();
	
	
}
