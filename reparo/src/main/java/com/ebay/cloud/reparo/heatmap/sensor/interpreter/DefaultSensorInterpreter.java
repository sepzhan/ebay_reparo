package com.ebay.cloud.reparo.heatmap.sensor.interpreter;

import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.util.LOG;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

public class DefaultSensorInterpreter extends AbstractSensorInterpreter {
    public DefaultSensorInterpreter(SENSOR sensor) {
        super(sensor);
    }

    @Override
    public void interpretSensorValue(String checkResult, String checkDate, Map<String, List<SensorCollector.SensorData>> filterComponentsMap, String sku) {
        String lines[] = checkResult.split("\\n");
        //deal with dup sensor name within one sensor type
        Map<String, Integer> dupItemMap = new HashMap<>();
        if (null != lines && lines.length > 0) {
            for (String line : lines) {
                try {
                    String items[] = line.split("\\|");
                    if (null != items && items.length > 0) {
                        String sensorName = items[0].trim();
                        if(StringUtils.equalsIgnoreCase(sensorName, "Status") && StringUtils.isNotBlank(items[1])) {
                        	sensorName = sensorName + "("+items[1]+")";
                        }
                        if (dupItemMap.containsKey(sensorName)) {
                            LOG.DEBUG(this, sensorName + " : dup sensor name, add nr to make it a unique name");
                            int num = dupItemMap.get(sensorName);
                            sensorName = sensorName + " " + String.valueOf(num + 1);
                            dupItemMap.put(sensorName, num + 1);
                        } else {
                            dupItemMap.put(sensorName, 0);
                        }
                        String sensorValue = "";
                        if (items.length > 4) {
                            sensorValue = items[4].trim();
                        }
                        boolean needSetOk =false;
                        LOG.INFO(this, this.sensor.getName() + " : need check volts above 2.4 "+sensorValue+" with sku:"+sku);
                        try {
	                        if(StringUtils.equalsIgnoreCase(this.sensor.getName(), SENSOR.BATTERY.getName())) {
	                            LOG.INFO(this, sensorName + " : need check volts above 2.4 "+sensorValue+" with sku:"+sku);
	                        	if(StringUtils.isNotBlank(sensorValue)) {
	                        		sensorValue = StringUtils.removeEndIgnoreCase(sensorValue.trim(),"Volts");
	                        		float value = Float.parseFloat(sensorValue.trim());
	                        		if(value>2.4) {
	                        			needSetOk = true;
	    	                        	LOG.INFO(this, sensorName + " : detected volts above 2.4 "+sensorValue);
	                        		}
	                        	}
	                        }
                        }catch(Exception ignore) {}
                        String currentStatus = items[2].trim();
                        if(needSetOk) {
                        	currentStatus = "ok";
                        }
                        SensorCollector.SensorData sData = new SensorCollector.SensorData(this.sensor.getName(), sensorName, sensorValue, currentStatus);
                        sData.setCollectTime(checkDate);
                        collectSensors(this.sensor.getName(), sData, filterComponentsMap);
                    }
                } catch (Exception ignore) {
                    //ignore
                }
            }
        }
    }
}
