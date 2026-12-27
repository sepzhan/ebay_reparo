package com.ebay.cloud.reparo.heatmap.base;

import java.util.List;
import java.util.Map;



public interface IAlertManger extends MetricConstants{

    public Map<String,List<Alert>> getAllAlerts();
    
    public List<Alert>  getAssetAlerts(String assetid); // get all alerts info
    
    public List<Alert> getAssetAlarmAlerts(String assetid); // get all alerts with alarm
    
    public Map<String,List<Alert>> getAllAlarmAlerts();
	
	public List<Alert>  reloadAssetAlerts(String assetid);
	
}
