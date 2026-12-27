package com.ebay.cloud.reparo.helpers;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import com.jcraft.jsch.Logger;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.api.Servers;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildIndex;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.LOG;

public class Usage {
    
    public static void usageOverview(final String source, Entity report, final String name, 
        final String rrFilter) throws Exception {
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(source,
            IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null || sindex.getList() == null) {
            return;
        }
        Map<String, String> rackAZMap = null;                
        try {
        	rackAZMap = (HashMap<String,String>)CacheManager.getInstance().get("rackAZMap");
			if(rackAZMap==null) {
				rackAZMap = StateServer.getInstance().getRackAZMap();
				if(rackAZMap!=null && rackAZMap.size()>0) {
					CacheManager.getInstance().set("rackAZMap", rackAZMap, 3600*12);
				}
			}
			
    	}catch(Exception ignore) {}
        if(rackAZMap==null) {
        	rackAZMap = new HashMap<String, String>();
        }
        
        Map<String, UsageData> map = new HashMap<String, UsageData>();
        Map<String, UsageData> vmmap = new HashMap<String, UsageData>();
        Map<String, UsageData> tlamap = new HashMap<String, UsageData>();
        Map<String, UsageData> regionmap = new HashMap<String, UsageData>();
        for (Entity s : sindex.getList()) {
        	String region = rackAZMap.get(s.get(StateConstants.RACKID));
        	if (StringUtils.isBlank(region)) {
        		region = StateServerUtil.getRackTLA(s.get(StateConstants.RACKID));
        	}
            if (StringUtils.isBlank(region)) {
                region = "UNK";
            }            
            if ("Faulty".equals(name)) {
                if (IndexManager.ASSET.equals(s.getType())) {
                    if (!StringUtils.isBlank(rrFilter)) {
                        String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                        if (!rrFilter.equals(rr)) {
                            continue;
                        }
                    }
                    String value = getValue(s, StateConstants.ACCOUNT_LABEL);
                    boolean inuse = "Used".equalsIgnoreCase(s.get(StateConstants.STATE));
                    incrMap(map, value, inuse, s);
                    incrMap(regionmap, region, inuse, s);
                    incrMap(tlamap, value + ":" + region, inuse, s);
                }
            } else if ("WarmCache".equals(name)) {
                if (IndexManager.ASSET.equals(s.getType()) &&
                    "Free".equalsIgnoreCase(s.get(StateConstants.STATE))) {
                    String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                    if (!StringUtils.isBlank(rrFilter)) {
                        if (!rrFilter.equals(rr)) {
                            continue;
                        }
                    }
                    incrMap(map, rr, false, s);
                    incrMap(regionmap, region, false, s);
                    incrMap(tlamap, rr + ":" + region, false, s);
                }
            } else if ("VMs".equals(name)) {
                if (IndexManager.VM.equals(s.getType())) {
                    String value = getValue(s, StateConstants.ACCOUNT_LABEL);
                    incrMap(map, value, true, s);
                    incrMap(regionmap, region, true, s);
                    incrMap(tlamap, value + ":" + region, true, s);
                }
            } else if (IndexManager.SERVER.equals(s.getType())) {
                String value = getValue(s, name);
                incrMap(map, value, true, s);
                incrMap(regionmap, region, true, s);
                incrMap(tlamap, value + ":" + region, true, s);
            } else if (StateConstants.COMPUTETYPE.equals(name) && 
                IndexManager.VM.equals(s.getType())) {
                String cprofile = s.get(StateConstants.OSCOMPUTEPROFILE);
                if (!StringUtils.isBlank(cprofile) && cprofile.startsWith("http://")) {
                    cprofile = "C3-unknown";
                }
                incrMap(vmmap, cprofile, true, s);

            } else if (IndexManager.ASSET.equals(s.getType())) {
                if ("Used".equalsIgnoreCase(s.get(StateConstants.STATE))) {
                    continue;
                }
                String value;
                if (StateConstants.COMPUTETYPE.equals(name)) {
                    value = StateConstants.UNPROVISIONED;
                } else {
                    value = getValue(s, name);
                }
                incrMap(map, value, false, s);
                incrMap(regionmap, region, false, s);
                incrMap(tlamap, value + ":" + region, false, s);
            }
        }

        if ("Faulty".equals(name) || "VMs".equals(name)) {
            for (Entity s : sindex.getList()) {
                if ("Faulty".equals(name) &&
                    IndexManager.ASSET.equals(s.getType()) &&
                    "false".equals(s.get(StateConstants.PINGSTATUS)) &&
                    !"Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {

                    if (!StringUtils.isBlank(rrFilter)) {
                        String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                        if (!rrFilter.equals(rr)) {
                            continue;
                        }
                    }
                    String value = getValue(s, StateConstants.ACCOUNT_LABEL);
                    UsageData data = map.get(value);
                    if (data != null) {
                        data.down++;
                    }
                } else if ("VMs".equals(name) &&
                    IndexManager.VM.equals(s.getType()) &&
                    "false".equals(s.get(StateConstants.PINGSTATUS)) &&
                    !"Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {

                    String value = getValue(s, StateConstants.ACCOUNT_LABEL);
                    UsageData data = map.get(value);
                    if (data != null) {
                        data.down++;
                    }
                }
            }
        }

        buildUsage(report, "Usage", map);
        buildUsage(report, "VMUsage", vmmap);
        buildUsage(report, "RegionUsage", tlamap);
        buildUsage(report, "RegionSummary", regionmap);
    }

    public static void usageOverviewV2(final String source, Entity report, final String name) throws Exception {
        SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(source,
                IndexManager.TYPEAHEAD_INDEX);
        if (sindex == null || sindex.getList() == null) {
            return;
        }
        Map<String, String> rackAZMap = null;
        try {
            rackAZMap = (HashMap<String,String>)CacheManager.getInstance().get("rackAZMap");
            if(rackAZMap==null) {
                rackAZMap = StateServer.getInstance().getRackAZMap();
                if(rackAZMap!=null && rackAZMap.size()>0) {
                    CacheManager.getInstance().set("rackAZMap", rackAZMap, 3600*12);
                }
            }

        }catch(Exception ignore) {}
        if(rackAZMap==null) {
            rackAZMap = new HashMap<String, String>();
        }

        Map<String, UsageDataV2> tlamap = new HashMap<String, UsageDataV2>();
        Map<String, UsageDataV2> regionmap = new HashMap<String, UsageDataV2>();
        for (Entity s : sindex.getList()) {
            String region = rackAZMap.get(s.get(StateConstants.RACKID));
            if (StringUtils.isBlank(region)) {
                region = StateServerUtil.getRackTLA(s.get(StateConstants.RACKID));
            }
            if (StringUtils.isBlank(region)) {
                region = "UNK";
            }
            if ("WarmCache".equals(name)) {
                if (IndexManager.ASSET.equals(s.getType()) &&
                            "WarmCache".equalsIgnoreCase(s.get(StateConstants.CAPACITY_STATE))) {
                    String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                    incrMapV2(regionmap, region, s);
                    incrMapV2(tlamap, rr + ":" + region, s);
                }
            }
            else if ("ColdCache".equals(name)) {
                if (IndexManager.ASSET.equals(s.getType()) &&
                            "ColdCache".equalsIgnoreCase(s.get(StateConstants.CAPACITY_STATE))
                ) {
                    String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                    incrMapV2(regionmap, region, s);
                    incrMapV2(tlamap, rr + ":" + region, s);
                }
            }
            else if ("Provisioned".equals(name)) {
                if (IndexManager.ASSET.equals(s.getType()) &&
                        "Provisioned".equalsIgnoreCase(s.get(StateConstants.CAPACITY_STATE))) {
                    String rr = getValue(s, StateConstants.RESERVED_RESOURCE);
                    incrMapV2(regionmap, region, s);
                    incrMapV2(tlamap, rr + ":" + region, s);
                }
            }
            else {
                if (IndexManager.ASSET.equals(s.getType())) {
                    String value = getValue(s, name);
                    incrMapV2(regionmap, region, s);
                    incrMapV2(tlamap, value + ":" + region, s);
                }
            }
        }

        buildUsageV2(report, "RegionUsage", tlamap);
        buildUsageV2(report, "RegionSummary", regionmap);
    }

    public static String getValue(Entity s, String name) {
        String value = s.get(name);
        if (StringUtils.isBlank(value) || 
            "none".equals(value)) {
            return BuildIndex.UNKNOWN;
        }
        if (StateConstants.MANUFACTURER.equals(name)) {
            value = value.toUpperCase();
        }
        return value;
    }

    public static void buildUsage(Entity report, 
        final String usage, Map<String, UsageData> map) {

        if (map.size() == 0) {
            return;
        }

        int total = 0;
        int down = 0;
        int unprovisioned = 0;
        int unbootstrapped = 0;
        int ticketed = 0;
        int active = 0;
        int faulty = 0;
        int notnormal = 0;
        List<Entity> list = new ArrayList<Entity>();
        LOG.DEBUG(Usage.class, "Map keyset is: " + map.keySet());
        LOG.DEBUG(Usage.class, "Map keyset join: " + StringUtils.join(map.keySet(), " "));
        TreeSet<String> sorted = new TreeSet(map.keySet());
        for (String key : sorted) {
            Entity e = new Entity(Entity.DIAGNOSTICS_SERVICE, "usage", key);
            UsageData u = map.get(key);
            if (u.total <= 0) {
                continue;
            }
            total += u.total;
            down += u.down;
            unprovisioned += u.unprovisioned;
            unbootstrapped += u.unbootstrapped;
            ticketed += u.ticketed;
            active += u.active;
            faulty += u.faulty;
            notnormal += u.notnormal;
            calcUsage(e, u.total, u.down, u.unprovisioned, u.unbootstrapped, u.ticketed, 
                u.active, u.faulty, u.notnormal);
            list.add(e);
        }
        report.addChildren(usage, list);
        if (total > 0) {
            Entity summary = new Entity(Entity.DIAGNOSTICS_SERVICE, "usage", usage + "Summary");
            calcUsage(summary, total, down, unprovisioned, unbootstrapped, ticketed,
                active, faulty, notnormal);
            report.addChild(usage + "Summary", summary);
        }
    }

    public static void buildUsageV2(Entity report,
                                  final String usage, Map<String, UsageDataV2> map) {

        if (map.size() == 0) {
            return;
        }

        int total = 0;
        int faulty = 0;

        int warmCache = 0;
        int coldCache = 0;
        int active = 0;
        int notnormal = 0;
        int allocated = 0;
        int unknown = 0;
        int provisioned = 0;
        List<Entity> list = new ArrayList<Entity>();
        LOG.DEBUG(Usage.class, "Map keyset is: " + map.keySet());
        LOG.DEBUG(Usage.class, "Map keyset join: " + StringUtils.join(map.keySet(), " "));
        TreeSet<String> sorted = new TreeSet(map.keySet());
        for (String key : sorted) {
            Entity e = new Entity(Entity.DIAGNOSTICS_SERVICE, "usage", key);
            UsageDataV2 u = map.get(key);
            if (u.total <= 0) {
                continue;
            }
            total += u.total;
            unknown += u.unknown;
            allocated += u.allocated;
            active += u.active;
            warmCache += u.warmCache;
            coldCache += u.coldCache;
            faulty += u.faulty;
            notnormal += u.notnormal;
            provisioned += u.provisioned;
            calcUsageV2(e, u.total, u.unknown, u.allocated, u.active, u.faulty, u.notnormal, u.warmCache, u.coldCache,u.provisioned);
            list.add(e);
        }
        report.addChildren(usage, list);
        if (total > 0) {
            Entity summary = new Entity(Entity.DIAGNOSTICS_SERVICE, "usage", usage + "Summary");
            calcUsageV2(summary, total, unknown, allocated, active, faulty, notnormal, warmCache, coldCache,provisioned);
            report.addChild(usage + "Summary", summary);
        }
    }

    public static String calcPercent(int total, int num) {
        if (total <= 0 || num == 0) {
            return "0.00";
        }
        return String.format("%.2f", ((((float)num) / (float)total) * 100));
    }


    public static void calcUsage(Entity e, int total, int down, int unprovisioned, 
        int unbootstrapped, int ticketed, int active, int faulty, int notnormal) {
        int downPercent = Math.round((((float)down) / (float)total) * 100);
        int unprovisionedPercent = Math.round((((float)unprovisioned) / (float)total) * 100);
        int unbootstrappedPercent = Math.round((((float)unbootstrapped) / (float)total) * 100);
        int ticketedPercent = (faulty > 0) ? Math.round((((float)ticketed) / (float)faulty) * 100) : 0;
        int activePercent = Math.round((((float)active) / (float)total) * 100);
        int faultyPercent = Math.round((((float)faulty) / (float)total) * 100);
        int notnormalPercent = Math.round((((float)notnormal) / (float)total) * 100);

        // Clean up the bar graphs.
        if (activePercent + unprovisionedPercent + faultyPercent + notnormalPercent > 100) {
            if (activePercent > 1) {
                activePercent--;
            } else if (notnormalPercent > 1) {
                notnormalPercent--;
            } else if (faultyPercent > 1) {
                faultyPercent--;
            } else if (unprovisionedPercent > 1) {
                unprovisionedPercent--;
            }
        }
        if (activePercent + unprovisionedPercent + faultyPercent + notnormalPercent < 100) {
            if (activePercent > 0) {
                activePercent++;
            } else if (notnormalPercent > 0) {
                notnormalPercent++;
            } else if (faultyPercent > 0) {
                faultyPercent++;
            } else if (unprovisionedPercent > 0) {
                unprovisionedPercent++;
            }
        }
        e.set("total", Integer.toString(total));
        e.set("down", Integer.toString(down));
        e.set("downPercent", Integer.toString(downPercent));
        e.set("unprovisioned", Integer.toString(unprovisioned));
        e.set("unprovisionedPercent", Integer.toString(unprovisionedPercent));
        e.set("unbootstrapped", Integer.toString(unbootstrapped));
        e.set("unbootstrappedPercent", Integer.toString(unbootstrappedPercent));
        e.set("ticketed", Integer.toString(ticketed));
        e.set("ticketedPercent", Integer.toString(ticketedPercent));
        e.set("active", Integer.toString(active));
        e.set("activePercent", Integer.toString(activePercent));
        e.set("faulty", Integer.toString(faulty));
        e.set("faultyPercent", Integer.toString(faultyPercent));
        e.set("faultyPercentDetails", calcPercent(total, faulty));
        e.set("notnormal", Integer.toString(notnormal));
        e.set("notnormalPercent", Integer.toString(notnormalPercent));
    }

    public static void calcUsageV2(Entity e, int total, int unknown, int allocated, int active, int faulty, int notnormal, int warmCache, int coldCache, int provisioned) {
        e.set("total", Integer.toString(total));
        e.set("faulty", Integer.toString(faulty));
        e.set("warmCache", Integer.toString(warmCache));
        e.set("coldCache", Integer.toString(coldCache));
        e.set("allocated", Integer.toString(allocated));
        e.set("active", Integer.toString(active));
        e.set("notnormal", Integer.toString(notnormal));
        e.set("unknown", Integer.toString(unknown));
        e.set("provisioned", Integer.toString(provisioned));
    }

    public static void incrMap(Map<String, UsageData> map, final String value,
        boolean inuse, final Entity s) {
        UsageData u = map.get(value);
        if (u == null) {
            u = new UsageData();
            map.put(value, u);
        }

        u.total++;
        if ("Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {
            u.faulty++;
            if (s.contains(StateConstants.TICKET)) {
                u.ticketed++;
            }
        } else if (StringUtils.isNotBlank(s.get(StateConstants.ADMINSTATUS)) && 
            !"NORMAL".equals(s.get(StateConstants.ADMINSTATUS))) {
            u.notnormal++;
        } else if (inuse) {
            u.active++;
        } else {
            u.unprovisioned++;
        }

        if (StringUtils.isBlank(s.get(StateConstants.FAULTDOMAIN)) || 
            "none".equals(s.get(StateConstants.FAULTDOMAIN)) ||
            BuildIndex.UNKNOWN.equals(s.get(StateConstants.FAULTDOMAIN))) {
            u.unbootstrapped++;
        }
    }

    public static void incrMapV2(Map<String, UsageDataV2> map, final String value, final Entity s) {
        UsageDataV2 u = map.get(value);
        if (u == null) {
            u = new UsageDataV2();
            map.put(value, u);
        }

        u.total++;
        String capacityState = s.get(StateConstants.CAPACITY_STATE);
        if ("Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {
            u.faulty++;
        } else if (StringUtils.isNotBlank(capacityState) && !("N/A".equalsIgnoreCase(capacityState))) {
            if (capacityState.equalsIgnoreCase("WarmCache")){
                u.warmCache++;
            }
            else if (capacityState.equalsIgnoreCase("ColdCache")){
                u.coldCache++;
            }
            else if (capacityState.equalsIgnoreCase("Provisioned")){
                u.provisioned++;
                String adminStatus = s.get(StateConstants.ADMINSTATUS);
                if ("NORMAL".equals(adminStatus)) {
                    u.active++;
                } else {
                    u.notnormal++;
                }
            }
            else if (capacityState.equalsIgnoreCase("Allocated")){
                u.allocated++;
            }
            else {
                u.unknown++;
                LOG.ERROR(Usage.class, "Unknown capacity state found: " + capacityState + " for entity: " + s.getName());
            }
        } else {
            u.unknown++;
            LOG.ERROR(Usage.class, "No capacity state found: " + capacityState + " for entity: " + s.getName());
        }

    }

    static class UsageData {
        int     total;
        int     unprovisioned;
        int     unbootstrapped;
        int     ticketed;
        int     down;
        int     active;
        int     faulty;
        int     notnormal;
    }

    static class UsageDataV2 {
        int     total;
        int     unknown;
        int     allocated;
        int     active;
        int     faulty;
        int     notnormal;
        int     warmCache;
        int     coldCache;
        int     provisioned;
    }
}
