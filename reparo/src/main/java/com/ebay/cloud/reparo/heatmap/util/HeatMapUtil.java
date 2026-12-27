package com.ebay.cloud.reparo.heatmap.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.disk.CollectorRequest;
import com.ebay.cloud.reparo.heatmap.disk.CollectorRequestFactory;
import com.ebay.cloud.reparo.heatmap.disk.TessCollectorRequest;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

public class HeatMapUtil {
	
	public static List<BMCFade> loadAllBMCs(List<String> assets){
		JsonArray allAssets = null;
		int size = 0;
		/*
		for (int i=0;i<3;i++) {			
			StringBuffer assetQueryBuffer = new StringBuffer();
			assetQueryBuffer.append("Asset[@assetType=\"Server\"]{@locationCode,@ilomMacAddress,@manufacturer,@macAddress,@resourceId}.asset!AssetServer.configuredTo{@resourceId}");
			String response = null;
			try {
				response = NetworkUtil.performCMS(assetQueryBuffer.toString(), null, OpType.GET, null,
						null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);			
				if (StringUtils.isBlank(response)) {
					continue;
				}
				
				JsonParser jsonParser = new JsonParser();
				JsonObject assetsResult = jsonParser.parse(response).getAsJsonObject();
				allAssets = assetsResult.get("result").getAsJsonArray();
				size = allAssets.size();
				if(size>120000) {
					break;
				}else {
					LOG.INFO(HeatMapUtil.class, "total cms loaded assets " + size);
				}
			} catch (Exception e1) {
				LOG.ERROR(HeatMapUtil.class,e1, "error loading assets from CMS");
			}
		}
		LOG.INFO(HeatMapUtil.class, "total cms loaded assets " + size);
		*/
		boolean fromCache = false;
		try {
			if(size<=120000) {
				fromCache = true;
				EntityResult result2 = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
		  	  		      "asset*", 999999, true);
				if(result2!=null && result2.getTotalNum()>0) {
				  size = result2.getTotalNum();
				  allAssets = new JsonArray();
				  for(final Entity en : result2.getResult()) {	
					  try {
				    	String assetid = en.get("assetid");
				    	if(StringUtils.isBlank(assetid)){
				    		continue;
				    	}
				    	if(StringUtils.endsWithIgnoreCase(en.get("reservedResource"), "-ISO")){
				    		continue;
				    	}
				    	String manufacturer = en.get("manufacturer");
				    	String mac = en.get("ethmac");
				    	String ilomMac = en.get("mac");
				    	String sku = en.get("sku");		    	
				    	String rackid = en.get("rackid");
				    	JsonObject res = new JsonObject();
						res.addProperty("resourceId", assetid);
						res.addProperty("manufacturer", manufacturer);
						res.addProperty("macAddress", mac);
						res.addProperty("ilomMacAddress", ilomMac);
						res.addProperty("rackid", rackid);
						res.addProperty("sku", sku);
						allAssets.add(res);
					  }catch(Exception ignore) {}	
			      }
				}
			}
		}catch(Exception ignore) {}
		
		if(size<=120000) {		
			return Collections.EMPTY_LIST;
		}
		
		
		
		int assetIndex = 0;
		size = allAssets.size();
		LOG.INFO(HeatMapUtil.class, "total loaded assets " + size);
		String parallelGroup = MetricConstants.GROUP_PREFIX;
		int parallelCount = MetricConstants.GROUP_COUNT;
		
		Map<String, List<BMCFade>> parallelMap = new HashMap<>();
		for (int i = 0; i < size; i++) {
			try {
				JsonObject entity = allAssets.get(i).getAsJsonObject();
				String assetId = entity.get("resourceId").getAsString();
				if(null != assets && !assets.isEmpty()){
					if(!assets.contains(assetId)){
						continue;
					}
				}
				String maufactuer = entity.get("manufacturer").getAsString();
				String mac = entity.get("macAddress").getAsString();
				String ilomMac = entity.get("ilomMacAddress").getAsString();
				String sku = null;
				if(fromCache) {
					sku = entity.get("sku").getAsString();
				}else {
					sku = entity.get("asset!AssetServer").getAsJsonArray().get(0).getAsJsonObject().get("configuredTo").getAsJsonArray().get(0).getAsJsonObject().get("resourceId").getAsString();
				}
				String rackid = null;
				if(fromCache) {
					rackid = entity.get("rackid").getAsString();
				}else {
					String location = entity.get("locationCode").getAsString();					 
					if (location.split("-").length != 4) {
						continue;
					}
				    String[]locationCode = location.split("-");
				    rackid = locationCode[0].substring(0,3) +":"+ locationCode[0] + ":"+ locationCode[1] + "-" + locationCode[2] + ":"+locationCode[3].substring(0,2) + ":" + locationCode[3].substring(2);				 
				}
				
								
				BMCFade bmc = new BMCFade(rackid, assetId, maufactuer, ilomMac, mac, "healthy",sku);
				
				String lomip = null;
				try {
					EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
							"asset:" + assetId.toLowerCase(), 1, false);
					if(null != result){
						Entity entity2 = result.getSingle();
						lomip = entity2.get(StateConstants.LOMIP);					
					}
					if(StringUtils.isBlank(lomip)) {
						EntityResult aresult = StateServer.getInstance().lomOnAsset(assetId, StateServer.SOURCE.DEFAULT);
			            if (aresult != null && aresult.getResult() != null) {
			                Entity lom = aresult.getSingle();
			                if (lom != null) {
			                    lomip = lom.getName();
			                }
			            }
					}
					if(StringUtils.isBlank(lomip)) {						
			            BMC lomdetails = new BMC(rackid, assetId, maufactuer, ilomMac, mac, null, null, null);
			            lomip = lomdetails.getLOMIP();
					}
				}catch(Exception ignore) {}
				if(StringUtils.isNotBlank(lomip)) {
					bmc.setLomip(lomip);
				}
				String parallelGroupKey = parallelGroup + i % parallelCount;
				List<BMCFade> tempList = null;
				if (parallelMap.containsKey(parallelGroupKey)) {
					tempList = parallelMap.get(parallelGroupKey);
				} else {
					tempList = new ArrayList<>();
				}
				tempList.add(bmc);
				parallelMap.put(parallelGroupKey, tempList);
				assetIndex++;
				if(PaasContext.getBooleanProperty("heatmap.debug", false)){
					if(assetIndex > PaasContext.getIntProperty("heatmap.test.count", 99)){
						break;
					}
				}
				
			} catch (Exception e) {
				LOG.ERROR(HeatMapUtil.class,e, "error parsing asset from CMS " + allAssets.get(i));
			}
			
		}
		
		LOG.INFO(HeatMapUtil.class, "total asset :" + assetIndex + ",total group:" + parallelMap.keySet().size());
		LOG.INFO(HeatMapUtil.class, "parallel load lom/spc of asset start");
		long startTime = System.currentTimeMillis();
		List<Future<Boolean>> futures = new ArrayList<>();
		ExecutorService eService = PaasContext.newFixedThreadPool(150, 3000);
		for (Map.Entry<String, List<BMCFade>> entry : parallelMap.entrySet()) {
			final List<BMCFade> temList = entry.getValue();
			Future<Boolean> future = eService.submit(new Callable<Boolean>() {
				@Override
				public Boolean call() throws Exception {
					StringBuffer queryStr = new StringBuffer();
					queryStr.append("Asset[@resourceId in (");
					int tmpSize = temList.size();
					if (tmpSize == 0)
						return true;

					Map<String, BMCFade> mapGroup = new HashMap<>();
					for (int i = 0; i < tmpSize; i++) {
						BMCFade bmc = temList.get(i);
						mapGroup.put(bmc.getAssetId(), bmc);
						if (i < tmpSize - 1) {
							queryStr.append("\"").append(bmc.getAssetId()).append("\",");
						} else {
							queryStr.append("\"").append(bmc.getAssetId()).append("\"");
						}
					}
					queryStr.append(")]{@resourceId}");
					String lomQuery = ".asset!AssetServer.lom{@resourceId}+.hostName{@resourceId}";
					String response = NetworkUtil.performCMS(queryStr.toString() + lomQuery, null, OpType.GET, null,
							null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);
					if (StringUtils.isBlank(response)) {
						return false;
					}
					JsonParser jsonParser = new JsonParser();
					JsonObject assetsBmcJsonObject = jsonParser.parse(response).getAsJsonObject();
					JsonArray loms = assetsBmcJsonObject.get("result").getAsJsonArray();

					for (int i = 0; i < loms.size(); i++) {
						try {
							JsonObject tp = loms.get(i).getAsJsonObject();
							String assetid = tp.get("resourceId").getAsString();

							JsonObject lomObject = tp.get("asset!AssetServer").getAsJsonArray().get(0).getAsJsonObject()
									.get("lom").getAsJsonObject();
							if (null != lomObject) {
								mapGroup.get(assetid).setLomip(lomObject.get("resourceId").getAsString());
								JsonObject fqdnObject = lomObject.get("hostName").getAsJsonObject();
								if (null != fqdnObject) {
									mapGroup.get(assetid).setLomFqdn(fqdnObject.get("resourceId").getAsString());
								}
							}
						} catch (Exception e) {

						}

					}

					String spcQuery = ".asset!AssetServer.networkControllers{@resourceId}.port.networkPorts!Vlan.subnets.members!PolicyGroup{@resourceId}";
					response = NetworkUtil.performCMS(queryStr.toString() + spcQuery, null, OpType.GET, null, null,
							null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);
					if (StringUtils.isBlank(response)) {
						return false;
					}
					JsonObject assetsSpcObject = jsonParser.parse(response).getAsJsonObject();

					JsonArray spcs = assetsSpcObject.get("result").getAsJsonArray();
					for (int i = 0; i < spcs.size(); i++) {
						try {
							JsonObject tp = spcs.get(i).getAsJsonObject();
							String assetid = tp.get("resourceId").getAsString();

							BMCFade bmc = mapGroup.get(assetid);
							JsonArray networkCtrls = tp.get("asset!AssetServer").getAsJsonArray().get(0)
									.getAsJsonObject().get("networkControllers").getAsJsonArray();
							if (null != networkCtrls) {
								for (int j = 0; j < networkCtrls.size(); j++) {
									try {
										JsonObject netctrl = networkCtrls.get(j).getAsJsonObject();
										String spc = netctrl.get("port").getAsJsonObject().get("networkPorts!Vlan")
												.getAsJsonArray().get(0).getAsJsonObject().get("subnets")
												.getAsJsonArray().get(0).getAsJsonObject()
												.get("members!PolicyGroup").getAsJsonArray().get(0)
												.getAsJsonObject().get("resourceId").getAsString();
										if(StringUtils.isNotBlank(spc)  && netctrl.get("resourceId").getAsString().equalsIgnoreCase(bmc.getMac())){
											bmc.setSpcEndPoint(spc);
											break;
										}
										bmc.setSpcEndPoint(spc);
									} catch (Exception e) {
										
									}

								}
							}
						} catch (Exception e) {

						}
					}

					return true;
				}
			});
			futures.add(future);
		}
		int failureBatchCount = 0;
		try {
			for (Future<Boolean> f : futures) {
				if (!f.get(30, TimeUnit.MINUTES)) {
					failureBatchCount++;
				}
			}
			LOG.INFO(HeatMapUtil.class, "failure batch count is " + failureBatchCount);
		} catch (Exception e) {
			LOG.ERROR(HeatMapUtil.class, "failure shut down executor");
		} finally {
			LOG.INFO(HeatMapUtil.class, "shut down eservice");
			eService.shutdownNow();
		}

		LOG.INFO(HeatMapUtil.class, "parallel load lom/spc of asset end,take " + (System.currentTimeMillis() - startTime) / 1000
				+ " seconds.");
		List<BMCFade> allBMCs = null;
		for (Map.Entry<String, List<BMCFade>> entry : parallelMap.entrySet()) {
			if (null == allBMCs) {
				allBMCs = entry.getValue();
			} else {
				allBMCs.addAll(entry.getValue());
			}
		}
		LOG.INFO(HeatMapUtil.class, "returned all bmcs size is "+(allBMCs==null?0:allBMCs.size()));
		return allBMCs;
	}

	public static BMCFade loadAssetBMC(String assetid){
		EntityResult result = new EntityResult();
		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
				"asset:" + assetid.toLowerCase(), 1, false);
		if(result.getTotalNum()==0){
			String rackid = StateServer.getInstance().rackOnAsset(assetid);
			if(StringUtils.isNotBlank(rackid)){
				Entity entity = StateServer.getInstance().hardwares(rackid,assetid).get("asset");
				result.setResult(entity);			
			}
			LOG.INFO(HeatMapUtil.class, "heatmap index missed for "+assetid);
		}else {
			LOG.INFO(HeatMapUtil.class, "heatmap index hit for "+assetid);
		}

		if(null != result && result.getTotalNum() == 1){
			Entity entity = result.getSingle();
			LOG.INFO(HeatMapUtil.class, "heatmap value from index is "+entity.get(StateConstants.RACKID)+ entity.get(StateConstants.MANUFACTURER) + entity.get(StateConstants.MAC)
					+ entity.get(StateConstants.ETHMAC) + entity.get(StateConstants.HEALTHSTATUS) + entity.get(StateConstants.SKU)+ entity.get(StateConstants.LOMIP));
			BMCFade bmc = new BMCFade(entity.get(StateConstants.RACKID), assetid,
					entity.get(StateConstants.MANUFACTURER), entity.get(StateConstants.MAC),
					entity.get(StateConstants.ETHMAC), entity.get(StateConstants.HEALTHSTATUS),entity.get(StateConstants.SKU));
//			EntityResult aresult = StateServer.getInstance().lomOnAsset(assetid, SOURCE.DEFAULT);
//			if (aresult != null && aresult.getResult() != null) {
//				Entity lom = aresult.getSingle();
//				if (lom != null) {					
//					if (PaasContext.isDev()){
//						bmc.setLomip("127.0.0.1");			        	
//			        }else {
//			        	bmc.setLomip(lom.getName());
//			        }
//					bmc.setLomFqdn(lom.get(StateConstants.FQDN));
//				}
//			}
			if (PaasContext.isDev()){
				bmc.setLomip("127.0.0.1");			        	
	        }else {
	        	bmc.setLomip(entity.get(StateConstants.LOMIP));
	        }

//			String spcep = SPCCommonService.spcEndpointByAssetId(assetid, null, "bmc_fqdn");
//			if(StringUtils.isNotBlank(spcep)){
//				spcep = spcep.startsWith("https://") ? spcep.replaceAll("https://", "") : spcep;
//				spcep = spcep.startsWith("http://") ? spcep.replaceAll("http://", "") : spcep;
//				spcep = spcep.contains(":") ? spcep.substring(0, spcep.indexOf(":")) : spcep;
//			}else{
//				spcep = "spc.vip."+bmc.getTla()+".ebay.com";
//			}
//
//			bmc.setSpcEndPoint(spcep);
			return bmc;
		}
		return null;
	}
	
	public static List<BMCFade> loadAssetsBMC(List<String> targets){
		LOG.INFO(HeatMapUtil.class, "start loadAssetsBMC size: "+targets.size());
		ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);		
		final List<BMCFade> bmcs = Collections.synchronizedList(new ArrayList<BMCFade>());
		if(null != targets && !targets.isEmpty()){
			for(final String assetid : targets){
				executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						try {
							BMCFade bmc = loadAssetBMC(assetid);
							bmcs.add(bmc);
						} catch (Exception e) {
							LOG.ERROR(HeatMapUtil.class, e, "error load bmc info for asset "+assetid);
						}	
						return null;
					}
				});
			}
			executorService.shutdown();
            try {
            	executorService.awaitTermination(30, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.DEBUG(HeatMapUtil.class, "Executor timed out");
            }
            LOG.INFO(HeatMapUtil.class, "completed loadAssetsBMC size: "+bmcs.size());
			return bmcs;
		}else {
			return loadAllBMCs(targets);
		}
	}
	
	
	public static List<CollectorRequest> loadDiskCollectRequest(){
		
		long start = System.currentTimeMillis() / 1000;
		List<CollectorRequest> requests = new ArrayList<>();
		
		SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
	            IndexManager.TYPEAHEAD_INDEX);
		
		String parallelGroup = MetricConstants.GROUP_PREFIX;
		int parallelCount = MetricConstants.GROUP_COUNT;	
		if(null == sindex) return requests;	
		List<Entity> searchedEntities = sindex.getList();
		int size = searchedEntities.size();
		Map<String, List<Entity>> parallelMap = new HashMap<>();
		for(int i = 0 ;i < size ; i++){
			Entity sEntity = searchedEntities.get(i);
			if(sEntity.getType().equals(IndexManager.SERVER)){
				String parallelGroupKey = parallelGroup + i % parallelCount;
				List<Entity> tmpList = null;
				if(parallelMap.containsKey(parallelGroupKey)){
					tmpList = parallelMap.get(parallelGroupKey);	
				}else{
					tmpList = new ArrayList<>();
				}
				tmpList.add(sEntity);
				parallelMap.put(parallelGroupKey, tmpList);
			}
		}
		ExecutorService executorService = PaasContext.newFixedThreadPool(250, 3000);
		List<Future<List<CollectorRequest>>> futures = new ArrayList<>();
		for(Map.Entry<String, List<Entity>> entry : parallelMap.entrySet()){
			final List<Entity> groupEntities = entry.getValue();
			futures.add(executorService.submit(new Callable<List<CollectorRequest>>() {
				@Override
				public List<CollectorRequest> call() throws Exception {
					List<CollectorRequest> collectorRequests = new ArrayList<>();
					int limit = PaasContext.getIntProperty("heatmap.disk.test.limit", 5);
					for(Entity entity : groupEntities){
						String rr = entity.get(StateConstants.RESERVED_RESOURCE);
						String hostname = entity.getName();
						String assetid = entity.get(StateConstants.ASSETID);
						CollectorRequest request =  CollectorRequestFactory.makeRequest(rr, assetid, hostname);
						if(null != request){
							if(!PaasContext.isProduction()){
								if(collectorRequests.size() >= limit){
									break;
								}
							}
							collectorRequests.add(request);
						}
					}
					return collectorRequests;
				}
			}));
		}
		executorService.shutdown();
	    int failureCount = 0;
		for(Future<List<CollectorRequest>> future : futures){
			try {
				requests.addAll(future.get(30, TimeUnit.MINUTES));
			} catch (Exception e) {
				failureCount ++;
			}
			
		}
		LOG.INFO(HeatMapUtil.class, String.format("cost %s secs to load %s c3 collect requests,failure groups size %s", System.currentTimeMillis()/1000 - start,requests.size(),failureCount));
		requests.addAll(loadTessCollectors());
		return requests;
	}
	
	
	
	/***
	 * load tess metrics collectors
	 * @return
	 */
	private static List<CollectorRequest> loadTessCollectors(){
		String uidbApi = PaasContext.getProperty("uidb.api.endpoint", "http://uidb.vip.qa.ebay.com/api/v1");
		String nodesApi = String.format("%s/%s", uidbApi,"tess/nodes");
		List<CollectorRequest> requests = new ArrayList<>();
		try {
			String tessNodeResponse = NetworkUtil.perform(nodesApi, null, OpType.GET, null, null, null, null, null, NetworkUtil.TESS_TIMEOUT, true);
			JsonParser jsonParser = new JsonParser();
			if(StringUtils.isNotBlank(tessNodeResponse)){
				JsonArray tessNodesArray = jsonParser.parse(tessNodeResponse).getAsJsonObject().getAsJsonArray("results");
				LOG.INFO(HeatMapUtil.class, String.format("loaded %s tess nodes", tessNodesArray.size()));
				for(int i = 0 ; i < tessNodesArray.size() ; i++){
					JsonObject tessNode = tessNodesArray.get(i).getAsJsonObject();
					String nodeName = tessNode.get("node").getAsString();
					if(StringUtils.isNotBlank(nodeName)){
						nodeName = nodeName.trim();
						EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
								"server:" + nodeName, 1, false);
						if (null != result && result.getTotalNum() == 1) {
							Entity entity = result.getSingle();
							String assetid = entity.get(StateConstants.ASSETID);
							LOG.INFO(HeatMapUtil.class, "current tess node :"+nodeName+", asset is : "+assetid);
							TessCollectorRequest request = new TessCollectorRequest(assetid,nodeName);
							if(!PaasContext.isProduction()){
								if(StringUtils.equalsIgnoreCase(assetid, "ASSET00513299")){
									requests.add(request);
									break;
								}
								
							}else{
								if(StringUtils.equalsIgnoreCase(assetid, "ASSET00513299")){
									requests.add(request);
									break;
								}
									
							}
						}else{
							LOG.INFO(HeatMapUtil.class, "host not in index "+nodeName);
						}
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(HeatMapUtil.class, e, String.format("error construct tess collectors %s", e.getMessage()));
		}
		LOG.INFO(HeatMapUtil.class, String.format("loaded %s tess nodes collectors", requests.size()));
		return requests;
	}
	
	public static List<CollectorRequest> loadTestCollectorRequests(){
		LOG.DEBUG(HeatMapUtil.class, "loaded test collector requests");
		//hadoop use case
		String assetid = "ASSET00446871";
		String rr = "RR-Hadoop";
		String hostname = "hdc25-lvs01-620-0907-041.stratus.lvs.ebay.com";
		CollectorRequest  request = CollectorRequestFactory.makeRequest(rr, assetid, hostname);
		return Arrays.asList(request);
	}
}
