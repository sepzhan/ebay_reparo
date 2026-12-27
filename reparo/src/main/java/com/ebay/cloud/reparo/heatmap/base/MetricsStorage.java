package com.ebay.cloud.reparo.heatmap.base;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.AlertFactory;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.disk.DISK;
import com.ebay.cloud.reparo.heatmap.disk.DiskAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.IMetricManagerContained;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorAlert;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * storage system to persist metrics like lom,sensor,disk
 * @author lege
 *
 */
public class MetricsStorage implements IMetricStorage,IMetricManagerContained{
	
	/**
	 * for  sensor storage , the storage name should be like this
	 *  reparo_heatmap_sensor_records
	 */
	private static final String CACHE_NAME_PREFIX= "reparo_heatmap_";
	private static final String CACHE_NAME_SUFFIX = "_records";
	
	private StorageManager storageManager = StorageFactory.createStorageManager();
	private IMetricManager metricManager;
	
	private final String cacheName;
	private final MetricType type;
	
	private boolean isDistribution = false;
	
	public MetricsStorage(MetricType type) {
		String metricType = type.getType();
		this.type = type;
		cacheName = CACHE_NAME_PREFIX+""+metricType+CACHE_NAME_SUFFIX;
	}
	
	public MetricsStorage(MetricType type,StorageManager storageManager,boolean isDis){
		this(type);
		this.storageManager = storageManager;
		isDistribution = isDis;
	}
	
	public MetricsStorage(MetricType type,boolean isDis) {
		this(type);
		isDistribution = isDis;
	}
	/**
	 * get all items alert result of a specified metric type
	 */
	@Override
	public Map<String, List<Alert>> getAllAlerts() {
		
		long start = System.currentTimeMillis();
		Collection<Entity> cachedData = storageManager.getAllAlertMetricsFromCache(cacheName);
		List<Entity> cachedAlerts = new ArrayList<>();
		for(Entity entity : cachedData){
			Entity alertsEntity = new Entity(entity);
			alertsEntity.removeAllChildren();
			cachedAlerts.add(alertsEntity);
		}
		LOG.INFO(this, String.format("time to load %s metrics %s from cache is %s secs",type.getType(),cachedAlerts.size(), (System.currentTimeMillis() - start)/1000));
		final ConcurrentHashMap<String,List<Alert>> alertsMap = new ConcurrentHashMap<String, List<Alert>>();
		try {
			Entity[] cachedAlertsList = cachedAlerts.toArray(new Entity[cachedAlerts.size()]);
			ExecutorService eService = PaasContext.newFixedThreadPool(410, 2000);
			Map<String, List<Entity>> groups = new HashMap<>();
			int size = cachedAlertsList.length;
			for(int i = 0 ; i < size ;i++){
				String groupName = GROUP_PREFIX+i%GROUP_COUNT;
				List<Entity> groupEntities = null;
				if(groups.containsKey(groupName)){
					groupEntities = groups.get(groupName);
				}else{
					groupEntities = new ArrayList<>();
				}
				groupEntities.add(cachedAlertsList[i]);
				groups.put(groupName, groupEntities);
			}
			List<Future<Void>> futures = new  ArrayList<>();
			final int itemSize = type.getItems().size();
			for(final Map.Entry<String, List<Entity>> entry : groups.entrySet()){
				futures.add(eService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						List<Entity> cachedMetrics = entry.getValue();
						LOG.DEBUG(this, String.format("generate %s alert for group %s, size is %s",type.getType(), entry.getKey(),cachedMetrics.size()));
						for(Entity cachedEntity: cachedMetrics){
					    	String assetid = cachedEntity.getName();
					    	List<Alert> alerts = new ArrayList<>();
					    	int count = 0; // help to decrease the loop count
					    	for(String key : cachedEntity.getKeys()){
					    		if(count >= itemSize) break;
								if(StringUtils.startsWith(key, type.getType()) && StringUtils.endsWithIgnoreCase(key, METRICS_NEED_ALERT)){
									String item = key.split("\\.")[1];
									String type = key.split("\\.")[0];
									Alert alert = AlertFactory.makeAlert(type, item, assetid);
									alert.setAlertDate(cachedEntity.get(StateConstants.ALERT_DATE));
									alert.setAlertStatus(cachedEntity.get(key));
									alerts.add(alert);
									++count;
								}
							}
					    	LOG.DEBUG(this, String.format("generate %s alerts for asset %s ", alerts.size(),assetid));
							alertsMap.put(assetid, alerts);
					    }
						return null;
					}
				}));
			}
			eService.shutdown();
			for(int i = 0; i < futures.size() ; i++){
				try {
					futures.get(i).get(2, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, e, "error loading alerts in parallel");
				}
			}
			LOG.INFO(this, String.format("time cost to generate %s alerts %s", type.getType(),(System.currentTimeMillis() - start)/1000));
		} catch (Exception e) {
			LOG.ERROR(this,e, "error load alerts");
		}
		LOG.DEBUG(this, String.format("generated %s: %s assets alerts",type.getType(), alertsMap.size()));
		return alertsMap;
	}

	@Override
	public List<Alert> getAssetAlerts(String assetid) {
		Entity cachedEntity =  storageManager.getFromCache(assetid,cacheName);
		List<Alert> alerts = new ArrayList<>();
		if(null != cachedEntity){
			Entity alertsEntity = new Entity(cachedEntity);
			alertsEntity.removeAllChildren();
			if(null != cachedEntity){
				for(String key : cachedEntity.getKeys()){
					if(StringUtils.endsWithIgnoreCase(key, METRICS_NEED_ALERT)){
						String item = key.split("\\.")[1];
						String type = key.split("\\.")[0];
						Alert alert = AlertFactory.makeAlert(type, item, assetid);
						alert.setAlertStatus(cachedEntity.get(key));
						alerts.add(alert);
					}
				}
			}
		}
		return alerts;
	}

	@Override
	public List<Alert> getAssetAlarmAlerts(String assetid) {
		Entity metrics = storageManager.getFromCache(assetid,cacheName);
		if(null != metrics){
			return alarmAlerts(assetid, metrics);
		}
		
		return null;
	}

	@Override
	public Map<String, List<Alert>> getAllAlarmAlerts() {

		final ConcurrentHashMap<String,List<Alert>> alertsMap = new ConcurrentHashMap<String, List<Alert>>();
		try {
			long start = System.currentTimeMillis();
			List<Entity> cachedMetrics = storageManager.getAllAlertMetricsFromCache(cacheName);
			LOG.INFO(this, String.format("alarm - time to load metrics %s from cache %s secs",cachedMetrics.size(), (System.currentTimeMillis() - start)/1000));
			Entity[] cachedMetricsList = cachedMetrics.toArray(new Entity[cachedMetrics.size()]);
			int groupSize = PaasContext.getIntProperty("heatmap.faultyalerts.alarm.groups", 595);
			ExecutorService eService = PaasContext.newFixedThreadPool(groupSize+5, 2000);
			Map<String, List<Entity>> groups = new HashMap<>();
			int size = cachedMetricsList.length;
			for(int i = 0 ; i < size ;i++){
				String groupName = GROUP_PREFIX+i%groupSize;
				List<Entity> groupEntities = null;
				if(groups.containsKey(groupName)){
					groupEntities = groups.get(groupName);
				}else{
					groupEntities = new ArrayList<>();
				}
				groupEntities.add(cachedMetricsList[i]);
				groups.put(groupName, groupEntities);
			}
			List<Future<Void>> futures = new  ArrayList<>();
			for(final Map.Entry<String, List<Entity>> entry : groups.entrySet()){
				futures.add(eService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						List<Entity> cachedMetrics = entry.getValue();
						LOG.DEBUG(this, String.format("generate alarm alert for group %s, size is %s", entry.getKey(),cachedMetrics.size()));
						for(Entity cachedEntity: cachedMetrics){
					    	String assetid = cachedEntity.getName();
					    	List<Alert> alerts = alarmAlerts(assetid, cachedEntity);
					    	if(null != alerts && !alerts.isEmpty()){
					    		alertsMap.put(assetid, alerts);
					    	}
					    }
						return null;
					}
				}));
			}
			eService.shutdown();
			for(int i = 0; i < futures.size() ; i++){
				try {
					futures.get(i).get(2, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, e, "error loading alerts in parallel");
				}
			}
			LOG.INFO(this, String.format("alarm -  cost %s secs to generate  %s  %s  alarm  alerts", (System.currentTimeMillis() - start)/1000,alertsMap.size(),type.getType()));
		} catch (Exception e) {
			LOG.ERROR(this,e, "error load alarm alerts");
		}
		return alertsMap;
	}
	
	
	
	public Map<String, List<Alert>> getAllAlarmAlerts(List<String> assetList) {

		final ConcurrentHashMap<String,List<Alert>> alertsMap = new ConcurrentHashMap<String, List<Alert>>();
		try {
			long start = System.currentTimeMillis();
			List<Entity> cachedMetrics = storageManager.getAllAlertMetricsFromCache(cacheName,assetList);
			LOG.INFO(this, String.format("alarm - time to load metrics %s from cache %s secs",cachedMetrics.size(), (System.currentTimeMillis() - start)/1000));
			Entity[] cachedMetricsList = cachedMetrics.toArray(new Entity[cachedMetrics.size()]);
			int groupSize = PaasContext.getIntProperty("heatmap.faultyalerts.alarm.groups", 595);
			ExecutorService eService = PaasContext.newFixedThreadPool(groupSize+5, 2000);
			Map<String, List<Entity>> groups = new HashMap<>();
			int size = cachedMetricsList.length;
			for(int i = 0 ; i < size ;i++){
				String groupName = GROUP_PREFIX+i%groupSize;
				List<Entity> groupEntities = null;
				if(groups.containsKey(groupName)){
					groupEntities = groups.get(groupName);
				}else{
					groupEntities = new ArrayList<>();
				}
				groupEntities.add(cachedMetricsList[i]);
				groups.put(groupName, groupEntities);
			}
			List<Future<Void>> futures = new  ArrayList<>();
			for(final Map.Entry<String, List<Entity>> entry : groups.entrySet()){
				futures.add(eService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						List<Entity> cachedMetrics = entry.getValue();
						LOG.DEBUG(this, String.format("generate alarm alert for group %s, size is %s", entry.getKey(),cachedMetrics.size()));
						for(Entity cachedEntity: cachedMetrics){
					    	String assetid = cachedEntity.getName();
					    	List<Alert> alerts = alarmAlerts(assetid, cachedEntity);
					    	if(null != alerts && !alerts.isEmpty()){
					    		alertsMap.put(assetid, alerts);
					    	}
					    }
						return null;
					}
				}));
			}
			eService.shutdown();
			for(int i = 0; i < futures.size() ; i++){
				try {
					futures.get(i).get(2, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, e, "error loading alerts in parallel");
				}
			}
			LOG.INFO(this, String.format("alarm -  cost %s secs to generate  %s  %s  alarm  alerts", (System.currentTimeMillis() - start)/1000,alertsMap.size(),type.getType()));
		} catch (Exception e) {
			LOG.ERROR(this,e, "error load alarm alerts");
		}
		return alertsMap;
	}

	@Override
	public List<Alert> reloadAssetAlerts(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void syncCache() {
		long start = System.currentTimeMillis()/1000;
		List<Entity> metrics = getMetricManager().getCollector().getMetricCache().getAllFromCache();
		LOG.INFO(this, String.format("cost %s secs to load %s metrics from in memory cache", System.currentTimeMillis()/1000 - start,metrics.size()));
		String hostname = PaasContext.getFQDN();
		//String nodeName = hostname.split("\\.")[0];
		String nodeName = hostname.replace(".", "_");
		nodeName = nodeName.replace("-", "");
		storageManager.cache(metrics, cacheName,nodeName,isDistribution);
	}
	
	public void updateLomHistory() {
		long start = System.currentTimeMillis()/1000;
		List<Entity> metrics = getMetricManager().getCollector().getMetricCache().getAllFromCache();
		LOG.INFO(this, String.format("cost %s secs to load %s metrics from in memory cache", System.currentTimeMillis()/1000 - start,metrics.size()));
		DBStorageManager storage = (DBStorageManager)storageManager;
		storage.lomHistoryUpdate(metrics, cacheName);
	}
	
	
	@Override
	public void appendCache() {
		List<Entity> metrics = getMetricManager().getCollector().getMetricCache().getAllFromCache();
		storageManager.appendCache(metrics, cacheName);
	}
	
	
	@Override
	public void syncAssetCache(String assetid,Entity metric) {
		LOG.DEBUG(this, "sync asset in memory cache into db "+metric.getName());
		storageManager.cache(assetid, metric, cacheName);
	}
	
	/**
	 * get alerted items of a specified metric
	 * @param assetid
	 * @param cachedEntity
	 * @param jsonParser
	 * @return
	 */
    private List<Alert> alarmAlerts(String assetid,Entity cachedEntity){
    	List<Alert> assetAlerts = null;
		switch (this.type) {
		case SENSOR_METRIC:
			assetAlerts = sensorAlarmAlerts(assetid, cachedEntity);
			break;
		case LOM_METRIC:
			assetAlerts = lomAlarmAlerts(assetid, cachedEntity);
			break;
		case DISK_METRIC:
			assetAlerts = diskAlarmAlerts(assetid,cachedEntity);
			break;
		default:
			break;
		}
		return assetAlerts;
		
	}
    
    
    /**
     * lom alarm alerts
     * @param assetid
     * @param cachedEntity
     * @param type
     * @return
     */
    private List<Alert> lomAlarmAlerts(String assetid,Entity cachedEntity){
    	List<Alert> lomAlarmAlerts = new ArrayList<>();
    	for(String key : cachedEntity.getKeys()){
    		if(StringUtils.endsWithIgnoreCase(key, MetricConstants.METRICS_NEED_ALERT)){
    			if(StringUtils.equalsIgnoreCase(cachedEntity.get(key), "true")){
    				String item = key.split("\\.")[1];
    				Alert lomAlert = AlertFactory.makeAlert(this.type.getType(), item, assetid);
    				lomAlert.setAlertStatus("true");
    				lomAlert.setAlertDate(cachedEntity.get(StateConstants.ALERT_DATE));
    				lomAlarmAlerts.add(lomAlert);
    			}
    		}
    	}
    	LOG.DEBUG(this, String.format("load %s alarm alerts for asset %s of type %s", lomAlarmAlerts.size(),assetid,type.getType()));
    	return lomAlarmAlerts;
    }
    
    
    /**
     * disk alarm alerts
     * @param assetid
     * @param cachedEntity
     * @return
     */
    private List<Alert> diskAlarmAlerts(String assetid,Entity cachedEntity){
    	List<Alert> diskAlarmAlerts = new ArrayList<>();
    	JsonParser parser = new JsonParser();
    	try {
    		Entity currentMetricEntity = cachedEntity.getChildren(MetricConstants.METRICS_CURRENT).get(0);
        	String metricContent = currentMetricEntity.get(type.getType());
        	JsonObject resultJsonObject =  parser.parse(metricContent).getAsJsonObject();
        	if(resultJsonObject.has("disk_error_detail")){
        		String errorMsg = resultJsonObject.get("disk_error_detail").getAsString();
        		errorMsg = errorMsg.trim();
        		List<String> raidErrorBuffer = new ArrayList<>();
    			List<String> smartErrorBuffer = new ArrayList<>();
    			String splitMark = "";
        		
    			//handle script check result for hadoop and c3 respectively, if same script deployed, need to refine the code here.
        		if(StringUtils.containsIgnoreCase(errorMsg, "&")){
        			//hadoop premethus check result
        			splitMark="&";
        			errorMsg = errorMsg.substring(0,errorMsg.lastIndexOf("&"));
        		}else{
        			splitMark=",";
        			//c3 quark check result
        			errorMsg = errorMsg.substring(0, errorMsg.lastIndexOf(","));
        		}
        		for(String erString : errorMsg.split(splitMark)){
    				if(StringUtils.containsIgnoreCase(erString, "smart")){
    					smartErrorBuffer.add(erString);
    				}else{
    					raidErrorBuffer.add(erString);
    				}
    			}
    			
    			for(String key : cachedEntity.getKeys()){
    				if(StringUtils.endsWithIgnoreCase(key, MetricConstants.METRICS_NEED_ALERT)){
    					if(StringUtils.equalsIgnoreCase(cachedEntity.get(key), "true")){
    						String item = key.split("\\.")[1];
    						DiskAlert diskAlert = (DiskAlert)AlertFactory.makeAlert(this.type.getType(), item, assetid);
    						diskAlert.setAlertDate(cachedEntity.get(StateConstants.ALERT_DATE));
    						if(StringUtils.equalsIgnoreCase(item, DISK.RAID.getErrorType())){
    							diskAlert.setFaultyMessage(StringUtils.join(raidErrorBuffer, ","));
    						}else if(StringUtils.equalsIgnoreCase(item, DISK.SMART.getErrorType())){
    							diskAlert.setFaultyMessage(StringUtils.join(smartErrorBuffer,","));
    						}
    						diskAlert.setAlertStatus("true");
    						diskAlarmAlerts.add(diskAlert);
    					}
    				}
    			}
        	}
			
		} catch (Exception e) {
			LOG.ERROR(this, e,"error load alarm disk alerts");
		}
    	return diskAlarmAlerts;
    }
    
    /**
     * sensor alarm alerts
     * @param assetid
     * @param cachedEntity
     * @param type
     * @return
     */
    private List<Alert> sensorAlarmAlerts(String assetid,Entity cachedEntity){
    	
    	Entity prEntity = cachedEntity.getSingleChild(METRICS_PREVIOUS);
    	Entity curEntity = cachedEntity.getSingleChild(METRICS_CURRENT);
		List<Alert> alerts = new ArrayList<>();
		JsonParser jsonParser = new JsonParser();
		for(String key : cachedEntity.getKeys()){
			try {
				if(StringUtils.endsWithIgnoreCase(key, METRICS_NEED_ALERT)){
					if(!StringUtils.equalsIgnoreCase(cachedEntity.get(key), "true")){
							continue;
					}
					
					String item = key.split("\\.")[1];
					SensorAlert alert = new SensorAlert(assetid, item);
					alert.setAlertStatus(cachedEntity.get(key));
					alert.setAlertDate(cachedEntity.get(StateConstants.ALERT_DATE));
					JsonArray sensorArray = null;
					try {
						if(curEntity!=null) {
							if(StringUtils.isBlank(curEntity.get(type.getType()))){
								continue;
							}
							JsonObject curCpJsonObject = jsonParser.parse(curEntity.get(type.getType())).getAsJsonObject();
							if(curCpJsonObject != null){
								if(curCpJsonObject.has(item)){
									sensorArray = curCpJsonObject.get(item).getAsJsonArray();
									if(null != sensorArray && !sensorArray.isJsonNull()){
										Iterator<JsonElement> iterator = sensorArray.iterator();
										while(iterator.hasNext()){
											JsonObject sensor = iterator.next().getAsJsonObject();
											if(!sensor.has("alertTime")){
												iterator.remove();
											}
										}
									}
									if(sensorArray!=null && !sensorArray.isJsonNull()) {
										if(null != prEntity){
											if(StringUtils.isBlank(prEntity.get(type.getType()))){
												continue;
											}
											JsonObject prCpJsonObject = jsonParser.parse(prEntity.get(type.getType())).getAsJsonObject();
											if(null != prCpJsonObject){
												if(prCpJsonObject.has(item)){
													JsonArray sensorArray2 = prCpJsonObject.get(item).getAsJsonArray();
													if(null != sensorArray2 && !sensorArray2.isJsonNull()){
														Iterator<JsonElement> iterator = sensorArray2.iterator();
														while(iterator.hasNext()){
															JsonObject sensor = iterator.next().getAsJsonObject();
															if(!sensor.has("alertTime")){
																iterator.remove();
															}
														}
													}
													if(null != sensorArray2 && !sensorArray2.isJsonNull()){
														Iterator<JsonElement> iterator = sensorArray.iterator();
														while(iterator.hasNext()){
															JsonObject sensor = iterator.next().getAsJsonObject();
															Iterator<JsonElement> iterator2 = sensorArray2.iterator();
															while(iterator2.hasNext()){
																JsonObject sensor2 = iterator2.next().getAsJsonObject();
																if(StringUtils.equalsIgnoreCase(sensor.get("name").getAsString(),sensor2.get("name").getAsString())){
																	sensor.addProperty("alertTime", sensor2.get("alertTime").getAsString());
																}
															}
														}
													}
												}
											}
										}
									}
									alert.setAlertedSensors(sensorArray);
								}
							}
						}else if(null != prEntity){
							LOG.DEBUG(this, "alarm item "+item+" for asset "+assetid);
							if(StringUtils.isBlank(prEntity.get(type.getType()))){
								continue;
							}
							JsonObject prCpJsonObject = jsonParser.parse(prEntity.get(type.getType())).getAsJsonObject();
							if(null != prCpJsonObject){
								if(prCpJsonObject.has(item)){
									sensorArray = prCpJsonObject.get(item).getAsJsonArray();
									if(null != sensorArray && !sensorArray.isJsonNull()){
										Iterator<JsonElement> iterator = sensorArray.iterator();
										while(iterator.hasNext()){
											JsonObject sensor = iterator.next().getAsJsonObject();
											if(!sensor.has("alertTime")){
												iterator.remove();
											}
										}
									}
									alert.setAlertedSensors(sensorArray);
								}
							}
						}
					}catch(Exception ignore) {}
					
					
					if(null != alert.getAlertedSensors() && alert.getAlertedSensors().size() > 0 ){
						alerts.add(alert);
					}
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"load alarm alerts error :"+assetid);
			}
		}
		LOG.DEBUG(this, String.format("load %s alarm alerts for asset %s of type %s", alerts.size(),assetid,type.getType()));
		return alerts;
    }

    
@Override
public Entity getAssetCacheMetric(String assetid) {
	if(null != storageManager){
		return  storageManager.getFromCache(assetid,cacheName);
	}
	return null;
}

@Override
public Map<String, Entity> getListAssetCacheMetric(List<String> assets) {
	
	if(null != storageManager){
		Map<String, Entity> metricsMap = new HashMap<>();
		List<Entity> cachedList = storageManager.getListFromCache(assets,cacheName);
		if(null != cachedList){
			JsonParser jsonParser = new JsonParser();
			for(Entity cEntity : cachedList){
				if(cEntity.hasSingleChild(MetricConstants.METRICS_CURRENT)){
					Entity currentEntity = cEntity.getSingleChild(MetricConstants.METRICS_CURRENT);
					String totalmetrics = this.type.getType()+MetricConstants.COMPONENT_TOTAL_METRICS;
					JsonObject jsonMetric = jsonParser.parse(currentEntity.get(this.type.getType())).getAsJsonObject();
					if(jsonMetric.has(totalmetrics)){
						LOG.DEBUG(this, "remove total metrics of type "+this.type.getType());
						jsonMetric.remove(totalmetrics);
					}
					currentEntity.set(this.type.getType(), jsonMetric.toString());
					cEntity.removeChildren(MetricConstants.METRICS_CURRENT);
					cEntity.addChild(MetricConstants.METRICS_CURRENT, currentEntity);
				}
				metricsMap.put(cEntity.getName(), cEntity);
			}
		}
		return metricsMap;
	}
	return null;

}

@Override
public List<Entity> getAllCacheMetric() {
	if(null != storageManager){
		List<Entity> metricResult = new ArrayList<>();
		Collection<Entity> cachedEntities = storageManager.getAllFromCache(cacheName);
		for(Entity cachedEntity : cachedEntities){
			Entity metricEntity = new Entity(cachedEntity.getService(), cachedEntity.getType(), cachedEntity.getName());
			metricEntity.addChild(MetricConstants.METRICS_PREVIOUS, cachedEntity.getSingleChild(MetricConstants.METRICS_PREVIOUS));
			metricEntity.addChild(MetricConstants.METRICS_CURRENT, cachedEntity.getSingleChild(MetricConstants.METRICS_CURRENT));
			metricResult.add(metricEntity);
		}
		return metricResult;
	}
	return null;

}

@Override
public IMetricManager getMetricManager() {
	return metricManager;
}

@Override
public void setMetricManager(IMetricManager metricsManager) {
	this.metricManager = metricsManager;
	
}

@Override
public void syncAssestsCache(List< Entity> metrics) {
	storageManager.cache(metrics, cacheName, null, isDistribution);
	
}

@Override
public StorageManager getStorageManager() {
	
	return storageManager;
}

}
