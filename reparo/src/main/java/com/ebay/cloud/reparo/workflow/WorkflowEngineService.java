package com.ebay.cloud.reparo.workflow;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.entity.ModelEntity;
import com.ebay.cloud.reparo.workflow.entity.ProjectMetadataEntity;
import com.ebay.cloud.reparo.workflow.entity.UserProjectAndWorkflowInfo;
import com.ebay.cloud.reparo.workflow.entity.WorkTaskAppearenceDesc;
import com.ebay.cloud.reparo.workflow.entity.WorkerTaskEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowDefinitionEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowInstanceEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowProjectEntity;
import com.fasterxml.jackson.databind.node.ObjectNode;

/***
 * Workflow Engine Service providing interface to Workflow Engine
 * 
 * @author xingczhang
 *
 */
public interface WorkflowEngineService {

	// Workflow Engine
	String getWorkflowEngineHost();

	// User aggregate information
	UserProjectAndWorkflowInfo getUserProjectAndWorkflowInfo(String userName) throws Exception;

	// Workflow Definition
	List<WorkflowDefinitionEntity> getWorkflowDefinitions(String userName) throws Exception;

	WorkflowDefinitionEntity getWorkflowMetadata(String projectId, String workflowDefinitionId, String userName)
			throws Exception;

	Object getWorkflowDefDiagram(String projectId, String workflowDefinitionId, String userName) throws Exception;

	void deleteWorkflowDefinition(String projectId, String workflowDefinitionKey, String userName)
			throws RuntimeException;

	void rollbackWorkflowDefinition(String projectId, String workflowDefinitionId, String userName)
			throws RuntimeException;

	List<WorkTaskAppearenceDesc> getWorkflowDefTasksAppearenceDesc(String projectId, String workflowDefinitionKey,
			String userName) throws IOException;

	// Model
	List<ModelEntity> getModels(String userName);

	String createModel(String projectId, String name, String description, String userName, String jsonNode);

	String deployModel(String projectId, String modelId, String userName) throws Exception;

	void deleteModel(String projectId, String modelId, String userName);

	Object getModelDiagram(String projectId, String modelId, String userName) throws Exception;

	String cloneModel(String projectId, String modelId, String user) throws Exception;

	// Workflow
	WorkflowInstanceEntity startWorkflow(String projectId, String workflowDefinitionKey, String workflowInputs,
			String userName) throws Exception;

	WorkflowInstanceEntity getWorkflowById(String projectId, String workflowId, String userName);

	void endWorkflowByWorkflowId(String projectId, String workflowInstanceId);

	void endWorkflow(String projectId, String workflowDefinitionId, String executionId);

	boolean isWorkflowDone(String projectId, String workflowInstanceId);

	Object getWorkflowDiagram(String projectId, String workflowDefinitionId, String workflowInstanceId, String userName)
			throws Exception;

	// Task
	WorkflowEngineTask findNextTask(String workflowInstanceId);

	List<WorkflowEngineTask> findNextTasks(String workflowInstanceId);

	Boolean completeTask(String taskId, Map<String, Object> variables) throws Exception;

	Map<String, Object> getTaskProperties(String taskId);

	// Worker Task
	Boolean syncTaskToWorkflowEngine(WorkerTaskEntity workerTaskEntity, String userName);

	Boolean syncTasksToWorkflowEngine(Collection<WorkerTaskEntity> workerTaskEntities, String userName);

	// User
	List<WorkflowProjectEntity> getUserWorkflowProjects(String userName) throws Exception;

	// Project
	List<ProjectMetadataEntity> getProjectMetadata(String projectId, String userName) throws Exception;

	Boolean createProjectMetadata(String projectId, String metadatasInJson, String userName);

	Boolean updateProjectMetadata(String projectId, String metadatasInJson, String userName) throws Exception;

	Boolean deleteProjectMetadata(String projectId, String userName) throws Exception;

	Boolean deleteProjectMetadataByKey(String projectId, String key, String userName) throws Exception;

	Boolean resetProjectMetadata(String projectId, String metadatasInJson, String userName) throws Exception;
}
