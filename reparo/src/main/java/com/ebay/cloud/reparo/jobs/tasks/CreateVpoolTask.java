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
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class CreateVpoolTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.createVpool.timeout", 60) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.CreateVPool", "IAAS CREATE_VPOOL");

    public static Entity describe() {
        return DescribeUtils.describeStage("CreateVpoolTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to create a vpool of the app.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CREATE_VPOOL);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.CREATEVPOOL);

            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }
            
            try {
                PaasResponse r = new PaasResponse("createCompute", target, null, null, null);

                if (!IaasManager.getInstance().createVpool(r)) {
                    String message = "Failure in vpool creation " + target + " : " + r.getStatus().getMessage();

                    LOG.ERROR(this, message);
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                            message);                   
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "CreateVpool initiated. IAAS Job id:" + r.getId());
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    ctx.setResult(jsonResult);
                    return true;
                }
            } catch (Exception xe) {
                String message = "Failure in create vpool on " + target;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
