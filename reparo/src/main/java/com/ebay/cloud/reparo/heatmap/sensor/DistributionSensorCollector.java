package com.ebay.cloud.reparo.heatmap.sensor;

import java.sql.Connection;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.config.StartupTasks;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.DBManagerNewDB;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipelineSupport;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.ChassisLevelCheckHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertActionHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertAnalyzeHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertPipeline;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.JobFailoverDaemon;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/***
 * Perform sensor data collection in a distribution way. Each instance will do
 * the collection data for one part of all assets.Within this, we can leverage
 * all the computation resources and eliminate OOM issue at some point.
 * 
 * @author lege
 *
 */
public class DistributionSensorCollector extends Collector {

	private List<String> assets;

	private List<String> instances;
	
	Map<String, List<String>> peersLoad = new HashMap<>();

	private long collectionStartTimeSeconds;
	
	private final List<String> exludeInstances = Arrays.asList("slcreparo-2196890.stratus.slc.ebay.com");

	public DistributionSensorCollector(MetricType type, BaseOperationalCache operationalCache) {
		super(type);
	}

	@Override
	public void wrapperAll() {
		SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
				IndexManager.TYPEAHEAD_INDEX);
		List<Entity> entities = sindex.getList();
		if (null != entities && !entities.isEmpty()) {
			assets = new ArrayList<>();
			for (Entity entity : entities) {
				if (entity.getType().equals(IndexManager.ASSET)) {
					if(!PaasContext.isProduction()){
						if(assets.size() > 99)
							break;
					}
					String rr = entity.get(StateConstants.RESERVED_RESOURCE);
					if(StringUtils.endsWithIgnoreCase(rr, "-ISO")) {
						continue;
					}
					assets.add(entity.getName());
				}
			}
			LOG.DEBUG(this, String.format("loaded total %s assets", assets.size()));
		}

	}

	@Override
	public void wrapperTargets(List<String> targets) {

	}

	@Override
	public boolean initCollectorInternal() {
		if (null != assets && !assets.isEmpty()) {
			PeersManager peersManager = PeersManager.getInstance();
			instances = new ArrayList<>(peersManager.getActivePeers());
			Iterator<String> iterator = instances.iterator();
			while(iterator.hasNext()){
				String peer = iterator.next();
				if (!NetworkUtil.ping(peer)) {
					LOG.INFO(StartupTasks.class, "Ping Failed: Skipping distribute assets to  " + peer);
					iterator.remove();
				} else if (!JobFailoverDaemon.isInstanceTrafficEnabled(peer)) {
					LOG.INFO(StartupTasks.class, "TrafficEnabled Checking Failed: distribute assets to: " + peer);
					iterator.remove();
				}else if(exludeInstances.contains(peer)){
					LOG.INFO(this, "wrong pro instance");
					iterator.remove();
				}
			}
			int peerSize = instances.size();
			if(peerSize == 0) return false;

			Collections.sort(assets);
			Collections.sort(instances);
			peersLoad.clear();
			int avgNum = (assets.size() + peerSize - 1) / peerSize;
			LOG.INFO(this, String.format("avg num on %s valid instance is %s", peerSize,avgNum));
			for (int i = 0; i < assets.size(); i++) {
				String asset = assets.get(i);
				String peer = instances.get(i % peerSize);
				if (peersLoad.containsKey(peer)) {
					peersLoad.get(peer).add(asset);
				} else {
					List<String> assetList = new ArrayList<>();
					assetList.add(asset);
					peersLoad.put(peer, assetList);
				}
			}
			for(String key : peersLoad.keySet()){
				LOG.INFO(this, String.format("%s assets distributed on instance %s", peersLoad.get(key).size(),key));
			}
			LOG.INFO(this, String.format("sensor distribution assignment summary: assets=%s, peers=%s, maxAssetsPerPeer=%s",
					assets.size(), peerSize, avgNum));
			return true;
		}
		return false;
	}

	@Override
	public void loadComponentMetrics() {
		collectionStartTimeSeconds = System.currentTimeMillis() / 1000;
		List<String> triggerredPeers = new ArrayList<>();
		List<String> pendingAssets = new ArrayList<>();
		for (String peer : instances) {
			List<String> assignedAssets = peersLoad.get(peer);
			List<String> assetids = new ArrayList<>();
			if (null != assignedAssets) {
				assetids.addAll(assignedAssets);
			}
			assetids.addAll(pendingAssets);
			if (assetids.isEmpty()) {
				continue;
			}
			if (!NetworkUtil.ping(peer)) {
				LOG.INFO(StartupTasks.class, "Ping Failed: Skipping distribute assets to  " + peer);
				pendingAssets = assetids;
				continue;
			} else if (!JobFailoverDaemon.isInstanceTrafficEnabled(peer)) {
				LOG.INFO(StartupTasks.class, "TrafficEnabled Checking Failed: distribute assets to: " + peer);
				pendingAssets = assetids;
				continue;
			}
			String duri = "http://" + peer + ":8080/reparo/v2/heatmap/sensorcollector";
			JSONObject payload = new JSONObject();
			JSONArray assetPayload = new JSONArray();
			assetPayload.addAll(assetids);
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
					pendingAssets.clear();
					LOG.INFO(this, "distribution response :"+ response);
				} else {
					pendingAssets = assetids;
					LOG.WARN(this, "empty distribution response from " + peer + "; reassigning its assets");
				}
				
			} catch (Exception e) {
				pendingAssets = assetids;
				LOG.ERROR(this, e, "error calling " + peer + " to do sensor collection");
			}
		}
		LOG.INFO(this, String.format("sensor distribution dispatch summary: collectionStart=%s, assets=%s, acceptedPeers=%s, undispatchedAssets=%s",
				collectionStartTimeSeconds, assets.size(), triggerredPeers.size(), pendingAssets.size()));
		if (!pendingAssets.isEmpty()) {
			LOG.WARN(this, String.format("unable to dispatch %s assets; previous global records will be retained",
					pendingAssets.size()));
		}
		if (triggerredPeers.isEmpty()) {
			LOG.ERROR(this, "no peer accepted sensor collection work");
			return;
		}
		long start = System.currentTimeMillis() / 1000;
		PeerStatus status = null;
		int pollCount = 0;
		try {
			LOG.INFO(this, "start sleeping for sensor collection result");
			Thread.sleep(3*60*60000);
		} catch (Exception e) {
			LOG.ERROR(this, e, "error waiting sensor collection result>>>"+e.getMessage());
		}
		while (true) {
			pollCount++;
			status = isAllPeerFinished(triggerredPeers);
			long end = System.currentTimeMillis() / 1000;
			if (pollCount % 10 == 0) {
				LOG.INFO(this, String.format("sensor distribution polling: collectionStart=%s, status=%s, elapsedMinutes=%s",
						collectionStartTimeSeconds, status, (end - collectionStartTimeSeconds) / 60));
			}
			if ((end - start) / 3600 >= 11){
				LOG.INFO(this, "time out waitting sensor colleciton result, abort this around check");
				break;
			}
			if (status == PeerStatus.ERROR || status == PeerStatus.DONE)
				break;
			try {
				// check 1 minute interval
				Thread.sleep(60000);
			} catch (InterruptedException e) {
				LOG.ERROR(this, e, "error checking sensor collection result");
				break;
			}
		}
		List<String> finishedPeers = getFinishedPeers(triggerredPeers);
		List<String> unfinishedPeers = new ArrayList<>(triggerredPeers);
		unfinishedPeers.removeAll(finishedPeers);
		LOG.INFO(this, String.format("sensor distribution completion summary: collectionStart=%s, status=%s, triggeredPeers=%s, finishedPeers=%s, unfinishedPeers=%s, elapsedMinutes=%s",
				collectionStartTimeSeconds, status, triggerredPeers.size(), finishedPeers.size(),
				StringUtils.join(unfinishedPeers, ","), (System.currentTimeMillis() / 1000 - collectionStartTimeSeconds) / 60));
		if (!finishedPeers.isEmpty()) {
			try {
				mergeSensorData(finishedPeers);
				if (finishedPeers.size() != triggerredPeers.size()) {
					LOG.WARN(this, String.format("running alert handlers after merging partial sensor results from %s of %s peers",
							finishedPeers.size(), triggerredPeers.size()));
				}
				IMetricManager sensorMetricManager = new SensorManager();
				sensorMetricManager.setCollector(new SensorCollector());
				sensorMetricManager.setStorage(new MetricsStorage(MetricType.SENSOR_METRIC));
				AlertHandlerPipeline pipeline = new SensorAlertPipeline();
				sensorMetricManager.setAlertHandlerPipeline(pipeline);
				pipeline.addAlertHandler(new ChassisLevelCheckHandler());
				pipeline.addAlertHandler(new SensorAlertAnalyzeHandler());
				pipeline.addAlertHandler(new SensorAlertActionHandler());
				AlertHandlerPipelineSupport pipelineSupport = new AlertHandlerPipelineSupport(pipeline);
				pipelineSupport.invoke(null);
				LOG.INFO(this, String.format("sensor distribution alert pipeline started: collectionStart=%s, finishedPeers=%s, triggeredPeers=%s",
						collectionStartTimeSeconds, finishedPeers.size(), triggerredPeers.size()));
			} catch (Exception e) {
				LOG.ERROR(this, e,"error loading sensor data");
			}
		} else {
			LOG.WARN(this, "no fresh peer sensor tables available to merge");
		}

	}

	protected PeerStatus isAllPeerFinished(List<String> peers) {
		if (null == peers || peers.isEmpty())
			return PeerStatus.ERROR;
		if (isNewDbEnabled()) {
			try {
				return getFinishedPeers(peers).size() == peers.size() ? PeerStatus.DONE : PeerStatus.INFIGHT;
			} catch (Exception e) {
				LOG.ERROR(this, e, "error query sensor tmp tables from db");
				return PeerStatus.ERROR;
			}
		}
		return PeerStatus.ERROR;
	}

	protected List<String> getFinishedPeers(List<String> peers) {
		List<String> finishedPeers = new ArrayList<>();
		if (null == peers || peers.isEmpty() || !isNewDbEnabled()) {
			return finishedPeers;
		}
		String querySql = "show table status from reparodb2 where name like 'reparo_heatmap_sensor_records_%'";
		Set<String> sensorTables = querySensorTables(querySql);
		if (sensorTables == null) {
			LOG.ERROR(this, "error query sensor tmp tables from db with sql " + querySql);
			return finishedPeers;
		}
		for (String peer : peers) {
			String tableName = getPeerTableName(peer);
			if (sensorTables.contains(tableName)) {
				finishedPeers.add(peer);
			}
		}
		return finishedPeers;
	}

	private String getPeerTableName(String peer) {
		String nodeName = peer.replace(".", "_");
		nodeName = nodeName.replace("-", "");
		return "reparo_heatmap_sensor_records_" + nodeName;
	}

	protected boolean isNewDbEnabled() {
		return DBManagerNewDB.getInstance().isEnabled();
	}

	protected Set<String> querySensorTables(String querySql) {
		return DBAccess.queryNewDB(new ResultSetHandler<Set<String>>() {
			@Override
			public Set<String> handle(java.sql.ResultSet resultSet) throws java.sql.SQLException {
				Set<String> tmpTables = new HashSet<String>();
				while (resultSet.next()) {
					String tableName = resultSet.getString("Name");
					Timestamp createTime = resultSet.getTimestamp("Create_time");
					if (!StringUtils.endsWith(tableName, "_tmp") && createTime != null
							&& createTime.getTime() / 1000 >= collectionStartTimeSeconds) {
						tmpTables.add(tableName);
					}
				}
				return tmpTables;
			}
		}, querySql);
	}

	protected void mergeSensorData(List<String> peers) throws Exception {
		try {
			String tmpTable = "reparo_heatmap_sensor_records_tmp";
			String sensorTable = "reparo_heatmap_sensor_records";
			String previousTable = sensorTable + "_previous";
			LOG.INFO(this, String.format("sensor distribution merge start: collectionStart=%s, requestedPeers=%s",
					collectionStartTimeSeconds, peers.size()));
			executeUpdate("DROP TABLE IF EXISTS " + tmpTable);
			executeUpdate("CREATE TABLE " + tmpTable + " LIKE " + sensorTable);
			executeUpdate("INSERT INTO " + tmpTable
					+ " SELECT assetid,payload,hasAlert,record_time FROM " + sensorTable);

			List<String> distriTbs = new ArrayList<>();
			unionTableData(tmpTable,peers,distriTbs);
			if (distriTbs.isEmpty()) {
				executeUpdate("DROP TABLE IF EXISTS " + tmpTable);
				throw new Exception("no peer sensor tables were consumed");
			}

			executeUpdate("DROP TABLE IF EXISTS " + previousTable);
			executeUpdate("RENAME TABLE " + sensorTable + " TO " + previousTable + ", "
					+ tmpTable + " TO " + sensorTable);
			for (String tb : distriTbs) {
				try {
					executeUpdate("DROP TABLE IF EXISTS " + tb);
				} catch (Exception e) {
					LOG.WARN(this, "failed to drop consumed peer table " + tb);
				}
			}
			executeUpdate("DROP TABLE IF EXISTS " + previousTable);
			LOG.INFO(this, String.format("sensor distribution merge summary: collectionStart=%s, requestedPeers=%s, consumedPeers=%s, consumedTables=%s, publication=atomic",
					collectionStartTimeSeconds, peers.size(), distriTbs.size(), StringUtils.join(distriTbs, ",")));
			} catch (Exception e) {
				LOG.ERROR(this, e, "error batch sql");
				throw e;
			}
	}
	/**
	 * try this to prevent  Multi-statement transaction required more than 'max_binlog_cache_size'  error
	 * @param tmpTable
	 * @param peers
	 * @param Distables
	 * @throws Exception
	 */
	protected void unionTableData(String tmpTable,List<String> peers,List<String> Distables) throws Exception{
		int index = 0;
		for(String peer : peers){
			try {
				StringBuffer sql = new StringBuffer();
				sql.append("REPLACE INTO ").append(tmpTable);
				String tableName = getPeerTableName(peer);
				sql.append(" select assetid,payload,hasAlert,record_time from `").append(tableName).append("`");
				int result = executeUpdate(sql.toString());
				index++;
				Distables.add(tableName);
				LOG.INFO(this, "merged data result from instance "+peer+" is "+result+" , successfully index "+index);
				
			}catch(Exception ignore) {
				LOG.ERROR(this, "merged data result from instance "+peer+" error >>"+ignore.getMessage());
			}
		}
	}

	private int executeUpdate(String sql) throws Exception {
		try (Connection connection = DBManagerNewDB.getInstance().getConnection();
				Statement statement = connection.createStatement()) {
			return statement.executeUpdate(sql);
		}
	}


	enum PeerStatus {
		INFIGHT, ERROR, DONE;
	}

}
