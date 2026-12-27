package com.ebay.cloud.reparo.api.data;

import java.util.List;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;


@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "RegisterNetworkConfigTicketRequest", propOrder = {
		"traceTicketId", "rackLocation","rackProfile","switchInfo"
})

public class ConfigureTORRequest {

	@XmlElement(required=true)
	private String traceTicketId;
	
	@XmlElement(required=true)
	private String rackLocation;
	
	@XmlElement(required=true)
	private String rackProfile;
	
	private List<IndividualSwitchInfo> switchInfo;

	public String getTraceTicketId() {
		return traceTicketId;
	}

	public void setTraceTicketId(String traceTicketId) {
		this.traceTicketId = traceTicketId;
	}

	public String getRackLocation() {
		return rackLocation;
	}

	public void setRackLocation(String rackLocation) {
		this.rackLocation = rackLocation;
	}

	public String getRackProfile() {
		return rackProfile;
	}

	public void setRackProfile(String rackProfile) {
		this.rackProfile = rackProfile;
	}

	public List<IndividualSwitchInfo> getSwitchInfo() {
		return switchInfo;
	}

	public void setSwitchInfo(List<IndividualSwitchInfo> switchInfo) {
		this.switchInfo = switchInfo;
	}
}
