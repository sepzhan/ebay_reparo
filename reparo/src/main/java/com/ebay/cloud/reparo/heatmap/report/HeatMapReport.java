package com.ebay.cloud.reparo.heatmap.report;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;


/***
 * weekly report for different domains on heatmap result
 * @author lege
 *
 */
public class HeatMapReport {

	
	/**
	 * loading faulty alerts weekly
	 * @return
	 */
	public static Map<String, Set<String>> faultyAlertReport(String type,List<String> subTypes,List<FAULTY_TYPE> faultTypes,String start,String end){
		if(StringUtils.isBlank(start)){
			//default to be one week
			Calendar calendar = Calendar.getInstance();
			int days = PaasContext.getIntProperty("heatmap.report.intervals", 7);
			calendar.add(Calendar.DAY_OF_MONTH, -days);
			start = DateUtil.formatLocal(calendar);
		}
		if(StringUtils.isBlank(end)){
			end =  DateUtil.formatLocal(new Date());
		}
		StorageManager faultyStorage = StorageFactory.createStorageManager();
		List<String> types = new ArrayList<>();
		if(StringUtils.isNotBlank(type)){
			types.addAll(Arrays.asList(type.split(",")));
		}
		Map<String, EventAlert> eMap = faultyStorage.getFaultEvents(null, types, subTypes, null,start, end, FAULTY_ALERTS_QUERY_TYPE.ALL);
    	List<FaultyAlert> faultyAlerts = new ArrayList<>();
    	for(EventAlert eventAlert : eMap.values()){
    		faultyAlerts.addAll(eventAlert.getFaultyAlerts());
    	}
    	
    	Map<String, Set<String>> faultyAlertMap = new HashMap<>();
    	if(null != faultyAlerts && !faultyAlerts.isEmpty()){
    		for(FaultyAlert fAlert : faultyAlerts){
    			String assetid = fAlert.getAlert().getTarget();
    			if(null != faultTypes && !faultTypes.isEmpty()){
    				if(!fAlert.getFaultyTypeList().containsAll(faultTypes)){
    					continue;
    				}
    			}
    			Set<String> faultyItemSet = null;
    			if(faultyAlertMap.containsKey(assetid)){
    				faultyItemSet = faultyAlertMap.get(assetid);
    			}else{
    				faultyItemSet = new HashSet<>();
    			}
    			faultyItemSet.add(fAlert.getAlert().itemName());
    			faultyAlertMap.put(assetid, faultyItemSet);
    		}
    	}
    	return faultyAlertMap;
    	
	}
	
	/**
	 * check disk alerts and read only cases and check the overlap between them
	 * 1. report read only cases with disk alerts
	 * 2. report read only cases w/o disk alerts
	 * 3. report disk alerts w/o read only
	 */
	public static EntityResult c3readonlyReport(){
		String excludeStartDate = PaasContext.getProperty("heatmap.c3.readonly.start.date", "2018-7-23 00:00:00");
		String excludeEndDate =  PaasContext.getProperty("heatmap.c3.readonly.end.data", "2018-7-24 00:00:00");
		String type ="disk";
		List<String> subTypes = Arrays.asList("raid","smart");
		StorageManager faultyStorage = StorageFactory.createStorageManager();
		List<String> types = new ArrayList<>();
		if(StringUtils.isNotBlank(type)){
			types.addAll(Arrays.asList(type.split(",")));
		}
		/**
		 * exclude those assets that already has failures when deployed.
		 */
		Map<String, EventAlert> eMap = faultyStorage.getFaultEvents(null, types, subTypes, null,excludeStartDate, excludeEndDate, FAULTY_ALERTS_QUERY_TYPE.ALL);
		Set<String> excludedAssets = new HashSet<>();
		if(null != eMap && !eMap.isEmpty()){
			excludedAssets = eMap.keySet();
		}
		eMap =  faultyStorage.getFaultEvents(null, types, subTypes, null,excludeEndDate, null, FAULTY_ALERTS_QUERY_TYPE.ALL);
		Set<String> allAssets = new HashSet<>();
		if(null != eMap && !eMap.isEmpty()){
			allAssets = eMap.keySet();
		}
		LOG.INFO(HeatMapReport.class, String.format("excluded %s assets,total %s assets", excludedAssets.size(),allAssets.size()));
		Iterator<String> iterator = excludedAssets.iterator();
		while(iterator.hasNext()){
			String assetid = iterator.next();
			if(allAssets.contains(assetid)){
				allAssets.remove(assetid);
			}
		}
		Iterator<String> allIterator = allAssets.iterator();
		while(allIterator.hasNext()){
			String assetid = allIterator.next();
			EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
			if(null != indexedResult && indexedResult.getTotalNum() > 0){
				String rr = indexedResult.getSingle().get(StateConstants.RESERVED_RESOURCE);
				if(PaasContext.isProduction() && !StringUtils.equalsIgnoreCase(rr, "RR-OpenStratus")){
					allIterator.remove();
				}
			}
		}
		LOG.INFO(HeatMapReport.class, String.format("newly discoverred %s assets with disk failure", allAssets.size()));
		
		String [] readonlyTypes = new String[]{"HypervisorReadOnly","misc.crossdcs.c3.readonly_hypervisor"};
		List<Alert>  readonlyAlerts = AlertAccess.getAlerts(readonlyTypes, null, excludeEndDate, null, null, null, null);
		LOG.INFO(HeatMapReport.class, String.format("%s readonly alerts since %s", readonlyAlerts.size(),excludeEndDate));
		
		Map<String, Alert> alertWithoutDiskFailure = new HashMap<>();
		Map<String, Alert> alertWithDiskFailure = new HashMap<>();
		for(Alert raAlert : readonlyAlerts){
			String hostname = raAlert.getTargetId();
			EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+hostname, 1, false);
			if(null != indexedResult && indexedResult.getTotalNum() > 0){
				Entity indexedEntity = indexedResult.getSingle();
				String assetid = indexedEntity.get(StateConstants.ASSETID);
				Date cDate = raAlert.getCreatedAt();
				if(allAssets.contains(assetid)){
					if(alertWithDiskFailure.containsKey(assetid)){
						Alert existingAlert = alertWithDiskFailure.get(assetid);
						if(existingAlert.getCreatedAt().after(cDate)){
							alertWithDiskFailure.put(assetid, raAlert);
						}
					}else{
						alertWithDiskFailure.put(assetid, raAlert);
					}
				}else{
					if(alertWithoutDiskFailure.containsKey(assetid)){
						Alert existingAlert = alertWithoutDiskFailure.get(assetid);
						if(existingAlert.getCreatedAt().after(cDate)){
							alertWithoutDiskFailure.put(assetid, raAlert);
						}
					}else{
						alertWithoutDiskFailure.put(assetid, raAlert);
					}
				}
			}
			
		}
		LOG.INFO(HeatMapReport.class, String.format("%s disk readonly with failure detected, %s disk readonly without failure detected", alertWithDiskFailure.size(),alertWithoutDiskFailure.size()));
		int totalReadonlyCases = alertWithDiskFailure.size() + alertWithoutDiskFailure.size();
		List<Entity> reportResult = new ArrayList<>();
		for(Map.Entry<String, Alert> readonlyEntry : alertWithDiskFailure.entrySet()){
			String assetid = readonlyEntry.getKey();
			Alert alert = readonlyEntry.getValue();
			Entity assetEntity = new Entity("", "", assetid);
			assetEntity.set("readonlyDate", DateUtil.formatLocal(alert.getCreatedAt()));
			assetEntity.set("host", alert.getTargetId());
			List<FaultyAlert> diskFaultyAlerts = eMap.get(assetid).getFaultyAlerts();
			LOG.INFO(HeatMapReport.class, String.format("%s faulty alerts for asset %s", diskFaultyAlerts.size(),assetid));
			Collections.sort(diskFaultyAlerts);
			FaultyAlert earliestFaultyAlert = diskFaultyAlerts.get(0);
			assetEntity.set("diskalertDate", earliestFaultyAlert.getCreateTime());
			EntityResult indexedAsset = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
			if(null != indexedAsset && indexedAsset.getTotalNum() == 1){
				Entity indexedEntity = indexedAsset.getSingle();
				assetEntity.set(StateConstants.MANUFACTURER, indexedEntity.get(StateConstants.MANUFACTURER));
				assetEntity.set(StateConstants.SKU, indexedEntity.get(StateConstants.SKU));
			}
			reportResult.add(assetEntity);
		}
		for(Map.Entry<String, Alert> readonlyEntry : alertWithoutDiskFailure.entrySet()){
			String assetid = readonlyEntry.getKey();
			Alert alert = readonlyEntry.getValue();
			Entity assetEntity = new Entity("", "", assetid);
			assetEntity.set("readonlyDate", DateUtil.formatLocal(alert.getCreatedAt()));
			assetEntity.set("host", alert.getTargetId());
			assetEntity.set("diskalertDate", "");
			EntityResult indexedAsset = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
			if(null != indexedAsset && indexedAsset.getTotalNum() == 1){
				Entity indexedEntity = indexedAsset.getSingle();
				assetEntity.set(StateConstants.MANUFACTURER, indexedEntity.get(StateConstants.MANUFACTURER));
				assetEntity.set(StateConstants.SKU, indexedEntity.get(StateConstants.SKU));
			}
			reportResult.add(assetEntity);
		}
		for(Map.Entry<String, EventAlert> entry: eMap.entrySet()){
			String assetid = entry.getKey();
			List<FaultyAlert> faultyAlerts = entry.getValue().getFaultyAlerts();
			Collections.sort(faultyAlerts);
			if(!alertWithDiskFailure.containsKey(assetid)){
				Entity assetEntity = new Entity("", "", assetid);
				assetEntity.set("diskalertDate", faultyAlerts.get(0).getCreateTime());
				assetEntity.set("readonlyDate", "");
				assetEntity.set("host","");
				EntityResult indexedAsset = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
				if(null != indexedAsset && indexedAsset.getTotalNum() == 1){
					Entity indexedEntity = indexedAsset.getSingle();
					assetEntity.set(StateConstants.MANUFACTURER, indexedEntity.get(StateConstants.MANUFACTURER));
					assetEntity.set(StateConstants.SKU, indexedEntity.get(StateConstants.SKU));
				}
				reportResult.add(assetEntity);
			}
		}
		Entity metaEntity = new Entity("", "", "");
		metaEntity.set("totaldiskalerts", String.valueOf(eMap.keySet().size()));
		metaEntity.set("totalreadonly", String.valueOf(totalReadonlyCases));
		metaEntity.set("overlap", String.valueOf(alertWithDiskFailure.size()));
		EntityResult result = new EntityResult(reportResult);
		result.setMetadata(metaEntity);
		return result;
	}
	
}


