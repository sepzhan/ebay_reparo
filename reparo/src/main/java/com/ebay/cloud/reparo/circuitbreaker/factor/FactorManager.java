package com.ebay.cloud.reparo.circuitbreaker.factor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class FactorManager {
    private static HashSet<String> configInstances = new HashSet<>();
    private static Map<String, FactorBase> factorInstances = new HashMap<>();
    private boolean initialized = false;
    
    private static class Instance {
        private static final FactorManager INSTANCE = new FactorManager();
    }
    public static FactorManager getInstance() {
        return Instance.INSTANCE;
    }

    public synchronized boolean initialize() throws Exception {
        if (!initialized) {
            try {
                String config = PaasContext.getProperty("circuit.breaker.factor",
                        "com.ebay.cloud.reparo.circuitbreaker.factor.FactorReimage,com.ebay.cloud.reparo.circuitbreaker.factor.FactorSPC");
                if (!StringUtils.isBlank(config)) {
                    String[] configs = config.split(",");
                    for (String s : configs) {
                        configInstances.add(s.trim());
                    }
                }
                
                LOG.INFO(this, "Init FactorManager with " + configInstances);
                Class<?> clazz = null;
                FactorBase base = null;
                for (String name : configInstances) {
                    try {
                        clazz = Class.forName(name);
                        base = (FactorBase) clazz.newInstance();
                        factorInstances.put(name, base);
                    } catch (ClassNotFoundException e) {
                        LOG.WARN(this, e, "init failed with ClassNotFoundException " + name + " " + e.getMessage());
                    } catch (InstantiationException | IllegalAccessException e) {
                        LOG.WARN(this, e, "init failed with InstantiationException" + name + " " + e.getMessage());
                    } catch (Exception e) {
                        LOG.WARN(this, e, "init failed" + name + " " + e.getMessage());
                    }
                }
                LOG.INFO(this, "Init FactorManager done with factor number: " + factorInstances.size());
                initialized = true;
            } catch (Exception e) {
                throw e;
            }
        }
        return initialized;
    }

    private FactorManager(){
        try {
            initialize();
        } catch(Exception e) {
            LOG.ERROR(this, e, "Initialize factor manager failure");
        }

    }

    private Map<String, Double> merge(List<Map<String, FactorParams>> results) {
        Map<String, Double> result = new HashMap<>();
        Map<String, List<FactorParams>> elems = new HashMap<>();
        if (results == null || results.isEmpty()) {
            return result;
        }
        for (int i = 0; i < results.size(); i++) {
            Map<String, FactorParams> cur = results.get(i);
            for (String n : cur.keySet()) {
                if (elems.containsKey(n)) {
                    elems.get(n).add(cur.get(n));
                } else {
                    List<FactorParams> list = new LinkedList<FactorParams>();
                    list.add(cur.get(n));
                    elems.put(n, list);
                }
            }
        }
        for (String n : elems.keySet()) {
            Double d = 0.0;
            int sum = 0;
            for (FactorParams f : elems.get(n)) {
                sum += f.getWeight();
                d += f.getScore() * f.getWeight();
            }
            if(sum == 0) {
                d = 0.0;
            } else {
                d /= sum;
            }
            result.put(n, d);
        }
        return result;

    }

    public Map<String, Double> calculate() {

        List<Map<String, FactorParams>> results = new LinkedList<>();
        for (FactorBase f : factorInstances.values()) {
            results.add(f.calculate());
        }

        return merge(results);
    }
}
