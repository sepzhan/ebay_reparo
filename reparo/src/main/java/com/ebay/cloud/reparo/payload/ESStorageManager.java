package com.ebay.cloud.reparo.payload;

import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.action.EventAction;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;

public class ESStorageManager implements StorageManager {

	@Override
	public boolean addAssetPayloadRecord(PayloadRecord payload) {
		// TODO Auto-generated method stub
		return false;
	}
	
	@Override
	public void appendCache(List<Entity> metrics, String cacheName) {
		// TODO Auto-generated method stub
	}

	@Override
	public PayloadRecord getAssetLatestPayload(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public boolean addAssetFaultEvent(EventAlert eventAlert) {
		// TODO Auto-generated method stub
		return false;
	}
	
	@Override
	public List<Entity> getAllAlertMetricsFromCache(String cacheName, List<String> assetList) {
		// TODO Auto-generated method stub
		return null;
	}


	@Override
	public boolean updateAssetFaultEvent(EventAlert eventAlert) {
		// TODO Auto-generated method stub
		return false;
	}

	@Override
	public List<EventAlert> getAssetFaultEvent(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void cache(String assetid, Entity metric, String cacheName) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public List<Entity> getAllFromCache(String cacheName) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public Entity getFromCache(String assetid, String cacheName) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void updateCache(String assetid, Entity metricEntity, String cacheName) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public void cache(List<Entity> metrics, String cacheName,String nodeName,boolean isDis) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public List<Entity> getListFromCache(List<String> assetid, String cacheName) {
		// TODO Auto-generated method stub
		return null;
	}

	

	@Override
	public void deleteFromCache(String assetid, String cacheName) {
		// TODO Auto-generated method stub
		
	}
    @Override
    public boolean updateAssetPayloadRecordLastReport(PayloadRecord payload) {
        // TODO Auto-generated method stub
        return false;
    }



	@Override
	public Map<String, Integer> determineFaultyAlert(List<String> assetids) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public Map<String, Boolean> determineAlert(List<EventAlert> eventAlerts) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public boolean faultyAlertsMigrate(String type) {
		// TODO Auto-generated method stub
		return false;
	}

	@Override
	public List<EventAlert> getAllLatestFaulyEvents() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public List<FaultyAlert> getFaultyEventsWithinTimeRange(String startDate, String endDate) {
		// TODO Auto-generated method stub
		return null;
	}

	

	@Override
	public List<EventAlert> getAssetHistoryEvent(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public boolean faultyAlertsMigratePrep(String type) {
		// TODO Auto-generated method stub
		return false;
	}

	

	@Override
	public Map<String, EventAlert> getFaultEvents(List<String> assetid, List<String> alertTypes, List<String> subTypes,
			List<String> failureTypes, String startTime, String endTime, FAULTY_ALERTS_QUERY_TYPE queryType) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void updateOrCreateFaultyAlertsAction(Map<String, String> actionMap, String type, String subType,
			String operation) {
		// TODO Auto-generated method stub
		
	}



	@Override
	public List<EventAction> getFaultyAlertsActions(List<String> targets, List<String> types, List<String> subTypes,
			String startTime, String endTime, Boolean resovled) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public List<Entity> getAllAlertMetricsFromCache(String cacheName) {
		// TODO Auto-generated method stub
		return null;
	}

	
}
