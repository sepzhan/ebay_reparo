package com.ebay.cloud.reparo.db.cloudnative;

import java.text.SimpleDateFormat;
import java.util.List;

import org.apache.commons.lang.StringEscapeUtils;

import com.ebay.cloud.reparo.db.DBAccess;

public class CloudNativeRackDAO {
	public static Integer insertOrUpdate(CloudNativeRackDo rack) {
		StringBuilder sql = new StringBuilder();
		sql.append("INSERT INTO cloud_native_racks (rackId, cloudNative, createTime, updateTime) ");
		sql.append("VALUES (");
		sql.append("'").append(StringEscapeUtils.escapeSql(rack.getRackId())).append("',"); // RackId
		sql.append("'").append(rack.getCloudNative().name()).append("',"); // CloudNativeState
		sql.append("'").append(getStringDate(
				rack.getCreateTime() != null ? rack.getCreateTime() : new java.sql.Date(System.currentTimeMillis())))
				.append("',"); // createTime
		sql.append("'").append(getStringDate(
				rack.getUpdateTime() != null ? rack.getUpdateTime() : new java.sql.Date(System.currentTimeMillis())))
				.append("')"); // updateTime
		sql.append("ON DUPLICATE KEY UPDATE cloudNative='" + rack.getCloudNative().name());
		sql.append("', updateTime='" + getStringDate(
				rack.getUpdateTime() != null ? rack.getUpdateTime() : new java.sql.Date(System.currentTimeMillis())));
		sql.append("'");
		return updateRacks(sql.toString());
	}

	public static CloudNativeRackDo getCloudNativeRack(String rackId) {
		String sql = "SELECT * FROM cloud_native_racks WHERE rackId = '" + rackId + "' ";
		List<CloudNativeRackDo> racks = queryRacks(sql);
		if (racks.size() >= 1) {
			return racks.get(0);
		} else {
			return null;
		}
	}
	
	public static List<CloudNativeRackDo> getAllCloudNativeRacks() {
		String sql = "SELECT * FROM cloud_native_racks";
		return queryRacks(sql);
	}

	public static List<CloudNativeRackDo> queryRacks(String sql) {
		return DBAccess.query(CloudNativeRackDo.class, sql);
	}

	public static int updateRacks(String sql) {
		return DBAccess.update(sql);
	}

	public static String getStringDate(java.sql.Date date) {
		SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		String dateString = formatter.format(date);
		return dateString;
	}
}
