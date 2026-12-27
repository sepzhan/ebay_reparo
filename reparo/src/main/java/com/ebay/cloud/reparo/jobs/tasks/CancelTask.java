package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import net.sf.json.JSONObject;


public class CancelTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CancelTask", "Software deploy CANCELLED");

    public void execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CANCELLED);
            JobUtil.cancelJob(ctx);
            JobUtil.cleanupTasks(ctx, jsonResult, JobStatusEnum.CANCELLED, 
                JobStatusEnum.CANCELLED);
            if (ctx.getJobStatus() != JobStatusEnum.CANCELLED) {
                ctx.changeJobData(JobStatusEnum.CANCELLED, "Job cancelled");
            }
            ctx.setResult(jsonResult);
            EmailNotify.notify(ctx, JobStatusEnum.CANCELLED);
        } finally {
            rt.stop();
        }
    }
}
