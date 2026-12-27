package com.ebay.cloud.reparo.heatmap.sel;

import java.io.BufferedReader;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.base.MetricManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;


public class SelManager extends MetricManager{
	
	private static final String SEL_INFO_DESC = "load sel log through IPMI";
	private MetricType type = MetricType.SEL_METRIC;
	
	public static final String ASSET_PATTERN = "ASSET[0-9]{8}";
	public static final String ERROR_PATTERN = "[F|f]ailure|AC [L|l]ost|Error|Critical|Correctable ECC|Battery Low|Transition to Critical from less severe|logging limit reached|Uncorrectable|Fault|Non-recoverable|IERR|Throttled|off-line|Watchdog";
	
	@Override
	public String getType() {
		return  type.getType();
	}
	
	@Override
	public List<String> getItems() {
		return type.getItems();
	}

	@Override
	public String getInfo() {
		
		return (SEL_INFO_DESC);
	}
	
	public List<Entity> search(String searchKeys,final String resultType,final List<SelFilter> filters){
	
		if(StringUtils.isBlank(searchKeys)) return null;
		Pattern assetPattern = Pattern.compile(ASSET_PATTERN);
		Matcher matcher = assetPattern.matcher(searchKeys);
		SearchType searchType2 = SearchType.SEARCH_BY_OTHERS;
		if(matcher.find()){
			searchType2 = SearchType.SEARCH_BY_ASSET;
		}else{
		   assetPattern = Pattern.compile(ERROR_PATTERN);
		   matcher = assetPattern.matcher(searchKeys);
		   if(matcher.find()){
			   searchType2 = SearchType.SEARCH_BY_ERROR;
		   }
		}
		final SearchType searchType = searchType2; 
		List<Entity> result = searchType.search(searchKeys);
		//List<Entity> wrapperResult  = null;
		
		final List<Entity> wrapperResult = Collections.synchronizedList(new ArrayList<Entity>());
		ExecutorService executor = PaasContext.newFixedThreadPool(100, 30000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		
		if(null != result && !result.isEmpty()){
			//wrapperResult = new ArrayList<>(result.size());
			final JsonParser jsonParser = new JsonParser();
			for(final Entity entity : result){
				futures.add(executor.submit(new Callable<Void>() {
	                public Void call() throws Exception {
						SelMetric selMetric = (SelMetric)entity;
						String assetid = selMetric.getAssetid();
						EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
								"asset:" + assetid.toLowerCase(), 1, false);
						
						if(null != indexedResult && null != indexedResult.getSingle()){
							LOG.DEBUG(this, "indexed result found " + assetid);
							Entity indexedEntity = indexedResult.getSingle();
							
							String dc = StateServerUtil.getRackTLA(indexedEntity.get(StateConstants.RACKID)).toUpperCase();
							indexedEntity.set(StateConstants.REGION, dc);
							indexedEntity.set(StateConstants.BMC_VERSION, selMetric.getBmcFMVersion());
							String items = selMetric.getSelItems();
							JsonArray selItems = jsonParser.parse(items).getAsJsonArray();
							LOG.DEBUG(this, "resultType "+resultType +" before filter sel items " + selItems.size());
							JsonArray uniqueEventResult = new JsonArray();
							HashMap<String, Boolean> uniquekey = new HashMap<String, Boolean>();
		
							if(!searchType.equals(SearchType.SEARCH_BY_ASSET) && null != filters && !filters.isEmpty() ) {
								Iterator<JsonElement> itemIterator = selItems.iterator();
								while(itemIterator.hasNext()) {
									JsonObject currentSelItem =itemIterator.next().getAsJsonObject();
									boolean accepted = true;
									for(SelFilter filter : filters) {
										accepted = accepted && filter.accept(currentSelItem);
									}
									if(!accepted) {
										itemIterator.remove();
									}else {
										try {
											if(!uniquekey.containsKey(currentSelItem.get("sensor").getAsString()+" "+currentSelItem.get("status").getAsString())) {
												uniqueEventResult.add(currentSelItem);
												uniquekey.put(currentSelItem.get("sensor").getAsString()+" "+currentSelItem.get("status").getAsString(), true);
											}
										}catch(Exception ignore) {}
									}
								}
							}
							LOG.DEBUG(this, "resultType "+resultType + " after filter sel items " +selItems.size());
							if(selItems.size() > 0) {
								JsonArray lastEventResult = new JsonArray();
								JsonArray allEventResult = new JsonArray();
								if(!searchType.equals(SearchType.SEARCH_BY_ASSET)){
									if(!StringUtils.equalsIgnoreCase(resultType, "0")){
										allEventResult = selItems;
										lastEventResult.add(allEventResult.get(allEventResult.size() - 1));
									}
									if(StringUtils.equalsIgnoreCase(resultType, "1")){
										indexedEntity.set(StateConstants.SEL_ITEMS, lastEventResult.toString());
										indexedEntity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(allEventResult.size()));
									}else if(StringUtils.equalsIgnoreCase(resultType, "2")){
										indexedEntity.set(StateConstants.SEL_ITEMS, allEventResult.toString());
										indexedEntity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(allEventResult.size()));
									}else if(StringUtils.equalsIgnoreCase(resultType, "3")){
										indexedEntity.set(StateConstants.SEL_ITEMS, uniqueEventResult.toString());
										indexedEntity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(allEventResult.size()));
									}
								}else{
									indexedEntity.set(StateConstants.SEL_ITEMS, items);
									indexedEntity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(selItems.size()));
								}
								
								wrapperResult.add(indexedEntity);
							}
							
						}
						return null;
				
	                }
				}));
			}
			
			executor.shutdown();
            try {
          	  executor.awaitTermination(120, TimeUnit.SECONDS);
            } catch (Exception e) {
            	LOG.ERROR(DBStorageManager.class, e, "parse searchSEL timeout");
            }
		}
		LOG.DEBUG(this, "wrapper result "+wrapperResult.size());
		// Avoid exposing synchronized wrapper to XStream, which can trigger circular reference serialization errors.
		return new ArrayList<Entity>(wrapperResult);
	}
	
	
	
	/////////////
	public List<Entity> searchSMART(String searchKeys, List<String> assetFilter){
		final List<Entity> result = Collections.synchronizedList(new ArrayList<Entity>());		
		if(StringUtils.isBlank(searchKeys)) {
			return result;
		}
		
		StringBuffer query = new StringBuffer().append("select * from reparo_asset_hw_metrics where (asset_id ='"+searchKeys.trim()+"' or attr_name like '%"+searchKeys.trim()+"%')");
		if(assetFilter!=null && assetFilter.size()>0) {
			query.append(" and asset_id in ("+StringUtils.join(assetFilter, ",")+") ");
		}
		query.append(" limit 10000");


		try {
			final HashMap<String, JsonArray> itemsMap = new HashMap<String, JsonArray>();
			Map<String, JsonArray> queriedItems = DBAccess.queryNewDB(new ResultSetHandler<Map<String, JsonArray>>() {
				@Override
				public Map<String, JsonArray> handle(ResultSet resultSet) {
					final HashMap<String, JsonArray> mappedItems = new HashMap<String, JsonArray>();
					try {
						while(resultSet.next()){
							try {
								String assetid = resultSet.getString("asset_id");
								JsonArray items = mappedItems.get(assetid);
								if(items==null) {
									items = new JsonArray();
									mappedItems.put(assetid, items);
								}
								JsonObject nodeJson = new JsonObject();
								nodeJson.addProperty("assetid", assetid);
								nodeJson.addProperty("type", resultSet.getString("type"));
								nodeJson.addProperty("sn", resultSet.getString("sn"));
								nodeJson.addProperty("label", resultSet.getString("label"));
								nodeJson.addProperty("module", resultSet.getString("module"));
								nodeJson.addProperty("attrId", resultSet.getString("attr_id"));
								nodeJson.addProperty("attrName", resultSet.getString("attr_name"));
								nodeJson.addProperty("value", resultSet.getString("latest_value"));
								nodeJson.addProperty("date", resultSet.getString("latest_date"));
								items.add(nodeJson);
							}catch(Exception ignore) {}
						}
					} catch (Exception ignore) {}
					return mappedItems;
				}
			}, query.toString());
			if (queriedItems != null) {
				itemsMap.putAll(queriedItems);
			}
			
			
			
			
			ExecutorService executor = PaasContext.newFixedThreadPool(100, 30000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();
			
			
			if(null != itemsMap && !itemsMap.isEmpty()){
				for(final String assetid : itemsMap.keySet()){
					futures.add(executor.submit(new Callable<Void>() {
		                public Void call() throws Exception {
		                	try {
		        				EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
		        						"asset:" + assetid.toLowerCase(), 1, false);
		        				
		        				if(null != indexedResult && null != indexedResult.getSingle()){
		        					LOG.DEBUG(this, "indexed result found " + assetid);
		        					Entity indexedEntity = indexedResult.getSingle();
		        					String dc = StateServerUtil.getRackTLA(indexedEntity.get(StateConstants.RACKID)).toUpperCase();
		        					indexedEntity.set(StateConstants.REGION, dc);
		        					JsonArray items = null;
		        					try {
		        						items = itemsMap.get(assetid);
		        					}catch(Exception ignore) {}
		        					if(items==null) {
		        						return null;
		        					}
		        					if(items.size() > 0) {
		        						indexedEntity.set(StateConstants.SEL_ITEMS, items.toString());
			        					indexedEntity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(items.size()));
			        					result.add(indexedEntity);
		        					}
		        				}
		                	} catch (Exception e) {
		    					LOG.ERROR(DBStorageManager.class, e,"failure to parse searchSMART result");
		    				}
	    					return null;
		                }
					}));
					
				}
				executor.shutdown();
	            try {
	          	  executor.awaitTermination(120, TimeUnit.SECONDS);
	            } catch (Exception e) {
	            	LOG.ERROR(DBStorageManager.class, e, "parse searchSMART timeout");
	            }
				
			}
			LOG.INFO(this,String.format("loaded %s asset metrics from smart query with key %s", result.size(), searchKeys));
		} catch (Exception e) {
			LOG.ERROR(this,e, "search SMART error with key: "+searchKeys);
		}
			
		return result;
	}
	
	
	
	
	//////////////
	
	public List<Entity> searchSDR(String searchKeys, final List<String> typeList, List<String> assetFilter){
		
		if(StringUtils.isBlank(searchKeys) || StringUtils.equalsIgnoreCase(searchKeys, "*")) {
			searchKeys = ".*";
		};
		String search = "";
		try {
			
			String[] pairs = searchKeys.split("\\|");
			for(String pair:pairs) {
				if(StringUtils.contains(pair, "=") && StringUtils.containsIgnoreCase(pair, "needalert")) {
					String[] nv = searchKeys.split("=");
					String name = nv[0];
					String value = nv[1];
					search += "("+name+"\":\""+value+")|";
				}else if(StringUtils.contains(pair, "=")) {
					String[] nv = pair.split("=");
					String name = nv[0].trim();
					String value = nv[1].trim();
					search += "^.*status\\\\\\\\\":\\\\\\\\\""+value+".*name\\\\\\\\\":\\\\\\\\\""+name+".*|";
				}
			}
			if(search.endsWith("|")) {
				search = search.substring(0, search.length()-1);
			}
			
		}catch(Exception ignore) {}
		
		
		StringBuffer query = new StringBuffer().append("select assetid,payload,hasAlert,record_time from reparo_heatmap_sensor_records where ");
		if(assetFilter!=null && assetFilter.size()>0) {
			query.append(" assetid in ("+StringUtils.join(assetFilter, ",")+") and payload REGEXP '"+(StringUtils.isBlank(search)?searchKeys:search)+"' ");
		}else {
			query.append(" payload REGEXP '"+(StringUtils.isBlank(search)?searchKeys:search)+"' limit 5000");
		}
		
		List<Entity> result = new ArrayList<>();
		try {
			List<Entity> queryResult = DBAccess.queryNewDB(new ResultSetHandler<List<Entity>>() {
				@Override
				public List<Entity> handle(ResultSet resultSet) {
					return DBStorageManager.parseMetricResult(resultSet, "sensor");
				}
			}, query.toString());
			if (queryResult != null) {
				result = queryResult;
			}
			LOG.DEBUG(this,String.format("loaded %s asset metrics from sdr query with key %s", result.size(), searchKeys));
		} catch (Exception e) {
			LOG.ERROR(this,e, "searchSDR error with key: "+searchKeys);
		}
		
		
		final List<Entity> wrapperResult = Collections.synchronizedList(new ArrayList<Entity>());
		ExecutorService executor = PaasContext.newFixedThreadPool(100, 30000);
		List<Future<Void>> futures = new ArrayList<Future<Void>>();
		
		
		if(null != result && !result.isEmpty()){
			final JsonParser jsonParser = new JsonParser();
			for(final Entity entity : result){
				futures.add(executor.submit(new Callable<Void>() {
	                public Void call() throws Exception {
	                	BufferedReader bReader = null;
	                	String assetid = entity.getName();
	                	try {
	                		
	        				EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
	        						"asset:" + assetid.toLowerCase(), 1, false);
	        				
	        				if(null != indexedResult && null != indexedResult.getSingle()){
	        					LOG.DEBUG(this, "indexed result found " + assetid);
	        					Entity indexedEntity = indexedResult.getSingle();
	        					String dc = StateServerUtil.getRackTLA(indexedEntity.get(StateConstants.RACKID)).toUpperCase();
	        					indexedEntity.set(StateConstants.REGION, dc);
	        					String items = null;
	        					try {
	        						items = entity.getSingleChild(MetricConstants.METRICS_CURRENT).get("sensor");
	        					}catch(Exception ignore) {}
	        					if(items==null) {
	        						return null;
	        					}
	        					JsonObject sdrItems = jsonParser.parse(items).getAsJsonObject();
	        					JsonArray selItems = new JsonArray();
	        					Iterator<Map.Entry<String, JsonElement>> itemIterator = sdrItems.entrySet().iterator();
	        					while(itemIterator.hasNext()) {
	        						Map.Entry<String, JsonElement> item = itemIterator.next();
	        						String type = item.getKey();
	        						JsonElement value = item.getValue();
	        						if(typeList.size()>0 && typeList.contains(type) && value!=null) {
	        							JsonArray resultItems = value.getAsJsonArray();
	        							for (JsonElement rItem : resultItems) {
	        								rItem.getAsJsonObject().addProperty("type", type);
	        							}
	        							selItems.addAll(resultItems);
	        						}
	        					}
	        					if(selItems.size() > 0) {
	        						indexedEntity.set(StateConstants.SEL_ITEMS, selItems.toString());
		        					indexedEntity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(selItems.size()));
		        					wrapperResult.add(indexedEntity);

	        					}
	        				}
	                	} catch (Exception e) {
	    					LOG.ERROR(DBStorageManager.class, e,"failure to parse searchSDR result");
	    				} finally {
	    					if (null != bReader) {
	    						try {
	    							bReader.close();
	    							bReader = null;
	    						} catch (Exception e) {}
	    					}
	    				}
    					return null;
	                }
				}));
				
			}
			executor.shutdown();
            try {
          	  executor.awaitTermination(120, TimeUnit.SECONDS);
            } catch (Exception e) {
            	LOG.ERROR(DBStorageManager.class, e, "parse searchSDR timeout");
            }
			
		}
		LOG.DEBUG(this, "wrapper result "+wrapperResult.size());
		return wrapperResult;
	}

	
	
	public List<Entity> searchByAssets(String assets, List<SelFilter> andFilters, List<SelFilter> orFilters){		
		SearchType searchType = SearchType.SEARCH_BY_ASSET;		
		List<Entity> result = searchType.search(assets);
		List<Entity> wrapperResult  = null;
		if(null != result && !result.isEmpty()){
			wrapperResult = new ArrayList<>(result.size());
			JsonParser jsonParser = new JsonParser();
			for(Entity entity : result){
				SelMetric selMetric = (SelMetric)entity;
				String items = selMetric.getSelItems();
				JsonArray selItems = jsonParser.parse(items).getAsJsonArray();				
				
				Iterator<JsonElement> itemIterator = selItems.iterator();
				while(itemIterator.hasNext()) {
					JsonObject currentSelItem =itemIterator.next().getAsJsonObject();
					boolean accepted = true;
					if(null != andFilters && !andFilters.isEmpty() ) {
						for(SelFilter filter : andFilters) {							
							accepted = accepted && filter.accept(currentSelItem);							
						}
						if(!accepted) {
							itemIterator.remove();
							continue;
						}
					}
					accepted = false;
					if(null != orFilters && !orFilters.isEmpty() ) {
						for(SelFilter filter : orFilters) {							
							accepted = accepted || filter.accept(currentSelItem);							
						}
						if(!accepted) {
							itemIterator.remove();
							continue;
						}
					}
				}
							
				if(selItems.size() == 0) continue;
				entity.set(StateConstants.SEL_ITEMS, selItems.toString());
				entity.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(selItems.size()));				
				wrapperResult.add(entity);								
			}
		}
		LOG.DEBUG(this, "wrapper result "+wrapperResult.size());
		return wrapperResult;
	}
	
	public boolean acceptItem(JsonObject selItem) {
		return false;
	}
	
	public static abstract class SelFilter {
		protected String attr ;
		protected String value;	
		public SelFilter(String attr,String value) {
			this.attr = attr;
			this.value = value;
		}
		public abstract boolean accept(JsonObject selItem);
		
		public String toString() {
			return "[attr "+attr+", value "+value+"]";
		}
	}
	
	public static class EqualFilter extends SelFilter{
		
		public EqualFilter(String attr, String value) {
			super(attr, value);
		}
		@Override
		public boolean accept(JsonObject selItem) {
			return selItem.has(attr) && StringUtils.equals(selItem.get(attr).getAsString(), value);
		}
	}
	
	
	public static class ContainFilter  extends SelFilter {

		public ContainFilter(String attr, String value) {
			super(attr, value);
		}

		@Override
		public boolean accept(JsonObject selItem) {
			String item = null;
			if(StringUtils.equalsIgnoreCase(attr, "all")){
				item = selItem.get("sensor").getAsString()+" "+selItem.get("status").getAsString();
			}else {
				item = selItem.get(attr).getAsString();
			}
			
			if(StringUtils.containsIgnoreCase(item, value)) {
				return true;
			}
			Pattern p = Pattern.compile(value);
			if(p.matcher(item).matches()) {
				return true;
			}
			return false;
		}
		
	}
	
	public static class RangeFilter extends SelFilter {
		
		private String type;
		public RangeFilter(String attr, String value,String type) {
			super(attr, value);
			this.type = type;
		}

		@Override
		public boolean accept(JsonObject selItem) {
			if(selItem.has(attr)) {
				String itemValue = selItem.get(attr).getAsString();
				String[] rangeValue = value.split(",");
				if(rangeValue.length != 2) {
					return false;
				}
				boolean result = false;
				if(StringUtils.equals(type , "date")) {
					Date itemDate = DateUtil.parse(itemValue);
					Date rangeStartDate = DateUtil.parse(rangeValue[0]);
					Date rangeEndDate = DateUtil.parse(rangeValue[1]);
					result = itemDate.after(rangeStartDate) && itemDate.before(rangeEndDate);
				} else {
					result = itemValue.compareTo(rangeValue[0]) >=0 && itemValue.compareTo(rangeValue[1]) <=0;
				}
//				LOG.DEBUG(this, String.format("value %s is in range %s:%s: %s",itemValue,rangeValue[0],rangeValue[1],result));
				return result;

			}
			return false;
		}
	}
}
