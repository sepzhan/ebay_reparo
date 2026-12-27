package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CleanupTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CleanupTask", "Job CLEANUP");

    public void execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            LOG.INFO(this, String.format("{%s} Stage Cleanup", ctx.getJobId()));

            final JSONObject jsonInput = ctx.getJsonInput();
            if (jsonInput != null && jsonInput.containsKey(JobConstants.ID)) {
                JobUtil.releaseLock(jsonInput.getString(JobConstants.ID));
            }

        } finally {
            rt.stop();
        }
    }
}
