package com.ebay.cloud.reparo.heatmap.power;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.payload.StorageManager;

import java.util.List;

public class PowerCache extends BaseOperationalCache implements MetricConstants {
    public PowerCache() {
        super(MetricType.POWER_METRIC);
    }

    @Override
    public Entity internalCache(Entity metric) {
        return metric;
    }

    @Override
    public List<Entity> internalBatchCache(List<Entity> metricsList) {
        return metricsList;
    }

    @Override
    public String getInfo() {
        return null;
    }

    @Override
    public boolean enabled() {
        return true;
    }
}
