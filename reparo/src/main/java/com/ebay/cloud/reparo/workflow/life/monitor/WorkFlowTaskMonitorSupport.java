package com.ebay.cloud.reparo.workflow.life.monitor;


import java.util.Map;

import com.ebay.cloud.reparo.workflow.tasks.TaskLifeMonitor;

public class WorkFlowTaskMonitorSupport {

	private TaskLifeMonitor taskLifeMonitor;

	private WorkflowTaskMonitorListener listeners[] = new WorkflowTaskMonitorListener[0];

	public WorkFlowTaskMonitorSupport(TaskLifeMonitor monitor) {
		this.taskLifeMonitor = monitor;

	}

	public void addListener(WorkflowTaskMonitorListener listener) {
		synchronized (listeners) {
			WorkflowTaskMonitorListener results[] = new WorkflowTaskMonitorListener[listeners.length + 1];
			for (int i = 0; i < listeners.length; i++)
				results[i] = listeners[i];
			results[listeners.length] = listener;
			listeners = results;
		}

	}

	public void fireEvent(TaskMonitorEventType type, Map<String, Object> data) throws Exception {
		for (WorkflowTaskMonitorListener lifeCycleListener : listeners) {
			lifeCycleListener.processEvent(new WorkflowTaskEvent(taskLifeMonitor, type, data));
		}
	}
}
