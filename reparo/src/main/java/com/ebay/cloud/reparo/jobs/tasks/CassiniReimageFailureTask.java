package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpEntity;
import org.apache.http.entity.StringEntity;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NotifyCustomerUtil;

public class CassiniReimageFailureTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.CassiniReimageFailure", "Open a COMP ticket if cassini reimage fails.");

    public static Entity describe() {
        return DescribeUtils.describeStage("CassiniReimageFailureTask",
            Entity.JIRA_SERVICE,
            "Open a COMP ticket if cassini reimage fails.");
    }

    public void execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
        	PaasResponse r = new PaasResponse("cassiniReimageCheck", null, null, null, null);
        	String ticketId = null;
        	final String assetid = jsonInput.getString(JobConstants.TARGETS);
        	final String rackid = jsonInput.getString(JobConstants.PARENT);
        	final String cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
        	final String fqdn = jsonInput.getString(JobConstants.NODE_SERVER);
        	final String ip = jsonInput.getString(JobConstants.NODE_SERVER_IP);
            if (StringUtils.isBlank(assetid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset tag not found");
            }
            
            //If reimage failed with IAAS hardware fault or LOM issue, dont open JIRA ticket. Keep the box with Breakfix team
            if (jsonResult.containsKey(JobConstants.REASON) && 
                    (FaultReport.FAULT.HARDWARE.toString().equalsIgnoreCase(jsonResult.getString(JobConstants.REASON)) || 
                            FaultReport.FAULT.LOM.toString().equalsIgnoreCase(jsonResult.getString(JobConstants.REASON)))) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Reimage job failed." +jsonResult.getString(JobConstants.REASON)+ " issue detected by IAAS. " +
                		"Breakfix team has to look into it."); 
                return;
            }
            
            /*
             * CLCM-3689 Nobody is monitoring reimage failed ticket now. Don't open anymore
            // Verify no Jira already opened and find SASRV to link to
            String traceid = null;
            IndexManager indexManager = IndexManager.getInstance();
            EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
            if (tresult != null && tresult.getTotalNum() > 0) {
                for (Entity ticket : tresult.getResult()) {
                    if (BuildTickets.TYPE_CLOUDIAAS.equals(ticket.get(StateConstants.TICKETTYPE))) {
                        ctx.changeJobData(JobStatusEnum.ERROR,
                            "IAAS ticket already opened for asset " + 
                            ticket.get(StateConstants.ID));
                        return;
                    }
                    if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))) {
                        traceid = ticket.get(StateConstants.ID);
                    }
                }
            }
            
            
            JiraClient jclient = JiraClient.getJiraClient();
            String title = "Reimage server job failed for " + fqdn;
            String description = "Reimage failed for " + fqdn + ". Leaving the asset in maintenance state. ReimageServer IAAS Job ID: " + jsonResult.getString(JobConstants.JOBID);
            ticketId = jclient.createTicket(JiraClient.TYPES.COMP, rackid, assetid, 
                ip, cos, title, description, ctx.getJobStateData().getOwner());
             

        	if (!StringUtils.isBlank(ticketId)) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Created ticket: " + ticketId);                  
                // Also associate the ticket with the Breakfix SASRV already open on this box 
                if (!StringUtils.isBlank(traceid)) {
                    String linkid = TraceService.getService().linkJIRA(ticketId, traceid);
                    if (!StringUtils.isBlank(linkid)) {
                        ctx.changeJobData(JobStatusEnum.ERROR, 
                            "Linked Jira ticket " + ticketId + " to SASRV " + traceid + 
                            " [" + linkid + "]");
                    } else {
                        ctx.changeJobData(JobStatusEnum.ERROR,
                            "Failed to linked Jira ticket " + ticketId + " to SASRV " + traceid);
                    }
                } else {
                    ctx.changeJobData(JobStatusEnum.ERROR,
                        "No Breakfix SASRV found on asset so Jira ticket not linked");
                }
            } else {
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "COMP Jira ticket creation failed.");
            }
            */
        } catch (Exception e) {
        	LOG.ERROR(CassiniReimageFailureTask.class, e, "Exception occured while creating ticket.");
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Exception occured while creating reimage failure COMP ticket or linking to SASRV");
        } finally {
            rt.stop();
        }
    }
}
