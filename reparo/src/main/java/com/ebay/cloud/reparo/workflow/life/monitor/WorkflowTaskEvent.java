package com.ebay.cloud.reparo.workflow.life.monitor;

import java.util.Map;

import com.ebay.cloud.reparo.workflow.tasks.BaseTask;
import com.ebay.cloud.reparo.workflow.tasks.TaskLifeMonitor;


public class WorkflowTaskEvent {

	private TaskLifeMonitor taskLifeMonitor;
	private TaskMonitorEventType type;
	private Map<String, Object> data;
	
	public WorkflowTaskEvent(TaskLifeMonitor monitor,TaskMonitorEventType taskEventType,Map<String,Object> data){
		this.taskLifeMonitor = monitor;
		this.type = taskEventType;
		this.data = data;
	}
	
	public TaskLifeMonitor getTask(){
		return this.taskLifeMonitor;
	}
	public TaskMonitorEventType getEventType(){
		return this.type;
	}
	
	public Map<String, Object> getData(){
		return this.data;
	}
}
