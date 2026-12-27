package com.ebay.cloud.reparo.heatmap.deprecate;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hazelcast.map.IMap;

@Deprecated
public class HeatMapMetricsCheckHelper {

	@SuppressWarnings("unchecked")
	private static final IMap<String,Entity> MAP = CacheManager.getInstance()
			.getMap(CacheManager.CACHE_HEATMAP_METRICS);
	private static final Integer GROUP_COUNT = 400;
	private static final String GROUP_PREFIX = "parallel_group_";
	
	public static final String METRICS_CURRENT = "current";
	public static final String METRICS_PREVIOUS = "previous";
	public static final String METRICS_NEED_ALERT = ".needalert";
	
	public static final String RETRIEVED_FLAG = "_retrieved";
	public static final String COMPONENT_TOTAL_METRICS = "_totalmetrics";
	private static final AtomicInteger atomicInteger = new AtomicInteger(0);
	
	public static void metricsCheckBatch(List<BMCFade> assets){
		if(null == assets || assets.isEmpty()) return;
		final int size = assets.size();
		Map<String, List<BMCFade>> groups = new HashMap<>();
		
		for(int index = 0; index < size; index++){
			String group = GROUP_PREFIX+index%GROUP_COUNT;
			List<BMCFade> tmpList = null;
			if(groups.containsKey(group)){
				tmpList = groups.get(group);
			}else{
				tmpList = new ArrayList<>();
			}
			tmpList.add(assets.get(index));
			groups.put(group, tmpList);
		}
		LOG.DEBUG(HeatMapMetricsCheckHelper.class, "group assets for parallel heatmap metrics check,group size :"+groups.size());
		final long start = System.currentTimeMillis();
		boolean initialized = HeatMapComponentCheck.init();
		final List<HeatMapComponentCheck> componentChecks = HeatMapComponentCheck.getCheckedComponents();
		final JsonParser jsonParser = new JsonParser();
		if(!initialized){
			LOG.ERROR(HeatMapMetricsCheckHelper.class, "initial metric check failure, skip metrics check");
			return;
		}
		ExecutorService executorService = PaasContext.newFixedThreadPool(410, 5000);
		for(final Map.Entry<String, List<BMCFade>> entry : groups.entrySet()){
			
			executorService.submit(new Callable<Void>() {
				@Override
				public Void call() throws Exception {
					String group = entry.getKey();
					try {
						List<BMCFade> groupAssets = entry.getValue();
						for(HeatMapComponentCheck component : HeatMapComponentCheck.values()){
							try {
								if(component.needCheck()){
									component.process(groupAssets,true);
								}
							} catch (Exception ignore) {}
							
						}
						if(null != MAP){
							LOG.INFO(HeatMapMetricsCheckHelper.class, "cache metrics data");
							for(BMCFade bFade : groupAssets){
								try {
									String key = bFade.getAssetId();
									Entity crEntity = bFade.getMetricEntity();
									Entity prEntity  = null;
									Entity cachedMetricsEntity = MAP.get(key);
									if(null == cachedMetricsEntity){
										cachedMetricsEntity = new Entity("metrics", "metrics", key);
										crEntity = consolidateMetrics(prEntity, crEntity, componentChecks, jsonParser);
									}else if(cachedMetricsEntity.hasSingleChild(METRICS_PREVIOUS) && cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
										prEntity = cachedMetricsEntity.getSingleChild(METRICS_PREVIOUS);
										prEntity = consolidateMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), componentChecks, jsonParser);
									}else if(cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
										prEntity = consolidateMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), componentChecks, jsonParser);
									}
									alertStatus(cachedMetricsEntity, prEntity, crEntity, componentChecks, jsonParser);
									MAP.set(bFade.getAssetId(), cachedMetricsEntity);
								} catch (Exception ignore) {
									LOG.ERROR(HeatMapMetricsCheckHelper.class, "compact error "+ignore.getMessage());
								}
								
							}
						}
						
						int count = atomicInteger.addAndGet(groupAssets.size());
						LOG.INFO(HeatMapMetricsCheckHelper.class, "proceeded assets count is: "+count);
						if(atomicInteger.get() == size){
							try {
								LOG.DEBUG(HeatMapMetricsCheckHelper.class, "send email when heatmap check finished");
								String content = "total num of checked asset is "+size+",take "+(System.currentTimeMillis()-start)/1000+" seconds";
								//EmailClient.getInstance().sendHTML("heatmap check notification",content, PaasContext.getProperty("email.notify.bcc", "lege@ebay.com"), null, null);
								
							} catch (Exception e) {
								LOG.ERROR(HeatMapMetricsCheckHelper.class, "send email error,"+e.getMessage());
							}finally {
								LOG.DEBUG(HeatMapMetricsCheckHelper.class, "heatmap cleanup");
								HeatMapComponentCheck.cleanup();
							}
							
						}
						
					} catch (Exception e) {
						LOG.ERROR(HeatMapMetricsCheckHelper.class, "failure to process group :"+group+",reason is "+e.getMessage());
					}
					
					return null;
				}
			});
		}
		
		try {
			LOG.DEBUG(HeatMapMetricsCheckHelper.class, "shutdown eservice");
			executorService.shutdown();
		} catch (Exception e) {
			LOG.ERROR(HeatMapMetricsCheckHelper.class, "shut down eservice error:"+e.getMessage());
		}
	}
	
	
	public static EntityResult heatMapMetricsResult() {
		EntityResult result = new EntityResult();
		try {
			
			if (null != MAP) {
				for (Map.Entry<String, Entity> entry : MAP.entrySet()) {
					result.appendResult(entry.getValue());
				}
			}
		} catch (Exception e) {
			LOG.ERROR(HeatMapMetricsCheckHelper.class, "fail to get heatmap metrics result");
		}
		return result;
	}
	
	public static Entity heatMapMetricsOfAsset(String assetid,boolean reload){
		if(reload){
			assetMetricsCheck(assetid);
		}
		if(null != MAP){
			return MAP.get(assetid);
		}
		return null;
		
	}
	
	/**
	 * 
	 * @param cachedEntity
	 * @param prEntity
	 * @param crEntity
	 * @param componentChecks
	 * @param jsonParser
	 */
	private static void alertStatus(Entity cachedEntity,Entity prEntity,Entity crEntity,List<HeatMapComponentCheck> componentChecks,JsonParser jsonParser){
		LOG.INFO(HeatMapMetricsCheckHelper.class, "alert metric "+cachedEntity.getName());
		for(HeatMapComponentCheck componentCheck: componentChecks){
			String cp = componentCheck.getComponent();
			try {
				List<String> allowItems = componentCheck.getItems();
				JsonObject crCpJsonObject = null;
				JsonObject crCpTotalDetails = null;
				JsonObject prCpJsonObject = null;
				if(null != prEntity){
					if(StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "false")){
						if(prEntity.contains(cp)){
							prEntity.set(cp+RETRIEVED_FLAG, "true");
						}
					}
					if(StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "true") && StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")){
						prCpJsonObject = jsonParser.parse(prEntity.get(cp)).getAsJsonObject();
						crCpJsonObject = jsonParser.parse(crEntity.get(cp)).getAsJsonObject();
						crCpTotalDetails = crCpJsonObject.get(cp+COMPONENT_TOTAL_METRICS).getAsJsonObject();
						LOG.INFO(HeatMapMetricsCheckHelper.class, "check alert: current total metrics: \n"+crCpTotalDetails.toString());
						for(Map.Entry<String, JsonElement> entry : prCpJsonObject.entrySet()){
							String item = entry.getKey();
							try {
								if(StringUtils.equalsIgnoreCase(item, cp+COMPONENT_TOTAL_METRICS)) continue;
								String needAlert = "false";
								LOG.INFO(HeatMapMetricsCheckHelper.class, "check alert for item "+item);
								JsonArray itemMetricsArray = entry.getValue().getAsJsonArray();
								JsonObject crItemDetails = null;
								if(crCpTotalDetails.has(item)){
									crItemDetails = crCpTotalDetails.getAsJsonObject(item);
								}
								for(JsonElement itElement : itemMetricsArray){
									JsonObject itJsonObject =  itElement.getAsJsonObject();
									String name = itJsonObject.get("name").getAsString();
									String status = itJsonObject.get("status").getAsString();
									if(StringUtils.equalsIgnoreCase(status, "ok")){
										if(null == crItemDetails || !crItemDetails.has(name)){
											needAlert = "true";
										}else {
											JsonObject detail = crItemDetails.getAsJsonObject(name);
											if(!StringUtils.equalsIgnoreCase(detail.get("status").getAsString(), "ok")){
												needAlert = "true";
											}
										}
									}
								}
								cachedEntity.set(cp+"."+item+METRICS_NEED_ALERT, needAlert);
								if(null != allowItems && allowItems.size() >0){
									allowItems.remove(item);
								}
							} catch (Exception e) {
								LOG.ERROR(HeatMapMetricsCheckHelper.class, "determine alert of item "+item+" for cp "+cp+" of asset "+prEntity.getName()+" error "+e.getMessage());
							}
						}
					}else if(StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "true") && !StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")){
						if(null != allowItems && allowItems.size() >0){
							for(String itm : allowItems){
								cachedEntity.set(cp+"."+itm+METRICS_NEED_ALERT, "true");
							}
						}
					}
					if(null != allowItems && allowItems.size() >0){
						for(String itm : allowItems){
							cachedEntity.set(cp+"."+itm+METRICS_NEED_ALERT, "unknow");
						}
					}
					cachedEntity.removeAllChildren();
					cachedEntity.addChild(METRICS_PREVIOUS, prEntity);
					cachedEntity.addChild(METRICS_CURRENT, crEntity);
				}else{
					for(String itm : allowItems){
						cachedEntity.set(cp+"."+itm+METRICS_NEED_ALERT, "unknow");
					}
					cachedEntity.removeAllChildren();
					cachedEntity.addChild(METRICS_CURRENT, crEntity);
				}
				
			} catch (Exception ignore) {
				StringWriter sWriter = new StringWriter();
	        	PrintWriter printWriter = new PrintWriter(sWriter);
	        	StringBuffer swBuffer = sWriter.getBuffer();
	        	ignore.printStackTrace(printWriter);
	        	swBuffer.append("\n");
				LOG.ERROR(HeatMapMetricsCheckHelper.class, "determine alert error "+swBuffer.toString());
			}
			
		}
	}
	/**
	 * 
	 * @param prEntity
	 * @param crEntity
	 * @param componentChecks
	 * @param jsonParser
	 */
	private static Entity consolidateMetrics(Entity prEntity,Entity crEntity,List<HeatMapComponentCheck> componentChecks,JsonParser jsonParser){
		LOG.INFO(HeatMapMetricsCheckHelper.class, "consolidate previous metric and current metric in which disregard 'ns' metric.");
		for(HeatMapComponentCheck componentCheck: componentChecks){
			String cp = componentCheck.getComponent();
			try {
				List<String> allowItems = componentCheck.getItems();
				JsonObject crCpJsonObject = null;
				JsonObject crCpTotalDetails = null;
				JsonObject prCpJsonObject = null;
				if(StringUtils.equalsIgnoreCase(crEntity.get(cp+RETRIEVED_FLAG), "true")){
					crCpJsonObject = jsonParser.parse(crEntity.get(cp)).getAsJsonObject();
					if(null != prEntity && StringUtils.equalsIgnoreCase(prEntity.get(cp+RETRIEVED_FLAG), "true") ){
						prCpJsonObject = jsonParser.parse(prEntity.get(cp)).getAsJsonObject();
					}
					if(crCpJsonObject.has(cp+COMPONENT_TOTAL_METRICS)){
						crCpTotalDetails = crCpJsonObject.get(cp+COMPONENT_TOTAL_METRICS).getAsJsonObject();
						LOG.INFO(HeatMapMetricsCheckHelper.class, "current total metrics: \n"+crCpTotalDetails.toString());
					}
					JsonObject compactPrJsonObject = new JsonObject();
					
					for(String item : allowItems){
						JsonArray compactMetricsArray = new JsonArray();
						JsonArray itemMetricsArray = null;
						if(null == prCpJsonObject){
							if(crCpJsonObject.has(item)){
								LOG.INFO(HeatMapMetricsCheckHelper.class, "ONLY current : compact  metric without 'ns' value");
								itemMetricsArray = crCpJsonObject.get(item).getAsJsonArray();
								for(JsonElement itElement : itemMetricsArray){
									JsonObject itJsonObject =  itElement.getAsJsonObject();
									String status = itJsonObject.get("status").getAsString();
									if(StringUtils.equalsIgnoreCase(status, "ok")){
										compactMetricsArray.add(itJsonObject);
									}else{
										LOG.INFO(HeatMapMetricsCheckHelper.class, "sensor status for current metric is "+status+", should be compacted "+item);
									}
								}
							}
						}else {
							if(prCpJsonObject.has(item) && crCpJsonObject.has(item) ){
								LOG.INFO(HeatMapMetricsCheckHelper.class, "both pre and cur contains item "+item);
								if(null != crCpTotalDetails){
									itemMetricsArray = prCpJsonObject.get(item).getAsJsonArray();
									JsonObject crItemDetails = crCpTotalDetails.getAsJsonObject(item);
									for(JsonElement itElement : itemMetricsArray){
										JsonObject itJsonObject =  itElement.getAsJsonObject();
										String name = itJsonObject.get("name").getAsString();
										String status = itJsonObject.get("status").getAsString();
										
										if(StringUtils.equalsIgnoreCase(status, "ok")){
											if(null != crItemDetails && crItemDetails.has(name)){
												JsonObject itemJsonObject = crItemDetails.getAsJsonObject(name);
												String curStatus = itemJsonObject.get("status").getAsString();
												if(StringUtils.equalsIgnoreCase(curStatus, "ok")){
													LOG.INFO(HeatMapMetricsCheckHelper.class,"update value for metric "+name);
													String value = itemJsonObject.get("value").getAsString();
													itJsonObject.addProperty("value", value);
												}
												LOG.INFO(HeatMapMetricsCheckHelper.class,"remove compared sensor "+name);
												crItemDetails.remove(name);
											}
											compactMetricsArray.add(itJsonObject);
										}else{
											LOG.INFO(HeatMapMetricsCheckHelper.class, "sensor status for previous metric "+status+", should be compacted "+item);
										}
									}
									if(!crItemDetails.entrySet().isEmpty()){
										for(Map.Entry<String, JsonElement> crItemEntry : crItemDetails.entrySet()){
											JsonObject detail = crItemEntry.getValue().getAsJsonObject();
											if(StringUtils.equalsIgnoreCase(detail.get("status").getAsString(), "ok")){
												LOG.INFO(HeatMapMetricsCheckHelper.class, "add current metric with 'ok' status "+detail.get("name").getAsString());
												compactMetricsArray.add(detail);
											}
										}
									}
								}
							}else if(crCpJsonObject.has(item)){
								LOG.INFO(HeatMapMetricsCheckHelper.class, "ONLY cur contains item "+item);
								itemMetricsArray = crCpJsonObject.get(item).getAsJsonArray();
								for(JsonElement itElement : itemMetricsArray){
									JsonObject itJsonObject =  itElement.getAsJsonObject();
									String status = itJsonObject.get("status").getAsString();
									if(StringUtils.equalsIgnoreCase(status, "ok")){
										compactMetricsArray.add(itJsonObject);
									}else{
										LOG.INFO(HeatMapMetricsCheckHelper.class, "sensor status for current metric is "+status+", should be compacted "+item);
									}
								}
							}else if(prCpJsonObject.has(item)){
								LOG.INFO(HeatMapMetricsCheckHelper.class, "ONLY pre contains ,keep pre compact result "+item);
								compactMetricsArray = prCpJsonObject.get(item).getAsJsonArray();
							}
						}
						if(compactMetricsArray.size() != 0){
							LOG.INFO(HeatMapMetricsCheckHelper.class, "add compacted metric for item "+item);
							compactPrJsonObject.add(item, compactMetricsArray);
						}
					}
					if(null != prEntity){
						LOG.INFO(HeatMapMetricsCheckHelper.class, "consolidate into pre");
						prEntity.set(cp, compactPrJsonObject.toString());
					}else {
						LOG.INFO(HeatMapMetricsCheckHelper.class, "consolidate into cur");
						crEntity.set(cp, compactPrJsonObject.toString());
					}
					
				}
			} catch (Exception ignore) {
				StringWriter sWriter = new StringWriter();
	        	PrintWriter printWriter = new PrintWriter(sWriter);
	        	StringBuffer swBuffer = sWriter.getBuffer();
	        	ignore.printStackTrace(printWriter);
	        	swBuffer.append("\n");
				LOG.ERROR(HeatMapMetricsCheckHelper.class, "compact error "+swBuffer.toString());
			}
		}
		if(null != prEntity){
			return prEntity;
		}
		return crEntity;
	}
	
	/**
	 * get metrics alert for a given asset
	 * @param assetid
	 * @return
	 */
	public static void assetMetricsCheck(String assetid){
		try {
			EntityResult assetResult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:"+assetid.toLowerCase(), 1, false);
			Entity entity = assetResult.getSingle();
			if(null != entity){
				LOG.INFO(HeatMapMetricsCheckHelper.class, "reload metric alert for asset "+assetid);
				BMCFade bmcFade = new BMCFade(entity.get(StateConstants.RACKID), entity.getName(),
						entity.get(StateConstants.MANUFACTURER), entity.get(StateConstants.MAC),
						entity.get(StateConstants.ETHMAC), entity.get(StateConstants.HEALTHSTATUS),entity.get(StateConstants.SKU));
				
				
				String spcep = SPCCommonService.spcEndpointByAssetId(assetid, null, "spc_fqdn");
				if(StringUtils.isNotBlank(spcep)){
					spcep = spcep.startsWith("https://") ? spcep.replaceAll("https://", "") : spcep;
					spcep = spcep.startsWith("http://") ? spcep.replaceAll("http://", "") : spcep;
					spcep = spcep.contains(":") ? spcep.substring(0, spcep.indexOf(":")) : spcep;
				}
				bmcFade.setSpcEndPoint(spcep);
				EntityResult result = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
				if(null != result && null != result.getSingle()){
					Entity lom = result.getSingle();
					bmcFade.setLomip(lom.getName());
					bmcFade.setLomFqdn(lom.get(StateConstants.FQDN));
				}
				List<BMCFade> groupAssets = Arrays.asList(bmcFade);
				for(HeatMapComponentCheck component : HeatMapComponentCheck.values()){
					try {
						if(component.needCheck()){
							component.process(groupAssets,false);
						}
					} catch (Exception ignore) {
						LOG.ERROR(HeatMapMetricsCheckHelper.class, "component check error "+component.getComponent()+"\n"+ignore.getMessage());
					}
					
				}
				if(null != MAP){
					List<HeatMapComponentCheck> componentChecks = HeatMapComponentCheck.getCheckedComponents();
					JsonParser jsonParser = new JsonParser();
					for(BMCFade bFade : groupAssets){
						try {
							String key = bFade.getAssetId();
							Entity crEntity = bFade.getMetricEntity();
							Entity prEntity  = null;
							Entity cachedMetricsEntity = MAP.get(key);
							if(null == cachedMetricsEntity){
								cachedMetricsEntity = new Entity("metrics", "metrics", key);
								LOG.INFO(HeatMapMetricsCheckHelper.class, "no cache found,compact current metric.");
								crEntity = consolidateMetrics(prEntity, crEntity, componentChecks, jsonParser);
							}else if(cachedMetricsEntity.hasSingleChild(METRICS_PREVIOUS) && cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
								LOG.INFO(HeatMapMetricsCheckHelper.class, "previous and current metric found,proceed with consolidation");
								prEntity = consolidateMetrics(cachedMetricsEntity.getSingleChild(METRICS_PREVIOUS), cachedMetricsEntity.getSingleChild(METRICS_CURRENT), componentChecks, jsonParser);
							}else if(cachedMetricsEntity.hasSingleChild(METRICS_CURRENT)){
								LOG.INFO(HeatMapMetricsCheckHelper.class, "only current metric found,compact current metric");
								prEntity = consolidateMetrics(prEntity, cachedMetricsEntity.getSingleChild(METRICS_CURRENT), componentChecks, jsonParser);
							}
							alertStatus(cachedMetricsEntity, prEntity, crEntity, componentChecks, jsonParser);
							LOG.INFO(HeatMapMetricsCheckHelper.class, "cache metrics data");
							MAP.set(bFade.getAssetId(), cachedMetricsEntity);
						} catch (Exception ignore) {
							LOG.ERROR(HeatMapMetricsCheckHelper.class, "compact error "+ignore.getMessage());
						}
						
					}
				}
				
				
			}
		} catch (Exception e) {
			LOG.ERROR(HeatMapMetricsCheckHelper.class, "reload metrics alert error "+e.getMessage());
		}
		
	}
	
}
