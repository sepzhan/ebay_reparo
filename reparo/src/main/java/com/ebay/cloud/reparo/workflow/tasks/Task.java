package com.ebay.cloud.reparo.workflow.tasks;

public interface Task extends ValidateInput {
	TaskExecutionResult process(TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception;
}
