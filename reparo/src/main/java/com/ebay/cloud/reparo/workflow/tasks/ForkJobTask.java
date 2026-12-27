package com.ebay.cloud.reparo.workflow.tasks;

import java.util.UUID;

import com.ebay.cloud.reparo.scheduler.JobUtils;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobId;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.node.BaseJsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonObject;
import net.sf.json.JSON;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.WorkflowJobContext;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;

import net.sf.json.JSONObject;
import org.quartz.JobKey;

@TaskDescription(description = "Fork one sub-workflow or one Reparo job", outputExample = "{" + "\"stage\":\"DONE\","
		+ "\"id\":\"ASSET00443115\"," + "\"name\":\"ASSET00443115\"," + "\"details\":{\"totalTargets\":1,"
		+ "    \"completedTargets\":0," + "    \"erroredTargets\":0," + "    \"skippedTargets\":1" + "},"
		+ "\"targets\":\"ASSET00443115\"," + "\"JOB_TYPE\":\"Poweron\","
		+ "\"REMEDIATE_C3_HYPERVISOR_OPERATION\":\"power on\"," + "\"REMEDIATE_C3_HYPERVISOR_EXCEPTION_NOTIFY\":true,"
		+ "\"input\":{\"id\":\"ASSET00443115\",\"type\":\"asset\",\"parent\":\"SLC:SLC02:02-314:16:04\",\"name\":\"ASSET00443115\",\"classOfService\":\"Production\",\"autoPause\":false,\"SECURITY_USER_ID\":\"anonymous\",\"targets\":\"ASSET00443115\",\"mac\":\"7C:D3:0A:BE:F4:7A\",\"manufacturer\":\"DELL\",\"bmc_ipaddress\":\"10.153.39.227\",\"nodeServer\":\"slx04c-3mqc.stratus.slc.ebay.com\",\"nodeServerIp\":\"10.153.36.166\"}"
		+ "}")
public class ForkJobTask extends BaseTask {

	@TaskInput(required = true, alias = "name", description = "The sub-workflow name or Reparo Job name")
	private String jobName;
	@TaskInput(required = true, alias = "type", description = "The job type, the supported types are \"workflow\" and \"reparo\"")
	private String jobType;
	@TaskInput(required = true, alias = "input", description = "The inputs in JSON format")
	private String jobInput;
	@TaskInput(required = false, alias = "targetid", description = "The target id of job, such as fqdn")
	private String jobTargetId;
	@TaskInput(required = false, alias = "projectid", description = "The project id of workflow. If no specified, the project id of parent workflow will be used.")
	private String projectId;
	@TaskInput(required = false, alias = "checkInterval", description = "check interval of fork job")
	private String checkInterval;
	@TaskInput(required = false, description = "Include the output details of the forked job into the output")
	private Boolean includeJobDetails = false;
	@TaskInput(required = false, alias = "async", description = "Fork the job and let it running without waiting finished")
	private Boolean async = false;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		try {
			jobName = taskContext.getTaskStringFormProperty("name");
			jobType = taskContext.getTaskStringFormProperty("type");
			jobInput = JacksonUtil.toJSon(taskContext.getTaskFormProperty("input"));
			if (StringUtils.isBlank(jobInput)) {
				jobInput = "{}";
			}
			jobTargetId = taskContext.getTaskStringFormProperty("targetid");
			projectId = taskContext.getTaskStringFormProperty("projectid");
			if (StringUtils.isBlank(projectId)) {
				projectId = taskContext.getProjectId();
			}
			checkInterval = taskContext.getTaskStringFormProperty("checkinterval");

			if (StringUtils.isBlank(checkInterval)) {
				checkInterval = PaasContext.getProperty("reparo.workflowjob.validate.delay", "90");
			}

			String includeJobDetailsStr = taskContext.getTaskStringFormProperty("includejobdetails");
			if (StringUtils.isNotBlank(includeJobDetailsStr)) {
				includeJobDetails = Boolean.parseBoolean(includeJobDetailsStr);
			}

			String asynchronizeRunningStr = taskContext.getTaskStringFormProperty("async");
			if (StringUtils.isNotBlank(asynchronizeRunningStr)) {
				async = Boolean.parseBoolean(asynchronizeRunningStr);
			}

			return validateRequiredInputs(taskContext);
		} catch (Exception e) {
			LOG.ERROR(this, "not validity input ," + e);
		}
		return false;

	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {

		JSONObject jsonResult = getWorkflowJobResult();
		// String jobIdKey = taskContext.getTaskDefinitionKey() + ":" +
		// WorkflowConstants.REPARO_JOB_ID;
		String jobIdKey = WorkflowConstants.REPARO_JOB_ID + taskContext.getTaskDefinitionKey() + ":"
				+ taskContext.getId();
		if (!jsonResult.containsKey(jobIdKey)) {
			jobIdKey = WorkflowConstants.REPARO_JOB_ID + ":" + taskContext.getTaskDefinitionKey() + ":"
					+ taskContext.getId();
		}

		String jobInfoKey = WorkflowConstants.FORK_Job_INFO + ":" + taskContext.getTaskDefinitionKey() + ":"
				+ taskContext.getId();
		JSONObject jobInfo = new JSONObject();

		TaskExecutionStatus status = TaskExecutionStatus.COMPLETED;
		String result = "";
		if (!jsonResult.containsKey(jobIdKey)) {
			String workflowDefinitionKey = getWorkflowJobInput().getString(WorkflowConstants.WORKFLOW_DEFINITION_KEY);
			if (StringUtils.isBlank(workflowDefinitionKey)) {
				workflowDefinitionKey = getWorkflowJobInput()
						.getString(WorkflowConstants.WORKFLOW_DEFINITION_KEY_LEGACY);
			}
			if (StringUtils.isBlank(jobTargetId)) {
				jobTargetId = UUID.randomUUID().toString();
			}
			try {
				String jobId = "";
				// pass down user from parent job
				String user = getWorkflowJobOwner();
				if (StringUtils.equalsIgnoreCase(jobType, "workflow")) {
					final EntityResponse r = new EntityResponse(jobName, "", null, null, null);
					r.setUser(user);
					String clusterName = SchedulerManager.getClusterName();
					if (jsonResult.containsKey(WorkflowConstants.WORKFLOW_CLUSTER_NAME)) {
						clusterName = jsonResult.getString(WorkflowConstants.WORKFLOW_CLUSTER_NAME);
					}
					String targetInputs = jobInput;
					JSONObject jsonInput = JacksonUtil.readValue(jobInput, JSONObject.class);
					if (jsonInput == null) {
						throw new Exception("Failed to convert the job inputs to json: " + jobInput);
					}
					jsonInput.put(WorkflowConstants.WORKFLOW_OWNER, user);
					jsonInput.put(WorkflowConstants.WORKFLOW_TRIGGER_TYPE, WorkflowConstants.WORKFLOW_FORK_JOB);
					targetInputs = jsonInput.toString();
					JobsManager.getInstance().scheduleWorkflow(r, clusterName, projectId, jobName, targetInputs, false);
					jobId = r.getId();
				} else {
					jobId = scheduleReparoJob(user);
				}

				if (StringUtils.isNotBlank(jobId)) {
					if (jobId.contains(WorkflowConstants.WORKFLOW_JOB)) {
						LOG.DEBUG(this, "sub Workflow kicked off, Job id: " + jobId);
					} else {
						LOG.DEBUG(this, "Reparo job kicked off, Job id: " + jobId);
					}
					setInWorkflowResult(jobIdKey, jobId);
					jobInfo.put("jobId", jobId);
					jobInfo.put("status", "EXECUTING");
					setInWorkflowResult(jobInfoKey, jobInfo.toString());
					if (async) {
						changeWorkflowJobData(JobStatusEnum.EXECUTING,
								"Forked job " + jobName + " in progress. jobId: " + jobId);
						JsonObject jobKeyObj = new JsonObject();
						jobKeyObj.addProperty("jobId", jobId);
						result = jobKeyObj.toString();
						status = TaskExecutionStatus.COMPLETED;
					} else {
						status = TaskExecutionStatus.SCHEDULED;
					}
				} else {
					LOG.ERROR(this, "Could not kick off sub Job in workflow");
					changeWorkflowJobData(JobStatusEnum.EXECUTING,
							"Could not kick off sub Job " + jobName + " in workflow");
					status = TaskExecutionStatus.COMPLETED;
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Could not kick off sub Job " + jobName + " in workflow. Parent job id: "
						+ getWorkflowJobId().toString());
				changeWorkflowJobData(JobStatusEnum.EXECUTING,
						"Could not kick off sub Job " + jobName + " in workflow: " + e.getMessage());
				status = TaskExecutionStatus.FAILED;
			}

		} else {
			String jobid = jsonResult.getString(jobIdKey);

			try {
				TaskExecutionResult executionResult = validateJobExecutionStatus(jobid,
						taskContext.getTaskDefinitionKey(), taskOutput);
				jobInfo.put("jobId", jobid);
				jobInfo.put("status", executionResult.getStatus());
				setInWorkflowResult(jobInfoKey, jobInfo.toString());
				switch (executionResult.getStatus()) {
				case COMPLETED:
				case FAILED:
				case UNKNOWN:
				case CANCELLED:
					if (!isWorkflowJobDone()) {
						changeWorkflowJobData(JobStatusEnum.EXECUTING, "Reparo job done: " + jobid);
					}
					executionResult.setStatus(TaskExecutionStatus.COMPLETED);
					break;
				default:
					if (!isWorkflowJobDone()) {

						changeWorkflowJobData(JobStatusEnum.EXECUTING,
								"Forked job in progress. wait to check: " + checkInterval + " secs. jobId: " + jobid);
						delayWorkflowJob(Integer.parseInt(checkInterval));
					}
					break;
				}

				return executionResult;
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to check sub Job " + jobName + " in workflow. Sub job id: " + jobid);
				status = TaskExecutionStatus.COMPLETED;
			}
		}
		return new TaskExecutionResult(status, result);
	}

	private String scheduleReparoJob(String user) {
		try {
			return JobsManager.getInstance().scheduleReparoJob(jobName, jobInput, jobTargetId, user);
		} catch (Exception e) {
			LOG.ERROR(this, "schedule reparo job in the workflow error :" + e);
		}
		return null;

	}

	private TaskExecutionResult validateJobExecutionStatus(String jobid, String taskDefinitionKey,
			TaskOutput taskOutput) throws Exception {
		ExecutionStatus executionStatus = ExecutionStatus.UNKNOWN;
		String result = "";
		if (StringUtils.isBlank(jobid)) {
			setInWorkflowResult(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			changeWorkflowJobData(JobStatusEnum.EXECUTING, "No Reparo job ID found: " + jobid);
		}

		if (!Validator.isReparoJob(jobid)) {
			setInWorkflowResult(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			changeWorkflowJobData(JobStatusEnum.EXECUTING, "Not a valid JOB ID: " + jobid);
		}
		SchedulerManager.StatusDetailLevel statusDetailLevel = SchedulerManager.StatusDetailLevel.JOB_DETAIL;
		if (includeJobDetails) {
			statusDetailLevel = SchedulerManager.StatusDetailLevel.ALL;
		}

		JobStatus jobstatus = JobsManager.getInstance().details(jobid, statusDetailLevel, 0, 0);
		if (jobstatus == null) {
			setInWorkflowResult(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			changeWorkflowJobData(JobStatusEnum.EXECUTING, "Not a valid JOB ID: " + jobid);
		}
		executionStatus = jobstatus.getExecutionStatus();

		boolean jobcompleted = (ExecutionStatus.COMPLETED.equals(executionStatus)
				|| ExecutionStatus.CANCELLED.equals(executionStatus) || ExecutionStatus.FAILED.equals(executionStatus));

		if (jobcompleted) {
			changeWorkflowJobData(JobStatusEnum.EXECUTING, "Job completed with detail level: " + includeJobDetails);
			if (includeJobDetails) {
				result = JacksonUtil.toJSon(jobstatus);
			} else {
				result = jobstatus.getResult();
				ObjectNode node = JacksonUtil.readValue(result, ObjectNode.class);
				node.put("jobid", JacksonUtil.toJSon(jobstatus.getJobId()));
				try {
					String reason = node.get("reason").asText();					
					if(StringUtils.length(reason)>2000) {
						reason = reason.substring(0,2000);
						node.put("reason", reason);
						changeWorkflowJobData(JobStatusEnum.EXECUTING, "Job result message detected too long and truncated with 2000: " + reason);
					}
				}catch(Exception ignore) {}
				result = node.toString();
			}
			changeWorkflowJobData(JobStatusEnum.EXECUTING,
					"Successfully finish Reparo Job:" + jobid + " Result: " + jobstatus.getResult());
		}
		return new TaskExecutionResult(TaskExecutionStatus.fromValue(executionStatus.name()), result);
	}
}
