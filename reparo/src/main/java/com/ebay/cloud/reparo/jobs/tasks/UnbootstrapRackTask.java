package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Set;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateValidate;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class UnbootstrapRackTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.UnbootstrapRackTask", "Finish unbootstraping the rack (set state to DECOM)");

    public static Entity describe() {
        return DescribeUtils.describeStage("UnbootstrapRackTask", 
            Entity.CMS_SERVICE,
            "Set the rack to state DECOM.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();

        RollingTimer rt = Task.copy();
        try {
            rt.start();

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UNBOOTSTRAP_RACK);

            // Only a single target (rackid) is expected for unbootstrap rack
            final String target = jsonInput.getString(JobConstants.TARGETS);
            String disposition = jsonInput.getString(JobConstants.DISPOSITION);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no rack to unbootstrap");
                return false;
            }

            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No Rack Id found");
                return false;
            }
            
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                "Validated all assets have been decommed in rack.");

            try {
                StateUpdate.setRackLifecycle(target, 
                    StateServerUtil.LIFECYCLESTATUS.decom.toString(),
                    ctx.getJobStateData().getOwner(), "decom of rack complete");
                StateUpdate.setRackOwner(target, 
                    PaasContext.getProperty("rack.owner.decom", "GFS"),
                    ctx.getJobStateData().getOwner(), "decom of rack complete");
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Rack lifecycle changed to decom and owner to GFS.");
            } catch (Exception xe) {
                String msg = "Error changing rack lifecycle to sunset " + target;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
                return false;
            }

            // Open a DECOM ticket upon completion of RACK decom
            if (jsonInput.containsKey(JobConstants.OPEN_TICKET) &&
                jsonInput.getBoolean(JobConstants.OPEN_TICKET)) {
                try {
                    String datacenter = StateServerUtil.extractDatacenter(target);
                    if (StringUtils.isBlank(datacenter)) {
                        datacenter = "PHX";
                    }
					String transid = TraceAndSnowService.getService().createDECOM(target, "Please DECOM rack.",
							"Rack fully decommed from Stratus, no node servers remain, and rack owner set to "
									+ PaasContext.getProperty("rack.owner.decom", "GFS"),
							disposition, datacenter, ctx.getJobStateData().getOwner());
					if (!StringUtils.isBlank(transid) && !StringUtils.containsIgnoreCase(transid, "Exception")) {
						Thread.sleep(20000);
						org.codehaus.jettison.json.JSONObject st = SnowClient.getService().getDecomTicket(target);
						String ticketid = null;
						if (st != null) {
							ticketid = st.getString("number");
						}
						if (!StringUtils.isBlank(ticketid)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Rack DECOM Snow ticket created: " + ticketid + ",  transaction id: " + transid);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Rack DECOM Snow ticket created. Could not fetch the ticket id, transaction id: " + transid);
						}
					} else {
						ctx.changeJobData(JobStatusEnum.ERROR, "Rack decommed, but failed creating Snow DECOM ticket. Reason: " + transid);
						return true;
					}
                } catch (Exception xe) {
                    String msg = "Rack decommed, but failed creating Snow DECOM ticket on " + 
                        target;
                    LOG.ERROR(this, xe, msg);
                    ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
                    return false;
                }
            }

            return true;

        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Rack decom validation failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Rack decom validation failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
