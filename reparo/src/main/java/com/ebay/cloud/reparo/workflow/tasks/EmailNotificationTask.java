package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;

/**
 * parse workflow configuration
 * 
 * @author lege
 *
 */
@TaskDescription(description = "Notify user via email", mockable = true, outputExample = "{\"emailSend\": \"send to test@ebay.com successfully\"}")
public class EmailNotificationTask extends BaseTask {

	@TaskInput(required = true, description = "The subject of mail")
	private String subject;
	@TaskInput(required = true, description = "The message to sent of mail")
	private String message;
	@TaskInput(required = false, alias = "from", description = "The sender of mail")
	private String from;
	@TaskInput(required = true, alias = "to", description = "The to list of mail")
	private String toList;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		subject = taskContext.getTaskStringFormProperty("subject");
		message = taskContext.getTaskStringFormProperty("message");
		from = taskContext.getTaskStringFormProperty("from");
		toList = taskContext.getTaskStringFormProperty("to");
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		String workflowName = "";
		if (StringUtils.isNotBlank(taskContext.getWorkflowDefinitionId())) {
			workflowName = taskContext.getWorkflowDefinitionId();
			workflowName = workflowName.substring(0, workflowName.indexOf(":"));
		}

		JsonObject jsonObject = new JsonObject();
		try {
			EmailNotify.notifyWorkflow(subject, message, from, toList, workflowName);
		} catch (Exception e) {
			LOG.ERROR(this, "Email notify error," + e);
			jsonObject.addProperty("emailSend", e.toString());
			taskOutput.setOutput(jsonObject.toString());
			throw new Exception("Email notify error," + e);

		}
		jsonObject.addProperty("emailSend", "send to " + toList + " successfully");
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, jsonObject.toString());
	}
}
