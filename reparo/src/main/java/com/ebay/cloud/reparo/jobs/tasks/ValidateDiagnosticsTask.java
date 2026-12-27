package com.ebay.cloud.reparo.jobs.tasks;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NotifyCustomerUtil;

import net.sf.json.JSONObject;


public class ValidateDiagnosticsTask {
    
    private final static Pattern REPARO_TICKET_REGEX = Pattern.compile("Remediation \\(user ([A-Z_a-z]*)\\)");
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.ValidateDiagnostics", "VALIDATE_DIAGNOSTICS");

    public static Entity describe() {
        return DescribeUtils.describeStage("ValidateDiagnosticsTask",
            Entity.JOB_SERVICE,
            "Verify that all Reparo diagnostics show the asset is now healthy. " +
            "First the asset is retrieved from CMS followed by the node server and then a diagnostics report is run on them and if there are any faults, the asset health status is set to maintenance and the faults are reported.");
    }

    public boolean execute(JobContext ctx, boolean bypassboot) throws Exception {

        RollingTimer rt = Task.copy();
        try {            
            rt.start();

            JSONObject jsonResult = ctx.getJsonResult();
            final JobStateData jobStateData = ctx.getJobStateData();
            final JSONObject jsonInput = ctx.getJsonInput();
                 
            final String target = jsonInput.getString(JobConstants.TARGETS);
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                return false;
            }
            String rackid = jsonInput.getString(JobConstants.PARENT);
            EntityResult result = StateServer.getInstance().rack(rackid, 
                false, StateServer.SOURCE.DEFAULT);
            Entity rack = null;
            if (result.getTotalNum() == 1) {
                rack = result.getSingle();
            }
            result = StateServer.getInstance().asset(rackid, 
                target, StateServer.SOURCE.DEFAULT);
            Entity asset = null;
            if (result.getTotalNum() == 1) {
                asset = result.getSingle();
            }
            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                    StateServer.SOURCE.DEFAULT);
            Entity server = null;
            if (noderesult.getTotalNum() == 1) {
                server = noderesult.getSingle();
            }

            String cos = "";
            if (jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)) {
            	cos = jsonInput.getString(JobConstants.CLASS_OF_SERVICE);
            }
            
            if (rack == null || asset == null) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR,
                    "No asset or rack associated with validation request.");
                return false;
            }
            
            FaultReport report = new FaultReport(rack, asset, server, 0, 
                false, false, bypassboot);
            try {
            	
            	String trigger = null;
                try {
	                if (ctx!=null && ctx.getJobId()!=null){
	            		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
	            		String jobOwner = ctx.getJobStateData().getOwner();	            	
	            		trigger = jobName+"_"+jobOwner;	            	
	                }
                }catch(Exception ignore) {}
                
                report.run(trigger);
                

                if (ctx.isCal()) {
                	boolean notify = NotifyCustomerUtil.notify(ctx, report.getStatus("details"));
                	if (notify && ctx.isCalDelete()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING, "Proceeding with delete compute.");
					} else {
						ctx.changeJobData(JobStatusEnum.ERROR, "Leaving the asset in maintenance.");
						return false;
					}
                    return true;
                }
                
                if (ctx.isCassini() && "Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS)) && 
						"SACHECK".equalsIgnoreCase(server.get(StateConstants.ADMINSTATUS)) && NetworkUtil.ping(server.getName())) {
                	boolean notify = NotifyCustomerUtil.notify(ctx, report.getStatus("details"));
					if (notify && ctx.isCassiniReimage()) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Ran Cassini health check. Proceeding with re-image job.");
						return true;
					} else if (notify) {
						ctx.changeJobData(JobStatusEnum.EXECUTING,
								"Marking the asset as healthy.");
						return true;
					} else {
						String priority = null;
						jsonResult = ctx.getJsonResult();
						if (jsonResult.containsKey("Priority")) {
							priority = jsonResult.getString("Priority");
						}
						//return openSASRV(ctx, rackid, asset, server, cos, report, ctx.getJsonResult(), priority);
						return true; //not open breakfix ticket here as we need run fixasset job first
					}
                }
                
		if (report.hasFault(true)) {
			ctx.changeJobData(JobStatusEnum.EXECUTING,
						"isCassini: " + ctx.isCassini() + ", fault_count: " + report.getFaultsSize() + ", faults: " + report.getFaults());
			if (ctx.isCassini()) {
				if (((report.getFaultsSize() == 1) && report.getFaults().contains("PING")) || 
					((report.getFaultsSize() == 2) && report.getFaults().contains("PING") && report.getFaults().contains("STRATUSMODEL"))) {
					if(jsonResult.containsKey(JobConstants.REIMAGESERVER_DONE) && jsonResult.getBoolean(JobConstants.REIMAGESERVER_DONE)) {
					jsonResult.put(JobConstants.REIMAGESERVER, false);
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING,
						"Ran Diagnostics. PING Failure. Skip reimaging the server as it has been done once.");
					}
					else {
					jsonResult.put(JobConstants.REIMAGESERVER, true);
					ctx.setResult(jsonResult);
					ctx.changeJobData(JobStatusEnum.EXECUTING,
						"Ran Diagnostics. PING Failure. Proceeding to the next step.");
					return true;
					}
				}
			}

                    //changing the odb health to maintenance
                    StateUpdate.setHealthstatus(target, "Maintenance",
                        ctx.getJobStateData().getOwner(), 
                        "Diagnostic faults: "+report.getFaults());
                    jsonResult.put(JobConstants.REASON, report.getPrimaryFault());
                    ctx.setResult(jsonResult);
                    LOG.ERROR(this, "Fault details : " + report.getStatus("details"));
                    ctx.changeJobData(JobStatusEnum.ERROR,
                        "Asset diagnostic failures prevent health change. Faults: "+report.getFaults());
                    return false;
                } else {
                    ctx.setResult(jsonResult);
                    ctx.changeJobData(JobStatusEnum.EXECUTING, 
                        "There are no faults found in the Reparo diagnostic check. Proceeding to the next step.");
                    boolean notify = NotifyCustomerUtil.notify(ctx, report.getStatus("details"));
                    
                    //If cassini close the tickets associated with the asset
                    if (notify && ctx.isCassini() && !ctx.isCassiniReimage()) {
                        closeTickets(ctx, asset.getName());
                    }
                    return true;
                }
            } catch (Exception xe) {
                LOG.ERROR(this, xe, "Diagnostic check failure on " + asset.getName());
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, xe,
                    "Fault performing diagnostic checks");
                return false;
            }  
        } finally {
            rt.stop();
        }
    }
    
    
    
    private void closeTickets(JobContext ctx, String assetid) {
        try {
            IndexManager indexManager = IndexManager.getInstance();
            EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
            if (tresult != null && tresult.getTotalNum() > 0) {
                for (Entity ticket : tresult.getResult()) {
                    Matcher r = REPARO_TICKET_REGEX.matcher(ticket.get(StateConstants.TITLE));
                    if (r.find()) {
                        String ticketid = ticket.get(StateConstants.ID);
                        if (BuildTickets.TYPE_SEARCHOPS.equals(ticket.get(StateConstants.TICKETTYPE)) ||
                                BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))) {
                            TraceAndSnowService traceService = TraceAndSnowService.getService();
                            traceService.closeTicket(ticketid, "Asset is healthy", null);
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Closed the ticket: " + ticketid);
                        } else if (BuildTickets.TYPE_CLOUDIAAS.equals(ticket.get(StateConstants.TICKETTYPE))) {
                            JiraClient jclient = JiraClient.getJiraClient();
                            jclient.closeJiraTicket(ticketid, "Asset is healthy", 
                                    ctx.getJobStateData().getOwner());
                            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                                    "Closed the ticket: " + ticketid);
                        }
                    }                                    
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, "Failed closing ticket for "+ assetid);  
        }                       
    }
}
