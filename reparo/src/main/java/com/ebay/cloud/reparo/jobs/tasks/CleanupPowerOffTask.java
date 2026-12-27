package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.CMSCleanup;
import com.ebay.cloud.reparo.api.MAF;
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
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationMethod;
import com.ebay.cloud.reparo.ipmi.BMCPowerOperationService.PowerOperationResult;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.lbms.LbmsRest;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.paas.PaasManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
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

public class CleanupPowerOffTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CleanupPowerOff",
			"Power off the asset.");

	public static Entity describe() {
		return DescribeUtils.describeStage("CleanupPowerOffTask", Entity.CMS_SERVICE,
				"Power off the asset if LOM is reachable. Open a breakfix ticket otherwise.");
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
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_POWEROFF);
			ctx.setResult(jsonResult);
			String pingStatus = jsonResult.getString("ping");
			
			String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
			EntityResult result = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();
			BMC ebmc = new BMC(rack, assetid, asset.get(StateConstants.MANUFACTURER),
					asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
					asset.get(StateConstants.BMC_IPADDRESS), null);
			
			String lomIP = ebmc.getOSPIP();
			if (StringUtils.isBlank(lomIP)) {
				EntityResult lresult = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
				if (lresult != null && lresult.getResult() != null) {
					Entity lom = lresult.getSingle();
					if (lom != null) {
						lomIP = lom.getName();
						ebmc.setLomIp(lomIP);
					}
				}
			}
			if (StringUtils.isNotBlank(lomIP)) {
				if (StringUtils.equalsIgnoreCase(pingStatus, "true")) {
					//asset is pingable
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is pingable");
					if (NetworkUtil.ping(lomIP, 1)) {
						String ipmiresp = ebmc.exeCommonIPMICommand("power status", 5, 1);
						if (StringUtils.isNotBlank(ipmiresp) && ipmiresp.toLowerCase().contains("power is o")) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Verified LOM is healthy");
							//healthy LOM case, poweroff and exit (to wait for 3/7d)
							
							//-----------create CR
							Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
							String cr = null;
							String tid = ent.get("tid");
							if (ent.contains("crId")) {
								cr = ent.get("crId");
							} else {
								cr = tid;
							}
							CMSCleanupDao.updateJobCr(ip, cr);
							jsonResult.put(JobConstants.CR_TID, tid);
							jsonResult.put(JobConstants.CR_TICKET, cr);
							ctx.setResult(jsonResult);
							
							boolean off = powerOff(assetid, rack, ctx);
							if (!off) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power off. Continue with port shut down.");
								String r = NetworkUtil.performPortOperation(ebmc.getETHMAC(), "setdown", cr);
								if(StringUtils.equalsIgnoreCase(r, "success")){
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded. Should wait until downtime threshold is met");
									try {
										DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+ebmc.getETHMAC()+"',1)");
									} catch (Exception e) {
										LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
									}
									jsonResult.put(JobConstants.REASON, "Port shut down, waiting to meet downtime threshold");
									jsonResult.put(JobConstants.CR_NOTES, "Asset is up, Poweroff failed, Port shut down succeeded. Should wait until downtime threshold is met to cleanup further. ");
									ctx.setResult(jsonResult);									
									return false;
								}else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shutdown failed. Open breakfix.");	
									createBreakfix(rack, assetid, asset, "Failed to power off", ctx);
									jsonResult.put(JobConstants.REASON, "Power off failed, opened breakfix.");
									jsonResult.put(JobConstants.CR_NOTES, "Power off failed.");
									ctx.setResult(jsonResult);
								}
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Powered off successfully, should wait until downtime threshold is met");
								jsonResult.put(JobConstants.REASON, "Powered off, waiting to meet downtime threshold");
								jsonResult.put(JobConstants.CR_NOTES, "Powered off successfully, should wait until downtime threshold is met to cleanup further.");
								ctx.setResult(jsonResult);
							}
							return false;
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Lom is pingable but ipmi cmd test failed. Continue with port shut down.");
							Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
							String cr = null;
							String tid = ent.get("tid");
							if (ent.contains("crId")) {
								cr = ent.get("crId");
							} else {
								cr = tid;
							}
							CMSCleanupDao.updateJobCr(ip, cr);
							jsonResult.put(JobConstants.CR_TID, tid);
							jsonResult.put(JobConstants.CR_TICKET, cr);
							ctx.setResult(jsonResult);
							
							String r = NetworkUtil.performPortOperation(ebmc.getETHMAC(), "setdown", cr);
							if(StringUtils.equalsIgnoreCase(r, "success")){
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded. Should wait until downtime threshold is met.");
								try {
									DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+ebmc.getETHMAC()+"',1)");
								} catch (Exception e) {
									LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
								}
								jsonResult.put(JobConstants.REASON, "Port shut down, waiting to meet downtime threshold");
								jsonResult.put(JobConstants.CR_NOTES, "Asset is up, Lom is pingable but not working, Port shut down succeeded. Should wait until downtime threshold is met to cleanup further.");
								ctx.setResult(jsonResult);									
								return false;
							}else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down failed. Open breakfix.");
								createBreakfix(rack, assetid, asset, "Unhealthy LOM - pingable but command failure", ctx);
								jsonResult.put(JobConstants.REASON, "Power off failed - unhealthy LOM, port shutdown failed, opened breakfix.");
								ctx.setResult(jsonResult);
								return false;
							}
						}
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Lom is not pingable. Continue with port shut down.");
						Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
						String cr = null;
						String tid = ent.get("tid");
						if (ent.contains("crId")) {
							cr = ent.get("crId");
						} else {
							cr = tid;
						}
						CMSCleanupDao.updateJobCr(ip, cr);
						jsonResult.put(JobConstants.CR_TID, tid);
						jsonResult.put(JobConstants.CR_TICKET, cr);
						ctx.setResult(jsonResult);
						
						String r = NetworkUtil.performPortOperation(ebmc.getETHMAC(), "setdown", cr);
						if(StringUtils.equalsIgnoreCase(r, "success")){
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded. Should wait until downtime threshold is met");		
							try {
								DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+ebmc.getETHMAC()+"',1)");
							} catch (Exception e) {
								LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
							}
							jsonResult.put(JobConstants.REASON, "Port shut down, waiting to meet downtime threshold");
							jsonResult.put(JobConstants.CR_NOTES, "Asset is up, Lom is not pingable, Port shut down succeeded. Should wait until downtime threshold is met.");
							ctx.setResult(jsonResult);									
							return false;
						}else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shutdown failed. Open breakfix.");	
							createBreakfix(rack, assetid, asset, "LOM is down", ctx);
							jsonResult.put(JobConstants.REASON, "Power off failed - down LOM, port shutdown failed, opened breakfix.");
							ctx.setResult(jsonResult);
							return false;
						}
					}
				} else {
					//asset not pingable
					final HashMap<String, Integer> unpingableCountMap = CMSCleanupDao.getPingCheckDateMap();
					int maxCount = 169;
					int days = 0;
					try {
						days = CMSCleanupDao.getThreshold(jsonInput.getString(JobConstants.JOB_OWNER));
						if (days >= 0) {
							maxCount = days * 24 + 1;
						}
					} catch (Exception ignore) {
					}
					boolean pingableInThreeDays = (!unpingableCountMap.containsKey(ip))
							|| unpingableCountMap.get(ip) < maxCount;
					
					if (pingableInThreeDays) {
						if (maxCount == 169) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is down but downtime threshold 7d not met, exiting.");
						}else if (maxCount == 1) {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is down but downtime threshold 1h not met, exiting.");
						}else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is down but downtime threshold " + days + "d not met, exiting.");
						}
						jsonResult.put(JobConstants.REASON, "Downtime threshold not met");
						ctx.setResult(jsonResult);
						return false;
					} else {
						if (NetworkUtil.ping(lomIP, 1)) {
							String ipmiresp = ebmc.exeCommonIPMICommand("power status", 5, 1);
							if (StringUtils.isNotBlank(ipmiresp) && ipmiresp.toLowerCase().contains("power is o")) {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is down, met downtime threshold, verified LOM is healthy. ");
								//healthy LOM, moving to next stage - wipeOS
								
								//-----------create CR
								Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
								String cr = null;
								String tid = ent.get("tid");
								if (ent.contains("crId")) {
									cr = ent.get("crId");
								} else {
									cr = tid;
								}
								CMSCleanupDao.updateJobCr(ip, cr);
								jsonResult.put(JobConstants.CR_TID, tid);
								jsonResult.put(JobConstants.CR_TICKET, cr);
								jsonResult.put(JobConstants.CR_NOTES, "Asset is down, met downtime threshold, verified LOM is healthy. ");
								ctx.setResult(jsonResult);
								
								return true;
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is down, met downtime threshold, LOM is pingable but ipmi cmd test failed. Continue with port shut down on mac "+ebmc.getETHMAC());
								Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
								String cr = null;
								String tid = ent.get("tid");
								if (ent.contains("crId")) {
									cr = ent.get("crId");
								} else {
									cr = tid;
								}
								CMSCleanupDao.updateJobCr(ip, cr);
								jsonResult.put(JobConstants.CR_TID, tid);
								jsonResult.put(JobConstants.CR_TICKET, cr);
								ctx.setResult(jsonResult);
								String r = NetworkUtil.performPortOperation(ebmc.getETHMAC(), "setdown", cr);
								if(StringUtils.equalsIgnoreCase(r, "success")){
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded. ");	
									try {
										DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+ebmc.getETHMAC()+"',1)");
									} catch (Exception e) {
										LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
									}
									
									jsonResult.put(JobConstants.CR_NOTES, "Asset is up, met downtime threshold, LOM is not working, Port shut down succeeded. ");
									ctx.setResult(jsonResult);									
									return true;
								}else {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down failed. Creating breakfix to fix lom.");
									createBreakfix(rack, assetid, asset, "Unhealthy LOM - pingable but ipmi command failure", ctx);
									jsonResult.put(JobConstants.REASON, "Asset is down - unhealthy LOM and port shutdown failed, opened breakfix.");
									jsonResult.put(JobConstants.CR_NOTES, "Asset is down, met downtime threshold, unhealthy LOM and port shutdown failed, opened breakfix.");
									ctx.setResult(jsonResult);
									return false;
								}
							}
						} else {
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is down, met downtime threshold, but LOM is not pingable. Continue with port shut down on mac "+ebmc.getETHMAC());
							Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
							String cr = null;
							String tid = ent.get("tid");
							if (ent.contains("crId")) {
								cr = ent.get("crId");
							} else {
								cr = tid;
							}
							CMSCleanupDao.updateJobCr(ip, cr);
							jsonResult.put(JobConstants.CR_TID, tid);
							jsonResult.put(JobConstants.CR_TICKET, cr);
							ctx.setResult(jsonResult);	
							String r = NetworkUtil.performPortOperation(ebmc.getETHMAC(), "setdown", cr);
							if(StringUtils.equalsIgnoreCase(r, "success")){
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded. ");		
								try {
									DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+ebmc.getETHMAC()+"',1)");
								} catch (Exception e) {
									LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
								}
								
								jsonResult.put(JobConstants.CR_NOTES, "Asset is up, met downtime threshold, LOM is not working, Port shut down succeeded. ");
								ctx.setResult(jsonResult);									
								return true;
							}else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down failed. Creating breakfix to fix lom.");
								createBreakfix(rack, assetid, asset, "LOM is down", ctx);
								jsonResult.put(JobConstants.REASON, "Asset is down - down LOM, port shutdown failed, opened breakfix.");
								jsonResult.put(JobConstants.CR_NOTES, "Asset is down, met downtime threshold, unhealthy LOM and port shutdown failed, opened breakfix.");
								ctx.setResult(jsonResult);
								return false;
							}
						}
					}
				}
			} else {
				LOG.INFO(this, "Lom is missing for " + assetid);
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset is missing LOM IP. Continue with port shut down on mac "+ebmc.getETHMAC());
				String r = NetworkUtil.performPortOperation(ebmc.getETHMAC(), "setdown", "CHG-12345");
				if(StringUtils.equalsIgnoreCase(r, "success")){
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down succeeded. ");	
					try {
						DBAccess.update("insert into reparo_cmscleanup_port_shutdown_log (ip,mac,count) values ('"+ip+"','"+ebmc.getETHMAC()+"',1)");
					} catch (Exception e) {
						LOG.ERROR(CMSCleanup.class, "insert into reparo_cmscleanup_port_shutdown_log error, "+e.getMessage());
					}
					Entity ent = createCR(assetid, ip, jsonInput.getString(JobConstants.JOB_OWNER), ctx);
					String cr = null;
					String tid = ent.get("tid");
					if (ent.contains("crId")) {
						cr = ent.get("crId");
					} else {
						cr = tid;
					}
					CMSCleanupDao.updateJobCr(ip, cr);
					jsonResult.put(JobConstants.CR_TID, tid);
					jsonResult.put(JobConstants.CR_TICKET, cr);
					jsonResult.put(JobConstants.CR_NOTES, "Asset is missing LOM IP, Port shut down succeeded. ");
					ctx.setResult(jsonResult);									
					return true;
				}else {
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Port shut down failed. Creating breakfix.");					
					createBreakfix(rack, assetid, asset, "Asset is missing LOM IP", ctx);
					jsonResult.put(JobConstants.REASON, "Asset is missing LOM IP, port shut down failed, opened breakfix.");
					ctx.setResult(jsonResult);
					return false;
				}
			}			
        	//return true;
			
		} catch (Exception ex) {
			String status = "Exception occurred during asset poweroff: " + ex.getMessage();
			LOG.ERROR(this, ex, "Exception occurred during asset poweroff: " + ex.getMessage());
			jsonResult.put(JobConstants.REASON, "Power off exception");
			ctx.setResult(jsonResult);
			ctx.changeJobData(JobStatusEnum.EXECUTING, status);
			return false;
		} finally {
			rt.stop();
		}
	}
	
	private boolean powerOff(String assetid, String rackid, JobContext ctx) throws Exception {
	    EntityResult result = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
	    Entity asset = result.getSingle();
	    BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
	            asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);

	    PowerOperationResult powerOffResult = BMCPowerOperationService.getInstance().performPowerOperation(
	            bmc, BMCOperation.BMCPOWEROFF, 15, 2);
	    if (powerOffResult.isSuccess() && powerOffResult.isPowerStateVerified()) {
	        if (PowerOperationMethod.BMC_SPC_INTEGRATION.equals(powerOffResult.getMethod())
	                && powerOffResult.isPowerCommandAccepted()) {
	            LOG.INFO(this, "Starting to power off " + assetid + " using BMC SPC api");
	        }
	        LOG.INFO(this, "Powered off " + assetid + " successfully");
	        ctx.changeJobData(JobStatusEnum.EXECUTING,
	                "Powered off the asset successfully using "
	                        + (PowerOperationMethod.LOCAL_IPMI_COMMAND.equals(powerOffResult.getMethod())
	                                ? "Common IPMI command." : "SPC api."));
	        // write to CMS
	        StateUpdate.setPowerStatus(assetid, StateServerUtil.POWERSTATUS.off.toString(),
	                ctx.getJobStateData().getOwner(), "Powered off the asset to cleanup asset and CMS records");
	        return true;
	    }

	    ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to power off the asset.");
	    return false;
	}
	
	private void createBreakfix(String rackid, String assetid, Entity asset, String title, JobContext ctx) throws Exception {
		//check for open breakfix ticket on asset
		boolean hasOpenTicket = false;
		List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
		if(tickets != null && !tickets.isEmpty()) {
			for(Entity ticket : tickets){
				if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) 
						|| BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
					boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
					if(!resolved) {
						hasOpenTicket = true;
						break;
					}
				}
			}
		}
		if (hasOpenTicket) {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Asset already has an open breakfix ticket.");
		} else {
			StringBuilder desc = new StringBuilder();
			desc.append("DECOM/CMS cleanup of asset: " + assetid + " is blocked as the LOM is not reachable.").append("\n");
			desc.append("Please wipe the MBR and power off, so the asset can be DECOMMED.");
			String description = desc.toString();
			String ticket = "";
			try {
				ticket = TraceAndSnowService.getService().createSASRV(rackid, assetid,
						asset.get(StateConstants.ASSETID), asset.get(StateConstants.IP),
						asset.get(StateConstants.CLASS_OF_SERVICE),
						asset.get(StateConstants.RESERVED_RESOURCE), title + ". Wipe the MBR and power off.", description,
						BuildTickets.TYPE_BREAKFIX, "ILOM", "Other", "LOMIP", ctx.getJobStateData().getOwner(), null, null,
						TicketPriority.STANDARD);
			} catch (Exception e) {
				LOG.ERROR(MAF.class, e.getMessage());
			}
			if (!StringUtils.isBlank(ticket) && !StringUtils.startsWithIgnoreCase(ticket, "Failure creating ticket")) {
				Thread.sleep(20000);
				SnowClient sClient = SnowClient.getService();
				String ticketid = null;
				org.codehaus.jettison.json.JSONObject st = sClient.checkCRTicketStatus(ticket);
				if (st!=null) {
					ticketid = st.getString("number");
				}
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Created a breakfix ticket: " + (!StringUtils.isBlank(ticketid) ? ticketid : ticket));
			} else {
				ctx.changeJobData(JobStatusEnum.EXECUTING, "Failed to create a breakfix ticket.");
			}
		}	
	}
	
	private Entity createCR(String assetid, String ip, String user, JobContext ctx) {
		String tid = null;
		String crId = null;
		Entity ent = new Entity(Entity.SNOW_SERVICE, "ticket", assetid);
		SnowClient sClient = SnowClient.getService();
		String actionPlan = "1.Power off the asset if pingable. 2.Boot into minios and wipe the disk. 3.Delete LB entries. "
				+ "4.Delete compute from CMS. 5.Delete nodeserver from CMS. 6.Delete OS profile instance from CMS. 7.Delete DNS entry. "
				+ "8.Delete network address from CMS.";
		List<String> total = new ArrayList<String>();
		total.add(ip);
		String[] cis =  null;
		if (total.size() > 0) {
			cis = total.toArray(new String[total.size()]);
		}
		
		try {
    		LOG.INFO(this, "[start creating cms cleanup CR snow ticket] ");
			tid = sClient.createCMSCleanupAutoCRSnowTicket(actionPlan, assetid + "(" + ip + ")", cis, user);
			ent.set("tid", tid);
			
			int retry = 5;
			while(retry>0) {
				Thread.sleep(6000);
				crId = TraceAndSnowService.getService().getCRTicketNumber(tid);
				if(StringUtils.isNotBlank(crId)) {
					//tid = crId;
					break;
				}
				retry--;
			}
    		LOG.INFO(this, "[end creating cms cleanup CR snow ticket]>>>" + tid);
		}catch(Exception ignore) {}
		
		if(StringUtils.isNotBlank(crId)) {
			ent.set("crId", crId);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Created CR: " + crId);
		} else {
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Created CR: " + tid);
		}
		return ent;
	}
	
}
