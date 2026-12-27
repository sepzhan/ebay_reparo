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
import com.ebay.cloud.reparo.bm.management.tess.TessShutdownPodsRequest;

public class TessShutdownPodsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.TessShutdownPods", "Set tess shutdown containers annotation.");

	public static Entity describe() {
		return DescribeUtils.describeStage("TessShutdownPodsTask", Entity.CMS_SERVICE, "Set tess shutdown containers annotation.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		String assetid = jsonInput.getString(JobConstants.ASSET);
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TESS_SHUTDOWN_PODS);
			ctx.setResult(jsonResult);
			
			//set tess shutdown containers annotation
			boolean call = submitTessShutdownPods(assetid, ctx);
			if (call) {
				return true;
			}			
			return false;
			
		} catch (Exception ex) {
			String status = "Failed to execute tess shutdown pods api";
			LOG.ERROR(this, ex, "Failed to execute tess shutdown pods api: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.TESS.toString());
			jsonResult.put(JobConstants.RESCHEDULE_REASON, "Exception while executing tess shutdown pods api");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private boolean submitTessShutdownPods(String assetid, JobContext ctx) throws Exception {
		String errMsg = null;
		try {
			TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
			PerformResponse resp = req.perform();
			JSONObject res = resp.getResult();
			JSONObject annotations = res.getJSONObject("response").getJSONObject("annotations");
			String count = null;
			String cstatus = null;
			boolean status = false;
			if (annotations.containsKey("compute.tess.io/shutdown-kubelet-and-containers-count")) {
				count = annotations.getString("compute.tess.io/shutdown-kubelet-and-containers-count");
			}
			if (annotations.containsKey("compute.tess.io/shutdown-kubelet-and-containers-count-status")) {
				cstatus = annotations.getString("compute.tess.io/shutdown-kubelet-and-containers-count-status");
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
						errMsg = "Shutdown count(" + icount + ") and shutdown count status(" + istatus + ") mismatch";
						if (MafDao.tessFailureExists(assetid, "ShutdownPods")) {
							MafDao.updateTessFailure(assetid, "ShutdownPods", errMsg, ctx.getJobStateData().getOwner());
						} else {
							MafDao.insertTessFailure(assetid, "ShutdownPods", errMsg, ctx.getJobStateData().getOwner());
						}
						return false;
					}
				} else {
					count = "1";
					status = true;
				}
			}
			TessShutdownPodsRequest spRequest = new TessShutdownPodsRequest(assetid, count, status);
			PerformResponse presp = spRequest.perform(3, 10);
			if (presp.getStatus()) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted Tess shutdown pods API, will wait 15m for the pods to go down.");
				return true;
			} else {
				LOG.ERROR(this, "Tess shutdown pods API failed for " + assetid + ", response: " + presp.getResult());
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to submit Tess shutdown pods API");
				errMsg = presp.getResult().getString("response");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,  "Exception while calling Tess shutdown pods api for: " + assetid);
		}
		
		if (MafDao.tessFailureExists(assetid, "ShutdownPods")) {
			MafDao.updateTessFailure(assetid, "ShutdownPods", errMsg, ctx.getJobStateData().getOwner());
		} else {
			MafDao.insertTessFailure(assetid, "ShutdownPods", errMsg, ctx.getJobStateData().getOwner());
		}
		return false;
	}
	
}
