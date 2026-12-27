package com.ebay.cloud.reparo.util;

import java.net.URLEncoder;
import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobUtil;

public class JiraNotifyUtil {

    public static String jiraDescription(final String jobid, final String taskJobId, final String taskType) {
        try {
            StringBuilder description = new StringBuilder();
            description.append("Please assist resolving the ");
            description.append(JobUtil.getJobName(jobid));
            description.append(" failure in Reparo job: ");
            description.append("https://reparo.stratus.ebay.com/reparo/jobs/details/");
            description.append(URLEncoder.encode(jobid, "UTF-8"));
            description.append(" ");
            description.append(PaasContext.getProperty("jira.ticket.description"));
            if (StringUtils.isNotBlank(taskJobId)) {
                description.append(" ");
                description.append("Here is the "+taskType+" job that failed" + taskJobId);
            }
            
            return description.toString();
        } catch (Exception e) {
            
        }
        return null;
    }
    
    public static String jiraSummary(final String jobid, final String reason,
            final String rackid, final String assetid) {
        try {
            StringBuilder summary = new StringBuilder();
            summary.append(reason);
            summary.append(" Reparo ").append(" ");
            summary.append(JobUtil.getJobName(jobid));
            summary.append(" failure ");
            return summary.toString();
        } catch (Exception e) {
            
        }
        return null;
    }
    
    public static boolean isIgnoreMigrationFaults(final String faultdesc) {
        if (StringUtils.isBlank(faultdesc)) {
            return false;
        }

        List<String> ignorelist = PaasContext.getListProperty("paas.faults.ignore");
        if (ignorelist == null) {
            return false;
        }

        for (String ifault : ignorelist) {
            String fault = PaasContext.getProperty("paas.ignore." + ifault);
            if (StringUtils.isBlank(fault)) {
                continue;
            }
            if (faultdesc.indexOf(fault) >= 0) {
                return true;
            }
        }
        return false;
    }
}
