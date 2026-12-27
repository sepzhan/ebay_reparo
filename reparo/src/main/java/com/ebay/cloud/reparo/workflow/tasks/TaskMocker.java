package com.ebay.cloud.reparo.workflow.tasks;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowEngineTask;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.entity.WorkflowEngineTaskEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

public class TaskMocker {
	public static TaskExecutionResult mock(String taskDefinitionKey, String taskInputsInJson) throws Exception {
		// Input
		WorkflowEngineTaskEntity entity = new WorkflowEngineTaskEntity();
		entity.setName(taskDefinitionKey);
		entity.setTaskDefinitionKey(taskDefinitionKey);
		WorkflowEngineTask workflowTask = new TaskContextImpl(entity);

		Map<String, Object> properties = new HashMap<>();
		MapEntity variables = JacksonUtil.readValue(taskInputsInJson, MapEntity.class);
		for (String key : variables.keySet()) {
			properties.put(key.toLowerCase(), variables.get(key));
		}
		((TaskContextImpl) workflowTask).setTaskFormProperties(properties);

		// Output
		TaskOutput taskOutput = new TaskOutput(taskDefinitionKey);

		// Schedule
		String taskClassName = TaskRepositoryService.instance().resolveTaskClassName(taskDefinitionKey);
		final Schedulable schedulable = TaskRepositoryService.instance().resolveTaskInstance(taskClassName);
		Class<?> claz = schedulable.getClass();

		if (claz.isAnnotationPresent(TaskDescription.class)) {
			TaskDescription taskDescription = claz.getAnnotation(TaskDescription.class);
			Boolean mockable = taskDescription.mockable();
			if (mockable) {
				// ValidateInput Method
				Method validateInputMethod = claz.getMethod("validateInput", TaskContext.class);
				boolean validateInputResult = (boolean) validateInputMethod.invoke(schedulable, workflowTask);
				if (!validateInputResult) {
					return new TaskExecutionResult(TaskExecutionStatus.FAILED, "The input validation failed.");
				}

				// Process Method
				Method processMethod = claz.getMethod("process", TaskContext.class, TaskOutput.class);
				TaskExecutionResult taskExecutionResult = (TaskExecutionResult) processMethod.invoke(schedulable,
						workflowTask, taskOutput);
				try {
					String jsonpath = null;
					if (properties.containsKey(WorkflowConstants.WORKFLOW_JSON_PATH)
							&& null != properties.get(WorkflowConstants.WORKFLOW_JSON_PATH)) {
						jsonpath = properties.get(WorkflowConstants.WORKFLOW_JSON_PATH).toString();
					}

					String outputScript = null;
					if (properties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT)
							&& null != properties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT)) {
						outputScript = properties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT).toString();
					}

					String outputScriptVariables = null;
					if (properties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT_VARIABLES)
							&& null != properties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT_VARIABLES)) {
						outputScriptVariables = properties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT_VARIABLES)
								.toString();
					}

					String outputKey = taskDefinitionKey + "_output";
					if (properties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT_KEY)
							&& null != properties.get(WorkflowConstants.WORKFLOW_OUTPUT_KEY)) {
						outputKey = properties.get(WorkflowConstants.WORKFLOW_OUTPUT_KEY).toString();
						if (StringUtils.isNotBlank(outputKey)) {
							taskOutput.setOutputKey(outputKey);
						}
					}
					taskExecutionResult
							.setResult(JacksonUtil.toJSon(TaskUtils.applyOutputFilter(taskExecutionResult.getResult(),
									outputKey, jsonpath, outputScript, outputScriptVariables)));

				} catch (Exception e) {
				}
				return taskExecutionResult;
			} else {
				return new TaskExecutionResult(TaskExecutionStatus.FAILED, "This task does not support mock test.");
			}
		} else {
			return new TaskExecutionResult(TaskExecutionStatus.FAILED,
					"Not one valid task: TaskDescription annotation missed.");
		}
	}
}
