package com.ebay.cloud.reparo.workflow;

import java.util.Collection;

import java.io.IOException;

import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.engine.WorkflowEngineClient;
import com.ebay.cloud.reparo.workflow.entity.ModelEntity;
import com.ebay.cloud.reparo.workflow.entity.ProjectMetadataEntity;
import com.ebay.cloud.reparo.workflow.entity.UserProjectAndWorkflowInfo;
import com.ebay.cloud.reparo.workflow.entity.WorkTaskAppearenceDesc;
import com.ebay.cloud.reparo.workflow.entity.WorkerTaskEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowDefinitionEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowInstanceEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowProjectEntity;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
import com.ebay.cloud.reparo.workflow.tasks.TaskMocker;
import com.ebay.cloud.reparo.workflow.tasks.TaskOutput;
import com.ebay.cloud.reparo.workflow.tasks.TaskRepositoryService;
import com.fasterxml.jackson.databind.node.ObjectNode;

/***
 * Workflow Manager
 * 
 * @author xingczhang
 *
 */
public class WorkflowManager {
	private boolean initialized = false;
	private WorkflowEngineService workflowEngineService;

	private WorkflowManager() {
		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize workflow service failue.");
		}
	}

	private static class Instance {
		private static final WorkflowManager INSTANCE = new WorkflowManager();
	}

	public static WorkflowManager instance() {
		return Instance.INSTANCE;
	}

	public synchronized boolean initialize() throws Exception {
		if (!initialized) {
			try {
				workflowEngineService = new WorkflowEngineClient();
				initialized = true;
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	// Workflow Engine
	public String getWorkflowEngineHost() {
		return workflowEngineService.getWorkflowEngineHost();
	}

	// Workflow Definition
	public List<WorkflowDefinitionEntity> getWorkflowDefinitions(String userName) throws Exception {
		return workflowEngineService.getWorkflowDefinitions(userName);
	}

	public void deleteWorkflowDefinition(String projectId, String workflowDefinitionkey, String userName)
			throws RuntimeException {
		workflowEngineService.deleteWorkflowDefinition(projectId, workflowDefinitionkey, userName);
	}

	public void rollbackWorkflowDefinition(String projectId, String workflowDefinitionId, String userName)
			throws RuntimeException {
		workflowEngineService.rollbackWorkflowDefinition(projectId, workflowDefinitionId, userName);
	}

	public Object getWorkflowDefDiagram(String projectId, String workflowDefinitionId, String userName)
			throws Exception {
		return workflowEngineService.getWorkflowDefDiagram(projectId, workflowDefinitionId, userName);
	}

	// Workflow
	public Boolean scheduleWorkflow(final PaasResponse r, final String clusterName, String projectId,
			String workflowDefinitionkey, String workflowInputs) {
		try {
			JobsManager.getInstance().scheduleWorkflow(r, clusterName, projectId, workflowDefinitionkey, workflowInputs,
					false);
			if (StringUtils.isBlank(r.getId())) {
				throw new Exception("Error: " + StringUtils.defaultString(r.getStatus().getMessage()) + ". "
						+ StringUtils.defaultString(r.getStatus().getErrorMessage()));
			}
			r.setStatusMessage(PaasStatus.OK, "Job kicked off: " + r.getId());
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Error while schedule workflow: " + workflowDefinitionkey);
			r.setStatusMessage(PaasStatus.ERROR, "Error while schedule workflow: " + e.getMessage());
		}
		return false;
	}

	public WorkflowInstanceEntity startWorkflow(String projectId, String workflowDefinitionkey, String workflowInputs,
			String userName) throws Exception {
		return workflowEngineService.startWorkflow(projectId, workflowDefinitionkey, workflowInputs, userName);
	}

	public WorkflowInstanceEntity getWorkflowById(String projectId, String workflowId, String userName) {
		return workflowEngineService.getWorkflowById(projectId, workflowId, userName);
	}

	public Boolean isWorkflowInstanceDone(String projectId, String workflowInstanceId) {
		return StringUtils.isBlank(workflowInstanceId)
				|| workflowEngineService.isWorkflowDone(projectId, workflowInstanceId);
	}

	public void endWorkflowInstance(String projectId, String workflowInstanceId) throws Exception {
		workflowEngineService.endWorkflowByWorkflowId(projectId, workflowInstanceId);
	}

	public void endWorkflowInstance(WorkflowEngineTask workflowTask) {
		workflowEngineService.endWorkflow(workflowTask.getProjectId(), workflowTask.getWorkflowDefinitionId(),
				workflowTask.getExecutionId());
	}

	public Object getWorkflowDiagram(String projectId, String workflowDefinitionId, String workflowInstanceId,
			String userName) throws Exception {
		return workflowEngineService.getWorkflowDiagram(projectId, workflowDefinitionId, workflowInstanceId, userName);
	}

	public WorkflowDefinitionEntity getWorkflowMetadata(String projectId, String workflowDefinitionId, String userName)
			throws Exception {
		return workflowEngineService.getWorkflowMetadata(projectId, workflowDefinitionId, userName);
	}

	// Task
	public Boolean completeTask(WorkflowEngineTask workflowTask, Map<String, Object> variables) throws Exception {
		try {
			workflowEngineService.completeTask(workflowTask.getId(), variables);
		} catch (WorkflowException.TaskNotExistsException e) {
			return true;
		} catch (Exception e) {
			endWorkflowInstance(workflowTask);
			throw new Exception("Failed to complete task: " + workflowTask.getId() + ". " + e.getMessage());
		}
		return true;
	}

	public WorkflowEngineTask findNextTask(String processInstanceId) {
		return workflowEngineService.findNextTask(processInstanceId);
	}

	public List<WorkflowEngineTask> findNextTasks(String processInstanceId) {
		return workflowEngineService.findNextTasks(processInstanceId);
	}

	public Map<String, Object> getTaskProperties(String taskId) {
		return workflowEngineService.getTaskProperties(taskId);
	}

	// Model
	public List<ModelEntity> getModels(String userName) {
		return workflowEngineService.getModels(userName);
	}

	public String createModel(String projectId, String name, String description, String userName) {
		return workflowEngineService.createModel(projectId, name, description, userName, null);
	}

	public String importModel(String projectId, String userName, ObjectNode jsonNode) throws Exception {
		String name = jsonNode.get("properties").get("process_id").asText();
		String description = jsonNode.get("properties").get("documentation").asText();
		if (StringUtils.isBlank(name)) {
			throw new Exception("Empty model name is detected");
		}
		jsonNode.put("resourceId", "");
		return workflowEngineService.createModel(projectId, name, description, userName, jsonNode.toString());
	}

	public String deployModel(String projectId, String modelId, String userName) throws Exception {
		return workflowEngineService.deployModel(projectId, modelId, userName);
	}

	public void deleteModel(String projectId, String modelId, String userName) {
		workflowEngineService.deleteModel(projectId, modelId, userName);
	}

	public Object getModelDiagram(String projectId, String modelId, String userName) throws Exception {
		return workflowEngineService.getModelDiagram(projectId, modelId, userName);
	}

	public String cloneModel(String projectId, String modelId, String user) throws Exception {
		return workflowEngineService.cloneModel(projectId, modelId, user);
	}

	// Worker Tasks
	public Map<String, WorkerTaskEntity> getWorkerTaskDescriptions() {
		return TaskRepositoryService.instance().getDescribeMap();
	}

	public Boolean syncTaskToWorkflowEngine(WorkerTaskEntity workerTaskEntity, String userName) {
		return workflowEngineService.syncTaskToWorkflowEngine(workerTaskEntity, userName);
	}

	public Boolean syncTasksToWorkflowEngine(Collection<WorkerTaskEntity> workerTaskEntities, String userName) {
		return workflowEngineService.syncTasksToWorkflowEngine(workerTaskEntities, userName);
	}

	public List<WorkTaskAppearenceDesc> getTasksAppearenceDesc(String projectId, String workflowDefinitionKey,
			String userName) throws IOException {
		return workflowEngineService.getWorkflowDefTasksAppearenceDesc(projectId, workflowDefinitionKey, userName);

	}

	public TaskExecutionResult mockWorkerTask(String taskDefinitionKey, String taskInputsInJson) throws Exception {
		return TaskMocker.mock(taskDefinitionKey, taskInputsInJson);
	}

	// User
	public List<WorkflowProjectEntity> getUserWorkflowProjects(String userName) throws Exception {
		return workflowEngineService.getUserWorkflowProjects(userName);
	}

	public UserProjectAndWorkflowInfo getUserProjectAndWorkflowInfo(String userName) throws Exception {
		return workflowEngineService.getUserProjectAndWorkflowInfo(userName);
	}

	// Project
	public Boolean createProjectMetadata(String projectId, String metadatasInJson, String userName) {
		return workflowEngineService.createProjectMetadata(projectId, metadatasInJson, userName);
	}

	public List<ProjectMetadataEntity> getProjectMetadata(String projectId, String userName) throws Exception {
		return workflowEngineService.getProjectMetadata(projectId, userName);
	}

	public Boolean updateProjectMetadata(String projectId, String metadatasInJson, String userName) throws Exception {
		return workflowEngineService.updateProjectMetadata(projectId, metadatasInJson, userName);
	}

	public Boolean deleteProjectMetadata(String projectId, String userName) throws Exception {
		return workflowEngineService.deleteProjectMetadata(projectId, userName);
	}

	public Boolean deleteProjectMetadataByKey(String projectId, String key, String userName) throws Exception {
		return workflowEngineService.deleteProjectMetadataByKey(projectId, key, userName);
	}

	public Boolean resetProjectMetadata(String projectId, String metadatasInJson, String userName) throws Exception {
		return workflowEngineService.resetProjectMetadata(projectId, metadatasInJson, userName);
	}

	public Boolean needDoubleAuthentication(String trigger){
		return StringUtils.equalsIgnoreCase(trigger,WorkflowConstants.WORKFLOW_SHARK_JOB)||
				StringUtils.equalsIgnoreCase(trigger,WorkflowConstants.WORKFLOW_FORK_JOB);
	}
}
