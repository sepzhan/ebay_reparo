package com.ebay.cloud.reparo.jobs.warmcache.health;

import net.sf.json.JSONObject;

import java.util.Iterator;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class VerifyPowerOnTask {
	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.verifypoweron", "POWERON_ASSET");
	private static final int LOCAL_IPMI_POWER_TIMEOUT = 15;
	private static final int LOCAL_IPMI_POWER_RETRY = 2;

	public static Entity describe() {
		return DescribeUtils.describeStage("VerifyPowerOnTask", Entity.IPMI_SERVICE,
				"Call SPC API to perform BMC poweron on the asset and verify if the asset is in minios.");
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

			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWERON);
			ctx.setResult(jsonResult);
			if (PaasContext.getBooleanProperty("bmc.enable", true)) {
				BMC bmc = new BMC(rackid, target, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				
				String bmcTest = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCTEST);
				if (StringUtils.equalsIgnoreCase(bmcTest, "false")) {
					LOG.INFO(this, "BMC test for " + target + " failed");
					if (pmdao.assetHasSitesResolved(target)) {
						pmdao.updateAssetStatus(target, "unknown", null);
						pmdao.updateAssetNotes(target, "lom is not reachable even after recent sites closure, needs human check");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed. Lom is not reachable even after recent sites closure, needs human check");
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
						ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test failed. Lom is not reachable");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Created SITES ticket: " + ticket);
						pmdao.updateAssetStatus(target, "unknown", ticket);
						//RECORD EVERY TICKET IN HISTORIC TICKET TABLE - phase 2
					}
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "BMC test succeeded");
					PowerOperationResult statusResult = BMCPowerOperationService.getInstance().performPowerOperation(
							bmc, BMCOperation.BMCSTATUS, LOCAL_IPMI_POWER_TIMEOUT, LOCAL_IPMI_POWER_RETRY);
					String pstatus = statusResult.getPowerStatus();
					if (StringUtils.equalsIgnoreCase(pstatus, "on")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Power status of the asset is ON");
						pmdao.updateAssetStatus(target, "on", null);
						if (assetInMinios(bmc, ctx)) {
							return true;
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
							PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance()
									.performPowerOperation(bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_TIMEOUT, LOCAL_IPMI_POWER_RETRY);
							if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
								if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
										&& powerOffResult.isPowerCommandAccepted()) {
									LOG.INFO(this, "Starting to power off " + target + " using BMC SPC api");
								}
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the asset.");
								Thread.sleep(10000);
								String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
								if (StringUtils.equalsIgnoreCase(pxe, "false")) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
									jsonResult.put(JobConstants.REASON, FaultReport.FAULT.PXEBOOT.toString());
									ctx.setResult(jsonResult);
									return false;
								} else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
									PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance()
											.performPowerOperation(bmc, BMCOperation.BMCPOWERON, LOCAL_IPMI_POWER_TIMEOUT, LOCAL_IPMI_POWER_RETRY);
									if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
										if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOnResult.getMethod())
												&& powerOnResult.isPowerCommandAccepted()) {
											LOG.INFO(this, "Starting to power on " + target + " using BMC SPC api");
										}
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset successfully to boot into minios.");
										if (assetInMinios(bmc, ctx)) {
											return true;
										} else {
											jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
											ctx.setResult(jsonResult);
											ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios.");
											return false;
										}
									}
								}
							}
						}
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Power status of the asset is OFF");
						boolean on = false;
						
						String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
						if (StringUtils.equalsIgnoreCase(pxe, "false")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");							
							PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance()
									.performPowerOperation(bmc, BMCOperation.BMCPOWERON, 15, 2);
							if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
								if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOnResult.getMethod())
										&& powerOnResult.isPowerCommandAccepted()) {
									LOG.INFO(this, "Starting to power on " + target + " using BMC SPC api");
								}
								LOG.INFO(this, "Powered on " + target + " successfully");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset successfully, will wait for few minutes and verify if it is in minios.");
								on = true;
								pmdao.updateAssetStatus(target, "on", null);
								//write to CMS
								StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.on.toString(), ctx.getJobStateData().getOwner(), "Powered on the asset to perform hardware validation");
							} else {
								LOG.INFO(this, "Power on failed");
							}
							if(!on) {
								if (pmdao.assetHasSitesResolved(target)) {
									pmdao.updateAssetStatus(target, "unknown", null);
									pmdao.updateAssetNotes(target, "Failed to power on the asset even after recent sites closure, needs human check");
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power on the asset even after recent sites closure, needs human check");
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
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power on the asset, created SITES ticket: " + ticket);
									pmdao.updateAssetStatus(target, "unknown", ticket);
								}
							} else {
								if (assetInMinios(bmc, ctx)) {
									return true;
								} else {
									pmdao.updateAssetNotes(target, "Failed to verify that the asset is in minios");
									Entity res = bmc.inMiniosNew();
									String pingStatus = res.get("pingStatus");
									String noSaltIssue = res.get("noSaltIssue");
									if (StringUtils.equalsIgnoreCase(pingStatus, "up")) {
										jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
										ctx.setResult(jsonResult);
										ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Minios IP is pingable but salt status is offline. Retrying.");
										//---------retry pxe-----------
										String pxe2 = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
										if (!StringUtils.equalsIgnoreCase(pxe2, "false")) {
											ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE.");
											PowerOperationResult retryPowerOnResult = BMCPowerOperationService.getInstance()
													.performPowerOperation(bmc, BMCOperation.BMCPOWERON, 15, 2);
											if (retryPowerOnResult.isSuccess() && retryPowerOnResult.isPowerStateVerified()) {
												if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(retryPowerOnResult.getMethod())
														&& retryPowerOnResult.isPowerCommandAccepted()) {
													LOG.INFO(this, "Starting to power on " + target + " using BMC SPC api");
												}
												ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered on the asset successfully, will wait for few minutes and verify if it is in minios.");
												if (assetInMinios(bmc, ctx)) {
													return true;
												} else {
													pmdao.updateAssetNotes(target, "Failed to verify that the asset is in minios");
													Entity res2 = bmc.inMiniosNew();
													String pingStatus2 = res2.get("pingStatus");
													String noSaltIssue2 = res2.get("noSaltIssue");
													if (StringUtils.equalsIgnoreCase(pingStatus2, "up")) {
														jsonResult.put(JobConstants.REASON, FaultReport.FAULT.SALT.toString());
														ctx.setResult(jsonResult);
														ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Minios IP is pingable but salt status is offline.");

														//------poweroff the asset and update DB status so it will be picked up after 2w for chronic checks
														PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance()
																.performPowerOperation(bmc, BMCOperation.BMCPOWEROFF, LOCAL_IPMI_POWER_TIMEOUT, LOCAL_IPMI_POWER_RETRY);
														if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
															if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
																	&& powerOffResult.isPowerCommandAccepted()) {
																LOG.INFO(this, "Starting to power off " + target + " using BMC SPC api");
															}
															ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off the asset successfully.");
															pmdao.updateAssetStatus(target, "off", null);
															//write to CMS
															StateUpdate.setPowerStatus(target, StateServerUtil.POWERSTATUS.off.toString(), ctx.getJobStateData().getOwner(), "Powered off the asset");
														} else {
															ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power off.");
														}
													} else {
														String ticket = openBreakfixTicket(target, rackid, asset, ctx);
														jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
														ctx.setResult(jsonResult);
														if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
															StateUpdate.setHealthstatus(target, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "Created a breakfix ticket and updated by PowerManagementShark.");
															pmdao.updateBreakfix(target, ticket);
															ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios, minios IP is down, created " + ticket + ". Flipped asset to maintenance status");
														} else {
															ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Minios IP is down, failed to create a ticket.");
														}
													}
												}
											}
										}
										//-------------------------------------	
									} else {
										String ticket = openBreakfixTicket(target, rackid, asset, ctx);
										jsonResult.put(JobConstants.REASON, FaultReport.FAULT.MINIOS.toString());
										ctx.setResult(jsonResult);
										if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
											StateUpdate.setHealthstatus(target, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "Created a breakfix ticket and updated by PowerManagementShark.");
											pmdao.updateBreakfix(target, ticket);
											ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios, minios IP is down, created " + ticket + ". Flipped asset to maintenance status");
										} else {
											ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Minios IP is down, failed to create a ticket.");
										}
									}
								}
							}
						}
					}
				}
			}
			return false;

		} catch (Exception e) {
			LOG.ERROR(this, e, "Exception occurred while verifying the asset is powered on: " + e.getMessage());
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Exception occurred while verifying the asset is powered on: " + e.getMessage());
			return false;
		} finally {
			rt.stop();
		}
	}
	
	
	public boolean assetInMinios(BMC bmc, JobContext ctx) throws InterruptedException {
		Thread.sleep(PaasContext.getIntProperty("post.poweron.delay", 120) * 1000);
		long wait = System.currentTimeMillis();
		long maxwait = wait + (PaasContext.getIntProperty("post.poweron.extended.delay", 900) * 1000);
		while (wait <= maxwait) {
			if(bmc.inMinios()) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the asset is in minios.");
				return true;
			} else {
				Thread.sleep(60000);
				wait = System.currentTimeMillis();
			}
		}
		return false;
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
	
	public String openBreakfixTicket(String assetid, String rackid, Entity asset, JobContext ctx) throws Exception {		
		String datacenter = StateServerUtil.extractDatacenter(rackid);
		if (StringUtils.isBlank(datacenter)) {
			datacenter = "PHX";
		}
		String ticket = null;
		StringBuilder desc = new StringBuilder();
		desc.append("WarmCacheAssetHealth job failed on asset: " + assetid + ", as Reparo failed to verify that the asset is in minios.").append("<br/>");
		desc.append("Job id: " + PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + ctx.getJobId().toString()).append("<br/><br/>");
		desc.append("Asset: " + assetid).append("<br/>");
		desc.append("Rack: " + rackid).append("<br/>");
		desc.append("Serial: " + asset.get(StateConstants.SERIAL)).append("<br/>");
		desc.append("assetTag: " + asset.get(StateConstants.TAG)).append("<br/>");
		desc.append("parentTag: " + asset.get(StateConstants.PARENTTAG)).append("<br/><br/>");
		desc.append("Please boot the asset into minios, so hardware diagnostics can be executed. Once fixed, please flip the asset to healthy status.");
		String description = desc.toString();
		ticket = TraceAndSnowService.getService().createSASRV(rackid, assetid,
				asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
				asset.get(StateConstants.CLASS_OF_SERVICE),
				asset.get(StateConstants.RESERVED_RESOURCE),
				"Failed to verify that the warmcache asset is in minios", description,
				BuildTickets.TYPE_BREAKFIX, "Provision", "Other", "MINIOS",
				ctx.getJobStateData().getOwner(), null, null, TicketPriority.STANDARD);
		return ticket;
	}
}
