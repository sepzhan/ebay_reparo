package com.ebay.cloud.reparo.db.cloudnative;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringEscapeUtils;

import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType;
import com.ebay.cloud.reparo.db.DBAccess;

public class CloudNativeAssetDAO {
	public static Integer insertOrUpdate(CloudNativeAssetDo asset) {
		List<CloudNativeAssetDo> assets = new ArrayList<>();
		assets.add(asset);
		return insertOrUpdate(assets);
	}

	public static Integer insertOrUpdate(List<CloudNativeAssetDo> assets) {
		if (assets == null || assets.isEmpty()) {
			return 0;
		}

		StringBuilder sql = new StringBuilder();
		sql.append(
				"REPLACE INTO cloud_native_assets (assetId, cloudNative, rackId, fqdn, computeType, reservedResource, sku, serial, tag, createTime, updateTime) ");
		sql.append("VALUES");
		Integer index = 0;
		for (CloudNativeAssetDo asset : assets) {
			if (index > 0) {
				sql.append(",");
			}
			sql.append("(");
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getAssetId())).append("',"); // assetId
			sql.append("'").append(asset.getCloudNative().name()).append("',"); // cloudNativeState
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getRackId())).append("',"); // rackId
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getFqdn())).append("',"); // fqdn
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getComputeType())).append("',"); // computeType
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getReservedResource())).append("',"); // reservedResource
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getSku())).append("',"); // sku
			sql.append("'").append(StringEscapeUtils.escapeSql(asset.getSerial())).append("',"); // serial
			sql.append("'").append(asset.getTag()).append("',"); // tag
			sql.append("'").append(getStringDate(asset.getCreateTime() != null ? asset.getCreateTime()
					: new java.sql.Date(System.currentTimeMillis()))).append("',"); // createTime
			sql.append("'").append(getStringDate(asset.getUpdateTime() != null ? asset.getUpdateTime()
					: new java.sql.Date(System.currentTimeMillis()))).append("')"); // updateTime
			index++;
		}
		return updateAssets(sql.toString());
	}

	public static CloudNativeAssetDo getCloudNativeAsset(String assetId) {
		String sql = "SELECT * FROM cloud_native_assets WHERE assetId = '" + assetId + "' ";
		List<CloudNativeAssetDo> racks = queryAssets(sql);
		if (racks.size() >= 1) {
			return racks.get(0);
		} else {
			return null;
		}
	}

	public static List<String> getAllForceUnCloudNativeAssets() {
		List<String> assetIds = new ArrayList<>();
		String sql = "SELECT * FROM cloud_native_assets WHERE cloudNative = '"
				+ CloudNativeTagType.FORCEUNCLOUDNATIVE.name() + "' ";
		List<CloudNativeAssetDo> cloudNativeAssets = queryAssets(sql);
		if (cloudNativeAssets != null && !cloudNativeAssets.isEmpty()) {
			for (CloudNativeAssetDo cloudNativeAssetDo : cloudNativeAssets) {
				assetIds.add(cloudNativeAssetDo.getAssetId());
			}
		}
		return assetIds;
	}

	public static List<CloudNativeAssetDo> queryAssets(String sql) {
		return DBAccess.query(CloudNativeAssetDo.class, sql);
	}

	public static int updateAssets(String sql) {
		return DBAccess.update(sql);
	}

	public static String getStringDate(java.sql.Date date) {
		SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		String dateString = formatter.format(date);
		return dateString;
	}
}
