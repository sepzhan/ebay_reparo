package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RestartKVMTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RestartKVM", "RESTART_KVM");

    public static Entity describe() {
        return DescribeUtils.describeStage("RestartKVMTask",
            Entity.JOB_SERVICE,
            "Restarts a KVM.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_RESTART_KVM);

            // only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, 
                    "There are no KVM server(s) available to be rebooted.");
                return false;
            }

            String serverid = "";
            if (jsonInput.containsKey(JobConstants.SERVERID)) {
                serverid = jsonInput.getString(JobConstants.SERVERID);
            }
            String zone = "";
            if (jsonInput.containsKey(JobConstants.ZONE)) {
                zone = jsonInput.getString(JobConstants.ZONE);
            }   
            String region = "";
            if (jsonInput.containsKey(JobConstants.REGION)) {
                region = jsonInput.getString(JobConstants.REGION);
            }   
            String ip = "";
            if (jsonInput.containsKey(JobConstants.IP)) {
                ip = jsonInput.getString(JobConstants.IP);
            }          

            try {
            	NovaManager.getInstance().rebootServer(region, zone, serverid);
                ctx.setResult(jsonResult);
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Rebooted KVM.");
            	return true;
            } catch (Exception xe) {
                String rebootMsg = "Failure rebooting KVM " + ip;
                LOG.ERROR(this, xe, rebootMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, rebootMsg);
                return false;
            }
        } finally {
            rt.stop();
        }
    }
}
