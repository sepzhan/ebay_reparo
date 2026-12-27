package com.ebay.cloud.reparo.workflow.tasks;

import java.util.Map;

import net.sf.json.JSONNull;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowJobContext;
import com.ebay.cloud.reparo.workflow.WorkflowJobContextService;
import com.ebay.cloud.reparo.workflow.WorkflowManager;

import net.sf.json.JSONObject;
import org.springframework.util.CollectionUtils;

/***
 * An implementation of {@link Schedulable} and {@link Task}. If one task
 * extends this task, it could be scheduled by Job System and will also become
 * one workflow task.
 * 
 * @author xingczhang
 *
 */
public abstract class BaseTask implements Schedulable, Task, TaskLifeMonitor {

	private static final RollingTimer Task = RollingTimer.getTimer("BaseWorkerTask", "Base WorkerTask Task");

	private WorkflowJobContextService workflowJobContextService;

	@TaskInput(required = false, alias = "outputKey", description = "The output key of task result. Default value: <WorkerTaskName>_output.")
	private String outputKey;

	@TaskInput(required = false, description = "Json path expression, or json format like {\"key\":\"json.path.expression\"} to filter the output if its in json format")
	private String jsonpath = null;

	@TaskInput(required = false, description = "Include inputs information in the output of task. Default value: false.")
	private Boolean includeInput = false;

	@TaskInput(required = false, description = "Override the task output. Default value: false.")
	private Boolean overrideOutput = false;

	// @TaskInput(required = false, description = "The retry count if execution
	// failed. Default value: 0.")
	// private Integer retryCount = 0;

	@TaskInput(required = false, description = "Mark the execution as dryrun. Default value: false.")
	private Boolean dryrun = false;

	@TaskInput(required = false, description = "Javascript to parse and convert the output")
	protected String outputScript;

	@TaskInput(required = false, description = "The output variables of javascript to parse and convert the output")
	protected String outputScriptVariables;

	public void setWorkflowJobContextService(WorkflowJobContextService workflowJobContextService) {
		this.workflowJobContextService = workflowJobContextService;
	}

	@Override
	public TaskExecutionStatus execute(WorkflowJobContextService workflowJobContextService, TaskContext taskContext,
			TaskOutput taskOutput) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			this.workflowJobContextService = workflowJobContextService;

			if (workflowJobContextService == null) {
				throw new Exception("WorkflowJobContextService with null value detected");
			}

			LOG.INFO(this, "executing task: " + taskContext.getName());

			// Initialize
			initializeTaskProperties(taskContext, taskOutput);

			// Validate Input
			if (!validateInput(taskContext)) {
				try {
					WorkflowManager.instance().endWorkflowInstance(taskContext);
				} catch (Exception e) {
					throw e;
				}
				throw new Exception(taskContext.getErrorMessage());
			}

			TaskStatusData taskStatusData = workflowJobContextService
					.addTaskStatusIfNotExists(taskContext.getTaskDefinitionKey(), taskContext.getName());

			JSONObject result = new JSONObject();
			if (taskStatusData.getResult() instanceof JSONObject) {
				if (((JSONObject) taskStatusData.getResult()).containsKey("previousOutput")) {
					result.put("previousOutput", ((JSONObject) taskStatusData.getResult()).get("previousOutput"));
				}
			}

			if (taskStatusData != null) {
				JobStatusEnum jobStatus = taskStatusData.getExecutionStatus();
				if (jobStatus != JobStatusEnum.COMPLETED && jobStatus != JobStatusEnum.CANCELLED
						&& jobStatus != JobStatusEnum.ERROR) {
					workflowJobContextService.updateTaskStatusData(taskStatusData, "setExecutionStatus",
							JobStatusEnum.EXECUTING);
					workflowJobContextService.updateTaskStatusData(taskStatusData, "setTarget", taskContext.getName());
					result.put("input", JSONObject.fromObject(TaskUtils.getValidatedInputs(this)));
					result.put("id", taskContext.getId());
					workflowJobContextService.updateTaskStatusData(taskStatusData, "setResult", result);
				} else {
					// If the task has been already finished, such as forJobTask
					// in a parallel job,
					// then just send back the status and without re-process
					// again
					if (!((TaskContextImpl) taskContext).getCompleteInSummer()) {
						// set the task completed in summer and also in the
						// context
						// ((TaskContextImpl) taskContext)
						// .setCompleteInSummer(WorkflowManager.instance().completeTask(taskContext,
						// taskOutput));
						workflowJobContextService.completeTaskInSummer(taskContext, taskOutput);
					}
					JSONObject resultObj = (JSONObject) taskStatusData.getResult();
					String output = taskOutput.isInputIncluded()
							? resultObj.getJSONObject("output").getJSONObject(outputKey).getString("output")
							: resultObj.getJSONObject("output").getString(outputKey);
					taskOutput.setOutputKey(outputKey);
					setTaskOutput(taskContext, taskOutput, output);
					if (jobStatus == JobStatusEnum.COMPLETED) {
						return TaskExecutionStatus.COMPLETED;
					} else if (jobStatus == JobStatusEnum.CANCELLED) {
						return TaskExecutionStatus.CANCELLED;
					} else if (jobStatus == JobStatusEnum.ERROR) {
						return TaskExecutionStatus.FAILED;
					}
				}
			}

			// Process
			TaskExecutionStatus taskExecutionStatus = TaskExecutionStatus.COMPLETED;
			if (!dryrun) {
				TaskExecutionResult taskExecutionResult = process(taskContext, taskOutput);

				// Status
				taskExecutionStatus = taskExecutionResult.getStatus();

				// Output
				setTaskOutput(taskContext, taskOutput, taskExecutionResult.getResult());
			}

			workflowJobContextService.updateTaskOutput(taskStatusData, result, taskOutput);

			// Update task status
			if (taskExecutionStatus == TaskExecutionStatus.COMPLETED
					|| taskExecutionStatus == TaskExecutionStatus.CANCELLED
					|| taskExecutionStatus == TaskExecutionStatus.FAILED) {
				if (taskStatusData != null) {
					if (taskExecutionStatus == TaskExecutionStatus.COMPLETED) {
						workflowJobContextService.updateTaskStatusData(taskStatusData, "setExecutionStatus",
								JobStatusEnum.COMPLETED);
					} else if (taskExecutionStatus == TaskExecutionStatus.CANCELLED) {
						workflowJobContextService.updateTaskStatusData(taskStatusData, "setExecutionStatus",
								JobStatusEnum.CANCELLED);
					} else if (taskExecutionStatus == TaskExecutionStatus.FAILED) {
						workflowJobContextService.updateTaskStatusData(taskStatusData, "setExecutionStatus",
								JobStatusEnum.ERROR);
					}
				}
				// set the task completed in summer and also in the context
				// ((TaskContextImpl) taskContext)
				// .setCompleteInSummer(WorkflowManager.instance().completeTask(taskContext,
				// taskOutput))workflowJobContextService.completeTaskInSummer(taskContext,taskOutput);
				workflowJobContextService.completeTaskInSummer(taskContext, taskOutput);
				workflowJobContextService.updateTaskOutput(taskStatusData, result, taskOutput);
			}
			return taskExecutionStatus;
		} catch (Exception e) {
			// jobContext.setInResult(JobConstants.REASON,
			// FaultReport.FAULT.WORKFLOW.toString());
//			workflowJobContextService.setInWorkflowResult(JobConstants.REASON, FaultReport.FAULT.WORKFLOW.toString());
			LOG.ERROR(this, e, this.getClass().getSimpleName() + " failure: " + getWorkflowJobId().toString());
			changeWorkflowJobData(JobStatusEnum.ERROR, e, this.getClass().getSimpleName() + " failure");
			throw e;
		} finally {
			rt.stop();
		}
	}

	private void initializeTaskProperties(TaskContext taskContext, TaskOutput taskOutput) {
		Map<String, Object> taskProperties = taskContext.getTaskFormProperties();
		if (CollectionUtils.isEmpty(taskProperties)) {
			taskProperties = WorkflowManager.instance().getTaskProperties(taskContext.getId());
			((TaskContextImpl) taskContext).setTaskFormProperties(taskProperties);
		}
		// Output Key
		if (taskProperties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT)) {
			outputKey = taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT).toString();
			if (StringUtils.isNotBlank(outputKey)) {
				taskOutput.setOutputKey(outputKey);
			}
		}

		if (StringUtils.isBlank(outputKey) && taskProperties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT_KEY)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT_KEY)) {
			outputKey = taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT_KEY).toString();
			if (StringUtils.isNotBlank(outputKey)) {
				taskOutput.setOutputKey(outputKey);
			}
		}

		// Whether include inputs information in task output
		if (taskProperties.containsKey(WorkflowConstants.WORKFLOW_INCLUDE_INPUT)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_INCLUDE_INPUT)) {
			try {
				includeInput = Boolean
						.parseBoolean(taskProperties.get(WorkflowConstants.WORKFLOW_INCLUDE_INPUT).toString());
				if (null != includeInput) {
					taskOutput.setInputInclude(includeInput);
				}
			} catch (Exception e) {
				LOG.DEBUG(this, "parse includeInput error," + e);
			}
		}

		// Whether override task result in task output
		if (taskProperties.containsKey(WorkflowConstants.WORKFLOW_OVERRIDE_OUTPUT)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_OVERRIDE_OUTPUT)) {
			try {
				overrideOutput = Boolean
						.parseBoolean(taskProperties.get(WorkflowConstants.WORKFLOW_OVERRIDE_OUTPUT).toString());
			} catch (Exception e) {
				LOG.DEBUG(this, "parse override error," + e);
			}
		}
		taskOutput.setOverride(overrideOutput);

		// Whether this is a dryrun
		if (!dryrun && taskProperties.containsKey(WorkflowConstants.WORKFLOW_INCLUDE_DRYRUN)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_INCLUDE_DRYRUN)) {
			try {
				dryrun = Boolean.parseBoolean(taskProperties.get(WorkflowConstants.WORKFLOW_INCLUDE_DRYRUN).toString());
			} catch (Exception e) {
				LOG.DEBUG(this, "parse dryrun error," + e);
			}
		}

		// Whether json path filter exists
		if (taskProperties.containsKey(WorkflowConstants.WORKFLOW_JSON_PATH)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_JSON_PATH)) {
			jsonpath = taskProperties.get(WorkflowConstants.WORKFLOW_JSON_PATH).toString();
		}

		// Whether json path filter exists
		if (taskProperties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT)) {
			outputScript = taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT).toString();
		}

		if (taskProperties.containsKey(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT_VARIABLES)
				&& null != taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT_VARIABLES)) {
			outputScriptVariables = taskProperties.get(WorkflowConstants.WORKFLOW_OUTPUT_SCRIPT_VARIABLES).toString();
		}
	}

	private void setTaskOutput(TaskContext taskContext, TaskOutput workerTaskOutput, String result) {
		Object outputResult = TaskUtils.applyOutputFilter(result, workerTaskOutput.getOutputKey(), jsonpath,
				outputScript, outputScriptVariables);

		if (workerTaskOutput.isInputIncluded()) {
			JSONObject taskResult = new JSONObject();
			JSONObject inputJsonObject = JSONObject.fromObject(TaskUtils.getValidatedInputs(this));
			taskResult.put("input", inputJsonObject);
			taskResult.put("output", outputResult);
			taskResult.put("taskname", taskContext.getTaskDefinitionKey());
			workerTaskOutput.setOutput(taskResult);
		} else {
			workerTaskOutput.setOutput(outputResult);
		}
	}

	protected Boolean validateRequiredInputs(TaskContext taskContext) throws Exception {
		return TaskUtils.validateRequiredInputs(this, taskContext);
	}

	protected JobId getWorkflowJobId() {
		return workflowJobContextService.getWorkflowJobId();
	}

	protected String getWorkflowJobOwner() {
		return workflowJobContextService.getWorkflowJobOwner();
	}

	protected JSONObject getWorkflowJobInput() {
		return workflowJobContextService.getWorkflowJobInput();
	}

	protected JSONObject getWorkflowJobResult() {
		return workflowJobContextService.getWorkflowJobResult();
	}

	protected void setInWorkflowResult(Object key, Object value) throws JobException {
		workflowJobContextService.setInWorkflowResult(key, value);
	}

	protected void pauseWorkflowJob() throws Exception {
		workflowJobContextService.pauseWorkflowJob();
	}

	protected void delayWorkflowJob(int delaySeconds) {
		workflowJobContextService.delayWorkflowJob(delaySeconds);
	}

	protected StatusUpdateData changeWorkflowJobData(JobStatusEnum status, final String statusMessage) {
		return workflowJobContextService.changeWorkflowJobData(status, statusMessage);
	}

	protected StatusUpdateData changeWorkflowJobData(JobStatusEnum status, Throwable ex, String statusMessage) {
		return workflowJobContextService.changeWorkflowJobData(status, ex, statusMessage);
	}

	protected Boolean isWorkflowJobDone() {
		return workflowJobContextService.isWorkflowJobDone();
	}
}
