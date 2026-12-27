package com.ebay.cloud.reparo.heatmap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.base.Cache;
import com.ebay.cloud.reparo.util.LOG;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

public class InMemoryMapCache implements Cache {
    private  Map<String,Entity> map;
    private static final String TYPE = "use hash map as the internal cache";
    private String cacheName;


    public InMemoryMapCache(String cacheName) {
        this.cacheName=cacheName;
        map=new ConcurrentHashMap<String,Entity>();
    }

    @Override
    public void cache(String assetid, Entity metric) {
        map.put(assetid,metric);
    }

    @Override
    public void batchCache(List<Entity> metrics) {
        for(Entity entity : metrics){
            map.put(entity.getName(), entity);
        }
    }

    @Override
    public List<Entity> getAllFromCache() {
        return new ArrayList<Entity>(map.values());
    }

    @Override
    public Entity getFromCache(String assetid) {
        return map.containsKey(assetid)?map.get(assetid):null;
    }

    @Override
    public List<Entity> getListFromCache(List<String> assets) {
        ArrayList result =  new ArrayList<Entity>();
        for(String assetId:assets){
            if(map.containsKey(assetId)){
                result.add(map.get(assetId));
            }
        }
        return result;
    }

    @Override
    public String getInfo() {
        return TYPE+","+cacheName;
    }

	@Override
	public void cleanup() {
		map.clear();
		map = null;
		LOG.INFO(this, "cleaned up inMemory Map cache");
	}
}
