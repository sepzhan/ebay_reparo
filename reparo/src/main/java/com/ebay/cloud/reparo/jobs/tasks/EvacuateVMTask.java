package com.ebay.cloud.reparo.jobs.tasks;


import java.util.ArrayList;
import java.util.List;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.nova.NovaManagerExtention;
import com.ebay.cloud.reparo.nova.NovaRegionInfoExtention;
import com.ebay.cloud.reparo.nova.PhantomManager;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.*;


class IsEvacuatableThread implements Callable<String>{

	private String m_uuid;
	private NovaRegionInfoExtention m_regionInfo;

	public IsEvacuatableThread(String uuid, NovaRegionInfoExtention regionInfo) {
		m_uuid = uuid;
		m_regionInfo = regionInfo;
	}

	/**
	 * Task main process is here: Once a task has been submit to here.
	 * It will automaticaly running on a thread.
	 * In three cases, the VM is evacuatable:
	 * 1. Boot from Volume.
	 * 2. Boot from RBDImage backend.
	 * 3. Nova rest api is usable.
	 */
	public String call() throws Exception {
		// Because this class Implements Callable<String>.
		// So here should return the value.
		// recheck with nova show results.
		try {
			String token = m_regionInfo.getToken();

			LOG.DEBUG(this, "check vm is evacuateable, UUID = " + m_uuid);
			JSONObject json = m_regionInfo.getNovaShowResult(m_uuid, token);
			if (json == null) {
				return m_uuid + ":" + false;
			}

			// Check vm cos, if the vm is located in mpt-prod, return false.
			if (m_regionInfo.getVMCosFromJSONObject(json).compareToIgnoreCase("mpt-prod") == 0) {
				return m_uuid + ":" + false;
			}

			// Check vm status. If is ERROR, just return false.
			if(m_regionInfo.getNovaVMStatusFromJSONObject(json).compareToIgnoreCase("ERROR") == 0){
				return m_uuid + ":" + false;
			}
			// Check vm is in deleting status?
			if (m_regionInfo.getNovaVMStatusFromJSONObject(json).compareToIgnoreCase("deleting") == 0) {
				return m_uuid + ":" + false;
			}

			if (m_regionInfo.isBootFromRBDImage(json) ||
					m_regionInfo.isBootFromVolume(json)) {
				LOG.DEBUG(this, "vm " + m_uuid + " is evacuatable!");

				return m_uuid + ":" + true;
			}
		} catch (Exception e) {
			// If meet error here, we take this VM is not evacuatable.
			LOG.DEBUG(this, "Find error when check vm-is-evacutable" + e.getMessage());
			return m_uuid + ":" + "error";
		}

		LOG.DEBUG(this, "vm " + m_uuid + "is no evacuatable");

		return m_uuid + ":" + false;
	}
}


class EvacuateVMThread implements Callable<String> {
	private String m_uuid;
	private String m_token;
	private NovaRegionInfoExtention m_regionInfo;
	private String m_region;

	public EvacuateVMThread(NovaRegionInfoExtention regionInfo,
					 String token,
					 String uuid,
					 String region) {
		m_uuid = uuid;
		m_token = token;
		m_regionInfo = regionInfo;
		m_region = region;
	}

	public String call() throws Exception {
		// Begin to evacuate the VMs.
		try {
			JSONObject jsObj = m_regionInfo.getNovaShowResult(m_uuid, m_token);
			LOG.DEBUG(this, "Get jsonobject from nova show result.");
			if (jsObj == null) {
				return m_uuid + ":" + false;
			}

			// get the vm ip/fqdn/email
			String ip = m_regionInfo.getVMIPFromJSONObject(jsObj);
			LOG.DEBUG(this, "Get the related " + m_uuid + " vmip = " + ip);
			String fqdn = m_regionInfo.getVMFqdnFromJSONObject(jsObj);
			LOG.DEBUG(this, "Get the related " + m_uuid + " fqdn = " + fqdn);
			String email = m_regionInfo.getUserEmailFromJSONObject(jsObj, m_token);
			LOG.DEBUG(this, "Get user email address " + email);

			// send out email to notify.
			// when ip address is null or fqdn is null.
			// will cause email notify error.
			// while this job will be tag as error.
			// then jumps to error stage. That's not what we wanted.
			if (!(StringUtils.isBlank(ip) || StringUtils.isBlank(fqdn) || StringUtils.isBlank(email))) {
				EmailNotify.notifyVMEvacuate(fqdn,
						ip,
						m_uuid,
						null, // set appName = null
						m_region,
						email,
						null); // no cc email address.
				LOG.DEBUG(this, "Send out the notify email for evacuate " + m_uuid);
			}

			boolean evacuateResult = m_regionInfo.novaEvacuateVM(m_uuid, m_token);
			return m_uuid + ":" + evacuateResult;
		} catch (Exception e) {
			LOG.INFO(this, "Get error because of " + e.getMessage());
			return m_uuid + ":" + "error";
		}
	}
}


public class EvacuateVMTask {
	private JobContext m_ctx = null;
	private final int aWaitTime = 600000;
	private String m_region = null;
	private String m_fullHostname = null;
	private String m_shortHostname = null;
	private String m_errorMessage = null;
	private boolean m_evacuateFlag = true;

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.NovaEvacuateVMTask", "Prepare to use nova to evacuate vm to another HV.");

	/**
	 * Return the description ot this task.
	 *
	 * @return Entity contains the related string.
	 */
	public static Entity describe() {
		return DescribeUtils.describeStage("NovaEvacuateVMTask",
				Entity.JOB_SERVICE,
				"Prepare for nova evacuate vms which is boot from volume/rbdimage.");
	}

	/**
	 * Get the node server
	 *
	 * @param jsonInput
	 * @param targets
	 * @return Entity: node server
	 * @throws Exception
	 */
	private Entity getNodeServer(JSONObject jsonInput, final String targets) throws Exception {

		// check targets.
		if (StringUtils.isBlank(targets)) {
			warning("getNodeServer(): targets is blank!");
			return null;
		}

		// get assetID/rackID
		final String assetID = jsonInput.getString(JobConstants.ID);
		final String rackID = jsonInput.getString(JobConstants.PARENT);

		// get the asset.
		EntityResult result = StateServer.getInstance().asset(rackID,
				assetID, StateServer.SOURCE.DEFAULT);
		Entity asset = result.getSingle();
		if (asset == null) {
			warning("getNodeServer(): get asset = null!");
			return null;
		}

		Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);

		// set the hostname.
		m_fullHostname = asset.get(StateConstants.FQDN);
		m_shortHostname = m_fullHostname.split("\\.")[0];

		// Try to get the region.
		if (StringUtils.isBlank(m_region)) {
			m_region = PhantomManager.getInstance().hypervisorInfo(m_fullHostname).getAz();
			if (StringUtils.isBlank(m_region)) {
				m_region = StateServer.getInstance().getAZThroughVCluster(assetID);
				if (StringUtils.isBlank(m_region)) {
					StateServerUtil serverUtils = new StateServerUtil();
					m_region = serverUtils.getAvailabilityZone(rackID);
					m_region = m_region.toLowerCase();
					if (NovaManagerExtention.getInstance().getRegionInfo(m_region) == null) {
						warning("Can not get az for " + m_fullHostname);
						return null;
					}
				}
			}
		}

		m_region = m_region.toLowerCase();
		done("getNodeServer(): m_region = " + m_region);
		return asset;
	}

	/**
	 * Return all the VMs on this asset
	 *
	 * @param asset: contains the node server info.
	 * @return
	 * @throws Exception
	 */
	private ArrayList<String> getAllVMsOnAsset(Entity asset, NovaRegionInfoExtention regionInfo) throws Exception {

		// Use this list to store all the vms which can get instance UUID.
		LOG.DEBUG(this, "Begin to get all VMS on this asset");
		ArrayList<String> allVMs = new ArrayList<String>();

		// Get the short hostname.
		LOG.DEBUG(this, "Get the short hostname = " + m_shortHostname);

		try {
			String allVMsOnHost = regionInfo.listAllVMInHost(m_shortHostname, regionInfo.getToken());
			JSONObject json = JSONObject.fromObject(allVMsOnHost);

			// Scan each vm, then try to find out the VM not in CMS.
			// If the VM is not in CMS, then add to the allVM List.
			JSONArray res = json.getJSONArray("servers");
			LOG.INFO(this, "getAllVMOnAsset() VMs on " + m_shortHostname + " = " + res.size());
			for (Object o : res) {
				JSONObject r = JSONObject.fromObject(o);
				String vmUIUD = r.getString("id");
				if (allVMs.contains(vmUIUD) == false) {
					allVMs.add(vmUIUD);
				}
			}
			LOG.INFO(this, "getAllVMOnAsset(): " + m_shortHostname + " get " + allVMs.size() + " VMs");
		} catch (Exception e) {
			warning("getAllVMonAsset(): failure = " + e.getMessage());
			m_errorMessage = e.getMessage();
			return allVMs;
		}
		LOG.DEBUG(this, "Get all VMs on " + m_shortHostname + allVMs);
		return allVMs;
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


	/**
	 * Given all the vms, then return the evacuate-able VMs.
	 * Here we use threads to fetch the results.
	 * @param allVMs
	 * @return ArrayList: which contains the evacuate-able VMs.
	 * @throws Exception
	 */
	private ArrayList<String> getAllEvacuateVMs(ArrayList<String> allVMs) throws Exception {
		ArrayList<String> allEvacuateVMs = new ArrayList<String>();
		if (allVMs.size() <= 0) return allEvacuateVMs;

		int numberOfThreads = allVMs.size();
		// 600000 MILLISECONDS ~= 10 minutes.
		// Maxium wait for 10 minutes.

		ExecutorService executor = PaasContext.newBlockingThreadPool(numberOfThreads, aWaitTime);
		NovaRegionInfoExtention regionInfo = NovaManagerExtention.getInstance().getRegionInfo(m_region);

		LOG.DEBUG(this, "getALLEvacuateVMs input = " + allVMs.size());

		List<Future<String>> resultList = new ArrayList<Future<String>>();

		if (allVMs != null) {
			try {
				for (String uuid : allVMs) {
					IsEvacuatableThread callableTask = new IsEvacuatableThread(uuid, regionInfo);
					Future<String> threadResult = executor.submit(callableTask);
					resultList.add(threadResult);
				}
			} catch (Exception e) {
				warning("getEvacuateVMs(): " + e.getMessage());
				return allEvacuateVMs;
			}
		}

		// Wait all the threads running over.
		// max for 10 minutes.
		waitJobDone(resultList, aWaitTime);

		for (Future<String> fs : resultList) {
			try {
				if (!fs.isDone()) {
					LOG.DEBUG(this, "This thread is not done.");
				} else {
					String threadResult = fs.get();
					LOG.DEBUG(this, "Get result from thread = " + threadResult);

					String uuid = threadResult.split(":")[0];
					String relatedResult = threadResult.split(":")[1];

					// Deal with error when check is evacuate?
					if (relatedResult.compareToIgnoreCase("error") == 0) {
						warning("Check VM is evacuatable get error." + uuid);
						continue;
					}

					boolean bRes = Boolean.parseBoolean(relatedResult);

					// try to find out the related vm.
					for (String vmUUID : allVMs) {
						if (vmUUID.compareToIgnoreCase(uuid) == 0) {
							if (bRes) {
								allEvacuateVMs.add(uuid);
								break;
							}
						}
					}
				}
			} catch (Exception e) {
				warning("Fetch isVMEvacuatable thread result error!");
			}
		}

		executor.shutdown();
		LOG.DEBUG(this, "getALLEvacuateVMs output = " + allEvacuateVMs.size());
		return allEvacuateVMs;
	}

	private void done(String message) {
		m_ctx.changeJobData(JobStatusEnum.EXECUTING, "NovaEvacuateVMTask : " + message);
	}

	private void warning(String message) {
		final JSONObject jsonResult = m_ctx.getJsonResult();
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_FAILURE, "ERROR_TAG = " + message);
		m_ctx.changeJobData(JobStatusEnum.EXECUTING,
				"NovaEvacuateVMTask meets error: " + message + ", job continuing");
		try {
			m_ctx.setResult(jsonResult);
		} catch (Exception e) {
			LOG.WARN(this, "Can not set data into jsonResult for EVACUATE_VMS_REQUEST_FAILURE");
		}
	}

	private void putInitialEvacuateValues(JobContext ctx, JSONObject jsonResult, final String targets) throws  Exception{
		jsonResult.put(JobConstants.TARGETS, targets);
		jsonResult.put(JobConstants.VMS, "");
		jsonResult.put(JobConstants.EVACUATE_VMS, "");
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_SUCCESS, "");
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_FAILURE, "");
		jsonResult.put(JobConstants.AVAILABILITY_ZONE, m_region);
		jsonResult.put(JobConstants.EVACUATE_OLD_PHYSICAL_HOSTNAME, m_shortHostname);
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_SUCCESS, "");
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_FAILURE, "");
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_SUCCESS_NUMBER, 0);
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_FAILURE_NUMBER, 0);
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_SUCCESS_NUMBER, 0);
		jsonResult.put(JobConstants.EVACUATE_VMS_POST_CHECK_FAILURE_NUMBER, 0);
		ctx.setResult(jsonResult);
	}

	/**
	 * From json object to fetch how many vms are on this HV.
	 * For re-use of NovaEvacuateTask, did not use previous task info.
	 * @param jsonInput
	 * @return number of vms on this HV.
	 */
	private int vmNumberOnHV(JSONObject jsonInput) {
		final String rackID = jsonInput.getString(JobConstants.PARENT);
		final String assetID = jsonInput.getString(JobConstants.ID);

		EntityResult result = StateServer.getInstance().asset(rackID,
				assetID, StateServer.SOURCE.DEFAULT);
		Entity asset = result.getSingle();
		Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);

		if (asset != null) {
			EntityResult nodeResult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
			Entity nodeServer = nodeResult.getSingle();
			if (nodeServer != null) {
				if (StateServerUtil.hasVMs(asset)) {
					List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
					if (virtualMachines != null && virtualMachines.size() > 0) {
						return virtualMachines.size();
					}
				}
			}
		}

		return 0;
	}

	/**
	 * method to skip this task
	 * Sometimes, we just want to go through this job, but no vm would be evacuated.
	 * flag = true, evacuate vms that can do.
	 * flag = false, skip vms that can be evacuated.
	 */
	public void setEvacuateJobFlag(boolean flag) {
		m_evacuateFlag = flag;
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
		jsonResult.put(JobConstants.STAGE, JobConstants.STATE_EVACUATE_VM);
		jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
		jsonResult.put(JobConstants.NAME, jsonInput.getString(JobConstants.NAME));
		final String targets = jsonInput.getString(JobConstants.TARGETS);

		done("Asset information collect over.");

		putInitialEvacuateValues(ctx, jsonResult, targets);

		// If no vm found
		if (vmNumberOnHV(jsonInput) <= 0) {
			done("No vm found in CMS, skip evacuate task.");
			return;
		}

		Entity asset = getNodeServer(jsonInput, targets);
		NovaRegionInfoExtention regionInfo = NovaManagerExtention.getInstance().getRegionInfo(m_region);
		if (regionInfo == null) {
			warning("getRegionInfo(): regionInfo = null");
			return;
		}

		jsonResult.put(JobConstants.AVAILABILITY_ZONE, m_region);
		// when begin to do this task, force to refresh the token
		// to avoid token expired.
		regionInfo.refreshToken();
		// verify the token.
		String token = regionInfo.getToken();
		if (StringUtils.isBlank(token)) {
			warning("getKeystoneToken(): token is empty.");
			return;
		}

		// Get all the vms on this asset
		ArrayList<String> allVMs = getAllVMsOnAsset(asset, regionInfo);
		jsonResult.put(JobConstants.VMS, StringUtils.join(allVMs, ","));

		// Get all the evacuate-able vms on this asset
		ArrayList<String> allEvacuateVMs;

		if (m_evacuateFlag) {
			allEvacuateVMs = getAllEvacuateVMs(allVMs);
		} else {
			allEvacuateVMs = new ArrayList<String>();
		}

		jsonResult.put(JobConstants.EVACUATE_VMS, StringUtils.join(allEvacuateVMs, ","));
		done("total VM = " + allVMs.size() + ", to evacuate vm = " + allEvacuateVMs.size());

		// if no vm need to evacuate.
		if (allEvacuateVMs == null || allEvacuateVMs.size() == 0) {
			ctx.setResult(jsonResult);
			done("There are no vms need to evacuate.");
			return;
		}

		// Do evacuate.
		// Threads will running maximum for 5 minutes.
		ExecutorService executor = PaasContext.newBlockingThreadPool(allEvacuateVMs.size(), 300000);
		ArrayList<Future<String> > results = new ArrayList<Future<String> >();

		for (String uuid : allEvacuateVMs) {
			EvacuateVMThread evacuateVMThread = new EvacuateVMThread(regionInfo, token, uuid, m_region);
			Future<String> threadResult = executor.submit(evacuateVMThread);
			results.add(threadResult);
		}

		// waiting jobs over.
		waitJobDone(results, aWaitTime);

		// Use two string to record the send out of request.
		ArrayList<String> successEvacuateList = new ArrayList<String>();
		ArrayList<String> failedEvacuateList = new ArrayList<String>();

		for (Future<String> fs : results) {
			if (!fs.isDone()) {
				LOG.DEBUG(this, "spent a long time to evacuate vm");
			} else {
				String result = fs.get();
				String uuid = result.split(":")[0];
				String checkResult = result.split(":")[1];

				// Deal with error message when find exception to evacuate.
				if (checkResult.compareToIgnoreCase("error") == 0) {
					warning("failed to evacuate " + uuid);
					continue;
				}

				boolean bResult = Boolean.parseBoolean(result.split(":")[1]);
				LOG.DEBUG(this, "Send request to evacuate " + uuid + " " + bResult);
				if (bResult) {
					successEvacuateList.add(uuid);
				} else {
					failedEvacuateList.add(uuid);
				}
			}
		}

		// stop waiting.
		executor.shutdown();

		// Store the results for next stage to check.
		jsonResult.put(JobConstants.TARGETS, targets);
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_SUCCESS, StringUtils.join(successEvacuateList, ","));
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_SUCCESS_NUMBER, successEvacuateList.size());
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_FAILURE, StringUtils.join(failedEvacuateList, ","));
		jsonResult.put(JobConstants.EVACUATE_VMS_REQUEST_FAILURE_NUMBER, failedEvacuateList.size());
		jsonResult.put(JobConstants.EVACUATE_OLD_PHYSICAL_HOSTNAME, m_shortHostname);
		ctx.setResult(jsonResult);

		// set job status.
		done("VM evacuated " + successEvacuateList.size() + "/" + allEvacuateVMs.size() + " success!");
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
			warning("process(): error = " + e.getMessage());
			// return true here, because we did not want to disturb
			// other Stage's task in their job.
			return true;
		} finally {
			rt.stop();
		}
	}
}
