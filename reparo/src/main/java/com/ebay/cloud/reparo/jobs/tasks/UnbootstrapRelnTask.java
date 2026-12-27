package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class UnbootstrapRelnTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.unbootstrapreln.timeout", 10) * 60;
    private static final RollingTimer Task = RollingTimer.getTimer(
            "JobsManager.UnbootstrapReln", "Remove the reserved resource and cache relationships.");

    public static Entity describe() {
        return DescribeUtils.describeStage("UnbootstrapRelnTask",
            Entity.CMS_SERVICE,
            "Remove the reserved resource and cache relationships.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();
            final JSONObject jsonInput = ctx.getJsonInput();
            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_UNBOOTSTRAP_RELN);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);

            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No target found for job");
                return false;
            }
            
            try {
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "No assets for unregister relationships");
                    return false;
                }

                boolean succeeded = true;
                for (TaskStatusData task : tasks) {
                    if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                        task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                        String assetid = task.getId();
                        try {
                        	ICMSEntity assetEntity = CMSUpdate.getAssetServer(assetid);
                			if (assetEntity == null){
                				task.updateStatus(JobStatusEnum.COMPLETED, "Asset already unbootstrapped");
                				continue;
                			}
                        	if (Validator.isRack(jsonInput.getString(JobConstants.TARGETS))){
                        		StateDelete.removeCacheRelationshipAndCOS(assetid, ctx.getJobStateData().getOwner());
                        		task.setAction(JobConstants.STAGE_UNBOOTSTRAP_RELN);
                        		task.updateStatus(JobStatusEnum.EXECUTING, 
                        				"Cache relationships and COS removed from asset");
                        	} else {
                        		task.setAction(JobConstants.STAGE_UNBOOTSTRAP_RELN);
                        		task.updateStatus(JobStatusEnum.EXECUTING, 
                        				"Skipped COS and Cache relationship deletion. This will be performed only at rack level.");
                        	}
                        } catch (Exception se) {
                            LOG.ERROR(this, se, "Failure removing asset relationships " + 
                               " : " + assetid);
                            succeeded = false;
                            task.setEndTime(new Date());
                            task.setAction(FaultReport.FAULT.CMS.toString());
                            task.updateStatus(JobStatusEnum.ERROR, "Failure removing cache relationship: " + se.getMessage());
                        }
                    }
                }

                if (!succeeded) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                    ctx.changeJobData(JobStatusEnum.ERROR, "Failure removing asset relationships.");
                    return false;
                } else {
                    ctx.changeJobData(JobStatusEnum.EXECUTING, "Removed all asset cache relationships.");
                }

                ctx.setResult(jsonResult);
                return true;

            } catch (Exception xe) {
                String message = "Failure removing asset relationships " + target;
                LOG.ERROR(this, xe, message);
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CMS.toString());
                ctx.changeJobData(JobStatusEnum.EXECUTING, xe, message);
                return false;
            }

        } finally {
            rt.stop();
        }
    }
}
