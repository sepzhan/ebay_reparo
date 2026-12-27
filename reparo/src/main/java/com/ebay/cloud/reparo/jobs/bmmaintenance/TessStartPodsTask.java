package com.ebay.cloud.reparo.jobs.bmmaintenance;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import org.apache.commons.lang.StringUtils;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import net.sf.json.JSONArray;

import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessStartPodsRequest;

public class TessStartPodsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.TessStartPods", "Set tess start containers annotation.");

	public static Entity describe() {
		return DescribeUtils.describeStage("TessStartPodsTask", Entity.CMS_SERVICE, "Set tess start containers annotation.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String assetid = jsonInput.getString(JobConstants.ASSET);
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TESS_START_PODS);
			ctx.setResult(jsonResult);
			
			//set tess start containers annotation
			boolean call = submitTessStartPods(assetid, ctx);
			if (call) {
				return true;
			}			
			return false;

		} catch (Exception ex) {
			String status = "Failed to execute tess start pods api";
			LOG.ERROR(this, ex, "Failed to execute tess start pods api: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.TESS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while executing tess start pods api");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private boolean submitTessStartPods(String assetid, JobContext ctx) throws Exception {
		String errMsg = null;
		try {
			TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
			PerformResponse resp = req.perform();
			JSONObject res = resp.getResult();
			JSONObject annotations = res.getJSONObject("response").getJSONObject("annotations");
			
			if (annotations.containsKey("infra.tess.io/proactive-maintenance-until")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that proactive maintenance annotation still exists.");
			} else {
				//set tess proactive maintenance annotation
				TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(assetid, 15);
				PerformResponse aresp = setMWRequest.perform(3, 10);
				if (aresp.getStatus()) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Proactive maintenance annotation expired, added again for 15m.");
					Thread.sleep(30 * 1000);
				} else {
					LOG.ERROR(this, "Set maintenance annotation failed for " + assetid + ", response: " + aresp.getResult());
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Proactive maintenance annotation expired, failed to add again for 15m");
				}
			}		
			
			String count = null;
			String cstatus = null;
			boolean status = false;
			if (annotations.containsKey("compute.tess.io/start-kubelet-and-containers-count")) {
				count = annotations.getString("compute.tess.io/start-kubelet-and-containers-count");
			}
			if (annotations.containsKey("compute.tess.io/start-kubelet-and-containers-count-status")) {
				cstatus = annotations.getString("compute.tess.io/start-kubelet-and-containers-count-status");
			}
			if (StringUtils.isBlank(count) && StringUtils.isBlank(cstatus)) {
				count = "1";
				status = true;
			} else if (StringUtils.isNotBlank(count)) {
				int icount = Integer.parseInt(count);
				if (StringUtils.isNotBlank(cstatus)) {
					int istatus = Integer.parseInt(cstatus);
					if (icount == istatus) {
						int finalCount = icount + 1;
						count = String.valueOf(finalCount);
					} else {
						errMsg = "Start count(" + icount + ") and start count status(" + istatus + ") mismatch";
						if (MafDao.tessFailureExists(assetid, "StartPods")) {
							MafDao.updateTessFailure(assetid, "StartPods", errMsg, ctx.getJobStateData().getOwner());
						} else {
							MafDao.insertTessFailure(assetid, "StartPods", errMsg, ctx.getJobStateData().getOwner());
						}
						return false;
					}
				} else {
					count = "1";
					status = true;
				}
			}
			TessStartPodsRequest spRequest = new TessStartPodsRequest(assetid, count, status);
			PerformResponse presp = spRequest.perform(3, 10);
			if (presp.getStatus()) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted Tess start pods API, will wait 2m for the pods to come up.");
				return true;
			} else {
				LOG.ERROR(this, "Tess start pods API failed for " + assetid + ", response: " + presp.getResult());
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to submit Tess start pods API");
				errMsg = presp.getResult().getString("response");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,  "Exception while calling Tess start pods api for: " + assetid);
		}
		
		if (MafDao.tessFailureExists(assetid, "StartPods")) {
			MafDao.updateTessFailure(assetid, "StartPods", errMsg, ctx.getJobStateData().getOwner());
		} else {
			MafDao.insertTessFailure(assetid, "StartPods", errMsg, ctx.getJobStateData().getOwner());
		}
		return false;
	}
	
}
