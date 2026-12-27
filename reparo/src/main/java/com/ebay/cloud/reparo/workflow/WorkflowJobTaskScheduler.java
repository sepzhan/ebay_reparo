package com.ebay.cloud.reparo.workflow;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;
import org.quartz.TriggerUtils;
import org.quartz.impl.triggers.SimpleTriggerImpl;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.entity.WorkflowInstanceEntity;
import com.ebay.cloud.reparo.workflow.tasks.ErrorJobTask;
import com.ebay.cloud.reparo.workflow.tasks.Schedulable;
import com.ebay.cloud.reparo.workflow.tasks.TaskContext;
import com.ebay.cloud.reparo.workflow.tasks.TaskContextImpl;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionStatus;
import com.ebay.cloud.reparo.workflow.tasks.TaskOutput;
import com.ebay.cloud.reparo.workflow.tasks.TaskRepositoryService;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import net.sf.json.JSON;
import net.sf.json.JSONArray;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

/***
 * Workflow job Task Scheduler
 * 
 * @author xingczhang
 *
 */
public class WorkflowJobTaskScheduler {
	private WorkflowJobContext jobContext;

	public WorkflowJobTaskScheduler(WorkflowJobContext jobContext) {
		this.jobContext = jobContext;
	}

	public void refreshTaskMap() {
		jobContext.getWorkflowJobContextService().refreshTaskMap();
	}

	public void initializeTaskMap() {
		jobContext.getWorkflowJobContextService().initializeTaskMap();
	}

	public void processPendingWorkerTasks(String projectId, String workflowInstanceId, String userName,
			Integer taskMergeCount) throws Exception {
		if (taskMergeCount == null || taskMergeCount < 1
				|| !PaasContext.getBooleanProperty("workflow.engine.process.task.merge.enabled", true)) {
			taskMergeCount = 1;
		} else if (taskMergeCount > PaasContext.getIntProperty("workflow.engine.process.task.merge.max.count", 10)) {
			taskMergeCount = PaasContext.getIntProperty("workflow.engine.process.task.merge.max.count", 10);
		}

		for (Integer index = 0; index < taskMergeCount; index++) {
			if (index != 0) {
				// If one delay job called, we will skip the merge
				String triggerStr = jobContext.getContext().getTriggerDescription();
				if (StringUtils.isNotBlank(triggerStr)) {
					try {
						JSONObject triggerInJson = JSONObject.fromObject(triggerStr);
						if (triggerInJson.containsKey("previousFireTime")
								&& StringUtils.isNotBlank(triggerInJson.getString("previousFireTime"))
								&& triggerInJson.containsKey("nextFireTime")
								&& StringUtils.isNotBlank(triggerInJson.getString("nextFireTime"))) {
							DateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

							Date previousFireTime = df.parse(triggerInJson.getString("previousFireTime"));
							Date nextFireTime = df.parse(triggerInJson.getString("nextFireTime"));

							SimpleTriggerImpl trigger = new SimpleTriggerImpl();
							trigger.setPreviousFireTime(previousFireTime);
							List<Date> computedNextFireTime = TriggerUtils.computeFireTimesBetween(trigger, null,
									previousFireTime, nextFireTime);
							if (computedNextFireTime.size() > 1) {
								LOG.INFO(this, "Skip the task merge due to job delay detected: " + triggerStr);
								break;
							}
						} else {
							LOG.INFO(this, "Skip the task merge due to job delay detected: " + triggerStr);
							break;
						}
					} catch (Exception e) {
						LOG.ERROR(this, e, "Failed to compare the nextFireTime: " + triggerStr);
					}
				}
			}

			List<WorkflowEngineTask> nextTasks = WorkflowManager.instance().findNextTasks(workflowInstanceId);
			if (nextTasks == null || nextTasks.size() == 0) {
				if (WorkflowManager.instance().isWorkflowInstanceDone(projectId, workflowInstanceId)) {
					break;
				}
				// job should end automatically
				throw new Exception("No pending tasks found.");
			}
			if (nextTasks.size() > PaasContext.getIntProperty("workflow.parallel.task.threshold", 100)) {
				throw new Exception("parallel tasks should be less than 100");
			}
			TaskExecutionStatus taskExecutionStatus = scheduleTasksByGroup(jobContext, nextTasks, projectId,
					workflowInstanceId, userName);
			if (taskExecutionStatus == null || taskExecutionStatus == TaskExecutionStatus.FAILED) {
				if (nextTasks != null && nextTasks.size() > 0) {
					TaskStatusData taskStatusData = jobContext.getJobStateData()
							.getTaskStatus(nextTasks.get(0).getTaskDefinitionKey());
					if (taskStatusData != null) {
						JSON res = taskStatusData.getResult();
						if (!(res instanceof JSONNull)) {
							JSONObject result = (JSONObject) taskStatusData.getResult();
							if (result != null && !result.isEmpty() && result.containsKey("output")) {
								JSONObject output = result.getJSONObject("output");
								if (nextTasks != null && nextTasks.size() == 1 && nextTasks.get(0).getTaskDefinitionKey()
										.startsWith(ErrorJobTask.class.getSimpleName())) {
									throw new Exception("Job is marked failed: " + output.toString());
								} else {
									throw new Exception("Task execution failed: " + output.toString());
								}
							}
						}
						throw new Exception("Job is marked failed");
					}
				}
				throw new Exception("Task execution failed");
			}

			// if (taskMergeCount > 1 && tasks.size() > 1) {
			// break;
			// }
		}
	}

	private TaskExecutionStatus scheduleTasksByGroup(final WorkflowJobContext jobContext,
			final List<WorkflowEngineTask> nextTasks, final String projectId, final String workflowInstanceId,
			final String userName) throws Exception {
		Map<String, Map<String, WorkflowEngineTask>> taskGroup = jobContext.getWorkflowJobContextService()
				.getTaskGroup();
		if (nextTasks == null || nextTasks.isEmpty()) {
			return TaskExecutionStatus.COMPLETED;
		}

		// Group new tasks by definition key
		Map<String, List<WorkflowEngineTask>> nextTasksByGroup = new HashMap<>();
		List<Future<TaskExecutionStatus>> futures = new ArrayList<>();
		for (int index = 0; index < nextTasks.size(); index++) {
			WorkflowEngineTask currentTask = nextTasks.get(index);
			String currentTaskDefinitionKey = currentTask.getTaskDefinitionKey();
			if (!nextTasksByGroup.containsKey(currentTaskDefinitionKey)) {
				List<WorkflowEngineTask> pendingTasks = new ArrayList<>();
				nextTasksByGroup.put(currentTaskDefinitionKey, pendingTasks);
			}
			nextTasksByGroup.get(currentTaskDefinitionKey).add(currentTask);
		}

		// Refresh task group in context
		jobContext.getWorkflowJobContextService().refreshTaskGroup(nextTasksByGroup);

		// Schedule
		ExecutorService executor = PaasContext.newFixedThreadPool(
				PaasContext.getIntProperty("workflow.parallel.task.threads", 2),
				PaasContext.getIntProperty("workflow.task.execution.time", 3600) * 1000); // TimeUnit.MILLISECONDS

		for (String taskDefinitionKey : nextTasksByGroup.keySet()) {
			final List<WorkflowEngineTask> nextTasksInSameGroup = nextTasksByGroup.get(taskDefinitionKey);

			if (taskGroup.get(taskDefinitionKey).size() == 1) {
				final WorkflowEngineTask workflowEngineTask = nextTasksInSameGroup.get(0);
				futures.add(executor.submit(new Callable<TaskExecutionStatus>() {
					@Override
					public TaskExecutionStatus call() throws Exception {
						return scheduleSingleTask(jobContext, workflowEngineTask, projectId, workflowInstanceId,
								userName);
					}
				}));
			} else {
				futures.add(executor.submit(new Callable<TaskExecutionStatus>() {
					@Override
					public TaskExecutionStatus call() throws Exception {
						return scheduleParallelTasks(nextTasksInSameGroup, jobContext, projectId, workflowInstanceId);
					}
				}));
			}
		}

		List<TaskExecutionStatus> groupTaskExecutionStatus = new ArrayList<>();
		for (Future<TaskExecutionStatus> future : futures) {
			TaskExecutionStatus taskExecutionStatus = TaskExecutionStatus.FAILED;
			try {
				taskExecutionStatus = future.get(PaasContext.getIntProperty("workflow.task.execution.time", 3600),
						TimeUnit.SECONDS);
			} catch (Exception e) {
				LOG.ERROR(this, e.getMessage());
			}
			groupTaskExecutionStatus.add(taskExecutionStatus);
		}
		try {
			executor.shutdown();
			// Wait until all threads are finish
			executor.awaitTermination(PaasContext.getIntProperty("workflow.task.execution.time", 3600),
					TimeUnit.SECONDS);
		} catch (Exception ex) {
			executor.shutdownNow();
		}

		for (TaskExecutionStatus taskExecutionStatus : groupTaskExecutionStatus) {
			if (taskExecutionStatus == null || taskExecutionStatus.equals(TaskExecutionStatus.FAILED)) {
				return TaskExecutionStatus.FAILED;
			}
		}

		return TaskExecutionStatus.COMPLETED;
	}

	private TaskExecutionStatus scheduleSingleTask(final WorkflowJobContext jobContext, final WorkflowEngineTask task,
			final String projectId, final String workflowInstanceId, final String userName) throws Exception {
		TaskOutput output = jobContext.getWorkflowJobContextService().initTaskStatusAndGetOutput(task);
		return scheduleTask(jobContext, task, output, projectId, workflowInstanceId);
	}

	private TaskExecutionStatus scheduleParallelTasks(final List<WorkflowEngineTask> tasks,
			final WorkflowJobContext jobContext, final String projectId, final String workflowInstanceId)
			throws Exception {
		if (tasks == null || tasks.isEmpty()) {
			return TaskExecutionStatus.COMPLETED;
		}

		Integer threadCount = PaasContext.getIntProperty("workflow.parallel.task.threads." + projectId, 10);
		if (threadCount == null || threadCount <= 0 || threadCount > 20) {
			threadCount = 10;
		}
		ExecutorService executor = PaasContext.newFixedThreadPool(threadCount,
				PaasContext.getIntProperty("workflow.task.execution.time", 3600) * 1000); // TimeUnit.MILLISECONDS

		List<WorkflowEngineTask> taskGroup = new ArrayList<>();

		List<Future<TaskExecutionStatus>> futures = new ArrayList<>();

		String taskDefinationKey = tasks.get(0).getTaskDefinitionKey();
		Map<String, WorkflowEngineTask> reenterList = jobContext.getWorkflowJobContextService().getTaskGroup()
				.get(taskDefinationKey);

		List<String> keySet = new ArrayList<>(reenterList.keySet());
		Collections.sort(keySet);
		for (int index = 0; index < keySet.size(); index++) {
			WorkflowEngineTask currentTask = reenterList.get(keySet.get(index));
			taskGroup.add(currentTask);
		}

		ParallelTaskResults parallelTaskResults = scheduleOneTaskGroup(taskGroup, executor, jobContext, projectId,
				workflowInstanceId);
		futures.addAll(parallelTaskResults.futures);

		List<TaskExecutionStatus> parallelExecutionStatus = new ArrayList<>();
		try {
			executor.shutdown();
			// Wait until all threads are finish
			executor.awaitTermination(3600, TimeUnit.SECONDS);
			
			for (Future<TaskExecutionStatus> future : futures) {
				TaskExecutionStatus taskExecutionStatus = TaskExecutionStatus.FAILED;
				try {
					if (future.isDone()) {
						taskExecutionStatus = future.get(PaasContext.getIntProperty("workflow.task.execution.time", 3600),
								TimeUnit.SECONDS);
					}
				} catch (Exception e) {
					LOG.ERROR(this, e,
							String.format("[%s]Failed to execute task: %s", e.getClass().getSimpleName(), e.getMessage()));
				}
				parallelExecutionStatus.add(taskExecutionStatus);
			}
			
		} catch (Exception ex) {
			executor.shutdownNow();
		}

		for (TaskExecutionStatus taskExecutionStatus : parallelExecutionStatus) {
			if (taskExecutionStatus == null) {
				return TaskExecutionStatus.FAILED;
			}
		}
		return TaskExecutionStatus.COMPLETED;
	}

	private ParallelTaskResults scheduleOneTaskGroup(final List<WorkflowEngineTask> tasks, ExecutorService executor,
			final WorkflowJobContext jobContext, final String projectId, final String workflowInstanceId)
			throws Exception {
		if (tasks == null || tasks.isEmpty()) {
			return new ParallelTaskResults();
		}

		// Prepare tasks
		String originTaskDefinationKey = tasks.get(0).getTaskDefinitionKey();
		for (int taskIndex = 0; taskIndex < tasks.size(); taskIndex++) {
			final TaskContextImpl task = (TaskContextImpl) tasks.get(taskIndex);

			String taskDefinitionKey = task.getTaskDefinitionKey() + "__" + taskIndex;

			task.setTaskDefinitionKey(taskDefinitionKey);
			task.setProjectId(projectId);

			jobContext.getWorkflowJobContextService().addTaskStatusIfNotExists(taskDefinitionKey, task.getName());
		}

		// Schedule
		List<TaskOutput> outputs = new ArrayList<>();
		List<Future<TaskExecutionStatus>> futures = new ArrayList<>();
		for (WorkflowEngineTask task : tasks) {
			final TaskOutput taskOutput = new TaskOutput(originTaskDefinationKey);
			outputs.add(taskOutput);
			Future<TaskExecutionStatus> future = scheduleTaskAsynchronous(task, taskOutput, executor, jobContext,
					projectId, workflowInstanceId);
			futures.add(future);
		}

		ParallelTaskResults firstRoundTasksResults = new ParallelTaskResults();
		firstRoundTasksResults.setFutures(futures);
		firstRoundTasksResults.setOutputs(outputs);

		return firstRoundTasksResults;
	}

	private Future<TaskExecutionStatus> scheduleTaskAsynchronous(final WorkflowEngineTask workflowEngineTask,
			final TaskOutput taskOutput, ExecutorService executor, final WorkflowJobContext jobContext,
			final String projectId, final String workflowInstanceId) {
		final TaskOutput targetTaskOutput = taskOutput != null ? taskOutput
				: new TaskOutput(workflowEngineTask.getTaskDefinitionKey());

		return executor.submit(new Callable<TaskExecutionStatus>() {
			@Override
			public TaskExecutionStatus call() throws Exception {
				return scheduleTask(jobContext, workflowEngineTask, targetTaskOutput, projectId, workflowInstanceId);
			}
		});
	}

	private TaskExecutionStatus scheduleTask(final WorkflowJobContext jobContext, final WorkflowEngineTask workflowTask,
			TaskOutput workerTaskOutput, final String projectId, final String workflowInstanceId) throws Exception {

		jobContext.getWorkflowJobContextService().changeWorkflowJobData(JobStatusEnum.EXECUTING,
				"Executing task: " + workflowTask.getName());

		((TaskContextImpl) workflowTask).setProjectId(projectId);

		String taskClassName = TaskRepositoryService.instance()
				.resolveTaskClassName(workflowTask.getTaskDefinitionKey());
		final Schedulable schedulable = TaskRepositoryService.instance().resolveTaskInstance(taskClassName);

		TaskExecutionStatus taskExecutionStatus = schedulable.execute(jobContext.getWorkflowJobContextService(),
				(TaskContext) workflowTask, workerTaskOutput);

		if (taskExecutionStatus == TaskExecutionStatus.FAILED) {
			jobContext.getWorkflowJobContextService().changeWorkflowJobData(JobStatusEnum.ERROR,
					workflowTask.getName() + "(" + workflowTask.getTaskDefinitionKey() + ") task failed with output: "
							+ JacksonUtil.toJSon(workerTaskOutput.getOutput()));
			throw new Exception(taskClassName + " task failed");
		}
		return taskExecutionStatus;
	}

	public static class ParallelTaskResults {
		private List<Future<TaskExecutionStatus>> futures;
		private List<TaskOutput> outputs;

		public List<Future<TaskExecutionStatus>> getFutures() {
			return futures;
		}

		public void setFutures(List<Future<TaskExecutionStatus>> futures) {
			this.futures = futures;
		}

		public List<TaskOutput> getOutputs() {
			return outputs;
		}

		public void setOutputs(List<TaskOutput> outputs) {
			this.outputs = outputs;
		}
	}
}
