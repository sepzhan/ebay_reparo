package com.ebay.cloud.reparo.heatmap.pipeline;


import java.util.ArrayList;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

public class EventAlertRecord extends EventAlert{
	
	
	public EventAlertRecord(String target, String type) {
		super(target, type, null);
		
	}

	public void addFaultyAlert(Alert alert,String faultMessage,String faultyTypes,String ctTime,String pTime,String status){
		if(null  == faultyAlerts){
			faultyAlerts = new ArrayList<>();
		}
		if(null == faultyAlertItems){
			faultyAlertItems = new ArrayList<>();
		}
		FaultyAlert faultyAlert = new FaultyAlert(alert);
		faultyAlert.setCreateTime(ctTime);
		faultyAlert.setProcessTime(pTime);
		faultyAlert.appendFaultMessage(faultMessage);
		faultyAlert.setStatus(status);
		if(StringUtils.isNotBlank(faultyTypes)){
			String faulties [] = faultyTypes.split(",");
			for(String fString : faulties){
				faultyAlert.addFaultyType(FAULTY_TYPE.valueOf(fString));
			}
		}
		String faultyAlertItem = alert.alertName();
		faultyAlertItems.add(faultyAlertItem);
		faultyAlerts.add(faultyAlert);
		
	}
	
	
	public String toJsonRecord(){
		JsonArray jsonRecord = new JsonArray();
		if(null != faultyAlerts && !faultyAlerts.isEmpty()){
			for(FaultyAlert fAlert : faultyAlerts){
				JsonObject jsonAlert = new JsonObject();
				jsonAlert.addProperty("item", fAlert.getAlert().itemName());
				jsonAlert.addProperty("faultyMessage", fAlert.getFaultyMessage());
				jsonAlert.addProperty("type", fAlert.getAlert().getType());
				jsonAlert.addProperty("status", fAlert.getStatus());
				jsonAlert.addProperty("createTime", fAlert.getCreateTime());
				jsonRecord.add(jsonAlert);
			}
		}
		if(jsonRecord.size() > 0){
			return jsonRecord.toString();
		}else{
			return null;
		}
	}
	
}
