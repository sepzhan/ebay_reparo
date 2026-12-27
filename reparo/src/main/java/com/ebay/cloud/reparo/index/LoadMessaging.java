package com.ebay.cloud.reparo.index;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.util.List;
import java.util.zip.GZIPInputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load the index for Messaging into a list (optimize later for hashmap?)
*/
public class LoadMessaging {

    public static Index load(IndexManager indexManager, final String source) {
        File mprimary = indexManager.getPath(source, IndexManager.MESSAGING_INDEX, false, false);
        File mnew = indexManager.getPath(source, IndexManager.MESSAGING_INDEX, true, false);
        if (mnew.exists()) {
            Index i = load(mnew);
            if (i != null) {
                mnew.renameTo(mprimary);
                return i;
            }
        }

        if (mprimary.exists()) {
            return load(mprimary);
        }

        return null;
    }

    private static Index load(final File src) {
        List<Entity> entities = LoadUtil.load(src, BuildMessaging.FORMATS, 3);
        if (entities != null) {
            return new MessagingIndex(src.lastModified(), entities, 
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }

        return null;
    }
}
