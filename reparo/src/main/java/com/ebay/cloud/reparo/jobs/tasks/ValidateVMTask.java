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
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;


public class ValidateVMTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateVM", "VALIDATE_VM");
    private static final int AGENT_PORT = PaasContext.getIntProperty("agents.query.port", 12020);
    private static final String AGENT_SCHEME = PaasContext.getProperty("agents.query.scheme", "https");
    private static final String AGENT_VI = PaasContext.getProperty("agents.vi.uri", "/agent/ValidateInternals.html");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateVMTask",
            Entity.JOB_SERVICE,
            "Verify the VM task completed and the server can be pinged.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        try {            
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
                 
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "VM not found");
                return false;
            }
            
            try {
                if (!NetworkUtil.ping(target)) {
                   jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS);
                   ctx.setResult(jsonResult);
                   ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Failed to ping the VM: " + target);
                   return false; 
                }
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "Ping succeeded for the VM: " + target);
                String url = AGENT_SCHEME + "://" + target + ":" + AGENT_PORT + AGENT_VI;
                if (!NetworkUtil.checkURL(url, OpType.GET, NetworkUtil.CHECK_TIMEOUT)) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS);
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Failed to ping the VM agent: " + url);
                    return false;
                }
                ctx.changeJobData(JobStatusEnum.EXECUTING,
                        "Ping succeeded for the VM agent: " + url);
                return true;
                
            } catch (Exception xe) {
                LOG.ERROR(this, xe, "Validate vm check failure on " + target);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Fault performing validate vm");
                return false;
            }  
        } finally {
            rt.stop();
        }
    }
}
