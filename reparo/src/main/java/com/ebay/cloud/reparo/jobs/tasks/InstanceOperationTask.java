package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.messaging.WsmClient;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class InstanceOperationTask {

	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.instanceoperation.timeout", 600);
	private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.InstanceOperation", "IAAS INSTANCE_OPERATION");

    public static Entity describe() {
        return DescribeUtils.describeStage("InstanceOperationTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to perform a specific instance operation (start, stop, reset, reboot).");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        boolean ircEnabled = PaasContext.getBooleanProperty("irc.enable", false);
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_INSTANCE_OPERATION);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.INSTANCE_OPERATION);
            
            String action = "";
            if (jsonInput.containsKey(JobConstants.INSTANCE_ACTION)) {
                action = jsonInput.getString(JobConstants.INSTANCE_ACTION);
            }
            
            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no server(s) available for "+action);
                return false;
            }
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Instance Operation Action: "+ action);

            boolean ircSent = false;
            if (ircEnabled && ctx.isApplicableCOS()) {
                // WSM Alert suppression for targets
                WsmClient wsmClient = WsmClient.getInstance();
                LOG.INFO(this, "Disable alerting WSM for target shutdown");
                wsmClient.disableAlert(target, ctx.getJobStateData().getOwner(), 
                    "Manual server shutdown");
                ircSent = IRCManager.getInstance().sendMessage("Starting " + 
                    IRCUtil.formatRestartServerMessage(ctx.getJobStateData().getOwner(), 
                    target, ctx.getJobId().toString()));
            }
            
            if (jsonInput.containsKey(JobConstants.FQDN)) {
                target = jsonInput.getString(JobConstants.FQDN);
            }
            
            boolean failed = false;
            try {
                PaasResponse r = new PaasResponse("instanceOperation", target, null, null, null);
                if (!IaasManager.getInstance().instanceOperation(r, target, action)) {
                    failed = true;
                    String resetMsg = "Failure in performing '" + action + ":" + target + " : " +
                        r.getStatus().getMessage();
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.setResult(jsonResult);
                    LOG.ERROR(this, resetMsg);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                        resetMsg);
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                        action + " initiated. IAAS Job id:" + r.getId());
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    ctx.setResult(jsonResult);
                }
            } catch (Exception xe) {
                failed = true;
                String instanceOpMsg = "Failure '"+action+"' server '" + target;
                LOG.ERROR(this, xe, instanceOpMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, instanceOpMsg);
                return false;
            }

            ctx.setResult(jsonResult);
             ctx.changeJobData(JobStatusEnum.EXECUTING, 
                "Server '"+action+"' initiated, irc message is " + (ircSent ? "" : "not ") + "sent.");
            if (ircSent) {
                IRCManager.getInstance().sendMessage(
                    (failed ? "Failed " : "Complete ") + 
                    IRCUtil.formatRestartServerMessage(ctx.getJobStateData().getOwner(), 
                    target, ctx.getJobId().toString()));
            }

            return true;
        } finally {
            rt.stop();
        }
    }
}
