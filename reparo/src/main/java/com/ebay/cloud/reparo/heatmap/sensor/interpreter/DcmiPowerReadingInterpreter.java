package com.ebay.cloud.reparo.heatmap.sensor.interpreter;

import com.ebay.cloud.reparo.db.mongo.data.PowerConsumptionState;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import org.apache.commons.lang.StringUtils;

import java.util.List;
import java.util.Map;

public class DcmiPowerReadingInterpreter extends AbstractSensorInterpreter {

    private static String POWER_CONSUMPTION_KEY="Instantaneous power reading.*";
    private static String POWER_READING_STATE_KEY="Power reading state is.*";
    public static String POWER_READING_DEACTIVATED="deactivated";

    public DcmiPowerReadingInterpreter() {
        super(SENSOR.PWR);
    }

    /**
     * Instantaneous power reading:                   250 Watts
     *     Minimum during sampling period:                245 Watts
     *     Maximum during sampling period:                292 Watts
     *     Average power reading over sample period:      253 Watts
     *     IPMI timestamp:                           Tue Sep  4 08:35:46 2018
     *     Sampling period:                          00300000 Milliseconds
     *     Power reading state is:                   activated
     *
     * */

    @Override
    public void interpretSensorValue(String checkResult, String checkDate, Map<String, List<SensorCollector.SensorData>> filterComponentsMap, String sku) {
        if(checkResult.startsWith("Error")||checkResult.startsWith("No response from Local IPMI Tool :")){
            return ;
        }
        String[] resultList = checkResult.split("\\n");
        float currentConsumption = 0;
        String currentStatus = PowerConsumptionState.OK;
        for(String item : resultList){
            if(StringUtils.isBlank(item)){continue;}
            String[] subitems = item.split(":");
            String key = subitems[0].trim();

            if(key.matches(POWER_READING_STATE_KEY)){
                String value = subitems[1];
                value = value.trim();
                if(StringUtils.equalsIgnoreCase(POWER_READING_DEACTIVATED,value)){
                    currentStatus = value;
                }
            }

            if(key.matches(POWER_CONSUMPTION_KEY)){
                String value = subitems[1];
                value = value.replaceAll("Watts","");
                currentConsumption = Float.parseFloat(value);
            }
        }


        SensorCollector.SensorData sData = new SensorCollector.SensorData(this.sensor.getName(), this.sensor.getName(), String.valueOf(currentConsumption), currentStatus);
        sData.setCollectTime(checkDate);
        collectSensors(this.sensor.getName(), sData, filterComponentsMap);
    }
}
