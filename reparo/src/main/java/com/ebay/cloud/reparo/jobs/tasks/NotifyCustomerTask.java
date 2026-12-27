package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NotifyCustomerUtil;

public class NotifyCustomerTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.notifyCustomer", "NOTIFY_CUSTOMER");

    public static Entity describe() {
        return DescribeUtils.describeStage("NotifyCustomerTask",
            Entity.JIRA_SERVICE,
            "Open a DPE task in Jira indicating that an asset is marked healthy in Reparo.");
    }
	
	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_NOTIFY_CUSTOMER);
			ctx.setResult(jsonResult);

			String computeType = "";
			if (jsonInput.containsKey(JobConstants.COMPUTETYPE)) {
				computeType = jsonInput.getString(JobConstants.COMPUTETYPE);
			}
			String assetid = "";
			if (jsonInput.containsKey(JobConstants.ID)) {
				assetid = jsonInput.getString(JobConstants.ID);
			}
			String rackid = "";
			if (jsonInput.containsKey(JobConstants.PARENT)) {
				rackid = jsonInput.getString(JobConstants.PARENT);
			}	
			String fqdn = "";
			if (jsonInput.containsKey(JobConstants.NODE_SERVER)) {
				fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
			}
			String model = "";
			if (jsonInput.containsKey(JobConstants.MODEL)) {
				model = jsonInput.getString(JobConstants.MODEL);
			}
			String enable = "";
			if (jsonInput.containsKey(JobConstants.ENABLE)) {
				enable = jsonInput.getString(JobConstants.ENABLE);
			}

			String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Targets not found");
				return false;
			}
			
			try {
				if ("true".equalsIgnoreCase(enable) && 
                    DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,assetid)) {
					PaasResponse r = new PaasResponse("notifyHadopRobot", null,
							null, null, null);
					String ticketId = null;
					boolean hadoopJira = false;
					NotifyCustomerUtil.notifyHadoopRobot(r, fqdn);
					if (r.getStatus().getStatusCode() == PaasStatus.OK) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Notified Hadoop Robot that the asset is healthy: "
										+ r.getStatus().getMessage());
					} 
					/* needn't this any more per hadoop
					else {
						hadoopJira = true;
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Failed to send the healthy asset to Hadoop Robot: "
										+ r.getStatus().getMessage());
						JiraClient jclient = JiraClient.getJiraClient();
						ticketId = jclient.notifyHadoopRobotJira(rackid,
								assetid, fqdn, model,
								JobUtil.getJobName(ctx.getJobId().toString()));
					}
					if (!StringUtils.isBlank(ticketId)) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Created Hadoop DPE ticket: " + ticketId);					
					} else {
						if (hadoopJira) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Creation of Hadoop DPE ticket failed");
						}
					}
					*/
				}
				ctx.setResult(jsonResult);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Creation of Hadoop DPE ticket failed.");
				ctx.changeJobData(JobStatusEnum.ERROR, e,
                    "Creation of Hadoop DPE ticket failed");
			}
			return true;
		} finally {
			rt.stop();
		}
	}
}
