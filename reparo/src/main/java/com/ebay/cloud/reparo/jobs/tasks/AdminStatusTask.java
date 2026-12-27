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

public class AdminStatusTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.AdminStatus", "AdminStatus change at node server");

    public static Entity describe() {
        return DescribeUtils.describeStage("AdminStatusTask", 
            Entity.CMS_SERVICE,
            "Reset the admin status (SACHECK, NORMAL, BRCHECK, CMCHECK, SMOKE, DEBUG)" +
            " of the target.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            if (!jsonInput.containsKey(JobConstants.NODE_SERVER_IP)) {
                ctx.changeJobData(JobStatusEnum.SUBMITTED, 
                    "Skipping node server adminstatus, not applicable.");
                ctx.setResult(jsonResult);
                return true;
            }

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_ADMINSTATUS);
            final String adminStatus = jsonInput.getString(JobConstants.ADMINSTATUS);
            if (StringUtils.isBlank(adminStatus)) {
                ctx.changeJobData(JobStatusEnum.SUBMITTED, 
                        "Skipping node server adminstatus. Admin status is null.");
                    ctx.setResult(jsonResult);
                return true;
            }

            final String nodeServer = jsonInput.getString(JobConstants.NODE_SERVER_IP);

            // Only a single node server is expected for adminstatus
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be modified");
                return false;
            }
            
            try {
                StateUpdate.setAdminstatus(nodeServer, adminStatus,
                    ctx.getJobStateData().getOwner(), adminStatus + " manual change");
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Admin status " + adminStatus + " succeeded for " + nodeServer);
                return true;
            } catch (Exception xe) {
                String msg = "Error changing admin status for node server " + nodeServer;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
            }

            return false;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Admin status failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, 
                "Admin status change failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
