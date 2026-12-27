package com.ebay.cloud.reparo.heatmap;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.IAlertManger;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;

public class MetricManagerFade implements IAlertManger {

	private static final String INFO = "Metrics Fade to load all kinds of metrics";
	
	private final List<MetricType> metricTypes;
	
	
	public MetricManagerFade(){
		//default to load all types of metrics
		metricTypes = new ArrayList<>();
		for(MetricType type : MetricType.values()){
			if(type.enabled()){
				metricTypes.add(type);
			}
		}
	}

	public String getInfo(){
		return (INFO);
	}
	
	
	public void addMetricType(MetricType type){
		if(!metricTypes.contains(type) && type.enabled()){
			metricTypes.add(type);
		}
	}
	
	public void setMetricTypes(List<String> types){
		List<MetricType> metricTypes = new ArrayList<>();
		for(String tString : types){
			MetricType mType = MetricType.parseMetric(tString);
			if(null != mType){
				metricTypes.add(mType);
			}
		}
		reset(metricTypes);
	}
	
	public Map<String, List<Alert>> getAllAlerts(MetricType type){
		reset(Arrays.asList(type));
		return getAllAlerts();
	}
	
	public List<Alert> getAssetAlerts(String assetid,MetricType type){
		reset(Arrays.asList(type));
		return getAssetAlerts(assetid);
	}
	
	public  Map<String, List<Alert>> getAllAlarmAlerts(MetricType type){
		reset(Arrays.asList(type));
		LOG.INFO(this, "get alarm alerts for type "+type.getType());
		return getAllAlarmAlerts();
	}
	
	public List<Alert> getAssetAlarmAlerts(String assetid,MetricType type){
		reset(Arrays.asList(type));
		return getAssetAlarmAlerts(assetid);
	}
	
	public Entity getAssetMetric(String assetid,MetricType type){
		reset(Arrays.asList(type));
		return getAssetMetric(assetid);
	}
	
	public Map<String, Entity> getAssetsMetricMap(List<String> assetids,MetricType type){
		reset(Arrays.asList(type));
		return getAssetsMetricMap(assetids);
	}
	
	
	public Map<String, Entity> getAssetsMetricMap(List<String> assetids,List<MetricType> types){
		reset(types);
		return getAssetsMetricMap(assetids);
		
	}
	private void reset(List<MetricType> types){
		metricTypes.clear();
		for(MetricType type : types){
			if(type.enabled()){
				metricTypes.add(type);
			}
		}
		
	}
	
	
	
	
	@Override
	public Map<String, List<Alert>> getAllAlerts() {
		Map<String,List<Alert>> alertsResult = new HashMap<>();
		for(MetricType type : this.metricTypes){
			try {
				MetricsStorage storage = new MetricsStorage(type);
				Map<String, List<Alert>> alertsMap = storage.getAllAlerts();
				for(Map.Entry<String, List<Alert>> entry : alertsMap.entrySet()){
					String assetid = entry.getKey();
					if(alertsResult.containsKey(assetid)){
						alertsResult.get(assetid).addAll(entry.getValue());
					}else{
						alertsResult.put(assetid, entry.getValue());
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"load alerted error");
			}
		}
		return alertsResult;
	}

	@Override
	public List<Alert> getAssetAlerts(String assetid) {
		List<Alert> allAlerts = new ArrayList<>();
		
		for(MetricType type: this.metricTypes){
			try {
				MetricsStorage storage = new MetricsStorage(type);
				List<Alert> assetAlerts = storage.getAssetAlerts(assetid);
				if(null != assetAlerts){
					allAlerts.addAll(assetAlerts);
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"load asset "+assetid+" alerts error");
			}
		}
		return allAlerts;
	}

	@Override
	public List<Alert> getAssetAlarmAlerts(String assetid) {
		List<Alert> alarmAlerts = new ArrayList<>();
		for(MetricType type: this.metricTypes){
			try {
				MetricsStorage storage = new MetricsStorage(type);
				List<Alert> assetAlarmAlerts = storage.getAssetAlarmAlerts(assetid);
				if(null != alarmAlerts){
					alarmAlerts.addAll(assetAlarmAlerts);
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"load asset "+assetid+" alarm alerts error");
			}
		}
		return alarmAlerts;
	}

	@Override
	public Map<String, List<Alert>> getAllAlarmAlerts() {
		Map<String, List<Alert>> allAlarmAlerts = new HashMap<>();
		final List<String> blackListAssetids = new ArrayList<>();
		try {
			String date = new SimpleDateFormat("MM/dd/yyyy").format(new Date());
			String sql = "select * from reparo_psu_blacklist where type<>'99' and enabled=1 and STR_TO_DATE(start_date, '%m/%d/%Y')<=STR_TO_DATE(?, '%m/%d/%Y') and STR_TO_DATE(end_date, '%m/%d/%Y')>=STR_TO_DATE(?, '%m/%d/%Y')";    		

			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql,date,date);
	    	for (PSUBlackList tr : list){
	    		try{
					String targets = tr.getTargets();
					if(StringUtils.isNotBlank(targets)) {
						for(String targetId : targets.split("[\\s,]+")){
							try {
								if(Validator.isRack(targetId) || Validator.isLocation(targetId)) {
									if (Validator.isLocation(targetId)) {
										targetId = Validator.getRack(targetId);
									}
									List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
									if(list2!=null) {
										for (Entity at: list2) {
											blackListAssetids.add(at.get("resourceId"));
										}
									}
								}else if(Validator.isAsset(targetId)){
									blackListAssetids.add(targetId);
								}
							}catch(Exception ignore) {}
						}
					}
	    		}catch(Exception ignore){}
			}
		}catch(Exception ignore) {}
		for(MetricType type: this.metricTypes){
			try {
				MetricsStorage storage = new MetricsStorage(type);
				Map<String, List<Alert>> alarmAlertMap = storage.getAllAlarmAlerts();
				for(Map.Entry<String, List<Alert>> entry : alarmAlertMap.entrySet()){
					String assetid = entry.getKey();
					List<Alert> alertList = entry.getValue();
					try {
						if(type.equals(MetricType.SENSOR_METRIC) && blackListAssetids.contains(assetid) && alertList!=null && alertList.size()>0) {
							Iterator<Alert> i = alertList.iterator();
							while (i.hasNext()) {
								Alert alert = i.next();
								if(StringUtils.equalsIgnoreCase(alert.itemName(),"PSU")){
									i.remove();
								}
							}
						}
					}catch(Exception ignore) {}
					
					if(allAlarmAlerts.containsKey(assetid)){
						allAlarmAlerts.get(assetid).addAll(alertList);
					}else{
						allAlarmAlerts.put(assetid, alertList);
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"load alarm alerts error");
			}
		}
		LOG.INFO(this, String.format("loaded %s alarm assets", allAlarmAlerts.size()));
		return allAlarmAlerts;
	}

	@Override
	public List<Alert> reloadAssetAlerts(String assetid) {
		throw new UnsupportedOperationException("not supported");
	}
	
	public Map<String, Entity> getAssetsMetricMap(List<String> assetids){
		Map<String, Entity> assetsMetricMapResult = null;
		for(MetricType type : this.metricTypes){
			LOG.INFO(this, "load metric "+type.getType());
			MetricsStorage storage = new MetricsStorage(type);
			if(null == assetsMetricMapResult){
				assetsMetricMapResult = storage.getListAssetCacheMetric(assetids);
			}else{
				Map<String, Entity> tmpMetricsMap = storage.getListAssetCacheMetric(assetids);
				Entity resultMetricEntity = null;
				for(String asset : assetids){
					if(assetsMetricMapResult.containsKey(asset) && tmpMetricsMap.containsKey(asset)){
						Entity assetMetric = assetsMetricMapResult.get(asset);
						Entity tmpAssetMetric = tmpMetricsMap.get(asset);
						consolidateMetricEntity(asset, assetMetric, tmpAssetMetric, type);
						resultMetricEntity = assetMetric;	
					}else if(assetsMetricMapResult.containsKey(asset)){
						resultMetricEntity = assetsMetricMapResult.get(asset);
					}else if(tmpMetricsMap.containsKey(asset)){
						resultMetricEntity = tmpMetricsMap.get(asset);
					}else{
						LOG.INFO(this, "no metric found for asset "+asset);
					}
					if(null != resultMetricEntity){
						assetsMetricMapResult.put(asset, resultMetricEntity);
					}
				}
			}
		}
		return assetsMetricMapResult;
	}
	
	
	public Entity getAssetMetric(String assetid){
		Entity metricEntity = null;
		for(MetricType type: this.metricTypes){
			try {
				MetricsStorage storage = new MetricsStorage(type);
				Entity cachedMetric = storage.getAssetCacheMetric(assetid);
				if(null != cachedMetric){
					if(null == metricEntity){
						metricEntity = new Entity(cachedMetric);
					}else{
						consolidateMetricEntity(assetid, metricEntity, cachedMetric, type);
					}
					
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"load metrics from cache error");
			}
		}
		return metricEntity;
	}
	
	
	private void consolidateMetricEntity(String assetid,Entity metricEntity,Entity cachedMetric,MetricType type){

		Entity existingPreEntity = metricEntity.getSingleChild(MetricConstants.METRICS_PREVIOUS);
		Entity existingCurEntity = metricEntity.getSingleChild(MetricConstants.METRICS_CURRENT);
		for(String key : cachedMetric.getKeys()){
			if(StringUtils.endsWithIgnoreCase(key, MetricConstants.METRICS_NEED_ALERT)){
				metricEntity.set(key, cachedMetric.get(key));
			}
		}
		Entity preEntity = cachedMetric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
		if(null != preEntity){
			String preJsonStr = preEntity.get(type.getType());
			if(StringUtils.isNotBlank(preJsonStr)){
				if(null != existingPreEntity){
					existingPreEntity.set(type.getType(), preJsonStr);
				}else{
					existingPreEntity = new Entity("", "", assetid);
					existingPreEntity.set(type.getType(), preJsonStr);
				}
			}
			
		}
		Entity curEntity = cachedMetric.getSingleChild(MetricConstants.METRICS_CURRENT);
		if(null != curEntity){
			String curJsonStr = curEntity.get(type.getType());
			if(StringUtils.isNotBlank(curJsonStr)){
				if(null != existingCurEntity){
					existingCurEntity.set(type.getType(), curJsonStr);
				}else{
					existingCurEntity = new Entity("", "", assetid);
					existingCurEntity.set(type.getType(), curJsonStr);
				}
			}
		}
		if(null != existingPreEntity){
			metricEntity.removeChildren(MetricConstants.METRICS_PREVIOUS);
			metricEntity.addChild(MetricConstants.METRICS_PREVIOUS, existingPreEntity);
		}
		if(null != existingCurEntity){
			metricEntity.removeChildren(MetricConstants.METRICS_CURRENT);
			metricEntity.addChild(MetricConstants.METRICS_CURRENT, existingCurEntity);
		}
		
	}
}
