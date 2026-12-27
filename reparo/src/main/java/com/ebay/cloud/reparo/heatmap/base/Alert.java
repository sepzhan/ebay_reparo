package com.ebay.cloud.reparo.heatmap.base;

import org.apache.commons.lang3.StringUtils;

public abstract class Alert {

	private String target;
	private String type;
	private String item;
	private String alertStatus;
	private String alertDate;
	
	
	public Alert(String target,String type,String item){
		this.target = target;
		this.type = type;
		this.item = item;
	}
	
	public String getType(){
		return this.type;
	}
	
	public  String alertName(){
		return getType()+"."+this.item+".needalert";
	}
	
	public  String alertStatus(){
		return this.alertStatus;
	}
	
	public  String itemName(){
		return this.item;
	}
	
	public  void setAlertStatus(String alertStatus){
		this.alertStatus = alertStatus;
	}
	
	public  boolean isAlert(){
		return StringUtils.equalsIgnoreCase(alertStatus(), "true");
	}
	
	public String getTarget(){
		return this.target;
	}

	

	

	public String getAlertDate() {
		return alertDate;
	}

	public void setAlertDate(String alertDate) {
		this.alertDate = alertDate;
	}

	@Override
	public boolean equals(Object object){
		if(object instanceof Alert){
			Alert alert = (Alert)object;
			return StringUtils.equalsIgnoreCase(alert.getTarget(), this.target) &&StringUtils.equalsIgnoreCase(alert.getType(), this.type) &&StringUtils.equalsIgnoreCase(alert.itemName(), this.item);
		}
		return false;
	}

}
