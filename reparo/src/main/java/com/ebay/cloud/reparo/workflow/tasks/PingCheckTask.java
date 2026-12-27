package com.ebay.cloud.reparo.workflow.tasks;

import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonObject;

@TaskDescription(description = "Ping target host and return the result", mockable = true, outputExample = "{\"pingable\": false}")
public class PingCheckTask extends BaseTask {

	@TaskInput(required = true, description = "The target host to check")
	private String host;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		host = taskContext.getTaskStringFormProperty("host");
		return validateRequiredInputs(taskContext);
	}

	@Override

	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception{
		Boolean pingable = NetworkUtil.pingUsingBash(host);

		JsonObject jsonObject = new JsonObject();
		jsonObject.addProperty("pingable", pingable);
		jsonObject.addProperty("host", host);
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, jsonObject.toString());
	}
}
