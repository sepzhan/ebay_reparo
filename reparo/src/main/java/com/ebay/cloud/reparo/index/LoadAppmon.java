package com.ebay.cloud.reparo.index;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;

public class LoadAppmon {
    public static Index load(IndexManager indexManager, final String source) {
        File bprimary = indexManager.getPath(source, IndexManager.APPMON_INDEX, false, false);
        File bnew = indexManager.getPath(source, IndexManager.APPMON_INDEX, true, false);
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
        List<Entity> entities = LoadUtil.load(src, BuildAppmon.FORMATS, 7);
        if (entities != null) {
            Map<String, Entity> map = new HashMap<String, Entity>();
            Map<String, Entity> webtiers = new HashMap<String, Entity>();
            for (Entity entity : entities) {
                if (IndexManager.APPLICATION.equals(entity.getType())) {
                    map.put(entity.getName(), entity);
                } else if (IndexManager.WEBTIER.equals(entity.getType())) {
                    webtiers.put(entity.getName(), entity);
                }
            }
            return new AppmonIndex(src.lastModified(), map, webtiers, 
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }
        return null;
    }
}
