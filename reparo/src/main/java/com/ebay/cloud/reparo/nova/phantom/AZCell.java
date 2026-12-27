package com.ebay.cloud.reparo.nova.phantom;

import java.util.HashMap;
import java.util.Map;

public class AZCell {

    private int total_disabled_hypervisors;
    private int total_hypervisors;
    private int warmcache_highmem_count;
    private int warmcache_std_count;
    private String name;
    private String az;
    private String nova_endpoint;
    private AZCapacity capacity;

    public AZCell() { }

    public String getName() {
        return name;
    }
    public void setName(String name) {
        this.name = name;
    }

    public String getAZ() {
        return az;
    }
    public void setAZ(String az) {
        this.az = az;
    }

    public String getNovaEndpoint() {
        return nova_endpoint;
    }
    public int getTotalDisabledHypervisors() {
        return total_disabled_hypervisors;
    }
    public int getTotalHypervisors() {
        return total_hypervisors;
    }
    public int getWarmCacheHighmem() {
        return warmcache_highmem_count;
    }
    public int getWarmCacheStd() {
        return warmcache_std_count;
    }

    public Map<String, Integer> getCapacity() {
        if (capacity != null) {
            return capacity.getFlavors();
        }
        return null;
    }
}
