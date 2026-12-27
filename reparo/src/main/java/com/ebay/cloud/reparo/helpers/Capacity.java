package com.ebay.cloud.reparo.helpers;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.Servers;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildIndex;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.LOG;

public class Capacity {
    
    public static void capacityOverview(final String source,
        Entity report, final String rrFilter) throws Exception {
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(source, 
            IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null || sindex.getList() == null) {
            return;
        }

        Map<String, CapacityData> map = new HashMap<String, CapacityData>();
        Map<String, CapacityData> tlamap = new HashMap<String, CapacityData>();
        Map<String, CapacityData> regionmap = new HashMap<String, CapacityData>();
        for (Entity s : sindex.getList()) {
            if (IndexManager.SERVER.equals(s.getType())) {
                String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                if (!StringUtils.isBlank(rrFilter) && !rrFilter.equals(rr)) {
                    continue;
                }

                if (!StateServerUtil.hasVMs(s) && "0".equals(s.get(StateConstants.VMCOUNT))) {
                    continue;
                }

                if (!s.contains(StateConstants.AVAILABLECAPACITY) ||
                    !s.contains(StateConstants.TOTALCAPACITY) ||
                    BuildIndex.UNKNOWN.equals(s.get(StateConstants.TOTALCAPACITY)) ||
                    BuildIndex.UNKNOWN.equals(s.get(StateConstants.AVAILABLECAPACITY))) {
                    continue;
                }
                int acapacity = 0;
                int tcapacity = 0;
                int ucapacity = 0;
                try {
                    acapacity = Integer.parseInt(s.get(StateConstants.AVAILABLECAPACITY));
                    tcapacity = Integer.parseInt(s.get(StateConstants.TOTALCAPACITY));
                    ucapacity = Integer.parseInt(s.get(StateConstants.VMCOUNT));
                } catch (Exception e) {
                    LOG.ERROR(Capacity.class, e, "Failure processing capacity: " +
                        s.get(StateConstants.AVAILABLECAPACITY) + " / " +
                        s.get(StateConstants.TOTALCAPACITY) + " / " +
                        s.get(StateConstants.VMCOUNT));
                }
                if (tcapacity <= 0) {
                    continue;
                }
                incrMap(map, rr, ucapacity, acapacity, tcapacity, s);
                String region = StateServerUtil.getRackTLA(s.get(StateConstants.RACKID));
                incrMap(regionmap, region, ucapacity, acapacity, tcapacity, s);
                incrMap(tlamap, rr + ":" + region, ucapacity, acapacity, tcapacity, s);
            }
        }

        buildCapacity(report, "Capacity", map);
        buildCapacity(report, "RegionCapacity", tlamap);
        buildCapacity(report, "RegionSummary", regionmap);
    }

    public static String getValue(Entity s, String name) {
        String value = s.get(name);
        if (StringUtils.isBlank(value) || 
            "none".equals(value)) {
            return BuildIndex.UNKNOWN;
        }
        return value;
    }

    public static void buildCapacity(Entity report, 
        final String capacity, Map<String, CapacityData> map) {

        if (map.size() == 0) {
            return;
        }

        int servers = 0;
        int vms = 0;
        int faulty = 0;
        int usedhealthy = 0;
        int usedfaulty = 0;
        int availhealthy = 0;
        int availfaulty = 0;
        int totalcapacity = 0;

        List<Entity> list = new ArrayList<Entity>();
        TreeSet<String> sorted = new TreeSet(map.keySet());
        for (String key : sorted) {
            Entity e = new Entity(Entity.DIAGNOSTICS_SERVICE, "capacity", key);
            CapacityData u = map.get(key);
            if (u.servers <= 0 || u.totalcapacity <= 0) {
                continue;
            }
            servers += u.servers;
            vms += u.vms;
            faulty += u.faulty;
            usedhealthy += u.usedhealthy;
            usedfaulty += u.usedfaulty;
            availhealthy += u.availhealthy;
            availfaulty += u.availfaulty;
            totalcapacity += u.totalcapacity;
            calcCapacity(e, u.servers, u.vms, u.faulty, u.usedhealthy, u.usedfaulty, 
                u.availhealthy, u.availfaulty, u.totalcapacity);
            list.add(e);
        }
        report.addChildren(capacity, list);
        if (servers > 0 && totalcapacity > 0) {
            Entity summary = new Entity(Entity.DIAGNOSTICS_SERVICE, "capacity", 
                capacity + "Summary");
            calcCapacity(summary, servers, vms, faulty, usedhealthy, usedfaulty, 
                availhealthy, availfaulty, totalcapacity);
            report.addChild(capacity + "Summary", summary);
        }
    }

    public static String calcPercent(int total, int num) {
        if (total <= 0 || num == 0) {
            return "0.00";
        }
        return String.format("%.2f", ((((float)num) / (float)total) * 100));
    }


    public static void calcCapacity(Entity e, int servers, int vms, int faulty, 
        int usedhealthy, int usedfaulty, int availhealthy, int availfaulty, 
        int totalcapacity) {
        int ucapPercent = Math.round((((float)usedhealthy) / (float)totalcapacity) * 100);
        int acapPercent = Math.round((((float)availhealthy) / (float)totalcapacity) * 100);
        int fcapPercent = Math.round((((float)usedfaulty + availfaulty) / (float)totalcapacity) * 100);

        // Clean up the bar graphs.
        if (ucapPercent + acapPercent + fcapPercent > 100) {
            if (acapPercent > 1) {
                acapPercent--;
            } else if (ucapPercent > 1) {
                ucapPercent--;
            } else if (fcapPercent > 1) {
                fcapPercent--;
            }
        }
        if (ucapPercent + acapPercent + fcapPercent < 100) {
            if (acapPercent > 0) {
                acapPercent++;
            } else if (ucapPercent > 0) {
                ucapPercent++;
            } else if (fcapPercent > 0) {
                fcapPercent++;
            }
        }
        e.set("servers", Integer.toString(servers));
        e.set("vms", Integer.toString(vms));
        e.set("totalcapacity", Integer.toString(totalcapacity));
        e.set("faulty", Integer.toString(faulty));
        e.set("usedhealthy", Integer.toString(usedhealthy));
        e.set("usedfaulty", Integer.toString(usedfaulty));
        e.set("availhealthy", Integer.toString(availhealthy));
        e.set("availfaulty", Integer.toString(availfaulty));
        e.set("usedPercent", Integer.toString(ucapPercent));
        e.set("availPercent", Integer.toString(acapPercent));
        e.set("faultyPercent", Integer.toString(fcapPercent));
    }

    public static void incrMap(Map<String, CapacityData> map, final String value,
        int vms, int acapacity, int tcapacity, final Entity s) {

        CapacityData u = map.get(value);
        if (u == null) {
            u = new CapacityData();
            map.put(value, u);
        }

        boolean faulty = ("Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS)) ||
            !"NORMAL".equals(s.get(StateConstants.ADMINSTATUS)));

        u.servers++;
        u.vms += vms;
        if (faulty) {
            u.faulty++;
        }
        if ((tcapacity < 0) || (acapacity < 0) || (acapacity > tcapacity)) {
            return;
        }

        int ucapacity = tcapacity - acapacity;
        u.totalcapacity += tcapacity;
        if (faulty) {
            u.faulty++;
            u.usedfaulty += ucapacity;
            u.availfaulty += acapacity;
        } else {
            u.usedhealthy += ucapacity;
            u.availhealthy += acapacity;
        }
    }

    static class CapacityData {
        int     servers;
        int     vms;
        int     faulty;
        int     usedhealthy;
        int     usedfaulty;
        int     availhealthy;
        int     availfaulty;
        int     totalcapacity;
    }
}
