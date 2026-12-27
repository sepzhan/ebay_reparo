package com.ebay.cloud.reparo.switchconfig;

import com.ebay.cloud.reparo.config.PaasContext;

public class AddDeviceRequest {

	public String device;
	
	public String deviceId;
		
	public String distributionSwitch;
	
	public String distribSwitchIp;
	
	public static String snmp_profile="Autodetect";
	
	//1 for prod switches
	public String device_class = PaasContext.getProperty("nas.network.zone","1");
	
	public String zone = PaasContext.getProperty("nas.network.zone","7");	
	
	public String bubble;
	
	public String bubbleLabel;
	
	public String text_RO;
	
	public String text_RW;
	
	public String nrServer;
	
	public String ipList;
	
	public String stage = "stage1"; //Always static for now
	
	public String zone_desc;
	
	public String pod_desc;
	
	public String pod;
	
	//this is always 1 for all switches
	public int production_level = 1;
	
	public static String go = "Add+device%28s%29";

	
	
}
