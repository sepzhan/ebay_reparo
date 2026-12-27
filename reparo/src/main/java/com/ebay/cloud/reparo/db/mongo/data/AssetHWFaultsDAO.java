package com.ebay.cloud.reparo.db.mongo.data;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.bson.types.ObjectId;
import org.mongodb.morphia.Datastore;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;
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
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;


public class AssetHWFaultsDAO {

	private Datastore m_ds = null;
	private String docName = PaasContext.getProperty("reparo.nudoc.assethwfault", "Reparoassethwfault");

	private  AssetHWFaultsDAO(){
		try {
			m_ds = MongoDataDaoManager.instance().getDs();
		}catch(Exception ignore) {}
	}
	private static class InstanceHolder{
		public static AssetHWFaultsDAO instance = new AssetHWFaultsDAO();
	}
	
	public static AssetHWFaultsDAO instance(){
		return InstanceHolder.instance;
	}
	
	
	
	
	public List<AssetHWFaults> getHWFaultListByIDs(List<String> assetid) {
		List<AssetHWFaults> result = null;
		
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				result = new ArrayList<AssetHWFaults>();
				
				Filter filter = null;
				for(String id: assetid) {
					Filter filter2 = FilterFactory.createFilter("assetid", Condition.EQUAL, id);
					if(filter==null) {
						filter = filter2;
					}else {
						filter = filter.or(filter2);
					}
				}
				QueryRequest req = null;
				if(filter!=null) {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				}else {
					req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 100)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 60000));
				}
				
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	QueryResponse response = future.get(60, TimeUnit.SECONDS); 
	        	
				//QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode schedule = kwd.getDocument().getContent();
				            AssetHWFaults assetHWFaults = new AssetHWFaults();
				            assetHWFaults.setAssetid(schedule.get("assetid").asText());
				            assetHWFaults.setRackid(schedule.get("rackid").asText());
				            assetHWFaults.setSku(schedule.get("sku").asText());
				            assetHWFaults.setFaults(schedule.get("faults").asText());
				            assetHWFaults.setDiskFaultOpen(schedule.get("diskFaultOpen").asBoolean());
				            assetHWFaults.setMemoryFaultOpen(schedule.get("memoryFaultOpen").asBoolean());
				            assetHWFaults.setCpuFaultOpen(schedule.get("cpuFaultOpen").asBoolean());
				            assetHWFaults.setGpuFaultOpen(schedule.get("gpuFaultOpen").asBoolean());
				            assetHWFaults.setPowerFaultOpen(schedule.get("powerFaultOpen").asBoolean());
				            assetHWFaults.setFanFaultOpen(schedule.get("fanFaultOpen").asBoolean());
				            assetHWFaults.setNicFaultOpen(schedule.get("nicFaultOpen").asBoolean());
				            assetHWFaults.setRaidFaultOpen(schedule.get("raidFaultOpen").asBoolean());
				            assetHWFaults.setBmcFaultOpen(schedule.get("bmcFaultOpen").asBoolean());
				            assetHWFaults.setMainboardFaultOpen(schedule.get("mainboardFaultOpen").asBoolean());
				            assetHWFaults.setSkuFaultOpen(schedule.get("skuFaultOpen").asBoolean());
				            assetHWFaults.setOtherFaultOpen(schedule.get("otherFaultOpen").asBoolean());
				            assetHWFaults.setAnyFaultOpen(schedule.get("anyFaultOpen").asBoolean());
				            Date seltimestamp = mapper.convertValue(schedule.get("seltimestamp"), Date.class);
				            assetHWFaults.setSeltimestamp(seltimestamp);
				            Date createTime = mapper.convertValue(schedule.get("createTime"), Date.class);
				            assetHWFaults.setCreateTime(createTime);
				            Date updateTime = mapper.convertValue(schedule.get("updateTime"), Date.class);
				            assetHWFaults.setUpdateTime(updateTime);
				            
				            result.add(assetHWFaults);
			        	}catch(Exception ignore) {}
			        	
			        }
			        if(response.hasMore()) {
			        	
			        	try {
				        	final QueryResponse response2 = response;
				        	executor = Executors.newCachedThreadPool();
				        	task = new Callable<QueryResponse>() {
				        	   public QueryResponse call() throws Exception{
				        	      return response2.execute();
				        	   }
				        	};
				        	future = executor.submit(task);
				        	response = future.get(60, TimeUnit.SECONDS); 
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
			result = null;
			LOG.ERROR(this, "Failed to getHWFaultListByIDs nudoc >>>"+e.getMessage());
			if(!MongoDataDaoManager.instance().isEnabled()) {
				throw new RuntimeException(e);
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				Query<AssetHWFaults> query = m_ds.createQuery(AssetHWFaults.class).filter("assetid in", assetid);
				result = query.asList();
				return result;
			}catch(Throwable e) {
				result = null;
				LOG.ERROR(this, "Failed to getHWFaultListByIDs mongo >>>"+e.getMessage());
				//if(!PaasContext.getBooleanProperty("nudata.enable", true)) {
					throw new RuntimeException(e);
				//}
			}
		}
		return result;
		
	}
	
	public static String getAllActiveFaults(String faults, boolean isHtml, int limit){	
		if(StringUtils.isBlank(faults)){
			return null;
		}
		JsonParser jParser = new JsonParser();
		JsonObject item = null;
		try{
			item = jParser.parse(faults).getAsJsonObject();
		}catch(Exception e){			
			return null;
		}
		
		String result = "";
		for(FaultComponent fc : FaultComponent.values()){
			JsonArray fList = item.getAsJsonArray(fc.name);			
			if(fList!=null && fList.size()>0){							
				for(int j=0; j<fList.size();j++){
					try{
						JsonObject f = fList.get(j).getAsJsonObject();
						if(f.get("isactive").getAsBoolean()){
							String time = f.get("opentime").getAsString();
							String opener = f.get("opener").getAsString();
							String message = f.get("message").getAsString();
							if(StringUtils.isNotBlank(message)){
								result += (fc.name+" | " + message + " | "+time+" | "+opener +(isHtml?"<br/>":"\n"));
							}
							if(limit>0 && j>=(limit-1)) {
								break;
							}
							
						}
					}catch(Exception ignore){}
				}				
			}							
		}
		if(StringUtils.isNotBlank(result)){
			result = result.substring(0,result.length()-1);
		}
		return result;
		
	}
	
	
	public static Map<FaultComponent, ArrayList<JsonObject>> getActiveFaultsByType(String assetId, FaultComponent type){	
		return getActiveFaultsByType(assetId, type, null);
	}

	public static Map<FaultComponent, ArrayList<JsonObject>> getActiveFaultsByType(String assetId, FaultComponent type,
			Date staleBefore){
		if(StringUtils.isBlank(assetId)){
			return null;
		}
		List<String> idList = new ArrayList<String>();
		idList.add(assetId);
		List<AssetHWFaults> hwfList = AssetHWFaultsDAO.instance().getHWFaultListByIDs(idList);		
		HashMap<FaultComponent, ArrayList<JsonObject>> result = new HashMap<FaultComponent, ArrayList<JsonObject>>();
		if(hwfList!=null && hwfList.size()>0){
    		AssetHWFaults hwf = hwfList.get(0);
    		if(hwf!=null){
				boolean updatedRecently = staleBefore == null ||
						(hwf.getUpdateTime() != null && !hwf.getUpdateTime().before(staleBefore));
    			if(hwf.isAnyFaultOpen()){
    				String faults = hwf.getFaults();
    				JsonParser jParser = new JsonParser();
    				JsonObject item = null;
    				try{
    					item = jParser.parse(faults).getAsJsonObject();
    				}catch(Exception e){			
    					return null;
    				} 
    				
    				if(type!=null){
						JsonArray fList = item.getAsJsonArray(type.name);			
						if(fList!=null && fList.size()>0){							
							ArrayList<JsonObject> list = new ArrayList<JsonObject>();
							for(int j=0; j<fList.size();j++){
								try{
									JsonObject f = fList.get(j).getAsJsonObject();
									if(isCurrentActiveFault(f, staleBefore, updatedRecently)){
										list.add(f);
									}
								}catch(Exception ignore){}
							}				
							result.put(type, list);
						}				
    				}else{
    					for(FaultComponent fc : FaultComponent.values()){
    						JsonArray fList = item.getAsJsonArray(fc.name);			
    						if(fList!=null && fList.size()>0){
    							ArrayList<JsonObject> list = new ArrayList<JsonObject>();
    							for(int j=0; j<fList.size();j++){
    								try{
    									JsonObject f = fList.get(j).getAsJsonObject();
										if(isCurrentActiveFault(f, staleBefore, updatedRecently)){
    										list.add(f);
    									}
    								}catch(Exception ignore){}
    							}
    							result.put(fc, list);
    						}							
    					}
    				}
    			}
    		}
    		
    		
    	}		
		return result;
				
	}

	private static boolean isCurrentActiveFault(JsonObject fault, Date staleBefore, boolean updatedRecently) {
		if(!fault.get("isactive").getAsBoolean() || StringUtils.isBlank(fault.get("message").getAsString())) {
			return false;
		}
		if(staleBefore != null && !updatedRecently) {
			try {
				SimpleDateFormat dateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
				Date openTime = dateFormat.parse(fault.get("opentime").getAsString());
				return !openTime.before(staleBefore);
			} catch(Exception ignore) {}
		}
		return true;
	}
	
	public Date getAssetSelTimeBarDate(String assetId){
		Date timeBar=null;
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("assetid", Condition.EQUAL, assetId);
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 5)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	QueryResponse response = future.get(30, TimeUnit.SECONDS);
				
				
				//QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode assetHWFaultsList = kwd.getDocument().getContent();
				            
				            Date selTimestamp = null;
				            try {
				            	selTimestamp = mapper.convertValue(assetHWFaultsList.get("seltimestamp"), Date.class);
				            }catch(Exception ignore) {}
				            if(selTimestamp==null) {
				            	selTimestamp = new Date(0);
				            }
				            return selTimestamp;
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to getAssetSelTimeBar nudoc >>>"+e.getMessage());
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try{
				Query<AssetHWFaults> query = m_ds.createQuery(AssetHWFaults.class).field("assetid").equalIgnoreCase(assetId);
				List<AssetHWFaults> assetHWFaultsList = query.asList();
				if(assetHWFaultsList!=null && assetHWFaultsList.size()>0){
					AssetHWFaults af = assetHWFaultsList.get(0);
					Date selTimestamp = af.getSeltimestamp()!=null?af.getSeltimestamp():new Date(0);
					return selTimestamp;
				}
			}catch(Exception ignore){}
		}
		
		return timeBar;
	}
	
	public String getAssetSelTimeBar(String assetId){
		String timeBar=null;
		
		try {
			if(PaasContext.getBooleanProperty("nudata.enable", false)) {
				RequestFactory fac = RequestFactory.of(docName);
				Filter filter = FilterFactory.createFilter("assetid", Condition.EQUAL, assetId);
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 5)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	QueryResponse response = future.get(30, TimeUnit.SECONDS);
				
				
				//QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				while(true) {
			        for (KeyWithDocument kwd: response.getDocuments()) {
			        	try {
				            ObjectNode assetHWFaultsList = kwd.getDocument().getContent();
				            
				            Date selTimestamp = null;
				            try {
				            	selTimestamp = mapper.convertValue(assetHWFaultsList.get("seltimestamp"), Date.class);
				            }catch(Exception ignore) {}
				            if(selTimestamp==null) {
				            	selTimestamp = new Date(0);
				            }
				            return selTimestamp.toString();
			        	}catch(Exception ignore) {}
			        }
			        if(response.hasMore()) {
			        	response = response.execute();
			        }else {
			        	break;
			        }
				}
			}
		}catch(Throwable e) {
			LOG.ERROR(this, "Failed to getAssetSelTimeBar nudoc >>>"+e.getMessage());
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try{
				Query<AssetHWFaults> query = m_ds.createQuery(AssetHWFaults.class).field("assetid").equalIgnoreCase(assetId);
				List<AssetHWFaults> assetHWFaultsList = query.asList();
				if(assetHWFaultsList!=null && assetHWFaultsList.size()>0){
					AssetHWFaults af = assetHWFaultsList.get(0);
					Date selTimestamp = af.getSeltimestamp()!=null?af.getSeltimestamp():new Date(0);
					return selTimestamp.toString();
				}
			}catch(Exception ignore){}
		}
		
		return timeBar;
	}
	
	public boolean updateAssetSelFaults(String assetId, JsonArray selEntities, Date latestRepairedTime, boolean closeOld, String closer, boolean sort){		
		
		if(selEntities==null || selEntities.size()==0){
			return false;
		}
		if(sort) {
			JsonArray temp = new JsonArray();
			for(int i=0;i<selEntities.size();i++){
				JsonObject sel = selEntities.get(i).getAsJsonObject();
				SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
			    Date date = null;
			    try{
			    	date = simpleDateFormat.parse(sel.get("date").getAsString());
			    }catch(Exception e){
			    	date = null;
			    }		    
			    if(date != null){
			    	temp.add(sel);
			    }
			}
			
			
			JsonObject[] objects = new JsonObject[temp.size()];
			for (int i = 0; i < objects.length; i++) {
			    objects[i] = temp.get(i).getAsJsonObject();		    
			}
			
			Arrays.sort(
			    objects,
			    new Comparator<JsonObject>() {
			        @Override
			        public int compare(JsonObject o1, JsonObject o2) {
			        	SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
			        	String timestamp1 = o1.get("date").getAsString();
			        	String timestamp2 = o2.get("date").getAsString();
			        	try{
			        		Date time1 = simpleDateFormat.parse(timestamp1);
			        		Date time2 = simpleDateFormat.parse(timestamp2);
			        		return time1.compareTo(time2);
			        	}catch(Exception ignore){}
			            return timestamp1.compareTo(timestamp2);
			        }
			    });
			
			selEntities = new JsonArray();
			for (JsonObject o : objects) {
				selEntities.add(o);
			}
		}
		Date now = new Date();
		boolean result = false;
		
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<AssetHWFaults> assetHWFaultsList = new ArrayList<AssetHWFaults>();
				Filter filter = FilterFactory.createFilter("assetid", Condition.EQUAL, assetId);
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 5)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	QueryResponse response = future.get(30, TimeUnit.SECONDS); 
				
				//QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				
		        for (KeyWithDocument kwd: response.getDocuments()) {
		        	try {
			            ObjectNode schedule = kwd.getDocument().getContent();
			            AssetHWFaults assetHWFaults = new AssetHWFaults();
			            assetHWFaults.setAssetid(schedule.get("assetid").asText());
			            assetHWFaults.setRackid(schedule.get("rackid").asText());
			            assetHWFaults.setSku(schedule.get("sku").asText());
			            assetHWFaults.setFaults(schedule.get("faults").asText());
			            assetHWFaults.setDiskFaultOpen(schedule.get("diskFaultOpen").asBoolean());
			            assetHWFaults.setMemoryFaultOpen(schedule.get("memoryFaultOpen").asBoolean());
			            assetHWFaults.setCpuFaultOpen(schedule.get("cpuFaultOpen").asBoolean());
			            assetHWFaults.setGpuFaultOpen(schedule.get("gpuFaultOpen").asBoolean());
			            assetHWFaults.setPowerFaultOpen(schedule.get("powerFaultOpen").asBoolean());
			            assetHWFaults.setFanFaultOpen(schedule.get("fanFaultOpen").asBoolean());
			            assetHWFaults.setNicFaultOpen(schedule.get("nicFaultOpen").asBoolean());
			            assetHWFaults.setRaidFaultOpen(schedule.get("raidFaultOpen").asBoolean());
			            assetHWFaults.setBmcFaultOpen(schedule.get("bmcFaultOpen").asBoolean());
			            assetHWFaults.setMainboardFaultOpen(schedule.get("mainboardFaultOpen").asBoolean());
			            assetHWFaults.setSkuFaultOpen(schedule.get("skuFaultOpen").asBoolean());
			            assetHWFaults.setOtherFaultOpen(schedule.get("otherFaultOpen").asBoolean());
			            assetHWFaults.setAnyFaultOpen(schedule.get("anyFaultOpen").asBoolean());
			            Date seltimestamp = mapper.convertValue(schedule.get("seltimestamp"), Date.class);
			            assetHWFaults.setSeltimestamp(seltimestamp);
			            Date createTime = mapper.convertValue(schedule.get("createTime"), Date.class);
			            assetHWFaults.setCreateTime(createTime);
			            Date updateTime = mapper.convertValue(schedule.get("updateTime"), Date.class);
			            assetHWFaults.setUpdateTime(updateTime);
			            
			            assetHWFaultsList.add(assetHWFaults);
		        	}catch(Exception ignore) {}
		        }
		        boolean needupdate = updateSelFaults(assetId, selEntities, assetHWFaultsList, latestRepairedTime, closeOld, closer, now);
				if(needupdate){		
					AssetHWFaults af = assetHWFaultsList.get(0);
					af.setUpdateTime(now);
					
					Key key = KeyFactory.create(assetId);
					
					ObjectNode objParent = mapper.createObjectNode();
					objParent.put("assetid", af.getAssetid());
					objParent.put("rackid", af.getRackid());
					objParent.put("sku", af.getSku());
					objParent.put("faults", af.getFaults());
					objParent.put("diskFaultOpen", af.isDiskFaultOpen());
					objParent.put("memoryFaultOpen", af.isMemoryFaultOpen());
					objParent.put("cpuFaultOpen", af.isCpuFaultOpen());
					objParent.put("gpuFaultOpen", af.isGpuFaultOpen());
					objParent.put("powerFaultOpen", af.isPowerFaultOpen());
					objParent.put("fanFaultOpen", af.isFanFaultOpen());
					objParent.put("nicFaultOpen", af.isNicFaultOpen());
					objParent.put("raidFaultOpen", af.isRaidFaultOpen());
					objParent.put("bmcFaultOpen", af.isBmcFaultOpen());
					objParent.put("mainboardFaultOpen", af.isMainboardFaultOpen());
					objParent.put("skuFaultOpen", af.isSkuFaultOpen());
					objParent.put("otherFaultOpen", af.isOtherFaultOpen());
					objParent.put("anyFaultOpen", af.isAnyFaultOpen());
					
					objParent.putPOJO("seltimestamp", af.getSeltimestamp());
					objParent.putPOJO("createTime", af.getCreateTime());
					objParent.putPOJO("updateTime", af.getUpdateTime());
					
					Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 900000)));
					result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
					if(!result) {
						LOG.ERROR(this, "Failed to upsert hwfault nudoc for " +assetId);
					}
					if(!MongoDataDaoManager.instance().isEnabled()) {
						return result;
					}
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to updateAssetSelFaults nudoc for " +assetId+ ">>>"+e.getMessage());
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			try {
				Query<AssetHWFaults> query = m_ds.createQuery(AssetHWFaults.class).field("assetid").equalIgnoreCase(assetId);
				List<AssetHWFaults> assetHWFaultsList = query.asList();
				boolean needupdate = updateSelFaults(assetId, selEntities, assetHWFaultsList, latestRepairedTime, closeOld, closer, now);
				if(needupdate){		
					AssetHWFaults af = assetHWFaultsList.get(0);
					af.setUpdateTime(now);
					List<AssetHWFaults> updateList = new ArrayList<AssetHWFaults>();
					updateList.add(af);
					m_ds.save(updateList);
					LOG.INFO(this, String.format("created HW faults record for asset %s", af.getAssetid()));	
					//return true;
				}
				
			} catch (Exception e) {
				LOG.ERROR(this, e, "failure to create HW faults records");
				//return false;
			}
		}
		return result;
	}
	
	private boolean updateSelFaults(String assetId, JsonArray selEntities, List<AssetHWFaults> assetHWFaultsList, Date latestRepairedTime, boolean closeOld, String closer, Date now) {
		boolean needupdate = false;
		AssetHWFaults af = null;
		try {
			SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
			String opener = "sel_shark";
			if(assetHWFaultsList!=null && assetHWFaultsList.size()>0){
				af = assetHWFaultsList.get(0);
				
				if(closeOld){
					String faults = af.getFaults();
					if(StringUtils.length(faults)>2000 && StringUtils.equalsIgnoreCase(closer, "AlertMetricsRefreshSharkJob")) {
						faults = "";
						af.setFaults("");
					}
					if(StringUtils.isNotBlank(faults)){
						JsonParser jParser = new JsonParser();
						JsonObject item = null;
						try {
							item = jParser.parse(faults).getAsJsonObject();
						}catch(Exception e) {
							LOG.ERROR(this, "Failed to parser faults for " +assetId+ ">>>"+e.getMessage());
						}
						if(item!=null) {
							for(FaultComponent fc : FaultComponent.values()){
								JsonArray fList = item.getAsJsonArray(fc.name);
								
								if(fList!=null && fList.size()>0){	
									for(int j=0; j<fList.size();j++){
										try{
											JsonObject f = fList.get(j).getAsJsonObject();
											if(f.get("isactive").getAsBoolean() && opener.equalsIgnoreCase(f.get("opener").getAsString())){
												f.addProperty("isactive", false);
												f.addProperty("closer", closer);
												f.addProperty("closetime", simpleDateFormat.format(now));
												needupdate = true;
											}
										}catch(Exception ignore){}
									}
									item.add(fc.name, fList);
								}							
							}
							af.setFaults(item.toString());
						}
					}
				}
				
			}else{
				if(assetHWFaultsList==null) {
					assetHWFaultsList = new ArrayList<AssetHWFaults>();	
				}
				af = new AssetHWFaults();
				af.setAssetid(assetId);
				af.setSku(getSKU(assetId));			
				af.setRackid(getRackId(assetId));
				af.setCreateTime(now);				
				needupdate = true;
				assetHWFaultsList.add(af);
			}
			HashMap<String, Date> preCorrectableEccTimeList = new HashMap<String, Date>();
			List<Date> softOffDateList = new ArrayList<Date>();
			boolean softOffFired = false;
			boolean skipFollowingTimeStampCheck = false;
			for(int i=0;i<selEntities.size();i++){
				JsonObject sel = selEntities.get(i).getAsJsonObject();
				String timestamp = sel.get("date").getAsString();
				String sensor = sel.get("sensor").getAsString();
				String message = sel.get("status").getAsString();
				String fullMessage = (StringUtils.isBlank(timestamp)?"":timestamp+" ")+(StringUtils.isBlank(sensor)?"":sensor+" ")+message;
				String errorMessage = (StringUtils.isBlank(sensor)?"":sensor+" ")+message;
				Date time = simpleDateFormat.parse(timestamp);	
				Date selTimestamp = af.getSeltimestamp()!=null?af.getSeltimestamp():new Date(0);
				LOG.INFO(this, "sel timebar detected for "+assetId+">>>"+selTimestamp);
				Date maxDate = new Date(now.getTime()+ 2*3600000*24); 
				if(selTimestamp.after(maxDate)) {
					selTimestamp = maxDate;
					af.setSeltimestamp(maxDate);
					LOG.INFO(this, "sel timebar changed for "+assetId+">>>"+selTimestamp);
				}
				LOG.INFO(this, "sel entry detected for "+assetId+">>>"+fullMessage);
				if((skipFollowingTimeStampCheck || time.after(selTimestamp)) && StringUtils.isNotBlank(message) && time.before(maxDate)){					
					skipFollowingTimeStampCheck = true;
					needupdate = true;
					af.setSeltimestamp(time);
					if(latestRepairedTime!=null && time.before(latestRepairedTime)){
						continue;
					}
					
					LOG.INFO(this, "sel entry taken for "+assetId+">>>"+fullMessage);
					boolean updated = false;
					String memMessage = "";
					
					 
					if((StringUtils.containsIgnoreCase(message, "Uncorrectable") || StringUtils.containsIgnoreCase(message, "Transition to Critical from less severe") || StringUtils.containsIgnoreCase(message, "Correctable ECC logging limit reached") ) && StringUtils.containsIgnoreCase(fullMessage, "memory")){
						if(StringUtils.contains(memMessage, message)) {
							continue;
						}
						updated = addFault(af, FaultComponent.MEMORY, fullMessage, opener, "1");	
						memMessage+=message;
					}else if(StringUtils.containsIgnoreCase(message, "Correctable") && StringUtils.containsIgnoreCase(fullMessage, "memory")){
						Date preTime = preCorrectableEccTimeList.get(errorMessage);
						if(preTime==null) {
							preCorrectableEccTimeList.put(errorMessage, time);
						}else{
							if(Math.abs(time.getTime()-preTime.getTime())<(3600000*24L) || Math.abs(time.getTime()-System.currentTimeMillis())<(3600000*3L)) {
								if(StringUtils.contains(memMessage, message)) {
									continue;
								}
								updated = addFault(af, FaultComponent.MEMORY, fullMessage, opener, "1");
								memMessage+=message;
							}else {
								preCorrectableEccTimeList.put(errorMessage, time);
							}
						}
											
					}else if(StringUtils.containsIgnoreCase(fullMessage, "soft-off") && !softOffFired){						
						softOffDateList.add(time);								
						if(softOffDateList.size()>10) {
							Date beginTime = softOffDateList.get(softOffDateList.size()-11); 							
							if(Math.abs(time.getTime()-beginTime.getTime())<(3600000*12L)) {
								updated = addFault(af, FaultComponent.OTHER, "soft-off more than 10 times in 12 hours (begin from" +beginTime+ ")", opener, "1");
								softOffFired = true;
							}																																				
						}											
					}else if(StringUtils.containsIgnoreCase(message, "Low") && StringUtils.containsIgnoreCase(fullMessage, "Battery")){
						//updated = addFault(af, FaultComponent.MAINBOARD, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(fullMessage, "Bus Uncorrectable")){
						updated = addFault(af, FaultComponent.MAINBOARD, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(fullMessage, "Critical Interrupt PCIe Error")){
						updated = addFault(af, FaultComponent.MAINBOARD, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(message, "Throttled") && StringUtils.containsIgnoreCase(fullMessage, "Processor")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(message, "Configuration Error") && StringUtils.containsIgnoreCase(fullMessage, "Processor")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(message, "IERR") && StringUtils.containsIgnoreCase(fullMessage, "Processor")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(fullMessage, "CATERR") && StringUtils.containsIgnoreCase(fullMessage, "Processor")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(message, "Non-recoverable") && StringUtils.containsIgnoreCase(fullMessage, "Processor")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(message, "Upper Critical going high") && StringUtils.containsIgnoreCase(fullMessage, "CPU")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(message, "Thermal Sta") && StringUtils.containsIgnoreCase(fullMessage, "Processor")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");					
					}else if(StringUtils.containsIgnoreCase(fullMessage, "Drive Fault")){
						//updated = addFault(af, FaultComponent.DISK, fullMessage, opener, "1");						
					}else if(StringUtils.containsIgnoreCase(fullMessage, "AC Lost")){
						//updated = addFault(af, FaultComponent.POWER, fullMessage, opener, "2");
					}else if(StringUtils.containsIgnoreCase(fullMessage, "Processor") && StringUtils.containsIgnoreCase(fullMessage, "failure")){
						updated = addFault(af, FaultComponent.CPU, fullMessage, opener, "1");
					}else if(StringUtils.containsIgnoreCase(fullMessage, "Transition to Non-recoverable from less severe") && StringUtils.containsIgnoreCase(fullMessage, "Fan Fan 7")){
						updated = addFault(af, FaultComponent.FAN, fullMessage, opener, "1");
					}else {
						try {
							String sql = "select id, keywords as targets, type, user, enabled from reparo_sel_errors where enabled=1";    		
							List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
				        	for (PSUBlackList tr : list){
				        		try{
				        			String type = tr.getType();				        			
				        			String keywords = tr.getTargets();
				        			if(StringUtils.isBlank(keywords)||StringUtils.isBlank(keywords.trim())) {
				        				continue;
				        			}
									boolean match = true;
									for (String keyword : keywords.split("[,]+")) {										
										if(StringUtils.isNotBlank(keyword.trim())) {
											keyword = keyword.trim();
											if(!StringUtils.containsIgnoreCase(fullMessage, keyword)){
												match = false;
												break;
											}										
										}
									}
									if(match) {
										LOG.INFO(this, "sel entry matched for "+assetId+">>>"+fullMessage);
										updated = addFault(af, FaultComponent.valueOf(type.toLowerCase()), fullMessage, opener, "1");
									}
				        		}catch(Exception ignore){}
							}
						}catch(Exception ignore){}
					}
					needupdate = needupdate?needupdate:updated;
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "failure to create HW faults records");
			return false;
		}
		return needupdate;
	}
	
	private String getRackId(final String assetid) {
        EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
        if (result != null && result.getResult() != null) {
            for (Entity s : result.getResult()) {
                if (s.contains(StateConstants.RACKID)) {
                    return s.get(StateConstants.RACKID);
                }
            }
        }
        return StateServer.getInstance().getRack(assetid,SOURCE.CMS);        
    }
	
	public static String getSKU(final String assetid) {
        EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
        if (result != null && result.getResult() != null) {
            for (Entity s : result.getResult()) {
                if (s.contains(StateConstants.SKU)) {
                    return s.get(StateConstants.SKU);
                }
            }
        }
        Entity s = StateServer.getInstance().skuOnAsset(assetid, SOURCE.CMS);
		if(s!=null){
			return s.getName();
		}     
		return null;
    }
	
	
	public boolean addFault(String assetId, FaultComponent component, String message, String opener, String level){
		if(!Validator.isAsset(assetId)){
			return false;
		};
		boolean result = false;
		Date now = new Date();
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<AssetHWFaults> assetHWFaultsList = new ArrayList<AssetHWFaults>();
				Filter filter = FilterFactory.createFilter("assetid", Condition.EQUAL, assetId);
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 5)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	QueryResponse response = future.get(30, TimeUnit.SECONDS); 
				
				//QueryResponse response = req.execute();
				ObjectMapper mapper = new ObjectMapper();
				
		        for (KeyWithDocument kwd: response.getDocuments()) {
		        	try {
			            ObjectNode schedule = kwd.getDocument().getContent();
			            AssetHWFaults assetHWFaults = new AssetHWFaults();
			            assetHWFaults.setAssetid(schedule.get("assetid").asText());
			            assetHWFaults.setRackid(schedule.get("rackid").asText());
			            assetHWFaults.setSku(schedule.get("sku").asText());
			            assetHWFaults.setFaults(schedule.get("faults").asText());
			            assetHWFaults.setDiskFaultOpen(schedule.get("diskFaultOpen").asBoolean());
			            assetHWFaults.setMemoryFaultOpen(schedule.get("memoryFaultOpen").asBoolean());
			            assetHWFaults.setCpuFaultOpen(schedule.get("cpuFaultOpen").asBoolean());
			            assetHWFaults.setGpuFaultOpen(schedule.get("gpuFaultOpen").asBoolean());
			            assetHWFaults.setPowerFaultOpen(schedule.get("powerFaultOpen").asBoolean());
			            assetHWFaults.setFanFaultOpen(schedule.get("fanFaultOpen").asBoolean());
			            assetHWFaults.setNicFaultOpen(schedule.get("nicFaultOpen").asBoolean());
			            assetHWFaults.setRaidFaultOpen(schedule.get("raidFaultOpen").asBoolean());
			            assetHWFaults.setBmcFaultOpen(schedule.get("bmcFaultOpen").asBoolean());
			            assetHWFaults.setMainboardFaultOpen(schedule.get("mainboardFaultOpen").asBoolean());
			            assetHWFaults.setSkuFaultOpen(schedule.get("skuFaultOpen").asBoolean());
			            assetHWFaults.setOtherFaultOpen(schedule.get("otherFaultOpen").asBoolean());
			            assetHWFaults.setAnyFaultOpen(schedule.get("anyFaultOpen").asBoolean());
			            Date seltimestamp = mapper.convertValue(schedule.get("seltimestamp"), Date.class);
			            assetHWFaults.setSeltimestamp(seltimestamp);
			            Date createTime = mapper.convertValue(schedule.get("createTime"), Date.class);
			            assetHWFaults.setCreateTime(createTime);
			            Date updateTime = mapper.convertValue(schedule.get("updateTime"), Date.class);
			            assetHWFaults.setUpdateTime(updateTime);
			            
			            assetHWFaultsList.add(assetHWFaults);
		        	}catch(Exception ignore) {}
		        }
		        boolean needUpdate = addFault(assetHWFaultsList, assetId, component, message, opener, level, now);
				if(needUpdate){		
					AssetHWFaults af = assetHWFaultsList.get(0);
					Key key = KeyFactory.create(assetId);
					ObjectNode objParent = mapper.createObjectNode();
					objParent.put("assetid", af.getAssetid());
					objParent.put("rackid", af.getRackid());
					objParent.put("sku", af.getSku());
					objParent.put("faults", af.getFaults());
					objParent.put("diskFaultOpen", af.isDiskFaultOpen());
					objParent.put("memoryFaultOpen", af.isMemoryFaultOpen());
					objParent.put("cpuFaultOpen", af.isCpuFaultOpen());
					objParent.put("gpuFaultOpen", af.isGpuFaultOpen());
					objParent.put("powerFaultOpen", af.isPowerFaultOpen());
					objParent.put("fanFaultOpen", af.isFanFaultOpen());
					objParent.put("nicFaultOpen", af.isNicFaultOpen());
					objParent.put("raidFaultOpen", af.isRaidFaultOpen());
					objParent.put("bmcFaultOpen", af.isBmcFaultOpen());
					objParent.put("mainboardFaultOpen", af.isMainboardFaultOpen());
					objParent.put("skuFaultOpen", af.isSkuFaultOpen());
					objParent.put("otherFaultOpen", af.isOtherFaultOpen());
					objParent.put("anyFaultOpen", af.isAnyFaultOpen());
					
					objParent.putPOJO("seltimestamp", af.getSeltimestamp());
					objParent.putPOJO("createTime", af.getCreateTime());
					objParent.putPOJO("updateTime", af.getUpdateTime());
					
					Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 900000)));
					result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
					if(!result) {
						LOG.ERROR(this, "Failed to upsert hwfault nudoc for " +assetId);
					}
					if(!MongoDataDaoManager.instance().isEnabled()) {
						return result;
					}
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to updateAssetSelFaults nudoc for " +assetId+ ">>>"+e.getMessage());
				if(!MongoDataDaoManager.instance().isEnabled()) {
					throw new RuntimeException(e);
				}
			}
		}
		
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			Query<AssetHWFaults> query = m_ds.createQuery(AssetHWFaults.class).field("assetid").equalIgnoreCase(assetId);
			List<AssetHWFaults> assetHWFaultsList = query.asList();
			
			boolean needInsert = addFault(assetHWFaultsList, assetId, component, message, opener, level, now);
			if(needInsert){
				m_ds.save(assetHWFaultsList);	
				//return true;							
			}	
		}
		return result;
	}
	 
	private boolean addFault(List<AssetHWFaults> assetHWFaultsList, String assetId, FaultComponent component, String message, String opener, String level, Date now) {
		AssetHWFaults af = null;
		boolean needInsert = true;
		if(assetHWFaultsList!=null && assetHWFaultsList.size()>0){
			af = assetHWFaultsList.get(0);			
		}else{
			if(assetHWFaultsList==null) {
				assetHWFaultsList = new ArrayList<AssetHWFaults>();	
			}
			af = new AssetHWFaults();
			af.setAssetid(assetId);
			af.setSku(getSKU(assetId));			
			af.setRackid(getRackId(assetId));
			af.setCreateTime(now);							
			assetHWFaultsList.add(af);
		}
		
		String faults = (StringUtils.isNotBlank(af.getFaults())&&!StringUtils.equalsIgnoreCase(af.getFaults(), "null"))?af.getFaults():"{\""+component.name+"\":[]}";
		JsonParser jParser = new JsonParser();
		JsonObject item = jParser.parse(faults).getAsJsonObject();
		JsonArray fList = item.getAsJsonArray(component.name)!=null?item.getAsJsonArray(component.name):new JsonArray();
		
		for(int j=0; j<fList.size();j++){
			JsonObject f = fList.get(j).getAsJsonObject();
			if(f.get("isactive").getAsBoolean()){
				if((message).equalsIgnoreCase(f.get("message").getAsString())){
					needInsert = false;
					break;
				}
			}
		}
		if(needInsert) {
			JsonObject fJson = new JsonObject();
			SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
			String opentime = simpleDateFormat.format(now);
			if(StringUtils.isBlank(opener)){
				opener = "sel_shark";
			}
			boolean isactive = true;
			if(StringUtils.isBlank(level)){
				level = "1";
			}								
			fJson.addProperty("opentime", opentime);
			fJson.addProperty("opener", opener);
			fJson.addProperty("isactive", isactive);
			fJson.addProperty("level", level);
			fJson.addProperty("message", message);
			
			fList.add(fJson);
			item.add(component.name, fList);
			af.setFaults(item.toString());
			setFaultOpen(af, component);	
			af.setUpdateTime(now);
		}
		return needInsert;
	}
	
	
	public boolean closeFault(String assetId, FaultComponent component, String closer, boolean onlySelfOpened){
		if(!Validator.isAsset(assetId)){
			return false;
		};
		if(StringUtils.isBlank(closer)){
			return false;
		};
		Date now = new Date();
		boolean result = false;
		if(PaasContext.getBooleanProperty("nudata.enable", false)) {
			try {
				RequestFactory fac = RequestFactory.of(docName);
				ArrayList<AssetHWFaults> assetHWFaultsList = new ArrayList<AssetHWFaults>();
				Filter filter = FilterFactory.createFilter("assetid", Condition.EQUAL, assetId);
				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.EVENTUAL.name()).match(filter).batchSize(PaasContext.getIntProperty("reparo.nudata.query.limit", 10)).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000));
				
				final QueryRequest req2 = req;
	        	ExecutorService executor = Executors.newCachedThreadPool();
	        	Callable<QueryResponse> task = new Callable<QueryResponse>() {
	        	   public QueryResponse call() throws Exception{
	        	      return req2.execute();
	        	   }
	        	};
	        	Future<QueryResponse> future = executor.submit(task);
	        	QueryResponse response = future.get(30, TimeUnit.SECONDS); 
				ObjectMapper mapper = new ObjectMapper();
				
				LOG.INFO(this, "Got response.getDocuments for " +assetId+ ">>>"+response.getDocuments().size()+">>>"+docName+">>>"+filter.toString());
		        for (KeyWithDocument kwd: response.getDocuments()) {
		        	try {
			            ObjectNode schedule = kwd.getDocument().getContent();
			            AssetHWFaults assetHWFaults = new AssetHWFaults();
			            assetHWFaults.setAssetid(schedule.get("assetid").asText());
			            assetHWFaults.setRackid(schedule.get("rackid").asText());
			            assetHWFaults.setSku(schedule.get("sku").asText());
			            assetHWFaults.setFaults(schedule.get("faults").asText());
						//LOG.INFO(this, "Got response.getDocuments for " +assetId+ ">>>"+schedule.get("faults").asText());
			            assetHWFaults.setDiskFaultOpen(schedule.get("diskFaultOpen").asBoolean());
			            assetHWFaults.setMemoryFaultOpen(schedule.get("memoryFaultOpen").asBoolean());
			            assetHWFaults.setCpuFaultOpen(schedule.get("cpuFaultOpen").asBoolean());
			            assetHWFaults.setGpuFaultOpen(schedule.get("gpuFaultOpen").asBoolean());
			            assetHWFaults.setPowerFaultOpen(schedule.get("powerFaultOpen").asBoolean());
			            assetHWFaults.setFanFaultOpen(schedule.get("fanFaultOpen").asBoolean());
			            assetHWFaults.setNicFaultOpen(schedule.get("nicFaultOpen").asBoolean());
			            assetHWFaults.setRaidFaultOpen(schedule.get("raidFaultOpen").asBoolean());
			            assetHWFaults.setBmcFaultOpen(schedule.get("bmcFaultOpen").asBoolean());
			            assetHWFaults.setMainboardFaultOpen(schedule.get("mainboardFaultOpen").asBoolean());
			            assetHWFaults.setSkuFaultOpen(schedule.get("skuFaultOpen").asBoolean());
			            assetHWFaults.setOtherFaultOpen(schedule.get("otherFaultOpen").asBoolean());
			            assetHWFaults.setAnyFaultOpen(schedule.get("anyFaultOpen").asBoolean());
			            Date seltimestamp = mapper.convertValue(schedule.get("seltimestamp"), Date.class);
			            assetHWFaults.setSeltimestamp(seltimestamp);
			            Date createTime = mapper.convertValue(schedule.get("createTime"), Date.class);
			            assetHWFaults.setCreateTime(createTime);
			            Date updateTime = mapper.convertValue(schedule.get("updateTime"), Date.class);
			            assetHWFaults.setUpdateTime(updateTime);
			            
			            assetHWFaultsList.add(assetHWFaults);
		        	}catch(Exception e) {
		        		LOG.ERROR(this, "Failed to set AssetHWFaults nudoc for " +assetId+ ">>>"+e.getMessage());
		        	}
		        }
		        boolean needUpdate = closeFault(assetHWFaultsList, assetId, component, closer, onlySelfOpened, now);
		        LOG.INFO(this, "Got needUpdate for " +assetId+ ">>>"+needUpdate);
				if(needUpdate){		
					AssetHWFaults af = assetHWFaultsList.get(0);
					Key key = KeyFactory.create(assetId);
					ObjectNode objParent = mapper.createObjectNode();
					objParent.put("assetid", af.getAssetid());
					objParent.put("rackid", af.getRackid());
					objParent.put("sku", af.getSku());
					objParent.put("faults", af.getFaults());
					objParent.put("diskFaultOpen", af.isDiskFaultOpen());
					objParent.put("memoryFaultOpen", af.isMemoryFaultOpen());
					objParent.put("cpuFaultOpen", af.isCpuFaultOpen());
					objParent.put("gpuFaultOpen", af.isGpuFaultOpen());
					objParent.put("powerFaultOpen", af.isPowerFaultOpen());
					objParent.put("fanFaultOpen", af.isFanFaultOpen());
					objParent.put("nicFaultOpen", af.isNicFaultOpen());
					objParent.put("raidFaultOpen", af.isRaidFaultOpen());
					objParent.put("bmcFaultOpen", af.isBmcFaultOpen());
					objParent.put("mainboardFaultOpen", af.isMainboardFaultOpen());
					objParent.put("skuFaultOpen", af.isSkuFaultOpen());
					objParent.put("otherFaultOpen", af.isOtherFaultOpen());
					objParent.put("anyFaultOpen", af.isAnyFaultOpen());
					
					objParent.putPOJO("seltimestamp", af.getSeltimestamp());
					objParent.putPOJO("createTime", af.getCreateTime());
					objParent.putPOJO("updateTime", af.getUpdateTime());
					
					Document doc = DocumentFactory.createDocument(objParent, new Date(System.currentTimeMillis() + (1000 * 3600 * 24 * 900000)));
					result = fac.startInsert().addForUpsert(key, doc).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 30000)).execute().allSuccess();
					if(!result) {
						LOG.ERROR(this, "Failed to closeFault nudoc for " +assetId);
					}
					if(!MongoDataDaoManager.instance().isEnabled()) {
						return result;
					}
				}
			}catch(Throwable e) {
				LOG.ERROR(this, "Failed to updateAssetSelFaults nudoc for " +assetId+ ">>>"+e.getMessage());
				if(!MongoDataDaoManager.instance().isEnabled()) {
					throw new RuntimeException(e);
				}
			}
		}
		
		if(MongoDataDaoManager.instance().isEnabled()) {
			Query<AssetHWFaults> query = m_ds.createQuery(AssetHWFaults.class).field("assetid").equalIgnoreCase(assetId);
			List<AssetHWFaults> assetHWFaultsList = query.asList();
			
			boolean needupdate = closeFault(assetHWFaultsList, assetId, component, closer, onlySelfOpened, now);
			
			if(needupdate){		
				m_ds.save(assetHWFaultsList);
				LOG.INFO(this, String.format("updated HW faults record for asset %s", assetId));
				//return true;
			}
		}
		return result;
	}
	
	private boolean closeFault(List<AssetHWFaults> assetHWFaultsList, String assetId, FaultComponent component, String closer, boolean onlySelfOpened, Date now){
		AssetHWFaults af = null;
		boolean needupdate = false;
		SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
		if(assetHWFaultsList!=null && assetHWFaultsList.size()>0){
			af = assetHWFaultsList.get(0);			
		}
		boolean anyopen = false;	
		if(af!=null){
			String faults = af.getFaults();
			if(StringUtils.isNotBlank(faults)){
				JsonParser jParser = new JsonParser();
				JsonObject item = null;
				try {
					item = jParser.parse(faults).getAsJsonObject();	
				}catch(Exception e) {
					LOG.ERROR(this, "Failed to parser faults for " +assetId+ ">>>"+e.getMessage());
				}
				if(item==null) {
					return false;
				}
				
				if(component==null){
					for(FaultComponent fc : FaultComponent.values()){
						JsonArray fList = item.getAsJsonArray(fc.name);
						if(fList!=null && fList.size()>0){							
							for(int j=0; j<fList.size();j++){
								try{
									JsonObject f = fList.get(j).getAsJsonObject();
									if(f.get("isactive").getAsBoolean() && (!onlySelfOpened || closer.equalsIgnoreCase(f.get("opener").getAsString()))){
										f.addProperty("isactive", false);
										f.addProperty("closer", closer);								
										f.addProperty("closetime", simpleDateFormat.format(now));
										needupdate = true;
									}else if(f.get("isactive").getAsBoolean()){
										anyopen = true;
									}
								}catch(Exception ignore){}
							}
							item.add(fc.name, fList);
						}							
						if(!anyopen){
							setFaultClose(af, fc);
						}
						af.setFaults(item.toString());
					}
				}else{
					JsonArray fList = item.getAsJsonArray(component.name);
					if(fList!=null && fList.size()>0){							
						for(int j=0; j<fList.size();j++){
							try{
								JsonObject f = fList.get(j).getAsJsonObject();
								if(f.get("isactive").getAsBoolean() && (!onlySelfOpened || closer.equalsIgnoreCase(f.get("opener").getAsString()))){
									f.addProperty("isactive", false);
									f.addProperty("closer", closer);								
									f.addProperty("closetime", simpleDateFormat.format(now));
									needupdate = true;
								}else if(f.get("isactive").getAsBoolean()){
									anyopen = true;
								}
							}catch(Exception ignore){}
						}
						item.add(component.name, fList);
					}							
					if(!anyopen){
						setFaultClose(af, component);
					}
					af.setFaults(item.toString());
				}
				
			}
		}
		if(needupdate) {
			af.setUpdateTime(now);
		}
		return needupdate;
	}
	
	
	
	public boolean addFault(AssetHWFaults af, FaultComponent component, String message, String opener, String level){
		if(af==null || af.getAssetid()==null){
			return false;
		}		
		Date now = new Date();
		String faults = (StringUtils.isNotBlank(af.getFaults())&&!StringUtils.equalsIgnoreCase(af.getFaults(), "null"))?af.getFaults():"{\""+component.name+"\":[]}";
		JsonParser jParser = new JsonParser();
		JsonObject item = jParser.parse(faults).getAsJsonObject();
		JsonArray fList = item.getAsJsonArray(component.name)!=null?item.getAsJsonArray(component.name):new JsonArray();
		boolean needUpdate = true;
		for(int j=0; j<fList.size();j++){
			JsonObject f = fList.get(j).getAsJsonObject();
			if(f.get("isactive").getAsBoolean()){
				if((message).equalsIgnoreCase(f.get("message").getAsString())){
					needUpdate = false;
				}
			}
		}
		if(needUpdate){
			JsonObject fJson = new JsonObject();
			SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
			String opentime = simpleDateFormat.format(now);
			if(StringUtils.isBlank(opener)){
				opener = "sel_shark";
			}
			boolean isactive = true;
			if(StringUtils.isBlank(level)){
				level = "1";
			}								
			fJson.addProperty("opentime", opentime);
			fJson.addProperty("opener", opener);
			fJson.addProperty("isactive", isactive);
			fJson.addProperty("level", level);
			fJson.addProperty("message", message);
			fList.add(fJson);
			item.add(component.name, fList);
			af.setFaults(item.toString());
			setFaultOpen(af, component);	
			af.setUpdateTime(now);
				
			return true;							
		}		
		return false;
	}
	
	
	private void setFaultOpen(AssetHWFaults af, FaultComponent cp){
		if(af==null || cp ==null){
			return;
		}
		switch(cp){
			case MEMORY:
				af.setMemoryFaultOpen(true);
				break;
			case DISK:
				af.setDiskFaultOpen(true);
				break;
			case CPU:
				af.setCpuFaultOpen(true);
				break;
			case GPU:
				af.setGpuFaultOpen(true);
				break;
			case BMC:
				af.setBmcFaultOpen(true);
				break;
			case NIC:
				af.setNicFaultOpen(true);
				break;
			case RAID:
				af.setRaidFaultOpen(true);
				break;
			case MAINBOARD:
				af.setMainboardFaultOpen(true);
				break;
			case SKU:
				af.setSkuFaultOpen(true);
				break;
			case POWER:
				af.setPowerFaultOpen(true);
				break;
			case FAN:
				af.setFanFaultOpen(true);
				break;
			case OTHER:			
				af.setOtherFaultOpen(true);
				break;
		}
		af.setAnyFaultOpen(true);
	}
	
	private void setFaultClose(AssetHWFaults af, FaultComponent cp){
		if(af==null || cp==null){
			return;
		}
		switch(cp){
			case MEMORY:
				af.setMemoryFaultOpen(false);
				break;
			case DISK:
				af.setDiskFaultOpen(false);
				break;
			case CPU:
				af.setCpuFaultOpen(false);
				break;
			case GPU:
				af.setGpuFaultOpen(false);
				break;
			case BMC:
				af.setBmcFaultOpen(false);
				break;
			case NIC:
				af.setNicFaultOpen(false);
				break;
			case RAID:
				af.setRaidFaultOpen(false);
				break;
			case MAINBOARD:
				af.setMainboardFaultOpen(false);
				break;
			case SKU:
				af.setSkuFaultOpen(false);
				break;
			case POWER:
				af.setPowerFaultOpen(false);
				break;
			case FAN:
				af.setFanFaultOpen(false);
				break;
			case OTHER:			
				af.setOtherFaultOpen(false);
				break;
		}
		
		boolean anyOpen = 
				af.isMemoryFaultOpen()||
				af.isDiskFaultOpen()||
				af.isCpuFaultOpen()||
				af.isBmcFaultOpen()||
				af.isNicFaultOpen()||
				af.isRaidFaultOpen()||
				af.isMainboardFaultOpen()||
				af.isSkuFaultOpen()||
				af.isPowerFaultOpen()||
				af.isFanFaultOpen()||
				af.isOtherFaultOpen();
		
		af.setAnyFaultOpen(anyOpen);
	}
	
	
	public static enum FaultComponent {
		MEMORY("memory"),DISK("disk"),GPU("gpu"),CPU("cpu"),BMC("bmc"),NIC("nic"),RAID("raid"),FAN("fan"),
		MAINBOARD("mainboard"),SKU("sku"),POWER("power"),OTHER("other");
		
		public final String name;		 
		FaultComponent(String name) {
		   this.name = name;
		}		
	}
	
	
}
