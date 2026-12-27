package com.ebay.cloud.reparo.jobs.tasks;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.scheduler.DescribeUtils;

import net.sf.json.JSONObject;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class TicketTask {
    private static final RollingTimer Task = RollingTimer.getTimer(
        "JobsManager.Ticket", "Create an SASRV or Jira ticket");

    public static Entity describe() {
        return DescribeUtils.describeStage("TicketTask", Entity.JIRA_SERVICE, "Create an SASRV or Jira ticket.");
    }

    public boolean execute(JobContext ctx) throws Exception {
        RollingTimer rt = Task.copy();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        try {
            rt.start();
            if (!jsonInput.containsKey(JobConstants.ID) || !jsonInput.containsKey(JobConstants.PARENT)) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Skipping ticket creation, missing required fields.");
                ctx.setResult(jsonResult);
                return false;
            }

            jsonResult.put(JobConstants.STAGE, JobConstants.STAGE_TICKET);
            final String assetid = jsonInput.getString(JobConstants.ID);
            final String rackid = jsonInput.getString(JobConstants.PARENT);

            EntityResponse r = new EntityResponse("asset", assetid, null, null, null);
            int vmcount = Assets.loadAsset(r, rackid.trim(), assetid.trim(), false, false, false);
            EntityResult result = r.getResult();
            Entity asset = result.getSingle();
            if (asset == null) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found : " + assetid);
                ctx.setResult(jsonResult);
                return false;
            } 
            if (asset.getSingleChild("rack") == null) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Rack not found on asset : " + assetid);
                ctx.setResult(jsonResult);
                return false;
            } 
            if (asset.contains("ticket")) {
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset already has a ticket open: " + rackid + "/" + assetid + " Ticket: " + asset.get("ticket"));
                ctx.setResult(jsonResult);
                return false;
            }
            try {	     
            	List<Entity> entities = SnowClient.getService().queryWCStateById(assetid);
				if(entities!=null && entities.size()>0) {						
					String substate = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");						
					if(StringUtils.equalsIgnoreCase(substate, "FailinPlace")) {						
                        ctx.changeJobData(JobStatusEnum.ERROR, "Not allowed to create ticket as capacity substate is FailinPlace : " + assetid);
                        ctx.setResult(jsonResult);
                        return false;
					}						
				}        			
            }catch(Exception ignore) {}
            
            try {	                    
    			if(StringUtils.endsWith(rackid, "00:00")) {
    				ctx.changeJobData(JobStatusEnum.ERROR, 
    						"Not creating new breakfix ticket as rack is in storage location "+rackid);
    				ctx.setResult(jsonResult);
                    return false;
    			}
            }catch(Exception ignore) {}

            FaultReport report = new FaultReport(asset.getSingleChild("rack"), asset, 
                asset.getSingleChild("phy_server"), vmcount, true, true, false);
            
            String trigger = null;
            try {
                if (ctx!=null && ctx.getJobId()!=null){
            		String jobName = JobUtil.getJobName(ctx.getJobId().toString());
            		String jobOwner = ctx.getJobStateData().getOwner();	            	
            		trigger = jobName+"_"+jobOwner;	            	
                }
            }catch(Exception ignore) {}
            
            report.run(trigger);
            
            REMEDIATION action = report.getAction();
            String type = action.toString();
            String assettag = asset.get(StateConstants.TAG);
            String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
            String rresource = asset.get(StateConstants.RESERVED_RESOURCE);
            String title = report.getStatus("fault");
            String description = report.getStatus("details");
            String subtype = report.getStatus("subtype");
            String app = report.getStatus("app");
            String ip = report.getStatus("ping_ip");
            String faults = report.getFaults();
            if (StringUtils.isBlank(title)) {
                title = report.getFaults();
                if (StringUtils.isBlank(title) ||
                    REMEDIATION.HEALTHY.toString().equals(title)) {
                    title = "Asset is unhealthy";
                }
            }
            
            if (!REMEDIATION.SASRVTICKET.equals(action) && 
                !REMEDIATION.SEARCHTICKET.equals(action) && 
                !REMEDIATION.JIRATICKET.equals(action) &&
                !REMEDIATION.HADOOPTICKET.equals(action)) {
                ctx.changeJobData(JobStatusEnum.WARNING, "Asset remediation action is not ticket: " + rackid + "/" + assetid + " Action: " + action.toString());
                ctx.setResult(jsonResult);
                return true;
            }
            
            try {
                String id = null;
                if (REMEDIATION.SASRVTICKET.toString().equalsIgnoreCase(type)) {
                	IndexManager indexManager = IndexManager.getInstance();
                    EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
                    if (tresult != null && tresult.getTotalNum() > 0) {
                        for (Entity ticket : tresult.getResult()) {
                            if (BuildTickets.TYPE_CLOUDIAAS.equals(ticket.get(StateConstants.TICKETTYPE)) ||
                            		BuildTickets.TYPE_CLOUDOPS.equals(ticket.get(StateConstants.TICKETTYPE)) ||
                            		BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || 
                            		BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || 
                            		BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || 
                            		BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))
                            		) {
                            	ctx.changeJobData(JobStatusEnum.ERROR, 
                                        "Failure creating ticket. A Breakfix ticket " + ticket.get(StateConstants.ID) +" is already opened for the asset " + assetid);
                                ctx.setResult(jsonResult);
                                return false;
                            }
                        }
                    }
                    TraceAndSnowService traceService = TraceAndSnowService.getService();
                    
                    String extraInfo = SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
					description = description + "\n" + extraInfo;
					
                    id = traceService.createBreakfix(rackid, assetid, assettag, 
                        ip, cos, rresource, title, description, BuildTickets.TYPE_BREAKFIX, subtype, null, app, faults, 
                        ctx.getJobStateData().getOwner(), null, null, null, null);
                } else if (REMEDIATION.SEARCHTICKET.toString().equalsIgnoreCase(type)) {
                    TraceAndSnowService traceService = TraceAndSnowService.getService();
                    id = traceService.createSASRV(rackid, assetid, assettag, 
                        ip, cos, rresource, title, description, 
                        TraceAndSnowService.SEARCH_TYPE, TraceAndSnowService.SEARCH_SUBTYPE,
                        TraceAndSnowService.SEARCH_APP, faults, ctx.getJobStateData().getOwner(),
                        null, null, StringUtils.isBlank(app) ? TicketPriority.STANDARD : TicketPriority.valueOf(TraceAndSnowService.sasrvTicketPriority(app).toUpperCase()));
                } else if (REMEDIATION.JIRATICKET.toString().equalsIgnoreCase(type)) {
                    JiraClient jclient = JiraClient.getJiraClient();
                    id = jclient.createTicket(JiraClient.TYPES.ILCM, rackid, assetid, 
                        ip, cos, title, description, ctx.getJobStateData().getOwner());
                } else if (REMEDIATION.HADOOPTICKET.toString().equalsIgnoreCase(type)) {
                    JiraClient jclient = JiraClient.getJiraClient();
                    EntityResult nodeserver = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), SOURCE.DEFAULT);
					if (nodeserver != null && nodeserver.getTotalNum() == 1) {
						String fqdn = nodeserver.getSingle().get("fqdn");
						String keyword = "Reparo found host up: FQDN: "+fqdn;
						EntityResult openTickets = jclient.findOpenTicketsWithKeyword(JiraClient.TYPES.DPE, keyword);
						if(openTickets!=null && openTickets.getTotalNum()>0){
							id = openTickets.getFirst().get("jira_id");
							ctx.changeJobData(JobStatusEnum.EXECUTING, "Existing ticket  " + type + " found on " + assetid + " : " + id+". Skip create new.");
						}else{
							id = jclient.notifyHadoopHostUp(rackid, assetid, fqdn);
						}
					}   
                } else {
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                        "Failure creating ticket. Unexpected " + type + 
                        " ticket. Contact the reparo team " + 
                        PaasContext.getProperty("ctx.email"));
                    ctx.setResult(jsonResult);
                    return false;
                }

                if (StringUtils.isBlank(id) || StringUtils.startsWithIgnoreCase(id, "Failure creating ticket")) {
                	if(StringUtils.isBlank(id)) {
                		ctx.changeJobData(JobStatusEnum.ERROR, "Failure creating " + type + " ticket, service API failed.  Contact the reparo team " + PaasContext.getProperty("ctx.email"));
                	}else {
                		ctx.changeJobData(JobStatusEnum.ERROR, id);
                	}
                    ctx.setResult(jsonResult);
                    return false;
                }

                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "Ticket  " + type + " created on " + assetid + " : " + id);
                return true;
            } catch (Exception xe) {
                String msg = "Error creating " + type + " ticket";
                LOG.ERROR(this, xe, msg);
                ctx.changeJobData(JobStatusEnum.ERROR, xe, msg);
            }
            return false;
        } catch (Exception e) {
            jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            ctx.setResult(jsonResult);
            LOG.ERROR(this, e, "Create Ticket failure: " + ctx.getJobId().toString());
            ctx.changeJobData(JobStatusEnum.ERROR, e, "Failure creating ticket");
            return false;
        } finally {
            rt.stop();
        }
    }
}
