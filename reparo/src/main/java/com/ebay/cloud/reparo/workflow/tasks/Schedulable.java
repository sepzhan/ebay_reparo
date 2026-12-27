package com.ebay.cloud.reparo.workflow.tasks;

import com.ebay.cloud.reparo.workflow.WorkflowJobContextService;

public interface Schedulable {
	public TaskExecutionStatus execute(WorkflowJobContextService workflowJobContextService,
			TaskContext workerTaskContext, TaskOutput workerTaskOutput) throws Exception;

}
