package com.ebay.cloud.reparo.snow.service;

import java.io.File;
import java.nio.file.Files;
import java.rmi.RemoteException;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.xml.rpc.ServiceException;

import org.apache.axis.AxisFault;
import org.apache.axis.AxisProperties;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.collections.CollectionUtils;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.ecam.EcamHealth;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.SnowClient.Category;
import com.ebay.cloud.reparo.snow.SnowClient.QueryType;
import com.ebay.cloud.reparo.snow.SnowClient.SubType;
import com.ebay.cloud.reparo.snow.SnowClient.Type;
import com.ebay.cloud.reparo.snow.SnowClient.UpdateType;
import com.ebay.cloud.reparo.snow.validation.ErrorAssetList;
import com.ebay.cloud.reparo.snow.validation.ILOMCheckLocator;
import com.ebay.cloud.reparo.snow.validation.ILOMCheckPortType;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.snow.validation.TraceServiceCRAgent;
import com.ebay.cloud.reparo.snow.validation.TraceTicketEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.trace.ws.client.common.vo.KeyValue;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class TraceAndSnowService{
    private static TraceAndSnowService s_service = null;

    private final static int MAX_SUMMARY = PaasContext.getIntProperty("trace.summary.length", 56);
    public static final String PENDING_HWE_REVIEW_PREFIX = "Pending HWE Review - ";
    private static int TRACE_SLA_DAYS = PaasContext.getIntProperty("trace.sla.days", 7);
    private final static int TRACE_TIMEOUT = PaasContext.getIntProperty("trace.timeout", 80);
    

    public final static String SEARCH_TYPE = PaasContext.getProperty("trace.search.type", "System Configuration");
    public final static String SEARCH_SUBTYPE = PaasContext.getProperty("trace.search.subtype", "OS");
    public final static String SEARCH_APP = PaasContext.getProperty("trace.search.app", "Cassini");
    public final static String UNKNOWN_APP = PaasContext.getProperty("trace.unknown.app", "Other");
    public final static String OTHER_SUBTYPE = PaasContext.getProperty("trace.other.subtype", "Other");
    
    public final static String STATUS_SCHEDULED = "Approved/Scheduled";
    public final static String STATUS_READYTOSTART = "ReadyToStart";
    public final static String STATUS_COMPLETE = "Complete";
    public final static String CLOSE_COMPLETE = "Task completed as planned";
    public final static String CLOSE_CANCELLED = "Task no longer needed";
    public final static String CLOSE_ERROR = "Task rolled back/incomplete";
    public final static boolean TRACE_ENABLE = PaasContext.getBooleanProperty("trace.enable", true);

    public TraceAndSnowService() throws Exception {
        TraceServiceCRAgent.initialize();
    }

    public static synchronized TraceAndSnowService getService() throws Exception {
        if (s_service == null) {
            LOG.INFO(TraceAndSnowService.class, "Initialized Trace ActiveMQ Service");
            s_service = new TraceAndSnowService();
            if(PaasContext.isDev()&&NetworkUtil.NETWORK_PROXY_ENABLED&&StringUtils.isNotBlank(NetworkUtil.HTTP_PROXY_SERVER)&&NetworkUtil.HTTP_PROXY_PORT!=0){
                System.out.println("Proxy enabled");
                AxisProperties.getProperties().put("proxySet","true");
                AxisProperties.setProperty("http.proxyHost", NetworkUtil.HTTP_PROXY_SERVER);
                AxisProperties.setProperty("http.proxyPort", String.valueOf(NetworkUtil.HTTP_PROXY_PORT));
            }

        }
        return s_service;
    }
    
    // UT only
    public static void setService(TraceAndSnowService ts) {
    	s_service = ts;
    }
    
    public boolean isTraceEnabled(){
    	if (PaasContext.getBooleanProperty("trace.enable", true)){
    		return true;
    	}else{
    		return false;
    	}
    }
    
    public boolean isSnowDecommEnabled(){
    	if (PaasContext.getBooleanProperty("snow.decomm.enable", true)){
    		return true;
    	}else{
    		return false;
    	}
    }
    
    public boolean isCreateTicketAllowed() {
    	LOG.INFO(this, "Checking MMI for production: " + PaasContext.isProduction());
        if (!PaasContext.isProduction()) {
            return true;
        }
        Future<Boolean> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(1);
        try {
        	boolean isallowed = true;
        	String url = PaasContext.getProperty("mmi.check.url", "https://mmiapi.vip.ebay.com/api/change/check");
        	String resp = NetworkUtil.perform(url, 60000);
        	LOG.INFO(this, "MMI check response: " + resp);
    		if (StringUtils.containsIgnoreCase(resp, "CHANGE STOPPED")) {
    			isallowed = false;
    		}
            LOG.INFO(this, "Checking MMI change allowed: " + isallowed);
            return isallowed;
        } catch (TimeoutException ex) {
            LOG.WARN(this, ex, "isStopChange timed out");
        } catch (InterruptedException e) {
            LOG.WARN(this, e, "isStopChange interrupted/failed");
        } catch (Exception e) {
            LOG.WARN(this, e, "isStopChange failed to execute");
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return true;
    }

    private String findParentTicket(final String rackid, final String ticketid) {
        if (!StringUtils.isBlank(ticketid)) {
            return ticketid;
        }

        IndexManager indexManager = IndexManager.getInstance();
        Entity ticket = indexManager.ticket(indexManager.getMaster(), rackid);
        if (ticket != null && !StringUtils.isBlank(ticket.get(StateConstants.ID))) {
            String id = ticket.get(StateConstants.ID);
            if (!StringUtils.isBlank(id)) {
                return id;
            }
        }    
        return "";
    }
    
    private String getRequesterLogin(final String user) {
        if (!StringUtils.isBlank(user) && !user.startsWith("_")) {
            return user;
        }
        return PaasContext.getProperty("trace.user");
    }

    public String createSASRV(final String rackid, final String assetid, 
        final String assettag, final String ip, final String cos, 
        final String rresource, final String title, 
        final String description, String type, final String subtype, 
        final String app, final String faults, final String user, 
        final String notify, final String parentTicketId, TicketPriority priority) throws Exception {
    	
    	LOG.DEBUG(this, "Create SASRV " + type + "/" + subtype + 
                " Trace ticket: RACK:" + rackid + " " + assetid);

        StringBuilder tbuf = new StringBuilder();
        tbuf.append("Remediation");
        if (user != null) {
            tbuf.append(" (user ").append(user).append(")");
        } else {
            tbuf.append(" (automated)");
        }
        tbuf.append(" RACK:").append(rackid).append(" ").append(assetid);
        if (!StringUtils.isBlank(ip) && !"undefined".equalsIgnoreCase(ip)) {
            tbuf.append(" ").append(ip);
        }
        tbuf.append(" ").append(title).append("\n");

        SnowClient.Type sType = SnowClient.Type.Breakfix;
        SnowClient.SubType sSubType = SnowClient.SubType.Validation;
        
        if(TraceAndSnowService.SEARCH_TYPE.equalsIgnoreCase(type)){
        	sType = SnowClient.Type.Breakfix;
            sSubType = SnowClient.SubType.Validation;
        }else if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)){
        	sType = SnowClient.Type.LiveBreakfix;
            sSubType = SnowClient.SubType.PreserveData;
        }
        try {
        	sSubType = SnowClient.SubType.valueOf(subtype);
		} catch (Exception ignore) {}
        
        String summary = tbuf.toString();
        if (summary.length() > MAX_SUMMARY) {
            summary = summary.substring(0, MAX_SUMMARY);
        }

        String cc = "";
        if (!StringUtils.isBlank(notify)) {
            cc = notify;
        } else if (user != null && !user.startsWith("_")) {
            cc = user;
        }

        String region = StateServerUtil.getRackTLA(rackid);

        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        String sasrv_priority = null;
        int p = 3;
        if (priority==null) {
        		sasrv_priority = sasrvTicketPriority(app);
        		if (StringUtils.isBlank(sasrv_priority)) {
        			sasrv_priority = TicketPriority.STANDARD.value();
        		}
        } else {
        		sasrv_priority = priority.value();        		
        }
        switch(sasrv_priority){
			case "Low":
				p=4;
				break;
			case "Standard":
				p=3;
				break;
			case "High":
				p=2;
				break;
			case "Urgent":
				p=1;
				break;			
		}
        LOG.DEBUG(this, "SASRV ticket priority : " + sasrv_priority);
		
    	String id = null;
        try{
        	id = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, sType, sSubType, null, summary, description, assetid, region, p, user, cc, null, false);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
    	
    	if(StringUtils.isBlank(id) && isTraceEnabled()){
	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", summary.trim().replace((char) 0x0, ' ')),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment", 
	                (cos.equals("Production") || cos.equals("Secure")) ? "Production" : "QA"),
	            new KeyValue("type", type),
	            new KeyValue("subtype", subtype),
	            new KeyValue("Application", app),
	            new KeyValue("operating_system", "UNIX/Linux"),
	            new KeyValue("detailed_description", description),
	            new KeyValue("requested_due_date", dueDate),
	//            new KeyValue("sysadminservice_priority", ("Hadoop".equalsIgnoreCase(app) ? "High" : "Standard")),
	            new KeyValue("sysadminservice_priority", sasrv_priority),
	            new KeyValue("requester_login", getRequesterLogin(user)),
	            new KeyValue("software_release_train", "N/A"),
	            new KeyValue("cc", cc),
	            new KeyValue("rr_label", StringUtils.isNotBlank(rresource) ? rresource : "RR-Global-Prod"),
	            new KeyValue("region", StringUtils.isNotBlank(region) ? region.toUpperCase() : "PHX"),
	            new KeyValue("asset_tag", StringUtils.isNotBlank(assettag) ? assettag : ""),
	            new KeyValue("parent_task_id", findParentTicket(rackid, parentTicketId))
	        };
	
	        LOG.DEBUG(this, "Create SASRV " + type + "/" + subtype + ": " + summary);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SASRV", 
	                        fParams);
	                }
	            });
	            id = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "Trace SASRV " + type + "/" + subtype + ": " + id +
	                " created: RACK:" + rackid + " " + assetid);	            
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createSASRV timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createSASRV interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createSASRV failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
        
    	}

    	if (!StringUtils.isBlank(id) && !StringUtils.startsWithIgnoreCase(id, "Failure creating ticket") && 
                !StringUtils.isBlank(faults) &&
                !FaultReport.REMEDIATION.HEALTHY.toString().equals(faults)) {
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.ticket,
            MessagingManager.TYPE.ASSET, assetid,
            id + " Ticket Faults [" + faults + "]",
            (StringUtils.isBlank(user) ? "_REPARO_ADMIN" : user));
        }
        return id;
    }
    
    public static String sasrvTicketPriority(String domainName) {
    		DomainConfig config = DomainConfigManager.getInstance().getDomainConfig(domainName);
    		String returnVal = null;
    		if(config!=null) {
    			returnVal = config.getString("sasrv.ticket.priority");
    		}
    		return StringUtils.isBlank(returnVal) ? TicketPriority.STANDARD.value() : returnVal;
    }

    /**
     * Find the open trace ticket id for the given asset
     * @return ticket id linked to the asset, otherwise null
     * */
    public String findOpenTicketForAsset(String assetid){
        List<Entity> tickets = LifeCycleManager.getInstance().getTickets(assetid);
        if(CollectionUtils.isNotEmpty(tickets)){
            for(Entity ticket : tickets){
                if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))){
                    if(Boolean.parseBoolean(ticket.get("resolved"))){
                        continue;
                    }else{
                        return ticket.get(StateConstants.TICKET_ID);
                    }
                }
            }
        }
        return null;
    }


    
    
    public String createReseatTicket(final String stype, final String rackid, final String assetid, final String serial,
            final String assettag, final String parentTag, final String user, final String notify, final String parentTaskId, final boolean portDown) throws Exception { 
            LOG.DEBUG(this, "Create Site Reseat Trace ticket: RACK:" + rackid + " " + assetid);
           
            String region = StateServerUtil.getRegion(rackid);
            if(StringUtils.containsIgnoreCase(region, "AMS04")) {
            	return null;
            }
           	String type="Troubleshoot Hardware";
            String subType = "Power - Cycle, On, Off";
            String title1 = "Hard power cycle server and gather some additional observations | "+rackid+" "+assetid;
            String description1 = "Please hard power cycle this server and gather some additional observations per the steps below. You are clear to proceed at any time."
            		+"\n1) Note any fault lights or network link issues on the server in the ticket msg log"
					+"\n2) If the link is down on the server side, please trace to the switch side and note the switch name / port / and link status (dark, amber, etc.) in the ticket and please try reseating the server side cable to re-establish link."
					+"\n3) Pull power cords from server and wait 30 secs to ensure system is completely powered off"
					+"\n4) Plug power cords back into system and press the power button to power the system back on"
					+"\n5) Check again for any fault or link light issues and note any discrepancies in the ticket"
					+"\n\nLocation: "+rackid
					+"\nAsset Tag: "+assettag
					+"\nParent Tag: "+parentTag
					+"\nS/N: "+serial
					;
            String title2 = "Reseat server and gather some additional observations | "+rackid+" "+assetid;
            String description2 = "Please reseat this server blade and gather some additional observations per the steps below. You are clear to proceed at any time. "
            		+"\n1) Note any fault lights or network link issues on the server in the ticket msg log"
					+"\n2) If the link is down on the server side, please trace to the switch side and note the switch port link status (dark, amber, etc.) in the ticket and please try reseating the server side cable to re-establish link."
					+"\n3) Pull blade out of parent chassis, wait 30 seconds"
					+"\n4) Push Blade back into enclosure and press power button on blade to ensure it comes back online"
					+"\n5) Check again for any fault or link lights issues and note any discrepancies in the ticket"
					+"\n\nLocation: "+rackid
					+"\nAsset Tag: "+assettag
					+"\nParent Tag: "+parentTag
					+"\nS/N: "+serial
					;
            String title = title1;
            String description = description1;
            if("blade".equalsIgnoreCase(stype)){
            	title = title2;
            	description = description2;
            }
            
            if(portDown) {
	            title = "Troubleshoot link down server AT: "+assettag+" in "+rackid;
	            description = "<b>A link down network connection has been detected on the following server. Please perform the following troubleshooting steps:</b>"
	            		+"\n\n1) Confirm that the server does indeed have a link down connection. If all connections are link up, note that and resolve your ticket. If one of the steps below restores the network link, please note what was done and resolve your ticket."
	            		+"\n2) Attempt to restore the link with a hard power cycle (if standalone server) or reseat (if blade server) and make sure the server is powered on"
						+"\n3) Trace out the cable from the server nic to the switch port and note if the switch port is link up, dark or amber"
						+ "\n\n    If amber: Note the switch port in the ticket notes and resolve stating the switch port is amber"
						+ "\n    If link UP: Note the switch port in the ticket notes and resolve stating the switch port is link UP"
						+ "\n\n    <b>If dark: proceed to next steps</b>"
						+"\n4) Reseat the server side cable"
						+"\n5) If NOT a breakout/octopus cable (cable that fans out to more than the server below), attempt to reseat the cable at the switch side"
						+"\n6) Replace the cable if it will NOT affect other servers (for example not breakout cable)"
						+"\n7) If the link is still down we need to determine if it is a switch side or server side problem. Please use all available tools such as a linkrunner, etc. to test the server side and switch side port to determine where the link issue lies."
						+"\n8) Note all actions performed and test results and resolve ticket"
						+"\n\nLocation: "+rackid
						+"\nAsset ID: "+assetid
						+"\nAsset Tag: "+assettag
						+"\nParent Tag: "+parentTag
						+"\nS/N: "+serial
						;
            }
            
            if (title.length() > MAX_SUMMARY) {
            	title = title.substring(0, MAX_SUMMARY);
            }

            String cc = "";
            if (!StringUtils.isBlank(notify)) {
                cc = notify;
            } else if (user != null && !user.startsWith("_")) {
                cc = user;
            }

            
            String ticketid = null;
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DATE, TRACE_SLA_DAYS);
            String dueDate = DateUtil.traceFormat(c);
            String sasrv_priority = TicketPriority.STANDARD.value();
            int p = 3;
            LOG.DEBUG(this, "SASRV ticket priority : " + sasrv_priority);
            
            
            try{
            	if(StringUtils.isNotBlank(parentTaskId)) {
            		ticketid = SnowClient.getService().createStandardRequestWithParent(SnowClient.Category.DataCenter, SnowClient.Type.Troubleshoot, SnowClient.SubType.Assets, null, title, description, assetid, region, p, null, cc, null, parentTaskId, true);
            	}else {
            		ticketid = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, SnowClient.Type.Troubleshoot, SnowClient.SubType.Assets, null, title, description, assetid, region, p, null, cc, null, true);
            	}
            }catch(Exception e){
            	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
            }
            
            if(StringUtils.startsWithIgnoreCase(ticketid, "Failure creating ticket")) {
            	ticketid = null;
            }
        	
        	if(StringUtils.isBlank(ticketid) && isTraceEnabled()){
            
	            final KeyValue[] fParams = new KeyValue[] {
	                new KeyValue("title", title),
	                new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	                new KeyValue("environment","Production"),
	                new KeyValue("type", type),
	                new KeyValue("subtype", subType),                                
	                new KeyValue("detailed_description", description.trim().replace((char) 0x0, ' ')),
	                new KeyValue("requested_due_date", dueDate),               
	                new KeyValue("siteservice_priority", sasrv_priority),
	                new KeyValue("requester_login", getRequesterLogin(user)),
	                new KeyValue("software_release_train", "N/A"),
	                new KeyValue("cc", cc),
	                new KeyValue("requester_contact_info", cc),     
	                new KeyValue("custom_type", StringUtils.isNotBlank(region) ? region.toUpperCase() : ""),                               
	            };
	
	            LOG.DEBUG(this, "Creating Sites Reseat: " + title);
	            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	            Future<String> future = null;
	            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	            try {
	                future = executor.submit(new Callable<String>() {
	                    public String call() throws Exception {
	                        return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SITES", 
	                            fParams);
	                    }
	                });
	                ticketid = future.get(timeout, TimeUnit.SECONDS);
	                LOG.INFO(this, "Sites reseat ticket: " + ticketid +
	                    " created: RACK:" + rackid + " " + assetid);            
	                
	                                           
	            } catch (TimeoutException ex) {
	                LOG.WARN(this, ex, "createReseat timed out");
	            } catch (InterruptedException e) {
	                LOG.WARN(this, e, "createReseat interrupted/failed");
	            } catch (Exception e) {
	                LOG.WARN(this, e, "createReseat failed to execute");
	            } finally {
	                if (future != null && !future.isDone()) {
	                    future.cancel(true);
	                }
	                executor.shutdownNow();
	            }
        	}

        	if (!StringUtils.isBlank(ticketid) && !StringUtils.startsWithIgnoreCase(ticketid, "Failure creating ticket")) {
        		try{
        			MessagingManager.getInstance().send(MessagingManager.CATEGORY.ticket,
                    MessagingManager.TYPE.ASSET, assetid,
                    ticketid + " Reseat Ticket Created",
                    (StringUtils.isBlank(user) ? "_REPARO_ADMIN" : user));
        		}catch(Exception ignore){}
            }
        	
            return ticketid;
    }
    

    
    public String createSwitchDownTicket(final String switchId, final String rackid, final String user, final String notify) throws Exception {
            LOG.DEBUG(this, "createSwitchDownTicket: rack:" + rackid + " " + switchId);            
           	String type="Troubleshooting";
            String subType = "Connectivity Problems";
            String title = (StringUtils.isBlank(switchId)?rackid:switchId) + " - all servers on switch unreachable"+(StringUtils.isBlank(switchId)?". LOM vlan not found in cms for this rack.":"");
            
            String description = (StringUtils.isBlank(switchId)?rackid:switchId) + " - all servers on switch unreachable"+(StringUtils.isBlank(switchId)?". LOM vlan not found in cms for this rack.":"")
            		+"\nThis is the management ToRS switch for rack "+rackid+". Currently all servers in this rack are unreachable by ping to their lom dhcp ip. It looks like this is a switch issue."
					+"\nThis is preventing remediation / breakfix of some servers in this rack as we need the management connection functional to remediate the servers that are down."
					+"\nPlease use this link to verify and close when loms are back to be pingable. https://reparo.stratus.ebay.com/reparo/assets/"+rackid;
					;
            
                        
            if (title.length() > MAX_SUMMARY) {
            	title = title.substring(0, MAX_SUMMARY);
            }

            String cc = "";
            if (!StringUtils.isBlank(notify)) {
                cc = notify;
            } else if (user != null && !user.startsWith("_")) {
                cc = user;
            }

            String ticketid = null;
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DATE, TRACE_SLA_DAYS);
            String dueDate = DateUtil.traceFormat(c);
            String sasrv_priority = TicketPriority.HIGH.value();
            int p = 2;
            try{
            	ticketid = SnowClient.getService().createStandardRequest(SnowClient.Category.NetworkEngSite, SnowClient.Type.Investigation, SnowClient.SubType.Assets, null, title, description, "", "", p, null, cc, null, true);
            }catch(Exception e){
            	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
            }
            
            if(StringUtils.startsWithIgnoreCase(ticketid, "Failure creating ticket")) {
            	ticketid = null;
            }
            
        	if(StringUtils.isBlank(ticketid) && isTraceEnabled()){
	            final KeyValue[] fParams = new KeyValue[] {
	                new KeyValue("title", title),
	                new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	                new KeyValue("environment","Production"),
	                new KeyValue("type", type),
	                new KeyValue("subtype", subType),                                
	                new KeyValue("detailed_description", description.trim().replace((char) 0x0, ' ')),
	                new KeyValue("requested_due_date", dueDate),               
	                new KeyValue("networkservice_priority", sasrv_priority),
	                new KeyValue("requester_login", getRequesterLogin(user)),
	                new KeyValue("software_release_train", "N/A"),
	                new KeyValue("tracker_id","N/A"),
	                new KeyValue("requester_contact_info", cc),     
	            };
	
	            LOG.DEBUG(this, "Creating Network Switch Down Ticket: " + title);
	            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	            Future<String> future = null;
	            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	            try {
	                future = executor.submit(new Callable<String>() {
	                    public String call() throws Exception {
	                        return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_NETWK", 
	                            fParams);
	                    }
	                });
	                ticketid = future.get(timeout, TimeUnit.SECONDS);
	                LOG.INFO(this, "Network switch down ticket: " + ticketid +
	                    " created: RACK:" + rackid + " " + switchId);            
	                
	                                           
	            } catch (TimeoutException ex) {
	                LOG.WARN(this, ex, "createSwitchDownTicket timed out");
	            } catch (InterruptedException e) {
	                LOG.WARN(this, e, "createSwitchDownTicket interrupted/failed");
	            } catch (Exception e) {
	                LOG.WARN(this, e, "createSwitchDownTicket failed to execute");
	            } finally {
	                if (future != null && !future.isDone()) {
	                    future.cancel(true);
	                }
	                executor.shutdownNow();
	            }
        	}

            return ticketid;
    }
    
    
    
    public String createDHCPOfferUnreachableTicket(final String assetId, final String title, final String user, final String notify) throws Exception {
        LOG.DEBUG(this, "createDHCPOfferUnreachableTicket: asset:" + assetId);
       
       	String type="Troubleshooting";
        String subType = "Connectivity Problems";                
        String description = title        		
				+"\nThis error is detected by investigating recent dhcp log."
				;
        
        String t = title;
        if (title.length() > MAX_SUMMARY) {
        	t = title.substring(0, MAX_SUMMARY);
        }

        String cc = "";
        if (!StringUtils.isBlank(notify)) {
            cc = notify;
        } else if (user != null && !user.startsWith("_")) {
            cc = user;
        }

        String ticketid = null;
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        String sasrv_priority = TicketPriority.HIGH.value();
        int p = 2;
        try{
        	ticketid = SnowClient.getService().createStandardRequest(SnowClient.Category.NetworkEngSite, SnowClient.Type.Investigation, SnowClient.SubType.Assets, null, title, description, "", "", p, null, cc, null, true);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
        if(StringUtils.startsWithIgnoreCase(ticketid, "Failure creating ticket")) {
        	ticketid = null;
        }
        	
    	if(StringUtils.isBlank(ticketid) && isTraceEnabled()){
	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", t),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment","Production"),
	            new KeyValue("type", type),
	            new KeyValue("subtype", subType),                                
	            new KeyValue("detailed_description", description.trim().replace((char) 0x0, ' ')),
	            new KeyValue("requested_due_date", dueDate),               
	            new KeyValue("networkservice_priority", sasrv_priority),
	            new KeyValue("requester_login", getRequesterLogin(user)),
	            new KeyValue("software_release_train", "N/A"),
	            new KeyValue("tracker_id","N/A"),
	            new KeyValue("requester_contact_info", cc),     
	        };
	
	        LOG.DEBUG(this, "createDHCPOfferUnreachableTicket: " + title);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_NETWK", 
	                        fParams);
	                }
	            });
	            ticketid = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "createDHCPOfferUnreachableTicket: " + title +
	                " created: asset:" + assetId);            
	            
	                                       
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createDHCPOfferUnreachableTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createDHCPOfferUnreachableTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createDHCPOfferUnreachableTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return ticketid;
    }
    
    
    
    public String createBreakfix(final String rackid, final String assetid, 
        final String assettag, final String ip, final String cos, 
        final String rresource, String title, 
        String description, String type, final String subtype, final String category, final String app, 
        final String faults, final String user, final String notify, final String assignee,
        final String parentTicketId, TicketPriority priority) throws Exception {
        LOG.DEBUG(this, "Create Breakfix SASRV Trace ticket: RACK:" + rackid + " " + assetid);
        if (priority == null) {
        	priority = TicketPriority.STANDARD;
        }
		boolean pendingHweReview = StringUtils.startsWithIgnoreCase(title, PENDING_HWE_REVIEW_PREFIX);
		if (pendingHweReview) {
			title = title.substring(PENDING_HWE_REVIEW_PREFIX.length()).trim();
		}
        
        SnowClient.Type sType = SnowClient.Type.Breakfix;
        SnowClient.SubType sSubType = SnowClient.SubType.Validation;
        if(TraceAndSnowService.SEARCH_TYPE.equalsIgnoreCase(type)){
        	sType = SnowClient.Type.Breakfix;
            sSubType = SnowClient.SubType.Validation;
        }else if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)){
        	sType = SnowClient.Type.LiveBreakfix;
            sSubType = SnowClient.SubType.PreserveData;
        }
        try {
        	sSubType = SnowClient.SubType.valueOf(subtype);
		} catch (Exception ignore) {}
        
        
        
        StringBuilder tbuf = new StringBuilder();
        
        String vendor = "";
        try{
	        EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetid.toLowerCase(), 1, false);		
			Entity asset = assetresult.getFirst();			
			if(asset!=null){
				vendor = asset.get(StateConstants.MANUFACTURER);
			}
        }catch(Exception ignore){}
        
        if(StringUtils.isNotBlank(vendor)){
        	tbuf.append(vendor+" ");
        }
        
        if(StringUtils.containsIgnoreCase(title, "Passthrough-")) {
        	tbuf.append("Passthrough Remediation");
        	title = title.replace("Passthrough-", "");        	
        }else {
        	tbuf.append("Remediation");
        }
        if (user != null) {
            tbuf.append(" (user ").append(user).append(")");
        } else {
            tbuf.append(" (automated)");
        }
        tbuf.append(" RACK:").append(rackid).append(" ").append(assetid);
        if (!StringUtils.isBlank(ip) && !"undefined".equalsIgnoreCase(ip)) {
            tbuf.append(" ").append(ip);
        }
        tbuf.append(" ").append(title).append("\n");

        String summary = tbuf.toString();
        if (summary.length() > MAX_SUMMARY) {
            summary = summary.substring(0, MAX_SUMMARY);
        }

        String cc = "";
        if (!StringUtils.isBlank(notify)) {
            cc = notify;
        } else if (user != null && !user.startsWith("_")) {
            cc = user;
        }

        String region = StateServerUtil.getRackTLA(rackid);

        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        String sasrv_priority = null;
        int p = 3;
        if (priority==null) {
        		sasrv_priority = sasrvTicketPriority(app);
        		if (StringUtils.isBlank(sasrv_priority)) {
        			sasrv_priority = TicketPriority.STANDARD.value();
        		}
        } else {
        		sasrv_priority = priority.value();
        }
        
	    switch(sasrv_priority){
			case "Low":
				p=4;
				break;
			case "Standard":
				p=3;
				break;
			case "High":
				p=2;
				break;
			case "Urgent":
				p=1;
				break;			
		}
        LOG.DEBUG(this, "SASRV ticket priority : " + sasrv_priority);
        
        try {
	    	net.sf.json.JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
			if(userData!=null && StringUtils.containsIgnoreCase(userData.toString(), "harvest_open\":true")) {
				summary = "Pending Part Harvest - "+summary;
				description = "Pending Part Harvest\n"+description;
			}
    	}catch(Exception ignore) {}

		if (pendingHweReview) {
			summary = PENDING_HWE_REVIEW_PREFIX + summary;
			description = "Pending HWE Review - need keep this ticket open until HWE finish investigation\n" + description;
			if (summary.length() > MAX_SUMMARY) {
				summary = summary.substring(0, MAX_SUMMARY);
			}
		}

		// Best-effort PI / ECAM health for BreakFix ticket description
        try {
            String locationid = Validator.getRackLocation(rackid);
            if (EcamHealth.isEcamSite(locationid)) {
                Map<EcamHealth.ATTRIBUTE, String> attrs = EcamHealth.getRackAttributes(locationid);
                String summaryText = attrs.get(EcamHealth.ATTRIBUTE.HEALTH_SUMMARY);
                if (StringUtils.isBlank(summaryText)) {
                    summaryText = "N/A";
                }
                String healthUrl = attrs.get(EcamHealth.ATTRIBUTE.HEALTH_URL);
                description += "\n\nPI Rack Environmental Health Summary: " + summaryText;
                if (StringUtils.isNotBlank(healthUrl)) {
                    // SnowClient builds the ticket JSON, so raw AF-path backslashes would be invalid escapes
                    String encodedHealthUrl = healthUrl.replace("\\", "%5C");
                    description += "\nPI Rack Link: " + encodedHealthUrl;
                } else {
                    description += "\nPI Rack Link: unavailable";
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to append ECAM PI health to BreakFix for rack " + rackid);
        }
                
        //description = description + "\n\nDCTS Work Summary:\n\nDCTS TROUBLESHOOTING STEPS/ACTIONS:\n\nDCTS TROUBLESHOOTING SUMMARY:\n\nDCTS LOGS SPECIFIC TO THE ROOT CAUSE:\n\n--END DCTS Work Summary";
        //description = description + "\n\nSMC WORK SUMMARY:\n\nSMC TROUBLESHOOTING STEPS/ACTIONS:\n\nSMC TROUBLESHOOTING SUMMARY:\n\nSMC LOGS SPECIFIC TO THE ROOT CAUSE:\n\n--END SMC WORK SUMMARY";
        	
        description += "\n\nDCTS Work Summary:\r\n" + 
        		"DCTS TROUBLESHOOTING STEPS/ACTIONS:\r\n" + 
        		"1 <Case problem statement summary>\r\n" + 
        		"2 <Error validation steps>\r\n" + 
        		"2a\r\n" + 
        		"2b\r\n" + 
        		"2c\r\n" + 
        		"…\r\n" + 
        		"2d See dcts_rcl Excerpt logs showing the HW/Logical Issue section for root cause of the Logical/HW issue\r\n" + 
        		"3 <Dispatch to either SMC or L1 or other dependencies like network, sites and other teams>\r\n" + 
        		"3a <Other dependency dispatch - multiple dispatches>\r\n" + 
        		"3b <enumerate all your dependencies one line item at a time>\r\n" + 
        		"…\r\n" + 
        		"4 <Dependency validation steps eg. SMC and/or IH4WS>\r\n" + 
        		"4a <Add more if there are many other dependencies>\r\n" + 
        		"4b <ensure to provide the detailed steps of the dependency one line item at a time\r\n" + 
        		"…\r\n" + 
        		"5 Component location identification\r\n" + 
        		"e.g.\r\n" + 
        		"CPU0, CPU1, CPU2\r\n" + 
        		"PSU0, PSU1, PSU3\r\n" + 
        		"DIMM SLOT#1, DIMM SLOT#2, DIMM SLOT#4\r\n" + 
        		"NIC0, NIC1, NIC2\r\n" + 
        		"DISK0, DISK1, DISK2, DISK3\r\n" + 
        		"FAN0, FAN1, FAN2\r\n" + 
        		"GPU0, GPU1, GPU2, GPU3\r\n" + 
        		"\r\n" + 
        		"6 See dcts_rcl Excerpt logs showing the HW/Logical Issue is fixed section to see validation logs\r\n" + 
        		"DCTS TROUBLESHOOTING SUMMARY:\r\n" + 
        		"DCTS LOGS SPECIFIC TO THE ROOT CAUSE:\r\n" + 
        		"Excerpt logs showing the HW/Logical Issue\r\n" + 
        		"<provide root case logs that shows the error here. Ensure to provide multiple set of logs if the ticket is having multiple issues >\r\n" + 
        		"Excerpt logs showing the HW/Logical Issue is fixed\r\n" + 
        		"<provide logs here showing that the previous error is no longer present. If there are multiple issues, ensure to show all logs that reference to those issues>\r\n" + 
        		"\r\n" + 
        		"NOTE - For full logs, go to the ticket number and see the bottom of ticket description\r\n" + 
        		"\r\n" + 
        		"--END DCTS Work Summary\r\n" + 
        		"\r\n" + 
        		"SMC WORK SUMMARY:\r\n" + 
        		"SMC TROUBLESHOOTING STEPS/ACTIONS:\r\n" + 
        		"SMC TROUBLESHOOTING SUMMARY:\r\n" + 
        		"SMC LOGS SPECIFIC TO THE ROOT CAUSE:\r\n" + 
        		"--END SMC WORK SUMMARY\r\n" + 
        		"\r\n" + 
        		"FULL LOGS:\r\n" + 
        		"Full logs showing the HW/Logical Issue\r\n" + 
        		"<ensure to provide multiple set of logs if the ticket was having multiple issues>\r\n" + 
        		"Full logs showing the HW/Logical Issue is fixed\r\n" + 
        		"< ensure to provide multiple set of logs if the ticket was having multiple issues>";
        
        
        String id = null;
        try{
        	id = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, sType, sSubType, category, summary, description, assetid, region, p, user, cc, assignee, false);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
    	
    	if(StringUtils.isBlank(id) && isTraceEnabled()){
	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", summary),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment", 
	                (cos.equals("Production") || cos.equals("Secure")) ? "Production" : "QA"),
	            new KeyValue("type", type),
	            new KeyValue("subtype", subtype),
	            new KeyValue("Application", app),
	            new KeyValue("operating_system", "UNIX/Linux"),
	            new KeyValue("detailed_description", description.trim().replace((char) 0x0, ' ')),
	            new KeyValue("requested_due_date", dueDate),
	//            new KeyValue("sysadminservice_priority", ("Hadoop".equalsIgnoreCase(app) ? "High" : priority.trim())),
	            new KeyValue("sysadminservice_priority", sasrv_priority),
	            new KeyValue("requester_login", getRequesterLogin(user)),
	            new KeyValue("software_release_train", "N/A"),
	            new KeyValue("cc", cc),
	            new KeyValue("rr_label", StringUtils.isNotBlank(rresource) ? rresource : "RR-Global-Prod"),
	            new KeyValue("region", StringUtils.isNotBlank(region) ? region.toUpperCase() : "PHX"),
	            new KeyValue("asset_tag", StringUtils.isNotBlank(assettag) ? assettag : ""),
	            new KeyValue("parent_task_id", findParentTicket(rackid, parentTicketId))
	        };
	 
	        LOG.DEBUG(this, "Creating Breakfix SASRV: " + summary);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SASRV", 
	                        fParams);
	                }
	            });
	            id = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "Breakfix trace ticket: " + id +
	                " created: RACK:" + rackid + " " + assetid);	            
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createBreakfix timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createBreakfix interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createBreakfix failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}
    	
    	if (!StringUtils.isBlank(id) && !StringUtils.startsWithIgnoreCase(id, "Failure creating ticket") && !StringUtils.isBlank(faults) && !FaultReport.REMEDIATION.HEALTHY.toString().equals(faults)) {
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.ticket,MessagingManager.TYPE.ASSET, assetid, id+" Breakfix Faults [" + faults + "]",
            (StringUtils.isBlank(user) ? "_REPARO_ADMIN" : user));
        }

        return id;
    }
    
    /**
     * create live bf tickets for psu alerts
     * @param chassis
     * @param assets
     * @param user
     * @return
     */
    public String createSensorChassisAlertTicket(final String rackid,final String server,final String serialNum,final String parentTag,final String chassisLocation,final List<Entity> assetsList,final String sensorType,final String description,final String user,final boolean isChassis){
    	LOG.DEBUG(this, "Create sensor alerts ticket for chassis :"+server);
    	StringBuffer tBuffer = new StringBuffer();
    	tBuffer.append(sensorType);
    	List<String> assetids = new ArrayList<>();
    	for(int i = 0 ; i < assetsList.size() ; i++){
    		assetids.add(assetsList.get(i).getName());
    	}
    	if(isChassis){
    		tBuffer.append(" Faulty  for assets [ ").append(StringUtils.join(assetids, ",")).append(" ] within the chassis : ").append(server).append(" on the rack : ").append(rackid);
    	}else{
    		tBuffer.append(" Faulty  for assets [ ").append(StringUtils.join(assetids, ",")).append(" ] ").append(" on the rack : ").append(rackid);
    	}
    	
    	if(StringUtils.isNotBlank(user)){
    		tBuffer.append("(user ").append(user).append(")\n");
    	}else{
    		tBuffer.append(" (automated)\n");
    	}
    	
    	String summary = tBuffer.toString();
        if (summary.length() > MAX_SUMMARY) {
            summary = summary.substring(0, MAX_SUMMARY);
        }
        tBuffer.append("Rack : ").append(rackid).append("\n");
        if(isChassis){
        	  tBuffer.append("Chassis : ").append(server).append("\n");
              tBuffer.append("Chassis Serial Num: ").append(serialNum).append("\n");
              tBuffer.append("Chassis ParentTag: ").append(parentTag).append("\n");
              tBuffer.append("Location Code: ").append(chassisLocation).append("\n");
        }else{
              tBuffer.append("Asset Serial Num: ").append(serialNum).append("\n");
              tBuffer.append("Asset ParentTag: ").append(parentTag).append("\n");
        }
        tBuffer.append("Issued asset detailed list: \n");
        for(int i = 0; i < assetsList.size() ; i++){
        	Entity asset = assetsList.get(i);
        	tBuffer.append(asset.getName()).append("\t").append(asset.get(StateConstants.SERIAL)).append("\t").append(asset.get(StateConstants.TAG)).append("\n");
        }
        
        tBuffer.append("desc: ").append(description).append("\n");
        
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        int p = 3;
        String id = null;
        try{
        	id = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, SnowClient.Type.LiveBreakfix, SnowClient.SubType.PreserveData, null, summary, description, server, "", p, null, user, null, false);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
        
    	if(StringUtils.isBlank(id) && isTraceEnabled()){
        
	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", summary),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment","Production"),
	            new KeyValue("type", BuildTickets.TYPE_LIVEBREAKFIX),
	            new KeyValue("subtype", sensorType+" hot fix"),
	            new KeyValue("operating_system", "UNIX/Linux"),
	            new KeyValue("detailed_description", tBuffer.toString()),
	            new KeyValue("requested_due_date", dueDate),
	            new KeyValue("sysadminservice_priority", TicketPriority.STANDARD.value()),
	            new KeyValue("requester_login", getRequesterLogin(user)),
	            new KeyValue("requester_contact_info", PaasContext.getProperty("trace.user"))
	        };
	        
	        LOG.DEBUG(this, "Creating summary " + summary);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SASRV", 
	                        fParams);
	                }
	            });
	            id = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "Trace ticket: " + id +" for "+sensorType+
	                " created: " + id);	            
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return id;
        
    }
    
    
    /**
     * create live bf tickets for psu alerts
     * @param chassis
     * @param assets
     * @param user
     * @return
     */
    public String createSensorRackAlertTicket(final String rackid,final String rackTag, final List<Entity> assetsList,final String serialNum, final String sensorType, String description,final String user,final boolean manual){
    	LOG.INFO(this, "Create sensor alerts ticket for target :"+rackTag);
    	StringBuffer tBuffer = new StringBuffer();
    	tBuffer.append(sensorType);
    	List<String> assetids = new ArrayList<>();
    	for(int i = 0 ; i < assetsList.size() ; i++){
    		String manufacturer = "n/a";
    		try {
    			
	    		EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetsList.get(i).getName().toLowerCase(), 1, false);	            
	            if (sresult != null && sresult.getResult() != null) {
	                for (Entity s : sresult.getResult()) {
	                    if (s.contains(StateConstants.MANUFACTURER)) {
	                    	manufacturer = s.get(StateConstants.MANUFACTURER);
	                    }
	                }
	            }
    		}catch(Exception ignore) {}
    		assetids.add(assetsList.get(i).getName()+"("+manufacturer+")");
    	}
    	if(StringUtils.equalsIgnoreCase(serialNum, "notracklevel") && !Validator.isAsset(rackTag)) {
    		tBuffer.append(" Faulty "+(manual?"for PWR maintenance":"")+"[ ").append("chassis assetID ").append(StateServer.getInstance().getAssetIdByChassisTag(rackTag)).append(" ] ");
    	}else if(StringUtils.equalsIgnoreCase(serialNum, "notracklevel")) {
    		tBuffer.append(" Faulty "+(manual?"for PWR maintenance":"")+"[ ").append("server assetID ").append(StringUtils.join(assetids, ",")).append(" ] ");
    	}else {
    		tBuffer.append(" Faulty "+(manual?"for PWR maintenance":"")+"[ ").append("rack assetID ").append(StateServer.getInstance().getRackAssetIdByRackId(rackid)).append(" ] ");
    	}
    	
    	if(StringUtils.isNotBlank(user)){
    		tBuffer.append("(user ").append(user).append(")\n");
    	}else{
    		tBuffer.append(" (automated)\n");
    	}
    	
    	String summary = tBuffer.toString();
        if (summary.length() > MAX_SUMMARY) {
            summary = summary.substring(0, MAX_SUMMARY);
        }
        tBuffer.append("Rack : ").append(rackid).append("\n");
        if(!StringUtils.equalsIgnoreCase(serialNum, "notracklevel")) {
        	tBuffer.append("Asset Serial Num: ").append(serialNum).append("\n");
        }
        if(StringUtils.equalsIgnoreCase(serialNum, "notracklevel") && Validator.isAsset(rackTag)) {
        	tBuffer.append("Asset ID: ").append(rackTag).append("\n");
        }else if(StringUtils.equalsIgnoreCase(serialNum, "notracklevel")) {
        	tBuffer.append("Chassis Tag: ").append(rackTag).append("\n");
        }else {
        	tBuffer.append("Asset(Rack) Tag: ").append(rackTag).append("\n");
        }
        
        tBuffer.append("Issued asset detailed list: \n");
        for(int i = 0; i < assetsList.size() ; i++){
        	Entity asset = assetsList.get(i);
        	tBuffer.append(asset.getName()).append("\t").append(asset.get(StateConstants.SERIAL)).append("\t").append(asset.get(StateConstants.TAG)).append("\n");
        }
        
        tBuffer.append("desc: ").append(description).append("\n");
        
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        int p = 3;
        if(manual) {
        	p=2;
        }
        String id = null;
        
        try {
	        if(assetsList!=null && assetsList.size()>0) {
	        	id = assetsList.get(0).getName();
	        	if(StringUtils.isNotBlank(id)) {
	        		id = id.toUpperCase();
	        	}
	        	description += ("\nTake "+id+" as an example in this chassis/rack to show details");
	        }
        }catch(Exception ignore) {}
        
        description += ("\n" + SnowTools.addExtraInfoForSASRVTikcet(id, rackid));
		
        
        description += "\n\nDCTS Work Summary:\r\n" + 
        		"DCTS TROUBLESHOOTING STEPS/ACTIONS:\r\n" + 
        		"1 <Case problem statement summary>\r\n" + 
        		"2 <Error validation steps>\r\n" + 
        		"2a\r\n" + 
        		"2b\r\n" + 
        		"2c\r\n" + 
        		"…\r\n" + 
        		"2d See dcts_rcl Excerpt logs showing the HW/Logical Issue section for root cause of the Logical/HW issue\r\n" + 
        		"3 <Dispatch to either SMC or L1 or other dependencies like network, sites and other teams>\r\n" + 
        		"3a <Other dependency dispatch - multiple dispatches>\r\n" + 
        		"3b <enumerate all your dependencies one line item at a time>\r\n" + 
        		"…\r\n" + 
        		"4 <Dependency validation steps eg. SMC and/or IH4WS>\r\n" + 
        		"4a <Add more if there are many other dependencies>\r\n" + 
        		"4b <ensure to provide the detailed steps of the dependency one line item at a time\r\n" + 
        		"…\r\n" + 
        		"5 Component location identification\r\n" + 
        		"e.g.\r\n" + 
        		"CPU0, CPU1, CPU2\r\n" + 
        		"PSU0, PSU1, PSU3\r\n" + 
        		"DIMM SLOT#1, DIMM SLOT#2, DIMM SLOT#4\r\n" + 
        		"NIC0, NIC1, NIC2\r\n" + 
        		"DISK0, DISK1, DISK2, DISK3\r\n" + 
        		"FAN0, FAN1, FAN2\r\n" + 
        		"GPU0, GPU1, GPU2, GPU3\r\n" + 
        		"\r\n" + 
        		"6 See dcts_rcl Excerpt logs showing the HW/Logical Issue is fixed section to see validation logs\r\n" + 
        		"DCTS TROUBLESHOOTING SUMMARY:\r\n" + 
        		"DCTS LOGS SPECIFIC TO THE ROOT CAUSE:\r\n" + 
        		"Excerpt logs showing the HW/Logical Issue\r\n" + 
        		"<provide root case logs that shows the error here. Ensure to provide multiple set of logs if the ticket is having multiple issues >\r\n" + 
        		"Excerpt logs showing the HW/Logical Issue is fixed\r\n" + 
        		"<provide logs here showing that the previous error is no longer present. If there are multiple issues, ensure to show all logs that reference to those issues>\r\n" + 
        		"\r\n" + 
        		"NOTE - For full logs, go to the ticket number and see the bottom of ticket description\r\n" + 
        		"\r\n" + 
        		"--END DCTS Work Summary\r\n" + 
        		"\r\n" + 
        		"SMC WORK SUMMARY:\r\n" + 
        		"SMC TROUBLESHOOTING STEPS/ACTIONS:\r\n" + 
        		"SMC TROUBLESHOOTING SUMMARY:\r\n" + 
        		"SMC LOGS SPECIFIC TO THE ROOT CAUSE:\r\n" + 
        		"--END SMC WORK SUMMARY\r\n" + 
        		"\r\n" + 
        		"FULL LOGS:\r\n" + 
        		"Full logs showing the HW/Logical Issue\r\n" + 
        		"<ensure to provide multiple set of logs if the ticket was having multiple issues>\r\n" + 
        		"Full logs showing the HW/Logical Issue is fixed\r\n" + 
        		"< ensure to provide multiple set of logs if the ticket was having multiple issues>";
        
        try{
        	id = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, SnowClient.Type.LiveBreakfix, SnowClient.SubType.PreserveData, null, summary, description, rackTag, "", p, null, user, null, false);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
        
    	if(StringUtils.isBlank(id) && isTraceEnabled()){
        
	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", summary),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment","Production"),
	            new KeyValue("type", BuildTickets.TYPE_LIVEBREAKFIX),
	            new KeyValue("subtype", sensorType+" hot fix"),
	            new KeyValue("operating_system", "UNIX/Linux"),
	            new KeyValue("detailed_description", tBuffer.toString()),
	            new KeyValue("requested_due_date", dueDate),
	            new KeyValue("sysadminservice_priority", TicketPriority.STANDARD.value()),
	            new KeyValue("requester_login", getRequesterLogin(user)),
	            new KeyValue("requester_contact_info", PaasContext.getProperty("trace.user"))
	        };
	        
	        LOG.DEBUG(this, "Creating summary " + summary);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SASRV", 
	                        fParams);
	                }
	            });
	            id = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "Trace ticket: " + id +" for "+sensorType+
	                " created: " + id);	            
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return id;
        
    }
    
    
    
    public String createLomAlertTicket(final String rackid, final String assetid, final List<Entity> assetsList, final String sensorType, final String description, final boolean isLive){
    	LOG.INFO(this, "Create lom alerts ticket for target :"+assetid);
    	StringBuffer tBuffer = new StringBuffer();
    	tBuffer.append("Offline BMC Remediation – [" + sensorType +"]");
    	List<String> assetids = new ArrayList<>();
    	for(int i = 0 ; i < assetsList.size() ; i++){
    		String manufacturer = "n/a";
    		try {
    			
	    		EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetsList.get(i).getName().toLowerCase(), 1, false);	            
	            if (sresult != null && sresult.getResult() != null) {
	                for (Entity s : sresult.getResult()) {
	                    if (s.contains(StateConstants.MANUFACTURER)) {
	                    	manufacturer = s.get(StateConstants.MANUFACTURER);
	                    }
	                }
	            }
    		}catch(Exception ignore) {}
    		assetids.add(assetsList.get(i).getName()+"("+manufacturer+")");
    	}
    	tBuffer.append(" Faulty [ ").append("server assetID ").append(StringUtils.join(assetids, ",")).append(" ] ");
    	tBuffer.append(" (automated)\n");
    	
    	String summary = tBuffer.toString();
        if (summary.length() > MAX_SUMMARY) {
            summary = summary.substring(0, MAX_SUMMARY);
        }
        
        
        tBuffer.append("Issued asset detailed list: \n");
        for(int i = 0; i < assetsList.size() ; i++){
        	Entity asset = assetsList.get(i);
        	tBuffer.append(asset.getName()).append("\t").append(asset.get(StateConstants.SERIAL)).append("\t").append(asset.get(StateConstants.TAG)).append("\n");
        }
        
        tBuffer.append("desc: ").append(description).append("\n");
        
        
        try {
        	String detail = SnowTools.addExtraInfoForSASRVTikcet(assetid, rackid);
        	tBuffer.append(detail).append("\n");
	        
	    }catch(Exception e) {
	    	tBuffer.append("Rack : ").append(rackid).append("\n");        
	        tBuffer.append("Asset ID: ").append(assetid).append("\n");
	    }
        
        //tBuffer.append("\n\nDCTS Work Summary:\n\nDCTS TROUBLESHOOTING STEPS/ACTIONS:\n\nDCTS TROUBLESHOOTING SUMMARY:\n\nDCTS LOGS SPECIFIC TO THE ROOT CAUSE:\n\n--END DCTS Work Summary");
        //tBuffer.append("\n\nSMC WORK SUMMARY:\n\nSMC TROUBLESHOOTING STEPS/ACTIONS:\n\nSMC TROUBLESHOOTING SUMMARY:\n\nSMC LOGS SPECIFIC TO THE ROOT CAUSE:\n\n--END SMC WORK SUMMARY");

        
        tBuffer.append("\n\nDCTS Work Summary:\r\n" + 
        		"DCTS TROUBLESHOOTING STEPS/ACTIONS:\r\n" + 
        		"1 <Case problem statement summary>\r\n" + 
        		"2 <Error validation steps>\r\n" + 
        		"2a\r\n" + 
        		"2b\r\n" + 
        		"2c\r\n" + 
        		"…\r\n" + 
        		"2d See dcts_rcl Excerpt logs showing the HW/Logical Issue section for root cause of the Logical/HW issue\r\n" + 
        		"3 <Dispatch to either SMC or L1 or other dependencies like network, sites and other teams>\r\n" + 
        		"3a <Other dependency dispatch - multiple dispatches>\r\n" + 
        		"3b <enumerate all your dependencies one line item at a time>\r\n" + 
        		"…\r\n" + 
        		"4 <Dependency validation steps eg. SMC and/or IH4WS>\r\n" + 
        		"4a <Add more if there are many other dependencies>\r\n" + 
        		"4b <ensure to provide the detailed steps of the dependency one line item at a time\r\n" + 
        		"…\r\n" + 
        		"5 Component location identification\r\n" + 
        		"e.g.\r\n" + 
        		"CPU0, CPU1, CPU2\r\n" + 
        		"PSU0, PSU1, PSU3\r\n" + 
        		"DIMM SLOT#1, DIMM SLOT#2, DIMM SLOT#4\r\n" + 
        		"NIC0, NIC1, NIC2\r\n" + 
        		"DISK0, DISK1, DISK2, DISK3\r\n" + 
        		"FAN0, FAN1, FAN2\r\n" + 
        		"GPU0, GPU1, GPU2, GPU3\r\n" + 
        		"\r\n" + 
        		"6 See dcts_rcl Excerpt logs showing the HW/Logical Issue is fixed section to see validation logs\r\n" + 
        		"DCTS TROUBLESHOOTING SUMMARY:\r\n" + 
        		"DCTS LOGS SPECIFIC TO THE ROOT CAUSE:\r\n" + 
        		"Excerpt logs showing the HW/Logical Issue\r\n" + 
        		"<provide root case logs that shows the error here. Ensure to provide multiple set of logs if the ticket is having multiple issues >\r\n" + 
        		"Excerpt logs showing the HW/Logical Issue is fixed\r\n" + 
        		"<provide logs here showing that the previous error is no longer present. If there are multiple issues, ensure to show all logs that reference to those issues>\r\n" + 
        		"\r\n" + 
        		"NOTE - For full logs, go to the ticket number and see the bottom of ticket description\r\n" + 
        		"\r\n" + 
        		"--END DCTS Work Summary\r\n" + 
        		"\r\n" + 
        		"SMC WORK SUMMARY:\r\n" + 
        		"SMC TROUBLESHOOTING STEPS/ACTIONS:\r\n" + 
        		"SMC TROUBLESHOOTING SUMMARY:\r\n" + 
        		"SMC LOGS SPECIFIC TO THE ROOT CAUSE:\r\n" + 
        		"--END SMC WORK SUMMARY\r\n" + 
        		"\r\n" + 
        		"FULL LOGS:\r\n" + 
        		"Full logs showing the HW/Logical Issue\r\n" + 
        		"<ensure to provide multiple set of logs if the ticket was having multiple issues>\r\n" + 
        		"Full logs showing the HW/Logical Issue is fixed\r\n" + 
        		"< ensure to provide multiple set of logs if the ticket was having multiple issues>");
        
                
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        int p = 3;   
        SubType subtype = SnowClient.SubType.PreserveData;
        Type type = SnowClient.Type.LiveBreakfix;
        if(!isLive) {
        	type = SnowClient.Type.Breakfix;
        	subtype = SnowClient.SubType.Validation;
        }
        String id = null;
        try{
        	id = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, type, subtype, null, summary, tBuffer.toString(), assetid, "", p, null, null, null, false);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
        
    	if(StringUtils.isBlank(id) && isTraceEnabled()){
        
	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", summary),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment","Production"),
	            new KeyValue("type", BuildTickets.TYPE_LIVEBREAKFIX),
	            new KeyValue("subtype", sensorType+" hot fix"),
	            new KeyValue("operating_system", "UNIX/Linux"),
	            new KeyValue("detailed_description", tBuffer.toString()),
	            new KeyValue("requested_due_date", dueDate),
	            new KeyValue("sysadminservice_priority", TicketPriority.STANDARD.value()),
	            new KeyValue("requester_login", getRequesterLogin(null)),
	            new KeyValue("requester_contact_info", PaasContext.getProperty("trace.user"))
	        };
	        
	        LOG.DEBUG(this, "Creating summary " + summary);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SASRV", 
	                        fParams);
	                }
	            });
	            id = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "Trace ticket: " + id +" for "+sensorType+
	                " created: " + id);	            
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return id;
        
    }
   

    public String createSECUR(final String srcfqdn, final String dstfqdns, 
        final String cos, final String user) throws Exception {
        LOG.DEBUG(this, "Create SECUR Firewall tickets: " + dstfqdns);

        StringBuilder tbuf = new StringBuilder();
        tbuf.append("Firewall Rules Replicate ticket ");
        if (user != null) {
            tbuf.append(" (user ").append(user).append(")");
        } else {
            tbuf.append(" (automated)");
        }
        tbuf.append(" for new hosts ").append(dstfqdns).append("\n");

        String summary = tbuf.toString();
        if (summary.length() > MAX_SUMMARY) {
            summary = summary.substring(0, MAX_SUMMARY);
        }

        tbuf.append("Please replicate all FW rules on active host ").append(srcfqdn);
        tbuf.append(" to the new host(s).  Note: This ticket request is generated from ");
        tbuf.append("a remediation/migration flex-up task.\n");

        Calendar c = Calendar.getInstance();
        c.add(Calendar.DATE, TRACE_SLA_DAYS);
        String dueDate = DateUtil.traceFormat(c);
        int p = 3;
        String id = null;
        try{
        	id = SnowClient.getService().createStandardRequest(SnowClient.Category.NetworkSecurity, SnowClient.Type.Firewall, SnowClient.SubType.MTLT, null, summary, tbuf.toString(), "", "", p, null, user, null, false);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
    	
    	if(StringUtils.isBlank(id) && isTraceEnabled()){

	        final KeyValue[] fParams = new KeyValue[] {
	            new KeyValue("title", summary),
	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
	            new KeyValue("environment", 
	                (cos.equals("Production") || cos.equals("Secure")) ? "Production" : "QA"),
	            new KeyValue("type", "Firewall"),
	            new KeyValue("subtype", "*Rules or Routing Change"),
	            new KeyValue("detailed_description", tbuf.toString()),
	            new KeyValue("requested_due_date", dueDate),
	            new KeyValue("securityservice_priority", "Standard"),
	            new KeyValue("requester_login", getRequesterLogin(user)),
	            new KeyValue("software_release_train", "N/A"),
	            new KeyValue("GXT", "Other"),
	            new KeyValue("requester_contact_info", PaasContext.getProperty("trace.user"))
	        };
	        
	        LOG.DEBUG(this, "Creating SECUR: " + summary);
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SECUR", 
	                        fParams);
	                }
	            });
	            id = future.get(timeout, TimeUnit.SECONDS);
	            LOG.INFO(this, "Trace ticket: " + id +
	                " Firewall access created: " + dstfqdns);
	            return id;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return id;
    }

    public String createDECOM(final String rackid, final String title, 
        final String description, String disposition, final String datacenter, final String user) 
        throws Exception {
//    	if(isTraceEnabled()){
//	        LOG.DEBUG(this, "Create DECOM Trace ticket, RACK[" + 
//	            datacenter+ "]:" + rackid);
//	
//	        StringBuilder tbuf = new StringBuilder();
//	        tbuf.append("Remediation");
//	        if (user != null) {
//	            tbuf.append(" (user ").append(user).append(")");
//	        } else {
//	            tbuf.append(" (automated)");
//	        }
//	        tbuf.append(" RACK:").append(rackid);
//	        tbuf.append(" ").append(title).append("\n");
//	
//	        String summary = tbuf.toString();
//	        if (summary.length() > MAX_SUMMARY) {
//	            summary = summary.substring(0, MAX_SUMMARY);
//	        }
//	
//			String cc = "";
//			String techDependency = "";
//			String location = "";
//			String healthStatus = "";
//			boolean isTRRack = false;
//	
//			 EntityResult result = StateServer.getInstance().rack(rackid, false, StateServer.SOURCE.DEFAULT);
//			 Entity rack = result.getSingle();
//			 healthStatus = rack.get(StateConstants.HEALTH_STATE);
//			 location = rack.get(StateConstants.LOCATION); 
//			 
//			 //if (PaasContext.getProperty("job.TechrefreshVMShark.racks").indexOf(rackid)>0) {
//			 if (rackid.startsWith("PHX:") || StringUtils.equalsIgnoreCase(healthStatus, "seedetail")) {
//				 isTRRack = true;
//			 }
//			 
//			 if (isTRRack){
//				cc = PaasContext.getProperty("trace.techrefresh.decom.cc");
//				if (rackid.startsWith("PHX:")) {
//					techDependency = "PHX Exit";
//				} else {
//					techDependency = PaasContext.getProperty("trace.techrefresh.decom.techdependency");
//				}
//				//adding prefix for techrefresh racks
//				summary = PaasContext.getProperty("trace.techrefresh.decom.ticket.prefix","[Hero19]") + " " + summary;
//				
//			} else if (user != null && !user.startsWith("_")) {
//				cc = user;
//			}
//	
//			String priority = (isTRRack ? TicketPriority.HIGH : TicketPriority.STANDARD).value();
//			
//	        final KeyValue[] fParams = new KeyValue[] {
//	            new KeyValue("title", summary),
//	            new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
//	            new KeyValue("environment", "Production"),
//	            new KeyValue("type", "RNR"),
//	            new KeyValue("subtype", "In Rack"),
//	            new KeyValue("Disposition", disposition),
//	            new KeyValue("datacenter", datacenter),
//	            new KeyValue("rack_location", location),
//	            new KeyValue("decomservice_priority", priority),
//	            new KeyValue("technical_interdependency", techDependency),
//	            new KeyValue("detailed_description", description),
//	            new KeyValue("requester_login", getRequesterLogin(user)),
//	            new KeyValue("cc", cc)
//	            
//	        };
//	
//	        LOG.DEBUG(this, "Creating DECOM: " + summary);
//	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
//	        Future<String> future = null;
//	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
//	        try {
//	            future = executor.submit(new Callable<String>() {
//	                public String call() throws Exception {
//	                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_DECOM", 
//	                        fParams);
//	                }
//	            });
//	            final String ticketid = future.get(timeout, TimeUnit.SECONDS);
//	            LOG.INFO(this, "Trace ticket: " + ticketid + " created: RACK:" + rackid);
//	            return ticketid;
//	        } catch (TimeoutException ex) {
//	            LOG.WARN(this, ex, "createTicket timed out");
//	            return "Exception: "+ex.getMessage();
//	        } catch (InterruptedException e) {
//	            LOG.WARN(this, e, "createTicket interrupted/failed");
//	            return "Exception: "+e.getMessage();
//	        } catch (Exception e) {
//	            LOG.WARN(this, e, "createTicket failed to execute");
//	            return "Exception: "+e.getMessage();
//	        } finally {
//	            if (future != null && !future.isDone()) {
//	                future.cancel(true);
//	            }
//	            executor.shutdownNow();
//	        }
//    	}
    	
    	if(isSnowDecommEnabled()){
    		return SnowClient.getService().updateDecommTicket(rackid, disposition, title);    		
    	}else{
    		return "Exception: Snow decomm ticket creation disabled.";
    	}
    }

    
    
	public String createSiteServicesRequest(final String title, final String description, String datacenter, String assetTag)
			throws Exception {
		LOG.INFO(this, "Create SITES Trace ticket for asset power off");
		String ticketid = null;
		int p = 3;
		try{
        	ticketid = SnowClient.getService().createStandardRequest(SnowClient.Category.DataCenter, SnowClient.Type.Troubleshoot, SnowClient.SubType.Assets, null, title, description, assetTag, datacenter, p, null, "", null, true);
        }catch(Exception e){
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }
		
		if(StringUtils.startsWithIgnoreCase(ticketid, "Failure creating ticket")) {
			ticketid = null;
		}
		
		if(StringUtils.isBlank(ticketid) && isTraceEnabled()){
			final KeyValue[] fParams = new KeyValue[] { 
					new KeyValue("title", title),
					new KeyValue("site", PaasContext.getProperty("trace.site", "eBay")),
					new KeyValue("environment", "Production"), 
					new KeyValue("type", "Troubleshoot Hardware"),
					new KeyValue("subtype", "Special Request, see description"),
					new KeyValue("detailed_description", description),
					new KeyValue("requester_login", PaasContext.getProperty("trace.user")),
					new KeyValue("requested_due_date", getStandardRequestDueDate()),
					new KeyValue("siteservice_priority", TicketPriority.LOW.value()),
					new KeyValue("custom_type", datacenter),
					new KeyValue("software_release_train", "N/A") };
	
			LOG.DEBUG(this, "Creating SITES: " + title);
			int timeout = PaasContext.getIntProperty("trace.timeout", 80);
			Future<String> future = null;
			final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
			try {
				future = executor.submit(new Callable<String>() {
					public String call() throws Exception {
						return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_SITES", fParams);
					}
				});
				ticketid = future.get(timeout, TimeUnit.SECONDS);
				LOG.INFO(this, "Trace ticket: " + ticketid);				
			} catch (TimeoutException ex) {
				LOG.WARN(this, ex, "createTicket timed out");
			} catch (InterruptedException e) {
				LOG.WARN(this, e, "createTicket interrupted/failed");
			} catch (Exception e) {
				LOG.WARN(this, e, "createTicket failed to execute");
			} finally {
				if (future != null && !future.isDone()) {
					future.cancel(true);
				}
				executor.shutdownNow();
			}
		}
		return ticketid;
	}

    public String createCloudTMAUpdate(final String assetid,
            final String mac_address, final String eth_mac, final String eth1_mac,
            final String asset_tag) throws Exception {
        LOG.DEBUG(this, "Create TMA Cloud Update "+
            assetid +" Values mac_address: " + mac_address +
            ", eth_mac: "+ eth_mac+", eth1_mac: "+eth1_mac +
            ", asset_tag: "+asset_tag);

        if (asset_tag == null) {
            LOG.ERROR(this, "Asset tag passed null");
            throw new Exception("Asset tag cannot be null for TMA update");
        }
        
        String result = null;
		try{			
        	SnowClient.getService().updateTMAStatus(asset_tag,mac_address,"iLomMac");        	
        	result = SnowClient.getService().updateTMAStatus(asset_tag,eth_mac,"eth0");
        }catch(Exception e){
        	result = "snow createStandardRequest failed " + e.getMessage();
        	LOG.ERROR(this, "snow createStandardRequest failed " + e.getMessage());
        }		

        return result;
    }

    public String updateTicket(final String ticketId, final String status,
        final String message) throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){
    		String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"pending_task_number\":\""+status+"\",\"pending_task_type\":\"Other\"");
    		if(StringUtils.isNotBlank(id)) {
    			SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"comments\":\""+message+"\"");
    		}
    		return id;
    	}else{
	        final KeyValue[] params = {
	            new KeyValue("task_id", ticketId),
	            new KeyValue("modifiedBy", "reparo_cloud"),
	            new KeyValue("message_update", message),
	            new KeyValue("sysadminservice_status", "PendingImplementation"),
	            new KeyValue("pending_on", status)};  
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
	                }
	            });
	            return future.get(timeout, TimeUnit.SECONDS);
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "updateTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "updateTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "updateTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
	
	        return null;
    	}
    }
    
    public String updateL2PendingOnStatus(final String ticketId, final String status, final String errormessage, final String category, final String message) throws Exception {
        	if(SnowClient.isSnowTicket(ticketId)){
        		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"category\":\""+category+"\",\"pending_task_number\":\""+status+"\",\"pending_task_type\":\"Other\",\"used_reparo_error_message\":\""+errormessage+"\"");
        		String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"comments\":\""+message+"\"");
        		return id;
        	}else{
    	        final KeyValue[] params = {
    	            new KeyValue("task_id", ticketId),
    	            new KeyValue("modifiedBy", "reparo_cloud"),
    	            new KeyValue("message_update", message),
    	            new KeyValue("sysadminservice_status", "PendingImplementation"),
    	            new KeyValue("pending_on", status)};  
    	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
    	        Future<String> future = null;
    	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
    	        try {
    	            future = executor.submit(new Callable<String>() {
    	                public String call() throws Exception {
    	                return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
    	                }
    	            });
    	            return future.get(timeout, TimeUnit.SECONDS);
    	        } catch (TimeoutException ex) {
    	            LOG.WARN(this, ex, "updateTicket timed out");
    	        } catch (InterruptedException e) {
    	            LOG.WARN(this, e, "updateTicket interrupted/failed");
    	        } catch (Exception e) {
    	            LOG.WARN(this, e, "updateTicket failed to execute");
    	        } finally {
    	            if (future != null && !future.isDone()) {
    	                future.cancel(true);
    	            }
    	            executor.shutdownNow();
    	        }
    	
    	        return null;
        	}
        }
    
    public String updateTicket(final String ticketId, final String pendingOnStatus, String serviceStatus,
            final String message) throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){
    		if(StringUtils.containsIgnoreCase(serviceStatus, "cancel")){
    			serviceStatus = "Closed Skipped";
    		}else if(StringUtils.containsIgnoreCase(serviceStatus, "close") || StringUtils.containsIgnoreCase(serviceStatus, "resolve")){
    			serviceStatus = "Closed Complete";
    		}else if(StringUtils.containsIgnoreCase(serviceStatus, "progress")){
    			serviceStatus = "Work in Progress";
    		}else if(StringUtils.containsIgnoreCase(serviceStatus, "pending")){
    			serviceStatus = "Pending";
    		}else{
    			serviceStatus = "Open";
    		}
    		
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"wfinc_state\":\""+serviceStatus+"\",\"pending_task_number\":\""+pendingOnStatus+"\",\"pending_task_type\":\"Other\"");
    		String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\""+serviceStatus+"\",\"comments\":\""+message+"\"");
    		return id;
    	}else{
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("message_update", message),
                new KeyValue("sysadminservice_status", serviceStatus),
                new KeyValue("pending_on", pendingOnStatus)};  
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<String> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<String>() {
                    public String call() throws Exception {
                    return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
                    }
                });
                return future.get(timeout, TimeUnit.SECONDS);
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "updateTicket timed out");
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "updateTicket interrupted/failed");
            } catch (Exception e) {
                LOG.WARN(this, e, "updateTicket failed to execute");
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }

            return null;
        }
    }
    
    
    public String updateTicket(final String ticketId, final String pendingOnStatus, String serviceStatus, String assignee,
            final String message) throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){
    		if(StringUtils.containsIgnoreCase(serviceStatus, "cancel")){
    			serviceStatus = "Closed Skipped";
    		}else if(StringUtils.containsIgnoreCase(serviceStatus, "close") || StringUtils.containsIgnoreCase(serviceStatus, "resolve")){
    			serviceStatus = "Closed Complete";
    		}else if(StringUtils.containsIgnoreCase(serviceStatus, "progress")){
    			serviceStatus = "Work in Progress";
    		}else if(StringUtils.containsIgnoreCase(serviceStatus, "pending")){
    			serviceStatus = "Pending";
    		}else{
    			serviceStatus = "Open";
    		}
    		
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"wfinc_state\":\""+serviceStatus+"\",\"pending_task_number\":\""+pendingOnStatus+"\",\"pending_task_type\":\"Other\"");
    		String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"assigned_to\":\""+assignee+"\",\"state\":\""+serviceStatus+"\",\"comments\":\""+message+"\"");
    		return id;
    	}else{
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("message_update", message),
                new KeyValue("sysadminservice_status", serviceStatus),
                new KeyValue("pending_on", pendingOnStatus)};  
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<String> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<String>() {
                    public String call() throws Exception {
                    return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
                    }
                });
                return future.get(timeout, TimeUnit.SECONDS);
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "updateTicket timed out");
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "updateTicket interrupted/failed");
            } catch (Exception e) {
                LOG.WARN(this, e, "updateTicket failed to execute");
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }

            return null;
        }
    }
    
    public boolean addAttachment(String taskId, String filename, String content, String index, boolean isFile) {
        try {
        	if(SnowClient.isSnowTicket(taskId)){
        		boolean result = SnowClient.getService().attachFile(SnowClient.QueryType.SCTASK, taskId, filename, content, isFile);        		
        		return result;
        	}else if(isTraceEnabled()){
	            String base64Content = "";
	            if (!isFile) {
	                base64Content = new String(Base64.encodeBase64(content.getBytes()));
	            } else {
	                byte[] bytes = Files.readAllBytes(new File(filename).toPath());
	                base64Content = new String(Base64.encodeBase64(bytes));
	            }
	            String response = NetworkUtil.performTrace("attachment/add", taskId, filename, base64Content, index);
	            JSONObject result = JSONObject.fromObject(response);
	            if(result.containsKey("success")) {
	                return Boolean.getBoolean(result.getString("success"));
	            }
        	}else{
        		return false;
        	}
        } catch (Exception e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        }
        return false;
    }
    
    
    public String updateTicket(final String ticketId, 
        final String message) throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){    		
    		String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"work_notes\":\""+message+"\"");
    		return id;
    	}else {
	        final KeyValue[] params = {
	            new KeyValue("task_id", ticketId),
	            new KeyValue("modifiedBy", "reparo_cloud"),
	            new KeyValue("message_update", message)};  
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<String> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                public String call() throws Exception {
	                return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
	                }
	            });
	            return future.get(timeout, TimeUnit.SECONDS);
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
	        
    	}

        return null;
    }


    //JIRA-3382
    public String clearResolution(final String ticketId)throws Exception{
    	if(SnowClient.isSnowTicket(ticketId)){    		
    		String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"wfinc_u_resolution_type\":\"null\",\"wfinc_u_resolution_subtype\":\"null\"");
    		return id;
    	}else{
	        final KeyValue[] params = {new KeyValue("task_id",ticketId), new KeyValue("modifiedBy","reparo_cloud"),
	                                    new KeyValue("resolution","")};
	
	        int timeout= PaasContext.getIntProperty("trace.timeout",80);
	        Future<String> future=null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout*1000);
	        try {
	            future = executor.submit(new Callable<String>() {
	                @Override
	                public String call() throws Exception {
	                    return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
	                }
	            });
	            return future.get(timeout, TimeUnit.SECONDS);
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return null;
    }


    public String updateTicketHwIssue(final String ticketId, final String message) throws Exception {
        final KeyValue[] params = { new KeyValue("task_id", ticketId), new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("hw_issue", message) };
        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
        Future<String> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
        try {
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                    return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_SASRV", params);
                }
            });
            return future.get(timeout, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            LOG.WARN(this, ex, "createTicket timed out");
        } catch (InterruptedException e) {
            LOG.WARN(this, e, "createTicket interrupted/failed");
        } catch (Exception e) {
            LOG.WARN(this, e, "createTicket failed to execute");
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return null;
    }
    
    public String updateAutoCRTicket(final String ticketId, final String status,
		final String message) throws Exception {
    	
    	if(SnowClient.isSnowTicket(ticketId)){    		
    		String id = SnowClient.getService().updateCRStatusAndComments(ticketId, status, message, null);
    		return id;
    	}else{
			final KeyValue[] params = {
				new KeyValue("task_id", ticketId),
				new KeyValue("modifiedBy", "reparo_cloud"),
				new KeyValue("message_update", message),
				new KeyValue("changeimplementation_status", status)
			};
			int timeout = PaasContext.getIntProperty("trace.timeout", 80);
			Future < String > future = null;
			final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
			try {
				future = executor.submit(new Callable < String > () {
					public String call() throws Exception {
						return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_CHNGE", params);
					}
				});
				return future.get(timeout, TimeUnit.SECONDS);
			} catch (TimeoutException ex) {
				LOG.WARN(this, ex, "autocr update timed out");
			} catch (InterruptedException e) {
				LOG.WARN(this, e, "autocr update interrupted/failed");
			} catch (Exception e) {
				LOG.WARN(this, e, "autocr update failed to execute");
			} finally {
				if (future != null && !future.isDone()) {
					future.cancel(true);
				}
				executor.shutdownNow();
			}
    	}

		return null;
	}
    
    public String updateAutoCRTicketMessage(final String ticketId, final String message) throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){    		
    		String id = SnowClient.getService().updateCRStatusAndComments(ticketId, null, message, null);
    		return id;
    	}else{
    		final KeyValue[] params = {
    			new KeyValue("task_id", ticketId),
    			new KeyValue("modifiedBy", "reparo_cloud"),
    			new KeyValue("message_update", message)
    		};
    		int timeout = PaasContext.getIntProperty("trace.timeout", 80);
    		Future < String > future = null;
    		final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
    		try {
    			future = executor.submit(new Callable < String > () {
    				public String call() throws Exception {
    					return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_CHNGE", params);
    				}
    			});
    			return future.get(timeout, TimeUnit.SECONDS);
    		} catch (TimeoutException ex) {
    			LOG.WARN(this, ex, "autocr message update timed out");
    		} catch (InterruptedException e) {
    			LOG.WARN(this, e, "autocr message update interrupted/failed");
    		} catch (Exception e) {
    			LOG.WARN(this, e, "autocr message update failed to execute");
    		} finally {
    			if (future != null && !future.isDone()) {
    				future.cancel(true);
    			}
    			executor.shutdownNow();
    		}
    	}
    	return null;
    }
    
    public void closeAutoCRTicket(String ticketId, final String status, final String closecode)
        throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){    		
    		SnowClient.getService().updateCRStatusAndComments(ticketId, status, null, null);
    	}else{
	        final KeyValue[] params = {
	            new KeyValue("task_id", ticketId),
	            new KeyValue("modifiedBy", "sdsm_cloud"),
	            new KeyValue("changeimplementation_status", status),
	            new KeyValue("close_code", closecode)};
	        ExecutorService s_executor = PaasContext.newFixedThreadPool(4, 300000);
	        Future<Void> future = s_executor.submit(new Callable<Void>() {
	            public Void call() throws Exception {
	                TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_CHNGE", params);
	                return null;
	            }
	        });
	        try {
	           future.get(TRACE_TIMEOUT, TimeUnit.SECONDS);
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "close autocr timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "close autocr interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "close autocr failed to execute");
	        } finally {
	            future.cancel(true);
	        }
    	}
    }
    
    public boolean closeTicketWithDupResolution(String ticketId,  final String message)
            throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){  
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"state\":\"Closed Complete\",\"u_resolution_type\":\"Not Repaired\",\"u_resolution_subtype\":\"Duplicate Ticket\",\"pending_task_number\":\"CLEAR\",\"pending_task_type\":\"Other\"");
    		Thread.sleep(10000);
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\"Closed Complete\",\"comments\":\""+message+"\"");
    		return true;
    	}else{
    		String resolution = "Other - Duplicate Ticket";        	
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("sysadminservice_status", "Resolved"),            
                new KeyValue("message_update", message),
                new KeyValue("resolution",resolution),
            	new KeyValue("pending_on", "")};
            
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<Void> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                   		TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_SASRV", params);
                        return null;
                    }
                });
               future.get(timeout, TimeUnit.SECONDS);
               return true;
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "createTicket timed out");
                return false;
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "createTicket interrupted/failed");
                return false;
            } catch (Exception e) {
                LOG.WARN(this, e, "createTicket failed to execute");
                return false;
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }
    	}
    	
    }
    
    public boolean closeTicketWithPendingTRResolution(String ticketId,  final String message)
            throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){  
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"state\":\"Closed Complete\",\"u_resolution_type\":\"Not Repaired\",\"u_resolution_subtype\":\"Marked for Tech Refresh\",\"pending_task_number\":\"CLEAR\",\"pending_task_type\":\"Other\"");
    		Thread.sleep(10000);
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\"Closed Complete\",\"comments\":\""+message+"\"");
    		return true;
    	}else{
    		String resolution = "Other - Duplicate Ticket";        	
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("sysadminservice_status", "Resolved"),            
                new KeyValue("message_update", message),
                new KeyValue("resolution",resolution),
            	new KeyValue("pending_on", "")};
            
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<Void> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                   		TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_SASRV", params);
                        return null;
                    }
                });
               future.get(timeout, TimeUnit.SECONDS);
               return true;
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "createTicket timed out");
                return false;
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "createTicket interrupted/failed");
                return false;
            } catch (Exception e) {
                LOG.WARN(this, e, "createTicket failed to execute");
                return false;
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }
    	}
    	
    }
    
    public boolean closeTicketWithCancelResolution(String ticketId,  final String message)
            throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){  
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"state\":\"Closed Complete\",\"u_resolution_type\":\"Not Repaired\",\"u_resolution_subtype\":\"Requester asked to resolve / cancel\",\"pending_task_number\":\"CLEAR\",\"pending_task_type\":\"Other\"");
    		Thread.sleep(10000);
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\"Closed Complete\",\"comments\":\""+message+"\"");
    		return true;
    	}else{
    		String resolution = "Other - No issue/Unable to duplicate";        	
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("sysadminservice_status", "Resolved"),            
                new KeyValue("message_update", message),
                new KeyValue("resolution",resolution),
            	new KeyValue("pending_on", "")};
            
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<Void> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                   		TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_SASRV", params);
                        return null;
                    }
                });
               future.get(timeout, TimeUnit.SECONDS);
               return true;
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "createTicket timed out");
                return false;
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "createTicket interrupted/failed");
                return false;
            } catch (Exception e) {
                LOG.WARN(this, e, "createTicket failed to execute");
                return false;
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }
    	}
    	
    }
    

    public boolean closeTicket(String ticketId,  final String message, String pendingon)
        throws Exception {
    	if (StringUtils.isBlank(pendingon)){
    		pendingon = "CLEAR";
    	}
    	
    	if(SnowClient.isSnowTicket(ticketId)){  
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.WFINC, "\"state\":\"Closed Complete\",\"pending_task_number\":\""+pendingon+"\",\"pending_task_type\":\"Other\"");
    		Thread.sleep(10000);
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\"Closed Complete\",\"comments\":\""+message+"\"");
    		return true;
    	}else{
	        final KeyValue[] params = {
	            new KeyValue("task_id", ticketId),
	            new KeyValue("modifiedBy", "reparo_cloud"),
	            new KeyValue("sysadminservice_status", "Resolved"),            
	            new KeyValue("message_update", message),
	        	new KeyValue("pending_on", pendingon)};
	        
	        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
	        Future<Void> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<Void>() {
	                public Void call() throws Exception {
	               		TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_SASRV", params);
	                    return null;
	                }
	            });
	           future.get(timeout, TimeUnit.SECONDS);
	           return true;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "createTicket timed out");
	            return false;
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "createTicket interrupted/failed");
	            return false;
	        } catch (Exception e) {
	            LOG.WARN(this, e, "createTicket failed to execute");
	            return false;
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}
    	
    }
    
    
    public boolean closeSitesTicket(String ticketId,  final String message)
            throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){      		
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\"Closed Complete\",\"comments\":\""+message+"\"");
    		return true;
    	}else{
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                new KeyValue("status", "Resolved"),            
                new KeyValue("message_update", message)};
            
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<Void> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                   		TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_SITES", params);
                        return null;
                    }
                });
               future.get(timeout, TimeUnit.SECONDS);
               return true;
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "closeTicket timed out");
                return false;
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "closeTicket interrupted/failed");
                return false;
            } catch (Exception e) {
                LOG.WARN(this, e, "closeTicket failed to execute");
                return false;
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }
    	}
    	
    }

    public void closeNetworkTicket(String ticketId,  final String message, boolean reassign)
            throws Exception {
    	if(SnowClient.isSnowTicket(ticketId)){      		
    		SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"state\":\"Closed Complete\",\"comments\":\""+message+"\"");    		
    	}else{
            final KeyValue[] params = {
                new KeyValue("task_id", ticketId),
                new KeyValue("modifiedBy", "reparo_cloud"),
                reassign ? new KeyValue("assignee","") : new KeyValue("networkservice_status", "Resolved"),
                new KeyValue("message_update", message)};
            int timeout = PaasContext.getIntProperty("trace.timeout", 80);
            Future<Void> future = null;
            final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
            try {
                future = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        TraceServiceCRAgent.getInstance().closeTraceTicket("UPDATE_NETWK", params);
                        return null;
                    }
                });
               future.get(timeout, TimeUnit.SECONDS);
            } catch (TimeoutException ex) {
                LOG.WARN(this, ex, "close network ticket timed out");
            } catch (InterruptedException e) {
                LOG.WARN(this, e, "close network ticket interrupted/failed");
            } catch (Exception e) {
                LOG.WARN(this, e, "close network ticket failed to execute");
            } finally {
                if (future != null && !future.isDone()) {
                    future.cancel(true);
                }
                executor.shutdownNow();
            }
    	}
    }
    
    public void closeAllPendingTickets(String assetId, String rackId){
        try{
            EntityResult result = StateServer.getInstance().asset(null, assetId, 
                  StateServer.SOURCE.DEFAULT);
            Entity asset = result.getSingle();
            String mac = asset.get(StateConstants.MAC);
            String stype = asset.get(StateConstants.SUBTYPE);
            String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas"); 
            String vlan = null;
            Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(mac, 
                    SOURCE.DEFAULT);
            if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
                vlan = vlanEntity.getName();
                if(vlan!=null && vlan.contains(":")){
                    vlan = vlan.substring(0, vlan.indexOf(":"));
                }
            }            
            EntityResult openNetwk = findOpenTicketByTitle("FIND_NETWK_PPM", vlan + " - all servers on switch unreachable");
            if(openNetwk!=null && openNetwk.getResult()!=null && openNetwk.getResult().size()>0){
                for(Entity ticket : openNetwk.getResult()){
                    String id = ticket.get(StateConstants.TICKET_ID);
                    if(StringUtils.isNotBlank(id)){
                        closeNetworkTicket(id, "closed as "+assetId+" marked healthy", false);
                    }
                }
            }
            String title = ("blade".equalsIgnoreCase(stype)?"Reseat":"Hard power cycle")+" server and gather some additional observations | "+rackId+" "+assetId;
            EntityResult openSites = findOpenTicketByTitle("FIND_SITES", title);
            if(openSites!=null && openSites.getResult()!=null && openSites.getResult().size()>0){
                for(Entity ticket : openSites.getResult()){
                    String id = ticket.get(StateConstants.TICKET_ID);
                    if(StringUtils.isNotBlank(id)){
                        closeSitesTicket(id, "closed as "+assetId+" marked healthy");
                    }
                }
            }
            
            
        }catch(Exception e){
            LOG.ERROR(this, e, "Exception occured when closeAllPendingTickets");
        }       
    }
    
    

    // Find tickets: type == "Hypervisor Repair" && statusLowerThan == "Resolved"
    public EntityResult findOpenTickets(final String ticketType, final String type)
        throws Exception {
        LOG.DEBUG(this, "Find Open " + ticketType + " of type: " + type);
        final KeyValue[] params = { 
            new KeyValue("type", type),
            new KeyValue("statusLowerThan", "Resolved")};
        return findTickets(ticketType, params, "Bootstrap Request".equals(type));
    }

    // Find tickets: type == "System Configuration" && subtype == "OS" && 
    // statusLowerThan == "Resolved"
    public EntityResult findOpenTickets(final String ticketType, final String type,
        final String subtype) throws Exception {
        LOG.DEBUG(this, "Find Open " + ticketType + " of type: " + 
            type + "/" + subtype);
        final KeyValue[] params = { 
            new KeyValue("type", type),
            new KeyValue("subtype", subtype),
            new KeyValue("statusLowerThan", "Resolved")};
        return findTickets(ticketType, params, "Bootstrap Request".equals(type));
    }

    // Find tickets: type == "Hypervisor Repair" && in last N days
    public EntityResult findRecentTickets(final String ticketType, final String type,
            final String daysOld)
            throws Exception {
            LOG.DEBUG(this, "Find Recent " + ticketType + " of type: " + type);
            
            EntityResult result = null;
            
            String format = "yyyy-MM-dd hh:mm:ss S z";
        	SimpleDateFormat sdf = new SimpleDateFormat(format);
        	
        	long DAY_IN_MS = 1000 * 60 * 60 * 24;
        	long end = System.currentTimeMillis();
        	
        	int days = 60;
        	
        	try {
    			days = Integer.parseInt(daysOld);
    		} catch (Exception ignore) {}
        	
        	int interval = 5;
        	while (days>0){
        		long start = end - (interval * DAY_IN_MS);
        		if (days<interval){
        			start = end - (days * DAY_IN_MS);
        		}
        		
        		String startStamp = sdf.format(start);
        		String endStamp = sdf.format(end);
        		
    			final KeyValue[] params = { 
        	            new KeyValue("type", type),
        	            new KeyValue("create_time_start", startStamp),
        				new KeyValue("create_time_end", endStamp)};
    			EntityResult tempResult = findTickets(ticketType, params, false);        		
        		
        		if(tempResult!=null){
        			if (result !=null){
        				result.appendResult(tempResult.getResult());
        			}else{
        				result = tempResult;
        			}
        		}
        		
        		
        		end = start;
        		days-=interval;
        	}
            
            return result;
        }

    public EntityResult findRecentTickets(final String ticketType, final String type,
            final Date startDate, final Date endDate)
            throws Exception {
            LOG.DEBUG(this, "Find Recent " + ticketType + " of type: " + type);
            
            EntityResult result = null;
            
            String format = "yyyy-MM-dd hh:mm:ss S z";
        	SimpleDateFormat sdf = new SimpleDateFormat(format);
        	
        	long DAY_IN_MS = 1000 * 60 * 60 * 24;
        	long end = endDate.getTime();
        	long start = startDate.getTime();
        	int days = 0;
        	
        	try {
    			days = (int)((end-start)/DAY_IN_MS)+1;
    		} catch (Exception ignore) {}
        	
        	int interval = 5;
        	while (days>0){
        		start = end - (interval * DAY_IN_MS);
        		if (days<interval){
        			start = end - (days * DAY_IN_MS);
        		}
        		
        		String startStamp = sdf.format(start);
        		String endStamp = sdf.format(end);
        		EntityResult tempResult = null;
        		if(StringUtils.isNotBlank(type)){
        			final KeyValue[] params = { 
            	            new KeyValue("type", type),
            	            new KeyValue("create_time_start", startStamp),
            				new KeyValue("create_time_end", endStamp)};
        			tempResult = findTickets(ticketType, params);
        		}else{
        			final KeyValue[] params = { 
            	            new KeyValue("create_time_start", startStamp),
            				new KeyValue("create_time_end", endStamp)};
        			tempResult = findTickets(ticketType, params);
        		}
        		
        		if(tempResult!=null){
        			if (result !=null){
        				result.appendResult(tempResult.getResult());
        			}else{
        				result = tempResult;
        			}
        		}
        		
        		
        		end = start;
        		days-=interval;
        	}
            
            return result;
        }
    public EntityResult findRecentUpdatedTickets(final String ticketType, final String type,
                                          final String daysOld)
            throws Exception {
        LOG.DEBUG(this, "Find Recent " + ticketType + " of type: " + type);
        final KeyValue[] params = {
                new KeyValue("type", type),
                new KeyValue("update_timestamp", daysOld)};
        return findTickets(ticketType, params, false);
    }
    
    public EntityResult findOpenTicketByTitle(final String ticketType, final String title)
		throws Exception {
		LOG.DEBUG(this, "Find Recent " + ticketType + " of title: " + title);
		
		List<Entity> tList = SnowClient.getService().queryOpenScTaskByTitle(title) ; 
		if(tList!=null && tList.size()>0){
			return new EntityResult(tList);
		}else if(isTraceEnabled()){
			final KeyValue[] params = {
			new KeyValue("statusLowerThan", "Resolved"),
			new KeyValue("requester_login", PaasContext.getProperty("trace.user", "api_cloud_paas")),
			new KeyValue("title", title)};
			return findTickets(ticketType, params);
    	}
		return null;
	}
    
    private EntityResult findTickets(final String ticketType, final KeyValue[] params, 
        boolean assignRack) throws Exception {
        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
        Future<KeyValue[][]> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
        try {
            future = executor.submit(new Callable<KeyValue[][]>() {
                public KeyValue[][] call() throws Exception {
                return TraceServiceCRAgent.getInstance().findTraceTickets(ticketType, params);
                }
            });
            KeyValue[][] results = future.get(timeout, TimeUnit.SECONDS);
            if (results == null) {
                return null;
            }
            List<Entity> entities = new ArrayList<Entity>();
            for (KeyValue[] result : results) {
                Entity e = new Entity(Entity.TRACE_SERVICE, "find", "unknown");
                for (KeyValue kv : result) {
                    if (StringUtils.isBlank(kv.getValue())) {
                        continue;
                    }
                    if(StringUtils.equals(kv.getKey(), "task_id")) {
                        e.set(StateConstants.TICKET_ID, kv.getValue());
                    } else {
                        e.set(kv.getKey(), kv.getValue());
                    }
                }
                
                // skip assigned_group = HWRemediation which is for L1 IH4WS (the new in-house hardware repair team)
                if (StringUtils.isNotBlank(e.get("assigned_group")) && e.get("assigned_group").equalsIgnoreCase("HWRemediation")) {                    
                    LOG.DEBUG(this, "Ignoring ticket: " + e.get(StateConstants.TICKET_ID) + "for assigned_group=HWRemediation");
                    continue;
                }
                
                // Verify the title contains the RACK and ASSET or not a ticket we can use
                if (EntityUtil.assignRackAndAsset(e, false, assignRack)) {
                    entities.add(e);
                } else {
                    LOG.DEBUG(this, "Ignoring ticket: " + e.get(StateConstants.TICKET_ID));
                }

            }
            return new EntityResult(entities);
        } catch (TimeoutException ex) {
            LOG.WARN(this, ex, "findTicket timed out");
        } catch (InterruptedException e) {
            LOG.WARN(this, e, "findTicket interrupted/failed");
        } catch (Exception e) {
            LOG.DEBUG(this, e,"findTicket failed to execute");
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return null;
    }
    
    
    
    
    public EntityResult findTickets(final String ticketType, final KeyValue[] params) throws Exception {
        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
        Future<KeyValue[][]> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
        try {
            future = executor.submit(new Callable<KeyValue[][]>() {
                public KeyValue[][] call() throws Exception {
                return TraceServiceCRAgent.getInstance().findTraceTickets(ticketType, params);
                }
            });
            KeyValue[][] results = future.get(timeout, TimeUnit.SECONDS);
            if (results == null) {
                return null;
            }
            List<Entity> entities = new ArrayList<Entity>();
            for (KeyValue[] result : results) {
                Entity e = new Entity(Entity.TRACE_SERVICE, "find", "unknown");
                for (KeyValue kv : result) {
                    if (StringUtils.isBlank(kv.getValue())) {
                        continue;
                    }
                    if(StringUtils.equals(kv.getKey(), "task_id")) {
                        e.set(StateConstants.TICKET_ID, kv.getValue());
                    } else {
                        e.set(kv.getKey(), kv.getValue());
                    }
                }
                entities.add(e);

            }
            return new EntityResult(entities);
        } catch (TimeoutException ex) {
            LOG.WARN(this, ex, "findTicket timed out");
        } catch (InterruptedException e) {
            LOG.WARN(this, e, "findTicket interrupted/failed");
        } catch (Exception e) {
            LOG.DEBUG(this, e,"findTicket failed to execute");
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return null;
    }
    
    
    
    public String getCHGTicketStatus(final String ticketid) throws Exception {
    	if(SnowClient.isSnowCHGTicket(ticketid)){      		
    		return SnowClient.getService().getCRTicketStatusByNumber(ticketid);	
    	}else if(isTraceEnabled()){
	        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
	        Future<KeyValue[]> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<KeyValue[]>() {
	                public KeyValue[] call() throws Exception {
	                return TraceServiceCRAgent.getInstance().findTraceTicket(ticketid);
	                }
	            });
	            KeyValue[] results = future.get(timeout, TimeUnit.SECONDS);
	            if (results == null) {
	                return null;
	            }
	            String status = null;
	            for (KeyValue result : results) {
	            	if (StringUtils.equals(result.getKey(), "changeimplementation_status")) {
	            		status = result.getValue();
	            	}
	            }
	            return status;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "findTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "findTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "findTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return null;
    }
    
    public Entity getScTaskTicketDetails(final String ticketid) throws Exception {
		if (SnowClient.isSnowSCTicket(ticketid)) {
			List<Entity> entities = SnowClient.getService().queryScTaskByIdOrNumber(ticketid);
			if (entities != null && entities.size() > 0) {
				Entity e = entities.get(0);
				return e;
			}
		}
		return null;
	}
    
    public String getScTaskTicketNumber(final String ticketid) throws Exception {
		if(SnowClient.isSnowSCTicket(ticketid)){      		
			List<Entity> entities = SnowClient.getService().queryScTaskByIdOrNumber(ticketid);
    		if(entities!=null && entities.size()>0){
        		Entity e = entities.get(0);
        		String number = e.get("sctask_id");
        		return number;
    		}
    	}

		return null;
	}
    
    public String getScTaskTitle(final String ticketid) throws Exception {
		if(SnowClient.isSnowSCTicket(ticketid)){      		
			List<Entity> entities = SnowClient.getService().queryScTaskByIdOrNumber(ticketid);
    		if(entities!=null && entities.size()>0){
        		Entity e = entities.get(0);
        		String title = e.get("title");
        		return title;
    		}
    	}

		return null;
	}
    
    public String getCRTicketNumber(final String ticketid) throws Exception {
		if(SnowClient.isSnowSCTicket(ticketid)){      		
			List<Entity> entities = SnowClient.getService().queryCRById(ticketid);
    		if(entities!=null && entities.size()>0){
        		Entity e = entities.get(0);
        		String number = e.get("number");
        		return number;
    		}
    	}

		return null;
	}
    
    
	public String getGenericTicketStatus(final String ticketid) throws Exception {
		if(SnowClient.isSnowSCTicket(ticketid)){      		
			List<Entity> entities = SnowClient.getService().queryScTaskByIdOrNumber(ticketid);
    		if(entities!=null && entities.size()>0){
        		Entity e = entities.get(0);
        		String status = e.get("sysadminservice_status");
        		return status;
    		}
    	}else if(isTraceEnabled()){
			int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
			Future<KeyValue[]> future = null;
			final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
			try {
				future = executor.submit(new Callable<KeyValue[]>() {
					public KeyValue[] call() throws Exception {
						return TraceServiceCRAgent.getInstance().findTraceTicketByAllType(ticketid);
					}
				});
				KeyValue[] results = future.get(timeout, TimeUnit.SECONDS);
				if (results == null) {
					return null;
				}
				String status = null;
				for (KeyValue result : results) {
					if (StringUtils.equals(result.getKey(), "siteservice_status")) {
						status = result.getValue();
					}
					//add other ticket statuskeys as needed in future
				}
				return status;
			} catch (TimeoutException ex) {
				LOG.WARN(this, ex, "findTicket timed out");
			} catch (InterruptedException e) {
				LOG.WARN(this, e, "findTicket interrupted/failed");
			} catch (Exception e) {
				LOG.WARN(this, e, "findTicket failed to execute");
			} finally {
				if (future != null && !future.isDone()) {
					future.cancel(true);
				}
				executor.shutdownNow();
			}
    	}

		return null;
	}
    
    
	
    public int openDays(final String ticketid) throws Exception {
        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
        Future<KeyValue[]> future = null;
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
        try {
            future = executor.submit(new Callable<KeyValue[]>() {
                public KeyValue[] call() throws Exception {
                return TraceServiceCRAgent.getInstance().findTraceTicketByAllType(ticketid);
                }
            });
            KeyValue[] results = future.get(timeout, TimeUnit.SECONDS);
            if (results == null) {
                return -2;
            }
            String status = null;
            for (KeyValue result : results) {
            	if (StringUtils.equals(result.getKey(), "status") || StringUtils.equals(result.getKey(), "siteservice_status") || StringUtils.equals(result.getKey(), "sysadminservice_status") || StringUtils.equals(result.getKey(), "restoration_status")) {
            		status = result.getValue();
            		if("closed".equalsIgnoreCase(status) || "cancelled".equalsIgnoreCase(status) || "resolved".equalsIgnoreCase(status)){
            			return -1;
            		}
            	}
            }
            for (KeyValue result : results) {
            	if (StringUtils.equals(result.getKey(), "create_timestamp")) {
            		SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss SSS ZZZZ"); 
                    String actual_start_time = result.getValue();
                    
                    Date startTime = null;
                    Date endTime = new Date();
                    try {
                    	startTime = formatter.parse(actual_start_time);
        			} catch (Exception ignore) {}
                	
                    if (startTime != null){
                    	int diffInDays = (int) ((endTime.getTime() - startTime.getTime()) / (1000 * 60 * 60 * 24));
                    	return diffInDays;
                    }else{
                    	return -2;
                    }
            		
            	}
            }
            return -2;
        } catch (TimeoutException ex) {
            LOG.WARN(this, ex, "findTicket timed out");
        } catch (InterruptedException e) {
            LOG.WARN(this, e, "findTicket interrupted/failed");
        } catch (Exception e) {
            LOG.WARN(this, e, "findTicket failed to execute");
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return -2;
    }
    
    
    
    
    public String getLastReparoMessageForBreakfixTraceTicket(final String ticketid) throws Exception {
    	
    	if(SnowClient.isSnowTicket(ticketid)){
    		try{
	    		String c = SnowClient.getService().getLatestNoteById(ticketid, "HW Faults detected");
	    		return c;
    		}catch(Exception ignore){}
    		return null;
    	}else{
	        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
	        Future<KeyValue[][]> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<KeyValue[][]>() {
	                public KeyValue[][] call() throws Exception {
	                	return TraceServiceCRAgent.getInstance().findMessageForBreakfixTraceTicket(ticketid);
	                }
	            });
	            KeyValue[][] results = future.get(timeout, TimeUnit.SECONDS);
	            
	            if (results != null && results.length > 0) {
	            	for(int i = results.length-1 ; i>=0 ; i--){
	            		KeyValue[] result = results[i];
	            		if (result!=null && result.length>0){
	            			boolean isReparo = false;
	            			String message = null;
	            			String timeStamp = null;
		            		for (KeyValue kv: result){
		            			if(kv!=null){
		            				String key = kv.getKey();
		            				String value = kv.getValue();
		            				if("submitter".equalsIgnoreCase(key) && "api_cloud_paas".equalsIgnoreCase(value)){
		            					isReparo = true;
		            				}
		            				if("message_text".equalsIgnoreCase(key)){
		            					message = value;
		            				}
		            				if("message_timestamp".equalsIgnoreCase(key)){
		            					timeStamp = value;
		            				}	            				
		            			}
		            		}
		            		if(isReparo && StringUtils.isNotBlank(message) && message.contains("HW Faults detected")){
		            			return message+"@@"+timeStamp;
		            		}
		            		
	            		}
	            		
	            	}
	                
	            }
	            return null;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "findTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "findTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "findTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
	
	        return null;
    	}
    }
    
    
	public String getLastThreeMessageForTicket(final String ticketid) throws Exception {
	    	
	    	if(SnowClient.isSnowSCTicket(ticketid)){
	    		try{
		    		String c = SnowClient.getService().getLatestThreeCommentById(ticketid);
		    		return c;
	    		}catch(Exception ignore){}
	    		return null;
	    	}else{
	    		String msg = "";
	    		int j = 0;
		        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
		        Future<KeyValue[][]> future = null;
		        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
		        try {
		            future = executor.submit(new Callable<KeyValue[][]>() {
		                public KeyValue[][] call() throws Exception {
		                	return TraceServiceCRAgent.getInstance().findMessageForBreakfixTraceTicket(ticketid);
		                }
		            });
		            KeyValue[][] results = future.get(timeout, TimeUnit.SECONDS);
		            
		            if (results != null && results.length > 0) {
		            	for(int i = results.length-1 ; i>=0 ; i--){
		            		KeyValue[] result = results[i];
		            		if (result!=null && result.length>0){
		            			boolean isReparo = false;
		            			String message = null;
		            			String timeStamp = null;
		            			
			            		for (KeyValue kv: result){
			            			if(kv!=null){
			            				String key = kv.getKey();
			            				String value = kv.getValue();
			            				if("submitter".equalsIgnoreCase(key) && "api_cloud_paas".equalsIgnoreCase(value)){
			            					isReparo = true;
			            				}
			            				if("message_text".equalsIgnoreCase(key)){
			            					message = value;
			            				}
			            				if("message_timestamp".equalsIgnoreCase(key)){
			            					timeStamp = value;
			            				}	            				
			            			}
			            		}
			            		if(StringUtils.isNotBlank(message)){
			            			msg += (message+"@@"+timeStamp+"\n\n");
			            			j++;
			            		}
			            		
		            		}
		            		if(j==3) {
	            				break;
	            			}
		            		
		            	}
		                
		            }
		            return msg;
		        } catch (TimeoutException ex) {
		            LOG.WARN(this, ex, "findTicket timed out");
		        } catch (InterruptedException e) {
		            LOG.WARN(this, e, "findTicket interrupted/failed");
		        } catch (Exception e) {
		            LOG.WARN(this, e, "findTicket failed to execute");
		        } finally {
		            if (future != null && !future.isDone()) {
		                future.cancel(true);
		            }
		            executor.shutdownNow();
		        }
		
		        return msg;
	    	}
	    }
    
    
    
    
    public String getMessageByKeyForBreakfixTraceTicket(final String ticketid, final String messageKey) throws Exception {
    	if(SnowClient.isSnowTicket(ticketid)){
    		try{
	    		String c = SnowClient.getService().getLatestCommentById(ticketid, messageKey);
	    		return c;
    		}catch(Exception ignore){}
    		return null;
    	}else{
	        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
	        Future<KeyValue[][]> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<KeyValue[][]>() {
	                public KeyValue[][] call() throws Exception {
	                	return TraceServiceCRAgent.getInstance().findMessageForBreakfixTraceTicket(ticketid);
	                }
	            });
	            KeyValue[][] results = future.get(timeout, TimeUnit.SECONDS);
	            
	            if (results != null && results.length > 0) {
	            	for(int i = results.length-1 ; i>=0 ; i--){
	            		KeyValue[] result = results[i];
	            		if (result!=null && result.length>0){
	            			boolean isReparo = false;
	            			String message = null;
	            			String timeStamp = null;
		            		for (KeyValue kv: result){
		            			if(kv!=null){
		            				String key = kv.getKey();
		            				String value = kv.getValue();
		            				if("submitter".equalsIgnoreCase(key) && "api_cloud_paas".equalsIgnoreCase(value)){
		            					isReparo = true;
		            				}
		            				if("message_text".equalsIgnoreCase(key)){
		            					message = value;
		            				}
		            				if("message_timestamp".equalsIgnoreCase(key)){
		            					timeStamp = value;
		            				}	            				
		            			}
		            		}
		            		if(isReparo && StringUtils.isNotBlank(message) && message.contains(messageKey)){
		            			return message+"@@"+timeStamp;
		            		}
		            		
	            		}
	            		
	            	}
	                
	            }
	            return null;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "findTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "findTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "findTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
	
	        return null;
    	}
    }
    
    
    public String getLastMessageForBreakfixTraceTicket(final String ticketid) throws Exception {
    	if(SnowClient.isSnowTicket(ticketid)){
    		try{
	    		String c = SnowClient.getService().getLatestCommentById(ticketid, null);
	    		return c;
    		}catch(Exception ignore){}
    		return null;
    	}else{
	        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
	        Future<KeyValue[][]> future = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	            future = executor.submit(new Callable<KeyValue[][]>() {
	                public KeyValue[][] call() throws Exception {
	                	return TraceServiceCRAgent.getInstance().findMessageForBreakfixTraceTicket(ticketid);
	                }
	            });
	            KeyValue[][] results = future.get(timeout, TimeUnit.SECONDS);
	            
	            if (results != null && results.length > 0) {
	            	String messageall = "";
	            	int limit = 3;
	            	for(int i = results.length-1 ; i>=0 ; i--){
	            		KeyValue[] result = results[i];
	            		if (result!=null && result.length>0){
	            			String message=null;
	            			String submitter = null;
	            			String timestamp = null;
		            		for (KeyValue kv: result){
		            			if(kv!=null){
		            				String key = kv.getKey();
		            				String value = kv.getValue();	            				
		            				if("message_text".equalsIgnoreCase(key)){
		            					message = value;
		            				}else if("submitter".equalsIgnoreCase(key)){
		            					submitter = value;
		            				}else if("message_timestamp".equalsIgnoreCase(key)){
		            					timestamp = value;
		            				}	            				      			
		            			}
		            		}
		            		if(StringUtils.isNotBlank(message)){
		            			if(StringUtils.isNotBlank(messageall)){
		            				messageall+=("\r\n"+(submitter==null?"unknown":submitter)+"@"+(timestamp==null?"unknown":timestamp)+"\r\n"+message);
		            			}else{
		            				messageall=(submitter==null?"unknown":submitter)+"@"+(timestamp==null?"unknown":timestamp)+"\r\n"+message;
		            			}
		            			limit--;
		            			if(limit==0){
		            				return messageall;
		            			}
		            		}
		            		
		            		
	            		}
	            		
	            	}
	            	return messageall;
	                
	            }
	            return null;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "findTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "findTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "findTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
	
	        return null;
    	}
    }
    

    
    
    public String postRackValidationResultsToLombardi(ErrorAssetList[] assetResults, String traceTaskId, String status){

		String lombardiEndPoint = PaasContext.getProperty("trace.lomcheckresults.endpoint");
		
		try {
			//Pushing results to Lombardi
			ILOMCheckLocator cLoc = new ILOMCheckLocator();
			cLoc.setiLOMCheckSoapEndpointAddress(lombardiEndPoint);
			ILOMCheckPortType stub = cLoc.getiLOMCheckSoap();
			return stub.rackValidatorResult(status, "Lom Check Complete", assetResults,traceTaskId);
		} catch (AxisFault e) {
			e.printStackTrace();
			LOG.ERROR(this, e, "Post to trace failed");
			return "EXCEPTION";
		} catch (RemoteException e) {
			e.printStackTrace();
			LOG.ERROR(this, e, "Post to trace failed");
			return "EXCEPTION";
			//return false;
		}catch (ServiceException e) {
			e.printStackTrace();
			LOG.ERROR(this, e, "Post to trace failed");
			return "EXCEPTION";
			//return false;
		}

	}

    private static String getStandardRequestDueDate() {
		Date today = new Date();
		Calendar cal = new GregorianCalendar();
		cal.setTime(today);
		cal.add(Calendar.DAY_OF_MONTH, 7);
		Date dueDate = cal.getTime();
		String formattedDueDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss SSS z").format(dueDate);
		return formattedDueDate;
	}

	public boolean updateTASKS(ErrorAssetList[] fArray, String taskId,
			String status) {
		
		final JSONArray request = new JSONArray();
		for (ErrorAssetList assetErrors: fArray) {
			JSONObject asset = new JSONObject();
			asset.put("serviceName", "CREATE_TBL_LOM_CHECK_ERROR");
			JSONObject keyvalues = new JSONObject();
			keyvalues.put("task_id", taskId);
			keyvalues.put("asset_tag", assetErrors.getAssetTag());
			keyvalues.put("result", assetErrors.getErrorCode() == null ? "Passed" : "Failed");
			if (assetErrors.getErrorCode() != null) {
				keyvalues.put("errorcode", assetErrors.getErrorCode());
				keyvalues.put("errormsg", assetErrors.getErrorMsg());
			}
			asset.put("keyValues", keyvalues);
			request.add(asset);
		}
		LOG.INFO(this, "Status: " + status+ " Trace payload: "+request.toString()); 
		String response = TraceServiceCRAgent.getInstance().postValidateRackResults(request);
		if (response == null) {
			LOG.ERROR(this, "Failed to post to trace rest");
		} else {
			LOG.INFO(this, "Status: " + status+ " Posted to trace. Response: "+response);
			JSONObject res = JSONObject.fromObject(response);
			if (res != null && res.containsKey("success")) {
				String success = res.getString("success");
				if ("true".equalsIgnoreCase(success)) {
					return true;
				}
			}
		}
		return false;
	}
	
	public boolean updateLomCheck(String taskId,
			String status) {
		
		final JSONArray request = new JSONArray();
		JSONObject keyvalues = new JSONObject();
		JSONObject serviceJson = new JSONObject();
		serviceJson.put("serviceName", "UPDATE_TASKS");
		keyvalues.put("task_id", taskId);
		keyvalues.put("modifiedBy", "api_cloud_paas");
		keyvalues.put("servicetask_status", "Resolved");
		if("Success".equalsIgnoreCase(status)){
			keyvalues.put("message_update", "lom_check_pass");
		} else {
			keyvalues.put("message_update", "lom_check_fail");
		}
		serviceJson.put("keyValues", keyvalues);
		request.add(serviceJson);
		LOG.INFO(this, "Posting ticket resolution - Status: " + status+ " Trace payload: "+request.toString()); 
		String response = TraceServiceCRAgent.getInstance().postValidateRackResults(request);
		if (response == null) {
			LOG.ERROR(this, "Failed posting ticket resolution to trace rest");
		} else {
			LOG.INFO(this, "Status: " + status+ " Posted ticket resolution to trace. Response: "+response);
			JSONObject res = JSONObject.fromObject(response);
			if (res != null && res.containsKey("success")) {
				String success = res.getString("success");
				if ("true".equalsIgnoreCase(success)) {
					return true;
				}
			}
		}
		return false;
	}
	
	public String updateCRTicket(final String ticketId, Map<String, String> values) throws Exception {
		if (values == null || values.isEmpty()) {
			return "Invalid parameters";
		}
		final KeyValue[] params = new KeyValue[values.size() + 1];
		params[0] = new KeyValue("task_id", ticketId);
		Iterator<String> it = values.keySet().iterator();
		int i = 1;
		while (it.hasNext()) {
			String key = it.next();
			String value = values.get(key);
			params[i++] = new KeyValue(key, value);
		}
		int timeout = PaasContext.getIntProperty("trace.timeout", 80);
		Future<String> future = null;
		final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
		try {
			future = executor.submit(new Callable<String>() {
				public String call() throws Exception {
					return TraceServiceCRAgent.getInstance().updateTraceTicket("UPDATE_CHNGE", params);
				}
			});
			return future.get(timeout, TimeUnit.SECONDS);
		} catch (TimeoutException ex) {
			LOG.WARN(this, ex, "Update Ticket timed out");
		} catch (InterruptedException e) {
			LOG.WARN(this, e, "Update Ticket interrupted/failed");
		} catch (Exception e) {
			LOG.WARN(this, e, "Update Ticket failed to execute");
		} finally {
			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executor.shutdownNow();
		}
		return null;
	}
	
	/**
	 * Create CR ticket by input parameters.
	 * 
	 * @param values
	 * @param user
	 * @return
	 */
	@SuppressWarnings("unchecked")
	public String createCRTicket(JSONObject values, String user) {
		String msg = "CR Ticket create failed.";
		if (values == null || values.isEmpty()) {
			LOG.DEBUG(this, "Trace ticket create failed casued by values is null.");
			return msg;
		}
		Iterator<String> it = values.keys();
		KeyValue[] params = new KeyValue[values.size()];
		int i = 0;
		while (it.hasNext()) {
			String key = it.next();
			String value = values.getString(key);
			params[i++] = new KeyValue(key, value);
		}
		final KeyValue[] fParams = params;
		Future<String> future = null;
		int timeout = PaasContext.getIntProperty("trace.timeout", 80);
		final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
		future = executor.submit(new Callable<String>() {
			public String call() throws Exception {
				return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_CHNGE", fParams);
			}
		});
		try {
			return future.get(TRACE_TIMEOUT, TimeUnit.SECONDS);
		} catch (TimeoutException ex) {
			LOG.WARN(this, ex, "createTicket timed out");
		} catch (InterruptedException e) {
			LOG.WARN(this, e, "createTicket interrupted/failed");
		} catch (Exception e) {
			LOG.WARN(this, e, "createTicket failed to execute");
		} finally {
			future.cancel(true);
		}
		return msg;
	}
	
	public String createTraceTicketForWorkflow(JSONObject params,final String servicename){
		if(null  == params || params.isEmpty() || StringUtils.isBlank(servicename)){
			return null;
		}
		String ticketService  = servicename.substring(0,servicename.indexOf("_"));
		
		String type = params.containsKey("type")?params.getString("type"):"";
		String subtype = params.containsKey("subtype")?params.getString("subtype"):"";
		LOG.DEBUG(this, "Create "+ ticketService + ","+type+"/"+ subtype );
		
		Iterator<String> it = params.keys();
		KeyValue[] values = new KeyValue[params.size()];
		int i = 0;
		while (it.hasNext()) {
			String key = it.next();
			String value = params.getString(key);
			values[i++] = new KeyValue(key, value);
		}
		final KeyValue[] fParams = values;
		Future<String> future = null;
		int timeout = PaasContext.getIntProperty("trace.timeout", 80);
		final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
		future = executor.submit(new Callable<String>() {
			public String call() throws Exception {
				return TraceServiceCRAgent.getInstance().createTraceTicket(servicename, fParams);
			}
		});
		try {
			return future.get(TRACE_TIMEOUT, TimeUnit.SECONDS);
		} catch (TimeoutException ex) {
			LOG.WARN(this, ex, "createTicket timed out");
		} catch (InterruptedException e) {
			LOG.WARN(this, e, "createTicket interrupted/failed");
		} catch (Exception e) {
			LOG.WARN(this, e, "createTicket failed to execute");
		} finally {
			future.cancel(true);
		}
		return null;
	}
	
	public String getTicketStatusForWorkflow(final String ticketid,final String servcename) throws Exception {
		if(SnowClient.isSnowSCTicket(ticketid)){
    		try{
	    		String c = SnowClient.getService().getStatusById(ticketid);
	    		return c;
    		}catch(Exception ignore){}
    		return null;
    	}else if (isTraceEnabled()){
	        int timeout = PaasContext.getIntProperty("trace.find.timeout", 300);
	        Future<KeyValue[]> future = null;
	 	    String status = null;
	        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
	        try {
	        	
	            future = executor.submit(new Callable<KeyValue[]>() {
	                public KeyValue[] call() throws Exception {
	                	
						String requestParam = null;
						if (servcename.contains("CHNGE")) {
							requestParam = "taskId";
	
						} else if (servcename.contains("SASRV")) {
							requestParam = "task_id";
						}else{
							requestParam = "request_id";
						}
						// or use "task_id"
						KeyValue[] params = { new KeyValue(requestParam, ticketid) };
	
						KeyValue[][] results = TraceServiceCRAgent.getInstance().findTraceTickets(servcename, params);
						if (results != null && results.length > 0) {
							return results[0];
						}
						return null;
	                }
	            });
	            KeyValue[] results = future.get(timeout, TimeUnit.SECONDS);
	            if (results == null) {
	                return null;
	            }
	            
	            for (KeyValue result : results) {
	            	if (StringUtils.equals(result.getKey(), "changeimplementation_status")) {
	            		status = result.getValue();
	            	}else if(StringUtils.equals(result.getKey(), "sysadminservice_status")){
	            		status = result.getValue();
	            	}
	            	if(StringUtils.isNotBlank(status)){
	            		break;
	            	}
	            }
	            return status;
	        } catch (TimeoutException ex) {
	            LOG.WARN(this, ex, "findTicket timed out");
	        } catch (InterruptedException e) {
	            LOG.WARN(this, e, "findTicket interrupted/failed");
	        } catch (Exception e) {
	            LOG.WARN(this, e, "findTicket failed to execute");
	        } finally {
	            if (future != null && !future.isDone()) {
	                future.cancel(true);
	            }
	            executor.shutdownNow();
	        }
    	}

        return null;
    }
	public String createAutoCRTicket(final String jobid, JSONObject jsonInput, String user) throws Exception {
		String az = jsonInput.containsKey(JobConstants.AVAILABILITY_ZONE) ?jsonInput.getString(JobConstants.AVAILABILITY_ZONE): null;
		String region = "";
		if (az != null) {
			region = az.substring(0, 3);
		}
		String vpc = jsonInput.containsKey(JobConstants.VPC) ?jsonInput.getString(JobConstants.VPC): null;
		if (vpc != null) {
			if(!(StringUtils.equalsIgnoreCase(vpc, "dev") || StringUtils.equalsIgnoreCase(vpc, "prod"))) {
				vpc = "prod";
			}
			vpc = TraceTicketEnum.valueOf(TraceTicketEnum.class, vpc).getVPC();
		}
		String flavor = jsonInput.containsKey(JobConstants.FLAVOR) ? jsonInput.getString(JobConstants.FLAVOR) : null;
		String cell = jsonInput.containsKey(JobConstants.AZ_CELL) ? jsonInput.getString(JobConstants.AZ_CELL) : null;
		String hostcount = jsonInput.containsKey(JobConstants.HOST_COUNT)? jsonInput.getString(JobConstants.HOST_COUNT) : null;
		String title = "C3 CapAdd for "+az.toUpperCase()+ " "+ vpc.toUpperCase() +" Compute";
		String site = "eBay";
		String assigned_group = "C3";
		String environment = vpc;
		String type = "Capacity Add";
		String subtype = "Hypervisor";
		String requester = user;
		String service_category = "C3 Support Request";
		java.util.Date date= new java.util.Date();
		String action_plan = "Add capacity to "+az+" "+ vpc+". " + hostcount +" hosts will be added from warm-cache host group.\r\n\r\n"+ hostcount +" per batch job. Hostnames will be updated in ticket notes once they are selected by Phantom.\r\n\r\nAll steps will be executed through Phantom via REST call.\r\n\r\nURL:\r\nhttp://phantom.stratus.ebay.com/capacity\r\n\r\nPAYLOAD Example:\r\n{\r\n\"count\": "+hostcount+",\r\n\"az\": \""+az+"\",\r\n\"cell\": \""+cell+"\",\r\n\"vpc\": \""+vpc+"\",\r\n\"flavor\": \""+flavor+"\"\r\n}";
		String verification_plan = "Verify in Foreman systems are in the proper HG - nova-compute-"+az+"-"+cell+"\r\n\r\n"+region+" Foreman: https://os-foreman.vip."+az+".ebayc3.com\r\n\r\nCurrent "+region+" controllers:\r\n"+region+"5b01c-2rga.stratus."+region+".ebay.com\r\n"+region+"5b01c-c33d.stratus."+region+".ebay.com\r\n"+region+"5b01c-8sei.stratus."+region+".ebay.com\r\n\r\nVerify via "+region+" Controller compute is enabled:\r\n\r\nsudo nova-manage --nodebug service list | grep "+region+"7b02c-0lsw\r\n\r\nChange hostname accordingly.\r\n\r\nShould display similar output:\r\n\r\n"+user+"@"+region+"5b01c-2rga:~$ sudo nova-manage --nodebug service list | grep "+region+"7b02c-0lsw\r\nnova-compute     "+region+"7b02c-0lsw                        nova             enabled    :-)   "+new Timestamp(date.getTime());
		String rollback_plan = "Disable bad HVs in Nova with disabled reason.\r\n\r\nlogin to "+region+" controller and run the following commands:\r\n\r\nDisable compute - change hostname accordingly.\r\n\r\nsudo nova-manage service disable --host="+region+"7b02c-0lsw --service=nova-compute";
		String site_components = "http://phantom.stratus.ebay.com/";
		String requester_login = user;
		
		
		LOG.DEBUG(this, "Create Trace ticket: " + jsonInput);
		KeyValue[] params = null;
		params = new KeyValue[] {
                new KeyValue("title", title + " from " + user),
                new KeyValue("site", site),
                new KeyValue("change_action_plan", action_plan),
                new KeyValue("change_verification_plan", verification_plan),
                new KeyValue("change_rollback_plan", rollback_plan),
                new KeyValue("environment", environment),
                new KeyValue("site_components", site_components),
                new KeyValue("requester_contact_info", requester + (user.contains("@")?"":"@ebay.com")),
                new KeyValue("software_release_train", "N/A"),
                new KeyValue("ebay_project", "Reparo"),
                new KeyValue("assigned_group", assigned_group),
                new KeyValue("type", type),
                new KeyValue("subtype", subtype),
                new KeyValue("service_category", service_category),
                new KeyValue("time_of_day_window", "Anytime"),
                new KeyValue("requester_login", requester_login) };
        
        final KeyValue[] fParams = params;
        Future<String> future = null;
        int timeout = PaasContext.getIntProperty("trace.timeout", 80);
        final ExecutorService executor = PaasContext.newSingleThreadExecutor(timeout * 1000);
        
            future = executor.submit(new Callable<String>() {
                public String call() throws Exception {
                    return TraceServiceCRAgent.getInstance().createTraceTicket("CREATE_CHNGE", 
                    		fParams);
                }
            });
        try {
           return future.get(TRACE_TIMEOUT, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            LOG.WARN(this, ex, "createTicket timed out");
        } catch (InterruptedException e) {
            LOG.WARN(this, e, "createTicket interrupted/failed");
        } catch (Exception e) {
            LOG.WARN(this, e, "createTicket failed to execute");
        } finally {
            future.cancel(true);
        }

        return null;
    }
}
