package com.ebay.cloud.reparo.heatmap.sensor.interpreter;

import com.ebay.cloud.reparo.db.mongo.data.PowerConsumptionState;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import org.apache.commons.lang.StringUtils;

import java.util.List;
import java.util.Map;

public class SdrEntityInterpreter extends AbstractSensorInterpreter {
    private static String PSU_POWER_IN_PATTERN = "^PSU[0-4]_POWER_IN.*";
    private static String PSU_INPUT_PATTERN="^PSU[0-4]_Input.*";
    private static String PSU_INPUT_PATTERN_2 = "^PSU[0-4] Input.*";
    private static String PS_OUT_PATTERN="^PS [0-4] Output*";

    public SdrEntityInterpreter() {
        super(SENSOR.PWR);
    }

    /**
     * PMBUS_ALERT      | A2h | ns  | 10.18 | Event-Only
     * POWER_UNIT       | 50h | ns  | 10.16 | Event-Only
     * PSU0_CURRENT_IN  | 42h | ok  | 10.6 | 0.34 Amps
     * PSU0_CURRENT_OUT | 4Ah | ok  | 10.11 | 5.17 Amps
     * PSU0_FAN_0       | 44h | ok  | 10.8 | 4770 RPM
     * PSU0_POWER_IN    | 43h | ok  | 10.7 | 77.50 Watts
     * PSU0_POWER_OUT   | 4Bh | ok  | 10.12 | 65.10 Watts
     * PSU0_STATUS      | 41h | ok  | 10.5 |
     * PSU0_TEMP        | 45h | ok  | 10.9 | 32 degrees C
     * PSU1_CURRENT_IN  | 3Bh | ok  | 10.6 | 0.38 Amps
     * PSU1_CURRENT_OUT | 47h | ok  | 10.11 | 6.11 Amps
     * PSU1_FAN_0       | 3Dh | ok  | 10.8 | 5040 RPM
     * PSU1_POWER_IN    | 3Ch | ok  | 10.7 | 83.70 Watts
     * PSU1_POWER_OUT   | 48h | ok  | 10.12 | 74.40 Watts
     * PSU1_STATUS      | 3Ah | ok  | 10.5 |
     * PSU1_TEMP        | 3Eh | ok  | 10.9 | 34 degrees C
     * PSU_VOLTAGE_OUT  | 46h | ok  | 10.10 | 12.18 Volts
     * PSU_REDUNDANCY   | 51h | ns  | 10.17 | Event-Only
     *
     *
     * ------------------------------------------------------
     *
     * Temp_PSU1        | 67h | ok  | 10.1 | 43 degrees C
     * Temp_PSU2        | 68h | ok  | 10.2 | 49 degrees C
     * Fan_PSU1         | CCh | ok  | 10.1 | 13500 RPM
     * Fan_PSU2         | CDh | ok  | 10.2 | 13750 RPM
     * PSU1_Status      | DEh | ok  | 10.1 | Presence detected
     * PSU2_Status      | DFh | ok  | 10.2 | Presence detected
     * PSU1_Input       | E2h | ok  | 10.1 | 119 Watts
     * PSU2_Input       | E3h | ok  | 10.2 | 112 Watts
     *
     * ------------------------------------------------------
     * PSU1 Input       | E2h | ok  | 10.1 | 378 % Watts
     * PSU2 Input       | E3h | ok  | 10.2 | 336 % Watts
     * PSU1 Status      | E0h | ok  | 10.1 | Presence detected
     * PSU2 Status      | E1h | ok  | 10.2 | Presence detected
     *
     *
     * ------------------------------------------------------
     *  Power Supply 1   | 32h | ok  | 10.1 | Presence detected
     * PS 1 Output      | 3Ah | ok  | 10.1 | 445 Watts
     * Power Supply 2   | 33h | ok  | 10.2 | Presence detected
     * PS 2 Output      | 3Bh | ok  | 10.2 | 450 Watts
     *
     *
     *
     * -------------------------------------------------------
     * PSU1 Input       | E2h | ns  | 10.1 | No Reading
     * PSU2 Input       | E3h | ns  | 10.2 | No Reading
     * PSU1 Status      | E0h | ok  | 10.1 | Presence detected
     * PSU2 Status      | E1h | ok  | 10.2 | Presence detected
     *
     * */

    @Override
    public void interpretSensorValue(String checkResult, String checkDate, Map<String, List<SensorCollector.SensorData>> filterComponentsMap, String sku) {
        // check if is reading timeout
        if(checkResult.startsWith("Error")||checkResult.startsWith("No response from Local IPMI Tool :")){
            return;
        }
        String[] resultList = checkResult.split("\\n");
        float currentConsumption=0;
        for(String item : resultList){
            if(StringUtils.isBlank(item)){continue;}

            String[] subItems = item.split("\\|");
            String title = subItems[0].trim();
            if(title.matches(PSU_POWER_IN_PATTERN)||title.matches(PSU_INPUT_PATTERN)||
                title.matches( PSU_INPUT_PATTERN_2)||title.matches(PS_OUT_PATTERN)){
                String value = subItems[4];
                value = value.replaceAll("Watts","");
                value = value.replaceAll("%","");
                float power=0;
                try{
                    power = Float.parseFloat(value);
                }catch (NumberFormatException e){
                    //ignore
                }
                currentConsumption+=power;
            }
        }
        SensorCollector.SensorData sData = new SensorCollector.SensorData(this.sensor.getName(), this.sensor.getName(), String.valueOf(currentConsumption), PowerConsumptionState.OK);
        sData.setCollectTime(checkDate);
        collectSensors(this.sensor.getName(), sData, filterComponentsMap);

    }
}
