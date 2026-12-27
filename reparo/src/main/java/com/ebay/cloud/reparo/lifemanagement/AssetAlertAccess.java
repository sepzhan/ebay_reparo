package com.ebay.cloud.reparo.lifemanagement;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class AssetAlertAccess {
	
	public static boolean insertAssetAlertStatus(AssetAlertMetrics assetAlert){
		if(null == assetAlert) return true;
		try{
			return DBAccess.update(assetAlert.toInsertSQL()) > 0;
		}catch(Exception exception){
			LOG.ERROR(AssetAlertAccess.class, exception, "add asset alert metrics error");
			return false;
		}
	}
	
	public static List<AssetAlertMetrics> getAssetAlertStatus(String assetId){
		if(null == assetId) return null;
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_asset_alert_metrics where asset_id = ").append("'").append(assetId).append("'");
		
		try {
			return DBAccess.query(AssetAlertMetrics.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(AssetAlertAccess.class, "get asset alert metrics error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static List<AssetAlertMetrics> getRackAlertStatus(String domain, String alerttype, String healthstatus, String rackId){
		if(null == rackId) return null;
		
		boolean isFiltered = false;
		
		StringBuilder stringBuilder = new StringBuilder();
		
		stringBuilder.append("select * from reparo_asset_alert_metrics ");
		if(StringUtils.isNotBlank(domain) && !StringUtils.equalsIgnoreCase(domain, "all")) {
			if(!isFiltered) {
				stringBuilder.append("where compute_type='"+domain+"' ");
			}else {
				stringBuilder.append("and compute_type='"+domain+"' ");
			}
			isFiltered = true;
		}
		
		if(StringUtils.isNotBlank(alerttype) && !StringUtils.equalsIgnoreCase(alerttype, "all")) {
			if(!isFiltered) {
				if(StringUtils.equalsIgnoreCase(alerttype, "any")) {
					stringBuilder.append("where (alert_disk=1 or alert_cpu=1 or alert_mem=1 or alert_mb=1 or alert_raid=1 or alert_psu=1 or alert_sku=1 or alert_lom=1 or alert_battery=1 or alert_nic=1 or alert_gpu=1) ");
				}else {
					stringBuilder.append("where alert_"+alerttype+"=1 ");
				}
			}else {
				if(StringUtils.equalsIgnoreCase(alerttype, "any")) {
					stringBuilder.append("and (alert_disk=1 or alert_cpu=1 or alert_mem=1 or alert_mb=1 or alert_raid=1 or alert_psu=1 or alert_sku=1 or alert_lom=1 or alert_battery=1 or alert_nic=1 or alert_gpu=1) ");
				}else {
					stringBuilder.append("and alert_"+alerttype+"=1 ");
				}
			}
			isFiltered = true;
		}
		
		if(StringUtils.isNotBlank(healthstatus) && !StringUtils.equalsIgnoreCase(healthstatus, "all")) {
			if(!isFiltered) {
				stringBuilder.append("where health_status='"+healthstatus+"' ");
			}else {
				stringBuilder.append("and health_status='"+healthstatus+"' ");
			}
			isFiltered = true;
		}
		
		if(!isFiltered) {
			stringBuilder.append("where rack_id='"+rackId+"' ");
		}else {
			stringBuilder.append("and rack_id='"+rackId+"' ");
		}
		
		
		
		try {
			return DBAccess.query(AssetAlertMetrics.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(AssetAlertAccess.class, "get rack alert metrics error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static List<AssetAlertMetrics> getRackList(String domain, String alerttype, String healthstatus){
		boolean isFiltered = false;
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select rack_id, count(*) as count, max(health_status) as health_status from reparo_asset_alert_metrics ");
		if(StringUtils.isNotBlank(domain) && !StringUtils.equalsIgnoreCase(domain, "all")) {
			if(!isFiltered) {
				stringBuilder.append("where compute_type='"+domain+"' ");
			}else {
				stringBuilder.append("and compute_type='"+domain+"' ");
			}
			isFiltered = true;
		}
		
		if(StringUtils.isNotBlank(alerttype) && !StringUtils.equalsIgnoreCase(alerttype, "all")) {
			if(!isFiltered) {
				if(StringUtils.equalsIgnoreCase(alerttype, "any")) {
					stringBuilder.append("where (alert_disk=1 or alert_cpu=1 or alert_mem=1 or alert_mb=1 or alert_raid=1 or alert_psu=1 or alert_sku=1 or alert_lom=1 or alert_battery=1 or alert_nic=1 or alert_gpu=1) ");
				}else {
					stringBuilder.append("where alert_"+alerttype+"=1 ");
				}
			}else {
				if(StringUtils.equalsIgnoreCase(alerttype, "any")) {
					stringBuilder.append("and (alert_disk=1 or alert_cpu=1 or alert_mem=1 or alert_mb=1 or alert_raid=1 or alert_psu=1 or alert_sku=1 or alert_lom=1 or alert_battery=1 or alert_nic=1 or alert_gpu=1) ");
				}else {
					stringBuilder.append("and alert_"+alerttype+"=1 ");
				}
			}
			isFiltered = true;
		}
		
		if(StringUtils.isNotBlank(healthstatus) && !StringUtils.equalsIgnoreCase(healthstatus, "all")) {
			if(!isFiltered) {
				stringBuilder.append("where health_status='"+healthstatus+"' ");
			}else {
				stringBuilder.append("and health_status='"+healthstatus+"' ");
			}
			isFiltered = true;
		}
		stringBuilder.append(" group by rack_id");
		try {
			return DBAccess.query(AssetAlertMetrics.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(AssetAlertAccess.class, "get rack list error, "+e.getMessage());
			
		}
		return null;
		
	}
	

}
