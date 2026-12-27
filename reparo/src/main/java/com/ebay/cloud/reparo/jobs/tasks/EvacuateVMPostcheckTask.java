package com.ebay.cloud.reparo.jobs.tasks;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.nova.NovaManagerExtention;
import com.ebay.cloud.reparo.nova.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import java.util.concurrent.ExecutorService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;


class CheckEvacuateResult implements Callable<String> {
	private NovaRegionInfoExtention m_regionInfo;
	private String m_uuid;
	private String m_token;
	private int m_sleepTimeInMS;
	private String m_oldPhysicalHost;
	private final int refreshTimes = 10;

	public CheckEvacuateResult(NovaRegionInfoExtention regionInfo,
							   String uuid,
							   String token,
							   int sleepTimeInMS,
							   String oldPhysicalHost) {
		m_regionInfo = regionInfo;
		m_uuid = uuid;
		m_token = token;
		m_sleepTimeInMS = sleepTimeInMS;
		m_oldPhysicalHost = oldPhysicalHost;
	}

	private boolean isOldHostname(String newHostname) {
		String shortHostname = newHostname.split("\\.")[0];
		String oldshortHostname = m_oldPhysicalHost.split("\\.")[0];
		LOG.DEBUG(this, "Compare hostname " + oldshortHostname + " & " + shortHostname);
		if (oldshortHostname.compareToIgnoreCase(shortHostname) != 0) {
			// not old hostname anymore.
			return false;
		}
		return true;
	}

	public String call() throws Exception {
		try {
			String vmStatus = m_regionInfo.getNovaVMStatus(m_uuid, m_token);

			// If meets error.
			if (vmStatus.compareToIgnoreCase("ERROR") == 0) {
				return m_uuid + ":" + false;
			}

			// If PhysicalHost still not changed.
			String vmPhysicalHost = m_regionInfo.getNovaVMPhysicalHost(m_uuid, m_token);
			LOG.DEBUG(this, m_uuid  + " Old physical HV hostname = " + m_oldPhysicalHost);
			LOG.DEBUG(this, m_uuid + " New physical HV hostname = " + vmPhysicalHost);
			for (int i = 0; isOldHostname(vmPhysicalHost) && i < refreshTimes; ++i) {
				Thread.sleep(m_sleepTimeInMS / refreshTimes);
				vmPhysicalHost = m_regionInfo.getNovaVMPhysicalHost(m_uuid, m_token);
				LOG.DEBUG(this, m_uuid + " Try refresh the new HV hostname = " + vmPhysicalHost);
			}

			// If wait a long time, still in the old physical host.
			// Think it's failed.
			JSONObject vmObject = m_regionInfo.getNovaShowResult(m_uuid, m_token);
			String vmip = m_regionInfo.getVMIPFromJSONObject(vmObject);
			String vmfqdn = m_regionInfo.getVMFqdnFromJSONObject(vmObject);
			String email = m_regionInfo.getUserEmailFromJSONObject(vmObject, m_token);
			vmPhysicalHost = m_regionInfo.getNovaVMPhysicalHost(m_uuid, m_token);

			// if the vm is no IP and no FQDN such pre-prod.
			// we need to set the ip and fqdn as vmuuid.
			// to avoid emtail notify error
			// while email notify error will cause job failure.
			// although use try/catch to catch the email notify exception.
			boolean bSendEmail = true;
			if (StringUtils.isBlank(vmip) || StringUtils.isBlank(vmfqdn) || StringUtils.isBlank(email)) {
				bSendEmail = false;
			}

			if (!isOldHostname(vmPhysicalHost)) {
				if (bSendEmail) {
					EmailNotify.notifyVMEvacuateSuccess(vmfqdn,
							vmip,
							m_uuid,
							null, // set appName = null
							m_regionInfo.getRegion(),
							email,
							null); // no cc email address.
				}
				return m_uuid + ":" + true;
			} else {
				if (bSendEmail) {
					EmailNotify.notifyVMEvacuateFailure(vmfqdn,
							vmip,
							m_uuid,
							null, // set appName = null
							m_regionInfo.getRegion(),
							email,
							null); // no cc email address.
				}
				return m_uuid + ":" + false;
			}
		} catch (Exception e) {
			// When find nova unavailable, set the operation to failure.
			LOG.DEBUG(this, "Catch exception when checking evacuate results " + e.getMessage());
			return m_uuid + ":" + "error";
		}
	}
}


public class EvacuateVMPostcheckTask {
	private JobContext m_ctx = null;
	private final int aWaitTime = 600000;
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.NovaEvacuateVMPostcheckTask", "To check the status of VM which has been evacuated.");

	/**
	 * Return the description ot this task.
	 *
	 * @return Entity contains the related string.
	 */
	public static Entity describe() {
		return DescribeUtils.describeStage("NovaEvacuateVMPostcheckTask",
				Entity.JOB_SERVICE,
				"To check the status of VM which has been evacuated.");
	}

	private boolean waitJobDone(List<Future<String> > fsList, final int waitTimeinMS) throws Exception {
		final int checkTimes = 10;
		final int everySleepTime = waitTimeinMS / checkTimes;
		for (int i = 0; i < checkTimes; ++i) {
			Thread.sleep(everySleepTime);
			int notDoneThreadNumber = 0;
			for (Future<String> fs : fsList) {
				if (!fs.isDone()) {
					notDoneThreadNumber ++;
				}
			}

			if (notDoneThreadNumber == 0) return true;
		}

		return false;
	}

	private void done(String message) {
		m_ctx.changeJobData(JobStatusEnum.EXECUTING, "NovaEvacuateVMPostCheck : " + message);
	}

	private void warning(String message) {
		final JSONObject jsonResult = m_ctx.getJsonResult();
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_FAILURE, "ERROR_TAG = " + message);
		m_ctx.changeJobData(JobStatusEnum.EXECUTING,
				"NovaEvacuateVMPostCheck : meets error" + message + ", but job would continue.");
		try {
			m_ctx.setResult(jsonResult);
		} catch (Exception e) {
			LOG.WARN(this, "Can not set data into jsonResult for EVACUATE_VMS_REQUEST_FAILURE");
		}
	}
	/**
	 * The main process of this task.
	 * Mainly used to collect the VMs that can be evacuated.
	 *
	 * @param ctx
	 * @throws Exception
	 */
	private void process(JobContext ctx) throws Exception {
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();

		// Update the json result.
		jsonResult.put(JobConstants.STAGE, JobConstants.STATE_EVACUATE_VM_POSTCHECK);
		jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
		jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));
		
		// If no vm has been evacuate.
		String evacuate_vms = jsonResult.getString(JobConstants.EVACUATE_VMS);
		if (StringUtils.isBlank(evacuate_vms) || evacuate_vms.indexOf("-") == -1) {
			ctx.setResult(jsonResult);
			done("No vm evacuated, no need to do post check.");
			return;
		}

		// If no POST api for evacuate has been success.
		String evacuatePostSuccess = jsonResult.getString(JobConstants.EVACUATE_VMS_REQUEST_SUCCESS);
		if (StringUtils.isBlank(evacuatePostSuccess) || evacuatePostSuccess.indexOf("-") == -1) {
			ctx.setResult(jsonResult);
			done("No vm evacuate request success. skip post check.");
			return;
		}

		// jsonResults is globally, so here we should collect my settings from jsonResult.
		done("Collect evacuated vms and do post check.");

		String m_region = jsonResult.getString(JobConstants.AVAILABILITY_ZONE);

		// this is short hostname.
		String oldPhysicalHost = jsonResult.getString(JobConstants.EVACUATE_OLD_PHYSICAL_HOSTNAME);

		// Update the token.
		NovaRegionInfoExtention regionInfo = NovaManagerExtention.getInstance().getRegionInfo(m_region);
		regionInfo.refreshToken();
		String token = regionInfo.getToken();

		// Deal with the evacuated vms.
		String []successEvacuateArray = evacuatePostSuccess.split(",");
		ExecutorService executor = PaasContext.newBlockingThreadPool(successEvacuateArray.length, aWaitTime);

		// Use a list to store the results.
		ArrayList<Future<String> > allResults = new ArrayList<Future<String> >();

		for (String uuid : successEvacuateArray) {
			// begin to create thread.
			CheckEvacuateResult checkResultThread = new CheckEvacuateResult(regionInfo,
					uuid, token, aWaitTime, oldPhysicalHost);
			Future<String> fs = executor.submit(checkResultThread);
			allResults.add(fs);
		}

		waitJobDone(allResults, aWaitTime);

		// Use string to record the success/failure results.
		ArrayList<String> postCheckSuccess = new ArrayList<String>();
		ArrayList<String> postCheckFailure = new ArrayList<String>();

		// Check the results.
		for (Future<String> fs : allResults) {
			if (!fs.isDone()) {
				LOG.DEBUG(this, "The thread is not over!");
			} else {
				String result = fs.get();
				String uuid = result.split(":")[0];

				if (result.split(":")[1].compareToIgnoreCase("error") == 0) {
					warning("Can not check result for vm uuid = " + uuid);
					continue;
				}

				boolean bRes = Boolean.parseBoolean(result.split(":")[1]);
				LOG.DEBUG(this, "Evacuate success for vm = " + uuid + " " + bRes);
				if (bRes) {
					postCheckSuccess.add(uuid);
				} else {
					postCheckFailure.add(uuid);
				}
			}
		}

		// close all the thread to check
		// evacuating status.
		executor.shutdown();
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_SUCCESS, StringUtils.join(postCheckSuccess, ","));
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_SUCCESS_NUMBER, postCheckSuccess.size());
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_FAILURE, StringUtils.join(postCheckFailure, ","));
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_FAILURE_NUMBER, postCheckFailure.size());
		ctx.setResult(jsonResult);

		// If meets failure. All evacuation are failed.
		done("Evacuated vm success = " + postCheckSuccess.size() + "/" + allResults.size());
	}

	/**
	 * Use the given context to prepare evacuate vms.
	 *
	 * @param ctx
	 * @return success/failure?
	 */
	public boolean execute(JobContext ctx) {
		RollingTimer rt = Task.copy();
		try {
			m_ctx = ctx;
			rt.start();
			process(ctx);
			return true;
		} catch (Exception e) {
			warning("process(): get error = " + e.getMessage());
			// when meets error, just raise out the error information.
			// let other tasks in Stage to continue.
			return true;
		} finally {
			rt.stop();
		}
	}
}
