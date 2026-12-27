package com.ebay.cloud.reparo.workflow.tasks;

import javax.xml.bind.annotation.XmlEnum;
import javax.xml.bind.annotation.XmlType;

@XmlType(name = "TaskExecutionStatus")
@XmlEnum
public enum TaskExecutionStatus {

	SCHEDULED, RUNNING, COMPLETED, CANCELLED, PAUSED, FAILED, CANCEL_IN_PROGRESS, UNKNOWN, WARNING;

	public String value() {
		return name();
	}

	public static TaskExecutionStatus fromValue(String v) {
		return valueOf(v);
	}

}