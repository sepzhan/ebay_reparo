package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class OffboardC3HypervisorTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("phantom.offboardhypervisor.timeout", 120) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.OffboardC3Hypervisor", "PHANTOM OFFBOARD_HYPERVISOR");

    public static Entity describe() {
        return DescribeUtils.describeStage("OffboardC3HypervisorTask",
            Entity.PHANTOM_SERVICE,
            "Call PAHNTOM to offboard hypervisor.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_ADD_CAPACITY);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_PHANTOM_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.OFFBOARD_C3_HYPERVISOR);
                 
            String host =  null;
            if (jsonInput.containsKey(JobConstants.NODE_SERVER)) {
                host = jsonInput.getString(JobConstants.NODE_SERVER);
            } 
             
            try {
                PaasResponse r = new PaasResponse("offboardhypervisor", host, null, null, null);
                if (!PhantomManager.getInstance().offboardC3Hypervisor(r, host, true)) {
                    String message = "Failure offboarding c3 hypervisor : " + r.getStatus().getMessage();
                    LOG.ERROR(this, message);
                    FaultReport.FAULT fault = FaultReport.FAULT.PHANTOM;
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            message);
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING,
                            "Offboard C3 hypervisor initiated. Phantom Job id:" + r.getId());
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    ctx.setResult(jsonResult);
                    return true;
                }
            } catch (Exception xe) {
                String message = "Failure Offboard C3 hypervisor";
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
