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
import com.ebay.cloud.reparo.jobs.SddzDualWriteContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class RunHWValidationJobTask {
	public static final String TASK_NAME = RunHWValidationJobTask.class.getName();	
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager." + TASK_NAME, "Schedule a HWValidation job as child job");

	public static Entity describe() {
		return DescribeUtils.describeStage(TASK_NAME, Entity.INDEX_SERVICE, "Schedule a HWValidation job as child job");
	}


	public boolean execute(JobContext ctx, boolean preserveData, boolean extended, String clean) throws Exception{

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
				&& jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
		
		if(Boolean.parseBoolean(PaasContext.getProperty("hw.diagnostic.dryrun", "true"))) {
		    ctx.changeJobData(JobStatusEnum.EXECUTING, "dryrun, skip hw diagnostic check");
		    return true;
		} else if(!jsonResult.containsKey(JobConstants.RUN_HWVALIDATION) || !jsonResult.getBoolean(JobConstants.RUN_HWVALIDATION)) {
		    ctx.changeJobData(JobStatusEnum.EXECUTING, "domain not configured to run hw diagnostic check, skip");
		    return true;
		}
				
		try {

			rt.start();
			
			final String target = jsonInput.getString(JobConstants.TARGETS);
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
				return false;
			}

			
			EntityResponse r = new EntityResponse(TASK_NAME,
					target, null, null, null);
			r.setUser(ctx.getJobStateData().getOwner());
			String type = PaasContext.getProperty("reparo.hwvalidation.type", "INTEGRATION");
			
			String key = jsonResult.containsKey(JobConstants.LOG_KEY)?jsonResult.getString(JobConstants.LOG_KEY):null;
			boolean ignoreHistory = jsonResult.containsKey(JobConstants.IGNORE_HISTORY)?jsonResult.getBoolean(JobConstants.IGNORE_HISTORY):false;
			String lomIP = jsonResult.containsKey(StateConstants.NEW_LOM_IP)?jsonResult.getString(StateConstants.NEW_LOM_IP):null;
			try {
				SddzDualWriteContext.setEnabled(needDualWrite);
				JobsManager.getInstance().hwvalidation(r, target, type, false, ignoreHistory, preserveData, extended, clean, key, lomIP);
			} finally {
				SddzDualWriteContext.clear();
			}
			String jobid = r.getId();
			ctx.changeJobData(JobStatusEnum.EXECUTING, 
					String.format("Started the hw validation job %s on asset %s, type = %s",  
							jobid, target, type));
			jsonResult.put(JobConstants.CHILD_JOB_ID, jobid);
			jsonResult.put(JobConstants.CHILD_HWV_JOB_ID, jobid);
	        ctx.setResult(jsonResult);
			return true;

		} catch (Exception e) {
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
			ctx.setResult(jsonResult);
			LOG.ERROR(this, e, "Failed launching a hw validation job " + ctx.getJobId().toString());
			ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching a hw validation job");
			return false;
		} finally {

			rt.stop();
		}

	}
	

}

