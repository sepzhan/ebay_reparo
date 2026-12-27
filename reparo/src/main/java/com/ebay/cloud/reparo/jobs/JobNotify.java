package com.ebay.cloud.reparo.jobs;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import com.google.common.base.Joiner;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.helpers.JobReport;
import com.ebay.cloud.reparo.helpers.SiteOverview;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.util.LOG;


public class JobNotify {

    public static int notifyConsecutiveJobFailures() throws Exception {

        int lastNFailures = PaasContext.getIntProperty("job.JobMonitor.lastnFailures", 3);

        Map<String, List<JobStatusDetails>> consolidatedFailures = JobNotify.jobFailuresByJobType(lastNFailures);

        // Make html message if there are enough errors to be reported
        List<String> errors = JobNotify.formatErrorMessage(lastNFailures, 
            consolidatedFailures);
        if (errors.size() == 0) {
            LOG.DEBUG(JobNotify.class, "Job Monitor didn't find enough consecutive failures to notify.");
            return 0;
        }

        // Errors found, format html message and send an email
        Map<String, String> properties = new HashMap<String, String>();
        properties.putAll(PaasContext.getProperties());
        properties.put("healthStatus", Health.getStatus());
        String subject = "Repeated Job Failures " + DateUtil.now();
        properties.put("subject", subject);
        properties.put("jobs", Joiner.on("").join(errors));

        String content = PropertyExpander.expandFile(
                PaasContext.getHome() + 
                PaasContext.getProperty("ctx.mail.notify.jobmonitor.template"),
                properties
        );

        EmailClient.getInstance().sendHTML(
                subject,
                content,
                PaasContext.getProperty("job.JobMonitor.email"), null, null);

        return errors.size() * lastNFailures;
    }

    protected static Map<String, List<JobStatusDetails>> listJobs(String jobName) 
        throws JobException {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.HOUR, -PaasContext.getIntProperty("job.JobReportShark.maxDay", 24));

        // List jobs does sort desc by the create date by default
        Map<String, List<JobStatusDetails>> jobList = new HashMap<String, List<JobStatusDetails>>();
        ArrayList<JobStatusDetails> jobsSucceeded = new ArrayList<JobStatusDetails>();
        ArrayList<JobStatusDetails> jobsFailed = new ArrayList<JobStatusDetails>();
        SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
        filter.startDate = c.getTime();
        filter.jobName = jobName;
        JobsManager jobsManager = JobsManager.getInstance();
        List<JobStatusDetails> jobDetails = jobsManager.getScheduler().listJobs(filter);
        for (JobStatusDetails jobDetail : jobDetails) {
            if (jobDetail.getCreated().before(c.getTime())) {
                continue;
            }
            JobStatusEnum status = jobDetail.getStatus();
            if (status == JobStatusEnum.COMPLETED) {
                jobsSucceeded.add(jobDetail);
            } else if (status == JobStatusEnum.ERROR) {
                jobsFailed.add(jobDetail);
            }
        }
        
        // only add failed jobs
        if (jobsFailed.size() > 0) {
            jobList.put("FailedJobs", jobsFailed);
        }
        return jobList;
    }

    protected static List<String> formatJobs(Map<String, List<JobStatusDetails>> jobs) {
        List<String> formattedJobsMessage = new ArrayList<String>(0);
        for (Map.Entry<String, List<JobStatusDetails>> entry : jobs.entrySet()) {
            StringBuffer buf = new StringBuffer();
            JobIdUtil.format(buf, entry.getKey(), entry.getValue());
            formattedJobsMessage.add(buf.toString());
        }
        return formattedJobsMessage;
    }
    
    
    protected static List<String> formatErrorMessage(int lastNFailures,
        Map<String, List<JobStatusDetails>> consolidatedFailures) 
    {
        List<String> formattedErrorMessage = new ArrayList<String>(0);
        for (Map.Entry<String, List<JobStatusDetails>> entry : consolidatedFailures.entrySet()) {
            if (entry.getValue().size() < lastNFailures) {
                continue;
            }

            StringBuffer buf = new StringBuffer();
            JobIdUtil.format(buf, entry.getKey(), entry.getValue());
            formattedErrorMessage.add(buf.toString());
        }
        return formattedErrorMessage;
    }

    protected static Map<String, List<JobStatusDetails>> jobFailuresByJobType(int lastNFailures) 
        throws JobException {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.SECOND, -PaasContext.getIntProperty("job.JobMonitor.maxSec", 7200));

        SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
        filter.startDate = c.getTime();

        // List jobs does sort desc by the create date by default
        Set<String> jobTypesSucceeded = new HashSet<String>();
        Map<String, List<JobStatusDetails>> consolidatedFailures = new HashMap<String, List<JobStatusDetails>>();
        JobsManager jobsManager = JobsManager.getInstance();
        List<JobStatusDetails> jobDetails = jobsManager.getScheduler().listJobs(filter);
        for (JobStatusDetails jobDetail : jobDetails) {

            if (jobDetail.getCreated().before(c.getTime())) {
                continue;
            }

            JobStatusEnum status = jobDetail.getStatus();
            LOG.DEBUG(JobNotify.class, "Job ID:" + jobDetail.getId() + " Status:" + status);

            if (!(status == JobStatusEnum.COMPLETED || status == JobStatusEnum.ERROR)) {
                LOG.DEBUG(JobNotify.class, "Not the status we are interested now. Job ID:" +
                        jobDetail.getId() + " Status:" + status);
                continue;
            }

            JobId jobId = jobDetail.getId();
            String name = jobId.getName();
            String jobType = name.substring(0, name.indexOf('.'));

            if (jobTypesSucceeded.contains(jobType)) {
                LOG.DEBUG(JobNotify.class, "Skipped since already seen recent success. Job ID:" +
                        jobDetail.getId() + " Status:" + status);
                continue;
            }

            if (status == JobStatusEnum.COMPLETED) {
                jobTypesSucceeded.add(jobType);
                LOG.DEBUG(JobNotify.class, "Making note of a successful job. Job ID:" + jobDetail.getId());
                continue;
            }

            List<JobStatusDetails> jobs = consolidatedFailures.get(jobType);
            if (jobs == null) {
                jobs = new ArrayList<JobStatusDetails>();
                consolidatedFailures.put(jobType, jobs);
            }

            if (jobs.size() == lastNFailures) {
                LOG.DEBUG(JobNotify.class, "Already added enough failed job for this type. Job Type:" + jobType);
                continue;
            }

            jobs.add(jobDetail);

            LOG.DEBUG(JobNotify.class, "Added a failed job:" + jobDetail.getId() + " created:" + jobDetail.getCreated());

        }

        return consolidatedFailures;
    }
    
    public static void notifyMetricsAndJobs() throws Exception {
    	Entity entity = new Entity("metrics", null, null);
        SiteOverview.indexOverview(IndexManager.getInstance().getMaster(), entity, false);
        SiteOverview.reportOverview(IndexManager.getInstance().getMaster(), entity);
        StringBuffer buf = new StringBuffer();
        formatMetrics(buf, entity);
        
        // process decommissioned app jobs
        Map<String, List<JobStatusDetails>> jobsList = JobNotify.listJobs("DecommissionAppJob");
        List<String> formattedJobs = formatJobs(jobsList);
        if (formattedJobs.size() == 0) {
            LOG.INFO(JobNotify.class, "Job Report didn't find decommissioned app jobs to notify");
        }
        
        // format html message and send an email
        Map<String, String> properties = new HashMap<String, String>();
        properties.putAll(PaasContext.getProperties());
        properties.put("metrics", buf.toString());
        properties.put("jobs", formattedJobs.size() != 0 ? Joiner.on("").join(formattedJobs) : "No decommissioned app jobs");

        String content = PropertyExpander.expandFile(PaasContext.getHome() + PaasContext.getProperty("ctx.mail.notify.jobreport.template"), properties);
        EmailClient.getInstance().sendHTML("Reparo Site Report", content, PaasContext.getProperty("job.JobReportShark.email"), null, null);
    }
    
    public static void formatMetrics(StringBuffer buf, Entity entity) throws Exception {
        buf.append("<div>");
        buf.append("<table cellpadding=2 cellspacing=2>");
        buf.append("<tr valign=top><td nowrap><b>Total Racks</b></td><td align=right>" + entity.get("totalRacks") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Racks in SLC</b></td><td align=right>" + entity.get("slcrack") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Racks in LVS</b></td><td align=right>" + entity.get("lvsrack") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Racks in PHX</b></td><td align=right>" + entity.get("phxrack") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Assets in Production</b></td><td align=right>" + entity.get("cosProduction") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Assets in Secure</b></td><td align=right>" + entity.get("cosSecure") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Assets in QA</b></td><td align=right>" + entity.get("cosQA") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Assets in Sandbox</b></td><td align=right>" + entity.get("cosSandbox") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Total Assets</b></td><td align=right>" + entity.get("totalAssets") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Total Servers</b></td><td align=right>" + entity.get("totalServers") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Total VMs</b></td><td align=right>" + entity.get("totalVMs") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Total Apps</b></td><td align=right>" + entity.get("totalApps") + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Total Instances</b></td><td align=right>" + entity.get("totalInst") + "</td></tr>");
                 
    	int downVMCount = 0;
    	int downServerCount = 0;
        IndexManager indexManager = IndexManager.getInstance();
        if (indexManager.hasIndex(indexManager.getMaster(), IndexManager.DISCOVERY_INDEX)) {
        	DiscoveryIndex sindex = (DiscoveryIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.DISCOVERY_INDEX);
        	if (sindex != null && sindex.getMap() != null) {
        		for (Entity e : sindex.getMap().values()) {
        			if (IndexManager.SERVER.equals(e.getType())) {
        				if ("false".equals(e.get(StateConstants.PINGSTATUS))) {
        					downServerCount++;
            			}
            		} else if (IndexManager.VM.equals(e.getType())) {
            			if ("false".equals(e.get(StateConstants.PINGSTATUS))) {
                            downVMCount++;
            			}
            		}
            	}
            }
        }
        
        buf.append("<tr valign=top><td nowrap><b>Down Servers</b></td><td align=right>" + downServerCount + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Down VMs</b></td><td align=right>" + downVMCount + "</td></tr>");
        
        EntityResult mresult = indexManager.find(indexManager.getMaster(), 
            "asset*Maintenance", 10000, true);
        Assets.assetExtensions(indexManager.getMaster(), mresult);
        buf.append("<tr valign=top><td nowrap><b>Faulty Assets: Faulty</b></td><td align=right>" + mresult.getTotalNum() + "</td></tr>");
        buf.append("<tr valign=top><td nowrap><b>Faulty Assets: Ticketed</b></td><td align=right>" + mresult.countContains(StateConstants.TICKET) + "</td></tr>");
        
        JobReport jobreport = new JobReport(indexManager.getMaster(), null, false);
        jobreport.buildReport(null);
        Entity report = jobreport.getReport();
        Entity jobs = report.getSingleChild("jobs");
        
        int successJobCount = 0;
        String success = jobs.get("completed");
        if (!StringUtils.isBlank(success)) {
        	try {
        		successJobCount = Integer.parseInt(success);
                buf.append("<tr valign=top><td nowrap><b>Total successful jobs in last 24 hrs</b></td><td align=right>" + successJobCount + "</td></tr>");
        	} catch (Exception ex) {
        		LOG.DEBUG(ex, "Unable to parse number of successful jobs");
        	}
        }
        
        int failedJobCount = 0;
        String failed = jobs.get("errored");
        if (!StringUtils.isBlank(failed)) {
        	try {
        		failedJobCount = Integer.parseInt(failed);
                buf.append("<tr valign=top><td nowrap><b>Total failed jobs in last 24 hrs</b></td><td align=right>" + failedJobCount + "</td></tr>");
        	} catch (Exception ex) {
        		LOG.DEBUG(ex, "Unable to parse number of failed jobs");
        	}
        }
        
        int cancelledJobCount = 0;
        String cancelled = jobs.get("cancelled");
        if (!StringUtils.isBlank(cancelled)) {
        	try {
        		cancelledJobCount = Integer.parseInt(cancelled);
                buf.append("<tr valign=top><td nowrap><b>Total cancelled jobs in last 24 hrs</b></td><td align=right>" + cancelledJobCount + "</td></tr>");
        	} catch (Exception ex) {
        		LOG.DEBUG(ex, "Unable to parse number of cancelled jobs");
        	}
        }
        int totalJobCount = successJobCount + failedJobCount + cancelledJobCount;
        buf.append("<tr valign=top><td nowrap><b>Total jobs in last 24 hrs</b></td><td align=right>" + totalJobCount + "</td></tr>");
        buf.append("</table>");
        buf.append("</div>");
    }
}
