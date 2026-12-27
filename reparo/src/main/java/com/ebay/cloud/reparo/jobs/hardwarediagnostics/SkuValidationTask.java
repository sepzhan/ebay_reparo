package com.ebay.cloud.reparo.jobs.hardwarediagnostics;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class SkuValidationTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.SkuValidationTask",
			"Execute SkuValidation Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("SkuValidationTask", Entity.MINIOS_SERVICE,
				"Execute SkuValidation Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String asset = jsonInput.getString(JobConstants.TARGETS);
		
		try {
			rt.start();
			if (StringUtils.isBlank(asset)) {
				asset = jsonResult.getString(JobConstants.TARGETS);
			}
			if (StringUtils.isBlank(asset)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for " + asset);
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(null, asset, StateServer.SOURCE.DEFAULT);
			Entity eAsset = result.getSingle();
			String rackId = eAsset.get(StateConstants.RACKID);
			SKUReport skureport = new SKUReport(rackId, eAsset);
			String trigger = null;
			try {
				if (ctx!=null && ctx.getJobId()!=null){
	        		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	        		String jobOwner = ctx.getJobStateData().getOwner();        		
	        		trigger = jobName+"_"+jobOwner;        		
	        	}
			}catch(Exception ignore) {}
			boolean report = skureport.run(trigger);
			if (report) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Sku validation successful." + (skureport.getStatus().contains("skuname") ? " SKU: "+ skureport.getStatus().get("skuname"): ""));
			} else {
				String details = skureport.getStatus("details");
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Sku validation failed. Faults: " + skureport.getFaults() + ". Details: " + details);
				if (jsonResult.containsKey(JobConstants.REASON)) {
					String reason = jsonResult.getString(JobConstants.REASON);
					jsonResult.put(JobConstants.REASON, reason + ", Sku validation failed");
				} else {
					jsonResult.put(JobConstants.REASON, "Sku validation failed");
				}
				if (details.contains("obsolete") && details.contains("Facts.yaml file not found")) {
					jsonResult.put(JobConstants.JOB_FAILURE, true);
				} else {
					jsonResult.put(JobConstants.SKUVALIDATION_SUMMARY, "Sku validation failed. Faults: " + skureport.getFaults() + ". Details: " + details);
				}
				ctx.setResult(jsonResult);
			}
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception performing sku validation on: " + asset;
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
}
