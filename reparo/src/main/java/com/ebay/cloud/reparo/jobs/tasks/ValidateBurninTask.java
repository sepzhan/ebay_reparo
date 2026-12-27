package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;

import java.util.List;

public class ValidateBurninTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.ValidateBurninTask", "Validate burn-in test can be run on the asset");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateBurninTask",
            Entity.MINIOS_SERVICE,
            "Validate burn-in test can be run against the asset.");
    }

    public JobConstants.TASKSTATUS execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        String stage = JobConstants.STAGE_VALIDATE_BURNIN;
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, stage);
            boolean dryRun = jsonInput.containsKey(JobConstants.DRYRUN) ? jsonInput.getBoolean(JobConstants.DRYRUN) : false;
            if (dryRun) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Validated burn-in test");
                return JobConstants.TASKSTATUS.IN_FLIGHT;
            }

            try {
                List<String> whitelist = PaasContext.getListByComma("job.burnin.whitelist");

                String target = jsonInput.getString(JobConstants.TARGETS);
                boolean useWhitelist = jsonInput.containsKey(JobConstants.USE_WHITELIST) ? jsonInput.getBoolean(JobConstants.USE_WHITELIST) : true;
                boolean forceRun = jsonInput.containsKey(JobConstants.FORCE) ? jsonInput.getBoolean(JobConstants.FORCE) : false;

                if (useWhitelist && !whitelist.contains(target)) {
                    jsonResult.put(JobConstants.REASON,
                            FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.changeJobData(JobStatusEnum.ERROR, "Burn-in test validation failed for [" + target + "]");
                    ctx.setResult(jsonResult);
                    return JobConstants.TASKSTATUS.ERROR;
                } else {
                    if (!forceRun && canSkipBurnin(target)) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test validation passed and burn-in test will be skipped since a recent burn-in has passed");

                        JSONObject burninResult = new JSONObject();
                        burninResult.put("exceptionDesc", "");
                        burninResult.put("faultCode", "HARDWARE");
                        burninResult.put("owner", "_REPARO_ADMIN");
                        jsonResult.put(JobConstants.BURNIN_PASS, true);
                        burninResult.put("errorCode", "0");
                        jsonResult.put(JobConstants.BURNIN_RESULT, String.valueOf(burninResult));

                        ctx.setResult(jsonResult);
                        return JobConstants.TASKSTATUS.COMPLETED;
                    }
                    else {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Burn-in test validation passed");
                        ctx.setResult(jsonResult);
                        return JobConstants.TASKSTATUS.IN_FLIGHT;
                    }
                }

            } catch (Exception xe) {
                String message = "Burn-in test validation failed";
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return JobConstants.TASKSTATUS.ERROR;
            }

        } finally {
            rt.stop();
        }
    }

    public static boolean canSkipBurnin(String assetId) throws Exception {
        JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
        if (userData != null && userData.containsKey("latest_burnin")) {
            JSONObject burninData = userData.getJSONObject("latest_burnin");
            if (burninData != null) {
                if (burninData.containsKey("result") && burninData.getBoolean("result")) {
                    if (burninData.containsKey("time")) {
                        long lastTime = burninData.getLong("time");
                        int days = PaasContext.getIntProperty("job.burnin.keep_safe.duration.days", 7);
                        if (lastTime + days * 24 * 60 * 60 * 1000 >= System.currentTimeMillis()) {
                            return true;
                        }
                    }
                }
            }
        }

        return false;
    }
}
