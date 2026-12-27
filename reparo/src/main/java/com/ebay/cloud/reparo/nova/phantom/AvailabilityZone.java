package com.ebay.cloud.reparo.nova.phantom;

import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.opsview.monitors.MonitorConstants;
import com.ebay.cloud.reparo.util.LOG;

public class AvailabilityZone {

    private String auth_url;
    private String name;
    private String foreman_endpoint;
    private AZCell[] cells;

    public AvailabilityZone() { }

    public Entity getEntity() {
        Entity e = new Entity(Entity.PHANTOM_SERVICE, "availabilityZone", getName());
        e.set("auth_url", getAuthURL());
        e.set("foreman_endpoint", getForemanEndpoint());

        int total_disabled_hypervisors = 0;
        int total_hypervisors = 0;
        int warmcache_highmem_count = 0;
        int warmcache_std_count = 0;
        Map<String, Integer> capacity = new HashMap<String, Integer>();
        
        if (cells != null) {
            for (AZCell cell : cells) {
                total_disabled_hypervisors += cell.getTotalDisabledHypervisors();
                total_hypervisors += cell.getTotalHypervisors();
                warmcache_highmem_count += cell.getWarmCacheHighmem();
                warmcache_std_count += cell.getWarmCacheStd();
                Map<String, Integer> c = cell.getCapacity();
                if (c != null) {
                    for (Map.Entry<String, Integer> ce : c.entrySet()) {
                        if (capacity.containsKey(ce.getKey())) {
                            Integer ival = capacity.get(ce.getKey());
                            ival += ce.getValue();
                            capacity.put(ce.getKey(), ival);
                        } else {
                            capacity.put(ce.getKey(), ce.getValue());
                        }
                    }
                }
            }
        }

        
        e.set("total_disabled_hypervisors", Integer.toString(total_disabled_hypervisors));
        e.set("total_hypervisors", Integer.toString(total_hypervisors));
        e.set("warmcache_highmem_count", Integer.toString(warmcache_highmem_count));
        e.set("warmcache_std_count", Integer.toString(warmcache_std_count));

        Map<String, Integer> fcapacity = new HashMap<String, Integer>();
        Entity centity = new Entity(Entity.PHANTOM_SERVICE, "capacity", getName());
        for (Map.Entry<String, Integer> cap : capacity.entrySet()) {
            centity.set(cap.getKey(), cap.getValue().toString());
            String key = cap.getKey();
            if (key.lastIndexOf('.') > 0) {
                key = key.substring(0, key.lastIndexOf('.'));
            }
            boolean replace = true;
            if (fcapacity.containsKey(key) &&
                fcapacity.get(key) < cap.getValue()) {
                replace = false;
            }
            if (replace) {
                fcapacity.put(key, cap.getValue());
            }
        }
        e.addChild("capacity", centity);

        calculateHealth(e, warmcache_std_count, warmcache_highmem_count, fcapacity);
        
        return e;
    }

    public void calculateHealth(Entity e, int warmcache_std_count, 
        int warmcache_highmem_count, Map<String, Integer> capacity) {
    	boolean alert = false;
    	boolean warning = false;
    	StringBuilder sb = new StringBuilder();
        if (warmcache_std_count < PaasContext.getIntProperty("phantom.warmcache.std.alert.count", 5)) {
            alert = true;
            sb.append("Standard compute cache is dangerously low!<br/>");
        } else if (warmcache_std_count < PaasContext.getIntProperty("phantom.warmcache.std.warning.count", 10)) {
            warning = true;
            sb.append("Standard compute cache is low.<br/>");
        } 

        if (warmcache_highmem_count < PaasContext.getIntProperty("phantom.warmcache.highmem.alert.count", 5)) {
            alert = true;
            sb.append("Highmem compute cache is dangerously low!<br/>");
        } else if (warmcache_highmem_count < PaasContext.getIntProperty("phantom.warmcache.highmem.warning.count", 10)) {
            warning = true;
            sb.append("Highmem compute cache is low.<br/>");
        }

        for (Map.Entry<String, Integer> cap : capacity.entrySet()) {
            if (cap.getValue() < PaasContext.getIntProperty("phantom.capacity.flavor.alert.count", 5)) {
                alert = true;
                sb.append("VM pool " + cap.getKey() + " capacity is dangerously low!<br/>");
            } else if (cap.getValue() < PaasContext.getIntProperty("phantom.capacity.flavor.warning.count", 10)) {
                warning = true;
                sb.append("VM pool " + cap.getKey() + " capacity is low.<br/>");
            }
        }

        if (!alert && !warning) {
            sb.append("Availability zone has adequate capacity.");
        }

        e.set(MonitorConstants.HEALTH_STATE, 
            alert ? OpsviewUtil.HEALTH.Alert.toString() :
                warning ? OpsviewUtil.HEALTH.Warning.toString() :
                    OpsviewUtil.HEALTH.Healthy.toString());
        e.set(MonitorConstants.HEALTH, sb.toString());
    }
    
    public String getName() {
        return name;
    }
    public void setName(String name) {
        this.name = name;
    }

    public String getForemanEndpoint() {
        return foreman_endpoint;
    }
    public void getForemanEndpoint(String foreman_endpoint) {
        this.foreman_endpoint = foreman_endpoint;
    }

    public String getAuthURL() {
        return name;
    }
    public void getAuthURL(String auth_url) {
        this.auth_url = auth_url;
    }

    public AZCell[] getCells(){
    	return cells;
    }

    public void setCells(AZCell[] azCells){
    	this.cells = azCells;

    }
}
