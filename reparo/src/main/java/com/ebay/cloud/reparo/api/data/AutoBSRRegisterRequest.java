package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

import org.apache.commons.lang3.StringUtils;

@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "AutoBSRRegisterRequest", propOrder = {
    "ticketid", "profile","reservedResource","resourceCapability", "bootstrapPassCriteria"
})

public class AutoBSRRegisterRequest {

    public AutoBSRRegisterRequest(){}
    
    @XmlElement(required=true)
    public String ticketid;
    
    @XmlElement(required=true)
    public String profile;
    @XmlElement(required=true)
    public String reservedResource;
    
    public String resourceCapability;
    public String bootstrapPassCriteria;
    
	public String getTicketid() {
		return ticketid;
	}
	public void setTicketid(String ticketid) {
		this.ticketid = ticketid;
	}
	public String getProfile() {
		return profile;
	}
	public void setProfile(String profile) {
		this.profile = profile;
	}
	public String getReservedResource() {
		return reservedResource;
	}
	public void setReservedResource(String reservedResource) {
		this.reservedResource = reservedResource;
	}
	public String getResourceCapability() {
		return resourceCapability;
	}
	public void setResourceCapability(String resourceCapability) {
		this.resourceCapability = resourceCapability;
	}
	public String getBootstrapPassCriteria() {
		return bootstrapPassCriteria;
	}
	public void setBootstrapPassCriteria(String bootstrapPassCriteria) {
		this.bootstrapPassCriteria = bootstrapPassCriteria;
	}
    
	public boolean isValid(){
		if(StringUtils.isBlank(ticketid) || StringUtils.isBlank(profile) || StringUtils.isBlank(reservedResource)){
			return false;
		} else {
			return true;
		}
	}
}
