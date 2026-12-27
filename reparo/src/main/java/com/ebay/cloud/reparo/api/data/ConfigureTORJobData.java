package com.ebay.cloud.reparo.api.data;

import com.ebay.cloud.reparo.config.PaasContext;

public class ConfigureTORJobData {

	public String consoleSwitch;
	
	public String consolePort;
	
	public String distributionSwitch;
	
	public String deviceClass;
	
	public ConfigureTORJobData(String consoleSwitch, String consolePort, String distributionSwitch, String switchType) {
		
		this.consolePort = consolePort;
		this.consoleSwitch = consoleSwitch;
		this.distributionSwitch = distributionSwitch;
		
		if (switchType != null && switchType.contains("Routed ToRS L3 Switch")) {
			this.deviceClass = PaasContext.getProperty("nas.routedl3tor.deviceid","18");
		}
		
	}
	
}
