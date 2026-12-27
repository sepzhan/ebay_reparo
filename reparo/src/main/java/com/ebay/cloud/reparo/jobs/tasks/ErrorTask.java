package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ErrorTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ErrorTask", "Software deploy ERROR");

    public void execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_ERROR);
            JobUtil.cleanupTasks(ctx, jsonResult, JobStatusEnum.ERROR, JobStatusEnum.ERROR);
            String failStage = jsonResult.containsKey(JobConstants.FAIL_STAGE) ? jsonResult.getString(JobConstants.FAIL_STAGE):"";
            if (ctx.getJobStatus() != JobStatusEnum.ERROR) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Job failed."+(StringUtils.isNotBlank(failStage)?("|"+failStage):"")+"|Reason: " + 
                        (jsonResult.containsKey(JobConstants.REASON) ? jsonResult.getString(JobConstants.REASON): ""));
            }
            if (!jsonResult.containsKey(JobConstants.REASON)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            }
            ctx.setResult(jsonResult);
            
            EmailNotify.notify(ctx, JobStatusEnum.ERROR);
            ctx.getContext().setError();
        }catch(Exception e){
        	try {
	        	String jobname = JobUtil.getJobName(ctx.getJobId().toString());
	        	LOG.ERROR(this, e, "Failed to execute ErrorTask: " + jobname + ">>>"+e.getMessage());
        	}catch(Exception ignore) {}
        }finally {
            rt.stop();
        }
    }
}
