package com.ebay.cloud.reparo.api.data;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlEnumValue;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlTransient;
import javax.xml.bind.annotation.XmlType;

@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "IndividualSwitchInfo", propOrder = {
		"switchName", "consoleSwitch","consolePort","assetTag","uplinkMap","distributionSwitch", "switchType"
})

public class IndividualSwitchInfo {

	
	private String switchName;
	
	private String consoleSwitch;
	
	private String consolePort;
	
	private String assetTag;
	
	private String distributionSwitch;
	
	private String switchType;
	
	@XmlTransient
	private SwitchStates state;
	@XmlTransient
	private String lastUpdateTs;
	
	
	private List<SwitchUplinkMap> uplinkMap;

	public String getSwitchName() {
		return switchName;
	}

	public void setSwitchName(String switchName) {
		this.switchName = switchName;
	}

	public String getConsoleSwitch() {
		return consoleSwitch;
	}

	public void setConsoleSwitch(String consoleSwitchName) {
		this.consoleSwitch = consoleSwitchName;
	}

	public String getConsolePort() {
		return consolePort;
	}

	public void setConsolePort(String consolePort) {
		this.consolePort = consolePort;
	}

	public List<SwitchUplinkMap> getUplinkMap() {
		return uplinkMap;
	}

	public void setUplinkMap(List<SwitchUplinkMap> uplinkMap) {
		this.uplinkMap = uplinkMap;
	}

	public void setAssetTag(String assetTag) {
		this.assetTag = assetTag;
	}

	public String getAssetTag() {
		return assetTag;
	}
	
	private enum SwitchStates{
		
		
		@XmlEnumValue("REGISTRATION_SUCCESSFUL")
		REGISTRATION_SUCCESSFUL,
		
		@XmlEnumValue("FLOW_INITIALIZED")
		FLOW_INITIALIZED
		
	}

	public void updateTS(){
		this.lastUpdateTs = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss.SSS").format(new Date());
	}

	public void setDistributionSwitch(String distributionSwitch) {
		this.distributionSwitch = distributionSwitch;
	}

	public String getDistributionSwitch() {
		return distributionSwitch;
	}

	public void setSwitchType(String switchType) {
		this.switchType = switchType;
	}

	public String getSwitchType() {
		return switchType;
	}
	
}
