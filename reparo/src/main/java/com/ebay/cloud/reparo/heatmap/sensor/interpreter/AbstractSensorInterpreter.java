package com.ebay.cloud.reparo.heatmap.sensor.interpreter;

import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.power.PWRCommand;
import org.apache.commons.lang.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public abstract class AbstractSensorInterpreter {

    protected SENSOR sensor;

    public AbstractSensorInterpreter(SENSOR sensor){
        this.sensor = sensor;
    }

    public abstract void interpretSensorValue(String checkResult, String checkDate,Map<String, List<SensorCollector.SensorData>> filterComponentsMap, String sku);

    protected void collectSensors(String key, SensorCollector.SensorData sensorData, Map<String, List<SensorCollector.SensorData>> filterComponentsMap){
        if(StringUtils.isBlank(key)) return;
        List<SensorCollector.SensorData> sensorDatas = null;
        if(filterComponentsMap.containsKey(key)){
            sensorDatas = filterComponentsMap.get(key);
        }else{
            sensorDatas = new ArrayList<>();
        }
        sensorDatas.add(sensorData);
        filterComponentsMap.put(key, sensorDatas);
    }

    public static AbstractSensorInterpreter getPowerInterpreter(PWRCommand pwrCommand) {
        AbstractSensorInterpreter interpreter = null;
        switch (pwrCommand) {
            case SDR_ENTITY:
                interpreter = new SdrEntityInterpreter();
                break;
            case DCMI:
                interpreter = new DcmiPowerReadingInterpreter();
                break;
            case SDR_TYPE:
                interpreter = new SdrTypeInterpreter();
                break;
        }
        return interpreter;

    }

    public static AbstractSensorInterpreter getInterpreter(SENSOR sensor, String sku) {
        AbstractSensorInterpreter interpreter = null;
        switch (sensor) {
            case PWR:
                PWRCommand pwrCommand = PWRCommand.CommandMapper.getCommandBySku(sku);
                interpreter = getPowerInterpreter(pwrCommand);
                break;
            default:
                interpreter = new DefaultSensorInterpreter(sensor);
                break;

        }
        return interpreter;
    }
}
