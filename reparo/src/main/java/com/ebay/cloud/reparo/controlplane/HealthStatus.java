package com.ebay.cloud.reparo.controlplane;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.JsonNode;
import org.codehaus.jackson.map.ObjectMapper;

public class HealthStatus {
	
	private String type;
	private String boot_success_rate;
	private String msg;
	private Map<String, HealthStatus> sub;
	
	public String getType() {
		return type;
	}
	
	public void setType(String type) {
		this.type = type;
	}

	public String getMsg() {
		return msg;
	}

	public void setMsg(String msg) {
		this.msg = msg;
	}

	public Map<String, HealthStatus> getSub() {
		return sub;
	}

	public void setSub(Map<String, HealthStatus> sub) {
		this.sub = sub;
	}

	public HealthStatus updateAZHealthStatus(HealthStatus azHealthStatus, HealthStatus vpcHealthStatus, String vpc_name){
		HealthStatus newAZHStatus = azHealthStatus;
		
		newAZHStatus.getSub().put(vpc_name, vpcHealthStatus);	
		
		return newAZHStatus;
	}

	public String getBoot_success_rate() {
		return boot_success_rate;
	}

	public void setBoot_success_rate(String boot_success_rate) {
		this.boot_success_rate = boot_success_rate;
	}
	

}
