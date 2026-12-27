package com.ebay.cloud.reparo.api;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.helpers.TicketReport;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

/**
 * Ticket APIs
 */
@SwaggerDefinition(tags = @Tag(name = "Tickets",
        description = "Breakfix/SITES tickets (ServiceNow/Jira): create tickets, check for existing tickets on an asset, and ticket reports."))
@Api(value = "/tickets", tags = "Tickets")
@Path ("/tickets")
public class Tickets {

    /**
     * Find all Trace SASRV and Jira tickets created by reparo.
     *
     * @param filter   Assets to filter on in ui (optional).
     * @param op       default to be "and" filter
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    public Response tickets(
        @QueryParam("filter") String filter,
        @QueryParam("op") String op,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("tickets", 
            PaasContext.getProperty("trace.user"), uriInfo, headers, request);
        r.setFilter(filter);
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TICKETS_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The tickets index is currently offline.");
                return r.finish(output, callback, "/dashboard/tickets.jsp");
            }
            EntityResult result = IndexManager.getInstance().tickets(r.getSource());
            if (!StringUtils.isBlank(filter)) {
            	result = result.applyFilter(filter, "or".equalsIgnoreCase(op));
            }
            r.setResult(result);
            r.setLabel(PaasContext.getProperty("trace.user"));
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Ticket find failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/tickets.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/tickets.jsp");
    }

    /**
     * Create a Trace SASRV or Jira ticket.
     *
     * @param type  The ticket type: Trace | Jira
     * @param assetid  The assetid identifies the asset we are opening the ticket against
     * @param assettag  The tag associated with the asset
     * @param rackid  The rackid to which the asset resides
     * @param fqdn The hostname of the node server
     * @param nodeserverip The IP of the node server
     * @param cos  The class of service: Production, Pre-Production, QA, Sandbox, Secure
     * @param rresource  The reserved resource of the asset.
     * @param title  The title of the ticket being opened
     * @param description  A detailed description of the ticket
     * @param subtype  Fault subtype(optional): BootStrap | Provisioning
     * @param app  Application type: Other | Hadoop | Cassini
     * @param movetosacheck Move the node server to SACHECK
     * @param movetomaintenance Move the asset to Maintenance
     * @param notify Notification list to add to cc when creating ticket (Trace only)
     * @param parentTicketId Parent ticket to associate this ticket with.
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param priority Form parameter: priority
     * @param category Form parameter: category
     * @param faults Form parameter: faults
     * @param ignorevmcheck Form parameter: ignorevmcheck
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("create")
    @Produces("application/json")
    public Response createTicket(
        @FormParam("type") String type,
        @FormParam("assetid") String assetid,
        @FormParam("assettag") String assettag,
        @FormParam("rackid") String rackid,
        @FormParam("fqdn") String fqdn,
        @FormParam("nodeserverip") String nodeserverip,
        @FormParam("cos") String cos,
        @FormParam("rresource") String rresource,
        @FormParam("title") String title,
        @FormParam("priority") String priority,
        @FormParam("description") String description,
        @FormParam("subtype") String subtype,
        @FormParam("app") String app,
        @FormParam("category") String category,
        @FormParam("faults") String faults,
        @FormParam("movetosacheck") String movetosacheck,
        @FormParam("movetomaintenance") String movetomaintenance,
        @FormParam("ignorevmcheck") String ignorevmcheck,
        @FormParam("notify") String notify,
        @FormParam("parentTicketId") String parentTicketId,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("createTicket", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);
        
        try {
            Validate.notEmpty(type, "The ticket type may not be empty.");
            Validate.notEmpty(assetid, "The assetid may not be empty.");
            Validate.notEmpty(assettag, "The assettag may not be empty.");
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.notEmpty(cos, "The cos may not be empty.");
            Validate.notEmpty(title, "The title may not be empty.");
            //Validate.notEmpty(description, "The description may not be empty.");
//            Validate.notEmpty(subtype, "The subtype may not be empty.");
            //Validate.notEmpty(app, "The app may not be empty.");
//            if (!r.hasPermission(request, false)) {
//                return r.finish(null, callback, "/dashboard/index.jsp");
//            }
            
            if(StringUtils.isBlank(description) || StringUtils.equalsIgnoreCase(description, "undefined")) {
            	 StringBuilder des = new StringBuilder();
            		des.append(" Rack:").append(rackid).append("\n").append("Asset:").append(assetid).append("\n");
            		if (!StringUtils.isBlank(StringUtils.defaultString(cos))) {
            			des.append("COS: ").append(StringUtils.defaultString(cos)).append("\n");
            		}
            		if (!StringUtils.isBlank(rresource)) {
            			des.append("Resource: ").append(rresource).append("\n");
            		}
            		if (!StringUtils.isBlank(nodeserverip)) {
            			des.append("IP: ").append(nodeserverip).append("\n");
            		}
            		if (!StringUtils.isBlank(fqdn)) {
            			des.append("Server: ").append(fqdn).append("\n");
            		}
            		if (!StringUtils.isBlank(app)) {
            			des.append("Application: ").append(app).append("\n");
            		}
            		if (!StringUtils.isBlank(assettag)) {
            			des.append("Tag: ").append(assettag).append("\n\n\n");
            		}
            		des.append("Reason entered by user: ").append(title).append("\n");
            		
            		description = des.toString();
            		
            		description = description + "\n" + SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
            		description += "\nPlease contact "+r.getUser()+" if you have any questions about this ticket.";
            		
            	    
            }
            if(StringUtils.isBlank(category)) {
            	category = "Unknown";
            }
            if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)||BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)) {
            	EntityResponse s = new EntityResponse("asset", assetid, null, null, null);
				int vmcount = Assets.loadAsset(s, rackid.trim(), assetid.trim(), false, false, false);
				EntityResult result = s.getResult();
				Entity asset = result.getSingle();
				String adminstatus = null;
				if (asset.hasSingleChild("phy_server")) {
					Entity nodeServer = asset.getSingleChild("phy_server");
					adminstatus = nodeServer.get(StateConstants.ADMINSTATUS);
					if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)) {
						subtype = "PostProvision";
					}
				}else {
					if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)) {
						subtype = "WarmCache";
					}
				}
				
            	IndexManager indexManager = IndexManager.getInstance();
                EntityResult tresult = indexManager.tickets(indexManager.getMaster(), assetid, true);
                if (tresult != null && tresult.getTotalNum() > 0) {
                    for (Entity ticket : tresult.getResult()) {
                        if (BuildTickets.TYPE_CLOUDIAAS.equals(ticket.get(StateConstants.TICKETTYPE)) ||
                        		BuildTickets.TYPE_CLOUDOPS.equals(ticket.get(StateConstants.TICKETTYPE))) {
                        	r.getStatus().setMessage("Failure creating breakfix ticket. A jira ticket " + ticket.get(StateConstants.ID) +" is already opened for the asset " + assetid);
                            r.getStatus().setStatusCode(PaasStatus.ERROR);
                            return r.finish(null, callback, null);
                        }else if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))) {
                        	r.getStatus().setMessage("Failure creating breakfix ticket. A breakfix ticket " + ticket.get(StateConstants.ID) +" is already opened for the asset " + assetid);
                            r.getStatus().setStatusCode(PaasStatus.ERROR);
                            return r.finish(null, callback, null);
						}
                        
                    }
                }else if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && "NORMAL".equalsIgnoreCase(adminstatus) && !ServletUtils.parseBoolean(movetosacheck)) {
                    r.getStatus().setMessage("Failure creating cold breakfix ticket, server adminstatus is in NORMAL.");
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    return r.finish(null, callback, null);
                }else if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && vmcount>0 && !"checked".equalsIgnoreCase(ignorevmcheck)) {
                   
                }else if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && "NORMAL".equalsIgnoreCase(adminstatus) && !ServletUtils.parseBoolean(movetosacheck)) {
                    r.getStatus().setMessage("Failure creating cold breakfix ticket, server adminstatus is in NORMAL.");
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    return r.finish(null, callback, null);
                }
                
                try {	                    
        			if(StringUtils.endsWith(rackid, "00:00")) {            				        				
        				 r.getStatus().setMessage("Not allowed to create ticket as rack is in storage location "+rackid);
                         r.getStatus().setStatusCode(PaasStatus.ERROR);
                         return r.finish(null, callback, null);
        			}
                }catch(Exception ignore) {}
                
                try {	     
                	List<Entity> entities = SnowClient.getService().queryWCStateById(assetid);
					if(entities!=null && entities.size()>0) {						
						String substate = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");						
						if(StringUtils.equalsIgnoreCase(substate, "FailinPlace")) {
							r.getStatus().setMessage("Not allowed to create ticket as capacity substate is FailinPlace");
	                        r.getStatus().setStatusCode(PaasStatus.ERROR);
	                        return r.finish(null, callback, null);
						}						
					}        			
                }catch(Exception ignore) {}
                
                
                TraceAndSnowService traceService = TraceAndSnowService.getService();
                String extraInfo = SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
				description = description + "\n" + extraInfo;
				
				String msg = "This asset will be scheduled for tech refresh within 1 month. Please only continue with breakfix if absolutely necessary.";
				try {
			        Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackid), false);
			        Calendar c = Calendar.getInstance();
			        c.setTime(new Date());
			        c.add(Calendar.DATE, 30);
			        if(logicalTR.before(c.getTime())) {
			        	description = description + "\n" + msg;
			        }
				}catch(Exception ignore) {}
				
				
				TicketPriority ticketPriority = null;
				try {
					ticketPriority = priority==null ? TicketPriority.STANDARD : TicketPriority.valueOf(priority.toUpperCase());
				} catch (Exception e) {
					LOG.ERROR(this, e, "Priority transform failed.");
					ticketPriority = TicketPriority.STANDARD;
				}
				String tid = traceService.createBreakfix(rackid, assetid, assettag,
	                    nodeserverip, cos, rresource, title, description, type, subtype, category, 
	                    app, faults, r.getUser(), notify, null, parentTicketId, ticketPriority);
				
				String scId = null;
				try {
					
					if(SnowClient.isSnowTicket(tid)) {
						Thread.sleep(5000);
						scId = TraceAndSnowService.getService().getScTaskTicketNumber(tid);
						if(StringUtils.isBlank(scId)){
							Thread.sleep(5000);
							scId = TraceAndSnowService.getService().getScTaskTicketNumber(tid);								
						}
					}
				}catch(Exception ignore) {}
				
				if(StringUtils.isNotBlank(scId)) {
					r.setId(scId);
				}else {
					r.setId(tid);
				}
                if(StringUtils.isNotBlank(r.getId()) && !StringUtils.startsWithIgnoreCase(r.getId(),"Failure creating ticket:")){
                	movetomaintenance = "true";
                	if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)){
	                	try {
							LifeCycleManager.getInstance().saveState(assetid, LCMState.InRepair, "reparo_admin");
							AssetLifeManager.getInstance().addLifeStatus(assetid, "createTickets", LifeStatusDetail.Operation.FUNCTION, LCMState.InRepair, true, "marked to InRepair by create breakfix tickets api");
						} catch (Exception e) {
							LOG.ERROR(this, String.format("%s lcm status written failed %s",assetid, LCMState.InRepair));
						}
                	}else{
                		movetomaintenance = "false";
                		try {
							LifeCycleManager.getInstance().saveState(assetid, LCMState.DownGraded, "reparo_admin");
							AssetLifeManager.getInstance().addLifeStatus(assetid, "createTickets", LifeStatusDetail.Operation.FUNCTION, LCMState.DownGraded, true, "marked to DownGraded by create livebreakfix tickets api");
						} catch (Exception e) {
							LOG.ERROR(this, String.format("%s lcm status written failed %s",assetid, LCMState.DownGraded));
						}
                	}
                }
                changeStatus(r, assetid, nodeserverip, movetosacheck, movetomaintenance);
            } else if (REMEDIATION.SEARCHTICKET.toString().equalsIgnoreCase(type)) {
                TraceAndSnowService traceService = TraceAndSnowService.getService();
                String extraInfo = SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
				description = description + "\n" + extraInfo;
                r.setId(traceService.createSASRV(rackid, assetid, assettag,
                    nodeserverip, cos, rresource, title, description, 
                    TraceAndSnowService.SEARCH_TYPE, TraceAndSnowService.SEARCH_SUBTYPE, 
                    TraceAndSnowService.SEARCH_APP, faults, r.getUser(), notify, 
                    parentTicketId, StringUtils.isBlank(app) ? TicketPriority.STANDARD : ("Hadoop".equalsIgnoreCase(app) ? TicketPriority.HIGH : TicketPriority.STANDARD)));
                changeStatus(r, assetid, nodeserverip, movetosacheck, movetomaintenance);
            } else if (REMEDIATION.JIRATICKET.toString().equalsIgnoreCase(type)) {
                JiraClient jclient = JiraClient.getJiraClient();
                r.setId(jclient.createTicket(JiraClient.TYPES.ILCM,
                    rackid, assetid, nodeserverip, cos, 
                    title, description, r.getUser()));
                changeStatus(r, assetid, nodeserverip, movetosacheck, movetomaintenance);
            } else if (REMEDIATION.HADOOPTICKET.toString().equalsIgnoreCase(type)) {
                JiraClient jclient = JiraClient.getJiraClient();
                r.setId(jclient.notifyHadoopHostUp(rackid, assetid, fqdn));
                changeStatus(r, assetid, nodeserverip, movetosacheck, movetomaintenance);
            } else {
                r.getStatus().setMessage("Failure creating ticket. Unexpected ticket type '" + 
                    type + "' contact the reparo team " + PaasContext.getProperty("ctx.email"));
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(null, callback, null);
            }

            if (r.getId() == null || StringUtils.startsWithIgnoreCase(r.getId(),"Failure creating ticket:")) {
            	String message = "Failure creating ticket, please contact the reparo team " + PaasContext.getProperty("ctx.email");
            	if(StringUtils.startsWithIgnoreCase(r.getId(),"Failure creating ticket:")) {
            		message = r.getId();
            	}
                r.getStatus().setMessage(message);
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(null, callback, null);
            } 

            String msg = getString(r);
            r.getStatus().setMessage(msg);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Ticket create failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }

        return r.finish(null, callback, null);
    }

    private static String getString(PaasResponse r) {
        String msg;
        if(r.getId().startsWith("SCTASK")){
            msg = "Submitted successfully. Ticket ID: " + r.getId();
        } else {
            msg = "Submitted successfully. Warning! ServiceNow is still creating this ticket. "
                          + "It is advised to confirm the ticket was successfully created after some time by click "
                          + "<a href='https://ebayinc.service-now.com/nav_to.do?uri=%2Fsc_task.do?sysparm_query=x_ebay_message_bus_msb_transaction_id%3D"+ r.getId()+"'>here</a>.";
        } return msg;
    }

//    /**
//     * Rerun diagnostics and open a Trace SASRV or Jira ticket if appropriate.  This is
//     * used by the nightly breakfix diagnostics to open tickets automatically.
//     *
//     * @param rackid  The rackid to which the asset resides
//     * @param assetid  The assetid identifies the asset we are opening the ticket against
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("autoticket/{rackid}/{assetid}")
//    @Produces("application/json")
//    public Response autoTicket(
//        @PathParam("rackid") final String rackid,
//        @PathParam("assetid") final String assetid,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("autoTicket", assetid, uriInfo, headers, request);
//        r.setLabel(assetid);
//        r.setParent(rackid);
//        try {
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(assetid, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
//
//            if (!r.hasPermission(request, false)) {
//                return r.finish(null, callback, null);
//            }
//
//            if (JobsManager.getInstance().isHealthy(r)) {
//            	JobsManager.getInstance().ticket(r, assetid, rackid);
//            }
//
//            if (r.getId() == null) {
//                r.getStatus().setStatusCode(PaasStatus.ERROR);
//                r.getStatus().setMessage("Failure creating ticket, please contact the reparo team " + PaasContext.getProperty("ctx.email"));
//                return r.finish(null, callback, null);
//            }
//
//            r.getStatus().setMessage("Ticket creation successfully initiated.");
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Ticket create failure: " + uriInfo.getPath());
//            return r.finish(null, callback, null, e);
//        }
//        return r.finish(null, callback, null);
//    }

    /**
     * Determine if a ticket is open on an Asset and return that ticket if found.
     * Returns 200 with the ticket in the ID of the response if a ticket is found
     * or 404 if not found.
     *
     * @param assetid  The assetid identifies the asset we are opening the ticket against
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("exists/{assetid}")
    @Produces("application/json")
    public Response ticketExists(
        @PathParam("assetid") final String assetid,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("ticketExists", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setId(null);
        try {
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

            if (!IndexManager.getInstance().hasIndex(r.getSource(), 
                    IndexManager.TYPEAHEAD_INDEX) ||
                !IndexManager.getInstance().hasIndex(r.getSource(),
                    IndexManager.TICKETS_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search or tickets index is currently offline.");
                return r.finish(null, callback, null);
            }

            Entity ticket = IndexManager.getInstance().ticket(r.getSource(), assetid.trim());
            if (ticket != null) {
                r.setId(ticket.getName());
                r.getStatus().setMessage("Ticket open on asset.");
                r.getStatus().setStatusCode(PaasStatus.OK);
                r.setResult(new EntityResult(ticket));
                return r.finish(null, callback, null);
            }

            r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
            r.getStatus().setMessage("No ticket found on asset.");
            return r.finish(null, callback, null);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Ticket lookup failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }
    }
    
    
    
//    @GET
//    @Path("realtime/exists/{assetid}")
//    @Produces("application/json")
//    public Response ticketRealtimeExists(
//        @PathParam("assetid") final String assetid,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("ticketRealtimeExists", assetid, uriInfo, headers, request);
//        r.setLabel(assetid);
//        r.setId(null);
//        try {
//            Validate.notEmpty(assetid, "assetid may not be empty");
//            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
//
//            List<Entity> list = SnowClient.getService().queryOpenBreakfixTicketByAssetId(assetid.trim());
//			if(list!=null && list.size()>0) {
//				Entity ticket = list.get(0);
//				r.setId(ticket.getName());
//                r.getStatus().setMessage("Ticket open on asset.");
//                r.getStatus().setStatusCode(PaasStatus.OK);
//                r.setResult(new EntityResult(ticket));
//                return r.finish(null, callback, null);
//			}
//
//            r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
//            r.getStatus().setMessage("No ticket found on asset.");
//            return r.finish(null, callback, null);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Ticket lookup failure: " + e.getMessage());
//            return r.finish(null, callback, null, e);
//        }
//    }
//
//
//    @GET
//    @Path("realtime/{ticketid}")
//    @Produces("application/json")
//    public Response ticketRealtime(
//        @PathParam("ticketid") final String ticketid,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("ticketRealtime", ticketid, uriInfo, headers, request);
//        r.setLabel(ticketid);
//        r.setId(null);
//        try {
//            Validate.notEmpty(ticketid, "ticketid may not be empty");
//
//            List<Entity> list = SnowClient.getService().queryScTaskByIdOrNumber(ticketid);
//			if(list!=null && list.size()>0) {
//				Entity ticket = list.get(0);
//				r.setId(ticket.getName());
//                r.getStatus().setMessage("Ticket found.");
//                r.getStatus().setStatusCode(PaasStatus.OK);
//                r.setResult(new EntityResult(ticket));
//                return r.finish(null, callback, null);
//			}
//
//            r.getStatus().setStatusCode(PaasStatus.NOTFOUND);
//            r.getStatus().setMessage("No ticket found on asset.");
//            return r.finish(null, callback, null);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Ticket lookup failure: " + e.getMessage());
//            return r.finish(null, callback, null, e);
//        }
//    }
//
//    /**
//     * Creates a JIRA task for the DPE team to mark this hadoop asset as healhty.
//     *
//     * @param rackid   The rackid
//     * @param assetid  The assetid
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("hadoopHealthy/{rackid}/{assetid}")
//    @Produces("application/json")
//    public Response hadoopHealthy(
//        @PathParam("rackid") final String rackid,
//        @PathParam("assetid") final String assetid,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("hadoopHealhty", assetid, uriInfo, headers, request);
//        r.setLabel(assetid);
//        r.setParent(rackid);
//        try {
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(assetid, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
//
//            if (!r.hasPermission(request, false)) {
//                return r.finish(null, callback, null);
//            }
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", assetid));
//                Entity asset = result.getSingle();
//                if (asset == null) {
//                    r.getStatus().setStatusCode(PaasStatus.ERROR);
//                    r.getStatus().setMessage("Asset not found: " + rackid + "/" + assetid);
//                    return r.finish(null, callback, null);
//                } else {
//                    Assets.assetExtensions(r.getSource(), asset);
//                }
//            	String ticketId = null;
//                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
//                final Entity nodeServer = noderesult.getFirst();
//                if (nodeServer != null) {
//                    JiraClient jclient = JiraClient.getJiraClient();
//                    ticketId = jclient.notifyHadoopRobotJira(rackid, assetid,
//                        nodeServer.get(StateConstants.FQDN),
//                        asset.get(StateConstants.MODEL), "");
//                    r.setId(ticketId);
//                }
//
//                if (r.getId() == null) {
//                    r.getStatus().setStatusCode(PaasStatus.ERROR);
//                    r.getStatus().setMessage("Failure creating Jira task, please contact the reparo team " + PaasContext.getProperty("ctx.email"));
//                    return r.finish(null, callback, null);
//                } else {
//                	r.getStatus().setMessage("JIRA task [" + ticketId + "] was successfully created.");
//                	r.getStatus().setStatusCode(PaasStatus.OK);
//                }
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Ticket create failure: " + uriInfo.getPath());
//            return r.finish(null, callback, null, e);
//        }
//        return r.finish(null, callback, null);
//    }
//    /**
//	 * Close a Jira ticket.
//	 *
//	 * @param JiraIDs  The input jira ticket IDs separated with comma
//     * @param inputComment  The input comment provided by user
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//	 */
//	@POST
//	@Path("closejira")
//	@Produces("application/json")
//	public Response closeJiraTicket(
//			@FormParam("JiraIDs") String JiraIDs,
//			@FormParam("inputComment") String inputComment,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("closeJiraTicket", inputComment,
//				uriInfo, headers, request);
//		int successTickets = 0, failedTickets = 0;
//		try {
//			Validate.notEmpty(JiraIDs, "JiraIDs may not be empty");
//			Validate.notEmpty(inputComment, "comment may not be empty");
//
//			if (!r.hasPermission(request, false)) {
//				return r.finish(output, callback,
//						"/dashboard/tools/closejiratickets.jsp");
//			}
//			StringBuilder failedTicketIds = new StringBuilder();
//
//			JiraClient jclient = JiraClient.getJiraClient();
//			for (String jid : JiraIDs.split("[\\s,]+")) {
//				//Validate.isTrue(Validator.isILCM(jid), "This is not an ILCM ticket: " + jid);
//				if (!jclient.closeJiraTicket(jid, inputComment, r.getUser())) {
//					failedTicketIds.append(jid);
//					failedTicketIds.append(",");
//					failedTickets++;
//				}
//				else {
//					successTickets++;
//				}
//			}
//
//			Entity ticketmessage = new Entity(Entity.JIRA_SERVICE,
//					"ticketinfo", "ticketmessage");
//			ticketmessage.set("failed", Integer.toString(failedTickets));
//			ticketmessage.set("success", Integer.toString(successTickets));
//			ticketmessage.set("failedTickets", failedTicketIds.toString());
//			EntityResult entityresult = new EntityResult();
//			entityresult.setResult(ticketmessage);
//
//			r.setResult(entityresult);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Closing tickets failed: " + uriInfo.getPath());
//			return r.finish(output, callback,
//					"/dashboard/tools/closejiratickets.jsp", e);
//		}
//
//		return r.finish(output, callback,
//				"/dashboard/tools/closejiratickets.jsp");
//	}
	
	/**
     * Generate ticket report details for all breakfix tickets.
     *
     * @param manufacturer  The manufacturer of the asset
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("ticketreport")
    @Produces("application/json")
	public Response breakfixTicketReport(
			@QueryParam("manufacturer") String manufacturer,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("breakfixTicketReport", null,
				uriInfo, headers, request);
		try {
			Entity report = null;
			TicketReport ticketreport = new TicketReport(r.getSource(), manufacturer);
			ticketreport.buildReport();
			report = ticketreport.getReport();
			r.setResult(new EntityResult(report));
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Ticket report failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/ticketreport.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/ticketreport.jsp");
	}
	
	private void changeStatus(PaasResponse r, String assetid, String nodeserverip, 
	        String movetosacheck, String movetomaintenance) {
	    try {
	        if (ServletUtils.parseBoolean(movetosacheck)) {
	            StateUpdate.setAdminstatus(nodeserverip, "SACHECK",
	                    r.getUser(), "SACHECK manual change");
	        }
	        
	        if (ServletUtils.parseBoolean(movetomaintenance)) {
	            StateUpdate.setHealthstatus(assetid, "Maintenance", 
	                    r.getUser(), "Maintenance manual change.");
	        }
	    } catch(Exception e) {
	        LOG.ERROR(this, e, "Failed changing the status for: " + assetid);
	    }
	}
	
	/**
     * Generate custom ticket report.
     *
     * @param filter   Filter the jobs based on the condition
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("customticketreport")
    @Produces("application/json")
    public Response customTicketReport(
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("customticketreport", 
            null, uriInfo, headers, request);
        try {
            Entity report = null;
            EntityResult customTicketReport = null;
            CacheManager cache = CacheManager.getInstance();
            if (cache.isRunning() && (Entity)cache.get("customticketreport") != null) {
                report = (Entity)cache.get("customticketreport");
                r.setResult(new EntityResult(report));
                r.getStatus().setStatusCode(PaasStatus.OK);
                LOG.DEBUG(this, "CustomTicketReport served from cache.");
            } else {
                if (StringUtils.isNotBlank(filter)) {
                    TicketReport customreport = new TicketReport(r.getSource(), null);
                    customTicketReport = customreport.customReport(filter);
                    cache.set("customticketreport", report, CacheManager.REPORT_TIMEOUT); 
                    r.setResult(customTicketReport);
                    r.getStatus().setStatusCode(PaasStatus.OK);
                } else {
                    r.setResult(new EntityResult());
                    r.getStatus().setStatusCode(PaasStatus.OK);
                }  
                LOG.DEBUG(this, "TicketReport not served from cache.");
            }            
        } catch (Exception e) {
            LOG.ERROR(this, e, "Ticket report failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/ticketreport.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/customticketreport.jsp");
    }
    
}

