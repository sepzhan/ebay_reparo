package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class UnbootstrapInitTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.UnbootstrapInitTask", "Initialize the rack for unbootstrapping");

    public static Entity describe() {
        return DescribeUtils.describeStage("UnbootstrapInitTask", 
            Entity.CMS_SERVICE,
            "Validate there are no node servers on any asset and then set rack lifecycle to sunset.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();

        RollingTimer rt = Task.copy();
        try {
            rt.start();

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UNBOOTSTRAP_INIT);
            

            // Only a single target (rackid) is expected for unbootstrap rack
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no target to unbootstrap");
                return false;
            }
            EntityResult assets = null;
            // Load the rack assets to verify no node servers and setup tasks
            if (Validator.isRack(target)) {
                assets = StateServer.getInstance().assets(target, 
                        true, StateServer.SOURCE.DEFAULT);
                if (assets == null || assets.getTotalNum() == 0) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "Rack assets not found");
                    return false;
                } 
            } else {
                assets = StateServer.getInstance().asset(jsonInput.getString(JobConstants.PARENT), target, 
                        StateServer.SOURCE.DEFAULT);
            }
            

            int used = 0;
            for (Entity entity : assets.getResult()) {
                // We can't rely on the STATE field so double check with a query for node servers.
                // This can likely be optimized once CMS is enabled.
                String server = null;
                EntityResult nresult = StateServer.getInstance().nodeServerLogicalOnAsset(entity.getName(), StateServer.SOURCE.DEFAULT);
                if (nresult != null && nresult.getTotalNum() == 1) {
                    Entity nodeServer = nresult.getSingle();
                    server = nodeServer.getName();
                }
                TaskStatusData taskStatus = jobStateData.getTaskStatus(entity.getName());
                if (!StringUtils.isBlank(server)) {
                    used++;
                    taskStatus.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
                    taskStatus.updateStatus(JobStatusEnum.ERROR,
                        "Asset in use (node server " + server + "), unbootstrap not permitted");
                } else {
                    // Rack UnbootstrapJob for TechRefresh. update asset capacity substate to "TechRefresh" in SNOW
                    String requester = StringUtils.isNotBlank(ctx.getJobStateData().getOwner()) ? ctx.getJobStateData().getOwner() : "UnbootstrapInitTask";
					requester = JobUtil.getRequesterWithJobSource(requester, ctx);
                    String updateReason = "requester: " + requester + "; reason: Set TechRefresh during rack unbootstrap initialization";
                    SnowClient.getService().updateWCState(entity.getName(), null, "TechRefresh", updateReason);
                }
            }

            if (used > 0) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Rack found with " +
                    assets.getTotalNum() + " but " + used + 
                    " are still in use. Evacuate all servers before decomming rack.");
                return false;
            }

            try {              
                if (Validator.isRack(target)) {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Rack found with " + assets.getTotalNum() + " servers, none in use.");

                    String comment = null;
                    if (jsonInput.containsKey(JobConstants.COMMENT)) {
                        comment = jsonInput.getString(JobConstants.COMMENT);
                    }
                    if (StringUtils.isBlank(comment)) {
                        comment = "decom of rack initiated";
                    }
                    StateUpdate.setRackLifecycle(target, 
                            StateServerUtil.LIFECYCLESTATUS.sunset.toString(),
                            ctx.getJobStateData().getOwner(), comment);
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Rack lifecycle changed to sunset.");
                    
                    if(ctx.hasScrub()){
                    	StateUpdate.setRackOwner(target, 
                                PaasContext.getProperty("rack.owner.decom", "GFS"),
                                ctx.getJobStateData().getOwner(), "decom of rack complete");
                    	ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Scrub selected - Rack owner set to GFS so that pxeboot would not trigger rebootstrap.");
                    }
                    return true; 
                } else {
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Bootstrap Init task completed.");
                    return true;
                }
            } catch (Exception xe) {
                String msg = "Error changing rack lifecycle to sunset " + target;
                LOG.ERROR(this, xe, msg);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
            }

            return false;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Unbootstrap validation failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Unbootstrap validation failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
