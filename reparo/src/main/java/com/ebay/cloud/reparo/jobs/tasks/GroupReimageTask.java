package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.Iterator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.iaas.IaasUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.StrategyUtil;

public class GroupReimageTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.reimageServer.timeout", 120) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.GroupReimage", "IAAS REIMAGE_SERVER");

    public static Entity describe() {
        return DescribeUtils.describeStage("GroupReimageTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to reimage.");
    }
    
    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_REIMAGE_SERVER);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.REIMAGESERVER);
            final JSONObject jsonStrategy = (JSONObject) jsonResult.get(StrategyUtil.UPDATE_STRATEGY);
            final String groupId = jsonStrategy.getString(StrategyUtil.PATCH_GROUP);
            try {
                List<String> targetList = JobUtil.buildTaskTargetList(jobStateData, groupId);
                Iterator<String> it = targetList.iterator();
                while (it.hasNext()) {
                    String targetString = it.next();
                    PaasResponse r = new PaasResponse("reimageServer", targetString, null, null, null);
                    TaskStatusData task = jobStateData.getTaskStatus(targetString);
                    try {
                        reimage(task, ctx, jsonResult, r, targetString);
                    } catch(Exception ex) {
                        LOG.ERROR(this, ex, "Reimage Exception occured");
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
                        task.updateStatus(JobStatusEnum.ERROR, "Reimage Exception occured");
                        task.setResult(jsonResult);
                    } 
                }
            } catch (Exception xe) {
                String message = "Exception occured while reimaging";
                LOG.ERROR(this, xe, message);
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Reimage Initiated");
            return true;
        } finally {
            rt.stop();
        }
    }
    
    
    private boolean reimage(TaskStatusData taskStatus, JobContext ctx, JSONObject jsonResult, 
            PaasResponse r, String target) throws Exception{
        EntityResult vmresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+target, 1, false);
        if (vmresult.getTotalNum() != 1) {
            return false;
        }
        Entity vm = vmresult.getSingle();
        String currentosprofile = vm.get(StateConstants.OSCOMPUTEPROFILE);
        Entity osprofileEntity = IaasUtil.blessedOSProfile(currentosprofile);
        if (osprofileEntity == null) {
            return false;
        }
        String reimageosprofile = osprofileEntity.getName();
        String reimageprofileversion = osprofileEntity.get("version");
        if (!IaasManager.getInstance().reimageServer(r, target, 
                reimageosprofile, reimageprofileversion, "")) {
            String flexupMsg = "Failure reimaging. "+ r.getStatus().getMessage();
            LOG.ERROR(this, flexupMsg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.IAAS.toString());
            taskStatus.setEndTime(new Date());
            taskStatus.setAction(FaultReport.FAULT.IAAS.toString());
            taskStatus.updateStatus(JobStatusEnum.ERROR, flexupMsg);
            taskStatus.setResult(jsonResult);
            return false;
            
        } else {
           JSONObject result = (JSONObject)taskStatus.getResult();
           result.put(JobConstants.JOBID, r.getId());
           taskStatus.setResult(result);
           taskStatus.updateStatus(JobStatusEnum.EXECUTING,
                "ReimageServer initiated with Image profile:"+reimageosprofile+" "+reimageprofileversion+"" +
                		". IAAS Job "+ r.getId());
           return true;
        }   
    }
}
