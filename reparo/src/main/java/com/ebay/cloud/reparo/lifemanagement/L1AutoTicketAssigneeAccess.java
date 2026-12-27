package com.ebay.cloud.reparo.lifemanagement;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Collectors;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.CalendarDAO;
import com.ebay.cloud.reparo.db.mongo.data.CalendarSchedule;
import com.ebay.cloud.reparo.onboarding.OnboardingRackDetailAccess;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.util.LOG;

public class L1AutoTicketAssigneeAccess {
	


	public static boolean overwriteL1AutoTicketAssignee(L1AutoTicketAssignee l1AutoTicketAssignee, boolean append){
		if(null == l1AutoTicketAssignee) return false;
		try{
			String userId = l1AutoTicketAssignee.getUser_id();
			if(StringUtils.isBlank(userId)) {
				return false;
			}
			if(!append) {
				DBAccess.update(l1AutoTicketAssignee.toDeleteSQL(userId));
				return DBAccess.update(l1AutoTicketAssignee.toInsertSQL()) > 0;
			}else {
				if(DBAccess.update(l1AutoTicketAssignee.toUpdateSQL()) > 0){
					return true;
				}else {
					return DBAccess.update(l1AutoTicketAssignee.toInsertSQL()) > 0;
				}
			}
				
			
		}catch(Exception exception){
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, exception, "insertL1AutoTicketAssignee error");
			return false;
		}
	}
	
	public static boolean updateEnableStatusById(String id, int enabled){
		try {
			int result = DBAccess.update("update reparo_auto_ticket_assignee set enabled="+enabled+" where user_id='"+id+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "updateEnableStatusById "+id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static boolean deleteById(String id){
		try {
			int result = DBAccess.update("delete from reparo_auto_ticket_assignee where user_id='"+id+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "deleteById "+id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	
	public static boolean updateAvaDateById(String id, String avaDate){
		try {
			int result = DBAccess.update("update reparo_auto_ticket_assignee set ava_date='"+avaDate+"' where user_id='"+id+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "updateAvaDateById "+id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	
	public static synchronized String getAvailableAssignee(String region, String function){
		if(StringUtils.isBlank(region)) {
			return null;
		}else {
			region = region.toUpperCase();
		}
		SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yyyy");
		try {
//			List<L1AutoTicketAssignee> list = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where region='"+region+"'");
//			for (L1AutoTicketAssignee assignee : list) {
//				try {
//					int newEnabled = assignee.getEnabled();
//					String newUnavaDates = assignee.getUnava_date();
//					String newAvaDates = assignee.getAva_date();
//					
//	
//					String unavaDates = assignee.getUnava_date();
//					if(unavaDates!=null && unavaDates.startsWith("\"") && unavaDates.endsWith("\"") && unavaDates.length()>=2) {
//						unavaDates = unavaDates.substring(1,unavaDates.length()-1);
//					}
//					if(StringUtils.isNotBlank(unavaDates)) {
//						String[] unavaDateList = unavaDates.split(",");
//						for (String unavaDate: unavaDateList) {
//							try {
//								Date unavadate = sdf.parse(unavaDate);
//								if(new Date().getTime()-unavadate.getTime()>0 && new Date().getTime()-unavadate.getTime()<24*3600*1000) {
//									newEnabled = 0;
//									newUnavaDates = newUnavaDates.replaceAll(unavaDate, "").replaceAll(unavaDate+",", "");
//								}else if(new Date().getTime()-unavadate.getTime()>24*3600*1000) {
//									newUnavaDates = newUnavaDates.replaceAll(unavaDate, "").replaceAll(unavaDate+",", "");
//								}
//							}catch(Exception ignore) {}
//						}
//					}
//					
//					String avaDates = assignee.getAva_date();
//					if(avaDates!=null && avaDates.startsWith("\"") && avaDates.endsWith("\"") && avaDates.length()>=2) {
//						avaDates = avaDates.substring(1,avaDates.length()-1);
//					}
//					if(StringUtils.isNotBlank(avaDates)) {
//						String[] avaDateList = avaDates.split(",");
//						for (String avaDate: avaDateList) {
//							try {
//								Date avadate = sdf.parse(avaDate);
//								if(new Date().getTime()-avadate.getTime()>0 && new Date().getTime()-avadate.getTime()<24*3600*1000) {
//									newEnabled = 1;
//									newAvaDates = newAvaDates.replaceAll(avaDate, "").replaceAll(avaDate+",", "");
//								}else if(new Date().getTime()-avadate.getTime()>24*3600*1000) {
//									newAvaDates = newAvaDates.replaceAll(avaDate, "").replaceAll(avaDate+",", "");
//								}
//							}catch(Exception ignore) {}
//	
//						}
//					}
//					if(newEnabled!=assignee.getEnabled() || !StringUtils.equalsIgnoreCase(assignee.getAva_date(), newAvaDates) || !StringUtils.equalsIgnoreCase(assignee.getUnava_date(), newUnavaDates)) {
//						DBAccess.update("update reparo_auto_ticket_assignee set ava_date='"+newAvaDates+"', unava_date='"+newUnavaDates+"', enabled="+newEnabled+" where user_id='"+assignee.getUser_id()+"'");
//					}
//				}catch(Exception ignore) {}
//				
//			}
			
			HashMap<String, Float> oooSet = new HashMap<String, Float>();
			List<CalendarSchedule>  scheduleList = null;
			try{
				scheduleList = CalendarDAO.instance().getMatchedSchedulesByDate(new Date());
			}catch(Exception e) {
				LOG.ERROR(L1AutoTicketAssigneeAccess.class, "nudata getAllL1AutoTicketAssignees error, "+e.getMessage());
			}
			if(scheduleList!=null) {
				for (CalendarSchedule s : scheduleList) {
					String uid = s.getState();
					List<L1AutoTicketAssignee> excludeList = null;
					Float weight = 0f;
					try {
						weight = new Float(s.getWeight().trim().replace("%", ""))/100;
					}catch(Exception ignore) {}
					

					

					switch(uid) {
						case "L1 TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid')");
							break;
						case "L2 TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L2' or function='Hybrid')");
							break;
						case "L1 SLC TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='SLC'");
							break;
						case "L1 RNO TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='RNO'");
							break;
						case "L1 LVS TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='LVS'");
							break;
						case "ALL TEAMS":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where");
							break;
						default:
							
							oooSet.put(uid, weight);
							break;
					}
					if(excludeList!=null) {
						for (L1AutoTicketAssignee worker: excludeList) {
							uid = worker.getUser_id();
							oooSet.put(uid, weight);
						}
					}
					
				}
			}
			
			float max = 0;
			String selectedAssignee = null;
			List<L1AutoTicketAssignee> list = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where enabled=1 and (`function`='"+function+"' or `function`='Hybrid') and region='"+region+"'");
			for (L1AutoTicketAssignee assignee : list) {
				float value = assignee.getWeight()* new Random().nextInt(100);

				if(oooSet.keySet().contains(assignee.getUser_id())) {
					value = oooSet.get(assignee.getUser_id())* new Random().nextInt(100);
				}
				if(value>max) {
					max = value;
					selectedAssignee = assignee.getUser_id();
				}
			}
			return selectedAssignee;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "getAllL1AutoTicketAssignees error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	
	public static synchronized String getBestMatchAssignee(String assetId, String rackId, String region, String function){
		if(StringUtils.isBlank(region)) {
			return null;
		}else {
			region = region.toUpperCase();
		}
		SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yyyy");
		try {
			HashMap<String, Float> oooSet = new HashMap<String, Float>();
			List<CalendarSchedule>  scheduleList = null;
			try{
				scheduleList = CalendarDAO.instance().getMatchedSchedulesByDate(new Date());
			}catch(Exception e) {
				LOG.ERROR(L1AutoTicketAssigneeAccess.class, "nudata getAllL1AutoTicketAssignees error, "+e.getMessage());
			}
			if(scheduleList!=null) {
				for (CalendarSchedule s : scheduleList) {
					String uid = s.getState();
					List<L1AutoTicketAssignee> excludeList = null;
					Float weight = 0f;
					try {
						weight = new Float(s.getWeight().trim().replace("%", ""))/100;
					}catch(Exception ignore) {}
					

					

					switch(uid) {
						case "L1 TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid')");
							break;
						case "L2 TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L2' or function='Hybrid')");
							break;
						case "L1 SLC TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='SLC'");
							break;
						case "L1 RNO TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='RNO'");
							break;
						case "L1 LVS TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='LVS'");
							break;
						case "ALL TEAMS":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where");
							break;
						default:
							
							oooSet.put(uid, weight);
							break;
					}
					if(excludeList!=null) {
						for (L1AutoTicketAssignee worker: excludeList) {
							uid = worker.getUser_id();
							oooSet.put(uid, weight);
						}
					}
					
				}
			}
			
			
			List<L1AutoTicketAssignee> list = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where enabled=1 and (`function`='"+function+"' or `function`='Hybrid') and region='"+region+"'");
			
			List<String> avaAssigneeList = new ArrayList<String>();
			for (L1AutoTicketAssignee assignee : list) {				
				if(assignee.getWeight()>0) {
					if( !oooSet.keySet().contains(assignee.getUser_id()) || oooSet.get(assignee.getUser_id())>0 ) {
						avaAssigneeList.add(assignee.getUser_id().toLowerCase());
					}
				}
			}
			
			List<Entity> assetL1List = SnowClient.getService().queryL1ByAsset(assetId);
			
			if(assetL1List!=null && assetL1List.size()>0) {
				for(Entity t: assetL1List) {
					String preassignee = t.get("assignee");					
					if(preassignee!=null && avaAssigneeList.contains(preassignee.toLowerCase())) {						
						return preassignee;
					}
				}
			}
			
			List<Entity> rackL1List = SnowClient.getService().queryActiveL1ByRack(rackId);
			
			if(rackL1List!=null && rackL1List.size()>0) {
				for(Entity t: rackL1List) {
					String preassignee = t.get("assignee");
					if(preassignee!=null && avaAssigneeList.contains(preassignee.toLowerCase())) {						
						return preassignee;
					}
				}
			}
			
			List<Entity> allL1List = SnowClient.getService().queryAllActiveL1();
			Map<String, Integer> workableCount = new HashMap<String, Integer>();
			if(allL1List!=null && allL1List.size()>0) {
				for(Entity t: allL1List) {
					String assignee = t.get("assignee");
					String pendingon = t.get("pendingon");
					if(!StringUtils.containsIgnoreCase(pendingon, "L1-DOWNTIME") && !StringUtils.containsIgnoreCase(pendingon, "L1-PART")) {						
						if(workableCount.get(assignee)!=null) {
							workableCount.put(assignee, (workableCount.get(assignee)+1));
						}else {
							workableCount.put(assignee, 1);
						}
					}					
				}
			}
			
			List<String> sortedList = workableCount.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).collect(Collectors.toList());
			
			if(sortedList!=null && sortedList.size()>0) {
				for(String assignee: sortedList) {					
					if(assignee!=null && avaAssigneeList.contains(assignee.toLowerCase())) {						
						return assignee;
					}
				}
			}
			
			float max = 0;
			String selectedAssignee = null;
			for (L1AutoTicketAssignee assignee : list) {
				float value = assignee.getWeight()* new Random().nextInt(100);

				if(oooSet.keySet().contains(assignee.getUser_id())) {
					value = oooSet.get(assignee.getUser_id())* new Random().nextInt(100);
				}
				if(value>max) {
					max = value;
					selectedAssignee = assignee.getUser_id();
				}
			}
			return selectedAssignee;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "getAllL1AutoTicketAssignees error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static synchronized HashMap<String, Float> getAllOOOAssignee(){
		
		try {
			
			HashMap<String, Float> oooSet = new HashMap<String, Float>();
			List<CalendarSchedule>  scheduleList = CalendarDAO.instance().getMatchedSchedulesByDate(new Date());
			if(scheduleList!=null) {
				for (CalendarSchedule s : scheduleList) {
					String uid = s.getState();
					List<L1AutoTicketAssignee> excludeList = null;
					Float weight = 0f;
					try {
						weight = new Float(s.getWeight().trim().replace("%", ""))/100;
					}catch(Exception ignore) {}
					
					switch(uid) {
						case "L1 TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid')");
							break;
						case "L2 TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L2' or function='Hybrid')");
							break;
						case "L1 SLC TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='SLC'");
							break;
						case "L1 RNO TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='RNO'");
							break;
						case "L1 LVS TEAM":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee where (function='L1' or function='Hybrid') and region='LVS'");
							break;
						case "ALL TEAMS":
							excludeList = DBAccess.query(L1AutoTicketAssignee.class, "select * from reparo_auto_ticket_assignee");
							break;
						default:
							
							oooSet.put(uid, weight);
							break;
					}
					if(excludeList!=null) {
						for (L1AutoTicketAssignee worker: excludeList) {
							uid = worker.getUser_id();
							oooSet.put(uid, weight);
						}
					}
					
				}
			}
			
			return oooSet;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "getAllOOOAssignee error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	
	public static boolean updateUnAvaDateById(String id, String unAvaDate){
		try {
			int result = DBAccess.update("update reparo_auto_ticket_assignee set unava_date='"+unAvaDate+"' where user_id='"+id+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "updateUnAvaDateById "+id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	
	public static boolean updateWeightByUserId(String user_id, float weight){
		try {
			int result = DBAccess.update("update reparo_auto_ticket_assignee set weight="+weight+" where user_id='"+user_id+"'");
			return result>0;
		} catch (Exception e) {
			LOG.ERROR(OnboardingRackDetailAccess.class, "updateWeightByUserId "+user_id+" error, "+e.getMessage());
			
		}
		return false;
		
	}
	
	public static List<L1AutoTicketAssignee> getAllL1AutoTicketAssignees(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("select * from reparo_auto_ticket_assignee order by user_id");
		
		try {
			return DBAccess.query(L1AutoTicketAssignee.class, stringBuilder.toString());
		} catch (Exception e) {
			LOG.ERROR(L1AutoTicketAssigneeAccess.class, "getAllL1AutoTicketAssignees error, "+e.getMessage());
			
		}
		return null;
		
	}
	
	

}
