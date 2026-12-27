package com.ebay.cloud.reparo.payload;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;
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
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;
import org.quartz.JobDataMap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.ReparoInstance;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.db.mongo.data.MongoDataDaoManager;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.heatmap.action.EventAction;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class MongoStorageManager implements StorageManager {

	
   private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.sel", "Reparosel");

    public MongoStorageManager(){
    	try {
    		m_ds = MongoDataDaoManager.instance().getDs();
    	}catch(Exception ignore) {}
	}
    
    @Override
	public void appendCache(List<Entity> metrics, String cacheName) {
		// TODO Auto-generated method stub
	}
    
	@Override
	public boolean addAssetPayloadRecord(PayloadRecord payload) {
		// TODO Auto-generated method stub
		return false;
	}
	
	@Override
	public List<Entity> getAllAlertMetricsFromCache(String cacheName, List<String> assetList) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public PayloadRecord getAssetLatestPayload(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public boolean addAssetFaultEvent(EventAlert eventAlert) {
		// TODO Auto-generated method stub
		return false;
	}

	@Override
	public boolean updateAssetFaultEvent(EventAlert eventAlert) {
		// TODO Auto-generated method stub
		return false;
	}

	@Override
	public List<EventAlert> getAssetFaultEvent(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void cache(String assetid, Entity metric, String cacheName) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public List<Entity> getAllFromCache(String cacheName) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public Entity getFromCache(String assetid, String cacheName) {
		
		List<SelMetric> result = null;
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				Key key = KeyFactory.create(assetid);
				RequestFactory fac = RequestFactory.of(docName);
				GetRequest req = fac.startGet(key);
				Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
	            ObjectNode sel = doc.getContent();
	            
	            SelMetric rSel = new SelMetric();
	            ObjectMapper mapper = new ObjectMapper();
	            
	            rSel.setAssetid(sel.get("assetid").asText());
	            rSel.setBmcFMVersion(sel.get("bmcFMVersion").asText());
	            rSel.setSelItems(sel.get("selItems").asText());
	            try {
	            	rSel.set("modificationDate", doc.getModificationDate().getTime()+"");
	            }catch(Exception ignore) {}
	            
	            List<String> tags = new ArrayList<String>();
	            if(StringUtils.isNotBlank(sel.get("tags").asText())) {
	            	tags = Arrays.asList(StringUtils.split(sel.get("tags").asText(), ","));
	            }
	            rSel.setTags(tags);
	            Date latestItemDate = mapper.convertValue(sel.get("latestItemDate"), Date.class);
	            rSel.setLatestItemDate(latestItemDate);
	            return rSel;
	            
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to queryLatestAssetDiskMetric nudoc for " +assetid+ ">>>"+e.getMessage());
			if (StringUtils.containsIgnoreCase(String.valueOf(e.getMessage()), "DOCUMENT_NOT_FOUND")) {
				// Missing SEL document is an expected state for some assets. Treat as no-data.
				return null;
			}
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(MongoDataDaoManager.instance().isEnabled()) {
				Query<SelMetric> query = m_ds.createQuery(SelMetric.class);
				query.field("assetid").equalIgnoreCase(assetid);
				result = query.asList();
				return null!= result && !result.isEmpty()? result.get(0):null;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to getSelFromCache mongo for " +assetid+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		
		
		return null;
	}

	@Override
	public void updateCache(String assetid, Entity metricEntity, String cacheName) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public void cache(List<Entity> metrics, String cacheName,String nodeName,boolean isDis) {
		List<String> assetids = null;
		Map<String, SelMetric> selMap = new HashMap<>();
		for(Entity entity : metrics){
			if(entity instanceof SelMetric){
				if(null == assetids){
					assetids = new ArrayList<>(metrics.size());
				}
				SelMetric selMetric = (SelMetric)entity;
				String assetid = selMetric.getAssetid();
				assetids.add(assetid);
				selMap.put(assetid,selMetric);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				List<KeyWithDocument> docs = new ArrayList<>();
				for(String id : assetids) {
					SelMetric newSelMetric = selMap.get(id);
		            if(newSelMetric!=null) {
		            	Key key = KeyFactory.create(newSelMetric.getAssetid());
		            	ObjectMapper mapper = new ObjectMapper();
						ObjectNode objParent = mapper.createObjectNode();
						objParent.put("assetid", newSelMetric.getAssetid());
						objParent.put("bmcFMVersion", newSelMetric.getBmcFMVersion());
						objParent.put("selItems", newSelMetric.getSelItems());
						objParent.put("tags", StringUtils.join(newSelMetric.getTags(), ","));
						objParent.putPOJO("latestItemDate", newSelMetric.getLatestItemDate());
						Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90000)));
						KeyWithDocument kdoc = KeyWithDocument.of(key,  doc);
						docs.add(kdoc);
		            }
				}
				InsertRequest request = fac.startInsert().addForUpsert(docs);
				InsertResponse resp = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = resp.allSuccess();
				if(bAllSuccess) {
					LOG.INFO(this, "updated mongo sel entries success "+docs.size());
				}else {
					LOG.ERROR(this, "updated mongo sel entries fail "+docs.size());
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to sel cache for " +metrics.size()+ ">>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			Query<SelMetric> query  = m_ds.createQuery(SelMetric.class).filter("assetid in", assetids);
			if(query.asList().isEmpty()){
				m_ds.save(selMap.values());
				LOG.INFO(this, "insert "+selMap.size()+" new sel entries");
				return;
			}
			Iterator<SelMetric> iterator = query.iterator();
			List<SelMetric> updateSelMetric = new ArrayList<>();
			while(iterator.hasNext()){
				SelMetric sMetricinDB = iterator.next();
				String assetid = sMetricinDB.getAssetid();
				SelMetric newSelMetric = selMap.get(assetid);
				boolean needUpdate = sMetricinDB.merge(newSelMetric);
				if(needUpdate){
					updateSelMetric.add(sMetricinDB);
				}
			}
			if(updateSelMetric.isEmpty()) return;
			m_ds.save(updateSelMetric);
			LOG.INFO(this, "updated "+updateSelMetric.size() + " sel entries");
		}
		
	}

	/**
	 * 
	 * @param types
	 * @return
	 */
	public List<Entity> searchSELByErrorTypes(String types){
		List<Entity> result = null;
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<Entity>();
				Filter filter = FilterFactory.createFilter("tags", Condition.EQUAL, types);
				QueryRequest req = fac.startQueryOnRoot().match(filter).setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 300000));
				QueryResponse response = null; //req.execute();
				//LOG.INFO(this, "searchSELByErrorTypes>>>start>>>"+(filter!=null?(">>>"+filter.toString()):""));
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	response = future.get(300, TimeUnit.SECONDS); 
	        	
	        	//LOG.INFO(this, "searchSELByErrorTypes>>>get result>>>"+(filter!=null?(">>>"+filter.toString()):""));
//	        	if(response!=null && response.getDocuments()!=null) {
//	        		LOG.INFO(this, "searchSELByErrorTypes>>>get result>>>"+response.getDocuments().size()+">>>"+(filter!=null?(">>>"+filter.toString()):""));
//	        	}else {
//	        		LOG.INFO(this, "searchSELByErrorTypes>>>get result>>>null>>>"+response.getDocuments().size()+(filter!=null?(">>>"+filter.toString()):""));
//	        	}
	        	
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode sel = kwd.getDocument().getContent();
				            SelMetric metric = new SelMetric();
				            metric.setAssetid(sel.get("assetid").asText());
				            metric.setBmcFMVersion(sel.get("bmcFMVersion").asText());
				            metric.setSelItems(sel.get("selItems").asText());
				            List<String> tags = new ArrayList<String>();
				            if(StringUtils.isNotBlank(sel.get("tags").asText())) {
				            	tags = Arrays.asList(StringUtils.split(sel.get("tags").asText(), ","));
				            }
				            metric.setTags(tags);
				            Date latestItemDate = mapper.convertValue(sel.get("latestItemDate"), Date.class);
				            metric.setLatestItemDate(latestItemDate);
			
				            result.add(metric);
			        	}catch(Exception e){
			        		LOG.ERROR(this, "searchSELByErrorTypes>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			        	}
			        }
			        //LOG.INFO(this, "searchSELByErrorTypes>>>result added>>>"+result.size()+">>>"+(filter!=null?(">>>"+filter.toString()):""));
			        if(response.hasMore()) {
			        	//LOG.INFO(this, "searchSELByErrorTypes>>>has more result>>>"+(filter!=null?(">>>"+filter.toString()):""));
			        	try {
				        	final QueryResponse response2 = response;
				        	executor = Executors.newCachedThreadPool();
				        	task = new Callable<QueryResponse>() {
				        	   public QueryResponse call() throws Exception{
				        	      return response2.execute();
				        	   }
				        	};
				        	future = executor.submit(task);
				        	response = future.get(300, TimeUnit.SECONDS);
//				        	LOG.INFO(this, "searchSELByErrorTypes>>>get more result>>>"+(filter!=null?(">>>"+filter.toString()):""));
//				        	if(response!=null && response.getDocuments()!=null) {
//				        		LOG.INFO(this, "searchSELByErrorTypes>>>get result>>>"+response.getDocuments().size()+">>>"+(filter!=null?(">>>"+filter.toString()):""));
//				        	}else {
//				        		LOG.INFO(this, "searchSELByErrorTypes>>>get result>>>null>>>"+response.getDocuments().size()+(filter!=null?(">>>"+filter.toString()):""));
//				        	}
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "searchSELByErrorTypes more>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        	//response = response.execute();
			        }else {
			        	break;
			        }
				}
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to do nudoc searchSELByErrorTypes for " +types+ ">>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		
		try {
			if(MongoDataDaoManager.instance().isEnabled()) {
				
				Pattern regexp = Pattern.compile(types);
				// use this regular expression to create a query
				Query<SelMetric> query  = m_ds.createQuery(SelMetric.class).filter("tags", regexp);
				Iterator<SelMetric> iterator = query.iterator();
				result = new ArrayList<>();
				while(iterator.hasNext()){
					SelMetric sMetricinDB = iterator.next();
					result.add(sMetricinDB);
				}
				LOG.INFO(this, "sel search by " + types + " result count "+ result.size());
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to do mongo searchSELByErrorTypes for " +types+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		
		
		return result;
	}
	
	public List<Entity> searchSELByKeyword(String keywords){
		List<Entity> result = null;
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<Entity>();
				Filter filter = FilterFactory.createFilter("selItems", Condition.PATTERN_MATCH, "^.*"+keywords);
				QueryRequest req = fac.startQueryOnRoot().match(filter).setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 600000));
				QueryResponse response = null; //req.execute();
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	response = future.get(600, TimeUnit.SECONDS); 
	        	
	        	
				ObjectMapper mapper = new ObjectMapper();
				//int count = 0;
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode sel = kwd.getDocument().getContent();
				            SelMetric metric = new SelMetric();
				            metric.setAssetid(sel.get("assetid").asText());
				            metric.setBmcFMVersion(sel.get("bmcFMVersion").asText());
				            metric.setSelItems(sel.get("selItems").asText());
				            List<String> tags = new ArrayList<String>();
				            if(StringUtils.isNotBlank(sel.get("tags").asText())) {
				            	tags = Arrays.asList(StringUtils.split(sel.get("tags").asText(), ","));
				            }
				            metric.setTags(tags);
				            Date latestItemDate = mapper.convertValue(sel.get("latestItemDate"), Date.class);
				            metric.setLatestItemDate(latestItemDate);
			
				            result.add(metric);
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
//			        	count++;
//			        	if(count>9) {
//			        		break;
//			        	}
			        	try {
				        	final QueryResponse response2 = response;
				        	executor = Executors.newCachedThreadPool();
				        	task = new Callable<QueryResponse>() {
				        	   public QueryResponse call() throws Exception{
				        	      return response2.execute();
				        	   }
				        	};
				        	future = executor.submit(task);
				        	response = future.get(600, TimeUnit.SECONDS); 
			        	}catch(Exception e) {
			    			LOG.ERROR(this, "Failed to fetch query result nudoc>>>"+e.getMessage()+(filter!=null?(">>>"+filter.toString()):""));
			    			break;
			        	}
			        	//response = response.execute();
			        }else {
			        	break;
			        }
				}
				
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to do nudoc searchSELByOtherTypes for " +keywords+ ">>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		
		try {
			if(MongoDataDaoManager.instance().isEnabled()) {
				Pattern regexp = Pattern.compile(keywords);
				// use this regular expression to create a query
				Query<SelMetric> query  = m_ds.createQuery(SelMetric.class).filter("selItems", regexp);
				Iterator<SelMetric> iterator = query.iterator();
				result = new ArrayList<>();
				while(iterator.hasNext()){
					SelMetric sMetricinDB = iterator.next();
					result.add(sMetricinDB);
				}
				
				LOG.INFO(this, "sel search other type by " + keywords + " result count "+ result.size());
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to do mongo searchSELByOtherTypes for " +keywords+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}
	@Override
	public List<Entity> getListFromCache(List<String> assetid, String cacheName) {
		List<Entity> result = null;
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = null;
				ObjectMapper mapper = new ObjectMapper();
				result = new ArrayList<Entity>();
				for(int i=1;i<=assetid.size();i++) {
					String aid = assetid.get(i-1);
					Filter filter2 = FilterFactory.createFilter("assetid", Condition.EQUAL, aid);
					if(filter==null) {
						filter = filter2;
					}else {
						filter = filter.or(filter2);
					}
					if(i%200==0 || i==assetid.size()) {
						QueryRequest req = fac.startQueryOnRoot().match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 250)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
						QueryResponse response = req.execute();
						while(true) {
					        for (KeyWithDocument kwd: response.getDocuments()) {
					        	try {
					        		ObjectNode sel = kwd.getDocument().getContent();
						            SelMetric metric = new SelMetric();
						            metric.setAssetid(sel.get("assetid").asText());
						            metric.setBmcFMVersion(sel.get("bmcFMVersion").asText());
						            metric.setSelItems(sel.get("selItems").asText());
						            List<String> tags = new ArrayList<String>();
						            if(StringUtils.isNotBlank(sel.get("tags").asText())) {
						            	tags = Arrays.asList(StringUtils.split(sel.get("tags").asText(), ","));
						            }
						            metric.setTags(tags);
						            Date latestItemDate = mapper.convertValue(sel.get("latestItemDate"), Date.class);
						            metric.setLatestItemDate(latestItemDate);
					
						            result.add(metric);
						        }catch(Exception ignore) {}
					        }
					        if(response.hasMore()) {
					        	response = response.execute();
					        }else {
					        	break;
					        }
						}
					}
				}
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to do nudoc getListFromCache for " +assetid.size()+ ">>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(MongoDataDaoManager.instance().isEnabled()) {
				Query<SelMetric> query = m_ds.createQuery(SelMetric.class).filter("assetid in", assetid);
				result = new ArrayList<Entity>(query.asList());
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to do mongo getListFromCache for " +assetid.size()+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		return result;
	}

	

	@Override
	public void deleteFromCache(String assetid, String cacheName) {
		// TODO Auto-generated method stub
		
	}
    @Override
    public boolean updateAssetPayloadRecordLastReport(PayloadRecord payload) {
        // TODO Auto-generated method stub
        return false;
    }



	@Override
	public Map<String, Integer> determineFaultyAlert(List<String> assetids) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public Map<String, Boolean> determineAlert(List<EventAlert> eventAlerts) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public boolean faultyAlertsMigrate(String type) {
		// TODO Auto-generated method stub
		return false;
	}

	@Override
	public List<EventAlert> getAllLatestFaulyEvents() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public List<FaultyAlert> getFaultyEventsWithinTimeRange(String startDate, String endDate) {
		// TODO Auto-generated method stub
		return null;
	}

	

	@Override
	public List<EventAlert> getAssetHistoryEvent(String assetid) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public boolean faultyAlertsMigratePrep(String type) {
		// TODO Auto-generated method stub
		return false;
	}

	

	@Override
	public Map<String, EventAlert> getFaultEvents(List<String> assetid, List<String> alertTypes, List<String> subTypes,
			List<String> failureTypes, String startTime, String endTime, FAULTY_ALERTS_QUERY_TYPE queryType) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void updateOrCreateFaultyAlertsAction(Map<String, String> actionMap, String type, String subType,
			String operation) {
		// TODO Auto-generated method stub
		
	}



	@Override
	public List<EventAction> getFaultyAlertsActions(List<String> targets, List<String> types, List<String> subTypes,
			String startTime, String endTime, Boolean resovled) {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public List<Entity> getAllAlertMetricsFromCache(String cacheName) {
		// TODO Auto-generated method stub
		return null;
	}

	
}
