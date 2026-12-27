package com.ebay.cloud.reparo.heatmap.sensor.interpreter;

import com.ebay.cloud.reparo.db.mongo.data.PowerConsumptionState;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

import java.util.List;
import java.util.Map;

public class SdrTypeInterpreter extends AbstractSensorInterpreter {
    private static String POWER_CONSUMPTION_PATTERN="Pwr Consumption.*";

    public SdrTypeInterpreter() {
        super(SENSOR.PWR);
    }
    /**
     * Pwr Consumption  | 77h | ok  |  7.1 | 252 Watts
     * Input Current    | B4h | ok  | 21.96 | 18 Amps
     *
     * */

    @Override
    public void interpretSensorValue(String checkResult, String checkDate, Map<String, List<SensorCollector.SensorData>> filterComponentsMap, String sku) {
        if(checkResult.startsWith("Error")||checkResult.startsWith("No response from Local IPMI Tool :")){
            return ;
        }
        String[] resultList = checkResult.split("\\n");
        float currentValue=0;
        for(String item : resultList){
            if(StringUtils.isBlank(item)){continue;}
            String[] subitems = item.split("\\|");
            String key = subitems[0].trim();
            LOG.INFO(this,"Key : "+key);
            LOG.INFO(this,"value : "+subitems[4]);

            if(key.matches(POWER_CONSUMPTION_PATTERN)){
                String value = subitems[4];
                value = value.replaceAll("Watts","");
                currentValue = Float.parseFloat(value);
            }
        }
        SensorCollector.SensorData sData = new SensorCollector.SensorData(this.sensor.getName(), this.sensor.getName(), String.valueOf(currentValue), PowerConsumptionState.OK);
        sData.setCollectTime(checkDate);
        collectSensors(this.sensor.getName(), sData, filterComponentsMap);
    }
}
