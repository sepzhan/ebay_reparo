package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang3.StringUtils;

@TaskDescription(description = "Only for testing purpose, it will echo the given input", mockable = true, outputExample = "Testing")
public class TestTask extends BaseTask {
	@TaskInput(required = false, type = "SummerString", description = "The input to echo")
	private String test;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		test = taskContext.getTaskStringFormProperty("test");
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) {

		String result = process(test);
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, result);
	}

	private String process(String test) {
		if (StringUtils.isBlank(test)) {
			test = "None";
		}
		return test;
	}
}
