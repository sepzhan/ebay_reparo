package com.ebay.cloud.reparo.jobs.bmmaintenance;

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

import net.sf.json.JSONObject;

public class RegisterAssetTask {
	public static final String TASK_NAME = RegisterAssetTask.class.getName();	
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, "Schedule a RegisterAsset job as child job");

	public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME, Entity.INDEX_SERVICE, "Schedule a RegisterAsset job as child job");
	}


	public boolean execute(JobContext ctx) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
				
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_REGISTER_ASSET);
			
			final String target = jsonInput.getString(JobConstants.TARGETS);
			String rackId = jsonInput.getString(JobConstants.RACKID);
			String reservedResource = jsonInput.getString(JobConstants.RESERVED_RESOURCE);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
				return false;
			}

			
			EntityResponse r = new EntityResponse(TASK_NAME, target, null, null, null);
			r.setUser(ctx.getJobStateData().getOwner());
			
			JobsManager.getInstance().registerAssetChildJob(r, rackId, target, reservedResource, null, null, false, null, false, false, false, false, false);
			String jobid = r.getId();
			ctx.changeJobData(JobStatusEnum.EXECUTING, String.format("Started Register Asset job %s on asset %s", jobid, target));
			jsonResult.put(JobConstants.CHILD_JOB_ID, jobid);
	        ctx.setResult(jsonResult);
			return true;

		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching Register asset job " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching Register asset job");
			return false;
		} finally {

			rt.stop();
		}
	}	

}

