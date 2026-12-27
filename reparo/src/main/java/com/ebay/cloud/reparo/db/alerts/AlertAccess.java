package com.ebay.cloud.reparo.db.alerts;

import java.text.SimpleDateFormat;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.lang.StringEscapeUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class AlertAccess {

	public static boolean insert(Alert alert) {
		StringBuilder sql = new StringBuilder();
		sql.append(
				"INSERT INTO REPARO_ALERTS (AlertId, GroupId, Type, Source, TargetId, Level, State, Extension, Payload, CreatedAt, UpdatedAt) ");
		sql.append("VALUES (");
		sql.append("'")
				.append(StringEscapeUtils.escapeSql(
						!StringUtils.isBlank(alert.getAlertId()) ? alert.getAlertId() : UUID.randomUUID().toString()))
				.append("',"); // AlertId
		sql.append("'").append(alert.getGroupId()).append("',"); // GroupId
		sql.append("'").append(alert.getType()).append("',"); // Type
		sql.append("'").append(StringEscapeUtils.escapeSql(alert.getSource())).append("',"); // Source
		sql.append("'").append(StringEscapeUtils.escapeSql(alert.getTargetId())).append("',");// TargetId
		sql.append("'").append(alert.getLevel()).append("',"); // Level
		sql.append("'").append(alert.getState()).append("',"); // State
		sql.append("'").append(StringEscapeUtils.escapeSql(alert.getExtension())).append("',"); // Extension
		sql.append("'").append(StringEscapeUtils.escapeSql(alert.getPayload())).append("',"); // Payload
		sql.append("'").append(getStringDate(
				alert.getCreatedAt() != null ? alert.getCreatedAt() : new java.sql.Date(System.currentTimeMillis())))
				.append("',"); // CreatedAt
		sql.append("'").append(getStringDate(
				alert.getCreatedAt() != null ? alert.getCreatedAt() : new java.sql.Date(System.currentTimeMillis())))
				.append("')"); // UpdatedAt
		return updateAlerts(sql.toString()) > 0;
	}

	public static List<Alert> getAlerts(String[] types, String state, String startTime, String endTime,String target,Integer skip,Integer limit) {
		StringBuilder sql = new StringBuilder();
		long start = System.currentTimeMillis() / 1000;
		sql.append("SELECT * FROM REPARO_ALERTS ");
		if (types != null) {
			if (types.length == 1) {
				if (!StringUtils.isBlank(types[0])) {
					sql.append(" WHERE Type = '").append(types[0]).append("' ");
				}
			} else if (types.length > 1) {
				StringBuilder sqlTypes = new StringBuilder();
				sqlTypes.append(" WHERE Type in (");
				int typeCount = 0;
				for (String type : types) {
					if (!StringUtils.isBlank(type)) {
						if (typeCount != 0) {
							sqlTypes.append(", ");
						}
						sqlTypes.append("'").append(type).append("'");
						typeCount++;
					}
				}
				sqlTypes.append(") ");
				if (typeCount > 0) {
					sql.append(sqlTypes);
				}
			}
		}
		if (!StringUtils.isBlank(state)) {
			sql.append(!StringUtils.contains(sql.toString(), " WHERE ") ? " WHERE " : " AND ");
			sql.append(" State = '").append(state).append("' ");
		}
		if (!StringUtils.isBlank(startTime)) {
			sql.append(!StringUtils.contains(sql.toString(), " WHERE ") ? " WHERE " : " AND ");
			sql.append(" CreatedAt >= '").append(startTime).append("' ");
		}
		if (!StringUtils.isBlank(endTime)) {
			sql.append(!StringUtils.contains(sql.toString(), " WHERE ") ? " WHERE " : " AND ");
			sql.append(" CreatedAt < '").append(endTime).append("' ");
		}
		if(!StringUtils.isBlank(target)){
			sql.append(!StringUtils.contains(sql.toString(), " WHERE ") ? " WHERE " : " AND ");
			sql.append(" TargetId = '").append(target).append("' ");
		}
		sql.append(" order by CreatedAt desc ");
		if(null != skip){
			sql.append(" limit ").append(skip);
			if(null != limit){
				sql.append(",").append(limit);
			}else{
				sql.append(",").append(PaasContext.getIntProperty("alerted.hv.limit.default", 200));
			}
		}else{
			if(null != limit){
				sql.append(" limit ").append(limit);
			}
		}
		List<Alert> alerts = queryAlerts(sql.toString());
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql.toString() + "] and take "+ (System.currentTimeMillis()/1000 - start)+" secs");
		return alerts;
	}

	public static List<Alert> getAlerts(String type, String state, String startTime, String endTime,String target,Integer skip,Integer limit) {
		return getAlerts(new String[] { type }, state, startTime, endTime, target,skip,limit);
	}

	public static List<Alert> getAlertsByTarget(String targetId, String state) {
		String sql = "SELECT * FROM REPARO_ALERTS WHERE TargetId = '" + targetId + "' ";
		if (!StringUtils.isBlank(state)) {
			sql = sql + " AND State = '" + state + "'";
		}
		List<Alert> alerts = queryAlerts(sql);
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql + "]");
		return alerts;
	}

	public static List<Alert> getAlertsByGroup(String group, String state) {
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM REPARO_ALERTS WHERE GroupId = '").append(group).append("' ");

		if (!StringUtils.isBlank(state)) {
			sql.append(" AND State = '").append(state).append("' ");
		}
		List<Alert> alerts = queryAlerts(sql.toString());
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql.toString() + "]");
		return alerts;
	}

	public static List<Alert> getAlerts(String type, int numDays) {
		Date dt = new java.sql.Date(System.currentTimeMillis());
		if (numDays <= 0) {
			numDays = PaasContext.getIntProperty("alertedHypervisors.metrics.maxdays", 30);
		}
		long diff = (long) 1000 * (long) 60 * (long) 60 * (long) 24 * (long) numDays;
		String previousDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(dt.getTime() - diff);
		return getAlerts(type, "", previousDate, null,null,null,null);
	}

	public static List<Alert> getAlertsByDate(String type, String date) {
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM REPARO_ALERTS WHERE ");
		if (!StringUtils.isBlank(type)) {
			sql.append(" Type = '").append(type).append("' AND ");
		}
		sql.append(" cast(CreatedAt as date) = '").append(date).append("' ");
		List<Alert> alerts = queryAlerts(sql.toString());
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql.toString() + "]");
		return alerts;
	}

	public static List<Alert> getGroupAlertsByDate(String group, String date) {
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM REPARO_ALERTS WHERE ");
		if (!StringUtils.isBlank(group)) {
			sql.append(" GroupId = '").append(group).append("' AND ");
		}
		sql.append(" cast(CreatedAt as date) = '").append(date).append("' ");
		List<Alert> alerts = queryAlerts(sql.toString());
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql.toString() + "]");
		return alerts;
	}

	public static Alert getAlertByAlertId(String alertId) {
		String sql = "SELECT * FROM REPARO_ALERTS WHERE AlertId = '" + alertId + "' ";
		List<Alert> alerts = queryAlerts(sql);
		if (alerts.size() >= 1) {
			return alerts.get(0);
		} else {
			return null;
		}
	}

	public static List<Alert> getActivityLastDay(String type) {
		Date dt = new java.sql.Date(System.currentTimeMillis());
		long diff = (long) 1000 * (long) 60 * (long) 60 * (long) 24 * 1;
		String previousDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(dt.getTime() - diff);
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM REPARO_ALERTS WHERE ");
		if (!StringUtils.isBlank(type)) {
			sql.append(" Type = '").append(type).append("' AND ");
		}
		sql.append(" UpdatedAt > '").append(previousDate).append("' ");
		List<Alert> alerts = queryAlerts(sql.toString());
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql.toString() + "]");
		return alerts;
	}

	
	
	public static List<Alert> getActivityToday(String type,String target,String source ,String group){
		Date dt = new java.sql.Date(System.currentTimeMillis());
		String day = DateUtil.day(dt);
		day = day + " 00:00:00";
		StringBuilder sql = new StringBuilder();
		sql.append("SELECT * FROM REPARO_ALERTS WHERE ");
		if(StringUtils.isNotBlank(type)){
			sql.append(" Type = '").append(type).append("' AND ");
		}
		if(StringUtils.isNotBlank(target)){
			sql.append(" TargetId = '").append(target).append("' AND ");
		}
		if(StringUtils.isNotBlank(source)){
			sql.append(" source = '").append(source).append("' AND ");
		}
		if(StringUtils.isNotBlank(group)){
			sql.append(" GroupId = '").append(group).append("' AND ");
		}
		sql.append(" UpdatedAt > '").append(day).append("' AND UpdatedAt < '").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(dt)).append("'");
		List<Alert> alerts = queryAlerts(sql.toString());
		
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql.toString() + "]");
		return alerts;
		
	}
	public static List<Alert> getAlertsLastDay(String targetId) {
		Date dt = new java.sql.Date(System.currentTimeMillis());
		long diff = (long) 1000 * (long) 60 * (long) 60 * (long) 24;
		String previousDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(dt.getTime() - diff);
		String sql = "SELECT * FROM REPARO_ALERTS WHERE CreatedAt > '" + previousDate + "'";
		if (!StringUtils.isBlank(targetId)) {
			sql = sql + " AND TargetId = '" + targetId + "'";
		}

		List<Alert> alerts = queryAlerts(sql);
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB: " + alerts.size() + " from sql [" + sql + "]");
		return alerts;
	}

	public static Alert getLatestAlertByGroupAndTarget(String groupId, String targetId, String state) {
		String sql = "SELECT * FROM REPARO_ALERTS WHERE GroupId = '" + groupId + "' " + " AND TargetId = '" + targetId
				+ "' ";
		if (!StringUtils.isBlank(state)) {
			sql = sql + " AND State = '" + state + "' ";
		}
		sql = sql + " ORDER BY CreatedAt DESC";
		List<Alert> alerts = queryAlerts(sql);
		LOG.INFO(AlertAccess.class, "Alerts loaded from DB for targetId: " + targetId + " - " + alerts.size());
		// TODO# ==1?
		if (alerts.size() >= 1) {
			return alerts.get(0);
		} else {
			return null;
		}
	}

	public static List<Alert.AlertType> getAlertTypes() {
		return DBAccess.query(Alert.AlertType.class, "SELECT DISTINCT type FROM REPARO_ALERTS");
	}

	public static boolean remove(String targetId, Date createdAt) {
		boolean result = updateAlerts("DELETE FROM REPARO_ALERTS WHERE TargetId = '" + targetId + "' AND CreatedAt = '"
				+ getStringDate(createdAt) + "'") > 0;

		if (result)
			LOG.INFO(AlertAccess.class, "Alert removed from DB for: " + targetId);
		else {
			LOG.ERROR(AlertAccess.class, "Failure deleting alert from DB for: " + targetId);
		}
		return result;
	}

	public static boolean update(String alertId, String state) {
		boolean result = update(alertId, "State", state);
		if (result)
			LOG.INFO(AlertAccess.class, "Alert updated to " + state + " from DB for: " + alertId);
		else {
			LOG.ERROR(AlertAccess.class, "Failure updating alert from DB for: " + alertId);
		}
		return result;
	}

	public static boolean updateExtension(String alertId, String name, String value) {
		Alert alert = getAlertByAlertId(alertId);
		alert.setExtensionAttribute(name, value);
		boolean result = update(alertId, "Extension", alert.getExtension());
		if (result)
			LOG.INFO(AlertAccess.class,
					"Alert updated extension " + name + " to " + value + " from DB for: " + alertId);
		else {
			LOG.ERROR(AlertAccess.class, "Failure updating alert from DB for: " + alertId);
		}
		return result;
	}

	public static boolean updateExtension(Alert alert, String name, String value) {
		alert.setExtensionAttribute(name, value);
		boolean result = update(alert.getAlertId(), "Extension", alert.getExtension());
		if (result)
			LOG.INFO(AlertAccess.class,
					"Alert updated extension " + name + " to " + value + " from DB for: " + alert.getAlertId());
		else {
			LOG.ERROR(AlertAccess.class, "Failure updating alert from DB for: " + alert.getAlertId());
		}
		return result;
	}

	private static boolean update(String alertId, String field, String value) {
		StringBuilder sql = new StringBuilder();
		sql.append("UPDATE REPARO_ALERTS SET ").append(field).append(" = '").append(value).append("' , UpdatedAt = '")
				.append(getStringDate(new java.sql.Date(System.currentTimeMillis()))).append("' ");
		sql.append(" WHERE AlertId = '").append(alertId).append("' ");
		return updateAlerts(sql.toString()) > 0;
	}

	public static boolean update(String targetId, String state, Date createdAt) {
		StringBuilder sql = new StringBuilder();
		sql.append("UPDATE REPARO_ALERTS SET State = '").append(state).append("' , UpdatedAt = '")
				.append(getStringDate(new java.sql.Date(System.currentTimeMillis()))).append("' ");
		sql.append(" WHERE TargetId = '").append(targetId).append("' ");
		sql.append(" AND CreatedAt = '").append(getStringDate(createdAt)).append("' ");
		boolean result = updateAlerts(sql.toString()) > 0;

		if (result)
			LOG.INFO(AlertAccess.class, "Alert updated to " + state + " from DB for: " + targetId);
		else {
			LOG.ERROR(AlertAccess.class, "Failure updating alert from DB for: " + targetId);
		}
		return result;
	}

	public static boolean reachedThreshold(String type) {
		// Get all alerts that are updated in the last day
		// if >= 5 accepted
		// Activity includes any alerts(old queued + fresh accepted) that were
		// put into action in last 24 hours
		List<Alert> alerts = getActivityLastDay(type);

		// Cannot retrieve jobs - dont accept new jobs return true
		if (alerts == null) {
			return true;
		}
		Set<String> alertTargets = new HashSet<>();
		int acceptedAlerts = 0;
		for (Alert a : alerts) {
			if (a.getState().equalsIgnoreCase(Alert.STATES.ACCEPTED.toString())) {
				if(!alertTargets.contains(a.getTargetId())) {
					alertTargets.add(a.getTargetId());
					acceptedAlerts++;
				}
				if (acceptedAlerts >= PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.day", 5)) {
					return true;
				}
			}
		}
		return false;
	}
	
	

	public static boolean isExcessAlertsNotified(String type) {
		// Get all alerts in last day
		// if at least one queued so it must have already notified
		List<Alert> alerts = getAlerts(type, 1);

		// Cannot retrieve jobs - don't accept new jobs return true
		if (alerts == null) {
			return false;
		}
		for (Alert a : alerts) {
			if (a.getState().equalsIgnoreCase(Alert.STATES.QUEUED.toString())) {
				return true;
			}
		}
		return false;
	}

	public static List<Alert> queryAlerts(String sql) {
		return DBAccess.query(Alert.class, sql);
	}

	public static int updateAlerts(String sql) {
		return DBAccess.update(sql);
	}

	public static String getStringDate(java.sql.Date date) {
		SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		String dateString = formatter.format(date);
		return dateString;
	}

}