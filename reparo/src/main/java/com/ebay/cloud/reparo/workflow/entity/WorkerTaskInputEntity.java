package com.ebay.cloud.reparo.workflow.entity;

public class WorkerTaskInputEntity {
	private String name;
	private String type;
	private Boolean required;
	private String description;
	private String defaultValue;
	private Integer workTaskId;

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}

	public Boolean getRequired() {
		return required;
	}

	public void setRequired(Boolean required) {
		this.required = required;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Integer getWorkTaskId() {
		return workTaskId;
	}

	public void setWorkTaskId(Integer workTaskId) {
		this.workTaskId = workTaskId;
	}

	public String getDefaultValue() {
		return defaultValue;
	}

	public void setDefaultValue(String defaultValue) {
		this.defaultValue = defaultValue;
	}
}

