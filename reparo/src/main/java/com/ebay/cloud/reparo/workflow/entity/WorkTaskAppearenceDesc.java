package com.ebay.cloud.reparo.workflow.entity;

import java.io.Serializable;
import java.util.List;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlType;

@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "WorkTaskAppearenceDesc", propOrder = {
    "taskKey",
    "taskName",
    "upperleftX",
    "upperleftY",
    "lowerrightX",
    "lowerrightY",
    "formProperties"
})
public class WorkTaskAppearenceDesc implements Serializable{
	
	private static final long serialVersionUID = 4203504565343298474L;
	private String taskKey;
	private String taskName;
	private Integer upperleftX;
	private Integer upperleftY;
	private Integer lowerrightX;
	private Integer lowerrightY;
	
	private List<WorkTaskFormProperty> formProperties;
	
	
	public WorkTaskAppearenceDesc(String taskKey, String taskName) {
		this.taskKey = taskKey;
		this.taskName = taskName;
	}
	
	public WorkTaskAppearenceDesc(){
		
	}


	
	public String getTaskKey() {
		return taskKey;
	}


	public Integer getUpperleftX() {
		return upperleftX;
	}


	public Integer getUpperleftY() {
		return upperleftY;
	}



	public Integer getLowerrightX() {
		return lowerrightX;
	}



	public Integer getLowerrightY() {
		return lowerrightY;
	}

	
	public String getTaskName(){
		return taskName;
	}



	public void setTaskKey(String taskKey) {
		this.taskKey = taskKey;
	}



	public void setTaskName(String taskName) {
		this.taskName = taskName;
	}

	public void setUpperleftX(Integer upperleftX) {
		this.upperleftX = upperleftX;
	}



	public void setUpperleftY(Integer upperleftY) {
		this.upperleftY = upperleftY;
	}



	public void setLowerrightX(Integer lowerrightX) {
		this.lowerrightX = lowerrightX;
	}



	public void setLowerrightY(Integer lowerrightY) {
		this.lowerrightY = lowerrightY;
	}

	public List<WorkTaskFormProperty> getFormProperties() {
		return formProperties;
	}

	public void setFormProperties(List<WorkTaskFormProperty> formProperties) {
		this.formProperties = formProperties;
	}
	
}
