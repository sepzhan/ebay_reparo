package com.ebay.cloud.reparo.payload;

import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.action.EventAction;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;

public interface StorageManager {

	/**************************Bootstrap - asset payload storage************************************/
	
	public boolean addAssetPayloadRecord(PayloadRecord payload);
	
	public  PayloadRecord getAssetLatestPayload(String assetid);
	
	public boolean updateAssetPayloadRecordLastReport(PayloadRecord payload);
	
	/**************************HeatMap - asset faulty event storage************************************/
	
	public boolean addAssetFaultEvent(EventAlert eventAlert);
	
	public boolean updateAssetFaultEvent(EventAlert eventAlert);
	
	public List<EventAlert> getAssetFaultEvent(String assetid);
	
	public List<EventAlert> getAssetHistoryEvent(String assetid);
	
	public List<EventAlert> getAllLatestFaulyEvents();
	
	
	public List<FaultyAlert> getFaultyEventsWithinTimeRange(String startDate,String endDate);
	
	
	public Map<String, Boolean> determineAlert(List<EventAlert> eventAlerts);
	
	public Map<String, Integer> determineFaultyAlert(List<String> assetids);
	
	public Map<String, EventAlert> getFaultEvents(List<String> assetids,List<String> alertTypes, List<String> subTypes, List<String> failureTypes,String startTime,String endTime, FAULTY_ALERTS_QUERY_TYPE queryType);
	
	
	public boolean faultyAlertsMigratePrep(String type);
	
	public boolean faultyAlertsMigrate(String type);
	
	public void updateOrCreateFaultyAlertsAction(Map<String, String> actionMap, String type, String subType,String operation);
	
	public List<EventAction> getFaultyAlertsActions(List<String> targets,List<String> types,List<String> subTypes,String startTime,String endTime,Boolean resovled) ;
	
	/**************************HeatMap - sensor metrics storage ************************************/
	
	
	/**
	 * add metric into cache
	 * @param assetid
	 * @param metric
	 */
	public void cache(String assetid,Entity metric,String cacheName);
	
	
	/**
	 * add metric into cache
	 * @param assetid
	 * @param metric
	 * @param nodeName the instance to hand metrics collection
	 */
	public void cache(List<Entity> metrics, String cacheName,String nodeName,boolean isDis);
	
	
	public void appendCache(List<Entity> metrics, String cacheName);
	
	/**
	 * load all data that has alert from cache
	 * @return
	 */
	public List<Entity> getAllAlertMetricsFromCache(String cacheName);
	
	
	public List<Entity> getAllAlertMetricsFromCache(String cacheName, List<String> assetList);
	
	/**
	 * load data that has alert from cache
	 * @return
	 */
	public List<Entity> getAllFromCache(String cacheName);
	
	
	
	/**
	 * load data for asset from cache
	 * @param assetid
	 * @return
	 */
	public Entity getFromCache(String assetid,String cacheName);
	
	/**
	 * update cache for specified asset
	 * @param assetid
	 * @param metricEntity
	 */
	public void updateCache(String assetid,Entity metricEntity,String cacheName);
	
	/**
	 * load data for assets
	 * @param assetid
	 * @param cacheName
	 * @return
	 */
	public List<Entity> getListFromCache(List<String> assetid,String cacheName);
	
	/***
	 * delete data as well as event alert from cache
	 * @param assetid
	 * @param cacheName
	 */
	public void deleteFromCache(String assetid,String cacheName);
}
