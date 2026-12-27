package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.burnin.BurninScriptExecutor;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.timer.RollingTimer;

public class StartBurninTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.StartBurninTask", "Start burn-in test on the asset");

    private static int MAX_OUTPUT = PaasContext.getIntProperty("bmc.flask.maxOutput", 256);

    public static Entity describe() {
        return DescribeUtils.describeStage("StartBurninTask",
            Entity.MINIOS_SERVICE,
            "Start burn-in test against the asset.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        return BurninScriptExecutor.execute(this, ctx, Task, JobConstants.STAGE_START_BURNIN, "start", MAX_OUTPUT);
    }
}
