package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ebay.cloud.reparo.api.MAF;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.tess.TessClusterInfoDBAccess;
import com.ebay.cloud.reparo.bm.management.tess.TessComputeNode;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.delos.DelosManager;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.jobs.cronjobs.MAFSharkJob;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowClient.Status;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

public class CloseCRsTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.CloseCRsTask",
			"Execute MAF CloseCRsTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("CloseCRsTask", Entity.TRACE_SERVICE,
				"Execute MAF CloseCRsTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_CLOSE_CR_TICKETS);
			ctx.setResult(jsonResult);
			List<Entity> groupsTriggered = MafDao.getTriggeredGroups();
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
					List<Entity> hostList = MafDao.getTriggeredHosts(groupid);
					if (pollGroupStatus(hostList)) {
						sClient.updateCRStatus(transid, Status.Closed.name, "Successful");
						MafDao.updateGroupStatus(groupid, transid, cr, "completed");
					}
				} catch (Exception e) {
					LOG.ERROR(CloseCRsTask.class, e, "Exception checking group status and updating CR: " + group.get("groupid"));
				}
			}
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Closed CRs for all completed maintenance groups.");
			
			pollJobStatus(ctx);
			autoRollback(ctx);
			
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception closing CRs for all completed maintenance groups.";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
	public boolean pollGroupStatus(List<Entity> fqdnList) throws Exception {
		boolean success = false;
		int done = 0;
		for (Entity efqdn : fqdnList) {
			String asset = efqdn.get("asset");
			String jobid = efqdn.get("jobid");
			if (JobsManager.getInstance().isJobDone(jobid)) {
				done++;
			}
		}
		if (done == fqdnList.size()) {
			success = true;
		}
		return success;
	}

	static String getAutoCancelReason(boolean siteOutage, String scheduleStart, long currentTimeMillis) {
		if (siteOutage) {
			return "Site outage";
		}
		try {
			if (StringUtils.isNotBlank(scheduleStart) && Long.parseLong(scheduleStart) < currentTimeMillis) {
				return "MAF job was scheduled with a start time that has already passed";
			}
		} catch (NumberFormatException e) {
			LOG.WARN(CloseCRsTask.class, "Invalid MAF schedule start time: " + scheduleStart);
		}
		return "Reparo job scheduler outage";
	}
	
	public void pollJobStatus(JobContext ctx) throws Exception {
		//get all maf jobs with status is null or status in scheduled/inprogress from last 14d
		List<Entity> jobs = MafDao.getRecentMafJobs();
		for (Entity eJob : jobs) {
			String jobid = eJob.get("jid");
			String decomType = eJob.get("decom_type");
			String ndJid = eJob.get("ndjid");
			String scheduleStart = eJob.get("schedule_start");
			
			String jstatus = null;
			String reason = null;
			HashMap<String, String> groups = MafDao.getJobGroups(jobid);
			for (Map.Entry<String, String> group : groups.entrySet()) {
				String sid = group.getKey();
				String sstatus = group.getValue();
				if (StringUtils.equalsIgnoreCase(sstatus, "scheduled") || 
						StringUtils.equalsIgnoreCase(sstatus, "validated")) {
					jstatus = "scheduled";
					break;
				} else if (StringUtils.equalsIgnoreCase(sstatus, "triggered")) {
					jstatus = "inprogress";
					break;
				} else if (StringUtils.equalsIgnoreCase(sstatus, "completed")) {
					jstatus = "completed";
				} else if (StringUtils.equalsIgnoreCase(sstatus, "rescheduled")) {
					jstatus = "autocanceled";
					reason = getAutoCancelReason(PaasContext.isSiteOutage(), scheduleStart,
							System.currentTimeMillis());
				} else if (StringUtils.equalsIgnoreCase(sstatus, "canceled")) {
					jstatus = "autocanceled";
					reason = "No enabled nodes found";
				}
			}
			//update job status accordingly
			Timestamp due = null;
			if (!StringUtils.equalsIgnoreCase(jstatus, "autocanceled")) {
				reason = null;
			} else {
				if (StringUtils.isNotBlank(decomType)) {
					Calendar c = Calendar.getInstance();
					c.add(Calendar.HOUR_OF_DAY, 24);
					Date modifiedDate = c.getTime();
					due = new java.sql.Timestamp(modifiedDate.getTime());
				} else if (StringUtils.isNotBlank(ndJid)) {
					Calendar c = Calendar.getInstance();
					c.add(Calendar.HOUR_OF_DAY, 2);
					Date modifiedDate = c.getTime();
					due = new java.sql.Timestamp(modifiedDate.getTime());
				}
			}
			MafDao.cancelJob(jobid, jstatus, reason, due);
			ctx.changeJobData(JobStatusEnum.EXECUTING, "Updated job status to " + jstatus + " for MAF job " + jobid);
		}
	}
	
	public void autoRollback(JobContext ctx) throws Exception {
		//get all maf jobs whose rollback_due_date is not null
		List<Entity> jobs = MafDao.getJobsToRollback();
		if (jobs.size() > 0) {
			for (Entity eJob : jobs) {
				String jobid = eJob.get("jid");
				String status = eJob.get("status");
				String decomType = eJob.get("decom_type");
				String ndJid = eJob.get("ndjid");
				String dueDateStr = eJob.get("duedate");
				
				SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				Date dueDate = formatter.parse(dueDateStr);
				
				Calendar nowDate = Calendar.getInstance();
				Date d = nowDate.getTime();
				Date todate = formatter.parse(formatter.format(d));
				
				if (dueDate.before(todate)) {
					if (StringUtils.isNotBlank(decomType)) {
						//not scheduled/inprogress/completed
						if (StringUtils.equalsIgnoreCase(status, "autocanceled")) {
							List<String> recomList = MafDao.getUnrecommedAssets(jobid);
							String message = "";
							if (recomList.size() > 0) {
								DelosManager delos = DelosManager.getInstance();
								String[] assetArr =  recomList.toArray(new String[recomList.size()]);
								Entity dres = delos.execute("recom", jobid, ctx.getJobStateData().getOwner(), "found by shark exceeded 24h", assetArr);
								if (dres.contains("success") && StringUtils.equalsIgnoreCase(dres.get("success"), "true")) {
									for (String assetid : recomList) {
										MafDao.updateRecomStatusOfOrphaned(assetid);
									}
									message = "Auto-cancel exceeded 24h, auto-recom triggered for MAF job " + jobid + ": " + recomList;
								} else {
									//notify hadoop team
									String to = PaasContext.getProperty("ctx.mail.maf.hadoop.notify.to", "DL-eBay-Hadoop-Services-Alerts@ebay.com");
									String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
									String subject = "Hadoop Recom Failure Notification";
									String description = "MAF planned maintenance was autocanceled 24h ago, auto-recom request failed for MAF job " + jobid + ": " + recomList + ". Reason: " + (dres.contains("message") ? dres.get("message") : "");
									EmailNotify.notifyHadoopRecomFailure(subject, description, to, cc);
									message = "Auto-cancel exceeded 24h, auto-recom failed for MAF job " + jobid + ": " + recomList + ": " + (dres.contains("message") ? dres.get("message") : "") + ". Notified Hadoop team.";
								}
								ctx.changeJobData(JobStatusEnum.EXECUTING, message);
							} else {
								LOG.INFO(this, "There are no Hadoop nodes to be auto-recommed in MAF job: " + jobid);
							}
						}
					} 
					if (StringUtils.isNotBlank(ndJid)) {
						if (StringUtils.equalsIgnoreCase(status, "autocanceled")) {
							HashMap<String, String> assets = MafDao.getAssetFqdnsOfType(jobid, "TessNode", "0");
							List<String> racks = new ArrayList<String>();
							HashMap<String, List<String>> azClusterAssets = new HashMap<String, List<String>>();
							List<String> ndJobs = new ArrayList<String>();
							for (Map.Entry<String, String> entry : assets.entrySet()) {
								String assetid = entry.getKey();
								String fqdn = entry.getValue();
								String dedicated = null;
								String az = null;
								String cluster = null;
								try {
									TessComputeNode tci = TessClusterInfoDBAccess.getClusterByAsset(assetid);
									dedicated = tci.getDedicated();							
									if (StringUtils.equalsIgnoreCase(dedicated, "Nudata")) {
										String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
										if (!racks.contains(rack)) {
											racks.add(rack);
										}
										
										az = tci.getAz();
										if (az.startsWith("slc")) {
											az = "SLC";
										} else if (az.startsWith("lvs")) {
											az = "LVS";
										} else if (az.startsWith("rno")) {
											az = "RNO";
										} else {
											LOG.INFO(this, "Nudata asset from az: " + az + " is ignored");
											continue;
										}
										cluster = tci.getCluster();
										String key = az+"|"+cluster;
										if (azClusterAssets.containsKey(key)) {
											List<String> ndAssets = azClusterAssets.get(key);
											ndAssets.add(fqdn);
											azClusterAssets.put(key, ndAssets);
										} else {
											List<String> ndAssets = new ArrayList<String>();
											ndAssets.add(fqdn);
											azClusterAssets.put(key, ndAssets);
										}
									}
								} catch (Exception e) {
									LOG.ERROR(MAF.class, e, "Dedicated is null from DB for: " + assetid);
								}
							}
							if (racks.size() > 0) {
								LOG.INFO(this, jobid + " has nudata nodes");
								if (racks.size() > 1) {
									ctx.changeJobData(JobStatusEnum.EXECUTING, "Auto-cancel exceeded 2h, auto-markup failed for " + jobid + ". Nudata nodes are not in the same rack. Notified Nudata team.");
									//notify nudata team
									String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
									String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
									String subject = "Nudata Markup Failure Notification";
									String description = "MAF planned maintenance was autocanceled 2h ago, auto-markup request failed for MAF job: " + jobid + 
											". Nudata nodes are not in the same rack.";
									EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
								} else {
									if (azClusterAssets.size() > 0) {
										LOG.INFO(this, "Nudata assets identified in MAF job " + jobid + ": " + azClusterAssets.toString());
										ProctorManager pm = ProctorManager.getInstance();
										for (Map.Entry<String, List<String>> entry : azClusterAssets.entrySet()) {
											String key = entry.getKey();
											String[] nug = key.split("\\|");
											String az = nug[0];
											String cluster = nug[1];
											List<String> alist = entry.getValue();
											String str = alist.toString();
											String fqdns = str.substring(1, str.length() - 1).replaceAll("\\s", "");
											
											Entity ne = pm.submitNudataActionByCluster("markup", az, cluster, fqdns);
											String ndjobid = null;
											if (ne.contains("njid")) {
												ndjobid = ne.get("njid");
											}
											if (ndjobid != null) {
												ndJobs.add(ndjobid);
											} else {
												String emsg = null;
												if (ne.contains("errormsg")) {
													emsg = ne.get("errormsg");
												}
												LOG.ERROR(this, "Failed to submit nudata markup for " + jobid + ", errormsg: " + emsg);
												//notify nudata team
												String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
												String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
												String subject = "Nudata Markup Failure Notification";
												String description = "MAF planned maintenance was autocanceled 2h ago, auto-markup request failed for MAF job: " + jobid + 
														". AZ: " + az + ", Cluster: " + cluster + ", Fqdns: " + alist + ". Error message from Nudata: " + emsg;
												EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
											}
										}					
									}
								}
							} 
							if (ndJobs.size() > 0) {
								String jobStr = ndJobs.toString();
								String ndjid = jobStr.substring(1, jobStr.length() - 1);
								MafDao.recordNudataMarkupJob(jobid, ndjid);
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Auto-cancel exceeded 2h, auto-markup triggered for MAF-Nudata job: " + jobid);
							} else {
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Auto-cancel exceeded 2h, auto-markup failed for MAF-Nudata job: " + jobid + ". Notified Nudata team.");
								MafDao.updateNudataJobStatus(jobid, "markup_failed");
							}	
						}
					}
					MafDao.clearJobRollbackDueDate(jobid);
					ctx.changeJobData(JobStatusEnum.EXECUTING, "Cleared rollback_due_date for MAF job " + jobid);
				}
				
				
			}
		}	
	}
	
}
