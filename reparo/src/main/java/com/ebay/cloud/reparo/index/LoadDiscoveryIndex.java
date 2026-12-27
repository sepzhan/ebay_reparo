package com.ebay.cloud.reparo.index;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;

public class LoadDiscoveryIndex {
    public static Index load(IndexManager indexManager, final String source) {
        File bprimary = indexManager.getPath(source, IndexManager.DISCOVERY_INDEX, false, false);
        File bnew = indexManager.getPath(source, IndexManager.DISCOVERY_INDEX, true, false);
        if (bnew.exists()) {
            Index i = load(bnew);
            if (i != null) {
                bnew.renameTo(bprimary);
                return i;
            }
        }

        if (bprimary.exists()) {
            return load(bprimary);
        }
        return null;
    }

    private static Index load(final File src) {
        List<Entity> entities = LoadUtil.load(src, BuildDiscoveryIndex.FORMATS, 7);
        if (entities != null) {
            Map<String, Entity> map = new HashMap<String, Entity>();
            for (Entity entity : entities) {
                map.put(entity.get(StateConstants.HOSTNAME), entity);
            }
            return new DiscoveryIndex(src.lastModified(), entities, map, 
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }
        return null;
    }
}
