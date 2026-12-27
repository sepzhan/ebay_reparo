package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;


public class ValidateNodeServerTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.validateNodeServer", "ValidateNodeServer");
    
    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateNodeServerTask",
            Entity.CMS_SERVICE,
            "For each asset inside a rack, checks to see if the asset has node server.");
    }

    public boolean execute(JobContext ctx, boolean errorIfExists) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_VALIDATE_NODE_SERVER);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            String rackid = jsonInput.getString(JobConstants.PARENT);
            
            try
            {   
                int nodeServer = 0;
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                    jsonResult.put(JobConstants.REASON, 
                        FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "No assets found in the rack");
                    return false;
                }
                
                for (TaskStatusData task : tasks) {
                    if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                        task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                        String assetid = task.getId();
                        JSONObject result = (JSONObject) task.getResult();
                        //check if asset has node server or not.
                        EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, 
                                StateServer.SOURCE.DEFAULT);
                        if (noderesult.getTotalNum() >= 1) {
                            nodeServer++;
                            if (errorIfExists) {                               
                                result.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                                task.setEndTime(new Date());
                                task.setAction(FaultReport.FAULT.CMS.toString());
                                task.setResult(result);
                                task.updateStatus(JobStatusEnum.ERROR, 
                                        "Node server exists on this asset.");
                            } else {
                                for (Entity nodeServerEntity : noderesult.getResult()) {
                                    result.put(JobConstants.DELETE_IP, nodeServerEntity.get(StateConstants.IPADDRESS));
                                    result.put(JobConstants.COMPUTETYPE, nodeServerEntity.get(StateConstants.COMPUTETYPE));
                                    task.updateStatus(JobStatusEnum.EXECUTING, 
                                            "Node server exists on this asset. " + nodeServerEntity.get(StateConstants.IPADDRESS));
                                    task.setResult(result);
                                }                                
                            }                           
                        } else {
                            if(!errorIfExists) {
                                task.setResult(result);
                                task.updateStatus(JobStatusEnum.COMPLETED, 
                                        "Node server does not exist on this asset.");
                            }
                        }
                    }
                }
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "Completed validating all the assets. No. of assets with node server = "+nodeServer);            
            } catch (Exception xe) {
                String updateWiriMsg = "Exception occured while validating if node server exists on asset.";
                LOG.ERROR(this, updateWiriMsg);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Exception occured while validating if node server exists on asset.");
          }
            return true;
        } finally {
            rt.stop();
        }
    }
}
