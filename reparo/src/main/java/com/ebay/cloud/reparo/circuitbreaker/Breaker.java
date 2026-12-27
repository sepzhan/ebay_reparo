package com.ebay.cloud.reparo.circuitbreaker;

import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.circuitbreaker.factor.FactorManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.map.IMap;

public class Breaker {
    FactorManager factorManager = FactorManager.getInstance();
    private final IMap<String, Double> hazeCacheReimage = CacheManager.getInstance().getMap(CacheManager.CACHE_CIRCUIT_BREAKER_REIMAGE);
    private final double NORESULT = 1.0;
    private final double reimageThreshold = PaasContext.getFloatProperty("circuit.breaker.reimage.threshold",
            (float) 0.6);
    private boolean initialized = false;

    private static class Instance {
        private static final Breaker INSTANCE = new Breaker();
    }

    public enum BreakerType {
        REIMAGE
    };

    public static Breaker getInstance() {
        return Instance.INSTANCE;
    }

    public synchronized boolean initialize() throws Exception{
        if(!initialized) {
            try {
                initialized = true;
            } catch (Exception e) {
                throw e;
            }
        }
        return initialized;
    }

    private Breaker() {
        try {
            initialize();
        } catch (Exception e) {
            LOG.ERROR(this, e, "Initalize breaker failue.");
        }
    }

    public boolean isBreak(String type, String key) {
        if (BreakerType.REIMAGE.toString().equalsIgnoreCase(type)) {
            double score = getScore(type, key);
            if (score < reimageThreshold) {
                LOG.INFO(this, "reimage az " + key + "score is " + score + ". It is lower than " + reimageThreshold);
                return true;
            }
        }
        return false;
    }
    
    public boolean isBreakByAssetId(String type, String assetId) {
        String key = "";
        if (BreakerType.REIMAGE.toString().equalsIgnoreCase(type)) {
             key = assetid2reimageKey(assetId);
             LOG.DEBUG(this, "asset " + assetId + " to key is " + key);
        }
        return isBreak(type, key);
    }

    public boolean needBreak(String assetid, FaultReport report) {
        String hw = report.getHWFaults();
        if ("PING".equalsIgnoreCase(hw)) {
            LOG.INFO(this, "Asset " + assetid + "only has PING issue");
            String key = assetid2reimageKey(assetid);
            return isBreak(BreakerType.REIMAGE.toString(), key);
        }
        return false;
    }

    private String assetid2reimageKey(String assetid) {
        String az = "";
        try {
            EntityResult policyGroups = StateServer.getInstance().getPolicyGroupFromSubnetByAssetId(assetid);
            if (null != policyGroups && policyGroups.getTotalNum() > 0) {
                LOG.INFO(this, "get policy group");
                for (Entity entity : policyGroups.getResult()) {
                    String spc = SPCCommonService.spcEndpoint(entity);
                    if (StringUtils.isNotBlank(spc)) {
                        LOG.DEBUG(this, "asset: " + assetid + " spc: " + spc);
                        String splits[] = spc.split("\\.");

                        if (splits.length == 6) {
                            if (StringUtils.containsIgnoreCase(spc, "qa")) {
                                az = splits[2] + "_qa";
                            } else if (StringUtils.containsIgnoreCase(spc, "eaz")) {
                                az = splits[3] + "_eaz";
                            } else {
                                az = splits[2];
                            }
                        } else {
                            if (StringUtils.containsIgnoreCase(spc, "rnoaz")) {
                                az = splits[0].replaceAll("spc", "");
                            } else if(StringUtils.containsIgnoreCase(spc, "lvsaz")) {
                                az = splits[0].replaceAll("spc", "");
                            } else {
                                az = splits[2];
                            }

                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Parse asset " + assetid + " failed " + e);
        }
        return az;
    }

    public Map<String, Double> calcuate() {
        Map<String, Double> map = factorManager.calculate();
        try {
            hazeCacheReimage.clear();
            hazeCacheReimage.putAll(map);
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during update cache " + e);
        }
        return map;
    }
    
    public double getScoreByAssetid(String type, String assetId) {
        String key = "";
        if (BreakerType.REIMAGE.toString().equalsIgnoreCase(type)) {
             key = assetid2reimageKey(assetId);
             LOG.DEBUG(this, "asset " + assetId + " to key is " + key);
        }
        return getScore(type, key);
    }

    public double getScore(String type, String key) {
        try {
            if (BreakerType.REIMAGE.toString().equalsIgnoreCase(type)) {
                if (hazeCacheReimage.containsKey(key)) {
                    return hazeCacheReimage.get(key);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during get score " + e);
        }
        return NORESULT;
    }
    
    public Map<String, Double> getScores(String type) {
        try {
            return hazeCacheReimage;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during get score " + e);
        }
        return new HashMap<String, Double>();
    }
}
