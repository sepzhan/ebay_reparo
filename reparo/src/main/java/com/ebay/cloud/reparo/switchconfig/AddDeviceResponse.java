package com.ebay.cloud.reparo.switchconfig;

public class AddDeviceResponse {

	public boolean status ;
	
	public StringBuffer errors ;
	
	public AddDeviceResponse (boolean status) {
		this.status = status;
		errors = new StringBuffer();
	}
	
}
