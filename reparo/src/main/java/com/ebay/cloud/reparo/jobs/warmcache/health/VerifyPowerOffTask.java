package com.ebay.cloud.reparo.jobs.warmcache.health;

import net.sf.json.JSONObject;

import java.util.Iterator;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class VerifyPowerOffTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.verifypoweroff", "POWEROFF_ASSET");

	public static Entity describe() {
		return DescribeUtils.describeStage("VerifyPowerOffTask", Entity.IPMI_SERVICE,
				"Call SPC API to perform BMC poweroff on the asset.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		PowerManagementDao pmdao = new PowerManagementDao();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.RACKID);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered on");
				return false;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWEROFF);
			ctx.setResult(jsonResult);
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);

				PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
						bmc, BMCOperation.BMCPOWEROFF, 15, 2);
				if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
					if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
							&& powerOffResult.isPowerCommandAccepted()) {
						LOG.INFO(this, "Starting to power off " + target + " using BMC SPC api");
					}
					LOG.INFO(this, "Powered off " + target + " successfully");
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the asset successfully.");
					pmdao.updateAssetStatus(target, "off", null);
					//write to CMS
					StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.off.toString(), ctx.getJobStateData().getOwner(), "Done with hardware validation, powered off the asset");
					return true;
				}
				{
					if (pmdao.assetHasSitesResolved(target)) {
						String notes = pmdao.getNotes(target);
						String oldNotes = StringUtils.isBlank(notes) ? "" : notes + ". ";
						pmdao.updateAssetNotes(target, oldNotes + "Failed to power off the asset even after recent sites closure, needs human check");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power off the asset even after recent sites closure, needs human check");
					} else {
						String ticket = null;
						String reseatId = null;
						String reseatNumber = null;
						String t = "Please reseat " + target + " | " + rackid;
						EntityResult openReseat = TraceAndSnowService.getService().findOpenTicketByTitle("FIND_SITES", t);
						if (openReseat != null && openReseat.getResult() != null && openReseat.getResult().size() > 0) {
							reseatId = openReseat.getResult().get(0).get(StateConstants.TICKET_ID);
							reseatNumber = openReseat.getResult().get(0).get("sctask_id");
						}
						if (reseatId == null) {
							ticket = openSitesTicket(target, rackid, asset);
						} else {
							ticket = (reseatNumber == null ? reseatId : reseatNumber);
							LOG.INFO(this, "Found an open sites ticket " + ticket + " for " + target
									+ ", skipping duplicate ticket creation");
						}
						pmdao.updateAssetStatus(target, "on", ticket);
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power off the asset, created SITES ticket: " + ticket);
					}
					jsonResult.put(JobConstants.REASON, "Failed to power off the asset");
					ctx.setResult(jsonResult);
				}
			}
			return false;

		} finally {
			rt.stop();
		}
	}
	
	public String openSitesTicket(String assetid, String rackid, Entity asset) throws Exception {		
		String datacenter = StateServerUtil.extractDatacenter(rackid);
		if (StringUtils.isBlank(datacenter)) {
			datacenter = "PHX";
		}
		StringBuilder desc = new StringBuilder();
		desc.append("Please reseat the server blade with following details. It is in warm cache. LOM is not reachable, reseating will help to power on/off the asset when needed.").append("<br/><br/>");
		desc.append("Asset: " + assetid).append("<br/>");
		desc.append("Rack: " + rackid).append("<br/>");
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
		
		String ticketid = TraceAndSnowService.getService().createSiteServicesRequest("Please reseat " + assetid + " | " + rackid, desc.toString(), datacenter, assetid);
		return ticketid;
	}
}
