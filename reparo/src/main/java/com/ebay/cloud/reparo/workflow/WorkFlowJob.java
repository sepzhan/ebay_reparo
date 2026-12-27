package com.ebay.cloud.reparo.workflow;

import java.io.PrintWriter;
import java.io.StringWriter;

import java.util.*;

import com.ebay.cloud.reparo.workflow.engine.WorkflowEngineClient;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.tasks.CancelTask;
import com.ebay.cloud.reparo.jobs.tasks.CleanupTask;
import com.ebay.cloud.reparo.jobs.tasks.DoneTask;
import com.ebay.cloud.reparo.jobs.tasks.ErrorTask;
import com.ebay.cloud.reparo.jobs.tasks.InitialTask;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;

import com.ebay.cloud.reparo.workflow.entity.WorkflowInstanceEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;

// TODO Task slice according to the size of parallel task collection
/***
 * Workflow job for scheduler
 * 
 * @author xingczhang
 *
 */
public class WorkFlowJob implements SchedulerJob {

	private Map<String, Map<String, WorkflowEngineTask>> taskGroup;
	private WorkflowJobTaskScheduler workflowJobTaskScheduler;

	@Override
	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_JOB, null,
				"Work flow job.");
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		WorkflowJobContext jobContext;
		try {
			jobContext = new WorkflowJobContext(ctx, SchedulerManager.getInstance());
			workflowJobTaskScheduler = new WorkflowJobTaskScheduler(jobContext);
			workflowJobTaskScheduler.initializeTaskMap();
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Failure initializing WorkflowJobContext");
			throw new JobException("Failure initializing WorkflowJobContext", e);
		}

		String workflowInstanceId = null;
		String projectId = null;
		Integer taskMergeCount = 1;

		try {
			JSONObject jsonResult = jobContext.getJsonResult();
			final JSONObject jsonInput = jobContext.getJsonInput();
			String userName = jobContext.getWorkflowJobContextService().getWorkflowJobOwner();
			if (!jsonResult.containsKey(WorkflowConstants.WORKFLOW_INITIALIZED)
					|| !jsonResult.getBoolean(WorkflowConstants.WORKFLOW_INITIALIZED)) {
				init(jobContext);
				jobContext.setInResult(WorkflowConstants.WORKFLOW_INITIALIZED, true);
			}

			jsonResult = jobContext.getJsonResult();
			if (jsonResult.containsKey(WorkflowConstants.WORKFLOW_INSTANCE_ID)
					|| jsonResult.containsKey(WorkflowConstants.WORKFLOW_INSTANCE_ID_LEGACY)) {
				workflowInstanceId = jsonResult.containsKey(WorkflowConstants.WORKFLOW_INSTANCE_ID)
						? jsonResult.get(WorkflowConstants.WORKFLOW_INSTANCE_ID).toString()
						: jsonResult.get(WorkflowConstants.WORKFLOW_INSTANCE_ID_LEGACY).toString();
				projectId = jsonResult.get(WorkflowConstants.WORKFLOW_PROJECT_ID).toString();
				if (jsonResult.containsKey(WorkflowConstants.WORKFLOW_EXECUTION_ACTIVATE_TIME)
						&& jsonResult.containsKey(WorkflowConstants.WORKFLOW_EXECUTION_TIMEOUT)) {
					int timeout = jsonResult.getInt(WorkflowConstants.WORKFLOW_EXECUTION_TIMEOUT);
					long activateTime = Long
							.parseLong(jsonResult.getString(WorkflowConstants.WORKFLOW_EXECUTION_ACTIVATE_TIME));
					if (((new Date()).getTime() / 1000) > activateTime + timeout) {
						LOG.WARN(this, String.format("Time out for this job: %s. End job now.", jobContext.getJobId()));
						throw new Exception("Time out waiting for job to complete. Timeout Value is set as " + timeout);
					}
				}

				if (jsonResult.containsKey(WorkflowConstants.WORKFLOW_EXECUTION_TASK_MERGE_COUNT)) {
					taskMergeCount = jsonResult.getInt(WorkflowConstants.WORKFLOW_EXECUTION_TASK_MERGE_COUNT);
				}

				if (jobContext.getJobStatus() == JobStatusEnum.CANCEL_IN_PROGRESS) {
					cancel(jobContext, projectId, workflowInstanceId);
					return;
				}
			} else {
				String workflowDefinitionKey = jsonInput.getString(WorkflowConstants.WORKFLOW_DEFINITION_KEY);
				if (StringUtils.isBlank(workflowDefinitionKey)) {
					workflowDefinitionKey = jsonInput.getString(WorkflowConstants.WORKFLOW_DEFINITION_KEY_LEGACY);
				}
				String workflowInputs = jsonInput.getString(WorkflowConstants.WORK_FLOW_INPUT);
				if (StringUtils.isBlank(workflowInputs)) {
					workflowInputs = "{}";
				}
				String workflowClusterName = jsonInput.getString(WorkflowConstants.WORKFLOW_CLUSTER_NAME);

				projectId = jsonInput.getString(WorkflowConstants.WORKFLOW_PROJECT_ID);

				ObjectNode workflowInputsJson = JacksonUtil.readValue(workflowInputs, ObjectNode.class);
				if (workflowInputsJson == null) {
					String errorMessage = "Error workflow inputs detected, the inputs cannot be parsed as json: "
							+ workflowInputs;
					LOG.ERROR(this, errorMessage);
					jobContext.setInResult(JobConstants.REASON, errorMessage);
					jobContext.changeJobData(JobStatusEnum.ERROR, "SUMMER: " + errorMessage);
					error(jobContext, projectId, "");
					return;
				}

				if (!workflowInputsJson.has(WorkflowConstants.WORKFLOW_OWNER)) {
					LOG.WARN(this, String.format("No workflow:owner detected, use owner %s for job %s", userName,
							jobContext.getJobId().toString()));
					workflowInputsJson.put(WorkflowConstants.WORKFLOW_OWNER, userName);
				}
				workflowInputsJson.put(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_JOB_ID, ctx.getJobId().toString());
				workflowInputsJson.put(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_HOST, PaasContext.getProperty("reparo.uri"));
				String triggerType = workflowInputsJson.has(WorkflowConstants.WORKFLOW_TRIGGER_TYPE)
						? workflowInputsJson.get(WorkflowConstants.WORKFLOW_TRIGGER_TYPE).asText() : "";
				if (WorkflowManager.instance().needDoubleAuthentication(triggerType)) {
					userName = WorkflowEngineClient.EXECUTION_ENGINE_ACCOUNT;
				}
				WorkflowInstanceEntity entity = WorkflowManager.instance().startWorkflow(projectId,
						workflowDefinitionKey, workflowInputsJson.toString(), userName);
				workflowInstanceId = entity.getId();

				if (StringUtils.isBlank(workflowInstanceId)) {
					String errorMessage = "Failed to trigger workflow instance of job: "
							+ jobContext.getJobId().toString();
					LOG.ERROR(this, errorMessage);
					jobContext.setInResult(JobConstants.REASON, errorMessage);
					jobContext.changeJobData(JobStatusEnum.ERROR, "SUMMER: " + errorMessage);
					error(jobContext, projectId, "");
					return;
				}

				jobContext.setInResult(WorkflowConstants.WORKFLOW_INSTANCE_ID, workflowInstanceId);
				jobContext.setInResult(WorkflowConstants.WORKFLOW_INSTANCE_ID_LEGACY, workflowInstanceId);
				jobContext.setInResult(WorkflowConstants.WORKFLOW_DEFINITION_ID, entity.getProcessDefinitionId());
				jobContext.setInResult(WorkflowConstants.WORKFLOW_DEFINITION_ID_LEGACY,
						entity.getProcessDefinitionId());
				jobContext.setInResult(WorkflowConstants.WORKFLOW_PROJECT_ID, projectId);
				jobContext.setInResult(WorkflowConstants.WORKFLOW_EXECUTION_ACTIVATE_TIME, new Date().getTime() / 1000);
				if (entity.getProcessVariables() != null) {
					if (entity.getProcessVariables().get(WorkflowConstants.WORKFLOW_EXECUTION_TIMEOUT) != null) {
						String timeout = entity.getProcessVariables().get(WorkflowConstants.WORKFLOW_EXECUTION_TIMEOUT)
								.toString();
						try {
							Integer timeoutValue = Integer.parseInt(timeout);
							jobContext.setInResult(WorkflowConstants.WORKFLOW_EXECUTION_TIMEOUT, timeoutValue);
							LOG.DEBUG(this, String.format("Init timeout value for %s: %d",
									entity.getProcessDefinitionId(), timeoutValue));
						} catch (Exception e) {
							throw new Exception("Parse timeout error: " + timeout + " is not a legal number");
						}
					}

					if (entity.getProcessVariables()
							.get(WorkflowConstants.WORKFLOW_EXECUTION_TASK_MERGE_COUNT) != null) {
						String taskMergeCountStr = entity.getProcessVariables()
								.get(WorkflowConstants.WORKFLOW_EXECUTION_TASK_MERGE_COUNT).toString();
						try {
							taskMergeCount = Integer.parseInt(taskMergeCountStr);
							jobContext.setInResult(WorkflowConstants.WORKFLOW_EXECUTION_TASK_MERGE_COUNT,
									taskMergeCount);
							LOG.DEBUG(this, String.format("Init taskMergeCount value for %s: %d",
									entity.getProcessDefinitionId(), taskMergeCount));
						} catch (Exception e) {
							throw new Exception(
									"Parse taskMergeCount error: " + taskMergeCountStr + " is not a legal number");
						}
					}
				}
				jobContext.setInResult(WorkflowConstants.WORKFLOW_CLUSTER_NAME, workflowClusterName);

				LOG.INFO(this, "[*] startWorkflowInstanceByKey with WorkflowInstance ID: " + workflowInstanceId);
			}

			workflowJobTaskScheduler.processPendingWorkerTasks(projectId, workflowInstanceId, userName, taskMergeCount);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Scheduled error job: " + jobContext.getJobId().toString());
			jobContext.setInResult(JobConstants.REASON, e.getMessage());
			jobContext.changeJobData(JobStatusEnum.ERROR, getExceptionDetails(e));
			error(jobContext, projectId, workflowInstanceId);
		}

		if (WorkflowManager.instance().isWorkflowInstanceDone(projectId, workflowInstanceId)) {
			done(jobContext);
		} else {
			if (jobContext.getJobStatus() == JobStatusEnum.CANCEL_IN_PROGRESS) {
				cancel(jobContext, projectId, workflowInstanceId);
			}
		}
		workflowJobTaskScheduler.refreshTaskMap();
	}

	private Boolean init(JobContext jobContext) {
		Boolean result = false;
		InitialTask task = new InitialTask();
		try {
			if (task.execute(jobContext)) {
				result = true;
			} else {
				jobContext.changeJobData(JobStatusEnum.ERROR, "Job completed with failures.");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not InitialTask for WorkFlowJob");
		}
		return result;
	}

	private Boolean error(JobContext jobContext, final String projectId, final String processInstanceId) {
		if (!WorkflowManager.instance().isWorkflowInstanceDone(projectId, processInstanceId)) {
			try {
				WorkflowManager.instance().endWorkflowInstance(projectId, processInstanceId);
			} catch (Exception ex) {
				LOG.ERROR(this, ex, "Error when ending process instance: " + processInstanceId);
			}
		}
		return error(jobContext);
	}

	private Boolean error(JobContext jobContext) {
		Boolean result = false;
		ErrorTask task = new ErrorTask();
		try {
			task.execute(jobContext);
			CleanupTask cleanuptask = new CleanupTask();
			cleanuptask.execute(jobContext);
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					jobContext.getTarget(),
					jobContext.describe(false,
							new String[] { WorkflowConstants.WORK_FLOW_INPUT,
									WorkflowConstants.WORKFLOW_DEFINITION_KEY }),
					jobContext.getJobStateData().getOwner());
			result = true;
		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
		return result;
	}

	private Boolean cancel(JobContext jobContext, final String projectId, final String workflowInstanceId) {
		Boolean result = false;
		try {
			try {
				if (StringUtils.isNotBlank(projectId) && StringUtils.isNotBlank(workflowInstanceId)) {
					WorkflowManager.instance().endWorkflowInstance(projectId, workflowInstanceId);
				}
			} catch (Exception e) {
				// ignore
			}

			CancelTask task = new CancelTask();
			task.execute(jobContext);
			CleanupTask cleanuptask = new CleanupTask();
			cleanuptask.execute(jobContext);
			result = true;
		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
		return result;
	}

	private Boolean done(JobContext jobContext) {
		Boolean result = false;

		try {
			DoneTask task = new DoneTask();
			task.execute(jobContext);
			CleanupTask cleanuptask = new CleanupTask();
			cleanuptask.execute(jobContext);
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.workflow, MessagingManager.TYPE.WORKFLOW,
					jobContext.getTarget(),
					jobContext.describe(true,
							new String[] { WorkflowConstants.WORK_FLOW_INPUT,
									WorkflowConstants.WORKFLOW_DEFINITION_KEY }),
					jobContext.getJobStateData().getOwner());
			result = true;
		} catch (Exception e) {
			LOG.ERROR(this, e, e.getMessage());
		}
		return result;
	}

	private String getExceptionDetails(Exception e) {
		try {
			StringWriter stringWriter = new StringWriter();
			PrintWriter writer = new PrintWriter(stringWriter);
			e.printStackTrace(writer);
			StringBuffer buffer = stringWriter.getBuffer();
			return buffer.toString();
		} catch (Exception e2) {
			return e.toString();
		}
	}
}
