package com.ebay.cloud.reparo.api.data;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;



@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "SwitchUplinkMap", propOrder = {
		"localPort", "distributionSwitch","distributionPort"
})
public class SwitchUplinkMap {

	
	private String localPort;
	
	private String distributionSwitch;
	
	private String distributionPort;

	public String getLocalPort() {
		return localPort;
	}

	public void setLocalPort(String localPort) {
		this.localPort = localPort;
	}

	public String getDistributionSwitch() {
		return distributionSwitch;
	}

	public void setDistributionSwitch(String distributionSwitch) {
		this.distributionSwitch = distributionSwitch;
	}

	public String getDistributionPort() {
		return distributionPort;
	}

	public void setDistributionPort(String distributionPort) {
		this.distributionPort = distributionPort;
	}
	
}
