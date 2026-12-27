package com.ebay.cloud.reparo.db.mongo.data;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.get.GetRequest;
import org.monstor.client.operations.mutate.InsertRequest;
import org.monstor.client.operations.mutate.InsertResponse;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.ReparoInstance;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.BasicDBObject;
import com.mongodb.DBCollection;
import com.mongodb.DBCursor;
import com.mongodb.DBObject;


public class SkuPerformanceBaselineDAO {

	private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.skuperf", "Reparoskuperf");

	private  SkuPerformanceBaselineDAO(){
		try {
			m_ds = MongoDataDaoManager.instance().getDs();
		}catch(Exception ignore) {}
	}
	private static class InstanceHolder{
		public static SkuPerformanceBaselineDAO instance = new SkuPerformanceBaselineDAO();
	}
	
	public static SkuPerformanceBaselineDAO instance(){
		return InstanceHolder.instance;
	}
		
	
	public boolean updateLinpackScore(String sku, float score){		
		if(score<0){
			LOG.WARN(this, "input score is less than 0");
            return false;
		}
		if(StringUtils.isBlank(sku)){
			LOG.WARN(this, "input sku is not valid");
            return false;
		}else {
			sku = sku.toUpperCase();
		}
		boolean bAllSuccess = false;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				Key key = KeyFactory.create(sku);
				RequestFactory fac = RequestFactory.of(docName);
				GetRequest req = fac.startGet(key);
				Document doc = null;
				try {
					doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
				}catch(Exception ignore) {}
	            
				if(doc==null) {
					ObjectMapper mapper = new ObjectMapper();
					ObjectNode objParent = mapper.createObjectNode();
					objParent.put("sku", sku);
					objParent.put("linpackScore", score);
					objParent.putPOJO("updateDate", new Date());
					doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 9000000)));
					boolean r = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
					if(!r) {
						LOG.INFO(this, "Failed to updateLinpackScore nudoc for " +sku);
					}else {
						bAllSuccess = true;
						if(!MongoDataDaoManager.instance().isEnabled()) {
							return true;
						}
					}
				}else {
					doc.getContent().put("linpackScore", score).putPOJO("updateDate", new Date());
					InsertRequest request = fac.startInsert().addForUpsert(key, doc);
					InsertResponse response = request.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
					bAllSuccess = response.allSuccess();
					if(!bAllSuccess) {
						LOG.INFO(this, "Failed to updateLinpackScore nudoc for " +sku);
					}else {
						if(!MongoDataDaoManager.instance().isEnabled()) {
							return true;
						}
					}
				}

			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to updateLinpackScore nudoc for " +sku+ ">>>"+e.getMessage());
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				SkuPerformanceBaseline  r = null;
				Query<SkuPerformanceBaseline> query = m_ds.createQuery(SkuPerformanceBaseline.class);
				query.field("sku").equalIgnoreCase(sku);
				List<SkuPerformanceBaseline> result = query.asList();
				if(result!=null && result.size()>0){		
					r = result.get(0);
				}else{
					r = new SkuPerformanceBaseline();
					r.setSku(sku.toUpperCase());
				}
				r.setLinpackScore(score);
				r.setUpdateDate(new Date());
				List<SkuPerformanceBaseline> list = new ArrayList<SkuPerformanceBaseline>();
				list.add(r);
				m_ds.save(list);				
				LOG.INFO(this, String.format("updated linpack score to %s for %s", score, sku));
				//return true;
			} catch (Exception e) {
				LOG.ERROR(this, e,"failure to update linpack score for "+sku);
			}
		}
	
		return bAllSuccess;
	}
	
	
	public float findLinpackScore(String sku){
		if(StringUtils.isBlank(sku)){			
            return -1;
		}else {
			sku = sku.toUpperCase();
		}
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				Key key = KeyFactory.create(sku);
				RequestFactory fac = RequestFactory.of(docName);
				GetRequest req = fac.startGet(key);
				Document doc = req.setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute();
	            ObjectNode skuperf = doc.getContent();
	            LOG.INFO(this, "readed nudoc findLinpackScore for>>" +sku +">>"+skuperf.get("linpackScore").asDouble());
	            return (float)skuperf.get("linpackScore").asDouble();
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to SkuPerformanceBaseline nudoc for " +sku+ ">>>"+e.getMessage());
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				Query<SkuPerformanceBaseline> query = m_ds.createQuery(SkuPerformanceBaseline.class);
				query.field("sku").equalIgnoreCase(sku);
				List<SkuPerformanceBaseline> result = query.asList();
				if(result!=null && result.size()>0){
					return result.get(0).getLinpackScore();
				}			
			} catch (Exception e) {
				LOG.ERROR(this, e,"failure to get SkuPerformanceBaseline for "+sku);
			}
		}
		return -1;
		
	}
	
	public Map<String, Float> findAllLinpackScores(){
		HashMap<String, Float> results = null;
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				results = new HashMap<String, Float>();
				QueryRequest req = fac.startQueryOnRoot().batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode skuperf = kwd.getDocument().getContent();
				            String sku = skuperf.get("sku").asText();
				            if(StringUtils.isNotBlank(sku)) {
					            float score = (float)skuperf.get("linpackScore").asDouble();
								results.put(sku, score);
							}
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
		        return results;
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to getClusterInstancesFromRemote nudoc >>>"+e.getMessage());
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				Query<SkuPerformanceBaseline> query = m_ds.createQuery(SkuPerformanceBaseline.class);
				query.field("sku").exists();
				List<SkuPerformanceBaseline> result = query.asList();
				if(result!=null && result.size()>0){
					results = new HashMap<String, Float>();
					for(SkuPerformanceBaseline score: result) {
						String sku = score.getSku();
						Float s = score.getLinpackScore();
						if(StringUtils.isNotBlank(sku)) {
							results.put(sku, s);
						}
					}
					return results;
				}			
			} catch (Exception e) {
				LOG.ERROR(this, e,"failure to get findAllLinpackScores");
			}
		}
		return results;
		
	}
	
	
}
