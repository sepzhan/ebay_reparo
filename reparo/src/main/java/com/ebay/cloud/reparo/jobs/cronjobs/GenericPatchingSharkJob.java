package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import net.sf.json.JSONObject;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;


/**
 * GenericPatchingShark: Submit generic patching workflow jobs on all the hosts scheduled in DB
 * 
 */
public class GenericPatchingSharkJob extends CronJob implements SchedulerJob {
	private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	public static final String OWNER = "GenericPatchingSharkJob";
	
	public static void setScheduler(SchedulerManager scheduler) {
		s_scheduler = scheduler;
	}

	public Entity describe() {
		return DescribeUtils.describeJob(this.getClass().getSimpleName(),
				DescribeUtils.JOB_TYPE_SHARK, null, PaasContext.getProperty("job.GenericPatchingShark.describe"));
	}

	@Override
	public void execute(ExecutionContext ctx) throws JobException {
		PaasResponse r = new EntityResponse(JobsCronManager.JOB_GENERICPATCHINGSHARK, JobsCronManager.JOB_GENERICPATCHINGSHARK, null, null, null);
		r.setUser(OWNER);
		CronContext cronContext=null;
		LOG.INFO(this, "GenericPatchingSharkJob started.");
		try {
			if (!JobUtil.acquireLockForCronJob(r, JobsCronManager.JOB_GENERICPATCHINGSHARK)){
				return;
			}
			cronContext = new CronContext(ctx, s_scheduler);
			if (!isValid(ctx, cronContext, JobsCronManager.JOB_GENERICPATCHINGSHARK)) {
				LOG.WARN(this, "Generic Patching Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect.");
				return;
			}
		} catch (final Exception e) {
			throw new JobException("Failure initializing CronContext", e);
		}

		final JSONObject jsonResult = cronContext.getJsonResult();

		final long curTime = (new Date()).getTime() / 1000;
		jsonResult.put(JobConstants.START_TIME, curTime);
		String reason = "Missed the maintenance window due to high patching activity";
		
		try {
			MafDao.recordSharkTiming(OWNER);
			boolean canCreate = TraceAndSnowService.getService().isCreateTicketAllowed();
			if (canCreate) {
				LOG.INFO(this, "GenericPatchingSharkJob triggerPatching");
				triggerGenericPatching();
			} else {
				reason = "Site outage";
				LOG.INFO(GenericPatchingSharkJob.class, "Site outage in effect, generic patching shark will not trigger patching jobs in this run.");
			}
			rescheduleMissedGroups(reason);
			identifyCompletedGroups();
			revisitPausedJobs();
			refreshEbossVersions();
			
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "GenericPatchingSharkJob failed with the exception: " + ex.getMessage());
		}
		LOG.INFO(this, "GenericPatchingSharkJob completed.");
	}
	
	public void triggerGenericPatching() throws Exception {
		List<Entity> groups = PatchingDao.getPatchingGroups("generic_scheduled", PaasContext.getIntProperty("patching.pick.generic.hosts.window", 5));
		for (Entity group : groups) {
			String groupid = group.get("groupid");
			String runid = group.get("runid");
			Entity run = PatchingDao.getRunDetails(runid);
			
			//auto-cancel groups and hosts per group if fail-threshold is reached
			int failcount = PatchingDao.getFailedCountPerRun(runid);
			if (StringUtils.isNotBlank(run.get("maxfail")) && failcount >= Integer.parseInt(run.get("maxfail"))) {
				PatchingDao.cancelSchedule(runid);
				PatchingDao.disableGenericHosts(runid);
				//notify job owner
				notifyJobOwner(runid, run.get("pid"), run.get("name"), run.get("user"), run.get("maxfail"));
				continue;
			} else {
				List<Entity> efqdnList = PatchingDao.getFqdnPerGroup(groupid);
				List<String> appList = new ArrayList<String>();
				List<String> fqdns = new ArrayList<String>();
				for (Entity efqdn : efqdnList) {
					Entity appInfo = StateServer.getInstance().getHostAppInfo(efqdn.get("fqdn"));
					fqdns.add(efqdn.get("fqdn"));
					if (appInfo != null) {
						appList.add(appInfo.get("odbMoName"));
					}
				}
				//create CR in SNOW
				String crCategory = "System Administration";
				String crType = "OS Maintenance";
				String crSubtype = "Patching";
				String transid = null;
				String ticketid = null;
				transid = createAutoCRSnowTicket(run.get("name"), crCategory, crType, crSubtype, fqdns, appList, run.get("user"));
				SnowClient sClient = SnowClient.getService();
				sClient.updateCRStatus(transid, Status.Implement.name, null);
				Thread.sleep(20000);
				org.codehaus.jettison.json.JSONObject st = sClient.checkCRTicketStatus(transid);
				if (st!=null) {
					ticketid = st.getString("number");
				}
				PatchingDao.updateGroupStatus(groupid, transid, ticketid, "generic_triggered");
				
				for (Entity efqdn : efqdnList) {
					String fqdn = efqdn.get("fqdn");
					try {
						boolean reboot = true;
						if (StringUtils.equals(efqdn.get("reboot_required"), "0")) {
							reboot = false;
						}
						PaasResponse p = new PaasResponse("Patching", fqdn, null, null, null);
						p.setUser(OWNER);
						JobsManager.getInstance().patchHost(p, fqdn, reboot, efqdn.get("patch_options"));
						PatchingDao.updateNodeStatus(fqdn, "inprogress", p.getId());
						Thread.sleep(2000);
					} catch (Exception e) {
						LOG.INFO(GenericPatchingSharkJob.class, "Exception triggering PatchingJob on host: " + fqdn);
					}
				}
			}
		}
	}

	private void notifyJobOwner(String runid, String profileid, String profileName, String user, String threshold) throws Exception {
		Entity eprofile = PatchingDao.getProfileDetails(profileid);
		String emailTo = user + PaasContext.getProperty("ctx.mail.signature");
		if (!StringUtils.isBlank(eprofile.get("user"))) {
			if (!emailTo.contains(eprofile.get("user"))) {
				emailTo += ",";
				emailTo += eprofile.get("user") + PaasContext.getProperty("ctx.mail.signature");
			}
		}
		if (!StringUtils.isBlank(eprofile.get("allowedUsers"))) {
			for (String eid : eprofile.get("allowedUsers").split("[\\s,]+")) {
				if (!emailTo.contains(eid)) {
					emailTo += ",";
					emailTo += eid + PaasContext.getProperty("ctx.mail.signature");
				}
			}
		}
		
		String cc = PaasContext.getProperty("ctx.mail.patch.approval.notify.to");
		String subject = "Patching Job Cancel Notification";
		String description = "The patching job listed below was auto-canceled due to " + threshold + " failed hosts. A job is auto-canceled as a safeguard "
								+ "when the number of failed hosts reaches a threshold number set during the scheduling of the patching job.";
		EmailNotify.notifyJobCancel(runid, profileid, profileName, emailTo, cc, subject, description);
	}
	
	public void identifyCompletedGroups() throws Exception {
		List<Entity> groupsTriggered = PatchingDao.getTriggeredGroups("generic_triggered");
		SnowClient sClient = SnowClient.getService();
		for (Entity group : groupsTriggered) {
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
			List<Entity> fqdnList = PatchingDao.getTriggeredFqdn(groupid);
			if (isGroupCompleted(fqdnList)) {
				sClient.updateCRStatus(transid, Status.Closed.name, "Successful");
				PatchingDao.updateGroupStatus(groupid, transid, cr, "completed");
			}
		}
	}
	
	public void rescheduleMissedGroups(String reason) throws Exception {
		List<String> groupsMissed = PatchingDao.getMissedGroups("generic_scheduled");
		for(String group : groupsMissed) {
			List<String> fqdnList = PatchingDao.getHostsPerGroup(group, "Generic");
			for (String fqdn : fqdnList) {
				PatchingDao.rescheduleNode(fqdn, "canceled", null, reason);
			}
			PatchingDao.updateGroupStatus(group, null, null, "canceled");
		}
	}

	public boolean isGroupCompleted(List<Entity> fqdnList) throws Exception {
		int completed = 0;
		for (Entity efqdn : fqdnList) {
			try {
				String jobid = efqdn.get("jobid");
				//replacing isJobDoneSuccessfully() with isJobDone() to count both successful and failed as completed jobs
				if (JobsManager.getInstance().isJobDone(jobid)) {
					completed++;
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Exception checking if job is completed: " + efqdn.get("jobid"));
				continue;
			}
		}
		if (completed == fqdnList.size()) {
			return true;
		}
		return false;
	}
	
	public void revisitPausedJobs() throws Exception {
		List<Entity> pausedList = PatchingDao.getPausedJobs("Generic");
		for (Entity e : pausedList) {
			try {
				String fqdn = e.get("fqdn");
				String jobid = e.get("jobid");
				String dateModified = e.get("date_modified");
				
				Date dmodified = null;
				Date todate = null;
				SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				if (!StringUtils.isBlank(dateModified)) {
					dmodified = formatter.parse(dateModified);
				} 
				Calendar nowDate = Calendar.getInstance();
				nowDate.add(Calendar.HOUR_OF_DAY, -24);
				Date d = nowDate.getTime();
				todate = formatter.parse(formatter.format(d));
				
				EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
				
				if (dmodified.before(todate)) {
					// Cancel the job and change host status to deleted, if the host is already deleted or still not pingable
					if (ipResult == null || ipResult.getTotalNum() == 0) {
						LOG.INFO(this, "Cannot find host: "+ fqdn + " in CMS.");
						JobsResponse r = new JobsResponse("jobCancel", jobid, null, null, null);
						r.setUser(OWNER);
						JobsManager.getInstance().cancel(r);
						PatchingDao.rescheduleNode(fqdn, "deleted", jobid, null);
					} else if (!NetworkUtil.ping(fqdn, 1)) {
						LOG.INFO(this, "Host: "+ fqdn + " is still not pingable after 24h.");
						JobsResponse r = new JobsResponse("jobCancel", jobid, null, null, null);
						r.setUser(OWNER);
						JobsManager.getInstance().cancel(r);
						PatchingDao.rescheduleNode(fqdn, "canceled", jobid, null);
					}
				} else {
					// Cancel the job and change host status to deleted, if the host is already deleted
					if (ipResult == null || ipResult.getTotalNum() == 0) {
						LOG.INFO(this, "Cannot find host: "+ fqdn + " in CMS.");
						JobsResponse r = new JobsResponse("jobCancel", jobid, null, null, null);
						r.setUser(OWNER);
						JobsManager.getInstance().cancel(r);
						PatchingDao.rescheduleNode(fqdn, "deleted", jobid, null);
					} else if (NetworkUtil.ping(fqdn, 1)) {
						// VI check
						String ip = ipResult.getFirst().getName();
						boolean viEligible = StateServer.getInstance().isViEligible(ip);
						boolean viPassed = false;
						if (viEligible) {
							viPassed = ProctorManager.getInstance().checkPaasVmValiateInternals(fqdn);
							if (viPassed) {
								LOG.INFO(this, "VI check passed for fqdn: "+ fqdn);
								boolean setTraffic = ProctorManager.getInstance().setPaasVmTraffic(fqdn, "Enabled");
								if (setTraffic) {
									LOG.INFO(this, "Enabled traffic successfully on r1 VM: " + fqdn);
								} else {
									LOG.INFO(this, "Failed to enable traffic on r1 VM: " + fqdn);
								}
							} else {
								LOG.INFO(this, "VI check failed for fqdn: "+ fqdn);
							}
						}
						if (!viEligible || (viEligible && viPassed)) {
							JobsResponse r = new JobsResponse("jobResume", jobid, null, null, null);
							r.setUser(OWNER);
							JobsManager.getInstance().resume(r);
							LOG.INFO(this, "Resumed the patching job as fqdn: "+ fqdn + " is found pingable.");
						} else {
							JobsResponse r = new JobsResponse("jobCancel", jobid, null, null, null);
							r.setUser(OWNER);
							JobsManager.getInstance().cancel(r);
							PatchingDao.rescheduleNode(fqdn, "canceled", jobid, null);
						}
					}
				}
			} catch (Exception ex) {
				LOG.INFO(PatchingSharkJob.class, "Exception canceling job for host: " + e.get("fqdn"));
				continue;
			}
		}
	}
	
	public void refreshEbossVersions() throws Exception {
		HashMap<String, String> eversions = PatchingDao.getEbossVersions();
		List<String> oslist = PaasContext.getListProperty("eboss.version.os");
		ProctorManager pm = ProctorManager.getInstance();
		for (String os : oslist) {
			String version = pm.getLatestEbossRelease(os);
			if (StringUtils.isNotBlank(version) && !StringUtils.equals(eversions.get(os), version)) {
				if (PatchingDao.osExists(os)) {
					PatchingDao.updateEbossVersion(os, version);
				} else {
					PatchingDao.insertEbossVersion(os, version);
				}
			}
		}
	}
	
	public static String createAutoCRSnowTicket(String jobname, String category, String type, String subtype, List<String> hostList, List<String> appList, String requester) throws Exception {
		
		List<String> total = new ArrayList<String>();
		if (hostList.size()>0) {
			total.addAll(hostList);
		}
		if (appList.size()>0) {
			total.addAll(appList);
		}
		String[] cis =  null;
		if (total.size() > 0) {
			cis = total.toArray(new String[total.size()]);
		}
		String actionPlan = "Each host from the list in CIs will be go through the Reparo Patching Workflow which will: " +
				"\n1.Ensure it is in a healthy pool/cluster" +
				"\n2.The PaaS pool (if any) is not locked by any other resource" +
				"\n3.Set SACHECK on production VM" +
				"\n4.Disable member in LB" +
				"\n5.Patch and Reboot the host" +
				"\n6.Ensure the host is running" +
				"\n7.Enable member in LB" +
				"\n8.Remove SACHECK on production VM";
		String verPlan = "Verification is included in the Patching Workflow. Additionally, the operators will monitor the workflow and correct any issues.";
		String rollbackPlan = "In case of issues, the Patching Workflows will be paused/cancelled. Problematic packages on the host will be manually downgraded.";
		SnowClient sClient = SnowClient.getService();
		String tid = sClient.createCRTicket("Generic Patching - " + jobname + ". Job owner: " + requester, category, type, subtype, 4*3600, cis, actionPlan, verPlan, rollbackPlan, "Security updates", SnowClient.Environment.Production, "Reparo", null, requester, false, null);
		LOG.DEBUG(MAFSharkJob.class, "[Result of create CR snow ticket] " + tid);
		return tid;
	}
	
	//Commenting Trace auto-CR logic
	/*public static String createAutoCRTicket(String user, String run, List<String> hostList, List<String> appList) throws Exception {
		
		StringBuilder desc = new StringBuilder();
		if (hostList.size()>0) {
			desc.append("Hosts that will be patched: " + hostList.toString()).append(".\n\n");
		}
		if (appList.size()>0) {
			desc.append("Application services that will be impacted: " + appList.toString()).append(".\n\n");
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
		values.put("change_action_plan", "Each host from the list in site_components will go through the Reparo Patching Workflow which will: " +
				"\n1.Ensure it is in a healthy pools/cluster" +
				"\n2.The PaaS pool (if any) is not locked by any other resource" +
				"\n3.Set SACHECK on production VM" +
				"\n4.Disable member in LB" +
				"\n5.Patch and Reboot the host" +
				"\n7.Ensure the host is running" +
				"\n8.Enable member in LB" +
				"\n9.Remove SACHECK on production VM");
		values.put("site_components", desc.toString());
		values.put("requester_login", user);
		values.put("requester_contact_info", PaasContext.getProperty("job.PatchingShark.cr.contact"));
		values.put("change_verification_plan", "Verification is included in the Patching Workflow. Additionally, the operators will monitor the patching workflow and correct any issues.");
		values.put("change_rollback_plan", "In case of issues, the Patching Workflows will be paused/cancelled. Manually downgrade any problematic packages on the host.");
		String ticket = TraceAndSnowService.getService().createCRTicket(values, user);
		LOG.DEBUG(GenericPatchingSharkJob.class, "[Result of create CR ticket] " + ticket);
		return ticket;
	}
	
	public static String updateAutoCRTicket(String ticketId) throws Exception {
		Map<String, String> values = new HashMap<String, String>();
		values.put("assignee", PaasContext.getProperty("trace.user"));
		values.put("changeimplementation_status", "ReadyToStart");
		values.put("modifiedBy", "reparo_cloud");
		String msg = TraceAndSnowService.getService().updateCRTicket(ticketId, values);
		LOG.DEBUG(GenericPatchingSharkJob.class, "[Result of update CR ticket] " + msg);
		return msg;
	}
	
	public static String closeAutoCRTicket(String ticketId) throws Exception {
		Map<String, String> values = new HashMap<String, String>();
		values.put("changeimplementation_status", "Complete");
		values.put("close_code", "Completed as Planned");
		values.put("modifiedBy", "reparo_cloud");
		String msg = TraceAndSnowService.getService().updateCRTicket(ticketId, values);
		LOG.DEBUG(GenericPatchingSharkJob.class, "[Result of update CR ticket] " + msg);
		return msg;
	}*/
	
}