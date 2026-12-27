package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.List;
import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class HealthstatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.Healthstatus", "Healthstatus change of asset");

    public static Entity describe() {
        return DescribeUtils.describeStage("HealthstatusTask",
            Entity.CMS_SERVICE,
            "Change the health status of the asset.");
    }

    public boolean execute(JobContext ctx, boolean isOnProbation) throws Exception {

        RollingTimer rt = Task.copy();
        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_HEALTHSTATUS);
            final boolean enable = jsonInput.getBoolean(JobConstants.ENABLE);
            String healthstatus = enable ? "Healthy" : "Maintenance";
            final String health = jsonInput.getString(JobConstants.HEALTH);
            String assetStatus = null;
            if(jsonInput.containsKey(JobConstants.ASSETSTATUS))
                assetStatus = jsonInput.getString(JobConstants.ASSETSTATUS);

            if (isOnProbation) {
                healthstatus = StateServerUtil.HEALTHSTATUS.OnProbation.toString();
            }
            // Only a single asset is expected for healthstatus
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be modified");
                return false;
            }

            try {
                StateUpdate.setHealthstatus(target, healthstatus,
                    ctx.getJobStateData().getOwner(), healthstatus + " manual change");
                StateUpdate.setHealth(target, health,
                    ctx.getJobStateData().getOwner(), healthstatus + " manual change");
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Health status changed to " + healthstatus + " for " + target);

            } catch (Exception xe) {
                String msg = "Error changing health status for target " + target;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
                return false;
            }

            String ip = null;
            if (jsonInput.containsKey(JobConstants.NODE_SERVER_IP))
                ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
            if (assetStatus != null && ip != null)
                try {
                    StateUpdate.setAssetstatus(ip, assetStatus, ctx.getJobStateData().getOwner(),
                            assetStatus + " manual change");
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Asset status changed to " + assetStatus + " for " + target);

                } catch (Exception xe) {
                    String msg = "Error changing health status for target " + target;
                    LOG.ERROR(this, xe, msg);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
                    return false;
                }

            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Health status failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Health status change failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
