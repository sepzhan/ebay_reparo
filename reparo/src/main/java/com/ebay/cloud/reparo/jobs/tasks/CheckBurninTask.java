package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.burnin.BurninScriptExecutor;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.timer.RollingTimer;

public class CheckBurninTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.StopBurninTask", "Check burn-in test on the asset");

    private static int MAX_OUTPUT = PaasContext.getIntProperty("bmc.flask.maxOutput", 1024);

    public static Entity describe() {
        return DescribeUtils.describeStage("CheckBurninTask",
            Entity.MINIOS_SERVICE,
            "Check burn-in test against the asset.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        return BurninScriptExecutor.execute(this, ctx, Task, JobConstants.STAGE_CHECK_BURNIN, "check_all", MAX_OUTPUT);
    }
}
