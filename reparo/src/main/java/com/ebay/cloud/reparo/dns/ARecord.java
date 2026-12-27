package com.ebay.cloud.reparo.dns;

import org.codehaus.jackson.annotate.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class ARecord {
	private String recordName;
	private String resourceType;
	private String zoneName;
	private String[] ipAddresses;
	
	public String getRecordName() {
		return recordName;
	}
	public void setRecordName(String recordName) {
		this.recordName = recordName;
	}
	public String getResourceType() {
		return resourceType;
	}
	public void setResourceType(String resourceType) {
		this.resourceType = resourceType;
	}
	public String getZoneName() {
		return zoneName;
	}
	public void setZoneName(String zoneName) {
		this.zoneName = zoneName;
	}
	public String[] getIpAddresses() {
		return ipAddresses;
	}
	public void setIpAddresses(String[] ipAddresses) {
		this.ipAddresses = ipAddresses;
	}
	public String toString(){
		StringBuilder sb = new StringBuilder();
		sb.append("Record Name: "+recordName+"\n");
		sb.append("Resource Type: "+resourceType+"\n");
		sb.append("Zone Name: "+zoneName+"\n");
		sb.append("IP Addresses: "+ipAddresses+"\n");
		return sb.toString();
		
	}
}
