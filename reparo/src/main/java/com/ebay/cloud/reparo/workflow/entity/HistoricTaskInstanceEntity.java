package com.ebay.cloud.reparo.workflow.entity;

import java.util.Date;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.google.gson.Gson;

public class HistoricTaskInstanceEntity implements Comparable<HistoricTaskInstanceEntity> {
	private String Id;
	private String executionId;
	private String name;
	private String taskDefinitionKey;
	private Date startTime;
	private Long durationInMillis;
	private String deleteReason;
	private Map<String, Object> processVariables;
	private Map<String, Object> taskLocalVariables;

	public String getId() {
		return Id;
	}

	public void setId(String id) {
		Id = id;
	}

	public String getExecutionId() {
		return executionId;
	}

	public void setExecutionId(String executionId) {
		this.executionId = executionId;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getTaskDefinitionKey() {
		return taskDefinitionKey;
	}

	public void setTaskDefinitionKey(String taskDefinitionKey) {
		this.taskDefinitionKey = taskDefinitionKey;
	}

	public Date getStartTime() {
		return startTime;
	}

	public void setStartTime(Date startTime) {
		this.startTime = startTime;
	}

	public Long getDurationInMillis() {
		return durationInMillis;
	}

	public void setDurationInMillis(Long durationInMillis) {
		this.durationInMillis = durationInMillis;
	}

	public String getDeleteReason() {
		return deleteReason;
	}

	public void setDeleteReason(String deleteReason) {
		this.deleteReason = deleteReason;
	}

	public Map<String, Object> getProcessVariables() {
		return processVariables;
	}

	public void setProcessVariables(Map<String, Object> processVariables) {
		this.processVariables = processVariables;
	}

	public Map<String, Object> getTaskLocalVariables() {
		return taskLocalVariables;
	}

	public void setTaskLocalVariables(Map<String, Object> taskLocalVariables) {
		this.taskLocalVariables = taskLocalVariables;
	}

	public Entity toEntity() {
		Entity entity = new Entity("Workflow", "HistoricTaskInstance", StringUtils.defaultString(getId()));
		entity.set("id", StringUtils.defaultString(getId()));
		entity.set("executionId", StringUtils.defaultString(getExecutionId()));
		entity.set("name", StringUtils.defaultString(getName()));
		entity.set("taskDefinitionKey", StringUtils.defaultString(getTaskDefinitionKey()));
		entity.set("startTime", getStartTime().toString());

		if (getDurationInMillis() != null) {
			entity.set("durationInMillis", getDurationInMillis().toString());
		} else {
			entity.set("durationInMillis", "-1");
		}

		entity.set("deleteReason", StringUtils.defaultString(getDeleteReason()));

		if (getProcessVariables() != null && !getProcessVariables().isEmpty()) {
			entity.set("processVariables", new Gson().toJson(getProcessVariables()));
		} else {
			entity.set("processVariables", "{}");
		}

		if (getTaskLocalVariables() != null && !getTaskLocalVariables().isEmpty()) {
			entity.set("taskLocalVariables", new Gson().toJson(getTaskLocalVariables()));
		} else {
			entity.set("taskLocalVariables", "{}");
		}
		return entity;
	}

	@Override
	public int compareTo(HistoricTaskInstanceEntity o) {
		if (this.getStartTime().after(((HistoricTaskInstanceEntity) o).getStartTime())) {
			return 1;
		}
		return -1;
	}
}