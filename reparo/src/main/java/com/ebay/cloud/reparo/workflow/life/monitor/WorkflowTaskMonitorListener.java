package com.ebay.cloud.reparo.workflow.life.monitor;

public interface WorkflowTaskMonitorListener {

	public void processEvent(WorkflowTaskEvent event) throws Exception;
}
