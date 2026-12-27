package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import org.apache.commons.lang3.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class DeleteReservedResourceGroupTask {

    public static final int TIMEOUT = PaasContext.getIntProperty("iaas.reservedresources.timeout", 300);
    private static final RollingTimer Task = RollingTimer.getTimer(
        "DeleteReservedResources", "IAAS DELETE_RESERVED_RESOURCE");

    public static Entity describe() {
        return DescribeUtils.describeStage("DeleteReservedResourceTask",
            Entity.IAAS_SERVICE,
            "Call IAAS to delete reserved resources on an asset/assets in a rack.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        try {
            rt.start();

            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonResult = ctx.getJsonResult();

            jsonResult.put(JobConstants.STAGE, JobConstants.DELETE_RESERVED_RESOURCE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.DELETE_RESERVED_RESOURCE);

            TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "No assets for removing reserved resources relationships");
                return false;
            }
            boolean allSuccess = true;
            for (TaskStatusData task: tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() == JobStatusEnum.EXECUTING) {
                    String assetid = task.getId();
                    JSONObject result = (JSONObject) task.getResult();

                    PaasResponse r = new PaasResponse("removeReservedResource", assetid, null, null, null);
                    try {
                        Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(assetid,
                            StateServer.SOURCE.DEFAULT);
                        boolean success = false;
                        if (reservedResource != null) {
                            String rrName = reservedResource.getName();
                            if (StringUtils.isNotBlank(rrName)) {                        	
                            	try {
									CMSUpdate.deleteReservedResourcesForAssetServer(assetid, rrName, ctx.getJobStateData().getOwner());
									success = true;
									try {
						            	boolean res = SnowClient.getService().updateRRState(assetid, "");
						            	LOG.INFO(this, "Snow delete RR result for "+assetid+">>>"+res);
						            }catch(Exception e) {
						            	LOG.ERROR(this, e, "ReservedResource deletion failure for snow on "+assetid+": " + e.getMessage());
						            }
								}catch(Exception e) {
									String message = "Deleting RR failed>>>"+e.getMessage();
									allSuccess = false;
									LOG.ERROR(this, message);
									result.put(JobConstants.REASON, message);
	                                task.setEndTime(new Date());
	                                task.setAction(FaultReport.FAULT.CMS.toString());
	                                task.setResult(result);
	                                task.updateStatus(JobStatusEnum.ERROR, message);
	                                continue;
								}                          	
                                //success = IaasManager.getInstance().removeReservedResource(r, assetid, rrName);
                            }
							if (success) {
								task.updateStatus(JobStatusEnum.EXECUTING,
										"DeleteReservedResource in CMS successfully " + rrName);
							}
                        } else {
                            task.setResult(result);
                            task.updateStatus(JobStatusEnum.EXECUTING, "No Reserved Resource to Delete");
                            continue;
                        }
                    } catch (Exception e) {
                        String message = "Failed to remove reserved resource on " + assetid;
                        LOG.ERROR(this, e, message);
                        result.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.CMS.toString());
                        task.setResult(result);
                        task.updateStatus(JobStatusEnum.ERROR, message);
                        continue;
                    }
                }
            }
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, "Delete Reserved Resource Task Completed");
            return allSuccess;
        } finally {
            rt.stop();
        }
    }
}