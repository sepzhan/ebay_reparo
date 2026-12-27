package com.ebay.cloud.reparo.heatmap.lom;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;

public enum LOM {

	LOM_EXIST("Exist","lom ip","no lom associated"),LOM_PING("Ping","lom ping status","lom is not pingable"),LOM_LOGIN("Login","lom login status","lom can not login"),LOM_MATCH("Match","lom valid status","lom ip not matched with current macAddress");
	
	private String statusName;
	private String errorMessage;
	private String desc;
	
	private LOM(String name,String desc,String errMsg){
		this.statusName = name;
		this.desc = desc;
		this.errorMessage = errMsg;
	}
	
	public String getStatusName(){
		return this.statusName;
	}
	
	public String getDesc(){
		return this.desc;
	}
	
	public static LOM parseLOM(String itemName){
		for(LOM item : LOM.values()){
			if(StringUtils.equalsIgnoreCase(itemName, item.getStatusName())){
				return item;
			}
		}
		return null;
	}
	public String getErrorMessage(){
		return this.errorMessage;
	}
	public static List<String> getItems(){
		List<String> items = new ArrayList<>();
		for(LOM lom_status : LOM.values()){
			items.add(lom_status.getStatusName());
		}
		return items;
	}
	
	public static List<String> getFaultyTypes(){
		List<String> faultyTypes = new ArrayList<>();
		faultyTypes.add(FAULTY_TYPE.LOM_ERROR.name());
		return faultyTypes;
	}
	
}
