package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.Domain;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.WorkflowManager;

import net.sf.json.JSONObject;

public class RunFWUpgradeJobTask {
	public static final String TASK_NAME = RunFWUpgradeJobTask.class.getName();	
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, "Schedule a FW upgrade job as child job");

	public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME, Entity.INDEX_SERVICE, "Schedule a FW upgrade job as child job");
	}


	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		
		
		try {

			rt.start();
			
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
				return false;
			}
			
			String type = PaasContext.getProperty("reparo.fwupgrade.type", "BIOS");
			
			String workflowInputs = "{\"asset\":\""+target+"\",\"type\":\""+type+"\"}";
			String workflowDefinitionKey = PaasContext.getProperty("reparo.fwupgrade.workflow.name", "fw-upgrade");
			final EntityResponse r = new EntityResponse(workflowDefinitionKey, "", null, null, null);
			r.setUser(ctx.getJobStateData().getOwner());
			WorkflowManager.instance().scheduleWorkflow(r, null, PaasContext.getProperty("reparo.workflow.projectid.crp", "f50b5ad2170843059ccda745aedbb6d7"), workflowDefinitionKey, workflowInputs);
			String jobid = r.getId();
			ctx.changeJobData(JobStatusEnum.EXECUTING, 
					String.format("Started the fw upgrade %s on asset %s, type = %s",  
							jobid, target, type));
			jsonResult.put(JobConstants.CHILD_JOB_ID, jobid);
	        ctx.setResult(jsonResult);
			return true;

		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching a fw upgrade job " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching a fw upgrade job");
			return false;
		} finally {

			rt.stop();
		}

	}
	

}

