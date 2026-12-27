package com.ebay.cloud.reparo.db.mongo.data;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;
import org.mongodb.morphia.query.UpdateOperations;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.Key;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.common.Options;
import org.monstor.client.operations.common.ReadConsistency;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.DeleteRequest;
import org.monstor.client.operations.mutate.DeleteResponse;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.ReparoInstance;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;


public class CalendarDAO {

	private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.calendar", "Reparocalendar");
	private static final Map<Integer, String> calendarIdToString = new HashMap<Integer, String>();

	private  CalendarDAO(){
		try {
			m_ds = MongoDataDaoManager.instance().getDs();
		}catch(Exception ignore) {}

		calendarIdToString.put(1, "Vacation");
		calendarIdToString.put(2, "OOO");
		calendarIdToString.put(3, "Project");
		calendarIdToString.put(4, "Doctor Apt");
		calendarIdToString.put(5, "Travel");
		calendarIdToString.put(6, "Birthday");
		calendarIdToString.put(7, "National Holiday");
		calendarIdToString.put(8, "Others");
	}

	public String mapCalendarIdToString(int calendarId) {
		return calendarIdToString.get(calendarId);
	}

	private static class InstanceHolder{
		public static CalendarDAO instance = new CalendarDAO();
	}
	
	public static CalendarDAO instance(){
		return InstanceHolder.instance;
	}
	
	
	public void createSchedule(CalendarSchedule schedule){
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				Key key = KeyFactory.create(schedule.getId());
				RequestFactory fac = RequestFactory.of(docName);
				ObjectMapper mapper = new ObjectMapper();
				ObjectNode objParent = mapper.createObjectNode();
				objParent.put("id", schedule.getId());
				objParent.put("calendarId", schedule.getCalendarId());
				objParent.put("title", schedule.getTitle());
				objParent.put("state", schedule.getState());
				objParent.put("weight", schedule.getWeight());
				objParent.put("location", schedule.getLocation());
				objParent.put("category", schedule.getCategory());
				objParent.put("color", schedule.getColor());
				objParent.put("bgColor", schedule.getBgColor());
				objParent.put("dragBgColor", schedule.getDragBgColor());
				objParent.put("borderColor", schedule.getBorderColor());
				objParent.put("isAllDay", schedule.isAllDay());
				objParent.put("isFocused", schedule.isFocused());
				objParent.put("isPending", schedule.isPending());
				objParent.put("isVisible", schedule.isVisible());
				objParent.put("isReadOnly", schedule.isReadOnly());
				objParent.put("isPrivate", schedule.isPrivate());
				
				objParent.putPOJO("start", schedule.getStart());
				objParent.putPOJO("end", schedule.getEnd());
				
				Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90000)));
				boolean result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
				if(!result) {
					throw new IllegalStateException("Failed to upsert nudoc reparocalendar for " + schedule.getId());
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, e, "Failed to create nudoc reparocalendar for " + schedule.getId());
			throw new RuntimeException(e);
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			if(null != schedule){
				try {
					m_ds.save(schedule);
					LOG.INFO(this, String.format("created schedule successfully"));
				} catch (Exception e) {
					LOG.ERROR(this, e,"failure to create schedule");
					throw new RuntimeException(e);
				}
			}
		}
	}
	
	
	public void createScheduleInNudoc(CalendarSchedule schedule){
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				Key key = KeyFactory.create(schedule.getId());
				RequestFactory fac = RequestFactory.of(docName);
				ObjectMapper mapper = new ObjectMapper();
				ObjectNode objParent = mapper.createObjectNode();
				objParent.put("id", schedule.getId());
				objParent.put("calendarId", schedule.getCalendarId());
				objParent.put("title", schedule.getTitle());
				objParent.put("state", schedule.getState());
				objParent.put("weight", schedule.getWeight());
				objParent.put("location", schedule.getLocation());
				objParent.put("category", schedule.getCategory());
				objParent.put("color", schedule.getColor());
				objParent.put("bgColor", schedule.getBgColor());
				objParent.put("dragBgColor", schedule.getDragBgColor());
				objParent.put("borderColor", schedule.getBorderColor());
				objParent.put("isAllDay", schedule.isAllDay());
				objParent.put("isFocused", schedule.isFocused());
				objParent.put("isPending", schedule.isPending());
				objParent.put("isVisible", schedule.isVisible());
				objParent.put("isReadOnly", schedule.isReadOnly());
				objParent.put("isPrivate", schedule.isPrivate());
				
				objParent.putPOJO("start", schedule.getStart());
				objParent.putPOJO("end", schedule.getEnd());
				
				Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90000)));
				boolean result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
				if(!result) {
					LOG.INFO(this, "Failed to upsert nudoc reparocalendar for " +schedule.getId());
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to create nudoc reparocalendar for " +schedule.getId()+ ">>>"+e.getMessage());
		}
		
	}
	
	
	public void deleteSchedule(CalendarSchedule schedule){
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				DeleteRequest delReq = fac.startDelete();
		        Key key = KeyFactory.create(schedule.getId());
		        delReq.addForDelete(key);
		        DeleteResponse res = delReq.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
		        if (!res.getErrors().isEmpty()) {
                            throw new IllegalStateException("Failed to delete nudoc reparocalendar for " + schedule.getId()
                            + ">>>" + res.getErrors());
		        }
			}catch(Throwable e) {
				LOG.ERROR(this, e,"failure to delete nudoc calendar>>>"+e.getMessage());
				throw new RuntimeException(e);
			}
		}
		if(MongoDataDaoManager.instance().isEnabled()) {
			if(null != schedule){
				try {
					Query<CalendarSchedule> query = m_ds.createQuery(CalendarSchedule.class).field("id").equal(schedule.getId());
					m_ds.findAndDelete(query);
					LOG.INFO(this, String.format("deleted schedule successfully"));
				} catch (Exception e) {
					LOG.ERROR(this, e,"failure to delete schedule");
					throw new RuntimeException(e);
				}
			}
		}
	}
	
	public void updateSchedule(CalendarSchedule schedule, JSONObject changes){
		String id = schedule.getId();
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				if(changes!=null && changes.keySet().size()>0){
					RequestFactory fac = RequestFactory.of(docName);
					Key key = KeyFactory.create(id);
					Document doc = null;
					for (int attempt = 1; attempt <= 3 && doc == null; attempt++) {
						try {
							GetRequest req = fac.startGet(key)
									.setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name());
							doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
						} catch (Exception e) {
							if (!StringUtils.containsIgnoreCase(e.getMessage(), "DOCUMENT_NOT_FOUND")) {
								throw e;
							}
							if (attempt < 3) {
								try {
									Thread.sleep(50);
								} catch (InterruptedException interrupted) {
									Thread.currentThread().interrupt();
									throw new RuntimeException(interrupted);
								}
							}
						}
					}
					if (doc == null) {
						Filter idFilter = FilterFactory.createFilter("id", Condition.EQUAL, id);
						QueryRequest query = fac.startQueryOnRoot()
								.setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name())
								.match(idFilter).batchSize(1)
								.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));
						QueryResponse response = query.execute();
						if (response.getDocuments().isEmpty()) {
							throw new IllegalStateException("Calendar document not found for update: " + id);
						} else {
							KeyWithDocument existing = response.getDocuments().get(0);
							key = existing.getKey();
							doc = existing.getDocument();
							LOG.WARN(this, "Calendar point lookup missed for " + id
									+ "; queried key=" + key.getLastIdString());
						}
					}
					for(Object name : changes.keySet()) {
						try {

							if(StringUtils.equalsIgnoreCase((String)name, "start") || StringUtils.equalsIgnoreCase((String)name, "end")) {
								Date value = (Date)CalendarSchedule.sdf.parse(changes.getJSONObject((String)name).getString("_date"));
								doc.getContent().putPOJO((String)name, value);
							}else if(StringUtils.equalsIgnoreCase((String)name, "isAllDay")) {
								// Handle boolean fields - convert string to boolean if needed
								Object value = changes.get(name);
								boolean boolValue = false;
								if(value instanceof Boolean) {
									boolValue = (Boolean)value;
								} else if(value instanceof String) {
									boolValue = "true".equalsIgnoreCase((String)value);
								}
								doc.getContent().put((String)name, boolValue);
							}else {
								String value = String.valueOf(changes.get(name));
								doc.getContent().put((String)name, value);
							}
						}catch(Exception e) {
							throw new IllegalArgumentException("Invalid calendar field " + name + " for " + id, e);
						}
					}
					
					InsertRequest request = fac.startInsert().addForUpsert(key, doc);
					InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
					boolean bAllSuccess = response.allSuccess();
					if(!bAllSuccess) {
						throw new IllegalStateException("Failed to update nudoc reparo calendar " + id
								+ ">>>" + response.getErrors());
					}
				}
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, e, "Failed to update nudoc reparo calendar for " + id);
			throw new RuntimeException(e);
		}
		
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			if(changes!=null && changes.keySet().size()>0){
				try {
					UpdateOperations<CalendarSchedule> ops = null;
					Query<CalendarSchedule> query = m_ds.createQuery(CalendarSchedule.class).field("id").equal(id);
	
					ops = m_ds.createUpdateOperations(CalendarSchedule.class);
					for(Object key : changes.keySet()) {
						try {
							if(StringUtils.equalsIgnoreCase((String)key, "start") || StringUtils.equalsIgnoreCase((String)key, "end")) {
								ops.set((String)key, (Date)CalendarSchedule.sdf.parse(changes.getJSONObject((String)key).getString("_date")));
							}else if(StringUtils.equalsIgnoreCase((String)key, "isAllDay")) {
								// Handle boolean fields - convert string to boolean if needed
								Object value = changes.get(key);
								boolean boolValue = false;
								if(value instanceof Boolean) {
									boolValue = (Boolean)value;
								} else if(value instanceof String) {
									boolValue = "true".equalsIgnoreCase((String)value);
								}
								ops.set((String)key, boolValue);
							}else {
								ops.set((String)key, changes.get(key));
							}
						}catch(Exception e) {
							throw new IllegalArgumentException("Invalid calendar field " + key + " for " + id, e);
						}
					}
					
					m_ds.findAndModify(query, ops);
					LOG.INFO(this, String.format("update schedule successfully for "+id));
				} catch (Exception e) {
					LOG.ERROR(this, e,"failure to update schedule for "+id);
					throw new RuntimeException(e);
				}
			}	
		}
	}
	
	public List<CalendarSchedule> getAllSchedulers() {
		List<CalendarSchedule> result = null;
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<CalendarSchedule>();
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).orderAscending("id").batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode schedule = kwd.getDocument().getContent();
				            CalendarSchedule rSchedule = new CalendarSchedule();
				            
				            rSchedule.setId(schedule.get("id").asText());
				            rSchedule.setCalendarId(schedule.get("calendarId").asText());
				            rSchedule.setTitle(schedule.get("title").asText());
				            rSchedule.setState(schedule.get("state").asText());
				            rSchedule.setWeight(schedule.get("weight").asText());
				            rSchedule.setLocation(schedule.get("location").asText());
				            rSchedule.setCategory(schedule.get("category").asText());
				            rSchedule.setColor(schedule.get("color").asText());
				            rSchedule.setBgColor(schedule.get("bgColor").asText());
				            rSchedule.setDragBgColor(schedule.get("dragBgColor").asText());
				            rSchedule.setBorderColor(schedule.get("borderColor").asText());
				            
				            rSchedule.setAllDay(schedule.get("isAllDay").asBoolean());
				            rSchedule.setFocused(schedule.get("isFocused").asBoolean());
				            rSchedule.setPending(schedule.get("isPending").asBoolean());
				            rSchedule.setVisible(schedule.get("isVisible").asBoolean());
				            rSchedule.setReadOnly(schedule.get("isReadOnly").asBoolean());
				            rSchedule.setPrivate(schedule.get("isPrivate").asBoolean());
	
				            Date start = mapper.convertValue(schedule.get("start"), Date.class);
				            rSchedule.setStart(start);
				            Date end = mapper.convertValue(schedule.get("end"), Date.class);
				            rSchedule.setEnd(end);
				            result.add(rSchedule);
			        	}catch(Exception ignore) {}
			        	
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
				LOG.INFO(this, "readed nudoc reparocalendar with size>>" +result.size());
		        return result;
			}
		}catch(Throwable e) {
			result = null;
			LOG.ERROR(this, "Failed to getAllSchedulers nudoc >>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				Query<CalendarSchedule> query = m_ds.createQuery(CalendarSchedule.class);
				result = query.asList();
				return result;
			}catch(Throwable e) {
				result = null;
				LOG.ERROR(this, "Failed to getAllSchedulers mongo >>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("nudata.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		return result;
	}
	
	public List<CalendarSchedule> getMatchedSchedulesByDate(Date date) {
		List<CalendarSchedule> result = null;
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<CalendarSchedule>();
				
				Filter filter1 = FilterFactory.createFilter("start", Condition.LESS_THAN_OR_EQUAL, date);
				Filter filter2 = FilterFactory.createFilter("end", Condition.GREATER_THAN_OR_EQUAL, date);
				Filter filter = filter1.and(filter2);
						
				QueryRequest req = fac.startQueryOnRoot().match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 500)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode schedule = kwd.getDocument().getContent();
				            CalendarSchedule rSchedule = new CalendarSchedule();
				            
				            rSchedule.setId(schedule.get("id").asText());
				            rSchedule.setCalendarId(schedule.get("calendarId").asText());
				            rSchedule.setTitle(schedule.get("title").asText());
				            rSchedule.setState(schedule.get("state").asText());
				            rSchedule.setWeight(schedule.get("weight").asText());
				            rSchedule.setLocation(schedule.get("location").asText());
				            rSchedule.setCategory(schedule.get("category").asText());
				            rSchedule.setColor(schedule.get("color").asText());
				            rSchedule.setBgColor(schedule.get("bgColor").asText());
				            rSchedule.setDragBgColor(schedule.get("dragBgColor").asText());
				            rSchedule.setBorderColor(schedule.get("borderColor").asText());
				            
				            rSchedule.setAllDay(schedule.get("isAllDay").asBoolean());
				            rSchedule.setFocused(schedule.get("isFocused").asBoolean());
				            rSchedule.setPending(schedule.get("isPending").asBoolean());
				            rSchedule.setVisible(schedule.get("isVisible").asBoolean());
				            rSchedule.setReadOnly(schedule.get("isReadOnly").asBoolean());
				            rSchedule.setPrivate(schedule.get("isPrivate").asBoolean());
	
				            Date start = mapper.convertValue(schedule.get("start"), Date.class);
				            rSchedule.setStart(start);
				            Date end = mapper.convertValue(schedule.get("end"), Date.class);
				            rSchedule.setEnd(end);
				            result.add(rSchedule);
			        	}catch(Exception ignore) {}
			        	
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
		        return result;
			}
		}catch(Throwable e) {
			result = null;
			LOG.ERROR(this, "Failed to getMatchedSchedulesByDate nudoc >>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				Query<CalendarSchedule> query = m_ds.createQuery(CalendarSchedule.class).field("start").lessThanOrEq(date).field("end").greaterThanOrEq(date);
				result = query.asList();
				return result;
			}catch(Throwable e) {
				result = null;
				LOG.ERROR(this, "Failed to getMatchedSchedulesByDate mongo >>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("nudata.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		return result;
		
	}
	
	
	
	
}
