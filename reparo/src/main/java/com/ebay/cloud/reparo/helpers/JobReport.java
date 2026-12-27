package com.ebay.cloud.reparo.helpers;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.MessagingIndex;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.cronjobs.BreakfixSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.DiscoverySharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.FaultyAssetsSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.FixNodeLomSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.IndexSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.WarmCacheAssetStatsSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.MessagingSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.PruneQrtzDataJob;
import com.ebay.cloud.reparo.jobs.cronjobs.TicketsSharkJob;
import com.ebay.cloud.reparo.messaging.MessagingUtil;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Job Report:  Generate a report template for jobs in last month
 */
public class JobReport {

    private static final String[] METRIC_BASE = { "completed", "errored", "subsystemerrored", "cancelled", "running" };
    private static final String[] METRIC_AREAS = { "", "7", "Month", "All" };

    private boolean m_recent;
    private Calendar m_now;
    private Calendar m_start;
    private Calendar m_year;
    private Calendar m_week;
    private Calendar m_yesterday;
    private final String m_source;
    private final String m_id;
    private final Entity m_report;
    private final boolean m_nocron;
    
    public JobReport(final String source, final String id, boolean nocron) {
        m_now = Calendar.getInstance();
        m_start = (Calendar)m_now.clone();
        m_start.add(Calendar.DATE, -30);
        m_week = (Calendar)m_now.clone();
        m_week.add(Calendar.DATE, -7);
        m_yesterday = (Calendar)m_now.clone();
        m_yesterday.add(Calendar.DATE, -1);
        m_report = new Entity(Entity.JOB_SERVICE, "jobreport", (id == null ? "all" : id));
        m_source = source;
        m_id = id;
        m_year = (Calendar)m_now.clone();
        m_year.add(Calendar.DATE, -365);
        m_recent = false;
        m_nocron = nocron;
    }

    public Entity getReport() {
        return m_report;
    }

    public boolean hasRecent() {
        return m_recent;
    }
    
    public EntityResult reclamationReport(String filter, boolean removeDups) {
        if (!IndexManager.getInstance().hasIndex(m_source, IndexManager.MESSAGING_INDEX)) {
            return null;
        }
        MessagingIndex mindex = (MessagingIndex)IndexManager.getInstance().getIndex(m_source,
            IndexManager.MESSAGING_INDEX);
        List<Entity> allMessList = mindex.getList();
        EntityResult jobsResult;
        jobsResult = mindex.find("Job", 0, allMessList.size());
        List<Entity> jobEntity = new ArrayList<Entity>();
        Map<String, String> indexed = new HashMap<String, String>();
        for (Entity message : jobsResult.getResult()) {               
                Entity detail = MessagingUtil.buildJobDetailFromMessage(message);
                if (detail != null) {
                   if (removeDups) {
                       if (StringUtils.isBlank(detail.get("target")) || 
                            indexed.containsKey(detail.get("target"))) {
                           continue;
                       }
                       indexed.put(detail.get("target"), detail.get("target")); 
                   }         
                   jobEntity.add(detail);
                }  
        }
        jobsResult = new EntityResult(jobEntity);
        jobsResult = jobsResult.applyFilter(filter, false);
        return jobsResult;
    }
    
    public void buildReport(String filter) {
    	
    	if (!IndexManager.getInstance().hasIndex(m_source,
            IndexManager.MESSAGING_INDEX)) {
            return;
        }

        MessagingIndex mindex = (MessagingIndex)IndexManager.getInstance().getIndex(m_source,
            IndexManager.MESSAGING_INDEX);
    	
        List<Entity> allMessList = mindex.getList();
        EntityResult filteredEntityResult;
        
        if (StringUtils.isBlank(filter)) {
        	filteredEntityResult = mindex.find("Job", 0, allMessList.size());
        }else {
        	filteredEntityResult = mindex.find(filter, 0, allMessList.size());
        }
    	
    	List<Entity> messageDetails = new ArrayList<Entity>();
    	for (Entity message : filteredEntityResult.getResult()) {
    		String dateInString = message.get("date");
    		SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    		Date date;
			try {
				date = sdf.parse(dateInString);
			} catch (ParseException e) {
				continue;
			}
			
    		if (date.after(m_year.getTime())) {
    			Entity detail = MessagingUtil.buildJobDetailFromMessage(message);
        		if (detail != null) {
        			messageDetails.add(detail);
                }
    		}
    	}
    	
    	List<String> jobnames = new ArrayList<String>();
        List<String> reasonnames = new ArrayList<String>();
        List<String> usernames = new ArrayList<String>();
        List<String> rrnames = new ArrayList<String>();
        Map<String, Integer> metrics = new HashMap<String, Integer>();
        Map<String, Integer> reasons = new HashMap<String, Integer>();
        Map<String, Integer> users = new HashMap<String, Integer>();
        Map<String, Integer> reservedResources = new HashMap<String, Integer>();
        for (String base : METRIC_BASE) {
            metrics.put(base, new Integer(0));
        }

        try {
            if (messageDetails != null && messageDetails.size() > 0) {
                LOG.DEBUG(this, "Job report found " + messageDetails.size() + " jobs.");
                for (Entity jobDetail : messageDetails) {
                    Calendar jcal = Calendar.getInstance();
                    jcal.setTime(DateUtil.parse(jobDetail.get("date")));
                    
                    boolean isRecent = jcal.after(m_yesterday);
                    boolean isWeek = jcal.after(m_week);
                    boolean isMonth = jcal.after(m_start);
                    if (isRecent) {
                        m_recent = true;
                    }

                    String username = jobDetail.get("jobOwner");
                    if (StringUtils.isBlank(username)) {
                        continue;
                    }
                    if (!usernames.contains(username)) {
                        usernames.add(username);
                    }
                    increment(users, 1, username, isRecent, isWeek, isMonth);

                    String reservedResource = jobDetail.get("reservedResource");
                    if (!StringUtils.isBlank(reservedResource)) {
                        if (!rrnames.contains(reservedResource)) {
                            rrnames.add(reservedResource);
                        }
                        increment(reservedResources, 1, reservedResource, 
                            isRecent, isWeek, isMonth);
                    }

                    String jobname = jobDetail.getName();
                    if (StringUtils.isBlank(jobname)) {
                        continue;
                    }
                    if (m_nocron &&
                        (JobsCronManager.OWNER.equals(username) ||
                         IndexSharkJob.OWNER.equals(username) ||
                         WarmCacheAssetStatsSharkJob.OWNER.equals(username) ||
                         TicketsSharkJob.OWNER.equals(username) ||
                         MessagingSharkJob.OWNER.equals(username) ||
                         BreakfixSharkJob.OWNER.equals(username) ||
                         FixNodeLomSharkJob.OWNER.equals(username) ||
                         FaultyAssetsSharkJob.OWNER.equals(username) ||
                         //LOMSharkJob.OWNER.equals(username) ||
                         //AppmonSharkJob.OWNER.equals(username) ||
                         //VMResetSharkJob.OWNER.equals(username) ||
                         //NovaResetSharkJob.OWNER.equals(username) ||
                         PruneQrtzDataJob.OWNER.equals(username) ||
                         //AltusSharkJob.OWNER.equals(username) ||
                         //AltusComplianceSharkJob.OWNER.equals(username) ||
                         DiscoverySharkJob.OWNER.equals(username))) {
                        // Ignore cron jobs from nightly cron.
                        continue;
                    }

                    increment(metrics, "total", isRecent, isWeek, isMonth, false);
                    if ("COMPLETED".equals(jobDetail.get("executionStatus"))) {
                        increment(metrics, "completed", isRecent, isWeek, isMonth, false);
                        increment(metrics, jobname, isRecent, isWeek, isMonth, false);
                        if (!jobnames.contains(jobname)) {
                            jobnames.add(jobname);
                        }
                    } else if ("ERROR".equals(jobDetail.get("executionStatus"))) {
                        increment(metrics, "errored", isRecent, isWeek, isMonth, false);
                        final String reason = jobDetail.get("reason");
                        if (!FaultReport.FAULT.STRATUSERROR.toString().equals(reason)) {
                            increment(metrics, "subsystemerrored", isRecent, isWeek, 
                                isMonth, false);
                        }
                        increment(metrics, jobname, isRecent, isWeek, isMonth, true);
                        if (!jobnames.contains(jobname)) {
                            jobnames.add(jobname);
                        }
                        incrementReason(reasons, reasonnames, 
                            isRecent, isWeek, isMonth, reason);
                    } else if ("CANCELLED".equals(jobDetail.get("executionStatus")) ||
                        "CANCEL_IN_PROGRESS".equals(jobDetail.get("executionStatus"))) {
                        increment(metrics, "cancelled", isRecent, isWeek, isMonth, false);
                    }
                }
            }
        } catch (final Exception e) {
            LOG.ERROR(this, e, "Job report unexpected exception occurred");
        }

        setPercent(metrics);
        for (String name : jobnames) {
            setJobPercent(metrics, name);
        }
        for (String name : reasonnames) {
            setReasons(metrics, reasons, name);
        }
        for (String name : usernames) {
            setMetrics(metrics, "user", users, name);
        }
        for (String name : rrnames) {
            setMetrics(metrics, "reservedResource", reservedResources, name);
        }

        m_report.set("startDate", DateUtil.day(m_now));
        String subject = "Reparo Job Report for " + DateUtil.day(m_yesterday);
        m_report.set("subject", subject);
        String msg = "Completed: " + metrics.get("completed") +
            " Errored: " + metrics.get("errored") +
            " Cancelled: " + metrics.get("cancelled") +
            " Running: " + metrics.get("running");
        m_report.set("message", msg);
    }

	public String getId() {
        return m_id;
    }

    private void increment(Map<String, Integer> metrics, String name,
        boolean isRecent, boolean isWeek, boolean isMonth, boolean error) {
        increment(metrics, 1, name, isRecent, isWeek, isMonth);
        if (error) {
            increment(metrics, 1, "errored" + name, isRecent, isWeek, isMonth);
        }
    }

    private void increment(Map<String, Integer> metrics, int amount, String name) {
        Integer val = metrics.get(name);
        if (val == null) {
            val = new Integer(0);
        }
        val += amount;
        metrics.put(name, val);
    }

    private void increment(Map<String, Integer> metrics, int amount, String name,
        boolean isRecent, boolean isWeek, boolean isMonth) {
        increment(metrics, amount, name + "All");
        if (isMonth) {
            increment(metrics, amount, name + "Month");
        }
        if (isWeek) {
            increment(metrics, amount, name + "7");
        }
        if (isRecent) {
            increment(metrics, amount, name);
        }
    }

    private void incrementReason(Map<String, Integer> reasons, 
        List<String> reasonnames, boolean isRecent, boolean isWeek, boolean isMonth, String reason) {
        if (StringUtils.isBlank(reason) || "null".equals(reason)) {
            reason = "";
        }
        if (!reasonnames.contains(reason)) {
            reasonnames.add(reason);
        }
        increment(reasons, 1, reason, isRecent, isWeek, isMonth);
    }

    private void setPercent(Map<String, Integer> metrics) {
        Entity data = new Entity(Entity.JOB_SERVICE, "jobs", (m_id == null ? "all" : m_id));
        m_report.addChild("jobs", data);
        for (String area : METRIC_AREAS) {
            int completed = 0;
            if (metrics.containsKey("completed" + area)) {
                completed = metrics.get("completed" + area);
            }
            int errored = 0;
            if (metrics.containsKey("errored" + area)) {
                errored = metrics.get("errored" + area);
            }
            int serrored = 0;
            if (metrics.containsKey("subsystemerrored" + area)) {
                serrored = metrics.get("subsystemerrored" + area);
            }
            data.set(area + "completed", Integer.toString(completed));
            data.set(area + "errored", Integer.toString(errored));
            data.set(area + "subsystemerrored", Integer.toString(serrored));
            if (completed + errored > 0) {
                data.set(area + "Percent", 
                    Integer.toString((int)((completed / (float)(errored + completed)) * 100)));
                data.set(area + "erroredPercent", 
                    Integer.toString((int)((errored / (float)(errored + completed)) * 100)));
                data.set(area + "subsystemerroredPercent", 
                    Integer.toString((int)((serrored / (float)(errored + completed)) * 100)));
                data.set(area + "Reliability", 
                		String.format("%.02f",((completed + serrored) / (float)(errored + completed)) * 100));
            } else {
                data.set(area + "Percent", "100");
                data.set(area + "erroredPercent", "0");
                data.set(area + "subsystemerroredPercent", "0");
                data.set(area + "Reliability", "100");
            }
        }
    }

    private void setJobPercent(Map<String, Integer> metrics, String jobname) {
        Entity data = new Entity(Entity.JOB_SERVICE, jobname, (m_id == null ? "all" : m_id));
        m_report.addChild(jobname, data);
        for (String area : METRIC_AREAS) {
            int jobs = 0;
            if (metrics.containsKey(jobname + area)) {
                jobs = metrics.get(jobname + area);
            }
            int errored = 0;
            if (metrics.containsKey("errored" + jobname + area)) {
                errored = metrics.get("errored" + jobname + area);
            }
            data.set(area + "jobs", Integer.toString(jobs));
            data.set(area + "completed", Integer.toString(jobs - errored));
            data.set(area + "errored", Integer.toString(errored));
            if (jobs == 0) {
                data.set(area + "Percent", "100");
            } else {
                data.set(area + "Percent", 
                    Integer.toString((int)(((jobs - errored) / (float)jobs) * 100)));
            }
            int total = 0;
            if (metrics.containsKey(jobname + "Duration" + area)) {
                total = metrics.get(jobname + "Duration" + area);
            }
            if (jobs > 0 && total > 0) {
                data.set(area + "Duration",
                    DateUtil.duration((long)(total/(float)jobs) * 1000));
            }
        }
    }

    private void setReasons(Map<String, Integer> metrics, 
        Map<String, Integer> reasons, String reason) {
        Entity data = new Entity(Entity.JOB_SERVICE, "failure", (m_id == null ? "all" : m_id));
        m_report.addChild(reason, data);
        for (String area : METRIC_AREAS) {
            int failures = 0;
            if (reasons.containsKey(reason + area)) {
                failures = reasons.get(reason + area);
            }
            int errored = 0;
            if (metrics.containsKey("errored" + area)) {
                errored = metrics.get("errored" + area);
            }
            data.set(area + "failed", Integer.toString(failures));
            if (failures == 0 || errored == 0) {
                data.set(area + "Percent", "0");
            } else {
                data.set(area + "Percent", 
                    Integer.toString((int)((failures / (float)errored) * 100)));
            }
        }
    }

    private void setMetrics(Map<String, Integer> metrics, String type,
        Map<String, Integer> map, String name) {
        Entity data = new Entity(Entity.JOB_SERVICE, type, (m_id == null ? "all" : m_id));
        m_report.addChild(name, data);
        for (String area : METRIC_AREAS) {
            int jobs = 0;
            if (map.containsKey(name + area)) {
                jobs = map.get(name + area);
            }
            int total = 0;
            if (metrics.containsKey("errored" + area)) {
                total += metrics.get("errored" + area);
            }
            if (metrics.containsKey("completed" + area)) {
                total += metrics.get("completed" + area);
            }
            data.set(area + "jobs", Integer.toString(jobs));
            if (jobs == 0 || total == 0) {
                data.set(area + "Percent", "0");
            } else {
                data.set(area + "Percent", 
                    Integer.toString((int)((jobs / (float)total) * 100)));
            }
        }
    }
}
