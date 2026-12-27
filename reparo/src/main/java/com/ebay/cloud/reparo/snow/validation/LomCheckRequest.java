package com.ebay.cloud.reparo.snow.validation;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "LomCheckRequest", propOrder = {
    "taskId", "rackProfile"
})

public class LomCheckRequest {

	public LomCheckRequest(){}

	@XmlElement(required=true)
	public String taskId;
	
	public String rackProfile;

	public String getRackProfile() {
		return rackProfile;
	}

	public void setRackProfile(String rackProfile) {
		this.rackProfile = rackProfile;
	}

	public String getTaskId() {
		return taskId;
	}

	public void setTaskId(String taskId) {
		this.taskId = taskId;
	}
	@Override
	public String toString(){
		return "Task id: "+this.taskId+" Rack Profile: "+this.rackProfile;
	}
	
}
