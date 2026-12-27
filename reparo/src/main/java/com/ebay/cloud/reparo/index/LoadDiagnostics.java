package com.ebay.cloud.reparo.index;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.zip.GZIPInputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load the index for diagnostics access into a hash map.
*/
public class LoadDiagnostics {

    public static Index load(IndexManager indexManager, final String source) {
        File lprimary = indexManager.getPath(source, IndexManager.DIAGNOSTICS_INDEX, false, false);
        File lnew = indexManager.getPath(source, IndexManager.DIAGNOSTICS_INDEX, true, false);
        if (lnew.exists()) {
            Index i = load(lnew);
            if (i != null) {
                lnew.renameTo(lprimary);
                return i;
            }
        }

        if (lprimary.exists()) {
            return load(lprimary);
        }

        return null;
    }

    private static Index load(final File src) {
        List<Entity> entities = LoadUtil.load(src, BuildDiagnostics.FORMATS, 5);
        if (entities != null) {
            Map<String, Entity> map = new HashMap<String, Entity>();
            for (Entity entity : entities) {
                map.put(entity.getName(), entity);
            }
            return new DiagnosticsIndex(src.lastModified(), map, 
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }

        return null;
    }
}
