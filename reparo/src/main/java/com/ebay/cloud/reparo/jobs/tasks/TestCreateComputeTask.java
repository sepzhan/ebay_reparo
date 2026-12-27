package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.SddzDualWriteContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class TestCreateComputeTask {
    
    public static final String TASK_NAME = TestCreateComputeTask.class.getName();  
    
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.TestCreateComputeTask", "IAAS TestCreateComputeTask");

    public static Entity describe() {
        return DescribeUtils.describeStage("TestCreateComputeTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to do create compute. Delete the compute afterwards");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonInput = ctx.getJsonInput();
        final JSONObject jsonResult = ctx.getJsonResult();
        final boolean needDualWrite = jsonResult.containsKey(JobConstants.SDDZ_DUALWRITE)
                && jsonResult.getBoolean(JobConstants.SDDZ_DUALWRITE);
        
        try {

            rt.start();
            
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                return false;
            }

            String rackid = "";
            if(jsonInput.containsKey(JobConstants.PARENT)) {
                rackid = jsonInput.getString(JobConstants.PARENT);
            } else if(jsonResult.containsKey(JobConstants.PARENT)){
                rackid = jsonResult.getString(JobConstants.PARENT);
            }
            
            EntityResponse r = new EntityResponse(TASK_NAME,
                    target, null, null, null);
            r.setUser(ctx.getJobStateData().getOwner());
            
            String overwrite = jsonResult.containsKey(JobConstants.OVERWRITE_OWNER) ? jsonResult.getString(JobConstants.OVERWRITE_OWNER):null;
            try {
                SddzDualWriteContext.setEnabled(needDualWrite);
                JobsManager.getInstance().provisiontest(r, rackid, target, overwrite);
            } finally {
                SddzDualWriteContext.clear();
            }
            String jobid = r.getId();
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    String.format("Started the test create compute job %s on asset %s",  
                            jobid, target));
            jsonResult.put(JobConstants.CHILD_JOB_ID, jobid);
            ctx.setResult(jsonResult);
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Failed launching a test create compute job " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Failed launching a test create compute job");
            return false;
        } finally {

            rt.stop();
        }

    }
}
