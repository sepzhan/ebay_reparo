package com.ebay.cloud.reparo.scheduler;

public enum JobStatusEnum {
	
	SUBMITTED,
	EXECUTING,
	CANCEL_IN_PROGRESS, //to a job this status is equivalent to EXECUTING, except to mark that a cancel request is in progress
	PAUSED,
	COMPLETED,
	ERROR,
	CANCELLED,
	UNKNOWN,
	WARNING
}
