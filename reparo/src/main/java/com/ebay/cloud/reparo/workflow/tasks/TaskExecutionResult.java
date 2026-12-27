package com.ebay.cloud.reparo.workflow.tasks;

public class TaskExecutionResult {

	private TaskExecutionStatus status;
	private String result;

	public TaskExecutionResult(TaskExecutionStatus status, String result) {
		this.status = status;
		this.result = result;
	}

	public TaskExecutionStatus getStatus() {
		return status;
	}

	public void setStatus(TaskExecutionStatus status) {
		this.status = status;
	}

	public String getResult() {
		return result;
	}

	public void setResult(String result) {
		this.result = result;
	}

}
