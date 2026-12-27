package com.ebay.cloud.reparo.onboarding;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class OnboardingRackDetailAccess {
	

	private static final String START = "1995-05-01 00:00:00";
	

	public static boolean deleteRackBySWPFA(String swpfaId){
		if (StringUtils.isBlank(swpfaId)){
			return false;
		}		
		
		List<OnboardingRackDetailMgmt> list1 = null;
		List<OnboardingRackDetailTraffic> list2 = null;
		try {
			String rackId = null;
			int size = 0;
			list1 = DBAccess.query(OnboardingRackDetailMgmt.class,"select * from reparo_onboarding_rack_details_mgmt where swpfa_mgmt_id='"+swpfaId+"'");
			if(list1!=null && list1.size()>0){
				size++;
				rackId = list1.get(0).getRack_id();
				list2 = DBAccess.query(OnboardingRackDetailTraffic.class,"select * from reparo_onboarding_rack_details_traffic where rack_id='"+rackId+"'");
				if(list2!=null && list2.size()>0){
					size++;					
				}
			}else{
				list2 = DBAccess.query(OnboardingRackDetailTraffic.class,"select * from reparo_onboarding_rack_details_traffic where swpfa_traffic_id='"+swpfaId+"'");
				if(list2!=null && list2.size()>0){
					size++;
					rackId = list2.get(0).getRack_id();
					list1 = DBAccess.query(OnboardingRackDetailMgmt.class,"select * from reparo_onboarding_rack_details_mgmt where rack_id='"+rackId+"'");
					if(list1!=null && list1.size()>0){
						size++;					
					}
				}
			}
						
			if(size==1){
				DBAccess.update("delete from reparo_onboarding_rack_details_traffic where swpfa_traffic_id='"+swpfaId+"'");
				DBAccess.update("delete from reparo_onboarding_rack_details_mgmt where swpfa_mgmt_id='"+swpfaId+"'");
				DBAccess.update("delete from reparo_onboarding_rack_details where rack_id='"+rackId+"'");
				return true;
			}else if(size==2){
				DBAccess.update("delete from reparo_onboarding_rack_details_traffic where swpfa_traffic_id='"+swpfaId+"'");
				DBAccess.update("delete from reparo_onboarding_rack_details_mgmt where swpfa_mgmt_id='"+swpfaId+"'");
				
			}			
			
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "deleteRackBySWPFA "+swpfaId+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	
	public static boolean updateCommentsByRackId(String rackId, String comments){
		if (StringUtils.isBlank(rackId)){
			return false;
		}		
		
		try {
			int result = DBAccess.update("update reparo_onboarding_rack_details set oosla_reason ='"+comments+"' where rack_id='"+rackId+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "updateCommentsByRackId "+rackId+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	
	public static List<OnboardingExcuseLabel> getAllExcuseLabels(){		
		try {			
			return DBAccess.query(OnboardingExcuseLabel.class,"select * from reparo_onboarding_rack_labels;");			
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "select reparo_onboarding_rack_labels error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static boolean updateExcuseByRackId(String rackId, String type, int excuse){
		if (StringUtils.isBlank(rackId)){
			return false;
		}		
		
		try {
			int result = DBAccess.update("update reparo_onboarding_rack_details set excuse_"+type+"_oosla="+excuse+" where rack_id='"+rackId+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "updateExcuseByRackId "+rackId+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static boolean updateLabelByRackId(String rackId, String type, String label){
		if (StringUtils.isBlank(rackId)){
			return false;
		}		
		
		try {
			int result = DBAccess.update("update reparo_onboarding_rack_details set excuse_"+type+"_label='"+label+"' where rack_id='"+rackId+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "updateLabelByRackId "+rackId+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static boolean insertOoslaLabel(String label){
		if (StringUtils.isBlank(label)){
			return false;
		}		
		
		try {
			int result = DBAccess.update("insert into reparo_onboarding_rack_labels values ('"+label+"')");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "insert into reparo_onboarding_rack_labels error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static List<OnboardingRackDetail> getOnboardingRackDetails(String rackId, String startDate, String endDate, boolean report){
		StringBuilder stringBuilder = new StringBuilder();
		if(StringUtils.isNotBlank(rackId)){
			stringBuilder.append("select * from reparo_onboarding_rack_details where rack_id = '").append(rackId).append("'");			
		}else{
			if (StringUtils.isBlank(startDate)){
				startDate = START;
			}
			if (StringUtils.isBlank(endDate)){
				SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				endDate = sdf.format(new Date());
			}
			if(!report){
				stringBuilder.append("select * from reparo_onboarding_rack_details where rqsvr_open_time>'"+ startDate+"' and rqsvr_open_time<'"+endDate+"'");
				stringBuilder.append(" order by rqsvr_open_time desc");
				
			}else{
				stringBuilder.append("select * from reparo_onboarding_rack_details where rack_arrive_time!='n/a' and rack_arrive_time is not NUll and DATE_ADD(rack_arrive_time,INTERVAL 5 DAY)>'"+ startDate+"' and DATE_ADD(rack_arrive_time,INTERVAL 5 DAY)<'"+endDate+"' and overall_status!='Cancelled' and ((overall_status!='Completed' and DATE_ADD(rack_arrive_time,INTERVAL 5 DAY)<now()) or (overall_status='Completed' and onboarding_duration_after_receive>5))");
				stringBuilder.append(" order by rack_arrive_time desc");
				
			}
		}
		try {
			return DBAccess.query(OnboardingRackDetail.class,stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "get onboarding rack details error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	public static HashMap <String,OnboardingRackDetailMgmt> getOnboardingRackDetailsMgmt(String rackId){
		StringBuilder stringBuilder = new StringBuilder();
		HashMap <String,OnboardingRackDetailMgmt> map = new HashMap<String,OnboardingRackDetailMgmt>(); 
		if(rackId==null){
			stringBuilder.append("select * from reparo_onboarding_rack_details_mgmt");			
		}else{		
			stringBuilder.append("select * from reparo_onboarding_rack_details_mgmt where rack_id='"+rackId+"'");
		}
				
		try {
			List<OnboardingRackDetailMgmt> list = DBAccess.query(OnboardingRackDetailMgmt.class,stringBuilder.toString());
			if (list!=null){
				for(OnboardingRackDetailMgmt mgmtDetail:list){
					map.put(mgmtDetail.getRack_id(), mgmtDetail);
				}
			}
			return map;
			
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "get onboarding rack details mgmt error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static HashMap<String, OnboardingRackDetailTraffic> getOnboardingRackDetailsTraffic(String rackId){
		StringBuilder stringBuilder = new StringBuilder();
		HashMap <String,OnboardingRackDetailTraffic> map = new HashMap<String,OnboardingRackDetailTraffic>(); 
		if(rackId==null){
			stringBuilder.append("select * from reparo_onboarding_rack_details_traffic");			
		}else{		
			stringBuilder.append("select * from reparo_onboarding_rack_details_traffic where rack_id='"+rackId+"'");
		}
				
		try {
			List<OnboardingRackDetailTraffic> list = DBAccess.query(OnboardingRackDetailTraffic.class,stringBuilder.toString());
			if (list!=null){
				for(OnboardingRackDetailTraffic trafficDetail:list){
					map.put(trafficDetail.getRack_id(), trafficDetail);
				}
			}
			return map;
			
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "get onboarding rack details mgmt error, "+e.getMessage());
			
		}
		return null;
		
	}

}
