package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.switchconfig.NetRangerManager;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class UpdateInventoryTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.updateInventory", "Update Inventory for current devices");

	public static Entity describe() {
		return DescribeUtils.describeStage("UpdateInventory",
				Entity.NETRANGER_SERVICE,
				"Adds/Updates NetDB Inventory with the current device's details");
	}

	public boolean execute (JobContext jctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JobStateData jobStateData = jctx.getJobStateData();
			final JSONObject jsonResult = jctx.getJsonResult();
			final JSONObject jsonInput = jctx.getJsonInput();
			final String target = jsonInput.getString(JobConstants.TARGETS);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				jctx.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
				jctx.setResult(jsonResult);
				return false;
			}

			try {
				TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
				if (tasks == null || tasks.length == 0) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					jctx.setResult(jsonResult);
					jctx.changeJobData(JobStatusEnum.ERROR, "No switches to configure");
					return false;
				}
				ArrayList<String> faultySwitches = new ArrayList<String>();
				for (TaskStatusData task : tasks) {
					String device = task.getId();
					JSONObject taskData = (JSONObject)task.getResult();
					String deviceId = taskData.containsKey(JobConstants.DEVICE_ID) ? 
							taskData.getString(JobConstants.DEVICE_ID) : null;
					String nrServer = taskData.containsKey(JobConstants.NETRANGER_SERVER) ? 
							taskData.getString(JobConstants.NETRANGER_SERVER) : null;
					if (deviceId == null || nrServer == null) {
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
						task.updateStatus(JobStatusEnum.ERROR, "Failure retriving device id or netranger server from input: "+device);
						faultySwitches.add(device);
						continue;
					}
					
					boolean response = NetRangerManager.updateInventoryRestCall(deviceId, device, nrServer);
					if (!response) {
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.NETRANGER.toString());
						task.updateStatus(JobStatusEnum.ERROR, "Failure adding device inventory to net ranger: "+device);
						LOG.ERROR(response, "Failed to add device inventory to net ranger");
						faultySwitches.add(device);
						continue;
					}
					task.setEndTime(new Date());
            		task.updateStatus(JobStatusEnum.EXECUTING, "Added device to Net Ranger inventory");
				}
				if (faultySwitches.size() > 0) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETRANGER.toString());
					jctx.changeJobData(JobStatusEnum.ERROR, "Failed to add following switches to net ranger inventory: " 
							+ faultySwitches.toString());
				} else {
					jctx.changeJobData(JobStatusEnum.EXECUTING, "Finished adding all switches to Net Ranger inventory");
				}

				jctx.setResult(jsonResult);
				return faultySwitches.size() > 0 ? false : true;
			}catch (Exception e) {
				String message = "Failed to add device to net ragner inventory for switches in " + target;
				LOG.ERROR(this, e, message);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETRANGER.toString());
				jctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
				return false;
			}
		} finally {
			rt.stop();
		}
	}
}
