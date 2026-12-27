package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class FireCloudInfraTikcetTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.FireCloudInfraTikcetTask", "Fire CLDINFRA Ticket if  tech refresh job failed.");

	public static Entity describe() {
		return DescribeUtils.describeStage("FireCloudInfraTikcetTask", Entity.JOB_SERVICE,
				"Fire CLDINFRA Ticket before tech refresh related job failed.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		String rackid = jsonInput.getString(JobConstants.PARENT);
		try {
			rt.start();
			String user = "UnbootstrapJob";
			String jobType = "UnbootstrapJob";
			String ticketId = this.openTechRefreshTicket(rackid, jobType, user);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "CLDINFRA ticket " + ticketId + " is created for " + rackid + ".");
			return true;
		} catch (Exception xe) {
			String message = "Failure in unregister rack of " + rackid;
			LOG.ERROR(this, xe, message);
			ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private String openTechRefreshTicket(String rackid, String jobType, String user) {
		String title = jobType + " job failed for fqdn: " + rackid;
		StringBuilder desc = new StringBuilder();
		desc.append("As part of TechRefresh, " + jobType + " job failed for " + rackid).append("\n");
		desc.append("Rack: " + rackid).append("\n");
		String description = desc.toString();
		String ticketId = "";
		try {
			JiraClient jclient = JiraClient.getJiraClient();
			ticketId = jclient.createTechRefreshTicket(JiraClient.TYPES.CLDINFRA, title, description, user);
			LOG.INFO(this, "CLDINFRA ticket " + ticketId + " is created for " + rackid + ".");
			if (!StringUtils.isBlank(ticketId)) {
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh, MessagingManager.TYPE.RACK, rackid, "Created " + ticketId + " for " + jobType + " job failure", user);
			}
			return ticketId;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occured while creating ticket for techrefresh failure.");
		}
		return null;
	}
	
}
