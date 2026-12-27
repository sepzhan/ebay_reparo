package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.HashSet;
import java.util.Set;
import org.apache.commons.lang.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateValidate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DeleteAssetServerTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.DeleteAssetServerTask",
        "Before deleting assetserver entity, verifies if all the relationships has been deleted");

    public static Entity describe() {
        return DescribeUtils.describeStage("DeleteAssetServerTask",
            Entity.CMS_SERVICE,
            "Deletes AssetServer entity from Asset");
    }

    public boolean execute(JobContext ctx) throws Exception {
        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();

        RollingTimer rt = Task.copy();
        try {
            rt.start();

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DELETE_ASSETSERVER);

            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for deleting AssetServer entity");
                return false;
            }
            Set<String> nonDecommAssetList = new HashSet<String> ();
            for (TaskStatusData task: tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() == JobStatusEnum.EXECUTING) {
                    String assetid = task.getId();
                    JSONObject result = (JSONObject) task.getResult();

                    if (StringUtils.isNotBlank(assetid)) {
                        StringBuilder fault = new StringBuilder();
                        if (!StateValidate.validateAssetUnregistered(assetid, fault)) {
                            nonDecommAssetList.add(assetid);
                            String message = "Validate unregister failed - " + fault.toString();
                            LOG.ERROR(this, message);
                            result.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                            task.setEndTime(new Date());
                            task.setResult(result);
                            task.updateStatus(JobStatusEnum.ERROR, message);
                        } else {
                            try {
                                CMSUpdate.deleteAssetServerAndRelationship(assetid, ctx.getJobStateData().getOwner());
                                task.setEndTime(new Date());
                                task.setResult(result);
                                task.updateStatus(JobStatusEnum.COMPLETED, "AssetServer entity deleted");
                            } catch (Exception e) {
                                LOG.ERROR(this, "Failure deleting assetserver for: " + assetid);
                                nonDecommAssetList.add(assetid);
                                String message = "Failure deleting AssetServer entity";
                                LOG.ERROR(this, message);
                                result.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                                task.setEndTime(new Date());
                                task.setResult(result);
                                task.updateStatus(JobStatusEnum.ERROR, message);
                            }
                        }
                    }
                }
            }
            if (!nonDecommAssetList.isEmpty()) {
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "Assets not completely decommed: " + nonDecommAssetList.toString());
                return false;
            }

            ctx.changeJobData(JobStatusEnum.EXECUTING,
                "Deleting all AssetServer entities in rack.");
            return true;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Deleting AssetServer entity failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Deleting AssetServer failure");
            return false;
        } finally {
            rt.stop();
        }
    }
}