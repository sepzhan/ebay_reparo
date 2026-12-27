package com.ebay.cloud.reparo.heatmap;

import java.util.List;

import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.disk.DiskMetricCache;
import com.ebay.cloud.reparo.heatmap.lom.LomCache;
import com.ebay.cloud.reparo.heatmap.power.PowerCache;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCache;

@Deprecated
public class MetricCacheFactory {


    public static BaseOperationalCache getIntance(MetricType type){
        return getIntance(type,true);
    }

    public static BaseOperationalCache getIntance(MetricType type, boolean initCache){
        switch (type) {
            case SENSOR_METRIC:
                return new SensorCache(null);
            case LOM_METRIC:
                return new LomCache();
            case DISK_METRIC:
                return new DiskMetricCache();
            case POWER_METRIC:
                return new PowerCache();
            default:
                return new SensorCache(null);
        }
    }
}
