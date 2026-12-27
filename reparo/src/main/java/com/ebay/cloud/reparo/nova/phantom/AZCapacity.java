package com.ebay.cloud.reparo.nova.phantom;

import java.util.Map;

public class AZCapacity {

    private Map<String, Integer> flavors = null;

    public AZCapacity() { }

    public Map<String, Integer> getFlavors() {
        return flavors;
    }
    public void setFlavors(Map<String, Integer> flavors) {
        this.flavors = flavors;
    }
}
