package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Map;

import com.ebay.cloud.reparo.workflow.entity.WorkflowEngineTaskEntity;

public class TaskContextImpl implements TaskContext {
	private String id;
	private String name;
	private String taskDefinitionKey;
	private String workflowDefinitionId;
	private String workflowInstanceId;
	private String executionId;
	private String projectId;

	private Boolean isCompleteInSummer;

	private Map<String, Object> taskVariables;
	private Map<String, Object> taskFormProperties;

	private String errorMessage;

	public TaskContextImpl() {
	}

	public TaskContextImpl(WorkflowEngineTaskEntity entity) {
		if (entity == null) {
			return;
		}
		this.id = entity.getId();
		this.name = entity.getName();
		this.taskDefinitionKey = entity.getTaskDefinitionKey();
		this.workflowDefinitionId = entity.getProcessDefinitionId();
		this.workflowInstanceId = entity.getProcessInstanceId();
		this.executionId = entity.getExecutionId();
		this.taskVariables = entity.getProcessVariables();
		this.isCompleteInSummer = false;
	}

	@Override
	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	@Override
	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	@Override
	public String getTaskDefinitionKey() {
		return taskDefinitionKey;
	}

	public void setTaskDefinitionKey(String taskDefinitionKey) {
		this.taskDefinitionKey = taskDefinitionKey;
	}

	@Override
	public String getWorkflowDefinitionId() {
		return workflowDefinitionId;
	}

	public void setWorkflowDefinitionId(String workflowDefinitionId) {
		this.workflowDefinitionId = workflowDefinitionId;
	}

	@Override
	public String getWorkflowInstanceId() {
		return workflowInstanceId;
	}

	public void setWorkflowInstanceId(String workflowInstanceId) {
		this.workflowInstanceId = workflowInstanceId;
	}

	@Override
	public String getExecutionId() {
		return executionId;
	}

	public void setExecutionId(String executionId) {
		this.executionId = executionId;
	}

	@Override
	public Map<String, Object> getTaskVariables() {
		return taskVariables;
	}

	public void setTaskVariables(Map<String, Object> taskVariables) {
		this.taskVariables = taskVariables;
	}

	@Override
	public Map<String, Object> getTaskFormProperties() {
		return taskFormProperties;
	}

	public void setTaskFormProperties(Map<String, Object> taskFormProperties) {
		this.taskFormProperties = taskFormProperties;
	}

	@Override
	public Object getTaskVariable(String variabe) {
		if (taskVariables != null && taskVariables.containsKey(variabe)) {
			return taskVariables.get(variabe);
		}
		return null;
	}

	@Override
	public String getTaskStringVariable(String variabe) {
		Object val = getTaskVariable(variabe);
		return val == null ? null : val.toString();
	}

	@Override
	public Object getTaskFormProperty(String property) {
		if (taskFormProperties != null && taskFormProperties.containsKey(property)) {
			return taskFormProperties.get(property);
		}
		return null;
	}

	@Override
	public String getTaskStringFormProperty(String property) {
		Object val = getTaskFormProperty(property);
		return val == null ? null : val.toString();
	}

	@Override
	public String getProjectId() {
		return projectId;
	}

	public void setProjectId(String projectId) {
		this.projectId = projectId;
	}

	@Override
	public String getErrorMessage() {
		return errorMessage;
	}

	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}

	public Boolean getCompleteInSummer() {
		return isCompleteInSummer;
	}

	public void setCompleteInSummer(Boolean completeInSummer) {
		isCompleteInSummer = completeInSummer;
	}
}
