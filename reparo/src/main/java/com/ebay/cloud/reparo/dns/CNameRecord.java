package com.ebay.cloud.reparo.dns;

import org.codehaus.jackson.annotate.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public class CNameRecord {

	public String recordName;
	
	public String resourceType;
	
	public String zoneName;
	
	public String canonicalName;
	
	@Override
	public String toString(){
		return "Record name: "+recordName+" ResourceType: "+resourceType+" Zone Name: "+zoneName+" Canonical Name: "+canonicalName;
	}
	
}
