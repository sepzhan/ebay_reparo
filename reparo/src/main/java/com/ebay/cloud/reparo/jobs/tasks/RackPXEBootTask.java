package com.ebay.cloud.reparo.jobs.tasks;

import org.apache.commons.lang3.StringUtils;
import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RackPXEBootTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RackPXEBootTask", "Initiates pxe boot from IPMI on all assets in a rack");

    public static Entity describe() {
        return DescribeUtils.describeStage("UnbootstrapScrubTask",
            Entity.IPMI_SERVICE,
            "Call IPMI to PXE boot all the assets in a rack to the MiniOS.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();

        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();

            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No target found for job");
                return false;
            }

            String rackid = jsonInput.getString(JobConstants.PARENT);
            try {
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "No assets to run pxe boot command");
                    return false;
                }

                for (TaskStatusData task: tasks) {
                    if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED || 
                            task.getExecutionStatus() == JobStatusEnum.EXECUTING) {
                        String assetid = task.getId();
                        JSONObject taskResult = (JSONObject) task.getResult();
                        BMC bmc = new BMC(rackid, assetid,
                            taskResult.getString(StateConstants.MANUFACTURER),
                            taskResult.getString(StateConstants.MAC),
                            taskResult.getString(StateConstants.ETHMAC),
                            null, null, null);
//                      if (!bmc.bmcPXEBoot()) {
                        boolean isPxeBoot = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT));
                        if (!isPxeBoot) {
                            task.updateStatus(JobStatusEnum.EXECUTING,
                                "PXEBoot failed " + assetid);
                        } else {
                            task.updateStatus(JobStatusEnum.EXECUTING,
                                "PXEBoot initiated " + assetid);
                        }
                    }
                }
            } catch (Exception ex) {
                LOG.ERROR(this, ex, "Exception occured while pxebooting  assets in rack - " + rackid);
                ctx.setResult(jsonResult);
                return true;
            }

            ctx.setResult(jsonResult);
            return true;
        } finally {
            rt.stop();
        }
    }
}
