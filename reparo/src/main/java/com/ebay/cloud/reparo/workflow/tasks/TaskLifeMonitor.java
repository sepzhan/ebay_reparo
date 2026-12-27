package com.ebay.cloud.reparo.workflow.tasks;

import com.ebay.cloud.reparo.workflow.life.monitor.TaskMonitorEventType;

public interface TaskLifeMonitor {
	
	 public static TaskMonitorEventType START = TaskMonitorEventType.START;
	 public static TaskMonitorEventType STOP = TaskMonitorEventType.STOP;
	 public static TaskMonitorEventType PAUSE = TaskMonitorEventType.PAUSEJOB;
	 public static TaskMonitorEventType REGISTERWAKEUP = TaskMonitorEventType.REGISTERWAKEUP;
	

}
