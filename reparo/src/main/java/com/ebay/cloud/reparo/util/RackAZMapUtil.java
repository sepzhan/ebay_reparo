package com.ebay.cloud.reparo.util;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import java.util.HashMap;
import java.util.Map;

public class RackAZMapUtil {
    @SuppressWarnings("unchecked")
    public static Map<String, String> getOrLoadRackAZMap() {
        Map<String, String> rackAZMap = null;
        try {
            rackAZMap = (HashMap<String, String>) CacheManager.getInstance().get("rackAZMap");
            if (rackAZMap == null) {
                rackAZMap = StateServer.getInstance().getRackAZMap();
                if (rackAZMap != null && rackAZMap.size() > 0) {
                    CacheManager.getInstance().set("rackAZMap", rackAZMap, 3600 * 12);
                }
            }
        } catch (Exception e) {
            // ignore
        }
        if(rackAZMap==null) {
        	rackAZMap = new HashMap<String, String>();
        }
        return rackAZMap;                
    }
}
