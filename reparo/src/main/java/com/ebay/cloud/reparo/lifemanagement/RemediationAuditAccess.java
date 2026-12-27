package com.ebay.cloud.reparo.lifemanagement;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class RemediationAuditAccess {
	

	private static final String START = "1970-01-01";

	public static boolean insertAuditLog(RemediationAuditLog remediationAuditLog){
		if(null == remediationAuditLog) return false;
		try{
			return DBAccess.update(remediationAuditLog.toInsertSQL()) > 0;
		}catch(Exception exception){
			LOG.ERROR(RemediationAuditAccess.class, exception, "add remediation audit log error");
			return false;
		}
	}
	
	
	public static boolean insertBreakfixLog(BreakfixTicketHistoryLog breakfixTicketHistoryLog){
		if(null == breakfixTicketHistoryLog) return false;
		try{
			return DBAccess.update(breakfixTicketHistoryLog.toInsertSQL()) > 0;
		}catch(Exception exception){
			LOG.ERROR(RemediationAuditAccess.class, exception, "add breakfixTicketHistoryLog error");
			return false;
		}
	}
	
	public static List<RemediationAuditLog> getLatestRemediationAuditLog(){
		StringBuilder stringBuilder = new StringBuilder();
		SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
		long DAY_IN_MS = 1000 * 60 * 60 * 24;
		Date d = new Date(System.currentTimeMillis() - (7 * DAY_IN_MS));
		String date = sdf.format(d);
		stringBuilder.append("select * from reparo_remediation_audit");		
		stringBuilder.append(" where audit_time > '"+date+"' and new_status='maintenance' order by audit_time desc");
		
		
		try {
			return DBAccess.query(RemediationAuditLog.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(RemediationAuditAccess.class, "get remediation audit error, "+e.getMessage());
			
		}
		return null;
		
	}

}
