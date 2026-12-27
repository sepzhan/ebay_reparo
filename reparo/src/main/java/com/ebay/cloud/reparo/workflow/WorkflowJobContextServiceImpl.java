package com.ebay.cloud.reparo.workflow;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.workflow.tasks.*;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.TaskStatus;
import net.sf.json.JSONArray;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSON;
import net.sf.json.JSONObject;

/***
 * Implementation of Workflow Job Context Service
 *
 * @author xingczhang
 *
 */
public class WorkflowJobContextServiceImpl implements WorkflowJobContextService {

	private WorkflowJobContext jobContext;

	private Map<String, Map<String, WorkflowEngineTask>> taskGroup;

	private WorkflowJobContextServiceImpl(WorkflowJobContext jobContext) {
		this.jobContext = jobContext;
	}

	@Override
	public synchronized void initializeTaskMap() {
		if (taskGroup != null) {
			return;
		}
		taskGroup = new HashMap<String, Map<String, WorkflowEngineTask>>();
		JSONObject jsonResultObject = jobContext.getJsonResult();
		JSONObject taksGroupObj = jsonResultObject.containsKey("taskGroup")
				? jsonResultObject.getJSONObject("taskGroup") : null;
		if (taksGroupObj != null) {
			Iterator<String> keys = taksGroupObj.keys();
			while (keys.hasNext()) {
				String key = keys.next();
				JSONObject subObj = taksGroupObj.getJSONObject(key);
				Iterator<String> subKeys = subObj.keys();
				taskGroup.put(key, new HashMap<String, WorkflowEngineTask>());
				while (subKeys.hasNext()) {
					String subKey = subKeys.next();
					JSONObject task = subObj.getJSONObject(subKey);
					WorkflowEngineTask taskObj = JacksonUtil.readValue(task.toString(), TaskContextImpl.class);
					taskGroup.get(key).put(subKey, taskObj);
				}
			}
		} else {
			jsonResultObject.put("taskGroup", taskGroup);
			try {
				jobContext.setResult(jsonResultObject);
			} catch (Exception e) {
				jobContext.changeJobData(JobStatusEnum.EXECUTING, "Failed to refresh the taskGroup " + e.getMessage());
			}
		}
	}

	public static WorkflowJobContextService createWorkflowJobContextService(WorkflowJobContext jobContext) {
		WorkflowJobContextService workflowJobContextService = new WorkflowJobContextServiceImpl(jobContext);
		return workflowJobContextService;
	}

	@Override
	public Map<String, Map<String, WorkflowEngineTask>> getTaskGroup() {
		return taskGroup;
	}

	@Override
	public JobId getWorkflowJobId() {
		return jobContext.getJobId();
	}

	@Override
	public String getWorkflowJobOwner() {
		return jobContext.getJobStateData().getOwner();
	}

	@Override
	public JSONObject getWorkflowJobInput() {
		return jobContext.getJsonInput();
	}

	@Override
	public JSONObject getWorkflowJobResult() {
		return jobContext.getJsonResult();
	}

	@Override
	public synchronized void setInWorkflowResult(Object key, Object value) throws JobException {
		jobContext.setInResult(key, value);
	}

	@Override
	public synchronized void pauseWorkflowJob() throws Exception {
		jobContext.getScheduler().pauseJob(getWorkflowJobId());
	}

	@Override
	public synchronized void delayWorkflowJob(int delaySeconds) {
		jobContext.delayJob(delaySeconds);
	}

	@Override
	public synchronized StatusUpdateData changeWorkflowJobData(JobStatusEnum status, final String statusMessage) {
		return jobContext.changeJobData(status, statusMessage);
	}

	@Override
	public synchronized StatusUpdateData changeWorkflowJobData(JobStatusEnum status, final Throwable ex,
			final String statusMessage) {
		return jobContext.changeJobData(status, ex, statusMessage);
	}

	@Override
	public synchronized TaskStatusData addTaskStatusIfNotExists(String taskId, String taskName) {
		TaskStatusData taskStatusData = jobContext.getJobStateData().getTaskStatus(taskId);
		if (taskStatusData == null) {
			try {
				taskStatusData = jobContext.getJobStateData().addTaskStatus(taskId, taskName);
			} catch (Exception e) {
				LOG.ERROR(this, e, "add task status error for task " + taskId);
			}
		}
		return taskStatusData;
	}

	@Override
	public synchronized void resetTaskStatus(String taskId, String taskName) {
		TaskStatusData taskStatusData = jobContext.getJobStateData().getTaskStatus(taskId);
		if (taskStatusData != null) {
			jobContext.getJobStateData().removeTaskStatus(taskStatusData);
		}
		addTaskStatusIfNotExists(taskId, taskName);
	}

	@Override
	public synchronized TaskOutput initTaskStatusAndGetOutput(WorkflowEngineTask task) {
		TaskOutput taskOutput = new TaskOutput(task.getTaskDefinitionKey());
		TaskStatusData taskStatusData = jobContext.getJobStateData().getTaskStatus(task.getTaskDefinitionKey());
		JSONObject result=null;
		JSONObject previousOutput=null;
		if (taskStatusData != null) {
			if (taskStatusData.getResult() != null
					&& !(taskStatusData.getResult() instanceof net.sf.json.JSONNull)) {
				result = (JSONObject) taskStatusData.getResult();
				if (!StringUtils.equalsIgnoreCase(((JSONObject) taskStatusData.getResult()).getString("id"), task.getId())) {
					//reset task status in case of a new task with same task definition key
					if (result != null && !result.isEmpty() && result.containsKey("output")) {
						previousOutput = result.getJSONObject("output");
						//set output data to new task output so that it will generate an json array in case of reenter task
						taskOutput.setOutput(previousOutput.get(previousOutput.keys().next()));

					}
				}else{
					//if is reenter task, then reset output to previous completedOutput
					//and reset the intermediate output
					if (result != null && !result.isEmpty() && result.containsKey("previousOutput")) {
						previousOutput = result.getJSONObject("previousOutput");
						if (previousOutput.keySet().size() > 0) {
							taskOutput.setOutput(previousOutput.get(previousOutput.keys().next()));
						}
					}
				}
				jobContext.getWorkflowJobContextService().resetTaskStatus(task.getTaskDefinitionKey(), task.getName());
				if(previousOutput!=null){
					taskStatusData = addTaskStatusIfNotExists(task.getTaskDefinitionKey(),
							task.getTaskDefinitionKey());
					result = new JSONObject();
					result.put("previousOutput",previousOutput);
					updateTaskStatusData(taskStatusData,"setResult",result);
				}
			}
		} else {
			jobContext.getWorkflowJobContextService().addTaskStatusIfNotExists(task.getTaskDefinitionKey(),
					task.getTaskDefinitionKey());
		}
		return taskOutput;
	}

	@Override
	public void updateTaskOutput(TaskStatusData taskStatusData, JSONObject result, TaskOutput taskOutput) {
		if (taskStatusData != null) {
			JSONObject taskOutputJsonObject = new JSONObject();
			taskOutputJsonObject.put(taskOutput.getOutputKey(), taskOutput.getOutput());
			result.put("output", taskOutputJsonObject);
			this.updateTaskStatusData(taskStatusData, "setResult", result);
		}
	}

	@Override
	public synchronized Boolean updateTaskStatusData(TaskStatusData taskStatusData, String methodName, Object value) {
		if (StringUtils.equalsIgnoreCase("setExecutionStatus", methodName) && value instanceof JobStatusEnum) {
			taskStatusData.setExecutionStatus((JobStatusEnum) value);
		} else if (StringUtils.equalsIgnoreCase("setResult", methodName) && value instanceof JSON) {
			try {
				taskStatusData.setResult((JSON) value);
			} catch (JobException e) {
				LOG.ERROR(this, e, String.format("Failed to update TaskStatusData by method[%s], value[%s]", methodName,
						value.getClass().getSimpleName()));
				return false;
			}
		} else if (StringUtils.equalsIgnoreCase("setTarget", methodName) && value instanceof String) {
			taskStatusData.setTarget((String) value);
		} else {
			Class<?> claz = taskStatusData.getClass();
			try {
				Method targetMethod = claz.getMethod(methodName, TaskStatusData.class);
				try {
					targetMethod.invoke(taskStatusData, value);
				} catch (IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
					LOG.ERROR(this, e, String.format("Failed to update TaskStatusData by method[%s], value[%s]",
							methodName, value.getClass().getSimpleName()));
					return false;
				}
			} catch (NoSuchMethodException | SecurityException e) {
				LOG.ERROR(this, e, String.format("Failed to update TaskStatusData by method[%s], value[%s]", methodName,
						value.getClass().getSimpleName()));
				return false;
			}
		}
		return true;
	}

	@Override
	public Boolean isWorkflowJobDone() {
		return jobContext.isDone();
	}

	@Override
	public synchronized void completeTaskInSummer(TaskContext taskContext, TaskOutput taskOutput) throws Exception {

		String taskDefinitionKey = taskContext.getTaskDefinitionKey();
		Map<String, WorkflowEngineTask> taskContextMap = getTaskGroupOfName(taskDefinitionKey);
		if (taskContextMap == null || taskContextMap.size() <= 1) {
			((TaskContextImpl) taskContext)
					.setCompleteInSummer(WorkflowManager.instance().completeTask(taskContext, taskOutput));
		} else {
			Boolean isLastCompleteTask = true;
			for (Map.Entry<String, WorkflowEngineTask> task : taskContextMap.entrySet()) {
				if (StringUtils.equalsIgnoreCase(taskContext.getId(), task.getValue().getId())) {
					continue;
				}
				if (!((TaskContextImpl) task.getValue()).getCompleteInSummer()) {
					isLastCompleteTask = false;
				}
			}

			if (isLastCompleteTask) {
				JSONArray taskOutputArray = new JSONArray();
				for (Map.Entry<String, WorkflowEngineTask> taskEntry : taskContextMap.entrySet()) {
					TaskContextImpl task = (TaskContextImpl) taskEntry.getValue();
					if (!StringUtils.equalsIgnoreCase(taskContext.getId(), task.getId())) {
						TaskStatusData taskStatusData = this.addTaskStatusIfNotExists(task.getTaskDefinitionKey(),
								task.getName());
						JSONObject resultObj = (JSONObject) taskStatusData.getResult();
						Object outputObj = resultObj.getJSONObject("output");
						try {
							if (outputObj != null && ((JSONObject) outputObj).containsKey(taskOutput.getOutputKey())) {
								outputObj = ((JSONObject) outputObj).get(taskOutput.getOutputKey());
								taskOutputArray.addAll(JSONArray.fromObject(outputObj));
							}
						} catch (Exception e) {
							try {
								taskOutputArray.add(JSONObject.fromObject(outputObj));
							} catch (Exception ee) {
								try {
									taskOutputArray.addAll(JSONArray.fromObject("[\"" + outputObj + "\"]"));
								} catch (Exception eee) {
									taskOutputArray.addAll(Arrays.asList(outputObj));
								}
							}
						}
					}
				}
				taskOutputArray.add(taskOutput.getOutput());

				TaskOutput mergedTaskOutput = new TaskOutput(taskDefinitionKey);
				mergedTaskOutput.setOutputKey(taskOutput.getOutputKey());
				mergedTaskOutput.setOutput(taskOutputArray.toString().trim());

				((TaskContextImpl) taskContext)
						.setCompleteInSummer(WorkflowManager.instance().completeTask(taskContext, mergedTaskOutput));
				String relTaskDefKey = taskDefinitionKey.split("__", 2)[0];
				TaskStatusData mergedTaskStatus = this.addTaskStatusIfNotExists(relTaskDefKey + "__summary",
						taskContext.getName());
				updateTaskStatusData(mergedTaskStatus, "setTarget", taskContext.getName() + "__summary");
				JSONObject mergedResult = new JSONObject();
				this.updateTaskOutput(mergedTaskStatus, mergedResult, mergedTaskOutput);
			} else {
				((TaskContextImpl) taskContext)
						.setCompleteInSummer(WorkflowManager.instance().completeTask(taskContext, taskOutput));
			}
		}
	}

	private Map<String, WorkflowEngineTask> getTaskGroupOfName(String taskDefinitionKey) {
		String relTaskDefKey = taskDefinitionKey.split("__", 2)[0];
		if (taskGroup != null) {
			return taskGroup.get(relTaskDefKey);
		} else {
			return null;
		}
	}

	public synchronized void refreshTaskMap() {
		JSONObject jsonResultObject = jobContext.getJsonResult();
		jsonResultObject.remove("taskGroup");
		jsonResultObject.put("taskGroup", taskGroup);

		try {
			jobContext.setResult(jsonResultObject);
		} catch (Exception e) {
			jobContext.changeJobData(JobStatusEnum.EXECUTING, "Failed to refresh the taskGroup " + e.getMessage());
		}
	}

	public synchronized void refreshTaskGroup(Map<String, List<WorkflowEngineTask>> nextTasksByGroup) {
		for (String taskDefinitionKey : nextTasksByGroup.keySet()) {
			List<WorkflowEngineTask> nextTasks = nextTasksByGroup.get(taskDefinitionKey);

			if (!taskGroup.containsKey(taskDefinitionKey)) {
				// initialize reenter task list
				taskGroup.put(taskDefinitionKey, new HashMap<String, WorkflowEngineTask>());
				for (int i = 0; i < nextTasks.size(); i++) {
					taskGroup.get(taskDefinitionKey).put(String.valueOf(i), nextTasks.get(i));
				}
			} else {
				// refresh reenter task list
				refreshTaskGroup(nextTasks);
			}
		}
	}

	private void refreshTaskGroup(List<WorkflowEngineTask> nextTasks) {
		if (nextTasks.size() == 0) {
			return;
		}
		String taskDefinitionKey = nextTasks.get(0).getTaskDefinitionKey();

		Map<String, WorkflowEngineTask> tasksInContext = taskGroup.get(taskDefinitionKey);
		if (tasksInContext.size() == 0) {
			return;
		}
		for (WorkflowEngineTask task : tasksInContext.values()) {
			if (((TaskContextImpl) task).getCompleteInSummer()) {
				continue;
			} else {
				boolean isComplete = true;
				for (WorkflowEngineTask taskFromSummer : nextTasks) {
					if (taskFromSummer.getId().equals(task.getId())) {
						isComplete = false;
						break;
					}
				}
				((TaskContextImpl) task).setCompleteInSummer(isComplete);
			}
		}
		// if all completed in summer, then reset task group with tasks from
		// summer
		boolean groupCompleted = true;
		for (WorkflowEngineTask task : tasksInContext.values()) {
			((TaskContextImpl) task).setTaskDefinitionKey(taskDefinitionKey);
			if (!((TaskContextImpl) task).getCompleteInSummer()) {
				groupCompleted = false;
			}
		}
		if (groupCompleted) {
			taskGroup.put(taskDefinitionKey, new HashMap<String, WorkflowEngineTask>());
			for (int i = 0; i < nextTasks.size(); i++) {
				taskGroup.get(taskDefinitionKey).put(String.valueOf(i), nextTasks.get(i));
			}
		}
	}

}
