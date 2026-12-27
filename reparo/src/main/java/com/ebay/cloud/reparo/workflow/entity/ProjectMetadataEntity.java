package com.ebay.cloud.reparo.workflow.entity;

import com.ebay.cloud.reparo.api.data.Entity;

public class ProjectMetadataEntity {

	private String projectId;
	private String key;
	private String value;
	private String desp;
	private String type;

	public String getProjectId() {
		return projectId;
	}

	public void setProjectId(String projectId) {
		this.projectId = projectId;
	}

	public String getKey() {
		return key;
	}

	public void setKey(String key) {
		this.key = key;
	}

	public String getValue() {
		return value;
	}

	public void setValue(String value) {
		this.value = value;
	}

	public String getDesp() {
		return desp;
	}

	public void setDesp(String desp) {
		this.desp = desp;
	}

	public Entity toEntity() {
		Entity entity = new Entity("Workflow", "ProjectMetadata", getProjectId());
		entity.set("projectId", getProjectId());
		entity.set("key", getKey());
		entity.set("value", getValue());
		entity.set("desp", getDesp());
		entity.set("type", getType());
		return entity;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}
}
