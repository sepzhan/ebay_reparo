package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;

public class CancelPendingTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CancelPendingTask", "Software deploy CANCEL_PENDING");

    public JobConstants.TASKSTATUS execute(final JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CANCEL_PENDING);
            ctx.setResult(jsonResult);
            return JobConstants.TASKSTATUS.CANCELLED;
        } finally {
            rt.stop();
        }
    }
}
