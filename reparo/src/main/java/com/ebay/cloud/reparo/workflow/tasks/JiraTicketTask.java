package com.ebay.cloud.reparo.workflow.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;
import org.hsqldb.lib.StringUtil;

/**
 * create JIRA ticket
 * 
 * @author lege
 *
 */
@TaskDescription(description = "File Jira ticket", mockable = true, outputExample = "{\"JiraCreateResult\": \"CLDINFRA-11432\"}")
public class JiraTicketTask extends BaseTask {
	@TaskInput(required = true, description = "The title of ticket")
	private String title;
	@TaskInput(required = true, description = "The type of ticket")
	private String type;
	@TaskInput(required = false, description = "The description of ticket")
	private String description;
	@TaskInput(required = false, description = "The creator(Corp Id) of this ticket")
	private String user;

	@Override
	public boolean validateInput(TaskContext taskContext) throws Exception {
		title = taskContext.getTaskStringFormProperty("title");
		type = taskContext.getTaskStringFormProperty("type");
		description = taskContext.getTaskStringFormProperty("description");
		user = taskContext.getTaskStringFormProperty("user");
		return validateRequiredInputs(taskContext);
	}

	@Override
	public TaskExecutionResult process(TaskContext taskContext, TaskOutput taskOutput) throws Exception {
		JsonObject jsonObject = new JsonObject();
		try {
			JiraClient.TYPES ticketType = JiraClient.TYPES.valueOf(type);
			JiraClient jclient = JiraClient.getJiraClient();
			try {
				String workflowJobOwner = getWorkflowJobOwner();
				user = StringUtils.isBlank(workflowJobOwner) ? user : workflowJobOwner;
			} catch (Exception e) {
				// no change on user if failure to get job owner
			}

			String ticketId = jclient.createTicket(ticketType, null, null, null, null, title, description, user);

			if (StringUtils.isNotBlank(ticketId)) {
				jsonObject.addProperty("JiraCreateResult", ticketId);

			} else {
				jsonObject.addProperty("JiraCreateResult", "failure create JIRA ticket");
			}

		} catch (Exception e) {
			LOG.DEBUG(this, e, "create Jira ticket error");
			jsonObject.addProperty("JiraCreateResult", "failure create JIRA ticket," + e);
		}
		return new TaskExecutionResult(TaskExecutionStatus.COMPLETED, jsonObject.toString());
	}
}
