package com.ebay.cloud.reparo.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;

import com.google.gson.JsonParser;


import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class DuplicateBMCFqdnAudit {

	private static Integer CMS_BATCHQUERY_TIMEOUT = 30000;
	
	private DuplicateBMCFqdnAudit() {

	}

	static class InstanceHolder{
		public static DuplicateBMCFqdnAudit instance = new DuplicateBMCFqdnAudit();
	}
	public static DuplicateBMCFqdnAudit getInstance() {
		return InstanceHolder.instance;
	}
	
	public String retrieveBMCFqdnCollection() throws Exception {
		JSONObject result = new JSONObject();
		JSONObject currentConflict = currentConflict();
		result.put("currentConflict", currentConflict);
		JSONObject invalidLom = invalidNodeLom();
		result.put("invalidLom", invalidLom);
		StringBuffer query = new StringBuffer();
		query.append("Asset{@resourceId}.asset!AssetServer.lom.hostName{@fqdn}");
		Map<String, String> paramMap = new HashMap<>();
		paramMap.put("allowFullTableScan", "true");
		paramMap.put("noLessThanReturn", "5000");
		paramMap.put("skipEmptyPage", "true");
		String response = NetworkUtil.performCMS(query.toString(), null, OpType.GET, null, null,
				null, null, CMS_BATCHQUERY_TIMEOUT, true, null, paramMap);

		if(StringUtils.isBlank(response)){
			return result.toString();
		}
		JsonParser jsonParser = new JsonParser();
		JsonArray loms = jsonParser.parse(response).getAsJsonObject().get("result").getAsJsonArray();
		List<BMCFqdnOfAsset> bmcFqdnOfAssetList = new ArrayList<>();
		Map<String, BMCFqdnOfAsset> mappingResult = new HashMap<>();
		Map<String, List<String>> errorModelCheck = new HashMap<>();
		for(int i = 0; i< loms.size();i++){
			try {
				String assetid = loms.get(i).getAsJsonObject().get("resourceId").getAsString();
				String fqdn = loms.get(i).getAsJsonObject().get("asset!AssetServer").getAsJsonArray().get(0).getAsJsonObject().get("lom").getAsJsonObject().get("hostName").getAsJsonObject().get("fqdn").getAsString();
				if(!needComparedLomFqdn(fqdn)){
					continue;
				}
				BMCFqdnOfAsset bmcFqdnOfAsset = null;
				if(errorModelCheck.containsKey(fqdn)){
					errorModelCheck.get(fqdn).add(assetid);
				}else{
					List<String> dualAsset = new ArrayList<>();
					dualAsset.add(assetid);
					errorModelCheck.put(fqdn, dualAsset);
				}
				
				if (mappingResult.containsKey(assetid)) {
					bmcFqdnOfAsset = mappingResult.get(assetid);
					LOG.INFO(this,String.format("asset %s linked with dual host [%s,%s]", assetid,fqdn,bmcFqdnOfAsset.getBmcfqdn()));
				} else {
					bmcFqdnOfAsset = new BMCFqdnOfAsset(assetid);
				}
				bmcFqdnOfAsset.setBmcfqdn(fqdn);
				bmcFqdnOfAssetList.add(bmcFqdnOfAsset);
				mappingResult.put(assetid, bmcFqdnOfAsset);
			} catch (Exception e) {
				LOG.ERROR(this, e,e.getMessage());
			}
		}
		LOG.INFO(this, "lom num : "+bmcFqdnOfAssetList.size());
		LOG.INFO(this, "reach error model part");
		JSONObject errorModelJson = new JSONObject();
		for(Map.Entry<String, List<String>> entry: errorModelCheck.entrySet()){
			String fqdn = entry.getKey();
			if(needComparedLomFqdn(fqdn)){
				if(entry.getValue().size() > 1){
					errorModelJson.put(fqdn, StringUtils.join(entry.getValue(), ","));
				}
			}
			
		}
		result.put("errorModel", errorModelJson);
		LOG.INFO(this, "reach mapping");
		Set<String> ignoreAssets = new HashSet<>();
		try {
			int count = 1000;
			int size = bmcFqdnOfAssetList.size();
			ExecutorService executorService = PaasContext.newBlockingThreadPool(80, 2000);
			LOG.INFO(this, "initial temp list");
			List<Future<Set<String>>> futures = new ArrayList<>();
			final List<List<BMCFqdnOfAsset>> groupList = new ArrayList<>();
			for (int index = 0; index < size; index++) {
				BMCFqdnOfAsset bAsset = bmcFqdnOfAssetList.get(index);
				List<BMCFqdnOfAsset> tempList = null;
				try {
					tempList = groupList.get(index / count);
				} catch (Exception e) {
					
					tempList = new ArrayList<>();
					groupList.add(index / count, tempList);
				}

				if (null == tempList) {
					tempList = new ArrayList<>();
					groupList.add(index / count, tempList);
				}
				tempList.add(bAsset);

			}
			LOG.INFO(this, "group size is :" + groupList.size());
			
			LOG.INFO(this, "get bubbles mapping");
			final Map<String, Set<String>> assetBubbleMap = getBubbleMap(bmcFqdnOfAssetList);
			for (int index = 0; index < groupList.size(); index++) {
				final List<BMCFqdnOfAsset> tempList = groupList.get(index);
				Future<Set<String>> tFuture = executorService.submit(new Callable<Set<String>>() {

					@Override
					public Set<String> call() throws Exception {
						int temListSize = tempList.size();
						Set<String> ignoreAssets = new HashSet<>();
						for (int i = 0; i < temListSize; i++) {
							BMCFqdnOfAsset bmcFqdnOfAsset = tempList.get(i);
							String assetid = bmcFqdnOfAsset.getAssetid();
							try {
								Set<String> bubbles = assetBubbleMap.get(assetid);
								String fqdn = bmcFqdnOfAsset.getBmcfqdn();
								if (needComparedLomFqdn(fqdn)) {
									try {
										List<String> hosts = new ArrayList<>();
										List<String> fqdns = new ArrayList<>();
										String bmchost = fqdn.substring(0, fqdn.indexOf("."));
										String fqdnSuffix = fqdn.substring(fqdn.indexOf("c-"));
										String hostSuffix = fqdnSuffix.substring(0, fqdnSuffix.indexOf("."));
										String macBubble = bmchost.substring(0, bmchost.indexOf("c-"));
										String domainname = fqdnSuffix.substring(fqdnSuffix.indexOf(".") + 1);
										
										if(null != bubbles){
											LOG.DEBUG(this, String.format("size of eth0 bubble for asset %s is %s", assetid,bubbles.size()));
											if(bubbles.size() > 1 && bubbles.contains(macBubble)){
												bubbles.remove(macBubble);
											}
											bmcFqdnOfAsset.setBubbles(new ArrayList<>(bubbles));
										}else{
											LOG.INFO(this, String.format("no bubble found for asset %s",assetid));
											bmcFqdnOfAsset.setBubbles(new ArrayList<String>());
										}
										String collison = bmchost.substring(bmchost.indexOf("c-"));
										bmcFqdnOfAsset.setBmchost(bmchost);
										bmcFqdnOfAsset.setDomain(domainname);
										bmcFqdnOfAsset.setCollison(collison);
										if(null != bubbles && !bubbles.isEmpty()){
											for (String bubble : bubbles) {
												String hostname = bubble + hostSuffix;
												String fqdnname = hostname.substring(0,hostname.indexOf("-sp")) + "." + domainname;
												hosts.add(hostname);
												fqdns.add(fqdnname);
											}
										}else{
											fqdns.add(fqdn);
											hosts.add(bmchost);
										}
										
										bmcFqdnOfAsset.setFqdns(fqdns);
										bmcFqdnOfAsset.setHosts(hosts);
										bmcFqdnOfAsset.setMacBubble(macBubble);
									} catch (Exception e) {
										LOG.ERROR(this, e, "error for asset:" + assetid);
										ignoreAssets.add(assetid);
									}
								} else {
									ignoreAssets.add(assetid);
								}
							} catch (Exception e) {
								LOG.ERROR(this, e, "calling error");
								ignoreAssets.add(assetid);

							}
						}
						return ignoreAssets;
					}
				});
				futures.add(tFuture);
			}
			for (int index = 0; index < futures.size(); index++) {
				Future<Set<String>> future = futures.get(index);
				Set<String> igAssets = future.get(900, TimeUnit.SECONDS);
				ignoreAssets.addAll(igAssets);
			}
			for (List<BMCFqdnOfAsset> tList : groupList) {
				for (BMCFqdnOfAsset tAsset : tList) {
					String assetid = tAsset.getAssetid();
					mappingResult.put(assetid, tAsset);

				}
			}

			LOG.INFO(this, "reach compare");
			for(String str: ignoreAssets){
				if(mappingResult.containsKey(str)){
					mappingResult.remove(str);
				}
			}
			Map<String, List<BMCFqdnOfAsset>> duplicationResult = compare(mappingResult, ignoreAssets);
			LOG.INFO(this, "return result");
			JSONObject potentialConflictJSON = new JSONObject();
			for (Map.Entry<String, List<BMCFqdnOfAsset>> entry : duplicationResult.entrySet()) {
				String assetid = entry.getKey();
				List<BMCFqdnOfAsset> bmcFqdnOfAssets = entry.getValue();
				JSONArray jsonArray = new JSONArray();
				for (int i = 0; i < bmcFqdnOfAssets.size(); i++) {
					BMCFqdnOfAsset bFqdnOfAsset = bmcFqdnOfAssets.get(i);
					JSONObject bfJsonObject = JSONObject.fromObject(bFqdnOfAsset.toString());
					jsonArray.add(bfJsonObject);

				}
				potentialConflictJSON.put(assetid, jsonArray);
			}
			result.put("potentialConflict", potentialConflictJSON);
			

		} catch (Exception e) {
			LOG.ERROR(this, e,"failed to retrieve duplicated bmc fqdn");
		}
		return result.toString();

	}
	
	public JSONObject currentConflict() {
		List<Entity> nodeServers = StateServer.getInstance().getallNodeServersWithSamelabel();
		LOG.INFO(this, "size of nodeservers :" + nodeServers.size());
		JSONObject conflictJsonResult = new JSONObject();
		List<String> dupList = new ArrayList<>();
		for (Entity entity : nodeServers) {
			String label = entity.get("label");
			if(needComparedNodeServer(label)){
				dupList.add(label);
			}
		}
		conflictJsonResult.put("dualNodeServerLabel", StringUtils.join(dupList, ","));
		List<String> conflictList = new ArrayList<>();
		for(String label: dupList){
			List<Entity> assetEntity = StateServer.getInstance().getAssetFromNodeServer(label);
			if(null != assetEntity  && assetEntity.size() > 1){
				conflictList.add(label);
			}
		}
		conflictJsonResult.put("conflictNodeServer", StringUtils.join(conflictList, ","));
		return conflictJsonResult;
		
	}
	
	private JSONObject invalidNodeLom(){
		List<GenericCMSEntity> entities = StateServer.getInstance().getInvalidNodelom();
		JsonParser jsonParser = new JsonParser();
		JSONObject result = new JSONObject();
		if(null != entities && !entities.isEmpty()){
			for(GenericCMSEntity entity : entities){
				try {
					String assetid = jsonParser.parse(entity.getFieldValue("lom!AssetServer").toString()).getAsJsonArray().get(0).getAsJsonObject().get("asset").getAsJsonObject().get("resourceId").getAsString();
					result.put(assetid, entity.getFieldValue("resourceId"));
				} catch (Exception e) {
					// ignore
				}
			}
		}
		return result;
	}
	private Map<String, List<BMCFqdnOfAsset>> compare(Map<String, BMCFqdnOfAsset> mappingResult,
			Set<String> ignoreAssets) {
		LOG.INFO(this, "ignore asset size "+ignoreAssets.size());
		ArrayList<BMCFqdnOfAsset> bmcFqdnOfAssets = new ArrayList<>(mappingResult.values());
		int size = bmcFqdnOfAssets.size();
		Set<String> matchedAsset = new HashSet<>();
		Map<String, List<BMCFqdnOfAsset>> matchedResult = new HashMap<>();
		for (Map.Entry<String, BMCFqdnOfAsset> entry : mappingResult.entrySet()) {
			List<BMCFqdnOfAsset> resultList = new ArrayList<>();
			Set<String> tempMatchedAssets = new HashSet<>();
			String assetid = entry.getKey();
			try {
				if (ignoreAssets.contains(assetid) || matchedAsset.contains(assetid))
					continue;
				BMCFqdnOfAsset bmcFqdnOfAsset = entry.getValue();
				for (int i = 0; i < size; i++) {
					BMCFqdnOfAsset bmcFqdnOfOtherAsset = bmcFqdnOfAssets.get(i);
					if (ignoreAssets.contains(bmcFqdnOfOtherAsset.getAssetid())
							|| matchedAsset.contains(bmcFqdnOfOtherAsset.getAssetid()) || StringUtils.equalsIgnoreCase(assetid, bmcFqdnOfOtherAsset.getAssetid()))
						continue;
					
					if (bmcFqdnOfAsset.compareTo(bmcFqdnOfOtherAsset) == 1) {
						resultList.add(bmcFqdnOfOtherAsset);
						tempMatchedAssets.add(bmcFqdnOfOtherAsset.getAssetid());
					}
				}
				if (!resultList.isEmpty()) {
					resultList.add(bmcFqdnOfAsset);
				}

				if (!resultList.isEmpty()) {
					matchedResult.put(bmcFqdnOfAsset.getAssetid(), resultList);
					matchedAsset.addAll(tempMatchedAssets);
					matchedAsset.add(bmcFqdnOfAsset.getAssetid());
				}
			} catch (Exception e) {
				LOG.ERROR(this,e, "compare error :"+assetid);
			}
			

		}
		return matchedResult;
	}

	private boolean needComparedLomFqdn(String fqdn){
		if(StringUtils.isNotBlank(fqdn)){
			Pattern pattern = Pattern.compile("c-[0-9]{1}[a-z]{3}-sp");
			Matcher matcher = pattern.matcher(fqdn);
			return matcher.find();
		}
		return false;
	}
	
	private boolean needComparedNodeServer(String fqdn){
		if(StringUtils.isNotBlank(fqdn)){
			Pattern pattern = Pattern.compile("c-[0-9]{1}[a-z]{3}");
			Matcher matcher = pattern.matcher(fqdn);
			return matcher.find();
		}
		return false;
	}
	
	
	public Map<String,Set<String>> getBubbleMap(List<BMCFqdnOfAsset> assetList){
		
		final Set<String> allBubbleSet = new HashSet<>();
		final ConcurrentHashMap<String, Set<String>> assetBubbles = new ConcurrentHashMap<>();
		ExecutorService executor = PaasContext.newFixedThreadPool(200, 2000);
		List<Future<Void>> futures = new ArrayList<>();
		try {
			int groupNum = 600;
			String groupNameSuffix = "_group";
			Map<String, List<BMCFqdnOfAsset>> groups = new HashMap<>();
			for(int i = 0 ;i < assetList.size();i++){
				BMCFqdnOfAsset bmcFqdnOfAsset = assetList.get(i);
				String groupName = i%groupNum+groupNameSuffix;
				if(groups.containsKey(groupName)){
					groups.get(groupName).add(bmcFqdnOfAsset);
				}else{
					List<BMCFqdnOfAsset> tmpList = new ArrayList<>();
					tmpList.add(bmcFqdnOfAsset);
					groups.put(groupName, tmpList);
				}
				
			}
			LOG.INFO(this, "bubble query group num "+groups.size());
			for(final Map.Entry<String, List<BMCFqdnOfAsset>> entry : groups.entrySet()){
				
				futures.add(executor.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						StringBuffer assetBuffer = new StringBuffer();
						for(BMCFqdnOfAsset b: entry.getValue()){
							assetBuffer.append("\"").append(b.getAssetid()).append("\"").append(",");
						}
						String tmpQuery = assetBuffer.substring(0,assetBuffer.length()-1);
						StringBuilder queryStr = new StringBuilder();
						queryStr.append("Asset[@resourceId in (").append(tmpQuery).append(")]");
						queryStr.append(
								"{@resourceId}.asset!AssetServer.networkControllers.port.networkPorts!NetworkDevice.networkDevices!NetworkBubble{@resourceId}");
						String response = NetworkUtil.performCMS(queryStr.toString(), null, OpType.GET, null, null,
								null, null, CMS_BATCHQUERY_TIMEOUT, true, null, null);
						if (!StringUtils.isBlank(response)) {
							JsonParser jsonParser = new JsonParser();
							JsonArray bubbules = jsonParser.parse(response).getAsJsonObject().get("result").getAsJsonArray();
							if(null != bubbules && !bubbules.isJsonNull()){
								int size = bubbules.size();
								for(int i = 0; i< size; i++){
									try {
										String assetid = bubbules.get(i).getAsJsonObject().get("resourceId").getAsString();
										Set<String> bubbleSet = null;
										if(assetBubbles.containsKey(assetid)){
											bubbleSet = assetBubbles.get(assetid);
										}else{
											bubbleSet = new HashSet<>();
										}
										JsonArray netctrls = bubbules.get(i).getAsJsonObject().get("asset!AssetServer").getAsJsonArray().get(0).getAsJsonObject().get("networkControllers").getAsJsonArray();
										int ctsize = netctrls.size();
										for(int j = 0; j < ctsize ;j++){
											try {
												String bubbleString = netctrls.get(j).getAsJsonObject().get("port").getAsJsonObject().get("networkPorts!NetworkDevice").getAsJsonArray().get(0).getAsJsonObject().
												get("networkDevices!NetworkBubble").getAsJsonArray().get(0).getAsJsonObject().get("resourceId").getAsString();
												bubbleSet.add(bubbleString);
											} catch (Exception e) {
												LOG.ERROR(this,e,e.getMessage());
											}
										}
										
										assetBubbles.put(assetid, bubbleSet);
										allBubbleSet.addAll(bubbleSet);
									} catch (Exception e) {
										LOG.ERROR(this, "failure get bubble "+e.getMessage());
									}
									
								}
							}
						}
						return null;
						
					}
				}));
				
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "get bubble err");
		}
		for(Future<Void> future : futures){
			try {
				future.get(30, TimeUnit.MINUTES);
			} catch (Exception e) {
				LOG.ERROR(this, e, "future get bubble err");
			} 
		}
		LOG.INFO(this, "number of bubbles is "+allBubbleSet.size()+" , mapping size "+assetBubbles.size());
		return assetBubbles;
	}
}

class BMCFqdnOfAsset implements Comparable<BMCFqdnOfAsset> {
	private String assetid;
	private String macBubble;
	private List<String> bubbles;
	private List<String> fqdns;
	private List<String> hosts;
	private String bmcfqdn;
	private String bmchost;
	private String domain;
	private String collison;

	public String getCollison() {
		return collison;
	}

	public void setCollison(String collison) {
		this.collison = collison;
	}

	public BMCFqdnOfAsset(String assetid) {
		this.assetid = assetid;
	}

	public String getAssetid() {
		return assetid;
	}

	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}

	public String getMacBubble() {
		return macBubble;
	}

	public void setMacBubble(String macBubble) {
		this.macBubble = macBubble;
	}

	public List<String> getBubbles() {
		return bubbles;
	}

	public void setBubbles(List<String> bubbles) {
		this.bubbles = bubbles;
	}

	public List<String> getFqdns() {
		return fqdns;
	}

	public void setFqdns(List<String> fqdns) {
		this.fqdns = fqdns;
	}

	public List<String> getHosts() {
		return hosts;
	}

	public void setHosts(List<String> hosts) {
		this.hosts = hosts;
	}

	public String getBmcfqdn() {
		return bmcfqdn;
	}

	public void setBmcfqdn(String bmcfqdn) {
		this.bmcfqdn = bmcfqdn;
	}

	public String getBmchost() {
		return bmchost;
	}

	public void setBmchost(String bmchost) {
		this.bmchost = bmchost;
	}

	public String getDomain() {
		return domain;
	}

	public void setDomain(String domain) {
		this.domain = domain;
	}

	@Override
	public int compareTo(BMCFqdnOfAsset o) {
		for(String fqdn: fqdns){
			for(String ofqdn : o.getFqdns()){
				if(StringUtils.equalsIgnoreCase(fqdn, ofqdn)){
					return 1;
				}
			}
		}
		return -1;
	}

	public String toString() {
		StringBuffer rBuffer = new StringBuffer();
		rBuffer.append("{").append("\"assetid\":\"").append(assetid).append("\",");
		rBuffer.append("\"domain\":\"").append(domain).append("\"").append(",");
		rBuffer.append("\"bmchost\":\"").append(bmchost).append("\"").append(",");
		rBuffer.append("\"macbubble\":\"").append(macBubble).append("\",");
		rBuffer.append("\"bubbles\":\"").append(StringUtils.join(bubbles, ";")).append("\",");
		rBuffer.append("\"protentialHosts\":\"").append(StringUtils.join(fqdns,";")).append("\",");
		rBuffer.append("\"collision\":\"").append(collison).append("\"}");
		return rBuffer.toString();

	}

}