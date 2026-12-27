package com.ebay.cloud.reparo.opsview;

import java.util.Map;
import java.util.Set;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.index.AppmonIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.map.IMap;

public class OpsviewMetadata
{
    public static Entity getMetadata() {
        if (!OpsviewManager.OPSVIEW_ENABLE ||
            !OpsviewManager.getInstance().isEnabled()) {
            return null;
        }

        try {
            IMap metadata = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_METADATA);
            if (metadata == null) {
                LOG.ERROR(OpsviewMetadata.class, 
                    "Failure loading Opsview metadata, no map available.");
                return null;
            }

            Entity e = new Entity(Entity.OPSVIEW_SERVICE, "metadata", "metadata");
            Set<Map.Entry<Object, Object>> metaset = metadata.entrySet();
            for (Map.Entry<Object, Object> entry : metaset) {
                e.set((String)entry.getKey(), (String)entry.getValue());
            }

            IndexManager indexManager = IndexManager.getInstance();
            AppmonIndex aindex = (AppmonIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.APPMON_INDEX);
            if (aindex != null && aindex.getMap() != null) {
                e.set("Live Apps", Integer.toString(aindex.getMap().size()));
                e.set("Down Live", Integer.toString(aindex.getDownLive()));
            }
            
            IMap codeRolls = CacheManager.getInstance().getMap(CacheManager.CACHE_WSM_ALERTS);
            if (codeRolls != null) {
                e.set("CodeRolls", Integer.toString(CacheManager.getInstance().codeRollSize()));
            }
            return e;
        } catch (Exception ex) {
            LOG.ERROR(OpsviewMetadata.class, ex, "Failure loading Opsview metadata");
        }
        return null;
    }

    public static boolean setMetadata(String key, String value) {
        try {
            IMap metadata = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_METADATA);
            if (metadata == null) {
                LOG.ERROR(OpsviewMetadata.class, 
                    "Failure setting Opsview metadata, no map available.");
                return false;
            }

            metadata.set(key, value);
            return true;
        } catch (Exception ex) {
            LOG.ERROR(OpsviewMetadata.class, ex, "Failure setting Opsview metadata.");
        }
        return false;
    }
}
