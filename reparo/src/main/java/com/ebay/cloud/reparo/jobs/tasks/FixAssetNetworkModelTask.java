package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.net.NetDBLookupException;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ProcessPayload;

public class FixAssetNetworkModelTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.FixNodeLom", "Fix Node Lom");

	public static Entity describe() {
		return DescribeUtils.describeStage("FixAssetModel",
				Entity.CMS_SERVICE,
				"Fixes asset model if broken from the latest payload");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();		
		final JobStateData jobStateData = ctx.getJobStateData();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		try {
			rt.start();
			final String rack = jsonInput.containsKey(JobConstants.PARENT) ? jsonInput.getString(JobConstants.PARENT) : null;
			TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
			if (tasks == null || tasks.length == 0) {
				jsonResult.put(JobConstants.REASON, 
						FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "No assets for fixing model");
				return false;
			} 
			ArrayList<String> faultyAssets = new ArrayList<String>();
			Set<String> faults = new HashSet<String>();
			for (TaskStatusData task : tasks) {
				String assetid = task.getId();
				JSONObject result = (JSONObject)task.getResult();
				EntityResult assetresult = StateServer.getInstance().asset(rack, assetid, SOURCE.DEFAULT);
				if (assetresult == null || assetresult.getResult() == null || assetresult.getResult().size() != 1) {
					setTaskError(task, FaultReport.FAULT.CMS, "Unable to find asset in CMS: "+assetid);
					LOG.ERROR(this, "Unable to find asset in CMS");
					faultyAssets.add(assetid);
					continue;
				}
				try {
					SKUReport report = new SKUReport(rack, assetresult.getSingle());
					String payload = report.loadYamlPayload(report, ctx, null);
					if (payload == null) {
						result.put("payload", false);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped fixing Asset Network Model as Payload/facts.yaml is empty or doesn't exist.  Any DHCP/LOM IP issues can only be resolved via a PXE boot of the box.");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Skipped Updating Asset Attributes as Payload is empty.");
						LOG.DEBUG(this, "Payload/facts.yaml not found for asset : " + assetid);
						continue;
					} else {
						result.put("payload", true);
						ProcessPayload converter = new ProcessPayload(payload);
						JSONArray interfaces = converter.getAssetNetworkInfo();
						if (interfaces == null) {
							setTaskError(task, FaultReport.FAULT.MINIOS, "Unable to get assets network information");
							LOG.ERROR(this, "Unable to get the network information for asset : "+ assetid);
							faultyAssets.add(assetid);
							continue;
						}
	                    result.put(JobConstants.NETWORK_INTERFACES, interfaces);
						NoSManager.getInstance().relateIfacePortVlan(result, interfaces, task, ctx.getJobStateData().getOwner(), false);
						task.setResult(result);
					}
				} catch (Exception ne) {
					String createRelationshipsMsg = "Error occured while updating interfaces on asset: " + assetid;
					LOG.ERROR(this, createRelationshipsMsg);
					setTaskError(task, FaultReport.FAULT.NETDB, createRelationshipsMsg+";"+ne.getMessage());
					faultyAssets.add(assetid);
					faults.add(FaultReport.FAULT.NETDB.toString());
					//StateServerUtil.changeHealthAndHealthStatus(assetid, ctx, jsonInput, "Upserting interfaces task Failed");
				}
			}

			if (faultyAssets.size() > 0) {
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "Failed in networking model fix up task. List of assets that failed: " + faultyAssets.toString());
				return false;
			} else {
				ctx.setResult(jsonResult);
				//ctx.changeJobData(JobStatusEnum.EXECUTING, "Completed asset model rebuild task.");
				return true;
			}

		} catch (Exception e) {
			LOG.ERROR(this, e.getMessage());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.ERROR, "Failed in networking model fix up task. List of assets that failed; "+e.getMessage());
			return false;
		}

	}
	
	private void setTaskError(TaskStatusData task, FaultReport.FAULT fault, String errorMessage) throws JobException {
		JSONObject result = (JSONObject)task.getResult();
		result.put(JobConstants.REASON, fault.toString());
		task.setResult(result);
		task.setEndTime(new Date());
		task.setAction(fault.toString());
		task.updateStatus(JobStatusEnum.ERROR, errorMessage);
	}
}
