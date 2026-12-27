package com.ebay.cloud.reparo.jobs.tasks;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class ReimageFailureTask {

    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ReimageFailure", "Open a COMP ticket if reimage fails.");

    public static Entity describe() {
        return DescribeUtils.describeStage("ReimageFailureTask",
            Entity.JIRA_SERVICE,
            "Open a COMP ticket if reimage fails.");
    }

    public void execute(JobContext ctx) throws Exception {

        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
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
            List<Entity> result = LifeCycleManager.getInstance().getTickets(assetid);
            if (result != null) {
                for (Entity ticket : result) {
                    if (BuildTickets.TYPE_CLOUDIAAS.equals(ticket.get("tickettype"))) {
                        ctx.changeJobData(JobStatusEnum.ERROR,
                            "IAAS ticket already opened for asset " + 
                            ticket.get(StateConstants.TICKET_ID));
                        return;
                    }
                    if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype")))
                        continue;
                    
                    boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
                    if (!resolved) {
                        traceid = ticket.get(StateConstants.TICKET_ID);
                        break;
                    }
                }
            }
            
           
            JiraClient jclient = JiraClient.getJiraClient();
            String title = "Reimage server job failed for " + fqdn;
            String description = "Reimage failed for " + fqdn + ". Leaving the asset in maintenance state. ReimageServer IAAS Job ID: " + jsonResult.getString(JobConstants.JOBID);
            ticketId = jclient.createTicket(JiraClient.TYPES.COMP, rackid, assetid, 
                ip, cos, title, description, ctx.getJobStateData().getOwner());
            

        	if (!StringUtils.isBlank(ticketId)) {
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Created ticket: " + ticketId);                  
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
                    
                    boolean successful = TraceService.getService().closeTicket(traceid, "Hardware issue already fixed by Breakfix team", null);
                    if(successful) {
                        ctx.changeJobData(JobStatusEnum.EXECUTING, "Successfully closed trace ticket " + traceid);
                    }
                    else {
                        ctx.changeJobData(JobStatusEnum.ERROR, "Failed to close trace ticket " + traceid);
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
        	LOG.ERROR(ReimageFailureTask.class, e, "Exception occured while creating ticket.");
            ctx.changeJobData(JobStatusEnum.ERROR, e,
                "Exception occured while creating reimage failure COMP ticket or linking to SASRV");
        } finally {
            rt.stop();
        }
    }
}
