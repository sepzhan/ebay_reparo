package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang3.StringUtils;

@TaskDescription(description = "delay job for some time", mockable = false, outputExample = "delay job for 60 seconds")
public class DelayJobTask extends BaseTask {

	@TaskInput(required = true, alias = "delay", description = "seconds to delay the job,default to 60s")
	private String delaytime;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		delaytime = taskContext.getTaskStringFormProperty("delay");
		if (StringUtils.isBlank(delaytime)) {
			delaytime = "60";
		}
		return true;
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		try {
			delayWorkflowJob(Integer.parseInt(delaytime));
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, "delay job for " + delaytime + " seconds");
		} catch (Exception e) {
			return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, "fail to delay job");
		}

	}
}
