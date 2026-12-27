package com.ebay.cloud.reparo.heatmap.sel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.config.StartupTasks;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.LockService;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.JobFailoverDaemon;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class DistributionSELCollector extends Collector {

	public static final String SEL_KEY = "sel_key";
	
	private List<String> assets;

	private List<String> instances;
	
	Map<String, List<String>> peersLoad = new HashMap<>();
	
	private final List<String> exludeInstances = Arrays.asList("slcreparo-2196890.stratus.slc.ebay.com");
	
	public DistributionSELCollector() {
		super(MetricType.SEL_METRIC);
	}
	

	@Override
	public void wrapperAll() {
		SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
				IndexManager.TYPEAHEAD_INDEX);
		List<Entity> entities = sindex.getList();
		if (null != entities && !entities.isEmpty()) {
			assets = new ArrayList<>();
			if (PaasContext.isDebug()){
				assets.add("ASSET00483829");
				assets.add("ASSET00466066");
			} else {
//				String[] locationList = new String[]{"MCC10-01-0510-1705","MCC10-01-0510-1708","MCC10-01-0510-1805","MCC10-01-0510-1808","MCC10-01-0510-1906","MCC10-01-0510-1908","MCC10-01-0510-2005","MCC10-01-0510-3305","MCC10-01-0510-3306","MCC10-01-0510-3308","MCC10-01-0510-3406","MCC10-01-0510-3906","MCC10-01-0510-3907","MCC10-01-0510-3908","MCC10-01-0510-4106","MCC10-01-0510-4107","MCC10-01-0510-4108","MCC10-01-0510-4110","MCC10-01-0510-4207","MCC10-01-0510-4209","MCC10-01-0710-1804","MCC10-01-0710-1902","MCC10-01-0710-1903","MCC10-01-0710-2003","MCC10-01-0710-2102","MCC10-01-0710-2104","MCC10-01-0710-2202","MCC10-01-0710-2509","MCC10-01-0710-2510","MCC10-01-0710-2603","MCC10-01-0710-2604","MCC10-01-0710-2605","MCC10-01-0710-3302","MCC10-01-0710-3306","MCC10-01-0710-3409","MCC10-01-0710-3503","MCC10-01-0710-3509","MCC10-01-0710-3602","MCC10-01-0710-3708","MCC10-01-0710-3709","MCC10-01-0710-3804","MCC10-01-0710-3908","MCC10-01-0710-4102","MCC10-01-0710-4105","MCC10-01-0710-4205","MCC10-01-0910-1701","MCC10-01-0910-1710","MCC10-01-0910-1803","MCC10-01-0910-1901","MCC10-01-0910-2703","MCC10-01-0210-5105","MCC10-01-0210-5206","MCC10-01-0210-5207","MCC10-01-0210-5305","MCC10-01-0210-5406","MCC10-01-0210-5505","MCC10-01-0210-5605","MCC10-01-0210-5606","MCC10-01-0210-7805","MCC10-01-0210-8004"};
//				List<String> rackList = new ArrayList<String>();
//				for(String location: locationList) {			
//					try {
//						EntityResult rackresult = StateServer.getInstance().getRackFromLocation(location, StateServer.SOURCE.DEFAULT);
//						if(rackresult!=null && rackresult.getTotalNum()>0) {
//							Entity rack = rackresult.getSingle();
//							if(rack!=null) {
//								String rackid = rack.getName();
//								if(StringUtils.isNotBlank(rackid)) {
//									rackList.add(rackid);
//								}
//							}
//						}
//					}catch(Exception ignore) {}
//				}
				for (Entity entity : entities) {
					if (entity.getType().equals(IndexManager.ASSET)) {
						if(!PaasContext.isProduction()){
							if(assets.size() > 99)
								break;
						}
						String rackid = entity.get(StateConstants.RACKID);
						
						if(rackid!=null) {
//							boolean found = false;
//							for (String rack:rackList) {
//								if(StringUtils.equalsIgnoreCase(rack, rackid)) {
//									found = true;
//									break;
//								}
//							}				
//							if(!found) {
//								continue;
//							}
						}else {
							continue;
						}
						String rr = entity.get(StateConstants.RESERVED_RESOURCE);
						if(StringUtils.endsWithIgnoreCase(rr, "-ISO")) {
							continue;
						}
						assets.add(entity.getName());
					}
				}
			}
			LOG.INFO(this, String.format("sel metrics collector loaded total %s assets", assets.size()));
		}

	}

	@Override
	public void wrapperTargets(List<String> targets) {
		// TODO Auto-generated method stub

	}

	@Override
	public boolean initCollectorInternal() {
		if (null != assets && !assets.isEmpty()) {
			if(!PaasContext.isProduction() || PaasContext.isDebug() ){
				instances = new ArrayList<>();
				instances.add("slcreparo-3185993.stratus.slc.ebay.com");
		     } else {
				PeersManager peersManager = PeersManager.getInstance();
				instances = peersManager.getActivePeers();
			}
			Iterator<String> iterator = instances.iterator();
			while(iterator.hasNext()){
				String peer = iterator.next();
				if (!NetworkUtil.ping(peer)) {
					LOG.INFO(this, "Ping Failed: Skipping distribute assets to  " + peer);
					iterator.remove();
				} else if (PaasContext.isProduction() && !JobFailoverDaemon.isInstanceTrafficEnabled(peer)) {
					LOG.INFO(this, "TrafficEnabled Checking Failed:  skip distribute assets to: " + peer);
					iterator.remove();
				}else if(exludeInstances.contains(peer)){
					LOG.INFO(this, "wrong pro instance");
					iterator.remove();
				}
			}
			int peerSize = instances.size();
			if(peerSize == 0) return false;
			
			int avgNum = assets.size() / peerSize;
			LOG.INFO(this, String.format("avg num on %s valid instance is %s", peerSize,avgNum));
			int curIndex = 0;
			for (int i = 0; i < assets.size(); i++) {
				String asset = assets.get(i);
				if (i / avgNum == curIndex) {
					String peer = null;
					if(curIndex >= instances.size()){
						peer = instances.get(curIndex - 1);
					}else{
						peer = instances.get(curIndex);
					}
					if (peersLoad.containsKey(peer)) {
						peersLoad.get(peer).add(asset);
					} else {
						List<String> assetList = new ArrayList<>();
						assetList.add(asset);
						peersLoad.put(peer, assetList);
					}
				} else {
					curIndex += 1;
					String peer = null;
					if(curIndex >= instances.size()){
						peer = instances.get(curIndex - 1);
					}else{
						peer = instances.get(curIndex);
					}
					if (peersLoad.containsKey(peer)) {
						peersLoad.get(peer).add(asset);
					} else {
						List<String> assetList = new ArrayList<>();
						assetList.add(asset);
						peersLoad.put(peer, assetList);
					}
				}
			}
			for(String key : peersLoad.keySet()){
				LOG.INFO(this, String.format("%s assets distributed on instance %s", peersLoad.get(key).size(),key));
			}
			return true;
		}
		return false;
	}

	@Override
	public void loadComponentMetrics() {
		boolean isLocked = LockService.getInstance().lockKey(SEL_KEY);
		LOG.INFO(this, "is "+SEL_KEY+" locked :"+isLocked);
		List<String> triggerredPeers = new ArrayList<>();
		for (String peer : instances) {
			if (!NetworkUtil.ping(peer)) {
				LOG.INFO(StartupTasks.class, "Ping Failed: Skipping distribute assets to  " + peer);
				continue;
			} else if (!JobFailoverDaemon.isInstanceTrafficEnabled(peer)) {
				LOG.INFO(StartupTasks.class, "TrafficEnabled Checking Failed: distribute assets to: " + peer);
				continue;
			}
			String duri = "http://" + peer + ":8080/reparo/v2/heatmap/selcollector";
			JSONObject payload = new JSONObject();
			JSONArray assetPayload = new JSONArray();
			List<String> assetids = peersLoad.get(peer);
			if (null != assetids && !assetids.isEmpty()) {
				assetPayload.addAll(assetids);
			}
			payload.put("assets", assetPayload);
			StringEntity stringEntity;
			try {
				stringEntity = new StringEntity(payload.toString(),ContentType.APPLICATION_JSON);
				String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
				String response = NetworkUtil.perform(duri, stringEntity, OpType.POST, null, null, null, null,
						tfToken, null,
						NetworkUtil.PROXY_TIMEOUT, false);
				if(!StringUtils.isBlank(response)){
					triggerredPeers.add(peer);
					LOG.INFO(this, "sel collection distribution response :"+ response);
				}
				
			} catch (Exception e) {
				LOG.ERROR(this, e, "error calling " + peer + " to do sensor collection");
			}
		}
		int stopValue = triggerredPeers.size();
		long startValue = LockService.getInstance().getKeyValue(SEL_KEY);
		long start = System.currentTimeMillis() / 1000;
		long end = System.currentTimeMillis()/1000;
		try {
			while(startValue != stopValue){
				try {
					Thread.sleep(60000);
					end = System.currentTimeMillis()/1000;
					LOG.INFO(this, "check sel collection..."+(end - start)/60);
					startValue = LockService.getInstance().getKeyValue(SEL_KEY);
					long interval = end - start;
					if(!PaasContext.isProduction()){
						if(interval > 600) break;
					}else{
						if(interval > 3600 * 6) {
							LOG.INFO(this, "time out waiting for sel finished");
							break;
						}
					}
				} catch (Exception e) {
					// ignore
				}
			}
		} finally {
			LockService.getInstance().releaseKey(SEL_KEY);
		}
		String content = String.format("take %s secs to load sel logs on %s  instances : %s", end-start,triggerredPeers.size(),StringUtils.join(triggerredPeers, ","));
		//EmailClient.getInstance().sendHTML("sel check notification", content,PaasContext.getProperty("email.notify.bcc", "lege@ebay.com"), null, null);
		LOG.INFO(this, String.format("take %s secs to load sel logs", end-start));
	}

}
