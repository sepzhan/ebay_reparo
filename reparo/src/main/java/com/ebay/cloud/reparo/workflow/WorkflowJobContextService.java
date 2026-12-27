package com.ebay.cloud.reparo.workflow;

import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;

import com.ebay.cloud.reparo.workflow.tasks.TaskContext;
import com.ebay.cloud.reparo.workflow.tasks.TaskOutput;
import net.sf.json.JSONObject;

import java.util.List;
import java.util.Map;

/***
 * Workflow Job Context Service
 * 
 * @author xingczhang
 *
 */
public interface WorkflowJobContextService {
	public JobId getWorkflowJobId();

	public String getWorkflowJobOwner();

	public JSONObject getWorkflowJobInput();

	public JSONObject getWorkflowJobResult();

	public void setInWorkflowResult(Object key, Object value) throws JobException;

	public void pauseWorkflowJob() throws Exception;

	public void delayWorkflowJob(int delaySeconds);

	public StatusUpdateData changeWorkflowJobData(JobStatusEnum status, final String statusMessage);

	public StatusUpdateData changeWorkflowJobData(JobStatusEnum status, Throwable ex, String statusMessage);

	public TaskStatusData addTaskStatusIfNotExists(String taskId, String taskName);

	public Boolean updateTaskStatusData(TaskStatusData taskStatusData, String methodName, Object value);

	public Boolean isWorkflowJobDone();

	public void completeTaskInSummer(TaskContext taskContext, TaskOutput taskOutput) throws Exception;

	public Map<String, Map<String, WorkflowEngineTask>> getTaskGroup();

	public void refreshTaskMap();

	public void refreshTaskGroup(Map<String, List<WorkflowEngineTask>> nextTasksByGroup);

	public void initializeTaskMap();

	public void updateTaskOutput(TaskStatusData taskStatusData, JSONObject result, TaskOutput taskOutput);

	void resetTaskStatus(String taskId, String taskName);

	TaskOutput initTaskStatusAndGetOutput(WorkflowEngineTask task);
}
