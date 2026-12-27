package com.ebay.cloud.reparo.heatmap.sensor;

import java.util.Map;

import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.google.gson.JsonArray;

public class SensorAlert extends Alert{
	
	/**
	 * record the alerted sensors
	 */
	private JsonArray alertedSensors = new JsonArray();
	
	public SensorAlert(String target,String item) {
		super(target,MetricType.SENSOR_METRIC.getType(),item);
	}
	
	public void setAlertedSensors(JsonArray alertedSensors){
		this.alertedSensors = alertedSensors;
	}
	
	public JsonArray getAlertedSensors(){
		return this.alertedSensors;
	}


}
