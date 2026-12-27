package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RackStatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RackStatus", "RackStatus change");

    public static Entity describe() {
        return DescribeUtils.describeStage("RackStatusTask", 
            Entity.CMS_SERVICE,
            "Reset the adminstatus (ServingTraffic, Maintenance) of the rack.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RACKSTATUS);
            final String rackStatus = jsonInput.getString(JobConstants.RACKSTATUS);
            if (StringUtils.isBlank(rackStatus)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "No rack status specified.");
                ctx.setResult(jsonResult);
                return false;
            }

            // Only a single rack is expected for rackstatus
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There is no rack available to be modified");
                return false;
            }
            
            try {
                StateUpdate.setRackStatus(target, rackStatus,
                    ctx.getJobStateData().getOwner(), rackStatus + " manual change");
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Rack status " + rackStatus + " succeeded for " + target);
                return true;
            } catch (Exception xe) {
                String msg = "Error changing rack status for rack " + target;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
            }

            return false;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Rack status failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Rack status change failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
