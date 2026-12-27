package com.ebay.cloud.reparo.lifemanagement;

import java.util.Calendar;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

public class AssetLifeAccess {
	

	private static final String START = "1970-01-01";

	public static boolean insertAssetLifeStatus(LifeStatusDetail lifeStatusDetail){
		if(null == lifeStatusDetail) return true;
		try{
			return DBAccess.update(lifeStatusDetail.toInsertSQL()) > 0;
		}catch(Exception exception){
			LOG.ERROR(AssetLifeAccess.class, exception, "add asset life status error");
			return false;
		}
	}
	
	public static List<LifeStatusDetail> getAssetLifeStatus(String assetId, LCMState status, String operationName,Operation operationType,Integer limit,String startDate,String endate){
		if(null == assetId) return null;
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from REPARO_ASSET_MANAGEMENT_HISTORY where assetid = ").append("'").append(assetId).append("'");
	
		if(null != operationName && !"".equals(operationName)){
			stringBuilder.append(" and operationName like '%").append(operationName).append("%' ");
			
		}
		
		if(null != status){
			stringBuilder.append(" and lcmState = '").append(status.name()).append("' ");
			
		}
		
		if(null != operationType){
			stringBuilder.append(" and operationType = '").append(operationType).append("' ");
		}
		if(StringUtils.isBlank(startDate)){
			startDate = START;
		}
		if(StringUtils.isBlank(endate)){
			Calendar calendar = Calendar.getInstance();
			calendar.add(Calendar.DAY_OF_MONTH, 1);
			endate = DateUtil.day(calendar.getTime());
		}
		stringBuilder.append(" and updateTime between '").append(startDate).append("' and '").append(endate).append("'");
		stringBuilder.append(" order by updateTime desc ");
		
		if(null != limit && limit >0){
			stringBuilder.append("limit 0,").append(limit);
		}
		try {
			return DBAccess.query(LifeStatusDetail.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(AssetLifeAccess.class, "get asset life status error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static List<LifeStatusDetail> getRecentFaultyAssets(String startDate, String endate){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("select distinct(assetid) from REPARO_ASSET_MANAGEMENT_HISTORY where lcmState = 'Error' and operationName='MarkLCMStatusTask' ");
        
        if(StringUtils.isBlank(startDate)){
            startDate = START;
        }
        if(StringUtils.isBlank(endate)){
            Calendar calendar = Calendar.getInstance();
            endate = DateUtil.day(calendar.getTime());
        }
        stringBuilder.append(" and updateTime between '").append(startDate).append("' and '").append(endate).append("'");
        LOG.DEBUG(AssetLifeAccess.class, stringBuilder.toString());

        try {
            return DBAccess.query(LifeStatusDetail.class,stringBuilder.toString());
        } catch (Exception e) {
            LOG.ERROR(AssetLifeAccess.class, "get recent faulty asset error, "+e.getMessage());
            
        }
        return null;
        
    }
	
	
	public static List<LifeStatusDetail> getRecentVerifiedAssets(int days){
        StringBuilder stringBuilder = new StringBuilder();
        stringBuilder.append("select distinct(assetid) from REPARO_ASSET_MANAGEMENT_HISTORY where lcmState in ('Good','Registered') ");
        
        
        Calendar calendar = Calendar.getInstance();
        String endate = DateUtil.day(calendar.getTime());
        calendar.add(Calendar.DATE, -days);        
		String startDate = DateUtil.day(calendar.getTime());
		
        stringBuilder.append(" and updateTime between '").append(startDate).append("' and '").append(endate).append("'");
        LOG.DEBUG(AssetLifeAccess.class, stringBuilder.toString());

        try {
            return DBAccess.query(LifeStatusDetail.class,stringBuilder.toString());
        } catch (Exception e) {
            LOG.ERROR(AssetLifeAccess.class, "get recent faulty asset error, "+e.getMessage());
            
        }
        return null;
        
    }

}
