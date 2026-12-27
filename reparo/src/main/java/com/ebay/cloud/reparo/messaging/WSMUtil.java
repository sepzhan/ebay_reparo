package com.ebay.cloud.reparo.messaging;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.map.IMap;

public class WSMUtil
{  
    public static void loadWSMEvents() {
        int wsmExpireAfter = PaasContext.getIntProperty("wsm.expireAfter", 1200);
        try {
            ConcurrentHashMap<String, String> apps = new ConcurrentHashMap<String, String>();
            ConcurrentHashMap<String, String> entries = new ConcurrentHashMap<String, String>();
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_WSM_ALERTS);
            if (model == null) {
                return;
            }else {
            	LOG.INFO(WSMUtil.class, "start loading WSM Cache");
            }
            List<Entity> old = new ArrayList<Entity>();
            for (Object o : model.values()) {
                Entity e = (Entity)o;
                if (!e.contains(StateConstants.CREATED)) {
                    LOG.INFO(WSMUtil.class, "Removing WSM coderoll [no created]: " + 
                        e.get("entry"));
                    old.add(e);
                    continue;
                }

                // remove the WSM cache entry if it has expired
                int seconds = DateUtil.secondsSince(e.get(StateConstants.CREATED));
                if (seconds > wsmExpireAfter) {
                    LOG.INFO(WSMUtil.class, "Removing WSM coderoll [" + seconds + " sec old]: " + 
                        e.get("entry"));
                    old.add(e);
                }
                if (e.contains(StateConstants.APPSERVICE)) {
                    apps.put(e.get(StateConstants.APPSERVICE), 
                        e.get(StateConstants.APPSERVICE));
                }
                entries.put(e.get("entry"), e.get("entry"));
            }

            CacheManager.getInstance().replaceCodeRoll(apps, entries);

            // Purge all expired entries that hazelcast misses
            if (CacheManager.getInstance().isLeader()) {
                for (Entity e : old) {
                    if (e.contains("entry")) {
                        model.remove(e.get("entry"));
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(WSMUtil.class, e, "Failure loading WSM Cache");
        }
    }  
}
