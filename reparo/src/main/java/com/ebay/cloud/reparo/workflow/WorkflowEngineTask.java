package com.ebay.cloud.reparo.workflow;

import java.util.Map;

public interface WorkflowEngineTask {
	String getId();

	String getName();

	String getTaskDefinitionKey();

	String getWorkflowInstanceId();

	/**
	 * Reference to the path of execution or null if it is not related to a
	 * process instance.
	 */
	String getExecutionId();

	/**
	 * Reference to the process definition or null if it is not related to a
	 * process.
	 */
	String getWorkflowDefinitionId();
	
	String getProjectId();

	Map<String, Object> getTaskVariables();

}
