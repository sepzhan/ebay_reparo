package com.ebay.cloud.reparo.heatmap.sensor;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.heatmap.InMemoryMapCache;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.Cache;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.BMCCommand;
import com.ebay.cloud.reparo.ipmi.BMCCommandList;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;


public class SensorCache extends BaseOperationalCache implements MetricConstants {
    
	private static final String INFO = "sensor cache used to generate sensor alerts";
	public static final String CACHE_NAME_PREFIX= "reparo_heatmap_";
	public static final String CACHE_NAME_SUFFIX = "_records";
	private final String dbTableName;
	private final Cache cache;

	private boolean isZeroVoltage(String value) {
		try {
			String voltage = StringUtils.removeEndIgnoreCase(StringUtils.trim(value), "Volts");
			return Double.parseDouble(StringUtils.trim(voltage)) == 0.0d;
		} catch (Exception ignore) {
			return false;
		}
	}

	
	public SensorCache(List<String> targets) {
		super(MetricType.SENSOR_METRIC);
		dbTableName =  CACHE_NAME_PREFIX+""+this.getType()+CACHE_NAME_SUFFIX;
		cache = this.getCache();
		if(cache instanceof InMemoryMapCache){
			initializeCacheFromDB(targets);
		}
	}
	
	private void initializeCacheFromDB(List<String> targets){
		try{
			if(!DBManager.getInstance().isEnabled()){
				LOG.INFO(this,"Skip cache initialization, as db is not enabled in this environment");
				return;
			}
			final StorageManager dbStorage = StorageFactory.createStorageManager();
			int groupSize = 5;
			String parallelGroup = "insert_group_";
			Map<String, List<String>> groups = null;
			if(null == targets){
				groups = DBStorageManager.groupQuery(groupSize);
			}else{
				groups = new HashMap<>();
				int avgCount = targets.size() / groupSize;
				if(avgCount==0) {
					avgCount = 1;
				}
				int curIndex = 0;
				for(int i = 0 ; i < targets.size() ; i++){
					if(i/avgCount == curIndex){
						String groupName = parallelGroup+curIndex;
						if(groups.containsKey(groupName)){
							groups.get(groupName).add(targets.get(i));
						}else{
							List<String> tmpTargets = new ArrayList<>();
							tmpTargets.add(targets.get(i));
							groups.put(groupName, tmpTargets);
						}
					}else{
						curIndex+=1;
						String groupName = parallelGroup+curIndex;
						if(groups.containsKey(groupName)){
							groups.get(groupName).add(targets.get(i));
						}else{
							List<String> tmpTargets = new ArrayList<>();
							tmpTargets.add(targets.get(i));
							groups.put(groupName, tmpTargets);
						}
					}
				}
			}
			
			ExecutorService executorService = PaasContext.newBlockingThreadPool(groupSize, 2000);
			List<Future<Integer>> futures = new ArrayList<>();
			for(final Map.Entry<String, List<String>> entry : groups.entrySet()){
				Future<Integer> future = executorService.submit(new Callable<Integer>() {
					@Override
					public Integer call() throws Exception {
						List<String> assetids = entry.getValue();
						List<Entity> cachedEntities = dbStorage.getListFromCache(assetids,dbTableName);
						for(Entity cachedEntity : cachedEntities){
							cache.cache(cachedEntity.getName(),cachedEntity);
						}
						return cachedEntities.size();
					}
				});
				futures.add(future);
			}
			executorService.shutdown();
			int retrievedEntities=0;
			for(Future<Integer> nbOfEntities : futures){
				try {
					retrievedEntities+=nbOfEntities.get(5, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, e,"parallel loading from in memory cache error");
				}
			}
			LOG.INFO(this,"Cache initialized, retrieved "+retrievedEntities+" entities from DB");

		}catch (Exception ex){
			LOG.ERROR(InMemoryMapCache.class,"Error occured during the initialization of cache from DB");
		}
	}

	@Override
	public Entity internalCache(Entity crEntity){
		if(null != crEntity){
			Entity prEntity  = null;
			String assetid = crEntity.getName();
		    Entity cachedMetricsEntity = getAssetCacheMetric(assetid);
			if(null == cachedMetricsEntity){
				cachedMetricsEntity = new Entity("metrics", "metrics", assetid);
				//crEntity = consolidateSensorMetrics(prEntity, crEntity, MetricType.SENSOR_METRIC);
			}else if(cachedMetricsEntity.hasSingleChild(METRICS_PREVIOUS) && cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
				prEntity = cachedMetricsEntity.getSingleChild(METRICS_PREVIOUS);
				prEntity = consolidateSensorMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), MetricType.SENSOR_METRIC);
			}else if(cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
				prEntity = consolidateSensorMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), MetricType.SENSOR_METRIC);
			}
			cachedMetricsEntity.removeAllChildren();
			if(null != prEntity){
				cachedMetricsEntity.addChild(METRICS_PREVIOUS, prEntity);
			}
			cachedMetricsEntity.addChild(METRICS_CURRENT, crEntity);
			LOG.DEBUG(this, "internal encapsulation for asset cache "+crEntity.getName());
			generateAssetAlerts(assetid,cachedMetricsEntity);
			return cachedMetricsEntity;
			
		}
		return null;
	}

	@Override
	public List<Entity> internalBatchCache(List<Entity> metricsList) {
		Map<String, Entity> metrcsMap = new HashMap<>();
		for(Entity mEntity : metricsList){
			metrcsMap.put(mEntity.getName(), mEntity);
		}
		Map<String, Entity> cachedMetrics = getListAssetCacheMetric(new ArrayList<>(metrcsMap.keySet()));
		Set<String> assets = metrcsMap.keySet();
		List<Entity> cacheableMetricsList = new ArrayList<>();
		if(null != cachedMetrics){
			for(String assetid : assets){
				Entity cachedMetricsEntity = null;
				Entity prEntity  = null;
				Entity crEntity = metrcsMap.get(assetid);
				if(cachedMetrics.containsKey(assetid)){
					cachedMetricsEntity = cachedMetrics.get(assetid);
					if(cachedMetricsEntity.hasSingleChild(METRICS_PREVIOUS) && cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
						LOG.DEBUG(this, "both pre and cur found for asset "+assetid);
						prEntity = cachedMetricsEntity.getSingleChild(METRICS_PREVIOUS);
						prEntity = consolidateSensorMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), MetricType.SENSOR_METRIC);
					}else if(cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
						LOG.DEBUG(this, "only cur found for asset "+assetid);
						prEntity = consolidateSensorMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), MetricType.SENSOR_METRIC);
					}else{
						LOG.DEBUG(this, "no pre and cur metrics found for asset "+assetid);
						cachedMetricsEntity = new Entity("metrics", "metrics", assetid);
						crEntity = consolidateSensorMetrics(prEntity, crEntity, MetricType.SENSOR_METRIC);
					}
				}else{
					LOG.DEBUG(this, "no metrics found for asset "+assetid);
					cachedMetricsEntity = new Entity("metrics", "metrics", assetid);
					crEntity = consolidateSensorMetrics(prEntity, crEntity, MetricType.SENSOR_METRIC);
				}
				cachedMetricsEntity.removeAllChildren();
				if(null != prEntity){
					cachedMetricsEntity.addChild(METRICS_PREVIOUS, prEntity);
				}
				cachedMetricsEntity.addChild(METRICS_CURRENT, crEntity);
				LOG.DEBUG(this, "batch - internal encapsulation for asset cache "+crEntity.getName());
				generateAssetAlerts(assetid,cachedMetricsEntity);
				cacheableMetricsList.add(cachedMetricsEntity);
			}
		}
		return cacheableMetricsList;
	}
	
	
	public Entity getAssetCacheMetric(String assetid){
		Entity cachedEntity =  getAssetCache(assetid);
		if(null != cachedEntity){
			LOG.DEBUG(this, "loaded metrics \n :"+cachedEntity.expand());
			Entity metricEntity = new Entity(cachedEntity.getService(), cachedEntity.getType(), cachedEntity.getName());
			metricEntity.addChild(MetricConstants.METRICS_PREVIOUS, cachedEntity.getSingleChild(MetricConstants.METRICS_PREVIOUS));
			metricEntity.addChild(MetricConstants.METRICS_CURRENT, cachedEntity.getSingleChild(MetricConstants.METRICS_CURRENT));
			return metricEntity;
		}
		return null;
	}

	
	public Map<String, Entity>  getListAssetCacheMetric(List<String> assets) {
		
		Map<String, Entity> metricsMap = new HashMap<>();
		List<Entity> cachedList = getListAssetCache(assets);
		if(null != cachedList){
			for(Entity cEntity : cachedList){
				Entity metricEntity = new Entity(cEntity.getService(), cEntity.getType(), cEntity.getName());
				metricEntity.addChild(MetricConstants.METRICS_PREVIOUS, cEntity.getSingleChild(MetricConstants.METRICS_PREVIOUS));
				metricEntity.addChild(MetricConstants.METRICS_CURRENT, cEntity.getSingleChild(MetricConstants.METRICS_CURRENT));
				metricsMap.put(cEntity.getName(), cEntity);
			}
		}
		return metricsMap;
	
	}
	/***
	 * generate alerts based on collected metrics
	 * @param assetid
	 * @param metricsEntity
	 */
	private void generateAssetAlerts(String assetid,Entity metricsEntity) {
		Map<String, Alert> resultMap = alertMap(assetid);
		List<Alert> alerts = new ArrayList<>();
		if(null != metricsEntity){
			LOG.DEBUG(this, "start to generate alerts for asset "+assetid);
			Entity prEntity = metricsEntity.getSingleChild(METRICS_PREVIOUS);
			Entity crEntity = metricsEntity.getSingleChild(METRICS_CURRENT);
			generateAlert(assetid, prEntity, crEntity,resultMap,metricsEntity);
			alerts.addAll(resultMap.values());
			for(Alert alert :alerts){
				metricsEntity.set(alert.alertName(), alert.alertStatus());
			}
			LOG.DEBUG(this, "alerted entity \n"+metricsEntity.expand());
		}
	}
	
	
	/**
	 * metrics process
	 * @param prEntity
	 * @param crEntity
	 * @param metricType
	 * @return
	 */
	private Entity consolidateSensorMetrics(Entity prEntity,Entity crEntity, MetricType metricType){
		LOG.DEBUG(SensorCache.class, "consolidate previous metric and current metric in which disregard 'ns' metric.");
		String cp = metricType.getType();
		JsonParser jsonParser = new JsonParser();
		try {
			List<String> allowItems = metricType.getItems();
			JsonObject crCpJsonObject = null;
			JsonObject crCpTotalDetails = null;
			JsonObject prCpJsonObject = null;
			if(StringUtils.equalsIgnoreCase(crEntity.get(cp+SensorCollector.RETRIEVED_FLAG), "true")){
				crCpJsonObject = jsonParser.parse(crEntity.get(cp)).getAsJsonObject();
				if(null != prEntity && StringUtils.equalsIgnoreCase(prEntity.get(cp+SensorCollector.RETRIEVED_FLAG), "true")){
					prCpJsonObject = jsonParser.parse(prEntity.get(cp)).getAsJsonObject();
				}
				if(crCpJsonObject.has(cp+SensorCollector.COMPONENT_TOTAL_METRICS)){
					crCpTotalDetails = crCpJsonObject.get(cp+SensorCollector.COMPONENT_TOTAL_METRICS).getAsJsonObject();
					LOG.DEBUG(SensorCache.class, "current total metrics: \n"+crCpTotalDetails.toString());
				}
				JsonObject compactPrJsonObject = new JsonObject();
				
				for(String item : allowItems){
					JsonArray compactMetricsArray = new JsonArray();
					JsonArray itemMetricsArray = null;
					if(null == prCpJsonObject){
						if(crCpJsonObject.has(item)){
							LOG.DEBUG(SensorCache.class, "ONLY current : compact  metric without 'ns' value");
							itemMetricsArray = crCpJsonObject.get(item).getAsJsonArray();
							for(JsonElement itElement : itemMetricsArray){
								JsonObject itJsonObject =  itElement.getAsJsonObject();
								String status = itJsonObject.get("status").getAsString();
								String value = itJsonObject.get("value").getAsString();
								status = remappingStatus(status,item, value);
								if(StringUtils.equalsIgnoreCase(status, "ok")){
									compactMetricsArray.add(itJsonObject);
								}else{
									LOG.DEBUG(SensorCache.class, "sensor status for current metric is "+status+", should be compacted "+item);
								}
							}
						}
					}else {
						if(prCpJsonObject.has(item) && crCpJsonObject.has(item) ){
							LOG.DEBUG(SensorCache.class, "both pre and cur contains item "+item);
							if(null != crCpTotalDetails){
								itemMetricsArray = prCpJsonObject.get(item).getAsJsonArray();
								JsonObject crItemDetails = crCpTotalDetails.getAsJsonObject(item);
								for(JsonElement itElement : itemMetricsArray){
									JsonObject itJsonObject =  itElement.getAsJsonObject();
									String name = itJsonObject.get("name").getAsString();
									String status = itJsonObject.get("status").getAsString();
									String oldvalue = itJsonObject.get("value").getAsString();
									status = remappingStatus(status,item, oldvalue);
									if(StringUtils.isBlank(name)){
										continue;
									}
									if(StringUtils.equalsIgnoreCase(status, "ok")){
										if(null != crItemDetails && crItemDetails.has(name)){
											JsonObject itemJsonObject = crItemDetails.getAsJsonObject(name);
											String curStatus = itemJsonObject.get("status").getAsString();
											if(StringUtils.equalsIgnoreCase(curStatus, "ok")){
												LOG.DEBUG(SensorCache.class,"update value for metric "+name);
												String value = itemJsonObject.get("value").getAsString();
												itJsonObject.addProperty("value", value);
												if(itemJsonObject.has("checkTime")){
													//update the checkTime for individual item
													itJsonObject.addProperty("checkTime", itemJsonObject.get("checkTime").getAsString());
												}
											}
											LOG.DEBUG(SensorCache.class,"remove compared sensor "+name);
											crItemDetails.remove(name);
										}
										compactMetricsArray.add(itJsonObject);
									}else{
										LOG.DEBUG(SensorCache.class, "sensor status for previous metric "+status+", should be compacted "+item);
									}
								}
								if(!crItemDetails.entrySet().isEmpty()){
									for(Map.Entry<String, JsonElement> crItemEntry : crItemDetails.entrySet()){
										JsonObject detail = crItemEntry.getValue().getAsJsonObject();
										if(StringUtils.equalsIgnoreCase(detail.get("status").getAsString(), "ok")){
											LOG.DEBUG(SensorCache.class, "add current metric with 'ok' status "+detail.get("name").getAsString());
											compactMetricsArray.add(detail);
										}
									}
								}
							}
						}else if(crCpJsonObject.has(item)){
							LOG.DEBUG(SensorCache.class, "ONLY cur contains item "+item);
							itemMetricsArray = crCpJsonObject.get(item).getAsJsonArray();
							for(JsonElement itElement : itemMetricsArray){
								JsonObject itJsonObject =  itElement.getAsJsonObject();
								String status = itJsonObject.get("status").getAsString();
								if(StringUtils.equalsIgnoreCase(status, "ok")){
									compactMetricsArray.add(itJsonObject);
								}else{
									LOG.DEBUG(SensorCache.class, "sensor status for current metric is "+status+", should be compacted "+item);
								}
							}
						}else if(prCpJsonObject.has(item)){
							LOG.DEBUG(SensorCache.class, "ONLY pre contains ,keep pre compact result "+item);
							JsonArray prMetricsArray = prCpJsonObject.get(item).getAsJsonArray();
							for(JsonElement prJsonElement : prMetricsArray){
								JsonObject prMetricJsonObject = prJsonElement.getAsJsonObject();
								String status = prMetricJsonObject.get("status").getAsString();
								String value = prMetricJsonObject.get("value").getAsString();
								status = remappingStatus(status,item, value);
								if(StringUtils.equalsIgnoreCase(status, "ok")){
									compactMetricsArray.add(prJsonElement);
								}
							}
//							compactMetricsArray =  prCpJsonObject.get(item).getAsJsonArray();
						}
					}
					if(compactMetricsArray.size() != 0){
						LOG.DEBUG(SensorCache.class, "add compacted metric for item "+item);
						compactPrJsonObject.add(item, compactMetricsArray);
					}
				}
				if(null != prEntity){
					LOG.DEBUG(SensorCache.class, "consolidate into pre");
					prEntity.set(cp, compactPrJsonObject.toString());
					prEntity.set(cp+SensorCollector.RETRIEVED_FLAG, "true");
				}else {
					LOG.DEBUG(SensorCache.class, String.format("consolidated into cur  %s ",crEntity.getName()));
					crEntity.set(cp, compactPrJsonObject.toString());
				}
				
			}
		} catch (Exception ignore) {
			StringWriter sWriter = new StringWriter();
        	PrintWriter printWriter = new PrintWriter(sWriter);
        	StringBuffer swBuffer = sWriter.getBuffer();
        	ignore.printStackTrace(printWriter);
        	swBuffer.append("\n");
			LOG.ERROR(SensorCache.class, "compact error "+swBuffer.toString());
		}
	
		if(null != prEntity){
			return prEntity;
		}
		return crEntity;
	}

	/***
	 * remapping sensor status
	 * @param item
	 * @param value
	 * @return
	 */
	private String remappingStatus(String originalStatus,String item,String value){
		
		String status = originalStatus;
		
		//sensor data calibration
		if(StringUtils.equalsIgnoreCase(item, "PSU")){
			if(StringUtils.containsIgnoreCase(value, "failure") || StringUtils.containsIgnoreCase(value, "Error")){
				status = MetricConstants.METRICS_ERROR;
			}
		}else if(StringUtils.equalsIgnoreCase(item, "HDD")){
			if(StringUtils.containsIgnoreCase(value, "Fault") || StringUtils.containsIgnoreCase(value, "Failed") 
					|| StringUtils.containsIgnoreCase(value, "Critical")|| StringUtils.containsIgnoreCase(value, "Failure")
					|| StringUtils.containsIgnoreCase(value, "Aborted")){
				status = MetricConstants.METRICS_ERROR;
			}
		}else if(StringUtils.equalsIgnoreCase(item, "CPU")){
			if(StringUtils.containsIgnoreCase(value, "critical") || StringUtils.containsIgnoreCase(value, "Non-recoverable")){
				status = MetricConstants.METRICS_ERROR;
			}
		}else if(StringUtils.equalsIgnoreCase(item, "Memory")){
			if(StringUtils.containsIgnoreCase(value, "Uncorrectable") || StringUtils.containsIgnoreCase(value, "Failed") || StringUtils.containsIgnoreCase(value, "Error")){
				status = MetricConstants.METRICS_ERROR;
			}
		}
		
		LOG.DEBUG(this, "re-mapping sensor status :" +originalStatus +" -> "+status);
		
		return status;
	}
	private void generateAlert(String assetid, Entity prEntity,Entity crEntity,Map<String, Alert> alerts,Entity cachedEntity){
		JsonParser jsonParser = new JsonParser();
		LOG.DEBUG(SensorCache.class, "alert metric "+crEntity.getName());
		String cp = getType();
		try {
			List<String> allowItems = getAlertItem();
			JsonObject crCpJsonObject = null;
			JsonObject crCpTotalDetails = null;
			JsonObject prCpJsonObject = null;
			
			
			if(null != prEntity && StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "false")){
				if(prEntity.contains(cp)){
					prEntity.set(cp+RETRIEVED_FLAG, "true");
				}
			}
//			if(null != prEntity){
//				
//				if(StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "true") && StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")){
//					prCpJsonObject = jsonParser.parse(prEntity.get(cp)).getAsJsonObject();
//					crCpJsonObject = jsonParser.parse(crEntity.get(cp)).getAsJsonObject();
//					crCpTotalDetails = crCpJsonObject.get(cp+COMPONENT_TOTAL_METRICS).getAsJsonObject();
//					LOG.DEBUG(SensorCache.class, "check alert: current total metrics: \n"+crCpTotalDetails.toString());
//					for(Map.Entry<String, JsonElement> entry : prCpJsonObject.entrySet()){
//						String item = entry.getKey();
//						try {
//							if(StringUtils.equalsIgnoreCase(item, cp+COMPONENT_TOTAL_METRICS)) continue;
//							String needAlert = "false";
//							LOG.DEBUG(SensorCache.class, "check alert for item "+item);
//							JsonArray itemMetricsArray = entry.getValue().getAsJsonArray();
//							JsonObject crItemDetails = null;
//							if(crCpTotalDetails.has(item)){
//								crItemDetails = crCpTotalDetails.getAsJsonObject(item);
//							}
//							for(JsonElement itElement : itemMetricsArray){
//								JsonObject individualSensorJsonItem =  itElement.getAsJsonObject();
//								String name = individualSensorJsonItem.get("name").getAsString();
//								String status = individualSensorJsonItem.get("status").getAsString();
//								String alertTime = null;
//								if(StringUtils.equalsIgnoreCase(status, "ok")){
//									
//									if((null == crItemDetails || (!crItemDetails.has(name) && !excludeNonExistingElementInItem(item, name))) && !StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())){
//										needAlert = "true";
//										if(!individualSensorJsonItem.has("alertTime")){
//											alertTime = DateUtil.format(new Date());
//										}
//										
//									} else {
//										if(crItemDetails==null || !crItemDetails.has(name)) {
//											continue;
//										}
//										JsonObject crdetail = crItemDetails.getAsJsonObject(name);
//										String value = null;
//										try {
//											value = crdetail.get("value").getAsString();
//										}catch(Exception ignore){}
//										
//										if((StringUtils.isNotBlank(crdetail.get("status").getAsString()) && !StringUtils.equalsIgnoreCase(crdetail.get("status").getAsString(), "ok") && !StringUtils.equalsIgnoreCase(crdetail.get("status").getAsString(), "ns")) || StringUtils.containsIgnoreCase(value, "Failure detected")){
//											
//											if(StringUtils.equalsIgnoreCase(crdetail.get("status").getAsString(), "ns") && (StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()) || StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName()))){
//												
//												String response = null;
//												try {
//													String assetId = prEntity.getName();
//													String rackid = StateServer.getInstance().getRack(assetId,
//															StateServer.SOURCE.DEFAULT);
//													EntityResult result = StateServer.getInstance().asset(null, assetId,
//															StateServer.SOURCE.DEFAULT);
//													Entity asset = result.getSingle();												
//													String mfg = asset.get(StateConstants.MANUFACTURER);
//													String mac = asset.get(StateConstants.MAC);
//													String ethmac = asset.get(StateConstants.ETHMAC);
//													BMC bmc = new BMC(rackid, assetId, mfg, mac, ethmac, null, null, null);
//													response = bmc.exeCommonIPMICommand("power status", 15, 2);
//												}catch(Exception ignore) {}
//										        if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is off")){
//										        	if(individualSensorJsonItem.has("alertTime")){
//														LOG.DEBUG(this, "only record when the alert  generated , so need to clean last alertTime when sensor item changes to ok");
//														individualSensorJsonItem.remove("alertTime");
//													}
//										        }else {
//										        	needAlert = "true";
//													if(!individualSensorJsonItem.has("alertTime")){
//														if(crdetail.has("checkTime")){
//															alertTime = crdetail.get("checkTime").getAsString();
//														}else{
//															alertTime = DateUtil.format(new Date());
//														}
//													}
//										        }
//														 
//											}else {
//												needAlert = "true";
//												if(!individualSensorJsonItem.has("alertTime")){
//													if(crdetail.has("checkTime")){
//														alertTime = crdetail.get("checkTime").getAsString();
//													}else{
//														alertTime = DateUtil.format(new Date());
//													}
//												}
//											}
//											
//										}else{
//											if(individualSensorJsonItem.has("alertTime")){
//												LOG.DEBUG(this, "only record when the alert generated, so need to clean last alertTime when sensor item changes to ok");
//												individualSensorJsonItem.remove("alertTime");
//											}
//											/*LOG.DEBUG(this, "update the checkTime when sensor item changes to ok");
//											String checkTime = null;
//											if(crdetail.has("checkTime")){
//												checkTime = crdetail.get("checkTime").getAsString();
//											}else{
//												checkTime = DateUtil.format(new Date());
//											}
//											individualSensorJsonItem.addProperty("checkTime", checkTime);*/
//										}
//									}
//								}
//								if(StringUtils.isNotBlank(alertTime)){
//									individualSensorJsonItem.addProperty("alertTime", alertTime);
//								}
//							}
//							Alert alert = alerts.get(item);
//							alert.setAlertStatus(needAlert);
//							if(null != allowItems && allowItems.size() >0){
//								allowItems.remove(item);
//							}
//						} catch (Exception e) {
//							LOG.ERROR(SensorCache.class, "determine alert of item "+item+" for cp "+cp+" of asset "+prEntity.getName()+" error "+e.getMessage());
//						}
//					}
//					prEntity.set(cp, prCpJsonObject.toString());
//				}else if(StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "true") && !StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")){
//					if(null != allowItems && allowItems.size() >0){
//						for(String itm : allowItems){
//							alerts.get(itm).setAlertStatus("true");
//						}
//						allowItems.clear();
//					}
//					//update alert time for all the sensor items
//					try {
//						prCpJsonObject = jsonParser.parse(prEntity.get(cp)).getAsJsonObject();
//						if(null != prCpJsonObject){
//							for(Map.Entry<String, JsonElement> entry : prCpJsonObject.entrySet()){
//								String item = entry.getKey();
//								if(StringUtils.equalsIgnoreCase(item, cp+COMPONENT_TOTAL_METRICS)) continue;
//								JsonArray itemMetricsArray = entry.getValue().getAsJsonArray();
//								if(null != itemMetricsArray){
//									for(JsonElement itElement : itemMetricsArray){
//										try {
//											JsonObject individualSensorJsonItem = itElement.getAsJsonObject();
//											if(!individualSensorJsonItem.has("alertTime")){
//												individualSensorJsonItem.addProperty("alertTime", DateUtil.format(new Date()));
//											}
//										} catch (Exception ignore) {}
//										
//									}
//								}
//								
//							}
//							prEntity.set(cp, prCpJsonObject.toString());
//						}
//					} catch (Exception e) {
//						LOG.ERROR(this, e, "error occurred when update alert time for indiviual sensor item");
//					}
//					
//					
//				}
//				
//			}
			
			
			try {
				if(StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")) {
					crCpJsonObject = jsonParser.parse(crEntity.get(cp)).getAsJsonObject();
					LOG.DEBUG(this, "origin alert item>>>"+crEntity.getName()+">>>"+crCpJsonObject.toString());
					Boolean powedoff = null;
					BMCFade bfFade = null;
					boolean checkPass = false;
					String optionString = "";
					ArrayList<String> optionList = new ArrayList<String>();
					if(crCpJsonObject!=null) {
						for(Map.Entry<String, JsonElement> entry : crCpJsonObject.entrySet()){
							String item = entry.getKey();
							//if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())){
								if(alerts.get(item)==null || alerts.get(item).isAlert()) {
									continue;
								}
								String needAlert = "false";
								JsonArray itemMetricsArray = entry.getValue().getAsJsonArray();
								
								
								
								
								for(JsonElement itElement : itemMetricsArray){
									JsonObject individualSensorJsonItem =  itElement.getAsJsonObject();
									String status = individualSensorJsonItem.get("status").getAsString();									
									String value = null;
									String name = null;
									String nameA = null;
									try {
										name = individualSensorJsonItem.get("name").getAsString();
										if(StringUtils.isNotBlank(name)) {
											int s = name.indexOf("(");
											int e = name.indexOf(")");
											if(s>0 && e>s) {
												nameA = name.substring(s+1, e);
											}
										}
										if(StringUtils.isBlank(nameA)) {
											nameA = name;
										}
									}catch(Exception ignore){}
									try {
										value = individualSensorJsonItem.get("value").getAsString();
									}catch(Exception ignore){}
									boolean psuVoutSensor = StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())
											&& StringUtils.endsWithIgnoreCase(nameA, "_VOUT");
									String configuredSensorName = psuVoutSensor
											? StringUtils.removeEndIgnoreCase(nameA, "_VOUT") + "_Status" : nameA;
									
									if((StringUtils.isNotBlank(status) && !StringUtils.equalsIgnoreCase(status.trim(), "ok") && !StringUtils.equalsIgnoreCase(status, "ns")) 
											|| (StringUtils.equalsIgnoreCase(status, "ns") && StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())) 
											|| (StringUtils.containsIgnoreCase(value, "Failure detected")) 
											|| (psuVoutSensor && isZeroVoltage(value))
											|| (StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()) && !psuVoutSensor && StringUtils.isNotBlank(value) && !StringUtils.endsWithIgnoreCase(value.trim(), "Presence detected"))){
										if(powedoff==null) {
											powedoff = false;
											try {
												
													String rackid = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
													EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
										            Entity asset = result.getSingle();

										            try {
														String sku = asset.get("sku");
											            Entity skuconfig = SKUHelper.getSkuSensorConfiguration(sku);
											            List<Entity> componEntities = skuconfig.getChildren("ComponentConfigurations");
														if(null != componEntities && componEntities.size()!=0){
															for(Entity comp : componEntities){
																if(StringUtils.equalsIgnoreCase(comp.get("component"),"PSU")) {
																	List<Entity> cpDetails = comp.getChildren("configurationDetails");
																	if(null != cpDetails && cpDetails.size()!=0){
																		for (Entity it : cpDetails) {
																			String option = it.get("value");
																			if(StringUtils.isNotBlank(option)) {
																				optionList.add(option);
																			}
																		}
																	}
																}
															}
														}
														
														if(optionList.size()==1) {
															optionString = optionList.get(0);
														}else if(optionList.size()>1){
															optionString = optionList.get(optionList.size()-1);
															for(JsonElement it : itemMetricsArray){
																JsonObject itObj =  it.getAsJsonObject();
																String status1 = itObj.get("status").getAsString();									
																String value1 = null;
																String name1 = null;
																try {
																	name1 = itObj.get("name").getAsString();
																	int s = name1.indexOf("(");
																	int e = name1.indexOf(")");
																	if(s>0 && e>s) {
																		name1 = name1.substring(s+1, e);
																	}
																}catch(Exception ignore){}
																try {
																	value1 = itObj.get("value").getAsString();
													}catch(Exception ignore){}
																
																if((StringUtils.isNotBlank(status1) && !StringUtils.equalsIgnoreCase(status1, "ns")) || (StringUtils.isNotBlank(value1) && !StringUtils.endsWithIgnoreCase(value1.trim(), "Presence detected"))){
																	for (String op: optionList) {
																		if(StringUtils.containsIgnoreCase(op, name1)) {
																			optionString = op;
																		}
																	}
																}
															}
														}
										            }catch(Exception ignore) {}
										            
										            if (StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())){
											        	BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
																asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
											        	String response = bmc.exeCommonIPMICommand("power status", 15, 1);	
											        	LOG.INFO(this, assetid + " psu check powerstatus check for "+assetid+" response: " + response);
											            if(StringUtils.containsIgnoreCase(response, "power is off")){														
											            	powedoff = true;
											            }
										            }
												
											}catch(Exception ignore) {}
										}
										
										////////////////////////////
										if (StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()) && !psuVoutSensor && StringUtils.equalsIgnoreCase(status, "ns") && !powedoff && StringUtils.containsIgnoreCase(optionString, configuredSensorName)){
											if(checkPass) {													
												continue;
											}
											BMCCommandList commandList = null;
											try {
												if(bfFade==null) {
													bfFade = HeatMapUtil.loadAssetBMC(assetid);
												}
												BufferedReader reader = null;
												commandList = new BMCCommandList().add(new BMCCommand.BMCSensorItemCheckCommand(bfFade, SENSOR.PSU.getCode()));
												
												for(int i=0; i<20; i++) { 
													try {												
														reader = commandList.excute();												
														String tmp = null;
														while((tmp = reader.readLine()) != null) {
															if(StringUtils.containsIgnoreCase(tmp, nameA) && StringUtils.containsIgnoreCase(tmp, "ok")){
																LOG.INFO(this, "psu alert ns retry passed " +assetid+ ">>>"+name+">>>"+tmp);
																checkPass = true;
																break;
															}
														}
													} catch (Exception e) {
														LOG.INFO(this, "psu alert ns retry failed " +assetid+ ">>>"+name+">>>"+e.getMessage());												
													} finally {
														if (reader != null) {
											                try {
											                	reader.close();
											                } catch (Exception oe) {}
											            }
													}
													Thread.sleep(30*1000);
												}
												commandList.close();
												if(checkPass) {													
													continue;
												}else {
													LOG.INFO(this, "psu alert ns retry failed " +assetid+ ">>>"+name+">>>in 10 minutes");
												}
											} catch (Exception ignore) {
											} finally {
												if (null != commandList) {
													commandList.close();
												}												
											}
											
										}
										///////////////////////////////
										
										
										if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName()) && StringUtils.equalsIgnoreCase(status, "er")) {
											//treat 'er' as 'ns' on Battery sensor
										}else if (StringUtils.equalsIgnoreCase(status, "ok") && !StringUtils.containsIgnoreCase(value, "Failure detected") && !(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()))){
											
										}else if (StringUtils.equalsIgnoreCase(status, "ns") && !(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()))){
											
										}else if (StringUtils.equalsIgnoreCase(status, "ns") && powedoff){
											
										}else if (powedoff && StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())){
											
										}else if (StringUtils.equalsIgnoreCase(status, "ns") && !StringUtils.containsIgnoreCase(optionString, configuredSensorName)){
											if(StringUtils.isBlank(optionString)) {
												LOG.DEBUG(this, assetid + " psu sensor definition is empty");
											}else{
												LOG.DEBUG(this, assetid + " psu sensor definition skipped>>>"+nameA+">>>"+optionString);
											}
											
										}else if (StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()) && !StringUtils.containsIgnoreCase(optionString, configuredSensorName)){
											if(StringUtils.isBlank(optionString)) {
												LOG.DEBUG(this, assetid + " psu sensor definition is empty");
											}else{
												LOG.DEBUG(this, assetid + " psu sensor definition skipped>>>"+nameA+">>>"+optionString);
											}
											
										}else if (StringUtils.equalsIgnoreCase(status, "ok") && !StringUtils.containsIgnoreCase(value, "Failure detected") && (!StringUtils.containsIgnoreCase(optionString, configuredSensorName))){
											
										}else {
											
											boolean skipAlert = false;
											try {
												if(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName()) && StringUtils.isNotBlank(name) && prEntity!=null && StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "true")){
													prCpJsonObject = jsonParser.parse(prEntity.get(cp)).getAsJsonObject();
													JsonArray prItemMetricsArray = prCpJsonObject.get(item).getAsJsonArray();
													for(JsonElement prItElement : prItemMetricsArray){
														JsonObject prIndividualSensorJsonItem =  prItElement.getAsJsonObject();
														String prName = prIndividualSensorJsonItem.get("name").getAsString();
														String prStatus = prIndividualSensorJsonItem.get("status").getAsString();
														if(StringUtils.equalsIgnoreCase(prName, name)) {
															if(StringUtils.equalsIgnoreCase(prStatus, "ok") && prIndividualSensorJsonItem.has("checkTime")
																	&& !PSUSensorUtil.isDefinitiveFailure(nameA, value)){
																String prCheckTime = prIndividualSensorJsonItem.get("checkTime").getAsString();
																Date prCheckDate = DateUtil.parse(prCheckTime);
																Calendar calendar = Calendar.getInstance();
																int timeDelta = PaasContext.getIntProperty("heatmap.faultyalerts.time.discrepancy", 24);
																calendar.add(Calendar.HOUR_OF_DAY, -timeDelta);
																if(prCheckDate.after(calendar.getTime())) {
																	skipAlert = true;
																	LOG.INFO(this, "PSU alert skip detected>>>"+crEntity.getName()+">>>"+name);
																}else {
																	LOG.INFO(this, "PSU alert skip checked>>>"+crEntity.getName()+">>>"+name);
																}
															}
														}
													}
												}
											}catch(Exception ignore) {}
											
											if(!skipAlert) {
												needAlert = "true";
												String alertTime = null;
												if(!individualSensorJsonItem.has("alertTime")){
													if(individualSensorJsonItem.has("checkTime") && StringUtils.isNotBlank(individualSensorJsonItem.get("checkTime").getAsString())){
														alertTime = individualSensorJsonItem.get("checkTime").getAsString();
													}else{
														alertTime = DateUtil.format(new Date());
													}
													individualSensorJsonItem.addProperty("alertTime", alertTime);
												}
											}
											
											
										}
									}
								}
								Alert alert = alerts.get(item);
								alert.setAlertStatus(needAlert);
								if(null != allowItems && allowItems.contains(item)){
									allowItems.remove(item);
								}
							//}
						}
						LOG.DEBUG(this, "origin alert item>>>2>>>"+crEntity.getName()+">>>"+crCpJsonObject.toString());
						crEntity.set(cp, crCpJsonObject.toString());
					}
					
				}
			}catch(Exception e) {
				LOG.ERROR(this, e, "error occurred when do current entity alert");
			}
			
			
			
			
			if(null != allowItems && allowItems.size() >0){
				for(String itm : allowItems){
					alerts.get(itm).setAlertStatus("unknow");
				}
			}
			
			
//			if(StringUtils.equalsIgnoreCase(MetricType.SENSOR_METRIC.toString(), cp) && crEntity!=null && StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")){
//				crCpJsonObject = jsonParser.parse(crEntity.get(cp)).getAsJsonObject();
//				crCpTotalDetails = crCpJsonObject.get(cp+COMPONENT_TOTAL_METRICS).getAsJsonObject();
//				LOG.INFO(SensorCache.class, "check sensor alert: current total metrics: \n"+crCpTotalDetails.toString());
//				for(Map.Entry<String, JsonElement> entry : crCpJsonObject.entrySet()){
//					String item = entry.getKey();
//					if(!StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())) {
//						continue;
//					}
//					Alert alert = alerts.get(item);
//					if(alert.isAlert()) {
//						continue;
//					}
//					try {
//						if(StringUtils.equalsIgnoreCase(item, cp+COMPONENT_TOTAL_METRICS)) continue;
//						String needAlert = "false";
//						LOG.INFO(SensorCache.class, "check sensor alert for item "+item);
//						JsonArray itemMetricsArray = entry.getValue().getAsJsonArray();
//						
//						for(JsonElement itElement : itemMetricsArray){
//							JsonObject individualSensorJsonItem =  itElement.getAsJsonObject();
//							//String name = individualSensorJsonItem.get("name").getAsString();
//							String status = individualSensorJsonItem.get("status").getAsString();
//							if(StringUtils.equalsIgnoreCase(status, "err")){
//								needAlert = "true";
//								if(!individualSensorJsonItem.has("alertTime")){
//									String alertTime = DateUtil.format(new Date());
//									individualSensorJsonItem.addProperty("alertTime", alertTime);
//								}
//							}
//						}
//						
//						alert.setAlertStatus(needAlert);
//						
//					} catch (Exception e) {
//						LOG.ERROR(SensorCache.class, "determine alert of item "+item+" for cp "+cp+" of asset "+prEntity.getName()+" error "+e.getMessage());
//					}
//				}
//			}
			
		} catch (Exception ignore) {
			StringWriter sWriter = new StringWriter();
        	PrintWriter printWriter = new PrintWriter(sWriter);
        	StringBuffer swBuffer = sWriter.getBuffer();
        	ignore.printStackTrace(printWriter);
        	swBuffer.append("\n");
			LOG.ERROR(SensorCache.class, "determine alert error "+swBuffer.toString());
		}
		
	}
	
	private boolean excludeNonExistingElementInItem(String item, String element) {
		if(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())) {
			if(StringUtils.containsIgnoreCase(element, "PSU 2 Status") || StringUtils.containsIgnoreCase(element, "PSU 1 Status")) return true;
			
		}
		return false;
		
	}
	
	private Map<String, Alert> alertMap(String assetid){
		Map<String, Alert> alertMap = new HashMap<>();
		List<String> items = getAlertItem();
		for(String item : items){
			alertMap.put(item, new SensorAlert(assetid,item));
		}
		return alertMap;
	}

	private List<String> getAlertItem(){
		return SENSOR.getAlertItemlist();
	}

	@Override
	public String getInfo() {
		return INFO;
	}


	@Override
	public boolean enabled() {
		return true;
	}

	
}
