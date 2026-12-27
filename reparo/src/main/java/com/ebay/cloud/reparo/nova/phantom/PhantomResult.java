package com.ebay.cloud.reparo.nova.phantom;

import com.google.gson.annotations.SerializedName;

public class PhantomResult {
	
	@SerializedName("error_message")
	private String errorMessage;
	
	@SerializedName("error_code")
	private int errorCode;
	
	@SerializedName("count")
	private int count;
	
	@SerializedName("hosts")
	private String[] hosts;

	@SerializedName("is_skipped")
	private Boolean is_skipped;

	public String[] getHosts() {
		return hosts;
	}

	public void setHosts(String[] hosts) {
		this.hosts = hosts;
	}

	public String getErrorMessage() {
		return errorMessage;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

	public int getErrorCode() {
		return errorCode;
	}

	public void setErrorCode(int errorCode) {
		this.errorCode = errorCode;
	}
	
	public int getCount() {
		return count;
	}

	public void setCount(int count) {
		this.count = count;
	}

	public Boolean getIs_skipped() {
		return is_skipped;
	}

	public void setIs_skipped(Boolean is_skipped) {
		this.is_skipped = is_skipped;
	}
}
