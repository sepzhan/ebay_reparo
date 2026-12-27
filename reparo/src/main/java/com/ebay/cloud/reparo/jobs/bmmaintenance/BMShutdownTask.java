package com.ebay.cloud.reparo.jobs.bmmaintenance;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessPowerOffRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class BMShutdownTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.BMShutdownTask", "BM_SHUTDOWN");
	private static final int LOCAL_IPMI_POWER_OP_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OP_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("BMShutdownTask", Entity.SALT_SERVICE, "Call Salt to shutdown BM.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JSONObject jsonResult = ctx.getJsonResult();
		final JSONObject jsonInput = ctx.getJsonInput();
		String assetid = jsonInput.getString(JobConstants.TARGETS);
		String rackid = jsonInput.getString(JobConstants.RACKID);
		String maintId = jsonInput.getString(JobConstants.MAINTENANCE_ID);
		String type = jsonInput.getString(JobConstants.TYPE);
		String rr = jsonInput.getString(JobConstants.RESERVED_RESOURCE);

		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_BM_SHUTDOWN);
			ctx.setResult(jsonResult);

			if (StringUtils.isBlank(assetid)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no target(s) available for asset");
				return false;
			}

			jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
			String owner = null;
			if (jsonResult.containsKey(JobConstants.OVERWRITE_OWNER)) {
				owner = jsonResult.getString(JobConstants.OVERWRITE_OWNER);
			}

			if (StringUtils.equalsIgnoreCase(type, "C3Hypervisor")) {
				String target = jsonInput.getString(JobConstants.NODE_SERVER);
				SaltManager salt = SaltManager.getInstance();
				if (NetworkUtil.ping(target, 1)) {
					PaasResponse r = null;
					boolean succeed = false;
					int counter = 0;
					boolean failed = false;
					do {
						if (counter > 0) {
							Thread.sleep(SaltManager.RETRY_SEC * 1000);
						}
						counter++;
						String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.maf.bm.shutdown"));
						if (sjid != null) {
							Thread.sleep(PaasContext.getIntProperty("salt.shutdown.delay", 5) * 1000);
							r = new PaasResponse("bmShutdown", target, null, null, null);
							succeed = salt.checkHostRebootStatus(r, target, sjid);
							if (r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
								failed = true;
							} else {
								break;
							}
						} else {
							failed = true;
						}
						if (failed) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Shutdown attempt: " + counter + ". No response received from salt job: " + sjid);
						}
					} while (counter < SaltManager.BM_SHUTDOWN_RETRIES && failed);

					if (!succeed) {
						String failureMsg = "Failure executing BM shutdown through salt api for host: " + target + " : "
								+ ((r != null) ? r.getStatus().getMessage() : null);
						jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
						ctx.setResult(jsonResult);
						LOG.ERROR(this, failureMsg);
						ctx.changeJobData(JobStatusEnum.EXECUTING, failureMsg);
						return powerOff(assetid, rackid, type, ctx);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted BM shutdown through salt api.");
						boolean isAlive = true;
						int timeAlive = 0;
						int maxAlive = 60;
						// wait 1min for HV to go down
						while (isAlive && (timeAlive < maxAlive)) {
							Thread.sleep(15000);
							isAlive = NetworkUtil.ping(target, 1);
							LOG.INFO(this, "Waiting for server to go down, isAlive: " + isAlive);
							timeAlive += 15;
						}
						if (!isAlive) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the server is down.");
							return true;
						} else if (isAlive && (timeAlive >= maxAlive)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Server did not go down in the process of shutdown.");
							return powerOff(assetid, rackid, type, ctx);
						}
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is down.");
					return true;
				}

			} else if (StringUtils.equalsIgnoreCase(type, "Baremetal") && !StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess)) {
				String target = jsonInput.getString(JobConstants.NODE_SERVER);
				SaltManager salt = SaltManager.getInstance();
				if (NetworkUtil.ping(target, 1)) {
					// submit salt shutdown only if salt is online
					PaasResponse p = new PaasResponse("saltStatus", target, null, null, null);
					HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, target);
					if (!StringUtils.equalsIgnoreCase("online", smap.get(target))) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is offline, proceeding with SPC power off.");
						return powerOff(assetid, rackid, type, ctx);
					} else {
						String sjid = salt.getJobId(target, PaasContext.getProperty("salt.cmd.maf.bm.noscriptcopy.shutdown", "/sbin/shutdown -h now"));
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted BM shutdown through salt api.");
						
						Thread.sleep(PaasContext.getIntProperty("salt.shutdown.delay", 5) * 1000);
						boolean isAlive = true;
						int timeAlive = 0;
						int maxAlive = 60;
						// wait 1min for server to go down
						while (isAlive && (timeAlive < maxAlive)) {
							Thread.sleep(15000);
							isAlive = NetworkUtil.ping(target, 1);
							LOG.INFO(this, "Waiting for server to go down, isAlive: " + isAlive);
							timeAlive += 15;
						}
						if (!isAlive) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the server is down.");
							return true;
						} else if (isAlive && (timeAlive >= maxAlive)) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Server did not go down in the process of shutdown.");
							return powerOff(assetid, rackid, type, ctx);
						}
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is down.");
					return true;
				}
				
			} else if (StringUtils.equalsIgnoreCase(type, "TessNode") || 
					(StringUtils.equalsIgnoreCase(type, "Baremetal") && StringUtils.equalsIgnoreCase(owner, StateConstants.MANAGEDBY_Tess))) {
				String target = jsonInput.getString(JobConstants.NODE_SERVER);
				if (NetworkUtil.ping(target, 1)) {
					// -----Call TESS graceful shutdown api, if it fails try powerOff like below
					boolean call = submitTessPowerOff(assetid, ctx);
					if (call) {
						Thread.sleep(300000); //wait for 5m
						//ping check in a while loop for 10m
						boolean pingable = true;
						int timeAlive = 0;
						int maxAlive = 600;
						while (pingable && (timeAlive < maxAlive)) {
							Thread.sleep(60000);
							pingable = NetworkUtil.ping(target, 1);
							LOG.INFO(this, "Waiting for server to go down, isAlive: " + pingable);
							timeAlive += 60;
						}
						if (pingable) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Server did not go down after calling Tess power off API.");
							return powerOff(assetid, rackid, type, ctx);
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified the server is down.");
							return true;
						}
					} else {
						return powerOff(assetid, rackid, type, ctx);
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Server is down.");
					return true;
				}
				
			} else if (StringUtils.equalsIgnoreCase(type, "Warmcache")) {
				if (StringUtils.equals(maintId, "7") || StringUtils.equals(maintId, "8")) {
					String initialPowerState = jsonResult.getString(JobConstants.INITIAL_POWER_STATUS);
					if (StringUtils.equalsIgnoreCase(initialPowerState, "off")) {
						return true;
					}
				}
				return powerOff(assetid, rackid, type, ctx);
			}

		} catch (Exception xe) {
			String exMsg = "Exception while performing shutdown";
			LOG.ERROR(this, xe, exMsg);
			jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, exMsg);
			return false;
		} finally {
			rt.stop();
		}
		return false;
	}

	private boolean powerOff(String assetid, String rackid, String type, JobContext ctx) throws Exception {
		EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
		Entity asset = result.getSingle();
		BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
				asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
		if (!StringUtils.equalsIgnoreCase(type, "Warmcache")) {
			// for all provisioned hosts: poweroff-soft first, sleep, then poweroff-hard as usual
			PowerOperationResult softPowerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
					bmc, BMCOperation.BMCREBOOT, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted soft-poweroff.");
			LOG.INFO(this, "Soft-Poweroff " + assetid + " - " + softPowerOffResult.isSuccess());
			Thread.sleep(60000);
		}
		PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
				bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_OP_TIMEOUT, LOCAL_IPMI_POWER_OP_RETRY);
		if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
			if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
					&& powerOffResult.isPowerCommandAccepted()) {
				LOG.INFO(this, "Starting to power off " + assetid + " using BMC SPC api");
			}
			LOG.INFO(this, "Powered off " + assetid + " successfully");
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the asset successfully.");
			// write to CMS
			StateUpdate.setPowerStatus(assetid, StateServerUtil.POWERSTATUS.off.toString(),
					ctx.getJobStateData().getOwner(), "Powered off the asset to perform BM maintenance");
			return true;
		}
		LOG.INFO(this, "Power off failed for " + assetid);
		ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power off the asset.");
		return false;
	}
	
	private boolean submitTessPowerOff(String assetid, JobContext ctx) throws Exception {
		try {
			TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
			PerformResponse resp = req.perform();
			JSONObject res = resp.getResult();
			JSONObject annotations = res.getJSONObject("response").getJSONObject("annotations");
			String count = null;
			String cstatus = null;
			boolean status = false;
			if (annotations.containsKey("compute.tess.io/shutdown-count")) {
				count = annotations.getString("compute.tess.io/shutdown-count");
			}
			if (annotations.containsKey("compute.tess.io/shutdown-count-status")) {
				cstatus = annotations.getString("compute.tess.io/shutdown-count-status");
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
						return false;
					}
				} else {
					count = "1";
					status = true;
				}
			}
			TessPowerOffRequest poweroffRequest = new TessPowerOffRequest(assetid, count, status);
			PerformResponse presp = poweroffRequest.perform(3, 10);
			if (presp.getStatus()) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted Tess power off API, it can take upto 15m for the server to go down.");
				return true;
			} else {
				LOG.ERROR(this, "Tess power off API failed for " + assetid + ", response: " + resp.getResult());
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to submit Tess power off API");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e,  "Exception while calling Tess poweroff api for: " + assetid);
		}
		return false;
	}

}
