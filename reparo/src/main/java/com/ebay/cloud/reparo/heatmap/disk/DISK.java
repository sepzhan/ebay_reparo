package com.ebay.cloud.reparo.heatmap.disk;

import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;

public enum DISK {
    RAID("raid"),SMART("smart");
	
	private String errorType;
	
	private DISK(String er){
		this.errorType = er;
	}
	
	public String getErrorType(){
		return this.errorType;
	}
	
	public static List<String> getItems(){
		List<String> items = new ArrayList<>();
		for(DISK disk : DISK.values()){
			items.add(disk.getErrorType());
		}
		return items;
	}
	
	
	public static List<String> getFaultyTypes(){
		List<String> faultyTypes = new ArrayList<>();
		faultyTypes.add(FAULTY_TYPE.DISK_ERROR.name());
		return faultyTypes;
	}
}
