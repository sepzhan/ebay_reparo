package com.ebay.cloud.reparo.heatmap.sensor;

import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;

public enum SENSOR{
	PSU("PSU","0x08"),
	FAN("FAN","0x04"),
	VOLTAGE("Volt","0x02"),
	TEMP("Temp","0x01"),
	HDD("HDD","0x0d"),
	CPU("CPU","0x07"),
	MEMORY("Memory","0x0c"),
	BATTERY("Battery","battery"),
	PWR("Power","",true);
	
	private String name;
	private String code;
	private Boolean skipAlert=false;
	SENSOR(String name, String code, Boolean skipAlert){
		this.name = name;
		this.code = code;
		this.skipAlert=skipAlert;
	}

	SENSOR(String name, String code){
		this.name = name;
		this.code = code;
	}

	public String getName(){
		return this.name;
	}
	public String getCode(){
		return this.code;
	}

	public static List<String> getItemList(){
		List<String> items = new ArrayList<>();
		for(SENSOR s: SENSOR.values()){
			items.add(s.getName());
		}
		return items;
	}

	public static List<String> getAlertItemlist(){
		List<String> items = new ArrayList<>();
		for(SENSOR s: SENSOR.values()){
			if(s.skipAlert){
				continue;
			}
			items.add(s.getName());
		}
		return items;
	}

	public static List<String> getCodes(){
		List<String> codes = new ArrayList<>();
		for(SENSOR s: SENSOR.values()){
			codes.add(s.getCode());
		}
		return codes;
	}
	
	public static List<String> getFaultyTypes(){
		List<String> faultyTypes = new ArrayList<>();
		faultyTypes.add(FAULTY_TYPE.CHASSIS_ERROR.name());
		faultyTypes.add(FAULTY_TYPE.SEL_ERROR.name());
		faultyTypes.add(FAULTY_TYPE.SENSOR_STATUS_ERROR.name());
		return faultyTypes;
	}
}
