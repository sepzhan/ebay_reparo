package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.switchconfig.NetRangerManager;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class RestartPollerTask {
	
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.restartPoller", "Restart pollers to enable monitoring for the newly added switches");
	private static final String fakeTraceTicket = "NETWK99999999";
	public static Entity describe() {
		return DescribeUtils.describeStage("RestartPollers",
				Entity.NETRANGER_SERVICE,
				"Restarts Netranger pollers to enable monitoring for devices newly added");
	}
	
	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		try{
			rt.start();
			final JobStateData jobStateData = ctx.getJobStateData();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();
			final String target = jsonInput.getString(JobConstants.TARGETS);
			
			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
				ctx.setResult(jsonResult);
				return false;
			}
			final String ticketId = jsonInput.containsKey(JobConstants.TICKET_ID) ? 
					jsonInput.getString(JobConstants.TICKET_ID) : fakeTraceTicket;
			try {
				TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
				if (tasks == null || tasks.length == 0) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.ERROR, "No switches to configure");
					return false;
				}
				ArrayList<String> faultySwitches = new ArrayList<String>();
				ArrayList<String> faultyPollers = new ArrayList<String>();
				Set<String> uniqueNetRangerServers = new HashSet<String>();
				for (TaskStatusData task : tasks) {
					String tor = task.getId();
					JSONObject taskData = (JSONObject)task.getResult();
					String deviceId = taskData.containsKey(JobConstants.DEVICE_ID) ? 
							taskData.getString(JobConstants.DEVICE_ID) : null;
					String nrServer = taskData.containsKey(JobConstants.NETRANGER_SERVER) ? 
							taskData.getString(JobConstants.NETRANGER_SERVER) : null;
							
					if (deviceId == null || nrServer == null) {
						task.setEndTime(new Date());
						task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
						task.updateStatus(JobStatusEnum.ERROR, "Failure retriving device id or netranger server from input: "+tor);
						faultySwitches.add(tor);
						continue;
					}
					
					if (!NetRangerManager.lookupPollerList(deviceId, nrServer)) {
						uniqueNetRangerServers.add(nrServer);
						task.setEndTime(new Date());
						task.updateStatus(JobStatusEnum.EXECUTING, "Poller queued for restart");
					} else {
						task.setEndTime(new Date());
						task.updateStatus(JobStatusEnum.EXECUTING, "Device already in poller list");
					}
				}
				
				for(String server : uniqueNetRangerServers) {
					boolean result = NetRangerManager.restartPollerRestCall(ticketId, server);
					if (!result) {
						faultyPollers.add(server);
						LOG.ERROR(result, "Failed to restart poller on server: "+server);
						continue;
					}
					LOG.INFO(server, "Successfully restarted poller");
				}
				
				if (faultySwitches.size() > 0 || faultyPollers.size() > 0) {
					jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETRANGER.toString());
					ctx.changeJobData(JobStatusEnum.ERROR, "Failed to restart pollers for: " 
							+ (faultySwitches.size() > 0 ? faultySwitches.toString() : faultyPollers.toString()));
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Finished restarting pollers");
				}

				ctx.setResult(jsonResult);
				return faultySwitches.size() > 0 || faultyPollers.size() > 0 ? false : true;
				
			} catch (Exception e) {
				String message = "Failed to restart poller " + target + " : " +
						e.getMessage();
				LOG.ERROR(this, e, message);
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.NETRANGER.toString());
				ctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
				return false;
			}
			
		} finally {
			rt.stop();
		}
	}
}
