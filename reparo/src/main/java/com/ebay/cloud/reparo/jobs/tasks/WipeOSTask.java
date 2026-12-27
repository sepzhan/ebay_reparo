package com.ebay.cloud.reparo.jobs.tasks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.CMSCleanup;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.cmscleanup.UserDays;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.dns.PtrRecord;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MiniosCheckTask;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.lbms.LbmsRest;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import org.apache.commons.lang.StringUtils;

public class WipeOSTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.WipeOS",
			"Wipe the disk.");

	public static Entity describe() {
		return DescribeUtils.describeStage("WipeOSTask", Entity.IPMI_SERVICE,
				"Boot into minios and wipe the disk through salt command.");
	}

	public boolean execute(JobContext ctx) throws Exception {

		RollingTimer rt = Task.copy();
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();
		boolean res = false;
		try {
			rt.start();
			String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
			String assetid = jsonInput.getString(JobConstants.ASSET);
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_WIPE_OS);
			ctx.setResult(jsonResult);
			
			String osWiped = jsonResult.getString("oswiped");
			if (StringUtils.equalsIgnoreCase(osWiped, "true")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Wiped OS already.");
				return true;
			}else if (jsonResult.containsKey(JobConstants.CR_NOTES) && StringUtils.containsIgnoreCase(jsonResult.getString(JobConstants.CR_NOTES),"Port shut down succeeded")) {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "ETH port shut down already. Skip Wipe OS.");
				return true;
			} else {
				String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
				EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
				Entity asset = result.getSingle();
				BMC bmc = new BMC(rack, assetid, asset.get(StateConstants.MANUFACTURER),
						asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
						asset.get(StateConstants.BMC_IPADDRESS), null);
				
				String lomIP = bmc.getOSPIP();
				if (StringUtils.isBlank(lomIP)) {
					EntityResult lresult = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					if (lresult != null && lresult.getResult() != null) {
						Entity lom = lresult.getSingle();
						if (lom != null) {
							lomIP = lom.getName();
							bmc.setLomIp(lomIP);
						}
					}
				}
				boolean inMinios = false;
				//if (bmc.inMinios(true, bmc.getETHMACIP())) {
				if(bmc.inMinios()) {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified that the asset is in minios.");
					inMinios = true;
				} else {
					//set to pxe
					String pxe = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.PXEBOOT);
					if (StringUtils.equalsIgnoreCase(pxe, "false")) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to set to PXE.");
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Set to PXE");
					}

					PowerOperationResult powerOnResult = BMCPowerOperationService.getInstance().performPowerOperation(
							bmc, BMCOperation.BMCPOWERON, 15, 2);
					if (powerOnResult.isSuccess() && powerOnResult.isPowerStateVerified()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Powered on the asset successfully, will wait for few minutes and verify if it is in minios.");
						if (MiniosCheckTask.assetInMinios(bmc, ctx)) {
							inMinios = true;
						}
					} else {
						LOG.INFO(this, "Power on failed");
					}
				}
				
				if (inMinios) {
					Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(assetid);
					Entity lom = StateServer.getInstance().getLomFromNodeServer(ip);
					String lomip = null;
					String serial0 = null;
	            	if(lom!=null) {
		    			lomip = lom.get("resourceId");
		    			serial0 = lom.get("serial");
	            	}
	            	String ethip = bmc.getETHMACIP();
	            	
	            	String cmd = "scrub.sh";
					String args = "-o full-format -s "+serial0;
					String resp = null;
					int retry = 0;
					while (retry < 2) {
						if (saltIsOnline) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is online");
							resp = SaltManager.getInstance().runLocalShortJob(assetid, cmd, args, 30);
							LOG.INFO(this, "Wipeos salt resp: "+resp);
							if(StringUtils.containsIgnoreCase(resp, "No bootable disks found") || 
									StringUtils.containsIgnoreCase(resp, "Starting scrub/reconfig operation") || 
									StringUtils.containsIgnoreCase(resp, "finished at")) {
								res = true;
								break;
							}
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Salt is offline");
							if (StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(ethip)) {
								MiniOSIPMITool miniostool = new MiniOSIPMITool(lomip, ethip);
								resp = miniostool.sshMiniosExec(cmd, args, 10, false);
								LOG.INFO(this, "Wipeos resp: "+resp);
								if(StringUtils.containsIgnoreCase(resp, "No bootable disks found") || 
										StringUtils.containsIgnoreCase(resp, "Starting scrub/reconfig operation") || 
										StringUtils.containsIgnoreCase(resp, "finished at")) {
									res = true;
									break;
								}
							}
						}
						retry++;
						Thread.sleep(3000);
					}
					if(!res) {
						
						ctx.changeJobData(JobStatusEnum.EXECUTING, "OS wipe execution failed: " + resp+". Continue with port shut down on mac "+bmc.getETHMAC());
						String crId = "CHG-12345";
						if(jsonResult.containsKey(JobConstants.CR_TICKET)) {
							crId = jsonResult.getString(JobConstants.CR_TICKET);
						}
						String r = NetworkUtil.performPortOperation(bmc.getETHMAC(), "setdown", crId);
						if(StringUtils.equalsIgnoreCase(r, "success")){
							try {
								DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+bmc.getETHMAC()+"',1)");
							} catch (Exception e) {
								LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
							}
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded");
							if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
								String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Port shut down succeeded. ";
								jsonResult.put(JobConstants.CR_NOTES, notes);
								ctx.setResult(jsonResult);
							}
							LOG.INFO(this, "Port shut down success: "+bmc.getETHMAC());
							return true;
						}else {	
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down failed");
							if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
								String notes = jsonResult.getString(JobConstants.CR_NOTES) + "OS wipe failed and port shut down failed.";
								jsonResult.put(JobConstants.CR_NOTES, notes);
								ctx.setResult(jsonResult);
							}
							//create ticket and pause
							String ticket = openBreakfixTicket(assetid, rack, asset, ctx, 
									"Reparo failed to wipe the OS or shutdown port.", "Please wipe the MBR and power off, so the asset can be DECOMMED.");
							if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
								StateUpdate.setHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "Created a breakfix ticket and updated by Cleanup tool.");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Created " + ticket + ". Flipped asset to maintenance status");
								jsonResult.put("ticket_open", "true");
								jsonResult.put(JobConstants.REASON, "OS wipe failed and shutdown port failed. Opened breakfix.");
				    			ctx.setResult(jsonResult);
							} else {
								jsonResult.put(JobConstants.REASON, "OS wipe failed and shutdown port failed. ticket creation failed");
				    			ctx.setResult(jsonResult);
							}
						}
					}else {
						try {
							DBAccess.update("insert into reparo_cmscleanup_os_wipe_log (ip,count) values ('"+ip+"',1)");
						} catch (Exception e) {
							LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_os_wipe_log error, "+e.getMessage());
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "OS wipe succeeded");
						if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
							String notes = jsonResult.getString(JobConstants.CR_NOTES) + "OS wipe succeeded. ";
							jsonResult.put(JobConstants.CR_NOTES, notes);
							ctx.setResult(jsonResult);
						}
					}				
					return res;
				} else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to verify that the asset is in minios. Continue with port shut down on mac "+bmc.getETHMAC());
					String crId = "CHG-12345";
					if(jsonResult.containsKey(JobConstants.CR_TICKET)) {
						crId = jsonResult.getString(JobConstants.CR_TICKET);
					}
					String r = NetworkUtil.performPortOperation(bmc.getETHMAC(), "setdown", crId);
					if(StringUtils.equalsIgnoreCase(r, "success")){
						try {
							DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+bmc.getETHMAC()+"',1)");
						} catch (Exception e) {
							LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
						}
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded");
						if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
							String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Port shut down succeeded. ";
							jsonResult.put(JobConstants.CR_NOTES, notes);
							ctx.setResult(jsonResult);
						}
						LOG.INFO(this, "Port shut down success: "+bmc.getETHMAC());
						return true;
					}else {					
						Entity eres = bmc.inMiniosNew();
						String pingStatus = eres.get("pingStatus");
						String noSaltIssue = eres.get("noSaltIssue");
						if (StringUtils.equalsIgnoreCase(pingStatus, "up")) {
							//DCTS asked not to create ticket in this case (in power management shark)
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to shut down port");
							ctx.changeJobData(JobStatusEnum.EXECUTING, "DCTS asked not to create ticket as lom is pingable.");
							jsonResult.put(JobConstants.REASON, "OS wipe failed - minios verification failed and port shut down failed");
			    			ctx.setResult(jsonResult);
						} else {
							String ticket = openBreakfixTicket(assetid, rack, asset, ctx, 
									"Reparo failed to verify that the asset is in minios and port shutdown failed", 
									"Please wipe the MBR and power off, so the asset can be DECOMMED.");
							if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
								StateUpdate.setHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Maintenance.toString(), ctx.getJobStateData().getOwner(), "Created a breakfix ticket and updated by Cleanup tool.");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to shut down port. Created " + ticket + ". Flipped asset to maintenance status");
								jsonResult.put(JobConstants.REASON, "OS wipe failed - minios verification failed, port shutdown failed. Opened breakfix.");
				    			ctx.setResult(jsonResult);
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to shut down port. Failed to create a ticket.");
								jsonResult.put(JobConstants.REASON, "OS wipe failed - minios verification failed, port shutdown failed. Ticket creation failed");
				    			ctx.setResult(jsonResult);
							}
						}
						if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
							String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Failed to verify that the asset is in minios, cannot proceed with OS wipe and port shutdown failed.";
							jsonResult.put(JobConstants.CR_NOTES, notes);
							ctx.setResult(jsonResult);
						}
						return false;
					}
				}
			}
			
		} catch (Exception ex) {
			String status = "Exception occurred while wiping the disk: " + ex.getMessage();
			LOG.ERROR(this, ex, "Exception occurred while wiping the disk: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, "OS wipe exception");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			if (jsonResult.containsKey(JobConstants.CR_NOTES)) {
				String notes = jsonResult.getString(JobConstants.CR_NOTES) + "Exception occurred while wiping the disk. ";
				jsonResult.put(JobConstants.CR_NOTES, notes);
				ctx.setResult(jsonResult);
			}
			return false;
		} finally {
			rt.stop();
		}
	}
	
	public String openBreakfixTicket(String assetid, String rackid, Entity asset, JobContext ctx, String reason, String solution) throws Exception {		
		String datacenter = StateServerUtil.extractDatacenter(rackid);
		if (StringUtils.isBlank(datacenter)) {
			datacenter = "PHX";
		}
		String ticket = null;
		StringBuilder desc = new StringBuilder();
		desc.append("DECOM/Cleanup workflow failed on asset: " + assetid + ", as " + reason).append("<br/>");
		desc.append("Job id: " + PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + ctx.getJobId().toString()).append("<br/><br/>");
		desc.append("Asset: " + assetid).append("<br/>");
		desc.append("Rack: " + rackid).append("<br/>");
		desc.append("Serial: " + asset.get(StateConstants.SERIAL)).append("<br/>");
		desc.append("assetTag: " + asset.get(StateConstants.TAG)).append("<br/>");
		desc.append("parentTag: " + asset.get(StateConstants.PARENTTAG)).append("<br/><br/>");
		desc.append(solution);
		String description = desc.toString();
		ticket = TraceAndSnowService.getService().createSASRV(rackid, assetid,
				asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
				asset.get(StateConstants.CLASS_OF_SERVICE),
				asset.get(StateConstants.RESERVED_RESOURCE),
				reason + " Wipe the MBR and power off.", description,
				BuildTickets.TYPE_BREAKFIX, "Provision", "Other", "MINIOS",
				ctx.getJobStateData().getOwner(), null, null, TicketPriority.STANDARD);
		return ticket;
	}
}
