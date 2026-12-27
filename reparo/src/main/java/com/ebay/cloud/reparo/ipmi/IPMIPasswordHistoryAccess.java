package com.ebay.cloud.reparo.ipmi;

import java.util.Calendar;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

public class IPMIPasswordHistoryAccess {
	

	private static final String START = "1970-01-01";

	public static boolean insertNamePassword(IPMIPasswordDetail pair){
		if(null == pair) return false;
		try{
			return DBAccess.update(pair.toInsertSQL()) > 0;
		}catch(Exception exception){
			LOG.ERROR(IPMIPasswordHistoryAccess.class, exception, "add username password error");
			return false;
		}
	}
	
	public static List<IPMIPasswordDetail> getAllNamePasswords(){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_ipmi_password_history order by updateTime desc limit 10");
		try {
			return DBAccess.query(IPMIPasswordDetail.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(IPMIPasswordHistoryAccess.class, "get name password error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static String getLastPasswordByName(String user){
		
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_ipmi_password_history where name=? and updateTime < NOW() - INTERVAL 10 Day order by updateTime desc limit 1");
		try {
			List<IPMIPasswordDetail> result = DBAccess.query(IPMIPasswordDetail.class,stringBuilder.toString(), user);
			if(result!=null && result.size()>0) {
				return result.get(0).getPassword();
			}
		} catch (Exception e) {
			LOG.ERROR(IPMIPasswordHistoryAccess.class, "get last password error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	

}
