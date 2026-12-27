package com.ebay.cloud.reparo.ipmi;

import java.io.Serializable;

public class LOMStatus implements Serializable {
	private static final long serialVersionUID = 1L;
	private String lomip;
	private String assetid;
	private String date;
	private int status;
	private int error_type;
	private String region;
	private String switchLabel;
	private String rackid;
	private boolean isLatest;
	private String healthstatus;
	private String computetype;
	private String type;
	private String az;
	private int is_warmcache;
	private int is_seedetail;
	
	
	public LOMStatus() {
		super();
		// TODO Auto-generated constructor stub
	}
	
	
	
	
	
	
	public int getIs_seedetail() {
		return is_seedetail;
	}






	public void setIs_seedetail(int is_seedetail) {
		this.is_seedetail = is_seedetail;
	}






	public int getIs_warmcache() {
		return is_warmcache;
	}






	public void setIs_warmcache(int is_warmcache) {
		this.is_warmcache = is_warmcache;
	}






	public String getAz() {
		return az;
	}





	public void setAz(String az) {
		this.az = az;
	}





	public String getType() {
		return type;
	}





	public void setType(String type) {
		this.type = type;
	}





	public String getHealthstatus() {
		return healthstatus;
	}





	public void setHealthstatus(String healthstatus) {
		this.healthstatus = healthstatus;
	}





	public String getComputetype() {
		return computetype;
	}





	public void setComputetype(String computetype) {
		this.computetype = computetype;
	}





	public boolean isLatest() {
		return isLatest;
	}




	public void setLatest(boolean isLatest) {
		this.isLatest = isLatest;
	}




	public String getRackid() {
		return rackid;
	}




	public void setRackid(String rackid) {
		this.rackid = rackid;
	}




	public String getRegion() {
		return region;
	}




	public void setRegion(String region) {
		this.region = region;
	}




	public String getSwitchLabel() {
		return switchLabel;
	}




	public void setSwitchLabel(String switchLabel) {
		this.switchLabel = switchLabel;
	}




	public String getLomip() {
		return lomip;
	}



	public void setLomip(String lomip) {
		this.lomip = lomip;
	}



	public String getAssetid() {
		return assetid;
	}



	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}



	public String getDate() {
		return date;
	}



	public void setDate(String date) {
		this.date = date;
	}



	public int getError_type() {
		return error_type;
	}



	public void setError_type(int error_type) {
		this.error_type = error_type;
	}



	public int getStatus() {
		return status;
	}
	public void setStatus(int status) {
		this.status = status;
	}
	
	
	
		
}
