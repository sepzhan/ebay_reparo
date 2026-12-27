package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RackScrubTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.RackScrub", "Tries to scrub if any OS is still running on the asset");

    public static Entity describe() {
        return DescribeUtils.describeStage("RackScrubTask",
            Entity.IPMI_SERVICE,
            "Pings if flask is running, then make the scrub call");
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
            }

            String rackid = jsonInput.getString(JobConstants.PARENT);
            try {
                TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
                if (tasks == null || tasks.length == 0) {
                    jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.ERROR, "No asset for scrubbing");
                    return false;
                }

                for (TaskStatusData task: tasks) {
                    if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED || task.getExecutionStatus() ==
                        JobStatusEnum.EXECUTING) {
                        String assetid = task.getId();

                        StatusUpdateData[] taskStatus = task.getStatusUpdates();
                        boolean pxeBootSuccess = true;
                        for (StatusUpdateData pxeStatus: taskStatus) {
                            if (pxeStatus.getStatusMessage().contains(
                                "PXEBoot failed")) {
                                task.updateStatus(JobStatusEnum.EXECUTING,
                                    "Skipped Scrub  - " + assetid);
                                pxeBootSuccess = false;
                            }
                        }

                        if (pxeBootSuccess) {
                            try {
                                JSONObject taskResult = (JSONObject) task.getResult();
                                BMC bmc = new BMC(rackid, assetid,
                                    taskResult.getString(StateConstants.MANUFACTURER),
                                    taskResult.getString(StateConstants.MAC),
                                    taskResult.getString(StateConstants.ETHMAC),
                                    null, null, null);
                                final String ethip = bmc.getETHMACIP();
                                //CLCM-4779  use salt to check, only cares if this asset's minios is on
                                if (bmc.inMinios(true, true)) {
                                    if (bmc.scrub(taskResult.getString(StateConstants.SERIAL), ethip)) {
                                        task.updateStatus(JobStatusEnum.EXECUTING, "Scrub Success");
                                    } else {
                                        task.updateStatus(JobStatusEnum.EXECUTING, "Scrub Failed");
                                    }
                                } else {
                                    task.updateStatus(JobStatusEnum.EXECUTING,
                                        "Asset is not in minios, skipped scrub");
                                }
                            } catch (Exception e) {
                                LOG.ERROR(this, e, "Error scrubbing asset " + assetid);
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                LOG.ERROR(this, ex, "Error scrubbing rack " + rackid);
                ctx.setResult(jsonResult);
                return true;
            }
        } finally {
            rt.stop();
        }

        ctx.setResult(jsonResult);
        return true;
    }

    public boolean isFlaskRunning(String rackid, String assetid, BMC bmc, String ethip) throws Exception {
        boolean flaskRunning = false;
        if (!StringUtils.isBlank(ethip)) {
            String commands = bmc.getFlaskCommands(bmc.getETHMACIP());
            if (commands == null || commands.length() == 0) {
                LOG.INFO(this, assetid + " Flask Get call failed: Commands list returned empty or null");
            } else {
                flaskRunning = true;
            }
        } else {
            LOG.DEBUG(this, assetid + " : No IP for ETHMAC " + bmc.getETHMAC());
        }

        return flaskRunning;
    }
}