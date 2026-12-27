package com.ebay.cloud.reparo.jobs.maf.sharkactions;

import net.sf.json.JSONObject;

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
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang.StringUtils;

public class MarkupNudataTask {

	private static final RollingTimer Task = RollingTimer.getTimer("JobsManager.MarkupNudataTask",
			"Execute MAF MarkupNudataTask Task");

	public static Entity describe() {
		return DescribeUtils.describeStage("MarkupNudataTask", Entity.JOB_SERVICE,
				"Execute MAF MarkupNudataTask Task.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		JSONObject jsonResult = ctx.getJsonResult();
		JSONObject jsonInput = ctx.getJsonInput();
		
		try {
			rt.start();
			jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_MARKUP_NUDATA);
			jsonResult.put(JobConstants.ID, jsonInput.getString(JobConstants.ID));
			ctx.setResult(jsonResult);
			
			List<String> jobs = MafDao.getCompletedNudataJobs();
			List<Entity> markupJobs = MafDao.getNudataMarkupJobs();
			
			if (jobs.size() > 0 ) {
				for (String jobid : jobs) {
					String msg = null;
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
							msg = "Nudata nodes are not in the same rack";
							LOG.ERROR(this, "Failed to submit nudata markup for " + jobid + ". " + msg);
							//notify nudata team
							String to = PaasContext.getProperty("ctx.mail.maf.nudata.notify.to", "xioyou@ebay.com,qiuyliu@ebay.com");
							String cc = PaasContext.getProperty("ctx.mail.maf.notify.to");
							String subject = "Nudata Markup Failure Notification";
							String description = "MAF planned maintenance completed, but markup request failed for MAF job: " + jobid + ". " + msg;
							EmailNotify.notifyNudataMarkupFailure(subject, description, to, cc);
						} else {
							/*ProctorManager pm = ProctorManager.getInstance();
							String rackid = racks.get(0);
							String az = StateServerUtil.getDataCenter(rackid);
							String ndjobid = pm.submitNudataActionByRack("markdown", az, rackid);
							if (ndjobid != null) {
								ndJobs.add(ndjobid);
							} else {
								LOG.ERROR(this, "Failed to submit nudata markup for " + jobid);
								cancel = true;
							}*/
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
										String description = "MAF planned maintenance completed, but markup request failed for MAF job: " + jobid + 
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
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Submitted markup for MAF-Nudata job: " + jobid);
					} else {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Markup call failed for MAF-Nudata job: " + jobid + ". Notified Nudata team.");
						MafDao.updateNudataJobStatus(jobid, "markup_failed");
					}
				}
			}
			
			if (markupJobs.size() > 0) {
				ProctorManager pm = ProctorManager.getInstance();
				for (Entity ejob : markupJobs) {
					String msg = null;
					String ndstatus = null;
					boolean fail = false;
					String jobid = ejob.get("jid");
					String ndjList = ejob.get("ndjid");
					String ts = ejob.get("ts");
					
					Date dts = null;
					Date todate = null;
					SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
					if (!StringUtils.isBlank(ts)) {
						dts = formatter.parse(ts);
					}
					Calendar nowDate = Calendar.getInstance();
					nowDate.add(Calendar.HOUR_OF_DAY, -2);
					Date d = nowDate.getTime();
					todate = formatter.parse(formatter.format(d));

					//check status
					for (String ndjid : ndjList.split("[\\s,]+")) {
						String status = pm.getNudataJobStatus(ndjid);
						if (!StringUtils.equalsIgnoreCase(status, "Finished")) {
							msg = "Nudata markup job " + ndjid + " status: " + status;
							if (StringUtils.equalsIgnoreCase(status, "Failed")) {
								ndstatus = "markup_failed";
							} else if (StringUtils.equalsIgnoreCase(status, "Processing")) {
								ndstatus = "markup_inprogress";
							}
							fail = true;
							break;
						}
					}
					if (fail) {
						if (StringUtils.equalsIgnoreCase(ndstatus, "markup_failed")) {
							MafDao.updateNudataJobStatus(jobid, ndstatus);
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Markup failed for MAF-Nudata job: " + jobid);
						} else {
							if (dts.before(todate)) {
								MafDao.updateNudataJobStatus(jobid, "markup_timeout");
								ctx.changeJobData(JobStatusEnum.EXECUTING, "Markup timed out for MAF-Nudata job: " + jobid);
							}
						}
						//++++ send email to nudata team
					} else {
						MafDao.updateNudataJobStatus(jobid, "markup_completed");
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Markup completed for MAF-Nudata job: " + jobid);
					}
				}
			}
			
			return true;
            
        } catch (Exception xe) {
            String msg = "Exception submitting nudata markup calls.";
            LOG.ERROR(this, xe, msg);
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, xe, msg);
            return false;
        } finally {
            rt.stop();
        }
    }
	
}
