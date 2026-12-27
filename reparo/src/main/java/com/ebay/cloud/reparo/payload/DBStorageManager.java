package com.ebay.cloud.reparo.payload;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.sql.Blob;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.AlertFactory;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.action.EventAction;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlertRecord;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCacheFilter;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;




public class DBStorageManager implements StorageManager {

	
	public static final String HAVE_ALERT = "haveAlert";
	public static final String ALERT_DATE = "alertDate";
	
	private static List<Entity> cachedAllMetrics = new ArrayList<>();
	private static long cacheTime = System.currentTimeMillis()/1000;
	private static long cachedTimeOut = PaasContext.getLongProperty("heatmap.allmetric.cache.timeout", 1200);
	
	public enum FAULTY_ALERTS_QUERY_TYPE{
		LATEST,ALL,HISTORY
	}

	private static final int BATCH_EXECUTE_FAILED = -3;

	private boolean isUpdateSuccessful(int rowsUpdated) {
		return rowsUpdated > 0;
	}

	private boolean isBatchSuccessful(int[] rowsUpdated) {
		if (rowsUpdated == null || rowsUpdated.length == 0) {
			return false;
		}
		for (int row : rowsUpdated) {
			if (row == BATCH_EXECUTE_FAILED) {
				return false;
			}
		}
		return true;
	}

	private boolean isDmlSql(String sql) {
		if (StringUtils.isBlank(sql)) {
			return false;
		}
		String normalized = sql.trim().toLowerCase();
		return normalized.startsWith("insert")
				|| normalized.startsWith("update")
				|| normalized.startsWith("delete")
				|| normalized.startsWith("replace");
	}

	private boolean isSqlExecutionSuccessful(String sql, int rowsUpdated) {
		if (rowsUpdated > 0) {
			return true;
		}
		if (rowsUpdated == 0 && !isDmlSql(sql)) {
			return true;
		}
		return false;
	}

	private int[] executeBatch(String sql, List<Object[]> batchParams) {
		if (batchParams == null || batchParams.isEmpty()) {
			return new int[0];
		}
		return DBAccess.batch(sql, batchParams.toArray(new Object[batchParams.size()][]));
	}

	private int[] executeBatchNewDB(String sql, List<Object[]> batchParams) {
		if (batchParams == null || batchParams.isEmpty()) {
			return new int[0];
		}
		return DBAccess.batchNewDB(sql, batchParams.toArray(new Object[batchParams.size()][]));
	}

	private int[] executeBatchSql(String... sqlStatements) {
		if (sqlStatements == null || sqlStatements.length == 0) {
			return new int[0];
		}
		int[] results = new int[sqlStatements.length];
		try {
			for (int i = 0; i < sqlStatements.length; i++) {
				String sql = sqlStatements[i];
				int rowsUpdated = DBAccess.update(sql);
				if (isSqlExecutionSuccessful(sql, rowsUpdated)) {
					results[i] = rowsUpdated;
				} else {
					results[i] = BATCH_EXECUTE_FAILED;
					throw new Exception("executeBatchSql failed: no rows updated for sql index " + i);
				}
			}
            return results;
		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
        return new int[0];
	}

	private int[] executeBatchSqlNewDB(String... sqlStatements) {
		if (sqlStatements == null || sqlStatements.length == 0) {
			return new int[0];
		}
		int[] results = new int[sqlStatements.length];
		try {
			for (int i = 0; i < sqlStatements.length; i++) {
				String sql = sqlStatements[i];
				int rowsUpdated = DBAccess.updateNewDB(sql);
				if (isSqlExecutionSuccessful(sql, rowsUpdated)) {
					results[i] = rowsUpdated;
				} else {
					results[i] = BATCH_EXECUTE_FAILED;
					throw new Exception("executeBatchSqlNewDB failed: no rows updated for sql index " + i);
				}
			}
            return results;
		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
        return new int[0];
	}

	private String buildPlaceholders(int size) {
		StringBuilder placeholders = new StringBuilder();
		for (int i = 0; i < size; i++) {
			if (i > 0) {
				placeholders.append(",");
			}
			placeholders.append("?");
		}
		return placeholders.toString();
	}

	private String buildCacheSelectSql(String cacheName, boolean hasAlert, int size) {
		StringBuilder sql = new StringBuilder();
		sql.append("select assetid,payload,hasAlert,record_time from ").append(cacheName);
		if (hasAlert) {
			sql.append(" where hasAlert = 1 and assetid in (");
		} else {
			sql.append(" where assetid in (");
		}
		sql.append(buildPlaceholders(size)).append(")");
		return sql.toString();
	}

	@Override
	public boolean addAssetPayloadRecord(PayloadRecord payload) {
		try {
			String sql = "insert into reparo_asset_payload(rack,assetid,payload,last_report) values(?,?,?,?)";
			byte[] dataBytes = payload.getPayload().getBytes(StandardCharsets.UTF_8);
			int rowsUpdated = DBAccess.updateNewDB(sql, payload.getRack(), payload.getAssetid(), dataBytes,
					payload.getLastReport());
			if (isUpdateSuccessful(rowsUpdated)) {
				return true;
			}
			throw new Exception("failed to add payload");
		} catch(Exception e) {
			LOG.ERROR(DBStorageManager.class, e, "Failure add payload for asset: "+payload.getAssetid());
		}
		return false;
	}
	
	@Override
    public boolean updateAssetPayloadRecordLastReport(PayloadRecord payload) {
        try {
			String sql = "update reparo_asset_payload set last_report=? where id=(select max(id) from reparo_asset_payload where assetid=?) and assetid=?";
			int rowsUpdated = DBAccess.updateNewDB(sql, payload.getLastReport(), payload.getAssetid(), payload.getAssetid());
			if (isUpdateSuccessful(rowsUpdated)) {
				return true;
			}
			throw new Exception("failed to update payload last report");
        } catch(Exception e) {
            LOG.ERROR(DBStorageManager.class, e, "Failure update payload for asset: "+payload.getAssetid());
        }
        return false;
    }

	@Override
	public PayloadRecord getAssetLatestPayload(String assetid) {
		try {
			String querySql = "select * from reparo_asset_payload where assetid=? order by last_report desc limit 1";
			PayloadRecord record = null;
			PayloadRecord queryResult = DBAccess.queryNewDB(new ResultSetHandler<PayloadRecord>() {
				@Override
				public PayloadRecord handle(ResultSet rs) throws SQLException {
					PayloadRecord record = null;
					while (rs.next()) {
						record = new PayloadRecord();
						record.setAssetid(rs.getString("assetid"));
						record.setRack(rs.getString("rack"));
						byte[] payloadBytes = rs.getBytes("payload");
						String payload = payloadBytes != null
								? new String(payloadBytes, StandardCharsets.UTF_8)
								: rs.getString("payload");
						record.setPayload(payload);
						record.setLastReport(rs.getTimestamp("last_report").toString());
						record.setCreateTime(rs.getTimestamp("createTime"));
					}
					return record;
				}
			}, querySql, assetid);
            return queryResult;
		} catch (Exception e) {
			LOG.ERROR(DBStorageManager.class, "failure quering db for loading payload");
		}
		return null;
	}
	
	
	/**
	 * filter out assets that have alerts
	 */
	@Deprecated
	@Override
	public Map<String, Boolean> determineAlert(List<EventAlert> eventAlerts){
		long start = System.currentTimeMillis();
		Map<String, Boolean> alertMap = new HashMap<>();
		Map<String, List<String>> faultAlertsMap = new HashMap<>();
		List<String> assetids = new ArrayList<>();
		for(EventAlert eAlert : eventAlerts){
			assetids.add(eAlert.getTarget());
			faultAlertsMap.put(eAlert.getTarget(),eAlert.getFaultyAlertItems());
		}
		for(MetricType type : MetricType.values()){
			String cacheName = SensorCacheFilter.CACHE_NAME_PREFIX+type.getType()+SensorCacheFilter.CACHE_NAME_SUFFIX;
			List<Entity> metrics = getListFromCache(assetids, cacheName);
			for(Entity mEntity : metrics){
				if(StringUtils.equalsIgnoreCase(mEntity.get(HAVE_ALERT), "true")){
					for(String key : mEntity.getKeys()){
						if(StringUtils.endsWithIgnoreCase(key, MetricConstants.METRICS_NEED_ALERT) && StringUtils.equalsIgnoreCase(mEntity.get(key), "true")){
							if (faultAlertsMap.get(mEntity.getName()).contains(key)){
								//ASSETXXXX.sensor.PSU.needalert
								String faultyAlertKey = mEntity.getName()+"."+key;
								alertMap.put(faultyAlertKey,true);
							}
						}
					}
				}
			}
		}
		LOG.INFO(this, String.format("cost %s secs to determine %s Alert", System.currentTimeMillis()/1000 - start,eventAlerts.size()));
		return alertMap;
	}
	
	
	/**
	 * filter out assets that have faulty alerts
	 */
	@Override
	public Map<String, Integer> determineFaultyAlert(List<String> assetids) {
		long start = System.currentTimeMillis()/1000;
		Map<String, Integer> faultyCountMap = new HashMap<>();
		if(assetids.isEmpty()) return faultyCountMap;
		try {
			StringBuffer query = new StringBuffer();
			query.append("select assetid,GROUP_CONCAT(event_type SEPARATOR ',') as types from reparo_asset_alert_event where assetid in (");
			int i = 0;
			for(String asset: assetids){
				if(i < assetids.size() - 1){
					query.append("'").append(asset).append("',");
				}else{
					query.append("'").append(asset).append("'");
				}
				++i;
			}
			query.append(") group by assetid");
			Map<String, Integer> queryResult = DBAccess.query(new ResultSetHandler<Map<String, Integer>>() {
				@Override
				public Map<String, Integer> handle(ResultSet rs) throws SQLException {
					Map<String, Integer> result = new HashMap<>();
					while (rs.next()) {
						String types = rs.getString("types");
						String[] typeArray = types.split(",");
						Map<String, Boolean> calMap = new HashMap<>();
						for (String tp : typeArray) {
							if (calMap.containsKey(tp)) {
								continue;
							}
							if (result.containsKey(tp)) {
								result.put(tp, result.get(tp) + 1);
							} else {
								result.put(tp, 1);
							}
							calMap.put(tp, true);
						}
					}
					return result;
				}
							  }, query.toString());
            faultyCountMap = queryResult;
		} catch (Exception e) {
			LOG.ERROR(this, e,"error determine faulty alert");
		}
		LOG.INFO(this, String.format("cost %s secs to determine %s  alerts whether to be faulty alerts", System.currentTimeMillis()/1000 - start, assetids.size()));
		return faultyCountMap;
	}
	
	@Override
	public boolean addAssetFaultEvent(EventAlert eventAlert) {
		if(!eventAlert.isFault()) return true;
		String faultyType = eventAlert.getAlertType();
		StringBuffer sql = new StringBuffer();
		try {
			int batchNum = 0;
			Integer queryResult = DBAccess.query(new ResultSetHandler<Integer>() {
				@Override
				public Integer handle(ResultSet rs) throws SQLException {
					int batchNum = 0;
					while (rs.next()) {
						batchNum = rs.getInt("batch_num");
					}
					return batchNum;
				}
			}, "select max(batch_num) as batch_num from reparo_asset_alert_event where assetid=? and event_type=?",
					eventAlert.getTarget(), faultyType);
            batchNum = queryResult;
			// current batch num
			batchNum = batchNum + 1;
			sql = new StringBuffer();
			String tmpTable = "reparo_asset_alert_"+faultyType+"_event";

			sql = new StringBuffer();
			sql.append("insert into ").append(tmpTable)
					.append("(assetid,event_type,sub_type,faulty_type,faulty_message,status,batch_num ) values (?,?,?,?,?,?,?) ")
					.append("on duplicate key update event_type=values(event_type),sub_type=values(sub_type),")
					.append("faulty_type=values(faulty_type),faulty_message=values(faulty_message),")
					.append("status=values(status),createTime=current_timestamp,processTime=null,batch_num=values(batch_num)");
			List<Object[]> batchParams = new ArrayList<>();
			List<FaultyAlert> faultyAlerts = eventAlert.getFaultyAlerts();
			if(null != faultyAlerts && !faultyAlerts.isEmpty()){
				for(int i = 0 ; i < faultyAlerts.size(); i ++){
					FaultyAlert fAlert = faultyAlerts.get(i);
					String faultyMessage = fAlert.getFaultyMessage();
					if(StringUtils.isNotBlank(faultyMessage)){
						if (faultyMessage.getBytes().length > 500 ){
							faultyMessage = faultyMessage.substring(0, 500);
						}
					}
					String targetId = fAlert.getAlert().getTarget();
					String type = fAlert.getAlert().getType();
					String itemName = fAlert.getAlert().itemName();
					String faultyTypes = fAlert.getFaultyTypes();
					String status = fAlert.getStatus();
					batchParams.add(new Object[]{targetId, type, itemName, faultyTypes, faultyMessage, status, batchNum});
				}
				if(StringUtils.isNotBlank(eventAlert.getFaultyMessage())){
					String faultyMessage = eventAlert.getFaultyMessage();
					if (faultyMessage.getBytes().length > 500 ){
						faultyMessage = faultyMessage.substring(0, 500);
					}
					String targetId =eventAlert.getTarget();
					String type = eventAlert.getAlertType();
					String itemName = type.split("_")[0];
					String faultyTypes = type;
					String status = "Queued";
					batchParams.add(new Object[]{targetId, type, itemName, faultyTypes, faultyMessage, status, batchNum});
				}
				
			}else{
				String faultyMessage = eventAlert.getFaultyMessage();
				if(StringUtils.isNotBlank(faultyMessage)){
					if (faultyMessage.getBytes().length > 500 ){
						faultyMessage = faultyMessage.substring(0, 500);
					}
				}
				String targetId =eventAlert.getTarget();
				String type = eventAlert.getFaultType();
				String itemName = type.split("_")[0];
				String faultyTypes = type;
				String status = "Queued";
				batchParams.add(new Object[]{targetId, type, itemName, faultyTypes, faultyMessage, status, batchNum});
			}
			int [] count = executeBatch(sql.toString(), batchParams);
            LOG.INFO(this, String.format("added %s faulty event for asset %s of type %s ", count.length,eventAlert.getTarget(),faultyType));
            return count.length > 0;
		} catch (Exception e) {
			LOG.ERROR(this,e,"add faulty event error :"+sql);
		}
		return false;
	}
	
	
	
	public boolean refreshAssetFaultEvent(EventAlert eventAlert) {
		if(!eventAlert.isFault()) return true;
		String faultyType = eventAlert.getAlertType();
		StringBuffer sql = new StringBuffer();
		try {
			int batchNum = 0;
			Integer queryResult = DBAccess.query(new ResultSetHandler<Integer>() {
				@Override
				public Integer handle(ResultSet rs) throws SQLException {
					int batchNum = 0;
					while (rs.next()) {
						batchNum = rs.getInt("batch_num");
					}
					return batchNum;
				}
			}, "select max(batch_num) as batch_num from reparo_asset_alert_event where assetid=? and event_type=?",
					eventAlert.getTarget(), faultyType);
            batchNum = queryResult;
			// current batch num
			batchNum = batchNum + 1;
			sql = new StringBuffer();
			sql.append("insert into reparo_asset_alert_event (assetid,event_type,sub_type,faulty_type,faulty_message,status,batch_num ) values (?,?,?,?,?,?,?)") ;
			List<Object[]> batchParams = new ArrayList<>();
			List<FaultyAlert> faultyAlerts = eventAlert.getFaultyAlerts();
			if(null != faultyAlerts && !faultyAlerts.isEmpty()){
				for(int i = 0 ; i < faultyAlerts.size(); i ++){					
					FaultyAlert fAlert = faultyAlerts.get(i);
					String faultyMessage = fAlert.getFaultyMessage();
					if(StringUtils.isNotBlank(faultyMessage)){
						if (faultyMessage.getBytes().length > 500 ){
							faultyMessage = faultyMessage.substring(0, 500);
						}
					}
					String targetId = fAlert.getAlert().getTarget();
					String type = fAlert.getAlert().getType();
					String itemName = fAlert.getAlert().itemName();
					String faultyTypes = fAlert.getFaultyTypes();
					String status = fAlert.getStatus();
					batchParams.add(new Object[]{targetId, type, itemName, faultyTypes, faultyMessage, status, batchNum});
				}
				if(StringUtils.isNotBlank(eventAlert.getFaultyMessage())){
					String faultyMessage = eventAlert.getFaultyMessage();
					if (faultyMessage.getBytes().length > 500 ){
						faultyMessage = faultyMessage.substring(0, 500);
					}
					String targetId =eventAlert.getTarget();
					String type = eventAlert.getAlertType();
					String itemName = type.split("_")[0];
					String faultyTypes = type;
					String status = "Queued";
					batchParams.add(new Object[]{targetId, type, itemName, faultyTypes, faultyMessage, status, batchNum});
				}
				
			}else{
				String faultyMessage = eventAlert.getFaultyMessage();
				if(StringUtils.isNotBlank(faultyMessage)){
					if (faultyMessage.getBytes().length > 500 ){
						faultyMessage = faultyMessage.substring(0, 500);
					}
				}
				String targetId =eventAlert.getTarget();
				String type = eventAlert.getFaultType();
				String itemName = type.split("_")[0];
				String faultyTypes = type;
				String status = "Queued";
				batchParams.add(new Object[]{targetId, type, itemName, faultyTypes, faultyMessage, status, batchNum});
			}
			int [] count = executeBatch(sql.toString(), batchParams);
            LOG.INFO(this, String.format("added %s faulty event for asset %s of type %s ", count.length,eventAlert.getTarget(),faultyType));
            return count.length > 0;
		
		} catch (Exception e) {
			LOG.ERROR(this,e,"add faulty event error :"+sql.toString());
		}
		return false;
	}

	@Override
	public boolean updateAssetFaultEvent(EventAlert eventAlert) {
		
		return false;
	}

	@Override
	public List<EventAlert> getAssetFaultEvent(String assetid) {
		 Map<String, EventAlert> eMap = getFaultEvents(Arrays.asList(assetid), null, null, null,null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
		 return new ArrayList<>(eMap.values());
		 
	}

	@Override
	public List<EventAlert> getAssetHistoryEvent(String assetid){
		Map<String, EventAlert> eMap = getFaultEvents(Arrays.asList(assetid), null, null, null, null,null, FAULTY_ALERTS_QUERY_TYPE.HISTORY);
		return new ArrayList<>(eMap.values());
	}
	/**
	 * get faulty alerts within a time range
	 * @param startDate
	 * @param endDate
	 * @return
	 */
	@Override
	public List<FaultyAlert> getFaultyEventsWithinTimeRange(String startDate,String endDate){
		Map<String, EventAlert> eMap = getFaultEvents(null, null, null, null,startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.ALL);
		List<FaultyAlert> faultyAlerts = new ArrayList<>();
		for(EventAlert eAlert : eMap.values()){
			faultyAlerts.addAll(eAlert.getFaultyAlerts());
		}
		return faultyAlerts;
	}
	
	@Override
	public List<EventAlert> getAllLatestFaulyEvents() {
		Map<String, EventAlert> eMap = getFaultEvents(null, null, null, null, null, null,FAULTY_ALERTS_QUERY_TYPE.LATEST);
		return new ArrayList<>(eMap.values());
	}
	
	
	/**
	 * query faulty events with different criteria
	 * @param assetids
	 * @param alertTypes
	 * @param subTypes
	 * @param failureTypes
	 * @param startTime
	 * @param endTime
	 * @param queryType
	 * @return
	 */
	public Map<String, EventAlert> getFaultEvents(List<String> assetids, List<String> alertTypes,List<String> subTypes, List<String> failureTypes,String startTime,String endTime, FAULTY_ALERTS_QUERY_TYPE queryType) {
		StringBuffer sql = new StringBuffer();
		StringBuffer query = new StringBuffer();
		Map<String, EventAlert> result = new HashMap<>();
		try {
			boolean where = false;		
			if(null != assetids && !assetids.isEmpty()){
				query.append(" where assetid in (");
				for(int i = 0 ; i < assetids.size() ; i++){
					if( i < assetids.size() - 1){
						query.append("'").append(assetids.get(i)).append("',");
					}else{
						query.append("'").append(assetids.get(i)).append("'");
					}
				}
				query.append(")");
				where = true;
			}
			if(null != alertTypes && !alertTypes.isEmpty()){
				if(where){
					query.append(" and  event_type in (");
					for(int i = 0 ; i < alertTypes.size() ; i++){
						if(i < alertTypes.size() - 1){
							query.append("'").append(alertTypes.get(i)).append("',");
						}else{
							query.append("'").append(alertTypes.get(i)).append("'");
						}
					}
					query.append(")");
				}else{
					query.append(" where  event_type in (");
					for(int i = 0 ; i < alertTypes.size() ; i++){
						if(i < alertTypes.size() - 1){
							query.append("'").append(alertTypes.get(i)).append("',");
						}else{
							query.append("'").append(alertTypes.get(i)).append("'");
						}
					}
					query.append(")");
					where = true;
				}
			}
	
			if(null != subTypes && !subTypes.isEmpty()){
				if(where){
					query.append(" and sub_type in (");
					for(int i = 0; i < subTypes.size() ;i++){
						if(i < subTypes.size() -1){
							query.append("'").append(subTypes.get(i)).append("',");
						}else{
							query.append("'").append(subTypes.get(i)).append("'");
						}
					}
					query.append(") ");
				}else{
					query.append(" where sub_type in (");
					for(int i = 0; i < subTypes.size() ;i++){
						if(i < subTypes.size() -1){
							query.append("'").append(subTypes.get(i)).append("',");
						}else{
							query.append("'").append(subTypes.get(i)).append("'");
						}
					}
					query.append(") ");
					where = true;
				}
			}
			if(null != failureTypes && !failureTypes.isEmpty()){
				if(where){
					query.append(" and ");
				}else{
					where = true;
					query.append(" where ");
				}
				for(int i = 0 ; i < failureTypes.size() ; i++){
					if(i < failureTypes.size() - 1){
						query.append("  faulty_type like  '%").append(failureTypes.get(i)).append("%' and ");
					}else{
						query.append("  faulty_type like  '%").append(failureTypes.get(i)).append("%'  ");
					}
				}
			}
			if (StringUtils.isNotBlank(startTime)) {
				if (where) {
					query.append(" and createTime >= '").append(startTime).append("'");
				} else {
					query.append(" where createTime>='").append(startTime).append("'");
					where = true;
				}
			}
			if (StringUtils.isNotBlank(endTime)) {
				if (where) {
					query.append(" and createTime <= '").append(endTime).append("'");
				} else {
					query.append(" where createTime<='").append(endTime).append("'");
					where = true;
				}
			}
			

			if (queryType == FAULTY_ALERTS_QUERY_TYPE.ALL) {
				sql.append("select * from reparo_asset_alert_event ");
				sql.append(query.toString());
				sql.append(" union all ");
				sql.append(" select * from reparo_asset_alert_event_history ").append(query.toString()).append(" order by createTime desc ");
			} else if (queryType == FAULTY_ALERTS_QUERY_TYPE.LATEST) {
				query.append(" order by createTime desc ");
				sql.append("select * from reparo_asset_alert_event ");
				sql.append(query.toString());
			} else if (queryType == FAULTY_ALERTS_QUERY_TYPE.HISTORY) {
				query.append(" order by createTime desc ");
				sql.append("select * from reparo_asset_alert_event_history ");
				sql.append(query.toString());
			}
			Map<String, EventAlert> queryResult = DBAccess.query(new ResultSetHandler<Map<String, EventAlert>>() {
				@Override
				public Map<String, EventAlert> handle(ResultSet rs) throws SQLException {
					return parseFaultyAlertsQueryResult(rs);
				}
			}, sql.toString());
            result = queryResult;

		} catch (Exception e) {
			LOG.ERROR(this, e, "query faulty alerts error with sql " + sql.toString());
		}
		return result;
	}
	
	private Map<String, EventAlert> parseFaultyAlertsQueryResult(ResultSet resultSet){
		Map<String, EventAlert> result = new HashMap<>();
		int count = 0;
		try {
			if(null == resultSet) return result;
			while (resultSet.next()) {
				try {
					String target = resultSet.getString("assetid");
					String type = resultSet.getString("event_type");
					String item = resultSet.getString("sub_type");
					String faultyTypes = resultSet.getString("faulty_type");
					String faultyMessage = resultSet.getString("faulty_message");
					String createTime = resultSet.getTimestamp("createTime").toString();
					String status = resultSet.getString("status");
					String processTime = "";
					try {
						processTime = resultSet.getTimestamp("processTime").toString();
					} catch (Exception e) {
						//ignore
					}
					Alert alert = AlertFactory.makeAlert(type, item, target);
					EventAlertRecord eventAlertRecord;
					if (result.containsKey(target)) {
						eventAlertRecord = (EventAlertRecord) result.get(target);
					} else {
						eventAlertRecord = new EventAlertRecord(target, type);
					}
					eventAlertRecord.addFaultyAlert(alert, faultyMessage, faultyTypes, createTime, processTime,
							status);
					result.put(target, eventAlertRecord);
					count++;
				} catch (Exception e) {
					LOG.ERROR(this, e,e.getMessage());
				}
			}
		} catch (SQLException e) {
			LOG.ERROR(this, e,"parse faulty alerts query result error");
		}
		LOG.INFO(this, "returned faulty events count is "+count);
		return result;
	}
	
	

	/**
	 * if only cache one asset, prefer to update than insert
	 */
	@Override
	public void cache(String assetid, Entity metric, String cacheName) {
		try {
			StringBuffer sql = new StringBuffer();
			String selectSql = buildCacheSelectSql(cacheName, false, 1);
			boolean exist = false;
			Boolean queryResult = DBAccess.queryNewDB(new ResultSetHandler<Boolean>() {
				@Override
				public Boolean handle(ResultSet rs) throws SQLException {
					boolean exist = false;
					while (rs.next()) {
						exist = true;
					}
					return exist;
				}
			}, selectSql, assetid);
            exist = queryResult;
            if(exist){
				updateCache(assetid, metric, cacheName,null);
			}else{
				String metricType = cacheName.split("_")[2];
				boolean hasAlert = false;
				sql = new StringBuffer();
				sql.append("insert into  ").append(cacheName).append("(assetid,payload,hasAlert) values(?,?,?)");
				Entity preEntity = metric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
				Entity curEntity = metric.getSingleChild(MetricConstants.METRICS_CURRENT);
				JsonObject jsonPayload = new JsonObject();
				if(null != preEntity && preEntity.contains(metricType)){
					jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
				}
				if(null != curEntity && curEntity.contains(metricType)){
					jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));
				}
				for(String alertKey : metric.getKeys()){
					if(StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)){
						LOG.DEBUG(this, String.format("add alertkey %s status %s", alertKey,metric.get(alertKey)));
						jsonPayload.addProperty(alertKey, metric.get(alertKey));
						if(StringUtils.equalsIgnoreCase(metric.get(alertKey), "true")){
							hasAlert = true;
						}
					}
				}
				String payload = jsonPayload.toString();
				byte[] payloadBytes = payload.getBytes(StandardCharsets.UTF_8);
				int rowsUpdated = DBAccess.updateNewDB(sql.toString(), assetid, payloadBytes, hasAlert);
				if (!isUpdateSuccessful(rowsUpdated)) {
					throw new Exception("failed to insert cached metric");
				}
				LOG.INFO(this, "created asset metrics "+assetid +" with sql "+sql.toString());
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e,String.format("add asset %s metrics into %s error", assetid,cacheName));
		}
	}

	/**
	 * load all metrics
	 */
	@Override
	public List<Entity> getAllAlertMetricsFromCache( final String cacheName) {
		return getFromCache(cacheName, true);
	}
	
	
	@Override
	public List<Entity> getAllAlertMetricsFromCache(final String cacheName, final List<String> assetList) {
		return getFromCache(cacheName, true, assetList);
	}
	
	
	@Override
	public List<Entity> getAllFromCache(String cacheName) {
		long currentTime = System.currentTimeMillis()/1000;
		if(cachedAllMetrics.isEmpty() || (currentTime - cacheTime) > cachedTimeOut){
			cachedAllMetrics = getFromCache(cacheName, false);
			if(null == cachedAllMetrics){
				cachedAllMetrics = new ArrayList<>();
			}
			cacheTime = currentTime;
			LOG.INFO(this, "get all metrics from db");
		}else{
			LOG.INFO(this, "get all metrics from cache");
		}
		return cachedAllMetrics;
		
	}
	
	private List<Entity> getFromCache(final String cacheName,final boolean hasAlert){
		try {
			long startTime = System.currentTimeMillis() / 1000;
			final String metricType = cacheName.split("_")[2];
			List<Entity> metricsEntityList = new ArrayList<>();
			int groups = PaasContext.getIntProperty("heatmap.querydb.groups", 20);
			Map<String, List<String>> queryGroups = groupQuery(groups);
			ExecutorService executorService = PaasContext.newBlockingThreadPool(groups, 2000);
			List<Future<List<Entity>>> futures = new ArrayList<>();
			for(final Map.Entry<String, List<String>> entry : queryGroups.entrySet()){
				Future<List<Entity>> future = executorService.submit(new Callable<List<Entity>>() {
					@Override
					public List<Entity> call() throws Exception {
						List<Entity> groupResult = new ArrayList<>();
						try {
							List<String> assetids = entry.getValue();
							String query = buildCacheSelectSql(cacheName, hasAlert, assetids.size());
							List<Entity> queriedMetrics = DBAccess.queryNewDB(new ResultSetHandler<List<Entity>>() {
								@Override
								public List<Entity> handle(ResultSet rs) throws SQLException {
									return parseMetricResult(rs, metricType);
								}
							}, query, assetids.toArray(new Object[assetids.size()]));
                            groupResult = queriedMetrics;
                            LOG.DEBUG(this,String.format("loaded %s asset metrics from %s", groupResult.size(),cacheName));
						} catch (Exception e) {
							LOG.ERROR(this,e, "query error for group "+entry.getKey());
						}
						return groupResult;
					}
				});
				futures.add(future);
			}
			executorService.shutdown();
			for(Future<List<Entity>> future : futures){
				try {
					List<Entity> groupResult = future.get(5, TimeUnit.MINUTES);
					metricsEntityList.addAll(groupResult);
				} catch (Exception e) {
					LOG.ERROR(this, e,"error querying db for metrics");
				}
			}
			LOG.INFO(this, String.format("take %s secs to load %s metrics", System.currentTimeMillis()/1000 - startTime,  metricsEntityList.size()));
			return metricsEntityList;
		} catch (Exception e) {
			LOG.ERROR(this, e, "error load asset metrics from "+cacheName);
		}
		return null;
		
	}
	
	
	
	private List<Entity> getFromCache(final String cacheName,final boolean hasAlert, List<String> assetids){
		try {
			final String metricType = cacheName.split("_")[2];
			StringBuffer query = new StringBuffer();
			int i = 0;
			if(hasAlert){
				query.append("select assetid,payload,hasAlert,record_time from ").append(cacheName).append(" where hasAlert = 1 and assetid in (");
			}else{
				query.append("select assetid,payload,hasAlert,record_time from ").append(cacheName).append(" where assetid in (");
			}
			for(String asset: assetids){
				if(i < assetids.size() - 1){
					query.append("'").append(asset).append("',");
				}else{
					query.append("'").append(asset).append("'");
				}
				++i;
			}
			query.append(")");
			List<Entity> groupResult = new ArrayList<>();
			List<Entity> queryResult = DBAccess.queryNewDB(new ResultSetHandler<List<Entity>>() {
				@Override
				public List<Entity> handle(ResultSet rs) throws SQLException {
					return parseMetricResult(rs, metricType);
				}
			}, query.toString());
            groupResult = queryResult;
            LOG.DEBUG(this,String.format("loaded %s asset metrics from %s", groupResult.size(),cacheName));
			return groupResult;
		} catch (Exception e) {
			LOG.ERROR(this, e, "error load asset metrics from "+cacheName);
		}
		return null;
		
	}

	/**
	 * get asset metrics
	 */
	@Override
	public Entity getFromCache(String assetid, String cacheName) {
		try {
			String metricType = cacheName.split("_")[2];
			String sql = "select assetid,payload,hasAlert,record_time from " + cacheName + " where assetid = ?";
			List<Entity> result = new ArrayList<>();
			List<Entity> queryResult = DBAccess.queryNewDB(new ResultSetHandler<List<Entity>>() {
				@Override
				public List<Entity> handle(ResultSet rs) throws SQLException {
					return parseMetricResult(rs, metricType);
				}
			}, sql, assetid);

			if (queryResult != null) {
				result = queryResult;
			}
			if(!result.isEmpty()){
				return result.get(0);
			}
			return null;
		} catch (Exception e) {
			LOG.ERROR(this, e,"error loading metrics from cache");
		}
		return null;
	}

	/***
	 * update asset  metrics
	 */
	@Override
	public void updateCache(String assetid, Entity metricEntity, String cacheName) {
		updateCache(assetid, metricEntity, cacheName, null);
	}
	
	private void updateCache(String assetid, Entity metricEntity, String cacheName,Integer batch_num) {

		try {
			String metricType = cacheName.split("_")[2];
			boolean hasAlert = false;
			JsonObject jsonPayload = new JsonObject();
			Entity preEntity = metricEntity.getSingleChild(MetricConstants.METRICS_PREVIOUS);
			Entity curEntity = metricEntity.getSingleChild(MetricConstants.METRICS_CURRENT);
			
			if(null != preEntity && preEntity.contains(metricType)){
				jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
			}
			if(null != curEntity && curEntity.contains(metricType)){
				jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));
			}
			for(String alertKey : metricEntity.getKeys()){
				if(StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)){
					LOG.DEBUG(this, String.format("add alertkey %s status %s", alertKey,metricEntity.get(alertKey)));
					jsonPayload.addProperty(alertKey, metricEntity.get(alertKey));
					if(StringUtils.equalsIgnoreCase(metricEntity.get(alertKey), "true")){
						hasAlert = true;
					}
				}
			}
			String payload = jsonPayload.toString();
			byte[] payloadBytes = payload.getBytes(StandardCharsets.UTF_8);
			StringBuffer sql = new StringBuffer(); 
			sql.append("update ").append(cacheName).append(" set payload = ?  ,  hasAlert = ? where assetid = ?");
			int rowsUpdated = DBAccess.updateNewDB(sql.toString(), payloadBytes, hasAlert, assetid);
			if (!isUpdateSuccessful(rowsUpdated)) {
				throw new Exception("failed to update cached metric");
			}
			LOG.DEBUG(this, "updated asset metrics "+assetid + " with sql "+sql.toString());
			
		} catch (Exception e) {
			LOG.ERROR(this, e,String.format("update asset %s metrics in %s error ", assetid,cacheName));
		}
	
	}
	@Override
	public void appendCache(List<Entity> metricsList, final String cacheName) {
		
		if(null == metricsList || metricsList.isEmpty() || StringUtils.isBlank(cacheName)) {
			return;
		}
		int defaultGroupSize = 20;
		final String metricType = cacheName.split("_")[2];
		int size = metricsList.size();
		StringBuffer sql = new StringBuffer();
		sql.append("insert into ").append(cacheName).append(" (assetid,payload,hasAlert) values(?,?,?) ON DUPLICATE KEY UPDATE payload=?,hasAlert=?,record_time=now()");
		Map<String, List<Entity>> groupMap = new HashMap<>();
		if(size < defaultGroupSize){
			groupMap.put(MetricConstants.GROUP_PREFIX, metricsList);
		}else{
			for(int i = 0; i < size ; i++){
				String gName = MetricConstants.GROUP_PREFIX+String.valueOf(i/defaultGroupSize);
				List<Entity> groupsEnties = null;
				if(groupMap.containsKey(gName)){
					groupsEnties = groupMap.get(gName);
				}else{
					groupsEnties = new ArrayList<>();
				}
				groupsEnties.add(metricsList.get(i));
				groupMap.put(gName, groupsEnties);
			}
		}
		int threadsize = PaasContext.getIntProperty("heatmap.insert.groups", 30);
		ExecutorService service = PaasContext.newFixedThreadPool(threadsize, 2000);
		List<Future<Boolean>> futures = new ArrayList<>();
		SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd");
		final String date = sdfDate.format(new Date());
		
		for(final Map.Entry<String, List<Entity>> entry : groupMap.entrySet()){
			final String gName = entry.getKey();
			final List<Entity> entities = entry.getValue();
			final String insertSql = sql.toString();
			futures.add(service.submit(new Callable<Boolean>() {
				@Override
				public Boolean call() throws Exception {
					try {
						List<Object[]> batchParams = new ArrayList<>();
						for(Entity metric : entities){
							boolean hasAlert = false;
							String assetid = metric.getName();								
							Entity preEntity = metric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
							Entity curEntity = metric.getSingleChild(MetricConstants.METRICS_CURRENT);
							JsonObject jsonPayload = new JsonObject();
							if(null != preEntity && preEntity.contains(metricType)){
								jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
							}
							if(null != curEntity && curEntity.contains(metricType)){
								jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));
							}
							for(String alertKey : metric.getKeys()){
								if(StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)){
									if(StringUtils.endsWithIgnoreCase(metric.get(alertKey), "true")){
										hasAlert = true;											
									}
									jsonPayload.addProperty(alertKey, metric.get(alertKey));
								}
							}								
							String payload = jsonPayload.toString();
							byte[] payloadBytes = payload.getBytes();
							batchParams.add(new Object[]{assetid, payloadBytes, hasAlert, payloadBytes, hasAlert});
						}

						int[] rowsUpdated = executeBatchNewDB(insertSql, batchParams);
						if (!isBatchSuccessful(rowsUpdated)) {
							throw new Exception("failed to append cache batch");
						}
						LOG.INFO(this, String.format("inserted group %s with size %s", gName,entities.size()));
					} catch (Exception e) {
						LOG.ERROR(this,e,String.format("error add group %s", gName));
						return false;
					}
					return true;
				}
			}));
		}
		service.shutdown();
		int failureCount = 0;
		for(Future<Boolean> future : futures){
			try {
				if(!future.get(10, TimeUnit.MINUTES)){
					failureCount++;
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"error insert data");
			}
			
		}
			
	}

	/**
	 * cacheName  should follow the convention: reparo_heatmap_{metricType}_records 
	 * in which metricType are of types of  "sensor","system","cronus",etc
	 * 
	 * @param metricsList
	 * @param cacheName
	 */

	@Override
	public void cache(List<Entity> metricsList, String cacheName,String nodeName,boolean isDis) {
		if(null == metricsList || metricsList.isEmpty() || StringUtils.isBlank(cacheName)) return;
		boolean success = false;
		long startTime = System.currentTimeMillis() / 1000;
		StringBuffer sql =  new StringBuffer();
		String tmpTable = cacheName+"_"+nodeName+"_tmp";
		sql.append("DROP TABLE IF EXISTS ").append(tmpTable);
		executeUpdateNewDB(sql.toString());
		sql = new StringBuffer();
		sql.append("CREATE TABLE `").append(tmpTable).append("`") .append("(").append("assetid varchar(50) NOT NULL ,payload longblob NOT NULL,hasAlert boolean NOT NULL ,record_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,PRIMARY KEY (assetid)")
		.append(")").append("ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;");
		success = executeUpdateNewDB(sql.toString());
		if(!success) return;
		LOG.INFO(this, "created tmpTable "+tmpTable+" with sql "+sql.toString());
		boolean cacheByStep = PaasContext.getBooleanProperty("heatmap.metrics.cachebystep", true);
		boolean needReplace = true;
		if(cacheByStep){
			cacheByStep(metricsList, tmpTable, cacheName);
		}else{
			int defaultGroupSize = PaasContext.getIntProperty("heatmap.metrics.dbinsert.pergroups", 3000);
			final String metricType = cacheName.split("_")[2];
			int size = metricsList.size();
			sql = new StringBuffer();
			sql.append("insert into ").append(tmpTable).append("(assetid,payload,hasAlert) values(?,?,?)");
			Map<String, List<Entity>> groupMap = new HashMap<>();
			if(size < defaultGroupSize){
				groupMap.put(MetricConstants.GROUP_PREFIX, metricsList);
			}else{
				for(int i = 0; i < size ; i++){
					String gName = MetricConstants.GROUP_PREFIX+String.valueOf(i/defaultGroupSize);
					List<Entity> groupsEnties = null;
					if(groupMap.containsKey(gName)){
						groupsEnties = groupMap.get(gName);
					}else{
						groupsEnties = new ArrayList<>();
					}
					groupsEnties.add(metricsList.get(i));
					groupMap.put(gName, groupsEnties);
				}
			}
			int threadsize = PaasContext.getIntProperty("heatmap.insert.groups", 30);
			ExecutorService service = PaasContext.newFixedThreadPool(threadsize, 2000);
			ExecutorService service2 = PaasContext.newFixedThreadPool(threadsize, 2000);
			List<Future<Boolean>> futures = new ArrayList<>();
			SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd");
			final String date = sdfDate.format(new Date());
			
			
        
	        final HashMap<String, String> assetTypeMap = new HashMap<String, String>();
	        final HashMap<String, String> assetStatusMap = new HashMap<String, String>();
	        final HashMap<String, String> assetCapSubStateMap = new HashMap<String, String>();
	        try {
	        	EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
	                    "asset*", 999999, true);
				if(result!=null && result.getTotalNum()>0) {
		            for(Entity en : result.getResult()) {
		            	if(StringUtils.isNotBlank(en.get("assetid"))){
		            		try {
		            			String assetid = en.get("assetid");
							String type = en.get("computetype");
							String status = en.get("healthstatus");
							String capsubstate = en.get("capacitysubstate");
							if(StringUtils.isNotBlank(type)) {
								assetTypeMap.put(assetid, type);
							}
							if(StringUtils.isNotBlank(status)) {
								assetStatusMap.put(assetid, status);
							}
							if(StringUtils.isNotBlank(capsubstate)) {
								assetCapSubStateMap.put(assetid, capsubstate);
							}
			            		
		            		}catch(Exception ignore) {}
		            	}
		            }
				}
			}catch(Exception ignore) {}
//	        
//	        final HashMap<String, String> rackSwitchMap = new HashMap<String, String>();
//			result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
//                    "switch*", 999999, true);
//	        try {
//				if(result!=null && result.getTotalNum()>0) {
//		            for(Entity en : result.getResult()) {
//		            	if(StringUtils.isNotBlank(en.get("rackid")) && StringUtils.isNotBlank(en.get("ip"))){
//		            		try {
//		            			rackSwitchMap.put(en.get("rackid")+"_"+en.get("ip").substring(0, en.get("ip").indexOf(".", en.get("ip").indexOf(".")+1)), en.get("name"));
//		            		}catch(Exception ignore) {}
//		            	}
//		            }
//				}
//			}catch(Exception ignore) {}
	        
	        
//	        LOG.INFO(this, String.format("assetRegionMap size %s, assetRackMap size %s, rackSwitchMap size %s", assetRegionMap.size(), assetRackMap.size(), rackSwitchMap.size()));
	        
	        
	        if(StringUtils.containsIgnoreCase(sql.toString(), "_lom_")) {
	        	LOG.INFO(this, "started history table sync with group size "+groupMap.size());
		        for(final Map.Entry<String, List<Entity>> entry : groupMap.entrySet()){
					final String gName = entry.getKey();
					final List<Entity> entities = entry.getValue();				
					service2.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {
							try {		
								LOG.INFO(this, "started history table sync with list size "+entities.size()+" @"+Thread.currentThread().getId());
								String historyInsertSql = "insert into reparo_lom_status_history (assetid,region,lomip,date,status,error_type,switch,is_warmcache,is_seedetail) values(?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE status=?,error_type=?";
								List<Object[]> batchParams = new ArrayList<>();
								
								for(int i=0; i<entities.size(); i++) {
									Entity metric = entities.get(i);
									boolean hasAlert = false;
									String lomip = null;
									String assetid = metric.getName();								
									Entity preEntity = metric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
									Entity curEntity = metric.getSingleChild(MetricConstants.METRICS_CURRENT);
									JsonObject jsonPayload = new JsonObject();
									if(null != preEntity && preEntity.contains(metricType)){
										jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
									}
									if(null != curEntity && curEntity.contains(metricType)){
										jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));									
										try {
											String log = curEntity.get(metricType);
											int sIndex = log.indexOf("lom ip\",\"result\":\"");
											if(sIndex>0) {
												sIndex += 18;
											}
											int eIndex = log.indexOf("\"", sIndex+1);
											if(eIndex>sIndex) {
												lomip = log.substring(sIndex, eIndex);
											}else {
												lomip = new JsonParser().parse(jsonPayload.get(MetricConstants.METRICS_CURRENT).getAsString()).getAsJsonObject().get("Exist").getAsJsonObject().get("result").getAsString();
											}
										}catch(Exception e) {
											LOG.ERROR(this,e,String.format("lomhistory>>>error lomip error %s from %s", e.getMessage(), jsonPayload.toString()));
										}
									
									}
									int errorType = 0;
									for(String alertKey : metric.getKeys()){
										if(StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)){
											if(StringUtils.endsWithIgnoreCase(metric.get(alertKey), "true")){
												hasAlert = true;											
												if(StringUtils.containsIgnoreCase(alertKey, "lom.Exist") && errorType<1){
													errorType = 1;
												}else if(StringUtils.containsIgnoreCase(alertKey, "lom.Ping") && errorType<2){
													errorType = 2;
												}else if(StringUtils.containsIgnoreCase(alertKey, "lom.Login") && errorType<3){
													errorType = 3;
												}else if(StringUtils.containsIgnoreCase(alertKey, "lom.Match") && errorType<4){
													errorType = 4;
												}																					    
											}
											jsonPayload.addProperty(alertKey, metric.get(alertKey));
										}
									}
									
																		
									try {															
										int isWarmcache = 0;
										int isSeedetail = 0;
										if (StringUtils.equalsIgnoreCase(assetTypeMap.get(assetid), "Warm Cache") || StringUtils.isBlank(assetTypeMap.get(assetid))) {
											isWarmcache = 1;
										}
										if (StringUtils.equalsIgnoreCase(assetStatusMap.get(assetid), "seedetail")) {
											isSeedetail = 1;
										}
										if (StringUtils.equalsIgnoreCase(assetCapSubStateMap.get(assetid), "techrefresh")) {
											isSeedetail = 1;
										}
										batchParams.add(new Object[]{assetid, null, lomip, date, hasAlert, errorType, null, isWarmcache, isSeedetail, hasAlert, errorType});
									}catch(Exception ignore) {}
									
									if(i!=0 && i%100==0)
									{
										if (!isBatchSuccessful(executeBatchNewDB(historyInsertSql, batchParams))) {
											throw new Exception("failed to sync lom history chunk");
										}
										batchParams.clear();
										LOG.INFO(this, "started history table sync commited list index "+i+" @"+Thread.currentThread().getId());
									}
									if(i%100 != 0 && i==entities.size()-1)
									{
										if (!isBatchSuccessful(executeBatchNewDB(historyInsertSql, batchParams))) {
											throw new Exception("failed to sync lom history final chunk");
										}
										batchParams.clear();
										LOG.INFO(this, "started history table sync commited list index "+i+" @"+Thread.currentThread().getId());
									}
									
								}								
																
								LOG.INFO(this, String.format("lom history inserted group %s with size %s", gName,entities.size()));
							} catch (Exception e) {
								LOG.ERROR(this,e,String.format("lom history error add group %s", gName));								
							}
							return null;
							
						}
					});
				}
	        }
	        
	        
	        
			for(final Map.Entry<String, List<Entity>> entry : groupMap.entrySet()){
				final String gName = entry.getKey();
				final List<Entity> entities = entry.getValue();
				final String insertSql = sql.toString();
				futures.add(service.submit(new Callable<Boolean>() {
					@Override
					public Boolean call() throws Exception {
						try {
							List<Object[]> batchParams = new ArrayList<>();
							
							for(int i=0; i<entities.size(); i++) {
								Entity metric = entities.get(i);
								boolean hasAlert = false;
								String lomip = null;
								String assetid = metric.getName();								
								Entity preEntity = metric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
								Entity curEntity = metric.getSingleChild(MetricConstants.METRICS_CURRENT);
								JsonObject jsonPayload = new JsonObject();
								if(null != preEntity && preEntity.contains(metricType)){
									jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
								}
								if(null != curEntity && curEntity.contains(metricType)){
									jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));									
								}
								int errorType = 0;
								for(String alertKey : metric.getKeys()){
									if(StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)){
										if(StringUtils.endsWithIgnoreCase(metric.get(alertKey), "true")){
											hasAlert = true;											
											if(StringUtils.containsIgnoreCase(alertKey, "lom.Exist") && errorType<1){
												errorType = 1;
											}else if(StringUtils.containsIgnoreCase(alertKey, "lom.Ping") && errorType<2){
												errorType = 2;
											}else if(StringUtils.containsIgnoreCase(alertKey, "lom.Login") && errorType<3){
												errorType = 3;
											}else if(StringUtils.containsIgnoreCase(alertKey, "lom.Match") && errorType<4){
												errorType = 4;
											}																					    
										}
										jsonPayload.addProperty(alertKey, metric.get(alertKey));
									}
								}
								if(!PaasContext.isProduction()){
									hasAlert = true;
								}
								String payload = jsonPayload.toString();
								byte[] payloadBytes = payload.getBytes();
								batchParams.add(new Object[]{assetid, payloadBytes, hasAlert});
								
								if(i!=0 && i%100==0)
								{
									if (!isBatchSuccessful(executeBatchNewDB(insertSql, batchParams))) {
										throw new Exception("failed to cache metrics chunk");
									}
									batchParams.clear();
								}
								if(i%100 != 0 && i==entities.size()-1)
								{
									if (!isBatchSuccessful(executeBatchNewDB(insertSql, batchParams))) {
										throw new Exception("failed to cache metrics final chunk");
									}
									batchParams.clear();
								}
							}
													
							LOG.INFO(this, String.format("inserted group %s with size %s", gName,entities.size()));
						} catch (Exception e) {
							LOG.ERROR(this,e,String.format("error add group %s", gName));
							return false;
						}
						return true;
					}
				}));
			}
			
			try {
				service.shutdown();
				service.awaitTermination(4, TimeUnit.HOURS);
			} catch (Exception ex) {
				needReplace = false;
                LOG.DEBUG(this, "db service Executor timed out");
            } finally {
            	service.shutdownNow();
            	service = null;
            }
			/*if(failureCount > PaasContext.getIntProperty("heatmap.batchinsert.failure.threshold", 5)){
				LOG.INFO(this, failureCount+ " batch insert failure ");
				sql = new StringBuffer();
				sql.append("drop table ").append(tmpTable);
				executeUpdate(sql.toString());
				return;
			}*/
		}
		String tmpCacheTable = tmpTable.substring(0,tmpTable.lastIndexOf("_"));
		if(needReplace) {
			sql = new StringBuffer();			
			sql.append("drop table if exists "+ tmpCacheTable);
			executeUpdateNewDB(sql.toString());
			sql.setLength(0);
			sql.append("rename table "+tmpTable+" to "+tmpCacheTable);
			executeUpdateNewDB(sql.toString());
			LOG.INFO(this, "rename table "+tmpTable+" to "+tmpCacheTable+" with sql ["+sql.toString()+"]");
		}else {
			LOG.INFO(this, "skip rename table "+tmpTable+" to "+tmpCacheTable+" as timeout");
		}
		// only sensor use distribution collection
		if(isDis)
			return;
		try {
			int[] batchResult = executeBatchSqlNewDB(
					"drop table "+cacheName,
					"rename table "+tmpCacheTable +" to "+cacheName);
			if (!isBatchSuccessful(batchResult)) {
				throw new Exception("failed to replace cache table");
			}
			LOG.INFO(this,String.format("dropped table %s and rename table %s to %s", cacheName,tmpTable,cacheName));
		} catch (Exception e) {
			LOG.ERROR(this, e,"error batch sql");
		}
		LOG.INFO(this, String.format("cost %s secs to add %s metrics into db cache", System.currentTimeMillis()/1000 - startTime, metricsList.size()));
	}
	
		
	public void lomHistoryUpdate(List<Entity> metricsList, String cacheName) {
		if(null == metricsList || metricsList.isEmpty() || StringUtils.isBlank(cacheName)) return;
		
		long startTime = System.currentTimeMillis() / 1000;
		int defaultGroupSize = 30;
		final String metricType = cacheName.split("_")[2];
		int size = metricsList.size();
		Map<String, List<Entity>> groupMap = new HashMap<>();
		if (size < defaultGroupSize) {
			groupMap.put(MetricConstants.GROUP_PREFIX, metricsList);
		} else {
			for (int i = 0; i < size; i++) {
				String gName = MetricConstants.GROUP_PREFIX + String.valueOf(i / defaultGroupSize);
				List<Entity> groupsEnties = null;
				if (groupMap.containsKey(gName)) {
					groupsEnties = groupMap.get(gName);
				} else {
					groupsEnties = new ArrayList<>();
				}
				groupsEnties.add(metricsList.get(i));
				groupMap.put(gName, groupsEnties);
			}
		}
		int threadsize = PaasContext.getIntProperty("heatmap.insert.groups", 30);
		ExecutorService service = PaasContext.newFixedThreadPool(threadsize, 2000);
		List<Future<Boolean>> futures = new ArrayList<>();
		SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd");
		final String date = sdfDate.format(new Date());
		
		final HashMap<String, String> assetTypeMap = new HashMap<String, String>();
	        final HashMap<String, String> assetStatusMap = new HashMap<String, String>();
	        final HashMap<String, String> assetCapSubStateMap = new HashMap<String, String>();
	        try {
	        	EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
	                    "asset*", 999999, true);
			if(result!=null && result.getTotalNum()>0) {
	            for(Entity en : result.getResult()) {
	            	if(StringUtils.isNotBlank(en.get("assetid"))){
	            		try {
	            			String assetid = en.get("assetid");
						String type = en.get("computetype");
						String status = en.get("healthstatus");
						String capsubstate = en.get("capacitysubstate");
						if(StringUtils.isNotBlank(type)) {
							assetTypeMap.put(assetid, type);
						}
						if(StringUtils.isNotBlank(status)) {
							assetStatusMap.put(assetid, status);
						}
						if(StringUtils.isNotBlank(capsubstate)) {
							assetCapSubStateMap.put(assetid, capsubstate);
						}
		            		
	            		}catch(Exception ignore) {}
	            	}
	            }
			}
		}catch(Exception ignore) {}

		for(final Map.Entry<String, List<Entity>> entry : groupMap.entrySet()){
			final String gName = entry.getKey();
			final List<Entity> entities = entry.getValue();			
			futures.add(service.submit(new Callable<Boolean>() {
				@Override
				public Boolean call() throws Exception {
					try {
						String insertSql = "insert into reparo_lom_status_history (assetid,region,lomip,date,status,error_type,switch,is_warmcache,is_seedetail) values(?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE status=?,error_type=?";
						List<Object[]> batchParams = new ArrayList<>();
						for (Entity metric : entities) {
							boolean hasAlert = false;
							String lomip = null;
							String assetid = metric.getName();
							Entity preEntity = metric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
							Entity curEntity = metric.getSingleChild(MetricConstants.METRICS_CURRENT);
							JsonObject jsonPayload = new JsonObject();
							if (null != preEntity && preEntity.contains(metricType)) {
								jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
							}
							if (null != curEntity && curEntity.contains(metricType)) {
								jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));
								try {
									String log = curEntity.get(metricType);
									int sIndex = log.indexOf("lom ip\",\"result\":\"");
									if (sIndex > 0) {
										sIndex += 18;
									}
									int eIndex = log.indexOf("\"", sIndex + 1);
									if (eIndex > sIndex) {
										lomip = log.substring(sIndex, eIndex);
									} else {
										lomip = new JsonParser()
												.parse(jsonPayload.get(MetricConstants.METRICS_CURRENT).getAsString())
												.getAsJsonObject().get("Exist").getAsJsonObject().get("result")
												.getAsString();
									}
								} catch (Exception e) {
									LOG.ERROR(this, e, String.format("lomhistory>>>error lomip error %s from %s",
											e.getMessage(), jsonPayload.toString()));
								}
							}
							int errorType = 0;
							for (String alertKey : metric.getKeys()) {
								if (StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)) {
									if (StringUtils.endsWithIgnoreCase(metric.get(alertKey), "true")) {
										hasAlert = true;
										if (StringUtils.containsIgnoreCase(alertKey, "lom.Exist") && errorType < 1) {
											errorType = 1;
										} else if (StringUtils.containsIgnoreCase(alertKey, "lom.Ping") && errorType < 2) {
											errorType = 2;
										} else if (StringUtils.containsIgnoreCase(alertKey, "lom.Login") && errorType < 3) {
											errorType = 3;
										} else if (StringUtils.containsIgnoreCase(alertKey, "lom.Match") && errorType < 4) {
											errorType = 4;
										}
									}
									jsonPayload.addProperty(alertKey, metric.get(alertKey));
								}
							}
							if (!PaasContext.isProduction()) {
								hasAlert = true;
							}
							
	
							try {
									int isWarmcache = 0;
									int isSeedetail = 0;
									if (StringUtils.equalsIgnoreCase(assetTypeMap.get(assetid), "Warm Cache") || StringUtils.isBlank(assetTypeMap.get(assetid))) {
										isWarmcache = 1;
									}
									if (StringUtils.equalsIgnoreCase(assetStatusMap.get(assetid), "seedetail")) {
										isSeedetail = 1;
									}
									if (StringUtils.equalsIgnoreCase(assetCapSubStateMap.get(assetid), "techrefresh")) {
										isSeedetail = 1;
									}
									batchParams.add(new Object[]{assetid, null, lomip, date, hasAlert, errorType, null, isWarmcache, isSeedetail, hasAlert, errorType});
								} catch (Exception ignore) {
								}
						}
							
						int[] rowsUpdated = executeBatchNewDB(insertSql, batchParams);
						if (!isBatchSuccessful(rowsUpdated)) {
							throw new Exception("failed to update lom history batch");
						}
						LOG.INFO(this, String.format("inserted group %s with size %s", gName, entities.size()));
					} catch (Exception e) {
						LOG.ERROR(this, e, String.format("error add group %s", gName));
						return false;
					}
					return true;
				}
			}));
		}
		service.shutdown();
		int failureCount = 0;
		for (Future<Boolean> future : futures) {
			try {
				if (!future.get(10, TimeUnit.MINUTES)) {
					failureCount++;
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "error insert data");
			}

		}

		LOG.INFO(this, String.format("cost %s secs to update %s metrics into db cache with failure count %s", System.currentTimeMillis()/1000 - startTime, metricsList.size(), failureCount));
	}
		
	/***
	 * cache metrics within one thread
	 * @param metricsList
	 * @param cacheName
	 */
	private void cacheByStep(List<Entity> metricsList, String tmpTable,String cacheName){
		int persteps = PaasContext.getIntProperty("heatmap.metrics.dbinsert.persteps", 5000);
		final String metricType = cacheName.split("_")[2];
		int size = metricsList.size();
		StringBuffer sql = new StringBuffer();
		sql = new StringBuffer();
		sql.append("insert into ").append(tmpTable).append("(assetid,payload,hasAlert) values(?,?,?)");
		try {
			List<Object[]> batchParams = new ArrayList<>();
			for(int i = 0; i < size ; i++){
				try {
					boolean hasAlert = false;
					Entity metric = metricsList.get(i);
					String assetid = metric.getName();
					Entity preEntity = metric.getSingleChild(MetricConstants.METRICS_PREVIOUS);
					Entity curEntity = metric.getSingleChild(MetricConstants.METRICS_CURRENT);
					JsonObject jsonPayload = new JsonObject();
					if(null != preEntity && preEntity.contains(metricType)){
						jsonPayload.addProperty(MetricConstants.METRICS_PREVIOUS, preEntity.get(metricType));
					}
					if(null != curEntity && curEntity.contains(metricType)){
						jsonPayload.addProperty(MetricConstants.METRICS_CURRENT, curEntity.get(metricType));
					}
					for(String alertKey : metric.getKeys()){
						if(StringUtils.endsWithIgnoreCase(alertKey, MetricConstants.METRICS_NEED_ALERT)){
							if(StringUtils.equalsIgnoreCase(metric.get(alertKey), "true")){
								hasAlert = true;
							}
							jsonPayload.addProperty(alertKey, metric.get(alertKey));
						}
					}
					if(!PaasContext.isProduction()){
						hasAlert = true;
					}
					String payload = jsonPayload.toString();
					byte[] payloadBytes = payload.getBytes();
					batchParams.add(new Object[]{assetid, payloadBytes, hasAlert});
					if((i+1) % persteps == 0){
						if (!isBatchSuccessful(executeBatchNewDB(sql.toString(), batchParams))) {
							throw new Exception("failed to cache step batch");
						}
						batchParams.clear();
						LOG.INFO(this, "inserted batch at index :"+i+" and release db resources and then re-create");
					}
				} catch (Exception e) {
					LOG.ERROR(this,e,"add metric error at index :"+i+" re-create db resources");
					batchParams.clear();
				}
			}
			if(size % persteps  != 0){
				if (!isBatchSuccessful(executeBatchNewDB(sql.toString(), batchParams))) {
					throw new Exception("failed to cache remaining step batch");
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,"step add metrics error");
		}
		
		
	}
	/***
	 * load cached data for assets
	 */
	@Override
	public List<Entity> getListFromCache(List<String> assetids, String cacheName) {
		if(null == assetids || assetids.isEmpty()) return null;
		try {
			String metricType = cacheName.split("_")[2];
			StringBuffer sql = new StringBuffer();
			sql.append("select assetid,payload,hasAlert,record_time from ").append(cacheName).append(" where assetid in (");
			int i = 0;
			for(String asset: assetids){
				if(i < assetids.size() - 1){
					sql.append("'").append(asset).append("',");
				}else{
					sql.append("'").append(asset).append("'");
				}
				++i;
			}
			sql.append(")");
			List<Entity> metricsEntityList = new ArrayList<>();
			List<Entity> queryResult = DBAccess.queryNewDB(new ResultSetHandler<List<Entity>>() {
				@Override
				public List<Entity> handle(ResultSet rs) throws SQLException {
					return parseMetricResult(rs,metricType);
				}
			}, sql.toString());
            metricsEntityList = queryResult;
			LOG.DEBUG(this, "size of list from cache is  "+metricsEntityList.size()+" with sql "+sql.toString());
			return metricsEntityList;
		} catch (Exception e) {
			LOG.ERROR(this, e,"get list from cache error");
		}
		return null;
	}
	
	public static List<Entity> parseMetricResult(final ResultSet resultSet,final String metricType){
		final List<Entity> result = Collections.synchronizedList(new ArrayList<Entity>());
		ExecutorService executor = PaasContext.newFixedThreadPool(100, 30000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
    	final JsonParser jsonParser = new JsonParser();

		try {
			while(resultSet.next()){
				final String assetid = resultSet.getString("assetid");
				final Blob payloadBlob = resultSet.getBlob("payload");
				final boolean hasAlert = resultSet.getBoolean("hasAlert");
				final Date createDate = new Date(resultSet.getTimestamp("record_time").getTime());
				futures.add(executor.submit(new Callable<Void>() {
	                public Void call() throws Exception {
	                	BufferedReader bReader = null;
	                	try {
							bReader = new BufferedReader(new InputStreamReader(payloadBlob.getBinaryStream()));
							JsonObject payloadJsonObject = jsonParser.parse(bReader).getAsJsonObject();
							Entity metricsEntity = new Entity("metrics", "metrics", assetid);
							metricsEntity.set(HAVE_ALERT, 	String.valueOf(hasAlert));
							metricsEntity.set(ALERT_DATE, DateUtil.formatLocal(createDate));
							for(Entry<String, JsonElement> entry : payloadJsonObject.entrySet()){
								String key = entry.getKey();
								if(StringUtils.endsWithIgnoreCase(key, MetricConstants.METRICS_NEED_ALERT)){
									metricsEntity.set(key, entry.getValue().getAsString());
								}else if(StringUtils.equalsIgnoreCase(key, MetricConstants.METRICS_PREVIOUS)){
									LOG.DEBUG(DBStorageManager.class, "pre found for asset "+assetid);
									Entity prEntity = new Entity("", "", assetid);
									prEntity.set(metricType, entry.getValue().getAsString());
									prEntity.set(metricType+MetricConstants.RETRIEVED_FLAG, "true");
									metricsEntity.addChild(MetricConstants.METRICS_PREVIOUS, prEntity);
								}else if(StringUtils.equalsIgnoreCase(key, MetricConstants.METRICS_CURRENT)){
									LOG.DEBUG(DBStorageManager.class, "cur found for asset "+assetid);
									Entity crEntity = new Entity("", "", assetid);
									crEntity.set(metricType+MetricConstants.RETRIEVED_FLAG, "true");
									crEntity.set(metricType, entry.getValue().getAsString());
									metricsEntity.addChild(MetricConstants.METRICS_CURRENT, crEntity);
								}
							}
							result.add(metricsEntity);
	                	} catch (Exception e) {
	    					LOG.ERROR(DBStorageManager.class, e,"failure to parse metrics result");
	    				} finally {
	    					if (null != bReader) {
	    						try {
	    							bReader.close();
	    							bReader = null;
	    						} catch (Exception e) {}
	    					}
	    				}
    					
    					return null;
	                }
				}));
			}
			executor.shutdown();
            try {
          	  executor.awaitTermination(120, TimeUnit.SECONDS);
            } catch (Exception e) {
            	LOG.ERROR(DBStorageManager.class, e, "parseMetricResult timeout");
            }
		} catch (Exception e) {
			LOG.ERROR(DBStorageManager.class, e,"failure to parse metrics result");
		}
		return result;
	}
	private boolean executeUpdate(String sql){
		boolean success = false;
		try {
			int rowsUpdated = DBAccess.update(sql);
			success = isSqlExecutionSuccessful(sql, rowsUpdated);
			if (!success) {
				throw new Exception("execute sql error : " + sql);
			}
            return success;
		} catch (Exception e) {
			LOG.ERROR(this, e,"execute sql error : "+sql);
            return false;
		}
	}
	
	
	private boolean executeUpdateNewDB(String sql){
		boolean success = false;
		try {
			int rowsUpdated = DBAccess.updateNewDB(sql);
			success = isSqlExecutionSuccessful(sql, rowsUpdated);
			if (!success) {
				throw new Exception("execute sql error : " + sql);
			}
            return success;
		} catch (Exception e) {
			LOG.ERROR(this, e,"execute sql error : "+sql);
            return false;
		}
	}
	
	/**
	 * group assets
	 * @return
	 */
	public static  Map<String, List<String>> groupQuery(int groups){
		SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(),
				IndexManager.TYPEAHEAD_INDEX);
		List<Entity> entities = sindex.getList();
		int size = entities.size();
		int assetIndex = 0;
		String parallelGroup = "insert_group_";
		int parallelCount = groups;
		Map<String, List<String>> parallelMap = new HashMap<>();
		for (int i = 0; i < size; i++) {
			Entity entity = entities.get(i);
			if (entity.getType().equals(IndexManager.ASSET)) {
				String parallelGroupKey = parallelGroup + i % parallelCount;
				List<String> tempList = null;
				if (parallelMap.containsKey(parallelGroupKey)) {
					tempList = parallelMap.get(parallelGroupKey);
				} else {
					tempList = new ArrayList<>();
				}
				tempList.add(entity.getName());
				parallelMap.put(parallelGroupKey, tempList);
			    ++assetIndex;
			}
		}
		LOG.INFO(DBStorageManager.class, "total asset :" + assetIndex + ",total group:" + parallelMap.keySet().size());
		return parallelMap;
	}

	
	@Override
	public void deleteFromCache(String assetid, String cacheName) {
		StringBuffer deleteSql = new StringBuffer();
		deleteSql.append("delete from ").append(cacheName).append(" where assetid = '").append(assetid).append("'");
		boolean success = executeUpdateNewDB(deleteSql.toString());
		if(success){
			LOG.INFO(this, "deleted from data from cache "+assetid);
		}
		
		deleteSql = new StringBuffer();
		deleteSql.append("delete from reparo_asset_alert_event where assetid = '").append(assetid).append("'");
		success = executeUpdate(deleteSql.toString());
		if(success){
			LOG.INFO(this, "deleted from alert event  "+assetid);
		}
	}

	
	@Override
	public boolean faultyAlertsMigratePrep(String type) {
		StringBuffer sql = new StringBuffer();
		try {
			String tmpTable = "reparo_asset_alert_"+type+"_event";
			sql.append("DROP TABLE IF EXISTS ").append(tmpTable);
			if (!executeUpdate(sql.toString())) {
				return false;
			}
			LOG.INFO(this, "dropped table "+tmpTable);
			sql = new StringBuffer();
			sql.append("CREATE TABLE `").append(tmpTable).append("` (assetid varchar(50) NOT NULL,event_type varchar(50) NOT NULL,sub_type varchar(50),faulty_type varchar(50),faulty_message varchar(500),status varchar(50),"
					+ "createTime timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ,processTime timestamp,batch_num INT NOT NULL, PRIMARY KEY (assetid)) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci");
			if (!executeUpdate(sql.toString())) {
				return false;
			}
			LOG.INFO(this, "created table "+tmpTable);
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, e,"faulty alerts migrate prepare error");
		}
		return false;
	}
	
	
	@Override
	public boolean faultyAlertsMigrate(String type){
		try {
			String tmpTable = "reparo_asset_alert_"+type+"_event";
			int[] batchResult = executeBatchSql(
					"insert into reparo_asset_alert_event_history select * from reparo_asset_alert_event where event_type='"+type+"'",
					"delete from reparo_asset_alert_event where event_type='"+type+"'",
					"insert into reparo_asset_alert_event  select * from "+tmpTable,
					"drop table "+tmpTable);
			if (!isBatchSuccessful(batchResult)) {
				throw new Exception("failed to migrate faulty alerts");
			}
			LOG.DEBUG(this, "finished migration of  faulty " +type+" events");
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, e,"faulty alerts migrate error");
		}
		return false;
	}

	
	
	@Override
	public void updateOrCreateFaultyAlertsAction(Map<String, String> actionMap, String type, String subType,String operation) {
		StringBuffer updateSql = new StringBuffer();
		int index = 0;
		int size = actionMap.size();
		if(StringUtils.equalsIgnoreCase(operation, "insert")){
			updateSql.append("insert into reparo_asset_alert_event_handle_records(targetid,event_type,sub_type,detail,status) values ");
			for(Map.Entry<String, String> entry : actionMap.entrySet()){
				String target = entry.getKey();
				String detail = entry.getValue();
				if(index < size - 1){
					updateSql.append("(")
					.append("'").append(target).append("',")
					.append("'").append(type).append("',")
					.append("'").append(subType).append("',")
					.append("'").append(detail).append("',")
					.append(String.valueOf(false))
					.append("),");
				}else{
					updateSql.append("(")
					.append("'").append(target).append("',")
					.append("'").append(type).append("',")
					.append("'").append(subType).append("',")
					.append("'").append(detail).append("',")
					.append(String.valueOf(false))
					.append(")");
				}
				++index;
			}
		}else if(StringUtils.equalsIgnoreCase(operation, "update")){
			if(actionMap.isEmpty()){
				return;
			}
			updateSql.append("update reparo_asset_alert_event_handle_records set status =  case  targetid ");
			StringBuffer targetBuffer = new StringBuffer();
			for(Map.Entry<String, String> entry : actionMap.entrySet()){
				String targetId = entry.getKey();
				updateSql.append(" when  '").append(targetId).append("'");
				updateSql.append(" then true ");
				if(index < size - 1){
					targetBuffer.append("'").append(targetId).append("',");
				}else{
					targetBuffer.append("'").append(targetId).append("'");
				} 
				++index;
			}
			updateSql.append(" end ");
		    updateSql.append(" where targetid in (")
		    .append(targetBuffer.toString())
		    .append(")");
		    updateSql.append(" and event_type = '").append(type).append("'  and sub_type = '").append(subType).append("'");
		}
		
		try {
			executeUpdate(updateSql.toString());
		} catch (Exception e) {
			LOG.ERROR(this, e,"failure to update alert event with sql "+updateSql.toString());
		}
	}

	@Override
	public List<EventAction> getFaultyAlertsActions(List<String> targets, List<String> types, List<String> subTypes,String startTime,String endTime,
			Boolean resovled) {
		StringBuffer sql = new StringBuffer();
		sql.append("select * from reparo_asset_alert_event_handle_records ");
		boolean where = false;
		if(null != targets && !targets.isEmpty()){
			sql.append(" where targetid in (");
			for(int i = 0; i < targets.size() ; i++){
				if(i < targets.size() - 1){
					sql.append("'").append(targets.get(i)).append("',");
				}else{
					sql.append("'").append(targets.get(i)).append("'");
				}
				where = true;
			}
			sql.append(")");
		}
		
		if(null != types && !types.isEmpty()){
			if(where){
				sql.append(" and event_type in (");
			}else{
				where = true;
				sql.append(" where event_type in ( ");
			}
			for(int i = 0 ;i < types.size() ; i++){
				if(i < types.size() - 1){
					sql.append("'").append(types.get(i)).append("',");
				}else{
					sql.append("'").append(types.get(i)).append("'");
				}
			}
			sql.append(")");
		}
		
		if(null != subTypes && !subTypes.isEmpty()){
			if(where){
				sql.append(" and sub_type in (");
			}else{
				where = true;
				sql.append(" where sub_type in ( ");
			}
			for(int i = 0 ;i < subTypes.size() ; i++){
				if(i < types.size() - 1){
					sql.append("'").append(subTypes.get(i)).append("',");
				}else{
					sql.append("'").append(subTypes.get(i)).append("'");
				}
			}
			sql.append(")");
		}
		if(null != resovled){
			if(where){
				sql.append(" and status = ").append(resovled);
			}else{
				where = true;
				sql.append(" where status = ").append(resovled);
			}
		}
		
		if(StringUtils.isNotBlank(startTime)){
			if(where){
				sql.append(" and createTime > '").append(startTime).append("'");
			}else{
				where = true;
				sql.append(" where createTime > '").append(startTime).append("'");
			}
		}
		if(StringUtils.isNotBlank(endTime)){
			if(where){
				sql.append(" and createTime < '").append(endTime).append("'");
			}else{
				where = true;
				sql.append(" where createTime < '").append(endTime).append("'");
			}
		}
		List<EventAction> eventActions = new ArrayList<>();
		try {
			List<EventAction> queryResult = DBAccess.query(new ResultSetHandler<List<EventAction>>() {
				@Override
				public List<EventAction> handle(ResultSet rs) throws SQLException {
					List<EventAction> results = new ArrayList<>();
					while(rs.next()){
						EventAction eventAction = new EventAction();
						eventAction.setTargetid(rs.getString("targetid"));
						eventAction.setType(rs.getString("event_type"));
						eventAction.setItem(rs.getString("sub_type"));
						eventAction.setStatus(rs.getBoolean("status"));
						eventAction.setDetail(rs.getString("detail"));
						eventAction.setCreateDate(rs.getDate("createTime"));
						results.add(eventAction);
					}
					return results;
				}
			}, sql.toString());
			if (queryResult != null) {
				eventActions = queryResult;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,"error query event actions with sql "+sql.toString());
		}
		
		return eventActions;
	}
}