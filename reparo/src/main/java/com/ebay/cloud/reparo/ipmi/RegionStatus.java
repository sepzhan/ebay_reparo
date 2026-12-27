package com.ebay.cloud.reparo.ipmi;

public class RegionStatus{
	private String regionName;
	private String location;
	private int totoal;
	private int pingableTotal;
	private int unpingableTotal;
	private float drop;
	
	
	public String getLocation() {
		return location;
	}
	public void setLocation(String location) {
		this.location = location;
	}
	public float getDrop() {
		return drop;
	}
	public void setDrop(float drop) {
		this.drop = drop;
	}
	public String getRegionName() {
		return regionName;
	}
	public void setRegionName(String regionName) {
		this.regionName = regionName;
	}
	public int getTotoal() {
		return totoal;
	}
	public void setTotoal(int totoal) {
		this.totoal = totoal;
	}
	public int getPingableTotal() {
		return pingableTotal;
	}
	public void setPingableTotal(int pingableTotal) {
		this.pingableTotal = pingableTotal;
	}
	public int getUnpingableTotal() {
		return unpingableTotal;
	}
	public void setUnpingableTotal(int unpingableTotal) {
		this.unpingableTotal = unpingableTotal;
	}

	
	
	
	
		
}
