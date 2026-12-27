package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.workflow.WorkflowConstants;

import net.sf.json.JSONObject;

@TaskDescription(description = "Pause job", mockable = false, outputExample = "Pause")
public class PauseJobTask extends BaseTask {

	@TaskInput(required = false, alias = "reason", description = "The reason of pausing job")
	private String reason;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		reason = taskContext.getTaskStringFormProperty("reason");
		if (StringUtils.isBlank(reason)) {
			reason = "Pause job automatically";
		}
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		JSONObject jsonResult = getWorkflowJobResult();
		String pauseTaskIdKey = WorkflowConstants.PAUSE_TASK_ID + ":" + taskContext.getTaskDefinitionKey() + ":"
				+ taskContext.getId();
		if (!jsonResult.containsKey(pauseTaskIdKey)) {
			setInWorkflowResult(pauseTaskIdKey, taskContext.getId());
			pauseWorkflowJob();
			return new TaskExecutionResult(TaskExecutionStatus.SCHEDULED, reason);
		} else {
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, reason);
		}
	}
}
