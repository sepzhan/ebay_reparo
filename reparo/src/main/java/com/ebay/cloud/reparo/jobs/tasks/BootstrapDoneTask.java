package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class BootstrapDoneTask {
	private static final RollingTimer Task = RollingTimer.getTimer(
	        "JobsManager.BootstrapDone", "Initialize Bootstrap Validate Task");

    public static Entity describe() {
        return DescribeUtils.describeStage("BootstrapDoneTask", 
            Entity.CMS_SERVICE,
            "Change the rack owner to stratus rack and lifecycle to live");
    }

    public boolean execute(JobContext ctx) throws Exception {
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BOOTSTRAP_DONE);
            // Only a single target (rackid) is expected for bootstrap rack
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "There is no rack to bootstrap");
                return false;
            }
            
            try {   
            	String rackOwner = "stratusrack";
            	if(ctx.isIronic()){
            		rackOwner = "ironic";
            	}
                StateUpdate.setRackLifecycle(target, 
                    StateServerUtil.LIFECYCLESTATUS.live.toString(),
                    ctx.getJobStateData().getOwner(), "bootstrap of rack complete");
                StateUpdate.setRackOwner(target, 
                    rackOwner,ctx.getJobStateData().getOwner(), "bootstrap of rack complete");
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Rack lifecycle changed to live and owner to "+rackOwner);
                StateUpdate.setRackStatus(target, StateServerUtil.RACKSTATUS.ServingTraffic.toString(),  ctx.getJobStateData().getOwner(), "bootstrap of rack complete");
                
                if (jsonResult.containsKey(JobConstants.LATEST_TESTCREATECOMPUTE_ASSET)) {
                	String assetTestToCreateCompute = jsonResult.getString(JobConstants.LATEST_TESTCREATECOMPUTE_ASSET);
                	JSONObject userData = StateServer.getInstance().getReparoUserData(assetTestToCreateCompute);
                	try {
                		JSONObject testCreateCompute = userData.getJSONObject(JobConstants.LATEST_TESTCREATECOMPUTE);
                    	testCreateCompute.put(JobConstants.TRY_CREATECOMPUTE_RESULT, true);
                    	userData.put(JobConstants.LATEST_TESTCREATECOMPUTE, testCreateCompute);
                    	StateUpdate.setReparoUserData(assetTestToCreateCompute, userData, ctx.getJobStateData().getOwner(), "update create compute result when bootstrap for asset :"+assetTestToCreateCompute);
					} catch (Exception e) {
						LOG.DEBUG(this, "update create compute result when bootstrap error "+e.getMessage());
					}
                	
                } 
          
              //Close bootstrap ticket
				if (jsonInput.containsKey(JobConstants.TICKET_ID) && 
						StringUtils.isNotBlank(JobConstants.TICKET_ID)) {
					String ticketid = jsonInput.getString(JobConstants.TICKET_ID);
					try {
						if(TraceAndSnowService.getService().closeTicket(ticketid, "Boostrap Complete", null)){
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
				                    "Bootstrap ticket closed -" + ticketid);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, 
				                    "Closing bootstrap ticket failed -" + ticketid);
						}
						 
		               
					} catch (Exception xe) {
						// Continue with bootstrapping rack, close ticket is a best-effort operation
						String msg = "Closing bootstrap ticket failed";
						LOG.ERROR(this, xe, msg);
						ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
					}
				}
            } catch (Exception xe) {
                String msg = "Error changing rack lifecycle to live and owner to stratusrack " + 
                    target;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
                return false;
            }  
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Rack bootstrap done task failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Rack bootstrap setting rack owner and lifecycle failed.");
            return false;
        } finally {
            rt.stop();
        }
    	return true;
    }
}
