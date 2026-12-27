package com.ebay.cloud.reparo.irc;

import java.net.URLEncoder;
import net.sf.json.JSONObject;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.irc.pircbot.Colors;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.v1.common.types.JobStatus;

public class IRCUtil {

    public static String formatOpsviewOutageMessage(final String id, final String view) 
        throws Exception {
        StringBuilder buf = new StringBuilder();
        buf.append(Colors.RED).append("Lumos outage");
        buf.append(Colors.NORMAL).append(" on ").append(Colors.BLUE).append(view);
        buf.append(PaasContext.getProperty("reparo.uri"));
        buf.append("/reparo/opsview/details/").append(id);
        buf.append("/").append(URLEncoder.encode(view, "UTF-8").replaceAll("\\+","%20"));
        return buf.toString();
    }

    public static String formatRestartServerMessage(final String owner, 
        final String target, final String jobid) throws Exception {
        StringBuilder buf = new StringBuilder();
        buf.append(Colors.RED).append("Restart server");
        buf.append(Colors.NORMAL).append(" on ").append(Colors.BLUE).append(target);
        buf.append(Colors.NORMAL).append(" by ").append(Colors.PURPLE).append(owner);
        buf.append(Colors.NORMAL).append(" job id : ");
        buf.append(PaasContext.getProperty("reparo.uri"));
        buf.append("/reparo/jobs/details/").append(jobid).append("?output=html");
        return buf.toString();
    }

    public static String formatRestartServiceMessage(final String owner, 
        final String target, final String jobid) throws Exception {
        StringBuilder buf = new StringBuilder();
        buf.append(Colors.RED).append("Restart service");
        buf.append(Colors.NORMAL).append(" on ").append(Colors.BLUE).append(target);
        buf.append(Colors.NORMAL).append(" by ").append(Colors.PURPLE).append(owner);
        buf.append(Colors.NORMAL).append(" job id : ");
        buf.append(PaasContext.getProperty("reparo.uri"));
        buf.append("/reparo/jobs/details/").append(jobid).append("?output=html");
        return buf.toString();
    }
    
    public static String formatFlexServerMessage(final JobContext ctx, 
        final JSONObject jsonResult,String msg) throws Exception {
        String ret = "";
        if (jsonResult != null
                && jsonResult.containsKey(JobConstants.NAME)) {

            JobsManager jobsManager = JobsManager.getInstance();
            final JobStatusDetails jobDetails = jobsManager.getJobDetails(ctx.getJobId(),
                    SchedulerManager.StatusDetailLevel.JOB_SUMMARY);

            ret += Colors.RED + msg;
            ret += Colors.NORMAL + " on " + Colors.BLUE + jsonResult.getString(JobConstants.NAME);
            ret += Colors.NORMAL + " by " + Colors.PURPLE + jobDetails.getOwner();
            ret += Colors.NORMAL + ", job id : "
                    + PaasContext.getProperty("reparo.uri") + "/dashboard/job.jsp?method=details&jobid=" + ctx.getJobId().toString();
        }

        return ret;
    }
}
