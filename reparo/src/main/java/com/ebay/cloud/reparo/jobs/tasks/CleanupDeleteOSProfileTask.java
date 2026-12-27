package com.ebay.cloud.reparo.jobs.tasks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.cmscleanup.UserDays;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.dns.PtrRecord;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.lbms.LbmsRest;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import org.apache.commons.lang.StringUtils;

public class CleanupDeleteOSProfileTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CleanupDeleteOSProfile",
			"Delete OS profile instance from CMS.");

	public static Entity describe() {
		return DescribeUtils.describeStage("CleanupDeleteOSProfileTask", Entity.CMS_SERVICE,
				"Delete OS profile instance from CMS.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		boolean res = false;
		String ospExist = jsonResult.getString("osp_exist");
		try {
			rt.start();
			if (StringUtils.equalsIgnoreCase(ospExist, "exist")) {
				String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
				jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_DELETE_OS_PROFILE);
				String user = jsonInput.getString(JobConstants.JOB_OWNER);
				
				CMSClientContext context = new CMSClientContext();
				context.setComment(user + "@ebay.com:reparo - cms cleanup utility");
				context.setUser(user);
				CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
				String cr = null;
				if (jsonResult.containsKey(JobConstants.CR_TICKET)) {
					cr = jsonResult.getString(JobConstants.CR_TICKET);
				}
				String re = cmsClient.deleteAndBackupEntity("OsProfileInstance", ip, cr, context);
				res = StringUtils.containsIgnoreCase(re, "Succeeded");
				if(res) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Deleted OS profile instance successfully");
					if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
						String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Deleted OS profile instance successfully. ";
						jsonResult.put(JobConstants.CR_NOTES, notes);
						ctx.setResult(jsonResult);
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "OS profile instance deletion " + re);
					if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
						String notes = jsonResult.getString(JobConstants.CR_NOTES) + "OS profile instance deletion failed. ";
						jsonResult.put(JobConstants.CR_NOTES, notes);
						ctx.setResult(jsonResult);
					}
					jsonResult.put(JobConstants.REASON, "OS profile instance deletion failed");
	    			ctx.setResult(jsonResult);
				}
				return res;
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "No OS profile found.");
				if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
					String notes = jsonResult.getString(JobConstants.CR_NOTES) + "No OS profile found. ";
					jsonResult.put(JobConstants.CR_NOTES, notes);
					ctx.setResult(jsonResult);
				}
				return true;
			}
			
		} catch (Exception ex) {
			String status = "Exception occurred while deleting OS profile instance: " + ex.getMessage();
			LOG.ERROR(this, ex, "Exception occurred while deleting OS profile instance: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, "OS profile instance deletion exception");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
				String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Exception occurred while deleting OS profile instance. ";
				jsonResult.put(JobConstants.CR_NOTES, notes);
				ctx.setResult(jsonResult);
			}
			return false;
		} finally {
			rt.stop();
		}
	}
}
