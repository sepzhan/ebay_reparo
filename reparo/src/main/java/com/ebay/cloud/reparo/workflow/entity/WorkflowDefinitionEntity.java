package com.ebay.cloud.reparo.workflow.entity;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;

public class WorkflowDefinitionEntity {
	private String id;
	private String name;
	private String key;
	private String description;
	private Integer version;
	private String deploymentId;
	private JsonNode metadata;
	private String projectId;
	private String workflowDefinitionId;

	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getKey() {
		return key;
	}

	public void setKey(String key) {
		this.key = key;
	}

	public String getDescription() {
		return description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Integer getVersion() {
		return version;
	}

	public void setVersion(Integer version) {
		this.version = version;
	}

	public String getDeploymentId() {
		return deploymentId;
	}

	public void setDeploymentId(String deploymentId) {
		this.deploymentId = deploymentId;
	}

	public JsonNode getMetadata() {
		return metadata;
	}

	public void setMetadata(JsonNode metadata) {
		this.metadata = metadata;
	}

	
	public String getWorkflowDefinitionId() {
		return workflowDefinitionId;
	}

	public void setWorkflowDefinitionId(String workflowDefinitionId) {
		this.workflowDefinitionId = workflowDefinitionId;
	}

	public Entity toEntity() {
		Entity entity = new Entity("Workflow", "WorkflowDefinition", getId());
		entity.set("id", getId());
		entity.set("name", getName());
		entity.set("key", getKey());
		entity.set("description", getDescription());
		if (version != null) {
			entity.set("version", getVersion().toString());
		}
		if (StringUtils.isNotBlank(deploymentId)) {
			entity.set("deploymentId", getDeploymentId().toString());
		}
		if (metadata != null) {
			entity.set("metadata", JacksonUtil.toJSon(metadata));
		}
		entity.set("projectId", getProjectId());
		return entity;
	}

	public String getProjectId() {
		return projectId;
	}

	public void setProjectId(String projectId) {
		this.projectId = projectId;
	}
}
