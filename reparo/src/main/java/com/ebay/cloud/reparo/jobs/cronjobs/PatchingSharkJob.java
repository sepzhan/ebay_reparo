package com.ebay.cloud.reparo.jobs.cronjobs;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.dbutils.ResultSetHandler;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.IdParserUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;


/**
 * PatchingShark: Submit patching workflow jobs on all the hosts scheduled in DB
 * 
 */
public class PatchingSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "PatchingSharkJob";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.PatchingShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		try {
			LOG.INFO(this, String.format("PatchingSharkJob started: %s", ctx.getJobId().toString()));
		} catch (Exception e) {
			// ignore
		}

		PaasResponse r = new EntityResponse(JobsCronManager.JOB_PATCHINGSHARK, JobsCronManager.JOB_PATCHINGSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_PATCHINGSHARK)){
				LOG.ERROR(this, "Acquire Lock for PatchingCronJob failed");
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_PATCHINGSHARK)) {
				LOG.ERROR(this, "Patching Shark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
				return;
			}
		} catch (final Exception e) {
			LOG.ERROR(this, e, "Patching CronContext initialization failed");
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		String reason = "Reparo job scheduler outage";

		try {
			MafDao.recordSharkTiming(OWNER);
			LOG.INFO(this, "PatchingSharkJob triggerPatching");
			boolean canCreate = TraceAndSnowService.getService().isCreateTicketAllowed();
			if (canCreate) {
				if(totalPaused() < PaasContext.getIntProperty("hv.patching.max.paused", 15)) {
					LOG.INFO(PatchingSharkJob.class, "Starting triggerPatching()");
					triggerPatching();
				} else {
					reason = "Reached max_paused threshold";
					LOG.INFO(PatchingSharkJob.class, "Reached maximum number of paused jobs in the last 24 hours, patching shark will not trigger HV patching jobs in this run.");
				}
			} else {
				reason = "Site outage";
				LOG.INFO(PatchingSharkJob.class, "Site outage in effect, patching shark will not trigger HV patching jobs in this run.");
			}
			LOG.INFO(PatchingSharkJob.class, "Starting rescheduleMissedGroups()");
			rescheduleMissedGroups(reason);
			LOG.INFO(PatchingSharkJob.class, "Starting identifyCompletedGroups()");
			identifyCompletedGroups();
			LOG.INFO(PatchingSharkJob.class, "Starting disableC3HV()");
			disableC3HV();
			LOG.INFO(PatchingSharkJob.class, "Starting fixFailedVms()");
			fixFailedVms();
			LOG.INFO(PatchingSharkJob.class, "Starting resumePausedJobs()");
			resumePausedJobs();
			LOG.INFO(PatchingSharkJob.class, "Starting revisitOrphanedVms()");
			revisitOrphanedVms();
			LOG.INFO(PatchingSharkJob.class, "Finished all cron tasks");
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "PatchingSharkJob failed with the exception: " + ex.getMessage());
		}

		LOG.INFO(this, "PatchingSharkJob2 completed.");
	}
	
	/*
	public boolean isStackStashOutage() {
		if (StringUtils.isNotBlank(PaasContext.getStatus("STACKSTASH", null))) {
			if (PaasContext.getStatus("STACKSTASH", null).startsWith("RED:")) {
				LOG.INFO(PatchingSharkJob.class, "Stackstash outage in effect");
				return true;
			}
		}
		LOG.INFO(PatchingSharkJob.class, "Stackstash is healthy");
		return false;
	}*/
	
	public void triggerPatching() throws Exception {
		List<Entity> groups = getPatchingGroups();
		for(Entity group : groups) {
			String groupid = group.get("groupid");
			String runid = group.get("runid");
			Entity run = getRunDetails(runid);
			List<String> fqdnList = getFqdnPerGroup(groupid);
			if (fqdnList.size() == 0) {
				LOG.INFO(this, "Canceling the scheduled batch with all disabled nodes: " + groupid);
				updateGroupStatus(groupid, null, null, "canceled");
				continue;
			}
			List<String> vmList = new ArrayList<String>();
			List<String> shortdbvmList = new ArrayList<String>();
			List<String> dbvmList = new ArrayList<String>();
			List<String> appList = new ArrayList<String>();
			List<String> dbClusterList = new ArrayList<String>();
			for (String fqdn : fqdnList) {
				try {
					List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(fqdn, StateServer.SOURCE.DEFAULT).getResult();
					for (Entity vm : virtualMachines) {
						String vfqdn = vm.contains(StateConstants.FQDN) ? vm.get(StateConstants.FQDN) : vm.get(StateConstants.HOSTNAME);
						vmList.add(vfqdn);
					}
					String az = PatchingDao.getAz(fqdn);
					if(StringUtils.isNotBlank(az)) {
						String host = fqdn.substring(0, fqdn.indexOf("."));
						List<String> appListFromDb = PatchingDao.getAppServices(az, host);
						if (appListFromDb.size()>0) {
							for (String app : appListFromDb) {
								try {
									String[] arr = app.split("/");
									String type = arr[0];
									String value = arr[1];
									String shortvmfqdn = arr[2];
									if (StringUtils.equals(type, "cms")) {
										if(!appList.contains(value)) {
											appList.add(value);
										}
									} else if (StringUtils.equals(type, "db")) {
										if(!dbClusterList.contains(value)) {
											dbClusterList.add(value);
										}
										shortdbvmList.add(shortvmfqdn);
									}
								} catch (Exception e) {
									LOG.ERROR(this, e, "Exception while collecting pool info for pool : " + app + ", for host: " + fqdn + ", to include in the CR.");
									continue;
								}
							}
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Exception while collecting pool info for host: " + fqdn + ", to include in the CR.");
					continue;
				}
			}
			if (fqdnList.size() > 0) {
				//create CR in SNOW
				String crCategory = "System Administration";
				String crType = "OS Maintenance";
				String crSubtype = "Patching";
				String transid = null;
				String ticketid = null;
				transid = createAutoCRSnowTicket(run.get("name"), crCategory, crType, crSubtype, fqdnList, vmList, appList, dbClusterList, run.get("user"));
				SnowClient.getService().updateCRStatus(transid, Status.Implement.name, null);
				Thread.sleep(20000);
				org.codehaus.jettison.json.JSONObject st = SnowClient.getService().checkCRTicketStatus(transid);
				if (st!=null) {
					ticketid = st.getString("number");
				}
				updateGroupStatus(groupid, transid, ticketid, "triggered");
				
				// post alerta msg for dbvmlist
				for (String vfqdn : vmList) {
					String shortvm = vfqdn.substring(0, vfqdn.indexOf("."));
					if (shortdbvmList.contains(shortvm)) {
						dbvmList.add(vfqdn);
					}
				}
				if (!dbvmList.isEmpty() && dbvmList.size() > 0) {
					LOG.INFO(this, "DB VMs involved: " + dbvmList);
					String str = dbvmList.toString().substring(1, dbvmList.toString().length() - 1);
					if (ProctorManager.getInstance().postAlertaMsg(str,
							PaasContext.getProperty("paf.dbhosts.alerta.msg"))) {
						LOG.INFO(this, "Notified SEC through Alerta for DB VM(s): " + str);
					}
				}
			}
			for (String fqdn : fqdnList) {
				try {
					PaasResponse p = new PaasResponse("Patching", fqdn, null, null, null);
					p.setUser(OWNER);
					EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
							"server:" + fqdn, 1, false);
					String assetid = null;
					String rackid = null;
					String computeip = null;
					String cos = null;
					if (result.getTotalNum() == 1) {
						Entity server = result.getSingle();
						assetid = server.get(StateConstants.ASSETID);
						rackid = server.get(StateConstants.RACKID);
						computeip = server.get(StateConstants.IP);
						cos = server.get(StateConstants.CLASS_OF_SERVICE);
					} else {
						assetid = StateServer.getInstance().findAsset(fqdn);
						rackid = StateServer.getInstance().rackOnAsset(assetid);
						EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
						if (ipResult != null && ipResult.getTotalNum() > 0) {
							computeip = ipResult.getFirst().getName();
						}
					}
					//Skip patching if the host is on non-stratus rack
					if (!StateServer.getInstance().isStratusRack(rackid)) {
						LOG.INFO(this, "Found non-stratus host: " + fqdn);
						/*LOG.INFO(this, "Skipping patching on non-stratus host: " + fqdn);
    					PatchingDao.rescheduleNode(fqdn, "failed", null, "Non-Stratus host");
    					continue;*/
					}
					JobsManager.getInstance().patchC3Hypervisor(p, assetid, rackid, computeip, fqdn, cos);
					updateNodeStatus(fqdn, "inprogress", p.getId());
					Thread.sleep(2000);
				}
				catch (Exception e) {
					LOG.INFO(PatchingSharkJob.class, "Exception triggering PatchC3HypervisorJob on HV: " + fqdn);
				}
			}
		}
	}
	
	public void identifyCompletedGroups() throws Exception {
		List<Entity> groupsTriggered = getTriggeredGroups();
		SnowClient sClient = SnowClient.getService();
		for (Entity group : groupsTriggered) {
			try {
				String groupid = group.get("groupid");
				String transid = group.get("cr_trans_id");
				String cr = group.get("cr");
				if (StringUtils.isBlank(cr)) {
					if (!StringUtils.isBlank(transid)) {
						org.codehaus.jettison.json.JSONObject st = sClient.checkCRTicketStatus(transid);
						if (st!=null) {
							cr = st.getString("number");
						}
					}
				}
				List<Entity> fqdnList = getTriggeredFqdn(groupid);
				if (getGroupStatus(fqdnList)) {
					sClient.updateCRStatus(transid, Status.Closed.name, "Successful");
					updateGroupStatus(groupid, transid, cr, "completed");
				}
			} catch (Exception e) {
				LOG.ERROR(PatchingSharkJob.class, e, "Exception checking group status and updating CR: " + group.get("groupid"));
			}
		}
	}
	
	public void rescheduleMissedGroups(String reason) throws Exception {
		List<String> groupsMissed = getMissedGroups();
		for(String group : groupsMissed) {
			List<Entity> fqdns = getC3HvToBeRescheduled(group);
			for (Entity efqdn : fqdns) {
				String fqdn = efqdn.get("fqdn");
				String status = efqdn.get("status");
				String novaStatus = efqdn.get("novaStatus");
				try {
					/*PaasResponse r = new PaasResponse("enablec3hypervisor", fqdn, null, null, null);
					r.setUser(OWNER);
					boolean result = false;
					String tstamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
					//get nova_disable status from DB, and dont enable in nova if it is 'disabled'
					if (StringUtils.equals(novaStatus, "disabled")) {
						LOG.INFO(this, "Skipping enabling in Nova, as the hypervisor was in disabled state prior to maintenance. "
								+ "Removing maintenance window in Zabbix for: " + fqdn);
						result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled patching " + tstamp, fqdn, false, false, false, false, false, false);
					} else if (StringUtils.equals(novaStatus, "enabled")) {
						result = PhantomManager.getInstance().enableHypervisor(r, "Rescheduled patching " + tstamp, fqdn, false, false, false, false, false, true);
					}
					if (result) {
						LOG.INFO(PatchingSharkJob.class, "EnableC3Hypervisor job initiated on fqdn: " + fqdn + ". Phantom Job id: " + r.getId());
					}*/
					
					if (!StringUtils.equals(status, "canceled")) {
						PatchingDao.rescheduleNode(fqdn, "rescheduled", null, reason);
					}
					Thread.sleep(5000);
				}
				catch (Exception e) {
					LOG.ERROR(PatchingSharkJob.class, e, "Exception rescheduling HV: " + fqdn);
				}
			}
			updateGroupStatus(group, null, null, "rescheduled");
		}
	}
	
	public void disableC3HV() throws Exception {
		List<String> groupsPrePatch = getPrePatchingGroups();
		StringBuffer hvlist = new StringBuffer();
    	for(String group : groupsPrePatch) {
			List<String> fqdnList = getC3HvPerGroup(group);
			for (String fqdn : fqdnList) {
				try {
					EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
							"server:" + fqdn, 1, false);
					String assetid = null;
					String healthStatus = null;

					if (result.getTotalNum() == 1) {
						Entity nodeserver = result.getSingle();
						assetid = nodeserver.get(StateConstants.ASSETID);
						healthStatus = nodeserver.get(StateConstants.HEALTHSTATUS);
					}
					/*if(StringUtils.equalsIgnoreCase(healthStatus, "seedetail")) {
						PatchingDao.rescheduleNode(fqdn, "blacklisted", null, "Host is marked for Tech Refresh");
						continue;
					}*/
					
					PaasResponse r = null;
					boolean healthy = false;
					String tool = "Proctor";
					if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
						tool = "Salt";
						//perform health check only if salt is online
						PaasResponse p = new PaasResponse("saltStatus", fqdn, null, null, null);
						HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, fqdn);
						if (StringUtils.equalsIgnoreCase("online", smap.get(fqdn))) {
							LOG.INFO(PatchingSharkJob.class, "Checking HV health through " + tool +  " api.");
							SaltManager salt = SaltManager.getInstance();
							int counter = 0;
							boolean failed = false;
							do {
								if (counter > 0) {
									Thread.sleep(SaltManager.RETRY_SEC * 1000);
								}
								counter++;
								String sjid = salt.getJobId(fqdn, PaasContext.getProperty("salt.cmd.health.check"));
								if (sjid != null) {
									Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
									r = new PaasResponse("hvHealth", fqdn, null, null, null);
									Entity ent = salt.checkHealthStatus(r, fqdn, sjid);
									if(ent == null && r.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
										failed = true;
									} else if (ent.contains("status")) {
										healthy = StringUtils.equals(ent.get("status"), "ok");
										break;
									}
								} else {
									failed = true;
								}
								if(failed) {
									LOG.INFO(PatchingSharkJob.class, "Health check attempt: " + counter + ". No response received from salt job: " + sjid);
								}
							} while (counter<SaltManager.RETRIES && failed);
						} else {
							LOG.INFO(PatchingSharkJob.class, "salt status is offline for: " + fqdn + ", so skipping nova_disable step");
						}
					} else {
						r = new PaasResponse("hvHealth", fqdn, null, null, null);
						LOG.INFO(PatchingSharkJob.class, "Checking HV health through " + tool +  " api.");
						healthy = ProctorManager.getInstance().checkHVHealth(r, fqdn);
					}
					if (!healthy) {
						hvlist.append(fqdn).append("<br/>");
						LOG.INFO(PatchingSharkJob.class, "HV health check through "+ tool + " api failed for: "+ fqdn + 
								" : " + r.getStatus().getMessage());
					} /* else {
						EntityResponse p = new EntityResponse("disablec3hypervisor", fqdn, null, null, null);
						p.setUser(OWNER);
						String ipaddress = null;
						String serverType = null;
						String rackid = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
						EntityResult res = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
						Entity asset = res.getSingle();
						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(
								assetid, StateServer.SOURCE.DEFAULT);
						if (noderesult.getTotalNum() == 1) {
							Entity nodeServer = noderesult.getFirst();
							ipaddress = nodeServer.get("ipaddress");
							serverType = nodeServer.get("type");
						}
						//get HV nova_disable status and write to DB
						String disableStatus = null;
						boolean disable = false;
						if (PhantomManager.getInstance().isHypervisorDisabled(fqdn)) {
							disableStatus = "disabled";
						} else {
							disableStatus = "enabled";
						}
						if (StringUtils.isNotBlank(disableStatus)) {
							PatchingDao.updateDisableStatus(fqdn, disableStatus);
							if(StringUtils.equals(disableStatus, "enabled")) {
								disable = true;
							}
						}
						if (disable) {
							String tstamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
							JobsManager.getInstance().disableC3Hypervisor(
									p,assetid,rackid,asset.get(StateConstants.CLASS_OF_SERVICE),assetid, fqdn,
									ipaddress, serverType, "Patching " + tstamp, null, PaasContext.getProperty("phantom.offboard.false"), disable);
							LOG.INFO(this, "Disabled HV: " + fqdn);
							Thread.sleep(5000);
						}
					}*/
				}
				catch (Exception e) {
					LOG.INFO(PatchingSharkJob.class, "Exception checking HV health: " + fqdn);
				}
			}
			if(fqdnList.size() > 0) {
				updateGroupStatus(group, null, null, "nova_disabled");
			}
		}
    	if (StringUtils.isNotBlank(hvlist.toString())) {
    		notifyCRE(hvlist.toString());
    	}
	}
	
	public void fixFailedVms() throws Exception {
		HashMap<String, String> failedVms = getFailedVms();
		for (Map.Entry<String, String> entry : failedVms.entrySet()) {
		    String fqdn = entry.getKey();
		    String dbMsg = entry.getValue();
		    
			try {
				//mark vm_adminstatus to normal if VM still exists in CMS
				EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
				if (ipResult == null || ipResult.getTotalNum() == 0) {
					LOG.INFO(PatchingSharkJob.class, "Cannot find VM: "+ fqdn + " in CMS.");
					markVmFixed(fqdn, "deleted");
					continue;
				} else {
					String ip = ipResult.getFirst().getName();
					boolean viEligible = StateServer.getInstance().isViEligible(ip);

					boolean isDB = false;
					boolean isCassandra = false;
					if (StringUtils.isNotBlank(dbMsg) && dbMsg.contains("UUID") && dbMsg.contains("AZ")) {
						String[] details = dbMsg.split(",");
						String uuid = details[0].substring(details[0].indexOf("UUID") + 6, details[0].length());
						String az = details[1].substring(details[1].indexOf("AZ") + 4, details[1].length());
						Entity nugget = PatchingDao.getNuggetDetails(az, uuid);
						if (nugget != null) {
							String type = nugget.get("type");
							String attribute = nugget.get("attribute");
							if (StringUtils.equals(type, "db")) {
								isDB = true;
								if (StringUtils.equals(attribute, "cassandra")) {
									isCassandra = true;
								}
							}
						}
					}
					
					boolean checkpassed = false;
					if (NetworkUtil.ping(fqdn, 1)) {
						if (!viEligible) {
							checkpassed = true;
						} else {
							//----Validate Internals----
							boolean viPassed = ProctorManager.getInstance().checkPaasVmValiateInternals(fqdn);
							if (viPassed) {
								LOG.INFO(this, "VI check passed later in shark check for: " + fqdn + "/" + ip);
								checkpassed = true;
							}
						}
					}
					
					String msg = null;
					if (checkpassed) {
						if (isCassandra) {
							msg = "Please start Cassandra services";
						}
						if (StringUtils.equalsIgnoreCase("NORMAL", PatchingDao.getAdminStatus(ip))) {
							StateUpdate.setAdminstatus(ip, "NORMAL", OWNER, "Patching completed");
						}
						// enable VM in LB
						Entity lbms = PatchingDao.getLbStatus(ip);
						String pslist = lbms.get("pslist");
						if(StringUtils.isNotBlank(pslist)) {
							String epslist = pslist.substring(1, pslist.length() - 1);
							for (String elb : epslist.split("[\\s,]+")) {
								String[] lbmem = elb.split("=");
								String lb = lbmem[0];
								String[] mem = lbmem[1].split("&");
								HashMap<String, String> poolServiceMap = new HashMap<String, String>();
								for (String s1 : mem) {
									String[] arr = s1.split("/");
									String pool = arr[0];
									String service = arr[1];
									String enabled = arr[2];
									if (StringUtils.equals(enabled, "true")) {
										poolServiceMap.put(pool, service);
									}
								}
								if (poolServiceMap.size() > 0) {
									boolean set = LbmsManager.getInstance().setLBStatusV2(lb, poolServiceMap, true);
									if (!set) {
										markVmFixed(fqdn, "lb_enable_failed");
									} else {
										markVmFixed(fqdn, "fixed");
									}
								} else {
									//LB members are in disabled state
									markVmFixed(fqdn, "fixed");
								}
							}
						} else {
							markVmFixed(fqdn, "fixed");
						}
					} else {
						if (isDB) {
							msg = "Cannot recover the VM, please replace";
							markVmFixed(fqdn, "VM to be replaced by DBA");
						}
					}
					if (StringUtils.isNotBlank(msg)) {
						if (ProctorManager.getInstance().postAlertaMsg(fqdn, msg)) {
							LOG.INFO(this, "Notified SEC through Alerta for DB VM: " + fqdn + ", message: " + msg);
						}
					}
				}
			} catch (Exception e) {
				LOG.INFO(PatchingSharkJob.class, "Exception marking VM: " + fqdn + " as fixed");
				continue;
			}
		}
	}
	
	public void resumePausedJobs() throws Exception {
		List<Entity> pausedList = PatchingDao.getPausedJobs("C3Hypervisor");
		for (Entity e : pausedList) {
			try {
				String fqdn = e.get("fqdn");
				String jobid = e.get("jobid");
				String breakfix = e.get("breakfix");
				
				if (StringUtils.isNotBlank(breakfix)) {
					String status = TraceAndSnowService.getService().getTicketStatusForWorkflow(breakfix, "FIND_SASRV");
					if("closed".equalsIgnoreCase(status) || "resolved".equalsIgnoreCase(status)){
						PaasResponse p = null;
						boolean healthy = false;
						String tool = "Proctor";
						if (PaasContext.getBooleanProperty("salt.api.hv.paf.enable", false)) {
							//perform health check only if salt is online
							PaasResponse r = new PaasResponse("saltStatus", fqdn, null, null, null);
							HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(r, fqdn);
							if (StringUtils.equalsIgnoreCase("online", smap.get(fqdn))) {
								tool = "Salt";
								LOG.INFO(PatchingSharkJob.class, "Checking HV health through " + tool +  " api.");
								SaltManager salt = SaltManager.getInstance();
								int counter = 0;
								boolean failed = false;
								do {
									if (counter > 0) {
										Thread.sleep(SaltManager.RETRY_SEC * 1000);
									}
									counter++;
									String sjid = salt.getJobId(fqdn, PaasContext.getProperty("salt.cmd.health.check"));
									if (sjid != null) {
										Thread.sleep(PaasContext.getIntProperty("salt.health.check.delay", 5) * 1000);
										p = new PaasResponse("hvHealth", fqdn, null, null, null);
										Entity ent = salt.checkHealthStatus(p, fqdn, sjid);
										if(ent == null && p.getStatus().getStatusCode() == SaltManager.NORESPONSE) {
											failed = true;
										} else if (ent.contains("status")) {
											healthy = StringUtils.equals(ent.get("status"), "ok");
											break;
										}
									} else {
										failed = true;
									}
									if(failed) {
										LOG.INFO(PatchingSharkJob.class, "Health check attempt: " + counter + ". No response received from salt job: " + sjid);
									}
								} while (counter<1 && failed);
							} else {
								LOG.INFO(PatchingSharkJob.class, "salt is offline for: " + fqdn);
							}
						} else {
							p = new PaasResponse("hvHealth", fqdn, null, null, null);
							LOG.INFO(PatchingSharkJob.class, "Checking HV health through " + tool +  " api.");
							healthy = ProctorManager.getInstance().checkHVHealth(p, fqdn);
						}
						
						if (healthy) {
							EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:" + fqdn, 1, false);
							if (result.getTotalNum() == 1) {
								Entity server = result.getSingle();
								String assetid = server.get(StateConstants.ASSETID);
								StateUpdate.setHealthstatus(assetid, StateServerUtil.HEALTHSTATUS.Healthy.toString(), OWNER, "Breakfix ticket is resolved and verified HV is healthy.");
							}
							JobsResponse r = new JobsResponse("jobResume", jobid, null, null, null);
							r.setUser(OWNER);
							JobsManager.getInstance().resume(r);
							LOG.INFO(PatchingSharkJob.class, "Moved asset to healthy and resumed job for HV: " + e.get("fqdn"));
						}
					}
				}
			} catch (Exception ex) {
				LOG.INFO(PatchingSharkJob.class, "Exception resuming job for HV: " + e.get("fqdn"));
				continue;
			}
		}
	}
	
	public void revisitOrphanedVms() throws Exception {
		try {
			int ovmcount = PatchingDao.orphanedVmCount();
			LOG.INFO(PatchingSharkJob.class, "Orphaned VM count: " + ovmcount);
			List<String> ohvs = PatchingDao.getOrphanedHVs();
			LOG.INFO(PatchingSharkJob.class, "Orphaned HV count: " + ohvs.size());
			int count = 0;
			for (String hv : ohvs) {
				if (count < PaasContext.getIntProperty("hv.patching.max.long.running", 15)) {
					try {
						Entity oHvStatus = PatchingDao.getOrphanedHvStatus(hv);
						if (oHvStatus != null) {
							String status = oHvStatus.get("status");
							String jobid = oHvStatus.get("jobid");
							String dateModified = oHvStatus.get("date_modified");

							Date dmodified = null;
							Date todate = null;
							SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
							if (!StringUtils.isBlank(dateModified)) {
								dmodified = formatter.parse(dateModified);
							}
							Calendar nowDate = Calendar.getInstance();
							nowDate.add(Calendar.DATE, -14);
							Date d = nowDate.getTime();
							todate = formatter.parse(formatter.format(d));

							if (dmodified.before(todate)) {
								if (StringUtils.equalsIgnoreCase(status, "paused") || StringUtils.equalsIgnoreCase(status, "inprogress")) {
									try {
										JobsResponse r = new JobsResponse("jobCancel", jobid, null, null, null);
										r.setUser(OWNER);
										JobsManager.getInstance().cancel(r);
									} catch (Exception ex) {
										LOG.INFO(PatchingSharkJob.class, "Exception canceling long running job for HV: " + hv);
									}
									PatchingDao.rescheduleNode(hv, "canceled", jobid, "long running");
								} else {
									PatchingDao.disableNode(hv, status);
								}
								PatchingDao.updateOrphanedVmStatus(hv);
							}
						} else {
							PatchingDao.updateOrphanedVmStatus(hv);
						}
						count++;
					} catch (Exception ex) {
						LOG.INFO(PatchingSharkJob.class, "Exception clearing orphaned HV: " + hv);
						continue;
					}
				} else {
					LOG.INFO(PatchingSharkJob.class, "Cleared 15 orphaned HVs/VMs");
					break;
				}
			}
		} catch (Exception ex) {
			LOG.INFO(PatchingSharkJob.class, "Exception revisiting orphaned VMs");
		}

	}
	
	public boolean getGroupStatus(List<Entity> fqdnList) throws Exception {
		boolean success = false;
		int completed = 0;
		int failed = 0;
		String crCloseCode = null;
		for (Entity efqdn : fqdnList) {
			String fqdn = efqdn.get("fqdn");
			String jobid = efqdn.get("jobid");
			if (JobsManager.getInstance().isJobDoneSuccessfully(jobid)) {
				completed++;
			} else if (JobsManager.getInstance().isJobFailed(jobid)) {
				failed++;
			}
		}
		if (completed+failed == fqdnList.size()) {
			success = true;
			if (failed > 0) {
				crCloseCode = "Completed with Issues";
			} else {
				crCloseCode = "Completed as Planned";
			}
		}
		return success;
	}
	
	public List<Entity> getTriggeredGroups() throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the groups triggered in the previous shark runs.");
		String findSql="select id, cr_transaction_id, cr from reparo_maintenance_schedule where status=? and date_modified >= ?";
		try {
			return DBAccess.query(entityListHandler(rs -> {
				Entity group = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("id"));
				group.set("groupid", Integer.toString(rs.getInt("id")));
				group.set("cr_trans_id", rs.getString("cr_transaction_id"));
				group.set("cr", rs.getString("cr"));
				return group;
			}), findSql, "triggered", timestampOffset(Calendar.DAY_OF_YEAR, -14));
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying triggered groups from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public List<String> getMissedGroups() throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the groups that missed the scheduled maintenance");
		String findSql="select id from reparo_maintenance_schedule where status in (?,?) and schedule_start <= ?";
		try {
			return DBAccess.query(stringListHandler("id"), findSql, "nova_disabled", "scheduled",
					currentTimestamp());
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying missed groups from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public List<String> getPrePatchingGroups() throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the groups a day before the scheduled timestamp");
		//may be add schedule_start > now() + interval <24-(cron_every_"4"_hrs)> HOURS
		String findSql="select id from reparo_maintenance_schedule where status=? and schedule_start <= ?";
		try {
			return DBAccess.query(stringListHandler("id"), findSql, "scheduled",
					timestampOffset(Calendar.DAY_OF_YEAR, 1));
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying scheduled groups a day before, from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public List<Entity> getPatchingGroups() throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the groups nova_disabled from DB");
		String findSql="select id, run_id from reparo_maintenance_schedule where status in (?,?) and schedule_start <= ? and schedule_start > ?";
		try {
			Timestamp currentTimestamp = currentTimestamp();
			return DBAccess.query(entityListHandler(rs -> {
				Entity group = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("id"));
				group.set("groupid", Integer.toString(rs.getInt("id")));
				group.set("runid", Integer.toString(rs.getInt("run_id")));
				return group;
			}), findSql, "nova_disabled", "scheduled", currentTimestamp, timestampOffset(currentTimestamp, Calendar.MINUTE, -10));
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying nova_disabled groups from DB: "+e.getMessage());
			throw e;
		}
	}
	public Entity getRunDetails(String runid) throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching run name");
		String findSql="select name, created_by from reparo_maintenance_runs where id = ?";
		try {
			return DBAccess.query(rs -> {
				Entity run = null;
				while (rs.next()) {
					run = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("name"));
					run.set("name", rs.getString("name"));
					run.set("user", rs.getString("created_by"));
				}
				return run;
			}, findSql, parseId(runid,"run id"));
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying run name from DB: "+e.getMessage());
			throw e;
		}
	}
	
	public List<String> getFqdnPerGroup(String groupid) throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the fqdns per group");
		String findSql="select fqdn from reparo_maintenance_nodes where schedule_id = ? and enabled=?";
		try {
			return DBAccess.query(stringListHandler("fqdn"), findSql, parseId(groupid, "group id"), "1");
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying fqdns per group from DB: "+e.getMessage());
			throw e;
		}
	}

	public List<Entity> getTriggeredFqdn(String groupid) throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the fqdns per triggered group");
		String findSql="select fqdn, job_id from reparo_maintenance_nodes where schedule_id = ? and job_id is not null";
		try {
			return DBAccess.query(entityListHandler(rs -> {
				Entity fqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
				fqdn.set("fqdn", rs.getString("fqdn"));
				fqdn.set("jobid", rs.getString("job_id"));
				return fqdn;
			}), findSql, parseId(groupid,"group id"));
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying fqdns per triggered group from DB: "+e.getMessage());
			throw e;
		}
	}

	public HashMap<String, String> getFailedVms() throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the failed Vms");
		String findSql="select hostname, message from reparo_maintenance_failures where type=? and status=? and date_created >= ?";
		try {
			return DBAccess.query(stringMapHandler("hostname", "message"), findSql, "C3Vm", "failed",
					timestampOffset(Calendar.DAY_OF_YEAR, -3));
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying failed vms from DB: "+e.getMessage());
			throw e;
		}
	}

	public List<String> getC3HvPerGroup(String groupid) throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the fqdns per group");
		String findSql="select fqdn from reparo_maintenance_nodes where schedule_id = ? and enabled=? and type = ?";
		try {
			return DBAccess.query(stringListHandler("fqdn"), findSql, parseId(groupid, "group id"), "1", "C3Hypervisor");
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying fqdns per group from DB: "+e.getMessage());
			throw e;
		}
	}

	public List<Entity> getC3HvToBeRescheduled(String groupid) throws Exception {
		LOG.INFO(PatchingSharkJob.class, "Fetching all the fqdns per group to be rescheduled");
		String findSql="select fqdn,status,nova_disable_status from reparo_maintenance_nodes where schedule_id = ? and type = ?";
		try {
			return DBAccess.query(entityListHandler(rs -> {
				Entity efqdn = new Entity(Entity.PATCH_SERVICE, "dbrecord", rs.getString("fqdn"));
				efqdn.set("fqdn", rs.getString("fqdn"));
				efqdn.set("status", rs.getString("status"));
				efqdn.set("novaStatus", rs.getString("nova_disable_status"));
				return efqdn;
			}), findSql, parseId(groupid, "group id"), "C3Hypervisor");
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying fqdns to be rescheduled from DB: "+e.getMessage());
			throw e;
		}
	}

	public static void updateGroupStatus(String groupid, String transid, String ticketid, String status) throws Exception {
		String updateSql="update reparo_maintenance_schedule set cr_transaction_id=?, cr=?, status=?, date_modified=? where id=?";
		try {
			int rowsUpdated = executeUpdate(updateSql, transid, ticketid, status, currentTimestamp(), parseId(groupid, "group id"));
			if (rowsUpdated <= 0) {
				LOG.WARN(PatchingSharkJob.class, "Failure updating status in DB: no rows updated for group " + groupid);
			}
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void updateNodeStatus(String fqdn, String status, String jobid) throws Exception {
		String updateSql=null;
		if(StringUtils.equals(status, "inprogress")) {
			updateSql = "update reparo_maintenance_nodes set status=?, start_time=?, date_modified=?, job_id=? where fqdn=? and enabled=?";
		} else if (StringUtils.equals(status, "completed") || StringUtils.equals(status, "failed") 
				|| StringUtils.equals(status, "paused")) {
			updateSql = "update reparo_maintenance_nodes set status=?, end_time=?, date_modified=?, job_id=? where fqdn=? and enabled=?";
		}
		
		try {
			Timestamp modifiedTimestamp = currentTimestamp();
			int rowsUpdated = executeUpdate(updateSql, status, modifiedTimestamp, modifiedTimestamp, jobid, fqdn, "1");
			if (rowsUpdated <= 0) {
				LOG.WARN(PatchingSharkJob.class, "Failure updating status in DB: no rows updated for host " + fqdn);
			}
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static void markVmFixed(String fqdn, String status) throws Exception {
		String updateSql="update reparo_maintenance_failures set date_modified=?, fixed_by=?, status=? where hostname=?";
		try {
			int rowsUpdated = executeUpdate(updateSql, currentTimestamp(), "DL-eBay-c3-cre-paf", status, fqdn);
			if (rowsUpdated <= 0) {
				LOG.WARN(PatchingSharkJob.class, "Failure updating status in DB: no failure row updated for host " + fqdn);
			}
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure updating status in DB: "+e.getMessage());
			//throw e;
		}
	}
	
	public static int totalPaused() throws Exception {
		int count = 0;
		String findSql="select count(n.fqdn) from reparo_maintenance_nodes n LEFT JOIN reparo_maintenance_schedule s" + 
				" on n.schedule_id = s.id where n.status=? and n.type=? and s.schedule_start >= ?";
		try {
			Integer queryResult = DBAccess.query(firstIntHandler(), findSql, "paused", "C3Hypervisor",
					timestampOffset(Calendar.DAY_OF_YEAR, -1));
			if (queryResult == null) {
				throw new Exception("Failure querying paused job count");
			}
			count = queryResult;
		} catch(Exception e) {
			LOG.ERROR(PatchingSharkJob.class, e, "Failure querying paused job count: "+e.getMessage());
			//throw e;
		}
		return count;
	}

	private static ResultSetHandler<List<String>> stringListHandler(final String columnName) {
		return rs -> {
			List<String> values = new ArrayList<String>();
			while (rs.next()) {
				values.add(rs.getString(columnName));
			}
			return values;
		};
	}

	private static ResultSetHandler<List<Entity>> entityListHandler(final EntityMapper mapper) {
		return rs -> {
			List<Entity> entities = new ArrayList<Entity>();
			while (rs.next()) {
				entities.add(mapper.map(rs));
			}
			return entities;
		};
	}

	private static ResultSetHandler<HashMap<String, String>> stringMapHandler(final String keyColumnName,
			final String valueColumnName) {
		return rs -> {
			HashMap<String, String> values = new HashMap<String, String>();
			while (rs.next()) {
				values.put(rs.getString(keyColumnName), rs.getString(valueColumnName));
			}
			return values;
		};
	}

	private static ResultSetHandler<Integer> firstIntHandler() {
		return rs -> rs.next() ? rs.getInt(1) : 0;
	}

	private static Integer parseId(String runid, String name) {
		return IdParserUtil.parsePositiveInt(runid, name);
	}

	private static int executeUpdate(String sql, Object... params) {
		return DBAccess.update(sql, params);
	}

	private static Timestamp currentTimestamp() {
		return new Timestamp(System.currentTimeMillis());
	}

	private static Timestamp timestampOffset(int calendarField, int amount) {
		Calendar calendar = Calendar.getInstance();
		calendar.add(calendarField, amount);
		return new Timestamp(calendar.getTimeInMillis());
	}

	private static Timestamp timestampOffset(Timestamp baseTimestamp, int calendarField, int amount) {
		Calendar calendar = Calendar.getInstance();
		calendar.setTimeInMillis(baseTimestamp.getTime());
		calendar.add(calendarField, amount);
		return new Timestamp(calendar.getTimeInMillis());
	}

	private interface EntityMapper {
		Entity map(ResultSet rs) throws SQLException;
	}
	
	public static String createAutoCRSnowTicket(String jobname, String category, String type, String subtype, List<String> hostList, List<String> vmList,
			List<String> appList, List<String> dbList, String requester) throws Exception {
		
		List<String> total = new ArrayList<String>();
		if (hostList.size()>0) {
			total.addAll(hostList);
		}
		if (vmList.size()>0) {
			total.addAll(vmList);
		}
		if (appList.size()>0) {
			total.addAll(appList);
		}
		if (dbList.size()>0) {
			total.addAll(dbList);
		}
		String[] cis =  null;
		if (total.size() > 0) {
			cis = total.toArray(new String[total.size()]);
		}
		String actionPlan = "Each server from the list in CIs will be go through the Reparo Patching Workflow which will: " +
				"\n1.Ensure all VMs running on the HV are in healthy pools/clusters" +
				"\n2.There are no locked PaaS pools" +
				"\n3.Set SACHECK on production VMs" +
				"\n4.Disable members in LB" +
				"\n5.Stop VMs" +
				"\n6.Patch and Reboot the server" +
				"\n7.Ensure all VMs are running" +
				"\n8.Enable members in LB" +
				"\n9.Remove SACHECK on production VMs";
		String verPlan = "Verification is included in the Patching Workflow. Additionally, the operators will monitor the workflow and correct any issues.";
		String rollbackPlan = "In case of issues, the Patching Workflows will be paused/cancelled. Problematic packages on the server will be manually downgraded.";
		SnowClient sClient = SnowClient.getService();
		String tid = sClient.createCRTicket("Hypervisor patching - " + jobname + ". Job owner: " + requester, category, type, subtype, 4*3600, cis, actionPlan, verPlan, rollbackPlan, "Security updates", SnowClient.Environment.Production, "Reparo", null, requester, false, null);
		LOG.INFO(PatchingSharkJob.class, "[Result of create CR snow ticket] " + tid);
		return tid;
	}
	
	//Commenting Trace auto-CR logic
	/*public static String createAutoCRTicket(String user, String run, List<String> hostList, List<String> vmList,
			List<String> appList, List<String> dbList) throws Exception {
		
		StringBuilder desc = new StringBuilder();
		if (hostList.size()>0) {
			desc.append("Hosts that will be patched: " + hostList.toString()).append(".\n\n");
		}
		if (vmList.size()>0) {
			desc.append("VMs that will be impacted: " + vmList.toString()).append(".\n\n");
		}
		if (appList.size()>0) {
			desc.append("Application services that will be impacted: " + appList.toString()).append(".\n\n");
		}
		if (dbList.size()>0) {
			desc.append("DB clusters that will be impacted: " + dbList.toString()).append(".\n\n");
		}
		JSONObject values = new JSONObject();
		values.put("title", "OS Patching & Reboot on multiple hosts. [" + run + "]");
		values.put("type", "Reparo");
		values.put("subtype", "Patching");
		values.put("service_category", "C3 Support Request");
		values.put("site", "eBay");
		values.put("assigned_group", "C3");
		values.put("ebay_project", "Reparo");
		values.put("environment", "Production");
		values.put("change_action_plan", "Each Hypervisor from the list in site_components will be go through the Reparo Patching Workflow which will: " +
				"\n1.Ensure all VMs running on the HV are in healthy pools/clusters" +
				"\n2.There are no locked PaaS pools" +
				"\n3.Set SACHECK on production VMs" +
				"\n4.Disable members in LB" +
				"\n5.Stop VMs" +
				"\n6.Patch and Reboot the Hypervisor" +
				"\n7.Ensure all VMs are running" +
				"\n8.Enable members in LB" +
				"\n9.Remove SACHECK on production VMs");
		values.put("site_components", desc.toString());
		values.put("requester_login", user);
		values.put("requester_contact_info", PaasContext.getProperty("job.PatchingShark.cr.contact"));
		values.put("change_verification_plan", "Verification is included in the Patching Workflow. Additionally, the operators will monitor the patching workflow and correct any issues.");
		values.put("change_rollback_plan", "In case of issues, the Patching Workflows will be paused/cancelled. Manually downgrade any problematic packages on the HV.");
		String ticket = TraceAndSnowService.getService().createCRTicket(values, user);
		LOG.DEBUG(PatchingSharkJob.class, "[Result of create CR ticket] " + ticket);
		return ticket;
	}
	
	public static String updateAutoCRTicket(String ticketId) throws Exception {
		Map<String, String> values = new HashMap<String, String>();
		values.put("assignee", PaasContext.getProperty("trace.user"));
		values.put("changeimplementation_status", "ReadyToStart");
		values.put("modifiedBy", "reparo_cloud");
		String msg = TraceAndSnowService.getService().updateCRTicket(ticketId, values);
		LOG.DEBUG(PatchingSharkJob.class, "[Result of update CR ticket] " + msg);
		return msg;
	}
	
	public static String closeAutoCRTicket(String ticketId, String code) throws Exception {
		Map<String, String> values = new HashMap<String, String>();
		values.put("changeimplementation_status", "Complete");
		values.put("close_code", code);
		values.put("modifiedBy", "reparo_cloud");
		String msg = TraceAndSnowService.getService().updateCRTicket(ticketId, values);
		LOG.DEBUG(PatchingSharkJob.class, "[Result of update CR ticket] " + msg);
		return msg;
	}*/
	
	public void notifyCRE(String hvlist) throws Exception {
    	String emailTo = PaasContext.getProperty("ctx.mail.patch.notify.to");
    	String bcc = PaasContext.getProperty("ctx.mail.patch.notify.cc");
    	String subject = "Unhealthy hypervisors identified by PatchingShark";
    	String description = "The following C3 Hypervisors are found unhealthy according to the salt health_check api. They should be fixed to proceed with patching.";
    	EmailNotify.notifyUnhealthyC3HV(hvlist, emailTo, null, bcc, subject, description);
    }
	
}