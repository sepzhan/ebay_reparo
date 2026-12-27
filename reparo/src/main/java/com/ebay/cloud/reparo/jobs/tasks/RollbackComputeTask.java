package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import java.util.Date;

public class RollbackComputeTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.rollbackCompute.timeout", 60) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.RollbackCompute", "IAAS ROLLBACK_COMPUTE");

    public static Entity describe() {
        return DescribeUtils.describeStage("RollbackComputeTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to rollback the compute on the server.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_ROLLBACK_COMPUTE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, "RollbackCompute");
            
            // Only a single target is expected for reboot
            String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
                return false;
            }

            final String assetId = jsonInput.getString(JobConstants.ID);
            if (StringUtils.isBlank(assetId)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No Asset Id found");
                return false;
            }
            if (jsonInput.containsKey(JobConstants.ASSET_TAG)) {
                target = jsonInput.getString(JobConstants.ASSET_TAG);
            }
            try {
                PaasResponse r = new PaasResponse("rollbackCompute", target, null, null, null);

                if (!IaasManager.getInstance().rollback(r, target)) {
                    String message = "Failure in rollback compute on " + assetId + " : " + r.getStatus().getMessage();

                    LOG.ERROR(this, message);
                    FaultMap fmap = IaasFaults.find(r.getStatus().getMessageCode());
                    FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
                    if (fmap != null) {
                        fault = fmap.getFault();
                    }
                    jsonResult.put(JobConstants.REASON, fault.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, message);
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "RollbackCompute initiated. IAAS Job id:" + r.getId());
                    jsonResult.put(JobConstants.JOBID, r.getId());
                    ctx.setResult(jsonResult);
                    return true;
                }
            } catch (Exception xe) {
                String message = "Failure in rollback compute on " + assetId;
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
