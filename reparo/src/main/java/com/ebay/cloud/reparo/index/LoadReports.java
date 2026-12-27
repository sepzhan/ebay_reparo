package com.ebay.cloud.reparo.index;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.zip.GZIPInputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Load the reports index.
*/
public class LoadReports {

    public static Index load(IndexManager indexManager, final String source) {
        File rprimary = indexManager.getPath(source, IndexManager.REPORTS_INDEX, false, false);
        File rnew = indexManager.getPath(source, IndexManager.REPORTS_INDEX, true, false);
        if (rnew.exists()) {
            Index i = load(rnew);
            if (i != null) {
                rnew.renameTo(rprimary);
                return i;
            }
        }

        if (rprimary.exists()) {
            return load(rprimary);
        }

        return null;
    }

    private static Index load(final File src) {
        List<Entity> reports = LoadUtil.load(src, BuildReports.FORMATS, 12);
        if (reports != null) {
            return new ReportsIndex(src.lastModified(), reports,
                src.getName() + " indexed " + DateUtil.format(src.lastModified()));
        }

        return null;
    }
}
