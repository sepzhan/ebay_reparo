package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class LoadBalancerTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "LoadBalancer.ChangeTask", "LoadBalancer enable/disbale traffic");
        
    public  boolean updateAssetStatus = true;

    public LoadBalancerTask(boolean update){

        this.updateAssetStatus = update;

    }

    public static Entity describe() {
        return DescribeUtils.describeStage("LoadBalancerTask",
            Entity.LB_SERVICE,
            "Call the LBMS service to enable or disable traffic to the server. If bypass load balancer is set, this task will do nothing. " +
            "If enabled, this task will first get the LB instance information from CMS, then the LBMS status is set to enable or disable traffic to the server.");
    }

    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        try {
            rt.start();
            if (ctx.isBypassLB()) {
                ctx.changeJobData(JobStatusEnum.SUBMITTED, 
                    "Skipping load balancer, bypass enabled");
                ctx.setResult(jsonResult);
                return true;
            }

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_LOADBALANCER);

            // Only a single node server is expected for adminstatus
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available to be modified");
                return false;
            }

            final String instanceId = jsonInput.getString(JobConstants.INSTANCE_ID);
            final String cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
            final String nodeServer = jsonInput.containsKey(JobConstants.NODE_SERVER_IP) ? jsonInput.getString(JobConstants.NODE_SERVER_IP) : "";
            final String adminStatus = jsonInput.containsKey(JobConstants.ADMINSTATUS) ? jsonInput.getString(JobConstants.ADMINSTATUS) : "";
            
            if (StringUtils.isBlank(instanceId) || StringUtils.isBlank(cos)) {
                ctx.changeJobData(JobStatusEnum.SUBMITTED, 
                    "Skipping load balancer, no service instance or classOfService");
                ctx.setResult(jsonResult);
                return true;
            }

            final boolean lbenable = jsonInput.getBoolean(JobConstants.LBENABLE);
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult result = stateApp.serviceInstance(instanceId);
            Entity instance = result.getSingle();
            stateApp.lbmsInfo(instance, false);

            try {
                PaasResponse r = new PaasResponse("lbStatus", null, null, null, null);
                if (!LbmsManager.getInstance().setLBStatus(r, instance, cos,
                    ctx.getJobStateData().getOwner(), lbenable)) {
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                            "Load balancer status change failed. " + r.getStatus().getMessage());
                } else {
                	if (!StringUtils.isBlank(nodeServer)) {
                		// CLCM-3255 - No change in assetstatus
                		 if(updateAssetStatus) {
                            StateUpdate.setAssetstatus(nodeServer, lbenable ? "live" : "prep", ctx.getJobStateData().getOwner(), "Changed asset status to: " + (lbenable ? "live" : "prep"));
                        }
                	}
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            "Load balancer status change succeeded. " + 
                                    "Load balancer " + (lbenable ? "enabled" : "disabled") + ". This may take upto 5-10 minutes to reflect in the system.");

                }
            } catch (Exception xe) {
                String msg = "Error changing load balancer for node server " + target;
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            }


            // OK to fail on changing LB (not all nodes behind an LB)
            ctx.setResult(jsonResult);
            return true;

        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS);
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "LoadBalancer failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "LoadBalancer change failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}
