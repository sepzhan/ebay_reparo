package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang3.StringUtils;

@TaskDescription(description = "directly error job", mockable = false, outputExample = "")
public class ErrorJobTask extends BaseTask {

	@TaskInput(required = true, description = "reason to error job")
	private String reason;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		reason = taskContext.getTaskStringFormProperty("reason");
		if (StringUtils.isBlank(reason)) {
			reason = "job completed with error";
		}
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		return new TaskExecutionResult(TaskExecutionStatus.FAILED, reason);
	}
}
