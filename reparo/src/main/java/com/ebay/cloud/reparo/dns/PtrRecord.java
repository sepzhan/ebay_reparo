package com.ebay.cloud.reparo.dns;

import org.codehaus.jackson.annotate.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class PtrRecord {
	private String recordName;
	private String resourceType;
	private String zoneName;
	private String fullyQualifiedName;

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
	public String getFullyQualifiedName() {
		return fullyQualifiedName;
	}
	public void setFullyQualifiedName(String fullyQualifiedName) {
		this.fullyQualifiedName = fullyQualifiedName;
	}
	
	public String toString(){
		StringBuilder sb = new StringBuilder();
		sb.append("Record Name: "+recordName+"\n");
		sb.append("Resource Type: "+resourceType+"\n");
		sb.append("Zone Name: "+zoneName+"\n");
		sb.append("Fully Qualified Name: "+fullyQualifiedName+"\n");
		return sb.toString();
	}
	
}
