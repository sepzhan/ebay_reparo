package com.ebay.cloud.reparo.util;

import java.util.*;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.StringEscapeUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.EntityResponse;

public class CSVUtil {

    public static Object toEntity(EntityResponse resp) {
        StringBuilder sb = new StringBuilder();
        EntityResult res = resp.getResult();
        if ((res != null) && (res.getTotalNum() > 0) && (res.getResult() != null)) {
            List<String> columns = CSVUtil.buildColumns(res);
            CSVUtil.writeColumns(sb, columns);
            for (Entity e : res.getResult()) {
                CSVUtil.writeRow(sb, columns, e);
            }
        }

        return sb.toString();
    }
    
    public static Object toEntityCustom(EntityResponse resp) {
        StringBuilder sb = new StringBuilder();
        EntityResult res = resp.getResult();
        if ((res != null) && (res.getTotalNum() > 0) && (res.getResult() != null)) {
            List<String> columns = CSVUtil.buildColumnsCustom(res);
            CSVUtil.writeColumns(sb, columns);
            for (Entity e : res.getResult()) {
                CSVUtil.writeRow(sb, columns, e);
            }
        }

        return sb.toString();
    }
    
    protected static List<String> buildColumnsCustom(EntityResult res) {
        LinkedHashSet<String> columns = new LinkedHashSet<String>();
        // Go through the first 1000 elements to get a representative column set
        columns.add("_name");
       /* for (int i = 0; i < Math.min(res.getTotalNum(), 1000); i++) {
            Entity e = res.getResult().get(i);
            if (e != null && e.getKeys() != null) {
                for (String key : e.getKeys()) {
                    columns.add(key);
                }
            }
        }*/
        columns.add("architecture");
        columns.add("LVS");
        columns.add("SLC");
        columns.add("PHX");
        columns.add("Total Hot VMs");
        columns.add("Total VMs of the pool");
        columns.add("% of Hot VMs");
        return new ArrayList<String>(columns);
    }

    protected static List<String> buildColumns(EntityResult res) {
        TreeSet<String> columns = new TreeSet<String>();
        // Go through the first 1000 elements to get a representative column set
        for (int i = 0; i < Math.min(res.getTotalNum(), 1000); i++) {
            Entity e = res.getResult().get(i);
            if (e != null && e.getKeys() != null) {
                for (String key : e.getKeys()) {
                    columns.add(key);
                }
            }
        }
        columns.add("_name");
        columns.add("_type");
        columns.add("_service");
        return new ArrayList<String>(columns);
    }

    protected static void writeColumns(StringBuilder sb, List<String> columns) {
        for (String column : columns) {
            if (sb.length() > 0) {
                sb.append(",");
            }
            sb.append(column);
        }
        sb.append("\n");
    }

    protected static void writeRow(StringBuilder sb, List<String> columns, Entity e) {
        boolean first = true;

        for (String column : columns) {
            if (!first) {
                sb.append(",");
            } else {
                first = false;
            }

            String value = e.get(column);
            if (!StringUtils.isBlank(value)) {
                sb.append(StringEscapeUtils.escapeCsv(value));
            }
        }
        sb.append("\n");
    }
}
