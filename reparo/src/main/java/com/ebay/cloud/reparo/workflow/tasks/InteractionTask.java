package com.ebay.cloud.reparo.workflow.tasks;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Date;

import org.apache.commons.lang3.StringUtils;
import org.mongodb.morphia.Key;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.WorkflowInteractionTaskDAO;
import com.ebay.cloud.reparo.db.mongo.WorkflowInteractionTaskDo;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;

@TaskDescription(description = "Used for human interaction task", outputExample = "")
public class InteractionTask extends BaseTask {
	@TaskInput(required = true, description = "The introduction information provided to user. It provides some context or brief information helping user to make decision")
	private String introduction;

	@TaskInput(required = true, description = "The schema to generate interactive form to user")
	private String questionnaire;

	@TaskInput(required = false, description = "The assignees of current task, sperated by comma or semicolon, such as \"example1@ebay.com,example2@ebay.com\". Email will be sent to notify user after this Task triggered. The default value is the owner of the job if no assignee specified.")
	private String assignees;

	@TaskInput(required = false, description = "Use this field to disable the email notification. Default value is false.")
	private Boolean notificationDisabled;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		introduction = taskContext.getTaskStringFormProperty("introduction");
		questionnaire = taskContext.getTaskStringFormProperty("questionnaire");
		assignees = taskContext.getTaskStringFormProperty("assignees");
		if (StringUtils.isBlank(assignees)) {
			assignees = getWorkflowJobOwner();
		}
		notificationDisabled = Boolean.valueOf(taskContext.getTaskStringFormProperty("notificationDisabled"));
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		String result = "";
		JSONObject jsonResult = getWorkflowJobResult();
		String interactionTaskIdKey = WorkflowConstants.INTERACTION_TASK_ID + ":" + taskContext.getTaskDefinitionKey()
				+ ":" + taskContext.getId();
		String interactionTaskId = getWorkflowJobId().toString() + ":" + taskContext.getTaskDefinitionKey() + ":"
				+ taskContext.getId();

		if (!jsonResult.containsKey(interactionTaskIdKey)) {
			setInWorkflowResult(interactionTaskIdKey, taskContext.getId());
			
			JSONObject taskBasicInfo = new JSONObject();
			taskBasicInfo.put("id", interactionTaskId);
			taskBasicInfo.put("projectId", taskContext.getProjectId());
			taskBasicInfo.put("taskDefKey", taskContext.getTaskDefinitionKey());
			taskBasicInfo.put("taskId", taskContext.getId());
			setInWorkflowResult(WorkflowConstants.WORKFLOW_LATEST_MANUAL_TASK_INFO, taskBasicInfo);

			WorkflowInteractionTaskDo workflowInteractionTaskDo = new WorkflowInteractionTaskDo();
			workflowInteractionTaskDo.setId(interactionTaskId);
			workflowInteractionTaskDo.setJobId(getWorkflowJobId().toString());
			workflowInteractionTaskDo.setTaskDefKey(taskContext.getTaskDefinitionKey());
			workflowInteractionTaskDo.setTaskId(taskContext.getId());
			workflowInteractionTaskDo.setProjectId(taskContext.getProjectId());
			workflowInteractionTaskDo.setWorkflowDef(taskContext.getWorkflowDefinitionId());
			workflowInteractionTaskDo.setWorkflowInstanceId(taskContext.getWorkflowInstanceId());
			workflowInteractionTaskDo.setIntroduction(introduction);
			workflowInteractionTaskDo.setQuestionnaire(questionnaire);
			workflowInteractionTaskDo.setAssignees(assignees);
			workflowInteractionTaskDo.setCreatedDate(new Date());
			workflowInteractionTaskDo.setUpdateDate(new Date());
			workflowInteractionTaskDo.setStatus("WAITING");
			workflowInteractionTaskDo.setLastUpdateAssignee(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
			Key<WorkflowInteractionTaskDo> created = WorkflowInteractionTaskDAO.getInstance()
					.create(workflowInteractionTaskDo);
			if (created == null) {
				return new TaskExecutionResult(TaskExecutionStatus.FAILED,
						"Failed to create the questionnaire record in remote database");
			}

			if (!notificationDisabled) {
				JsonObject jsonObject = new JsonObject();
				try {
					String workflowName = taskContext.getWorkflowDefinitionId();
					workflowName = workflowName.substring(0, workflowName.indexOf(":"));
					String subject = String.format("[%s] Requires your decision before next step: %s", workflowName,
							(StringUtils.isNotBlank(taskContext.getName()) ? taskContext.getName()
									: taskContext.getTaskDefinitionKey()));
					String message = generateMessage(taskContext.getTaskDefinitionKey());
					result = message.toString();

					StringBuilder toListStringBuffer = new StringBuilder();
					String[] toList = StringUtils.split(assignees, ";,");
					for (String to : toList) {
						to = StringUtils.trim(to);
						if (StringUtils.startsWith(to, "_")) {
							// Skip the Service Accounts
							continue;
						}
						if (!StringUtils.contains(to, "@")) {
							to += "@ebay.com";
						}
						if (toListStringBuffer.length() != 0) {
							toListStringBuffer.append(",");
						}
						toListStringBuffer.append(to);
					}
					if (toListStringBuffer.length() != 0) {
						EmailNotify.notifyWorkflowInteraction(subject, message.toString(),
								toListStringBuffer.toString(), workflowName, getWorkflowJobOwner(),
								taskContext.getName());
					}
				} catch (Exception e) {
					LOG.ERROR(this, "Email notify error," + e);
					jsonObject.addProperty("emailSend", e.toString());
					taskOutput.setOutput(jsonObject.toString());
					throw new Exception("Email notify error," + e);
				}
			}

			pauseWorkflowJob();
			return new TaskExecutionResult(TaskExecutionStatus.SCHEDULED, result);
		} else {
			// Should has been resumed from outside:

			String message = generateMessage(taskContext.getTaskDefinitionKey());
			WorkflowInteractionTaskDo workflowInteractionTaskDo = WorkflowInteractionTaskDAO.getInstance()
					.findJob(interactionTaskId);
			if (workflowInteractionTaskDo == null) {
				changeWorkflowJobData(JobStatusEnum.PAUSED,
						"Pause the job due to failed to get interaction record from remote database");
				pauseWorkflowJob();
				return new TaskExecutionResult(TaskExecutionStatus.SCHEDULED, message.toString());
			}

			if (workflowInteractionTaskDo.getResult() == null
					|| StringUtils.equalsIgnoreCase(workflowInteractionTaskDo.getStatus(), "WAITING")) {
				// False resume
				changeWorkflowJobData(JobStatusEnum.PAUSED, "Pause the job due to failed to get interaction result");
				pauseWorkflowJob();
				return new TaskExecutionResult(TaskExecutionStatus.SCHEDULED, message.toString());
			}
			result = workflowInteractionTaskDo.getResult();
		}
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, result);
	}

	private String generateMessage(String taskDefkey) throws UnsupportedEncodingException {
		StringBuilder message = new StringBuilder();
		message.append("The follow job is waiting for your decision:");
		message.append("<br/>");
		message.append(PaasContext.getProperty("reparo.uri"));
		message.append("/reparo/workflow/job/");
		message.append(URLEncoder.encode(getWorkflowJobId().toString(), "UTF-8"));
		message.append("/manual");
		return message.toString();
	}
}
