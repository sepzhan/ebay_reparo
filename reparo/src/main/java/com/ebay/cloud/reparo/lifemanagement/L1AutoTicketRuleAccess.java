package com.ebay.cloud.reparo.lifemanagement;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.onboarding.OnboardingRackDetailAccess;
import com.ebay.cloud.reparo.util.LOG;

public class L1AutoTicketRuleAccess {
	


	public static boolean insertL1AutoTicketRule(L1AutoTicketRule l1AutoTicketRule){
		if(null == l1AutoTicketRule) return false;
		try{
			return DBAccess.update(l1AutoTicketRule.toInsertSQL()) > 0;
		}catch(Exception exception){
			LOG.ERROR(L1AutoTicketRuleAccess.class, exception, "insertL1AutoTicketRule error");
			return false;
		}
	}
	
	
	public static boolean updateEnableStatusById(int id, int enabled){
		try {
			int result = DBAccess.update("update reparo_auto_ticket_rule set enabled="+enabled+" where id="+id);
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "updateEnableStatusById "+id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static boolean deleteById(int id){
		try {
			int result = DBAccess.update("delete from reparo_auto_ticket_rule where id="+id);
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "deleteById "+id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static List<L1AutoTicketRule> getAllL1AutoTicketRules(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_auto_ticket_rule order by id");
		
		try {
			return DBAccess.query(L1AutoTicketRule.class, stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketRuleAccess.class, "getAllL1AutoTicketRules error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static List<L1AutoTicketRule> getAllEnabledL1AutoTicketRules(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_auto_ticket_rule where enabled=1 order by id");
		
		try {
			return DBAccess.query(L1AutoTicketRule.class, stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketRuleAccess.class, "getAllL1AutoTicketRules error, "+e.getMessage());
			
		}
		return null;
		
	}

}
