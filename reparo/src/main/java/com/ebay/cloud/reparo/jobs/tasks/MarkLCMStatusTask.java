package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class MarkLCMStatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.MarkRepaired", "MarkRepaired change of asset/server");

    public static Entity describe() {
        return DescribeUtils.describeStage("MarkRepairedTask",
            Entity.CMS_SERVICE,
            "Mark the asset as repaired.");
    }

    public boolean execute(JobContext ctx, LCMState status) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be marked status.");
                return false;
            }

            LifeCycleManager.getInstance().saveState(target, status, ctx.getJobStateData().getOwner());
            
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "LCM state changed to "+status+" for " + target);
         
            AssetLifeManager.getInstance().addLifeStatus(target, "MarkLCMStatusTask", LifeStatusDetail.Operation.FUNCTION, status, true, "mark lcm state");
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Mark lcm status to "+status+" failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Mark lcm status to "+status+" failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
