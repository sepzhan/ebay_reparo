package com.ebay.cloud.reparo.jobs.tasks;

import net.sf.json.JSONObject;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;

public class PoweroffTechRefreshAssetTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.poweroff", "POWEROFF_SERVER");
	private static final int LOCAL_IPMI_POWER_OFF_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_OFF_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("PoweroffTechRefreshAssetTask", Entity.IPMI_SERVICE,
				"Call local IPMI command first, then BMC SPC integration to perform BMC power off on the asset.");
	}

	public void execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		PowerManagementDao pmdao =  new PowerManagementDao();
		try {
			rt.start();
			final JSONObject jsonResult = ctx.getJsonResult();
			final JSONObject jsonInput = ctx.getJsonInput();

			final String target = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.PARENT);

			if (StringUtils.isBlank(target)) {
				jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
				ctx.setResult(jsonResult);
				ctx.changeJobData(JobStatusEnum.ERROR, "There are no server(s) available to be powered off");
				return;
			}

			EntityResult result = StateServer.getInstance().asset(rackid, target, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();
			try {
				Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
			}catch(Exception ignore) {}
			List<String> excludeRRList = PaasContext.getListProperty("delete.poweroff.exclude.reservedResources");

			
			if ("Seedetail".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)) && 
					!excludeRRList.contains(asset.get(StateConstants.RESERVED_RESOURCE))) {
				jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWEROFF);
				ctx.setResult(jsonResult);

				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
						bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_OFF_TIMEOUT, LOCAL_IPMI_POWER_OFF_RETRY);
				if (powerOffResult.isSuccess()) {
					if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
							&& powerOffResult.isPowerCommandAccepted()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Starting to power off the server using BMC SPC api");
						ctx.setResult(jsonResult);
					}
					if (powerOffResult.isPowerStateVerified()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the server successfully");
						ctx.setResult(jsonResult);
						// write to cms
						StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.off.toString(),
								ctx.getJobStateData().getOwner(), "Power status changed by " + ctx.getJobStateData().getOwner());
						// Record asset powered off in DB
						if (!pmdao.existsInDB(target)) {
							pmdao.addAsset(target, rackid, asset.get(StateConstants.BMC_IPADDRESS), "TechRefresh",
									asset.get(StateConstants.RESERVED_RESOURCE), null, ctx.getJobStateData().getOwner(), "false");
							pmdao.updateAssetStatus(target, "off", null);
						} else {
							pmdao.updateAssetStatus(target, "off", null);
						}
						return;
					}
				}

				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failure powering off the server");
				// open trace SITES tkt
				String datacenter = StateServerUtil.extractDatacenter(rackid);
				if (StringUtils.isBlank(datacenter)) {
					datacenter = "PHX";
				}
				StringBuilder desc = new StringBuilder();
				desc.append("Please reseat and POWER OFF the asset with following details. It is in the Tech Refresh list.").append("\n\n");
				desc.append("Asset: " + target).append("\n");
				desc.append("Rack: " + rackid).append("\n");
				desc.append("Serial: " + asset.get(StateConstants.SERIAL)).append("\n");
				desc.append("assetTag: " + asset.get(StateConstants.TAG)).append("\n");
				desc.append("parentTag: " + asset.get(StateConstants.PARENTTAG)).append("\n\n");
				desc.append("Detailed Steps:").append("\n");
				desc.append("1. If the server is a blade server, slide out the blade (note some models may have screws that need to be loosened/removed) enough to disconnect it from its backplane power for 10 seconds, then replace.\r\n" + 
						"If the server is a rack mount server, carefully disconnect the power cables to the server for 10 seconds before reconnecting.").append("\n");
				desc.append("2. Once hard power cycled, if the system powers back on automatically as indicated by a green colored power light or other similar indicator, power off the server by pressing and holding "
						+ "the power button on the front of the asset and repeating until the power light or other similar indicator indicated a powered off state.").append("\n");

				String ticketid = TraceAndSnowService.getService().createSiteServicesRequest("Please reseat and power off " + target + " | " + rackid, desc.toString(), datacenter, target);
				if (!StringUtils.isBlank(ticketid) && !StringUtils.startsWithIgnoreCase(ticketid, "Failure creating ticket")) {
					if (!pmdao.existsInDB(target)) {
						pmdao.addAsset(target, rackid, asset.get(StateConstants.BMC_IPADDRESS), "TechRefresh", asset.get(StateConstants.RESERVED_RESOURCE), null, ctx.getJobStateData().getOwner(), "false");
						pmdao.updateAssetStatus(target, "on", ticketid);
					} else {
						pmdao.updateAssetStatus(target, "on", ticketid);
					}
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Created SITES Trace ticket: " + ticketid);
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed creating Trace SITES ticket.");
				}
			}
			return;

		} finally {
			rt.stop();
		}
	}
}
