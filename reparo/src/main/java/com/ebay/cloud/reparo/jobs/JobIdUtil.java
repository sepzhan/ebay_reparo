package com.ebay.cloud.reparo.jobs;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.StatusUpdateData;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

import java.net.URLEncoder;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class JobIdUtil {

    private static final String SERVICE_URI = PaasContext.getProperty("reparo.uri");

    private final static Pattern JOB_REGEX = Pattern.compile("[Jj]ob\\s(id:)?((20|OffboardHypervisorJob|DisableHypervisorJob|Onboard)[^\\s,]+)");
    
    private final static Pattern HTTP_REGEX = Pattern.compile("\\b(http(s)?://[^\\s]+)");

    public static void format(StringBuffer buf, String jobType, List<JobStatusDetails> jobs) {

        if (jobs == null || jobs.size() == 0)
            return;

        buf.append("<div>");
        buf.append("<table border=0 cellpadding=2 cellspacing=2>");
        buf.append("<tr><td colspan=5 nowrap><b>");
        buf.append(jobType);
        buf.append("</b></td></tr>");
        buf.append("<tr valign=top>");
        buf.append("<td><b>JobId</b></td>");
        buf.append("<td><b>Owner</b></td>");
        buf.append("<td><b>Created</b></td>");
        buf.append("<td><b>Target</b></td>");
        buf.append("<td><b>Reason</b></td></tr>");

        for (JobStatusDetails job : jobs) {
            buf.append("<tr>");
            buf.append("<td nowrap>").append(job.getId()).append("</td>");
            buf.append("<td nowrap>").append(job.getOwner()).append("</td>");
            buf.append("<td nowrap>").append(job.getCreated()).append("</td>");

            JsonNode result = JacksonUtil.readValue(job.getResult(), JsonNode.class);
            String name = result.get(JobConstants.NAME).asText();
            buf.append("<td nowrap>").append(name == null ? "" : name).append("</td>");

            if (result.has(JobConstants.REASON)) {
                String reason = result.get(JobConstants.REASON).asText();
                buf.append("<td nowrap>").append(reason).append("</td>");  
            }

            buf.append("</tr>");
            buf.append("<tr><td colspan=5 nowrap><hr/></td></tr>");
        }
        buf.append("</table>");
        buf.append("</div>");

    }

    public static void format(StringBuffer buf, TaskStatusData[] tasks) {
        if (tasks == null || tasks.length == 0)
            return;

        try
        {
            buf.append("<table border=0 cellpadding=2 cellspacing=2>");
            buf.append("<tr valign=top>");
            buf.append("<td><b>Target</b></td>");
            buf.append("<td><b>FQDN</b></td>");
            buf.append("<td><b>Datacenter</b></td>");
            buf.append("<td><b>Logs</b></td></tr>");

            for (TaskStatusData task : tasks) {
                if ((task == null) ||
                    (task.getTarget() == null) ||
                    (task.getExecutionStatus() != JobStatusEnum.ERROR) ||
                    !isError(task.getStatusUpdates())) {
                    continue;
                }

                JSONObject appJSON = getTaskJSON(task.getTarget());
                if (appJSON == null) {
                    appJSON = getTaskJSON((JSONObject)task.getResult());
                }

                String fqdn = null;
                if (appJSON != null && appJSON.containsKey("host")) {
                    fqdn = appJSON.getString("host");
                }

                final String instanceid = task.getId();
                buf.append("<tr valign=top><td nowrap>");
                buf.append("<a href=\"").append(SERVICE_URI);
                buf.append("/dashboard/instance.jsp?method=details&instanceid=");
                buf.append(instanceid);
                buf.append("\">");
                buf.append(instanceid.substring(instanceid.lastIndexOf("/") + 1));
                buf.append("</a></td><td nowrap>");
                if (!StringUtils.isBlank(fqdn)) {
                    buf.append(fqdn);
                }
                buf.append("</td><td nowrap align=center>");
                if (appJSON != null && appJSON.containsKey("datacenter")) {
                    buf.append(appJSON.getString("datacenter"));
                }
                buf.append("</td><td nowrap>");
                if (!StringUtils.isBlank(fqdn)) {
                    buf.append("<a target=_blank href='https://").append(fqdn);
                    buf.append(":12020/agent/logs'>Agent Logs</a>");

                    buf.append(" <a target=_blank href='");
                    buf.append("<a target=_blank href='https://").append(fqdn);
                    buf.append(":12020/log/list/packages?service=");
                    buf.append(task.getId().replace('/','.'));
                    buf.append("'>Service Logs</a>");
                }

                buf.append("</td></tr><tr><td colspan=4>");
                format(buf, task.getStatusUpdates());
                buf.append("</td></tr>");
                buf.append("<tr><td colspan=4 nowrap><hr/></td></tr>");
            }
            buf.append("</table>");
        } catch (Exception e) {
            LOG.ERROR(JobIdUtil.class, e, "Failure building Job ID table.");
        }
    }

    private static boolean isError(StatusUpdateData[] statuses) {
        if (statuses == null || statuses.length == 0)
            return false;

        StatusUpdateData status = statuses[statuses.length - 1];
        if ((status.getStatusMessage() != null) &&
            (status.getStatusMessage().indexOf("parent failed") > 0)) {
            return false;
        }
        return true;
    }

    public static void format(StringBuffer buf, StatusUpdateData[] statuses) {
        if (statuses == null || statuses.length == 0)
            return;

        try
        {
            buf.append("<table border=0 cellpadding=2 cellspacing=2>");
            buf.append("<tr valign=top>");
            buf.append("<td><b>Date</b></td>");
            buf.append("<td><b>Status</b></td>");
            buf.append("<td><b>Message</b></td></tr>");

            for (StatusUpdateData status : statuses) {
                if (status == null) {
                    continue;
                }
                buf.append("<tr valign=top><td nowrap>");
                buf.append(DateUtil.format(status.getCreated()));
                buf.append("<td nowrap>");
                buf.append(status.getExecutionStatus());
                buf.append("</td><td>");
                if (status.getStatusMessage() != null) {
                    buf.append(status.getStatusMessage().replaceAll("\\\\n", "<br>").replaceAll("\\\\",""));
                }
                buf.append("</td></tr>");
                buf.append("<tr><td colspan=3 nowrap><hr/></td></tr>");
            }
            buf.append("</table>");
        } catch (Exception e) {
            LOG.ERROR(JobIdUtil.class, e, "Failure building Job status table.");
        }
    }

    public static String formatStatusMessage(String msg) {
        if (StringUtils.isBlank(msg)) {
            return "";
        }
        //escape html
       msg= org.apache.commons.lang3.StringEscapeUtils.escapeHtml4(msg);
      
        try {
            Matcher matcher = JOB_REGEX.matcher(msg);
            if (matcher.find()) {
                return matcher.replaceAll("JOB <a href=\"/reparo/jobs/details/" + URLEncoder.encode(matcher.group(2), "UTF-8") + "\">" + matcher.group(2) + "</a>");
            } 
        } catch (Exception e) {
            //ignore
        }

        try {
            Matcher matcher = HTTP_REGEX.matcher(msg);
            if (matcher.find()) {
                return matcher.replaceAll("<a target=_blank href=\"" + matcher.group(1) + "\">" + matcher.group(1) + "</a>");
            }
        } catch (Exception e) {
            //ignore
        }

        return msg;
    }

    
    private static JSONObject getTaskJSON(JSONObject json) {
        if (json != null && json.containsKey(JobConstants.DETAILS)) {
            return (JSONObject)json.get(JobConstants.DETAILS);
        }
        return null;
    }

    private static JSONObject getTaskJSON(String data) {
        if (StringUtils.isBlank(data)) {
            return null;
        }

        try {
            return getTaskJSON(JSONObject.fromObject(data));
        } catch (Exception ex) {
            //ignore
        }

        return null;
    }
    
    public static void main(String[] args){
    	String test="Offboard C3 hypervisor initiated. Phantom Job id:OffboardHypervisorJob|2b665caa-db18-11e5-9f4b-005056b06562|Phantom init, asset: ASSET00531539";
    	String test2="IAAS Job id:2016-02-22|HypervisorResetJob.0b36c1cf1530a5ef01221b8ffffffdfd|IAAS complete";
    	String statusMessage = "Started the register asset Job id:2018-07-24|RegisterAssetJob.ce155c711640ab1d3185c13ffffffff1|reparo, asset: ASSET00531539";
    	String formatResult = formatStatusMessage(statusMessage);
    	System.out.println(formatResult);
    	System.out.println(formatStatusMessage(test));
    	System.out.println(formatStatusMessage(test2));
    }
}
