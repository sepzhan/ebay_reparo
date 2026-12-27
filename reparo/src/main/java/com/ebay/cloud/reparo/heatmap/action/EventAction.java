package com.ebay.cloud.reparo.heatmap.action;

import java.sql.Date;

public class EventAction {
	private String targetid;
	private String type;
	private String item;
	private boolean status;
	private String detail;
	private Date createDate;
	

	public String getTargetid() {
		return targetid;
	}

	public void setTargetid(String targetid) {
		this.targetid = targetid;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}

	public String getItem() {
		return item;
	}

	public void setItem(String item) {
		this.item = item;
	}

	public boolean isStatus() {
		return status;
	}

	public void setStatus(boolean status) {
		this.status = status;
	}

	public String getDetail() {
		return detail;
	}

	public void setDetail(String detail) {
		this.detail = detail;
	}
	
	public void setCreateDate(Date date){
		this.createDate = date;
	}
	
	public Date getCreateDate(){
		return this.createDate;
	}

}
