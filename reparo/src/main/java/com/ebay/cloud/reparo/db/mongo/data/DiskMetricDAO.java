package com.ebay.cloud.reparo.db.mongo.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.query.Query;
import org.monstor.client.RequestFactory;
import org.monstor.client.operations.common.Document;
import org.monstor.client.operations.common.DocumentFactory;
import org.monstor.client.operations.common.Key;
import org.monstor.client.operations.common.KeyFactory;
import org.monstor.client.operations.common.KeyWithDocument;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.BasicDBObject;
import com.mongodb.DBCollection;
import com.mongodb.DBCursor;
import com.mongodb.DBObject;


public class DiskMetricDAO {

	private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.diskmetrics", "Reparodiskmetrics");
	
	private  DiskMetricDAO(){
		try {
			m_ds = MongoDataDaoManager.instance().getDs();
		}catch(Exception ignore) {}
	}
	private static class InstanceHolder{
		public static DiskMetricDAO instance = new DiskMetricDAO();
	}
	
	public static DiskMetricDAO instance(){
		return InstanceHolder.instance;
	}
	
	public void createDiskMetricRecord(DiskMetric diskReport){
		createDiskMetricRecords(Arrays.asList(diskReport));
	}
	
	
	public void createDiskMetricRecords(List<DiskMetric> diskMetrics){
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				List<KeyWithDocument> docs = new ArrayList<>();
				for(DiskMetric diskmetric: diskMetrics) {
					Key key = KeyFactory.create(diskmetric.getAssetid());
					GetRequest req = fac.startGet(key);
					Document doc = null;
					try {
						doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
					}catch(Exception ignore) {}
					
					if(doc==null) {
						ObjectMapper mapper = new ObjectMapper();
						ObjectNode objParent = mapper.createObjectNode();
						objParent.put("assetid", diskmetric.getAssetid());
						objParent.put("serverName", diskmetric.getServerName());
						objParent.put("payload", diskmetric.getPayload());
						objParent.putPOJO("createDate", new Date());
						doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 30)));
						KeyWithDocument kdoc = KeyWithDocument.of(key,  doc);
						docs.add(kdoc);
					}else {
						doc.getContent().put("assetid", diskmetric.getAssetid()).put("payload", diskmetric.getPayload()).put("serverName", diskmetric.getServerName()).putPOJO("createDate", new Date());
						KeyWithDocument kdoc = KeyWithDocument.of(key,  doc);
						docs.add(kdoc);
					}
				}
				InsertRequest request = fac.startInsert();
				for(KeyWithDocument kdoc: docs) {
					request.addForUpsert(kdoc);
				}
				InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				boolean bAllSuccess = response.allSuccess();
				if(!bAllSuccess) {
					LOG.ERROR(this, "Failed to createDiskMetricRecords nudoc for " +diskMetrics.toString());
				}
				
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to createDiskMetricRecords for " +diskMetrics.toString()+ ">>>"+e.getMessage());
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			if(null != diskMetrics && !diskMetrics.isEmpty()){
				try {
					m_ds.save(diskMetrics);
					LOG.INFO(this, String.format("created %s diskReports", diskMetrics.size()));
				} catch (Exception e) {
					LOG.ERROR(this, e,"failure to add disk reports");
				}
			}
			findAndDeleteDiskMetricRecords(diskMetrics);
		}
	}
	
	
	public void findAndDeleteDiskMetricRecords(List<DiskMetric> diskMetrics){
		int rotateDays = PaasContext.getIntProperty("heatmap.mongo.diskmetric.rotate.days", 1);
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.DAY_OF_MONTH, -rotateDays);
		List<String> assetids = new ArrayList<>();
		if(null != diskMetrics && !diskMetrics.isEmpty()){
			for(DiskMetric diskMetric : diskMetrics){
				assetids.add(diskMetric.getAssetid());
			}
			try {
				Query<DiskMetric> query = m_ds.createQuery(DiskMetric.class).filter("assetid in", assetids).filter("createDate <=", calendar.getTime());
				m_ds.delete(query);
				LOG.DEBUG(this, String.format("rotated %s disk metrics  ", assetids.size()));
			} catch (Exception e) {
				LOG.ERROR(this, e,"failure to rotate disk metrics");
			}
		}
		
	}
	
	public DiskMetric queryLatestAssetDiskMetric(String assetid){
		DiskMetric result = null;
		try {
			if(MongoDataDaoManager.instance().isEnabled()) {
				Query<DiskMetric> query = m_ds.createQuery(DiskMetric.class);
				query.field("assetid").equalIgnoreCase(assetid);
				query.order("-createDate");
				query.limit(1);
				List<DiskMetric> diskMetrics = query.asList();
				result = (null != diskMetrics ? diskMetrics.get(0):null);
				return result;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to queryLatestAssetDiskMetric mongo for " +assetid+ ">>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				Key key = KeyFactory.create(assetid);
				RequestFactory fac = RequestFactory.of(docName);
				GetRequest req = fac.startGet(key);
				Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
	            ObjectNode diskMetrics = doc.getContent();
	            
	            
	            result = new DiskMetric();
	            ObjectMapper mapper = new ObjectMapper();
	            
	            result.setAssetid(diskMetrics.get("assetid").asText());
	            result.setServerName(diskMetrics.get("serverName").asText());
	            result.setPayload(diskMetrics.get("payload").asText());
	           
	            Date createDate = mapper.convertValue(diskMetrics.get("createDate"), Date.class);
	            result.setCreateDate(createDate);
	            return result;
	            
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to queryLatestAssetDiskMetric nudoc for " +assetid+ ">>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		return result;
		
	}
	
	
	public List<DiskMetric> queryLatestAssetDiskMetrics(){
		List<DiskMetric> result = null;
		try {
			if(MongoDataDaoManager.instance().isEnabled()) {
				DBCursor dbCursor = null;
				DBCollection collection = m_ds.getCollection(DiskMetric.class);
				dbCursor = collection.find();
				Map<String, DiskMetric> diskMetricMap = new HashMap<>();
				while(dbCursor.hasNext()){
					try {
						DBObject dbObject = dbCursor.next();
						String server = dbObject.get("serverName").toString();
						String report = dbObject.get("payload").toString();
						String assetid = dbObject.get("assetid").toString();
						Date createDate = (Date)dbObject.get("createDate");
						DiskMetric diskMetric = new DiskMetric(server, report);
						diskMetric.setCreateDate(createDate);
						diskMetric.setAssetid(assetid);
						if(diskMetricMap.containsKey(assetid)){
							DiskMetric existingDiskMetric = diskMetricMap.get(assetid);
							if(existingDiskMetric.getCreateDate().before(createDate)){
								diskMetricMap.put(assetid, diskMetric);
							}
						}else{
							diskMetricMap.put(assetid, diskMetric);
						}
					} catch (Exception e) {
						LOG.ERROR(this, e,"query disk metrics error");
					}
				}
				return new ArrayList<>(diskMetricMap.values());
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to queryLatestAssetDiskMetrics mongo>>>"+e.getMessage());
			if(!PaasContext.getBooleanProperty("nudata.enable", false)) {
				throw new RuntimeException(e);
			}
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<DiskMetric>();
				QueryRequest req = fac.startQueryOnRoot().batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode diskMetric = kwd.getDocument().getContent();
				            DiskMetric rDiskMetric = new DiskMetric();
				            
				            rDiskMetric.setServerName(diskMetric.get("serverName").asText());
				            rDiskMetric.setPayload(diskMetric.get("payload").asText());
				            rDiskMetric.setAssetid(diskMetric.get("assetid").asText());
				            
				            Date createDate = mapper.convertValue(diskMetric.get("createDate"), Date.class);
				            rDiskMetric.setCreateDate(createDate);
				            result.add(rDiskMetric);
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
			LOG.ERROR(this, "Failed to queryLatestAssetDiskMetrics nudoc>>>"+e.getMessage());
			throw new RuntimeException(e);
		}
		
		return result;
	}
}
