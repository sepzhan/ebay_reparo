package com.ebay.cloud.reparo.workflow.entity;

import com.ebay.cloud.reparo.api.data.Entity;
import com.fasterxml.jackson.databind.JsonNode;

public class WorkflowProjectEntity implements Comparable<WorkflowProjectEntity> {
	private String projectId;
	private String projectName;
	private String projectDesp;
	private Boolean enabled;
	private String parentId;
	private String domainId;
	private JsonNode metadata;

	public String getProjectId() {
		return projectId;
	}

	public void setProjectId(String projectId) {
		this.projectId = projectId;
	}

	public String getProjectName() {
		return projectName;
	}

	public void setProjectName(String projectName) {
		this.projectName = projectName;
	}

	public String getProjectDesp() {
		return projectDesp;
	}

	public void setProjectDesp(String projectDesp) {
		this.projectDesp = projectDesp;
	}

	public Boolean getEnabled() {
		return enabled;
	}

	public void setEnabled(Boolean enabled) {
		this.enabled = enabled;
	}

	public String getParentId() {
		return parentId;
	}

	public void setParentId(String parentId) {
		this.parentId = parentId;
	}

	public String getDomainId() {
		return domainId;
	}

	public void setDomainId(String domainId) {
		this.domainId = domainId;
	}

	@Override
	public int compareTo(WorkflowProjectEntity o) {
		return this.projectName.compareTo(o.projectName);
	}

	public Entity toEntity() {
		Entity entity = new Entity("Workflow", "Project", getProjectId());
		entity.set("id", getProjectId());
		entity.set("name", getProjectName());
		entity.set("description", getProjectDesp());
		if (getEnabled() != null) {
			entity.set("enabled", getEnabled().toString());
		}
		entity.set("parentId", getParentId());
		entity.set("domainId", getDomainId());
		return entity;
	}

	public JsonNode getMetadata() {
		return metadata;
	}

	public void setMetadata(JsonNode metadata) {
		this.metadata = metadata;
	}
}
