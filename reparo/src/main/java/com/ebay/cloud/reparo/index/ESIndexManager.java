package com.ebay.cloud.reparo.index;

import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stackstash.ESAPIClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;

/**
 * get data from elasticsearch index on the fly
 * @author jizou
 *
 */
@Deprecated
public class ESIndexManager {

	/*private static String RACKLOADQUERY="{ \"size\": 0,\"aggs\": {\"rack\": {\"terms\": {\"field\": \"rack_id\",\"size\": 100000 }"
			+ ",\"aggs\": {\"avgloadpct\": {\"avg\": {\"field\": \"rack_capacity_load_pct\"}}}}}}";*/


	private static String RACKLOADQUERY="{\"size\": 0,\"query\": {\"query_string\": {\"query\": \"NOT rack_id:\\\"\\\"\",\"analyze_wildcard\": true}},"
			+ "\"aggs\": {\"rack\": {\"terms\": {\"field\": \"rack_id\",\"size\": 1000 },\"aggs\": {\"avgloadpct\":"
			+ " {\"avg\": {\"field\": \"rack_capacity_load_pct\"}},\"sku\": {\"terms\": "
			+ "{\"field\": \"sku\", \"size\": 1000},\"aggs\": { \"avgloadpct\": { \"avg\": {"
			+ " \"field\": \"rack_capacity_load_pct\"}},\"healthstate\": { \"terms\": {\"field\": "
			+ "\"rack_health_state\",\"size\": 1000},\"aggs\": {\"avgloadpct\": {\"avg\": "
			+ "{\"field\": \"rack_capacity_load_pct\"}}}}}}}}}}";

	private static String ASSETLOADQUERY="{\"size\":{size},\"query\": {\"query_string\": {\"query\": \"rack_id:\\\"{rack_id}\\\"\",\"analyze_wildcard\": true}},\"_source\":[\"rack_id\",\"asset_id\",\"capacity_load_pct\"]}  ";
	private static String PROJECTQUERY="{\"size\":{size},\"query\": {\"query_string\": {\"query\": \"{query}\", \"fields\": [\"uuid\"]}},\"_source\":[\"project_name\"]}  ";

	private static String RACKINDEX="asset_analysis_alias";
	private ESAPIClient esClient=null;

	public ESIndexManager(){
		this.esClient=null; //new ESAPIClient();
	}

	public Map<String,Entity> getRackInfo() throws Exception{
		Map<String,Entity> result=new HashMap<String,Entity>();
		String[] aggs=new String[]{"avgloadpct"};

		//get rack load pct
		String json=esClient.getAggResult(RACKINDEX, RACKLOADQUERY);

		// parse the result
		JSONObject o = JSONObject.fromObject(json);
		JSONArray racks =esClient.getAggergationsArray(o, "rack",true);

		Map<String,Object> oneaggValue=null;
		Entity oneEntity;
		for (int i = 0; i < racks.size(); i++) {
			JSONObject oneRack = racks.getJSONObject(i);
			oneaggValue=esClient.parseAggBucket(oneRack,aggs);
			String rackId=(String)oneaggValue.get("key");
			if (rackId !=null && rackId.trim().length()>0){
				oneEntity=new Entity(Entity.ES_SERVICE, "RACK", rackId);
				oneEntity.set(StateConstants.RACKLOADPCT, oneaggValue.get("avgloadpct")!=null?oneaggValue.get("avgloadpct")+"":"0");
				oneEntity.set(StateConstants.RACKASSETCOUNT, oneaggValue.get("doc_count")!=null?oneaggValue.get("doc_count")+"":"0");

				//get sku
				JSONArray skus =esClient.getAggergationsArray(oneRack, "sku",false);
				if (skus !=null && skus.size()>0){
					JSONObject skuJSON=skus.getJSONObject(0);
					oneaggValue=esClient.parseAggBucket(skuJSON, aggs);
					String sku=(String)oneaggValue.get("key");
					if (sku!=null){
						oneEntity.set(StateConstants.SKU, (String)oneaggValue.get("key"));
					}
					JSONArray healths=esClient.getAggergationsArray(skuJSON, "healthstate", false);
					if (healths !=null && healths.size()>0){
						oneaggValue=esClient.parseAggBucket(healths.getJSONObject(0), aggs);
						String healthState=(String)oneaggValue.get("key");
						if (healthState !=null){
							oneEntity.set(StateConstants.RACKHEALTHSTATE, (String)oneaggValue.get("key"));
							if ("seedetail".equalsIgnoreCase(healthState)){
								oneEntity.set(StateConstants.TECHREFRESH, "true");
							}else{
								oneEntity.set(StateConstants.TECHREFRESH, "false");
							}
						}
					}
				}
				result.put(rackId,oneEntity);
			}
		}

		return result;
	}

	public List<Entity> mergeRackData(List<Entity> racks) throws Exception{
		if (racks==null){
			return racks;
		}
		try{
			Map<String,Entity> esMap=getRackInfo();
			for (Entity aRack:racks){
				Entity esRack=esMap.get(aRack.getName());
				if (esRack !=null){
					aRack.set(StateConstants.RACKLOADPCT, esRack.get(StateConstants.RACKLOADPCT));
					if(esRack.contains(esRack.get(StateConstants.SKU))) {
						aRack.set(StateConstants.SKU, esRack.get(StateConstants.SKU));
					}
					aRack.set(StateConstants.RACKASSETCOUNT, esRack.get(StateConstants.RACKASSETCOUNT));
					aRack.set(StateConstants.RACKHEALTHSTATE, esRack.get(StateConstants.RACKHEALTHSTATE));
					aRack.set(StateConstants.TECHREFRESH, esRack.get(StateConstants.TECHREFRESH));
				}
			}
		}catch (Exception e){
			LOG.ERROR(this, e, "fail to get rack info from elasticsearch");
			throw new Exception ("fail to get rack info from elasticsearch");
		}
		return racks;
	}

	public List<Entity> mergeAssetData(String rackId, List<Entity> assets) throws Exception{
		if (assets==null){
			return assets;
		}
		try{
			Map<String,Entity> esMap=getAssetInfo(rackId,assets.size());
			for (Entity aAsset:assets){
				Entity esAsset=esMap.get(aAsset.getName());
				if (esAsset !=null){
					aAsset.set(StateConstants.LOADPCT, esAsset.get(StateConstants.LOADPCT));
				}
			}
		}catch (Exception e){
			LOG.ERROR(this, e, "fail to get assets info from elasticsearch");
			throw new Exception("fail to get assets info from elasticsearch");

		}
		return assets;

	}

	private Map<String, Entity> getAssetInfo(String rackId,int size) throws Exception{
		Map<String,Entity> result=new HashMap<String,Entity>();
		String q=ASSETLOADQUERY.replace("{size}", size+"");
		q=q.replace("{rack_id}", rackId);
		JSONArray arr=esClient.getSearchResultArray(RACKINDEX,q);
		Entity oneEntity;
		for (int i=0;i<arr.size();i++){
			JSONObject o=esClient.getSourceObject(arr.getJSONObject(i));
			String assetId=o.getString("asset_id");
			int loadPct=o.getInt("capacity_load_pct");

			oneEntity=new Entity(Entity.ES_SERVICE, "ASSET",assetId);
			oneEntity.set(StateConstants.LOADPCT, loadPct+"");
			result.put(assetId, oneEntity);
		}
		return result;
	}
	
    public Map<String, String> getProjectName(List<String> uuid) throws Exception {
        if (uuid == null || uuid.size() == 0)
            return new HashMap<String, String>();
        StringBuffer ids = new StringBuffer();
        boolean appendOr = false;
        for (String id : uuid) {
            if (appendOr) {
                ids.append(" or ");
            }
            ids.append(id);
            appendOr = true;
        }
        String q = PROJECTQUERY.replace("{size}", uuid.size() + "");
        q = q.replace("{query}", ids);
        JSONArray arr=new JSONArray();
        Map<String, String> result = new HashMap<String, String>();
        try {
            arr = esClient.getSearchResultArray("instance", q);
        } catch (Exception e) {
            for (int i = 0; i < uuid.size(); i++) {
                result.put(uuid.get(i), "");
            }
            LOG.ERROR(this, "failed to visit ES " + e.getMessage());
            return result;
        }
        
        try {
            for (int i = 0; i < arr.size(); i++) {
                String id = arr.getJSONObject(i).getString("_id");
                JSONObject o = esClient.getSourceObject(arr.getJSONObject(i));
                if (o.containsKey("project_name")) {
                    String pro = o.getString("project_name");
                    result.put(id, pro);
                } else {
                    result.put(id, "");
                    LOG.ERROR(this, "project name not found " + id);
                }
            }
            LOG.DEBUG(this, "es client search result: " + arr.size() + " after filter with project name: " + result.size());
        } catch (Exception e) {
            LOG.ERROR(this, "parse exception: " + e.getMessage());
        }
        return result;
    }
	
}
