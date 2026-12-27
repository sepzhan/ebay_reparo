package com.ebay.cloud.reparo.stackstash;

import java.io.UnsupportedEncodingException;
import java.util.HashMap;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ESAPIClient {
	
	public static final String ESURL=PaasContext.getProperty("stackstash.elasticsearch.uri", "http://stackstash.stratus.slc.ebay.com:9200");
	public static final String ESAGGQUERYPATH="/{index_name}/_search?search_type=count";
	public static final String ESQUERYPATH="/{index_name}/_search?prefrence=_primary_first";
	public static final String CEILOMETER_V2_ESURL=PaasContext.getProperty("ceilometer.v2.elasticsearch.uri", "http://es-read.ceilometer-prod.svc.26.tess.io:9200");
	public static final String CV2_ESQUERYPATH="/{index_name}/_search";
	public static final String ES_METRICS_URL = PaasContext.getProperty("reparo.metrics.es.uri", "http://es5c3metrics-slc07-write-vip-zv696.vip.stratus.slc.ebay.com");
	
	/**
	 * 
	 * @param indexNamePrefix
	 * @return a string of index name 
	 */
	public String getIndexeNames(String indexNamePattern) throws Exception{
		StringBuffer url=new StringBuffer().append(ESURL).append("/_cat/indices");
		if (indexNamePattern !=null && indexNamePattern.trim().length()>0){
			url.append("/");
			url.append(indexNamePattern);
		}
		//get index name only
		url.append("?h=index");
		return NetworkUtil.perform(url.toString(), NetworkUtil.DATA_TIMEOUT);
	}
	
	public String getAggResult(String indexName,String filterJson) throws Exception{
		if (indexName !=null && indexName.trim().length()>0){
			StringBuffer url=new StringBuffer().append(ESURL).append(ESAGGQUERYPATH.replace("{index_name}", indexName));
			StringEntity requestBody=null;
			if (filterJson !=null && filterJson.trim().length()>0){
				requestBody=new StringEntity(filterJson);
			}
			return NetworkUtil.perform(url.toString(),requestBody,NetworkUtil.OpType.POST,null,null,null,null, null,NetworkUtil.DATA_TIMEOUT, false);
		}
		return null;
	}
	
	public JSONArray getAggergationsArray(JSONObject o,String term,boolean root){
		JSONArray re=new JSONArray();
		if (o==null){
			return re;
		}
		JSONObject o1=o;
		// parse the result
		if (root){
			o1=o1.getJSONObject("aggregations");
			if (o1==null){
				return re;
			}
		}
		JSONObject o2=o1.getJSONObject(term);
		if (o2==null){
			return re;
		}
		JSONArray t=o2.getJSONArray("buckets");
		if (t!=null){
			return t;
		}
		return re;
	}

	public Map<String,Object> parseAggBucket(JSONObject oneBucket, String[] aggs) {
		Map<String,Object> result=new HashMap<String,Object>();
		result.put("key",oneBucket.getString("key"));
		result.put("doc_count", oneBucket.getInt("doc_count"));
		
		for(String agg:aggs){
			JSONObject o=oneBucket.getJSONObject(agg);
			if (o !=null){
				result.put(agg, o.get("value"));
			}
		}
		return result;
	}

	public JSONArray getSearchResultArray(String indexName, String filterJson) throws Exception{
		JSONArray result=new JSONArray();
		if (indexName !=null && indexName.trim().length()>0){
			StringBuffer url=new StringBuffer().append(ESURL).append(ESQUERYPATH.replace("{index_name}", indexName));
			StringEntity requestBody=null;
			if (filterJson !=null && filterJson.trim().length()>0){
				requestBody=new StringEntity(filterJson);
			}
			String response=NetworkUtil.perform(url.toString(),requestBody,NetworkUtil.OpType.POST,null,null,null,null, null,NetworkUtil.DATA_TIMEOUT, false);
			if (response !=null){
				JSONObject o = JSONObject.fromObject(response);
				if (o!=null){
					JSONArray hits=o.getJSONObject("hits").getJSONArray("hits");
					if (hits!=null){
						return hits;
					}
				}
			}else{
				throw new Exception("an error connecting to: "+url.toString());
			}
		}
		return result;
	}
	
	public JSONArray getV2SearchResultArray(String indexName, String filterJson) throws Exception{
		JSONArray result=new JSONArray();
		if (indexName !=null && indexName.trim().length()>0){
			StringBuffer url=new StringBuffer().append(CEILOMETER_V2_ESURL).append(CV2_ESQUERYPATH.replace("{index_name}", indexName));
			StringEntity requestBody=null;
			if (filterJson !=null && filterJson.trim().length()>0){
				requestBody=new StringEntity(filterJson);
			}
			String response=NetworkUtil.perform(url.toString(),requestBody,NetworkUtil.OpType.POST,null,null,null,null, null,NetworkUtil.DATA_TIMEOUT, false);
			if (response !=null){
				JSONObject o = JSONObject.fromObject(response);
				if (o!=null){
					JSONArray hits=o.getJSONObject("hits").getJSONArray("hits");
					if (hits!=null){
						return hits;
					}
				}
			}else{
				throw new Exception("an error connecting to: "+url.toString());
			}
		}
		return result;
	}
	
	
	/**
	 * Get indexed metrics from ES
	 * @param indexName
	 * @param filterJson
	 * @return
	 */
	public JSONArray getMetricsResultArray(String indexName,String filterJson){
		StringBuffer queryBuffer = new StringBuffer();
		queryBuffer.append(ES_METRICS_URL).append("/").append(indexName).append("/_search");
		try {
			StringEntity requestBody = new StringEntity(filterJson);
			String str_response = NetworkUtil.perform(queryBuffer.toString(), requestBody, NetworkUtil.OpType.POST, null, null, null, null, null, NetworkUtil.DATA_TIMEOUT, true);
			if(StringUtils.isNotBlank(str_response)){
				JSONObject jsonResult = JSONObject.fromObject(str_response);
				return jsonResult.getJSONObject("hits").getJSONArray("hits");
			}
		} catch (UnsupportedEncodingException e) {
			LOG.ERROR(this, e,String.format("error parsing filterJson %s", filterJson));
		} catch (Exception e) {
			LOG.ERROR(this, e,String.format("error loading metrics from %s with query %s", indexName,filterJson));
		}
		return null;
	}

	public JSONObject getSourceObject(JSONObject jsonObject) {
		return jsonObject.getJSONObject("_source");
	}
}
