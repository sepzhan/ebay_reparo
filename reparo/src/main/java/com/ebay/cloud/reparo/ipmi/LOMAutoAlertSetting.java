package com.ebay.cloud.reparo.ipmi;

public class LOMAutoAlertSetting{
	private int enabled;
	private int interval_days;
	private int threshold;
	public int getInterval_days() {
		return interval_days;
	}
	public void setInterval_days(int interval_days) {
		this.interval_days = interval_days;
	}
	public int getThreshold() {
		return threshold;
	}
	public void setThreshold(int threshold) {
		this.threshold = threshold;
	}
	public int getEnabled() {
		return enabled;
	}
	public void setEnabled(int enabled) {
		this.enabled = enabled;
	}
	
	
		
}
