package com.ebay.cloud.reparo.index;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.zip.GZIPInputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load the index for Breakfix into a hash map.
*/
public class LoadBreakfix {

    public static Index load(IndexManager indexManager, final String source) {
        File bprimary = indexManager.getPath(source, IndexManager.BREAKFIX_INDEX, false, false);
        File bnew = indexManager.getPath(source, IndexManager.BREAKFIX_INDEX, true, false);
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
        List<Entity> entities = LoadUtil.load(src, BuildBreakfix.FORMATS, 7);
        if (entities != null) {
            Map<String, Entity> map = new LinkedHashMap<String, Entity>();
            for (Entity entity : entities) {
                map.put(entity.getName(), entity);
            }
            return new BreakfixIndex(src.lastModified(), map, 
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }

        return null;
    }
}
