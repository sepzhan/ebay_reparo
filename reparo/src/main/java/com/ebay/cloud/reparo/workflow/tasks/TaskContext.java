package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Map;

import com.ebay.cloud.reparo.workflow.WorkflowEngineTask;

public interface TaskContext extends WorkflowEngineTask {
	@Override
	String getId();

	@Override
	String getName();

	@Override
	String getTaskDefinitionKey();

	@Override
	String getWorkflowDefinitionId();

	@Override
	String getWorkflowInstanceId();

	@Override
	String getExecutionId();

	@Override
	Map<String, Object> getTaskVariables();

	@Override
	String getProjectId();

	Map<String, Object> getTaskFormProperties();

	Object getTaskVariable(String variabe);

	String getTaskStringVariable(String variabe);

	Object getTaskFormProperty(String property);

	String getTaskStringFormProperty(String property);

	String getErrorMessage();
}
