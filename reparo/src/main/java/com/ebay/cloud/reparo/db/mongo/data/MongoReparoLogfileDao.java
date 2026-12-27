package com.ebay.cloud.reparo.db.mongo.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import org.apache.commons.lang3.StringUtils;
import org.mongodb.morphia.Datastore;
import org.monstor.client.operations.common.Key;
import org.mongodb.morphia.query.Query;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.common.Options;
import org.monstor.client.operations.common.ReadConsistency;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;
import org.quartz.JobDataMap;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;


public class MongoReparoLogfileDao {
    private Datastore ds;
	private String docName = PaasContext.getProperty("reparo.nudoc.logs", "Reparologs");

    private MongoReparoLogfileDao() {
    	try {
    		ds = MongoDataDaoManager.instance().getDs();
    	}catch(Exception ignore) {}
    }

    private static class Instance {
        private static final MongoReparoLogfileDao INSTANCE = new MongoReparoLogfileDao();
    }

    public static MongoReparoLogfileDao getInstance() {
        return Instance.INSTANCE;
    }
    
    public String createEntry(String assetId, String rackId, String type, String error, String detail, boolean success, String key){
        return createEntry(assetId, rackId, type, error, detail, success, new Date(), key);
    }
    
    public String createEntry(String assetId, String rackId, String type, String error, String detail, boolean success, Date date, String keyStr){
    	boolean result = false;
    	try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				if(StringUtils.isBlank(keyStr)) {
					keyStr = assetId+type+new Date().getTime();
				}
				Key key = KeyFactory.create(keyStr);
				RequestFactory fac = RequestFactory.of(docName);
				ObjectMapper mapper = new ObjectMapper();
				ObjectNode objParent = mapper.createObjectNode();
				objParent.put("oid", keyStr);
				objParent.put("assetId", assetId);
				objParent.put("rackId", rackId);
				objParent.put("type", type);
				objParent.put("success", success);
				objParent.put("errorMessage", error);
				objParent.put("detail", detail);
				objParent.putPOJO("createDate", date);
				
				//LOG.INFO(this, "nudoc log create entry for >>>"+assetId+">>>"+type+">>>"+detail);
				
				Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 90)));
				result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
				
//				try {
//					ReparoLogfile newCreated = readLatestLogByAssetIdAndType(assetId, type);
//					if(newCreated!=null) {
//						LOG.INFO(this, "nudoc log new created entry for >>>"+newCreated.getAssetId()+">>>"+newCreated.getType()+">>>"+newCreated.getDetail());
//					}
//				}catch(Exception ignore) {}
				
				if(!result) {
					LOG.INFO(this, "Failed to upsert nudoc reparologs for " +keyStr);
				}else if(!MongoDataDaoManager.instance().isEnabled()) {
					return keyStr;
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to create nudoc reparologs for " +keyStr+ ">>>"+e.getMessage());
		}
    	
        if(MongoDataDaoManager.instance().isEnabled()) {
	        String oid = keyStr;
	        ReparoLogfileBuilder builder = new ReparoLogfileBuilderImpl();
	        ReparoLogfile entry = builder.setOid(oid).setAssetId(assetId).setRackId(rackId).setTestType(type).setErrorMessage(error).setDetail(detail).setSuccess(success).setCreateDate(date).build();
	        LOG.DEBUG(this, "mongodb create entry " + entry.toString());
	        try {
	            ds.save(entry);
	            return oid;
	        } catch (Exception e) {
	            LOG.ERROR(this, e.toString());
	        }
        }
        if(result) {
        	return keyStr;
        }else {
        	return null;
        }
    }
    
    public ReparoLogfile readByOid(String oid){        
        Map<String, Object> fieldsMap = new HashMap<String, Object>();
        fieldsMap.put("oid", oid);
        Iterator<ReparoLogfile> it = findByFields(fieldsMap).iterator();
        if(it == null) {
            return null;
        }
        while(it.hasNext()) {
            ReparoLogfile entry = it.next();
            return entry;
        }
        LOG.DEBUG(this, "readByOid " + oid);
        return null;
    }
    
    public List<ReparoLogfile> readByAssetId(String assetId){        
        List<ReparoLogfile> result = new ArrayList<ReparoLogfile>();
        Map<String, Object> fieldsMap = new HashMap<String, Object>();
        fieldsMap.put("assetId", assetId);
        Iterator<ReparoLogfile> it = findByFields(fieldsMap).iterator();
        if(it == null) {
            return result;
        }
        while(it.hasNext()) {
            ReparoLogfile entry = it.next();
            result.add(entry);
        }
        LOG.DEBUG(this, "readByAssetId asset id " + assetId + " result " + result.size());
        return result;
    }
    
    public List<ReparoLogfile> readFailedTestByAssetId(String assetId){        
        List<ReparoLogfile> result = new ArrayList<ReparoLogfile>();
        Map<String, Object> fieldsMap = new HashMap<String, Object>();
        fieldsMap.put("assetId", assetId);
        fieldsMap.put("success", Boolean.FALSE);
        Iterator<ReparoLogfile> it = findByFields(fieldsMap).iterator();
        if(it == null) {
            return result;
        }
        while(it.hasNext()) {
            ReparoLogfile entry = it.next();
            result.add(entry);
        }
        LOG.DEBUG(this, "readFailedTestByAssetId asset id " + assetId + " result " + result.size());
        return result;
    }
    
    public List<ReparoLogfile> readByAssetIdAndType(String assetId, String type){
        List<ReparoLogfile> result = new ArrayList<ReparoLogfile>();
        Map<String, Object> fieldsMap = new HashMap<String, Object>();
        fieldsMap.put("assetId", assetId);
        fieldsMap.put("testType", type);
        Iterator<ReparoLogfile> it = findByFields(fieldsMap).iterator();
        if(it == null) {
            return result;
        }
        while(it.hasNext()) {
            ReparoLogfile entry = it.next();
            result.add(entry);
        }
        LOG.DEBUG(this, "readByAssetIdAndType asset id " + assetId + " result " + result.size());
        return result;
    }
    
    public ReparoLogfile readLatestLogByAssetId(String assetId){
        ReparoLogfile result = new ReparoLogfile();
        Map<String, Object> fieldsMap = new HashMap<String, Object>();
        fieldsMap.put("assetId", assetId);
        Iterator<ReparoLogfile> it = findByFields(fieldsMap, "-createDate", 1).iterator();
        if(it == null) {
            return result;
        }
        while(it.hasNext()) {
            ReparoLogfile entry = it.next();
            result = entry;
        }
        LOG.DEBUG(this, "readLatestLogByAssetId asset id " + assetId + " result " + result);
        return result;
    }
    
    public ReparoLogfile readLatestLogByAssetIdAndType(String assetId, String type){
        ReparoLogfile result = null;
        
        Map<String, Object> fieldsMap = new HashMap<String, Object>();
        fieldsMap.put("assetId", assetId);
        fieldsMap.put("type", type);
        Iterable<ReparoLogfile> re = findByFields(fieldsMap, "-createDate", 1);
        if(re == null) {
            return result;
        }
        Iterator<ReparoLogfile> it = re.iterator();
        while(it.hasNext()) {
            ReparoLogfile entry = it.next();
            result = entry;
        }
        LOG.DEBUG(this, "readLatestLogByAssetIdAndType asset id " + assetId + " result " + result);
        return result;
    }    
    
    private void buildfindByField(Query<ReparoLogfile> query, Map<String, Object> fieldsMap) {
        if(query == null || fieldsMap == null) {
            return;
        }
        Iterator<Entry<String, Object>> it = fieldsMap.entrySet().iterator();
        while (it.hasNext()) {
            Entry<String, Object> entry = it.next();
            if(entry.getValue() instanceof String) {
                String value = (String) entry.getValue();
                if (entry.getValue() != null && value.contains(",")) {
                    final String[] values = value.split(",");
                    Iterable<String> valuesIt = new Iterable<String>() {
                        @Override
                        public Iterator<String> iterator() {
                            return Arrays.asList(values).iterator();
                        }
                    };
                    query.field(entry.getKey()).in(valuesIt);
                } else {
                    query.field(entry.getKey()).equal(entry.getValue());
                }
            } else {
                query.field(entry.getKey()).equal(entry.getValue());
            }
        }
    }

    private Iterable<ReparoLogfile> findByFields(Map<String, Object> fieldsMap) {
        if (fieldsMap == null || fieldsMap.size() <= 0) {
            return null;
        }
        Iterable<ReparoLogfile> result = null;
        
        
        
        
        
        try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<ReparoLogfile> resultList = new ArrayList<ReparoLogfile>();
				Filter filter = null;
				Iterator<Entry<String, Object>> it = fieldsMap.entrySet().iterator();
				while (it.hasNext()) {
					Entry<String, Object> entry = it.next();
					if (entry.getValue() != null){
						if(entry.getValue() instanceof Boolean) {
							Filter filter1 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, (Boolean)entry.getValue());
							if(filter==null){
								filter = filter1;
							}else {
								filter = filter.and(filter1);
							}
						}else {
							Filter filter1 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, (String)entry.getValue());
							if(filter==null){
								filter = filter1;
							}else {
								filter = filter.and(filter1);
							}
						}
					}
				}
				
				QueryRequest req = null;
				if(filter!=null) {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				}else {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				}
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode log = kwd.getDocument().getContent();
				            ReparoLogfile logFile = new ReparoLogfile();
				            logFile.setOid(log.get("oid").asText());
				            logFile.setAssetId(log.get("assetId").asText());
				            logFile.setRackId(log.get("rackId").asText());
				            logFile.setType(log.get("type").asText());
				            logFile.setAssetId(log.get("assetId").asText());
				            logFile.setSuccess(log.get("success").asBoolean());
				            logFile.setErrorMessage(log.get("errorMessage").asText());
				            logFile.setDetail(log.get("detail").asText());
				            Date createDate = mapper.convertValue(log.get("createDate"), Date.class);
				            logFile.setCreateDate(createDate);
				            resultList.add(logFile);
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
				result = resultList;
				return result;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findByFields for nudoc reparologs>>>"+e.getMessage());
		}
        
        if(MongoDataDaoManager.instance().isEnabled()) {
        	try {
        		Query<ReparoLogfile> query = ds.find(ReparoLogfile.class);
		        buildfindByField(query, fieldsMap);
		        LOG.DEBUG(this, "mongoDB findByFields query: " + query.toString());
		        result = query.fetch();
		        return result;
        	} catch (Exception e) {
                LOG.ERROR(this, e, "mongoDB findByFields query failed for reparolog");
            }
        }
        
        return result;
    }
    
    
    private Iterable<ReparoLogfile> findByFields(Map<String, Object> fieldsMap, String orderBy, int limit) {
        if (fieldsMap == null || fieldsMap.size() <= 0) {
            return null;
        }
        
        Iterable<ReparoLogfile> result = null;
        
        
        
        try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<ReparoLogfile> resultList = new ArrayList<ReparoLogfile>();
				Filter filter = null;
				Iterator<Entry<String, Object>> it = fieldsMap.entrySet().iterator();
				while (it.hasNext()) {
					Entry<String, Object> entry = it.next();
					if (entry.getValue() != null){
						if(entry.getValue() instanceof Boolean) {
							Filter filter1 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, (Boolean)entry.getValue());
							if(filter==null){
								filter = filter1;
							}else {
								filter = filter.and(filter1);
							}
						}else {
							Filter filter1 = FilterFactory.createFilter(entry.getKey(), Condition.EQUAL, (String)entry.getValue());
							if(filter==null){
								filter = filter1;
							}else {
								filter = filter.and(filter1);
							}
						}
					}
				}
				if(StringUtils.startsWith(orderBy, "-")) {
					orderBy = orderBy.substring(1);
				}
				
				QueryRequest req = null;
				if(filter!=null) {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).orderDescending(orderBy).batchSize(limit).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				}else {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).orderDescending(orderBy).batchSize(limit).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				}
				req.setOption(Options.INDEX_HINT, "lsi_assetId_type_createDate");
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				
				for (KeyWithDocument kwd: response.getDocuments()) {
		        	try {
			            ObjectNode log = kwd.getDocument().getContent();
			            ReparoLogfile logFile = new ReparoLogfile();
			            logFile.setOid(log.get("oid").asText());
			            logFile.setAssetId(log.get("assetId").asText());
			            logFile.setRackId(log.get("rackId").asText());
			            logFile.setType(log.get("type").asText());
			            logFile.setAssetId(log.get("assetId").asText());
			            logFile.setSuccess(log.get("success").asBoolean());
			            logFile.setErrorMessage(log.get("errorMessage").asText());
			            logFile.setDetail(log.get("detail").asText());
			            Date createDate = mapper.convertValue(log.get("createDate"), Date.class);
			            logFile.setCreateDate(createDate);
			            resultList.add(logFile);
		        	}catch(Exception ignore) {}
		        }
				
				result = resultList;
				return result;
			}
			
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to findByFields for nudoc reparologs>>>"+e.getMessage());
		}
        
        if(MongoDataDaoManager.instance().isEnabled()) {
        	try {
		        Query<ReparoLogfile> query = ds.find(ReparoLogfile.class);
		        buildfindByField(query, fieldsMap);
		        query.order(orderBy);
		        query.limit(limit);
		        LOG.DEBUG(this, "mongoDB findByFields query: " + query.toString());
	            result = query.fetch();
	            return result;
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "mongoDB findByFields with limit query failed for reparolog");
	        }
        }
        
        
        return result;
    }
    
    
}
