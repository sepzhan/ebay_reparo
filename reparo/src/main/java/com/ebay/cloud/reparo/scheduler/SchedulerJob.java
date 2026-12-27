package com.ebay.cloud.reparo.scheduler;

import com.ebay.cloud.reparo.api.data.Entity;

public interface SchedulerJob {
	void execute(ExecutionContext ctx) throws JobException;
	Entity describe();
}
