package com.ebay.cloud.reparo.workflow.entity;

import java.util.Date;

import com.ebay.cloud.reparo.api.data.Entity;

public class ModelEntity {
	private String Id;
	private String Name;
	private String key;
	private Date createTime;
	private Date lastUpdateTime;
	private Integer Version;
	private String projectId;

	public String getId() {
		return Id;
	}

	public void setId(String id) {
		Id = id;
	}

	public String getName() {
		return Name;
	}

	public void setName(String name) {
		Name = name;
	}

	public String getKey() {
		return key;
	}

	public void setKey(String key) {
		this.key = key;
	}

	public Date getCreateTime() {
		return createTime;
	}

	public void setCreateTime(Date createTime) {
		this.createTime = createTime;
	}

	public Date getLastUpdateTime() {
		return lastUpdateTime;
	}

	public void setLastUpdateTime(Date lastUpdateTime) {
		this.lastUpdateTime = lastUpdateTime;
	}

	public Integer getVersion() {
		return Version;
	}

	public void setVersion(Integer version) {
		Version = version;
	}

	public Entity toEntity() {
		Entity entity = new Entity("Workflow", "Model", getId());
		entity.set("id", getId());
		entity.set("name", getName());
		entity.set("key", getKey());
		entity.set("createTime", getCreateTime().toString());
		entity.set("lastUpdateTime", getLastUpdateTime().toString());
		entity.set("version", getVersion().toString());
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
