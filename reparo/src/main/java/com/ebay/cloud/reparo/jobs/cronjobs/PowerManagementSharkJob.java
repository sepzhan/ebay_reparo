package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.commons.collections.ListUtils;
import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.auth.EbayLdap;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;

import java.util.Collections;

/**
 * PowerManagementShark: Automatically power off the assets in warm-cache and record in DB
 * 
 */
public class PowerManagementSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "PowerManagementSharkJob";
	private static final int LOCAL_IPMI_TIMEOUT = 15;
	private static final int LOCAL_IPMI_RETRY = 2;
	PowerManagementDao pmdao =  new PowerManagementDao();
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.PowerManagementShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		PaasResponse r = new EntityResponse(JobsCronManager.JOB_POWERMANAGEMENTSHARK, JobsCronManager.JOB_POWERMANAGEMENTSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		LOG.INFO(this, "PowerManagementSharkJob started.");
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_POWERMANAGEMENTSHARK)){
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_POWERMANAGEMENTSHARK)) {
				LOG.WARN(this, "Power Management Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
				return;
			}
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		
		if (ctx != null) {
			LOG.ERROR(this, "PowerManagementSharkJob is disabled");
			return;
		}

		try {
			MafDao.recordSharkTiming(OWNER);
			if (!PaasContext.isSiteOutage()) {
				reconcilePowerState();
			} else {
				LOG.INFO(PowerManagementSharkJob.class, "Site outage in effect, PowerManagementSharkJob will not reconcile WarmCache and ColdCache assets in this run.");
			}
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "PowerManagementSharkJob failed with the exception: " + ex.getMessage());
		}
		LOG.INFO(this, "PowerManagementSharkJob completed.");
	}

	private void reconcilePowerState() throws Exception {
		StateServer stateServer = StateServer.getInstance();
		EntityResult wcResult = stateServer.getWarmCacheAssets();

		if (wcResult != null) {
			// process WarmCache assets
			List<Entity> assets = wcResult.getResult();
			Collections.shuffle(assets);

			LOG.INFO(assets, "WarmCache assets: " + assets.size());

			for (Entity asset : assets) {
				String assetId = asset.get("resourceId");
				String rackId = Validator.getRack(asset.get("locationcode"));
				String rr = asset.get(StateConstants.RESERVED_RESOURCE);
				String disposition = asset.get(StateConstants.DISPOSITION);
				String substate = asset.get(StateConstants.SUBSTATE);

				if (StringUtils.equalsIgnoreCase(disposition, "DISPOSED") ||
					StringUtils.equalsIgnoreCase(disposition, "TO BE DISPOSED") ||
					StringUtils.equalsIgnoreCase(disposition, "PENDING DECOMMISSION") ||
					StringUtils.equalsIgnoreCase(disposition, "TO BE WRITTEN OFF") ||
					StringUtils.equalsIgnoreCase(substate, "Disposed")) {
					if (disposition == null || disposition.isEmpty()) {
						disposition = substate;
					}
					LOG.INFO(this, "Asset " + rackId + "/" + assetId + " is " + disposition + ", skipping power management");
					continue;
				}

				if (rr != null && StringUtils.containsIgnoreCase(rr, "ISO")) {
					LOG.INFO(this, "get capacity state from SDDZ CMS for ISO asset: " + rackId + "/" + assetId);
					try {
						StringBuilder queryStr = new StringBuilder();
						queryStr.append("Asset[@resourceId=\"");
						queryStr.append(assetId);
						queryStr.append("\"]");
						List<Entity> entities = stateServer.getCMSManager().getSDDZClient().search(queryStr.toString(), "resourceId");
						if(entities == null || entities.size() == 0) {
							LOG.ERROR(this, "ISO asset: " + rackId + "/" + assetId + " not found in SDDZ CMS");
							continue;
						}

						Entity isoAsset = entities.get(0);
						String capacityState = isoAsset.get(StateConstants.CAPACITY_STATE);
						if (StringUtils.equalsIgnoreCase(capacityState, "ColdCache")) {
							LOG.INFO(this, "ISO Asset " + rackId + "/" + assetId + " is in ColdCache in SDDZ CMS.. updating in ServiceNow");
							// update in SNOW
							String updateReason = "requester: Reparo via " + OWNER + "; reason: Sync ISO capacity state ColdCache from SDDZ CMS";
							SnowClient.getService().updateWCState(assetId, "ColdCache", null, updateReason);
							// reconcile power state
							reconcilePowerStateForColdCacheAsset(rackId, assetId, asset);
							continue;
						}
					} catch (Exception e) {
                        LOG.ERROR(this, "failed querying SDDZ CMS for ISO asset: " + rackId + "/" + assetId + ", " + e.getMessage());
						continue;
                    }
				}

				// reconcile power state
				reconcilePowerStateForWarmCacheAsset(rackId, assetId, asset);
			}
		}

		EntityResult ccResult = stateServer.getColdCacheAssets();
		if (ccResult != null) {
			// process ColdCache assets
			List<Entity> assets = ccResult.getResult();
			Collections.shuffle(assets);

			LOG.INFO(assets, "ColdCache assets: " + assets.size());

			for (Entity asset : assets) {
				String assetId = asset.get("resourceId");
				String rackId = Validator.getRack(asset.get("locationcode"));
				String rr = asset.get(StateConstants.RESERVED_RESOURCE);
				String disposition = asset.get(StateConstants.DISPOSITION);
				String substate = asset.get(StateConstants.SUBSTATE);

				if (StringUtils.equalsIgnoreCase(disposition, "DISPOSED") ||
					StringUtils.equalsIgnoreCase(disposition, "TO BE DISPOSED") ||
					StringUtils.equalsIgnoreCase(disposition, "PENDING DECOMMISSION") ||
					StringUtils.equalsIgnoreCase(disposition, "TO BE WRITTEN OFF") ||
					StringUtils.equalsIgnoreCase(substate, "Disposed")) {
					if (disposition == null || disposition.isEmpty()) {
						disposition = substate;
					}
					LOG.INFO(this, "Asset " + rackId + "/" + assetId + " is " + disposition + ", skipping power management");
					continue;
				}

				if (rr != null && StringUtils.containsIgnoreCase(rr, "ISO")) {
					LOG.INFO(this, "get capacity state from SDDZ CMS for ISO asset: " + rackId + "/" + assetId);
					try {
						Entity isoAsset = stateServer.getCMSManager().getSDDZClient().get("Asset", assetId);
						String capacityState = isoAsset.get(StateConstants.CAPACITY_STATE);
						if (StringUtils.equalsIgnoreCase(capacityState, "WarmCache")) {
							LOG.INFO(this, "ISO Asset " + rackId + "/" + assetId + " is in WarmCache in SDDZ CMS.. updating in ServiceNow");
							// update in SNOW
							String updateReason = "requester: Reparo via " + OWNER + "; reason: Sync ISO capacity state WarmCache from SDDZ CMS";
							SnowClient.getService().updateWCState(assetId, "WarmCache", null, updateReason);
							// reconcile power state
							reconcilePowerStateForWarmCacheAsset(rackId, assetId, asset);
							continue;
						}
					} catch (Exception e) {
                        LOG.ERROR(this, "failed querying SDDZ CMS for ISO asset: " + rackId + "/" + assetId + ", " + e.getMessage());
						continue;
                    }
				}

				// reconcile power state
				reconcilePowerStateForColdCacheAsset(rackId, assetId, asset);
			}
		}
	}

	private void reconcilePowerStateForWarmCacheAsset(String rackId, String assetId, Entity asset) throws Exception {
		BMC bmc = new BMC(rackId, assetId, asset.get(StateConstants.MANUFACTURER),
				asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
				asset.get(StateConstants.BMC_IPADDRESS), null);
		String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);

		if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
			LOG.INFO(this, "Need to open reseat ticket for WarmCache asset " + rackId + "/" + assetId + " as BMC test failed");
			openReseatTicket(assetId, rackId, asset);
		} else {
			if(isPoweredOff(bmc)) {
				LOG.INFO(this, "Need to power on WarmCache asset " + rackId + "/" + assetId + " as it is powered off");
				if(powerOn(bmc, assetId)) {
					LOG.INFO(this, "Need to update WarmCache asset " + rackId + "/" + assetId + " in CMS & ServiceNow as it is now powered on");
					// update in CMS
					StateUpdate.setPowerStatus(assetId, StateServerUtil.POWERSTATUS.on.toString(), OWNER, "Powered on the asset in warm-cache");
				} else {
					LOG.INFO(this, "Need to open reseat ticket for WarmCache asset " + rackId + "/" + assetId + " as power on failed");
					openReseatTicket(assetId, rackId, asset);
				}
			}
		}
	}

	private void reconcilePowerStateForColdCacheAsset(String rackId, String assetId, Entity asset) throws Exception {
		BMC bmc = new BMC(rackId, assetId, asset.get(StateConstants.MANUFACTURER),
				asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
				asset.get(StateConstants.BMC_IPADDRESS), null);
		String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);

		if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
			LOG.INFO(this, "Need to open reseat ticket for ColdCache asset " + rackId + "/" + assetId + " as BMC test failed");
			openReseatTicket(assetId, rackId, asset);
		} else {
			if(isPoweredOn(bmc)) {
				LOG.INFO(this, "Need to power off ColdCache asset " + rackId + "/" + assetId + " as it is powered on");
				if(powerOff(bmc, assetId)) {
					LOG.INFO(this, "Need to update ColdCache asset " + rackId + "/" + assetId + " in CMS & ServiceNow as it is now powered off");
					// update in CMS
					StateUpdate.setPowerStatus(assetId, StateServerUtil.POWERSTATUS.off.toString(), OWNER, "Powered off the asset in cold-cache");
				} else {
					LOG.INFO(this, "Need to open reseat ticket for ColdCache asset " + rackId + "/" + assetId + " as power off failed");
					openReseatTicket(assetId, rackId, asset);
				}
			}
		}
	}

	private boolean isPoweredOn(BMC bmc) throws Exception {
		PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
				bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_TIMEOUT, LOCAL_IPMI_RETRY);
		String powerStatus = statusResult.getPowerStatus();
		return StringUtils.equalsIgnoreCase(powerStatus, "on");
	}

	private boolean isPoweredOff(BMC bmc) throws Exception {
		PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
				bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_TIMEOUT, LOCAL_IPMI_RETRY);
		String powerStatus = statusResult.getPowerStatus();
		return StringUtils.equalsIgnoreCase(powerStatus, "off");
	}

	private boolean powerOn(BMC bmc, String assetId) throws Exception {
		PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
				bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_TIMEOUT, LOCAL_IPMI_RETRY);
		if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
			LOG.INFO(this, "Powered on " + assetId + " successfully");
			return true;
		}
		LOG.INFO(this, "Power on failed for " + assetId);
		return false;
	}

	private boolean powerOff(BMC bmc, String assetId) throws Exception {
		PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
				bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_TIMEOUT, LOCAL_IPMI_RETRY);
		if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
			LOG.INFO(this, "Powered off " + assetId + " successfully");
			return true;
		}
		LOG.INFO(this, "Power off failed for " + assetId);
		return false;
	}

	private void openReseatTicket(String assetId, String rackId, Entity asset) throws Exception {
		String ticket = null;
		String reseatId = null;
		String reseatNumber = null;
		String t = "Please reseat " + assetId + " | " + rackId;
		EntityResult openReseat = TraceAndSnowService.getService().findOpenTicketByTitle("FIND_SITES", t);
		if (openReseat != null && openReseat.getResult() != null && openReseat.getResult().size() > 0) {
			reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);
			reseatNumber = openReseat.getResult().get(0).get("sctask_id");
		}
		if (reseatId == null) {
			ticket = openSitesTicket(assetId, rackId, asset);
			LOG.INFO(this, "New sites ticket opened: " + ticket + " for " + assetId + " | " + rackId);
		} else {
			ticket = (reseatNumber == null ? reseatId : reseatNumber);
			LOG.INFO(this, "Found an existing sites ticket: " + ticket + " for " + assetId + " | " + rackId
					+ ", skipping duplicate ticket creation");
		}
	}

	private String openSitesTicket(String assetId, String rackId, Entity asset) throws Exception {
		String datacenter = StateServerUtil.extractDatacenter(rackId);
		if (StringUtils.isBlank(datacenter)) {
			datacenter = "PHX";
		}
		StringBuilder desc = new StringBuilder();
		desc.append("Please reseat the server blade with following details. The asset is in warm cache. LOM is not reachable, reseating will help to power off the asset.").append("<br/><br/>");
		desc.append("Asset: " + assetId).append("<br/>");
		desc.append("Rack: " + rackId).append("<br/>");
		desc.append("Serial: " + asset.get(StateConstants.SERIAL)).append("<br/>");
		desc.append("assetTag: " + asset.get(StateConstants.TAG)).append("<br/>");
		desc.append("parentTag: " + asset.get(StateConstants.PARENTTAG)).append("<br/><br/>");
		desc.append("Detailed Steps:").append("<br/>");
		desc.append("1. Note any fault lights or network link issues on the server in the ticket msg log").append("<br/>");
		desc.append("2. If the link is down on the server side, please trace to the switch side and note the switch port link status (dark, amber, etc.) "
				+ "in the ticket and please try reseating the server side cable to re-establish link.").append("<br/>");
		desc.append("3. Pull blade out of parent chassis, wait 30 seconds").append("<br/>");
		desc.append("4. Push blade back into enclosure and press power button on blade to ensure it comes back online").append("<br/>");
		desc.append("5. Check again for any fault or link lights issues and note any discrepancies in the ticket").append("<br/>");
		
		String ticketid = TraceAndSnowService.getService().createSiteServicesRequest("Please reseat " + assetId + " | " + rackId, desc.toString(), datacenter, assetId);
		return ticketid;
	}
}
