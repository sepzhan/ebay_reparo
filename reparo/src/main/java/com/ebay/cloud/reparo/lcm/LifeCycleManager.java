package com.ebay.cloud.reparo.lcm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.IndexQueryUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONObject;

public class LifeCycleManager {
	/**
	 * Represent the hardware health status of an asset
	 * refer to: CMS metadata AssetServer.healthstatus (Resource.healthStatus)
	 */
	public enum AssetHealthStatus {
		healthy, maintenance, probation, seedetail, error, unknown
	}

	/**
	 * Represent the status of the service on an asset judged by
	 * the admin of the domain application. Normally we only care
	 * NORMAL/SACHECK
	 * refer to CMS metadata NodeServer.adminStatus
	 */
	public enum AdminStatus {
		NORMAL, CMCHECK, SACHECK, SMOKE, BRCHECK, DEBUG, CANARY, RED_CANARY, BROWN_CANARY, FLEXCHECK, NONE, UNKNOWN
	}

	static public int breakfix_max_resolved_days = PaasContext
			.getIntProperty("reparo.lcm.tickets.breakfix_max_resolved_days", 7);
	
	String authuser = PaasContext.getProperty("diagnostics.autorun.username");

	private static LifeCycleManager s_instance = null;

	private static List<String> managedRR = new ArrayList<String>();
	private static List<String> managedComputeTypes = new ArrayList<String>();
	private static boolean useWhiteList = PaasContext.getBooleanProperty("reparo.lcm.use_white_list", true);
	private static List<String> asset_whitelist = new ArrayList<String>();
	
	private ExpiringTicketCache ticketCache = new ExpiringTicketCache();
	
	private LifeCycleManager() {
		String rrs = PaasContext.getProperty("reparo.lcm.managed_reserved_resources", "RR-Hadoop");
		for (String r : rrs.split(",")) {
			managedRR.add(r.trim());
		}
		
		String types = PaasContext.getProperty("reparo.lcm.managed_compute_types", "hadoop");
		for (String r : types.split(",")) {
			managedComputeTypes.add(r.trim());
		}
		
		String whitelist = PaasContext.getProperty("reparo.lcm.white_list", "ASSET00226528,ASSET00227228");
		for (String r : whitelist.split(",")) {
			asset_whitelist.add(r.trim());
		}
		
	}
	public static LifeCycleManager getInstance() {
		if (s_instance == null)
			s_instance = new LifeCycleManager();
		return s_instance;
	}

	/**
	 * Whether an asset's life cycle is managed by Reparo.
	 * Typically there is an agreement with the domain user based on:
	 * 1. ReservedResources
	 * 2. (Env/AppService overrides)
	 * 3. Asset overrides
	 * @param assetId
	 * @return
	 */
	public boolean isManaged(String assetId) {
		Entity asset = IndexQueryUtil.getAsset(assetId);
		if (asset == null)
			return false;

		if(useWhiteList){
			return asset_whitelist.contains(assetId);
		}
		String rr = asset.get(StateConstants.RESERVED_RESOURCE);
		if (managedRR.contains(rr)) {
			return true;
		}

		String computeType = asset.get(StateConstants.COMPUTETYPE);
		if (managedComputeTypes.contains(computeType)) {
			return true;
		}

		return false;
	}
	
	public Entity checkBreakfixTicket(String assetId, boolean closeOthers) throws Exception {
        List<Entity> tickets = getTickets(assetId);
        LOG.INFO(this, String.format("%d trace tickets found for %s",tickets.size(), assetId));
        List<Entity> openBreakfixTickets = new ArrayList<Entity>();
        for (Entity ticket : tickets) {
            if (ticket!=null && (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("tickettype")) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type")) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype")) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("type"))))
            {
            	boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
                if (!resolved) {
                    openBreakfixTickets.add(ticket);
                }
            	
            }
        }
        Collections.sort(openBreakfixTickets,new Comparator<Entity>(){
            public int compare(Entity s1,Entity s2){
            		
                  String t1 = s1.get("create_timestamp")!=null?s1.get("create_timestamp").trim():(s1.get("created")!=null?s1.get("created").trim():"9");
                  String t2 = s2.get("create_timestamp")!=null?s2.get("create_timestamp").trim():(s2.get("created")!=null?s2.get("created").trim():"9");
                  return t1.compareTo(t2);

            }});
        Entity selectedTicket = null;
        String snowUser = PaasContext.getProperty("snow.username", "u_sa_ebay_reparo");
        if(openBreakfixTickets.size() == 1) {
            selectedTicket = openBreakfixTickets.get(0);
        }else if(openBreakfixTickets.size() > 1) {
            	
            //Should update on the REPARO opened ticket if any. If there are more than one ticket opened by REPARO, close it.
            for(int i = 0; i < openBreakfixTickets.size(); i++) {
            	if(i==0) {
            		selectedTicket = openBreakfixTickets.get(i);
            		continue;
            	}
            	Entity dupTicket = null;
                String ticketOwner = openBreakfixTickets.get(i).get("requester_login");
                if(StringUtils.isBlank(ticketOwner)) {
                	ticketOwner = openBreakfixTickets.get(i).get("requester");
                }
                String pendingOn = openBreakfixTickets.get(i).get("pending_on");
                if(StringUtils.isBlank(pendingOn)) {
                	pendingOn = openBreakfixTickets.get(i).get("pendingon");
                }
            	String ticketOwnerSelected = selectedTicket.get("requester_login");
            	if(StringUtils.isBlank(ticketOwnerSelected)) {
            		ticketOwnerSelected = selectedTicket.get("requester");
                }
                String pendingOnSelected = selectedTicket.get("pending_on");
                if(StringUtils.isBlank(pendingOnSelected)) {
                	pendingOnSelected = selectedTicket.get("pendingon");
                }
                int path = -1;
                if(snowUser.equalsIgnoreCase(ticketOwnerSelected) && !snowUser.equalsIgnoreCase(ticketOwner)) {      	
                	dupTicket = openBreakfixTickets.get(i);
                	path = 1;
                }else if(!snowUser.equalsIgnoreCase(ticketOwnerSelected) && snowUser.equalsIgnoreCase(ticketOwner)) {
                	dupTicket = selectedTicket;
                	selectedTicket = openBreakfixTickets.get(i);
                	path = 2;
                }else {
                	if(StringUtils.isNotBlank(pendingOnSelected) && StringUtils.isBlank(pendingOn)) {      	
                    	dupTicket = openBreakfixTickets.get(i);
                    	path = 3;
                    }else if(StringUtils.isBlank(pendingOnSelected) && StringUtils.isNotBlank(pendingOn)) {
                    	dupTicket = selectedTicket;
                    	selectedTicket = openBreakfixTickets.get(i);
                    	path = 4;
                    }else {
                    	dupTicket = openBreakfixTickets.get(i);
                    	path = 5;
                    }
                }
                
                if(dupTicket!=null && (snowUser.equalsIgnoreCase(StringUtils.isNotBlank(dupTicket.get("requester_login"))?dupTicket.get("requester_login"):dupTicket.get("requester")) || closeOthers)) {
                	
                	if((StringUtils.containsIgnoreCase(pendingOn, "VENDOR") && !StringUtils.containsIgnoreCase(pendingOn, "Failed Healthy") && !StringUtils.containsIgnoreCase(pendingOn, "Done")) || (StringUtils.containsIgnoreCase(pendingOn, "L1") && !StringUtils.containsIgnoreCase(pendingOn, "Failed Healthy") && !StringUtils.containsIgnoreCase(pendingOn, "Done"))) {
                		
                		String p = "L1 RESOLUTION";
                    	if(StringUtils.containsIgnoreCase(pendingOn, "VENDOR")) {
                    		p = "VENDOR RESOLUTION";
                    	}
                    	
                		TraceAndSnowService.getService().updateTicket(dupTicket.get(StateConstants.TICKET_ID), p, "this ticket need to be cancelled as a duplication with "+selectedTicket.get(StateConstants.TICKET_ID));
                		SnowClient.getService().updateTicket(dupTicket.get(StateConstants.TICKET_ID), SnowClient.UpdateType.WFINC, "\"u_resolution_type\":\"Not Repaired\",\"u_resolution_subtype\":\"Duplicate Ticket\"");

                		String l1taskNumber = dupTicket.get("l1task_number");
                		if(StringUtils.isNotBlank(l1taskNumber)) {
                			List<Entity> entities = SnowClient.getService().queryScTaskByIdOrNumber(l1taskNumber);
                    		if(entities!=null && entities.size()>0){
                        		Entity e = entities.get(0);
                        		String status = e.get("sysadminservice_status");
                        		String id = e.get("id");
                        		if(StringUtils.equalsIgnoreCase(status, "open")) {
                        			SnowClient.getService().updateTicket(id, SnowClient.UpdateType.SCTASK, "\"comments\":\""+"this ticket need to be cancelled as a duplication with "+selectedTicket.get(StateConstants.TICKET_ID)+"\"");

                        		}
                    		}
                		}

                	}else {
                		
	                    TraceAndSnowService.getService().closeTicketWithDupResolution(dupTicket.get(StateConstants.TICKET_ID), 
	                            "Close this ticket as it has already a ticket opened. "+selectedTicket.get(StateConstants.TICKET_ID));
	                    LOG.INFO(this, "Closed "+dupTicket.get(StateConstants.TICKET_ID)+". as dup of "+selectedTicket.get(StateConstants.TICKET_ID)+". path is >>"+path);
                	}
                }
            }
                
            
        }
        else {
            selectedTicket = null;
        }
        
        return selectedTicket;
    }
	
	public List<Entity> getTickets(String assetId){
		if (PaasContext.getBooleanProperty("reparo.lcm.tickets.trace.useIndex", false))
			return getTicketsFromIndex(assetId);
		else
			return getTicketsFromTraceOrSnow(assetId);

	}
//	public List<Entity> getRecentVendorDoneTickets() {
//		List<Entity> result =  ticketCache.getRecentVendorDoneTickets();		
//		return result;
//	}	
	
	public Entity getLatestOpenBreakfixTicketFromTraceOrSnow(String assetId) {
		List<Entity> tickets = null;
		if (PaasContext.getBooleanProperty("reparo.lcm.tickets.trace.useIndex", false)) {
			tickets = getTicketsFromIndex(assetId);
		}else {
			tickets =  ticketCache.getTickets(assetId);
			if(!ticketCache.isLastUpateSucceeded() || tickets.isEmpty()){ // if we failed (e.g. trace issue), we turn to use Index.
				LOG.WARN(this, "Using Indexed Status of Tickets due to trace query issue for asset "+assetId);
				tickets = getTicketsFromIndex(assetId);
			}
			
		}

		
		if (tickets!=null && tickets.size()>0){
			for (final Entity ticket : tickets) {// already sorted by date desc
				try{
					if (ticket == null){
						continue;
					}
					boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
        			if(resolved){
        				continue;
        			}
					if (! BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype"))){
						continue;
					}
				}catch(Exception ignore) {
					
				}
				return ticket;
			}
		}
		return null;
	}

	public List<Entity> getTicketsFromTraceOrSnow(String assetId) {
		if (PaasContext.getBooleanProperty("reparo.lcm.tickets.trace.useIndex", false)) {
			return getTicketsFromIndex(assetId);
		}

		List<Entity> result =  ticketCache.getTickets(assetId);
		if(!ticketCache.isLastUpateSucceeded() || result.isEmpty()){ // if we failed (e.g. trace issue), we turn to use Index.
			LOG.WARN(this, "Using Indexed Status of Tickets due to trace query issue for asset "+assetId);
			return getTicketsFromIndex(assetId);
		}
		return result;
	}

	private List<Entity> getTicketsFromIndex(String assetId) {
		return IndexManager.getInstance().tickets(PaasContext.getSource(""), assetId, false).getResult();
	}
	
	public void saveState(String assetId, LCMState state, String user) throws Exception {
	    if(state == null) {
	        return;
	    }
	    
	    JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
        if (userData == null) {
            userData = new JSONObject();
        }
        userData.put("lcm_state", state.name());
        StateUpdate.setReparoUserData(assetId, userData, user, "Set asset as " + state.name());
	}
	
	public void setJobHistoryState(String assetId, String jobName, String value, String user) throws Exception {	    
	    JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
        if (userData == null) {
            userData = new JSONObject();
        }
        userData.put(jobName, value);
        StateUpdate.setReparoUserData(assetId, userData, user, "Set asset job status to '"+value+"'");
	}
	
	public String getJobHistoryState(String assetId, String jobName) throws Exception {	    
		try{
			JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
	        if(userData != null && userData.containsKey(jobName)) {
	            String state = userData.getString(jobName);	            
	            return state;
	        }
		}catch(Exception e){
			LOG.ERROR(e, e.getMessage());
		}
        return null;
	}
		
	
	public static LCMState loadState(String assetId) {
		try{
			JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
	        if(userData != null && userData.containsKey("lcm_state")) {
	            String lcmState = userData.getString("lcm_state");
	            LCMState state = LCMState.parse(lcmState);
	            return state;
	        }
		}catch(Exception e){
			LOG.ERROR(e, e.getMessage());
		}
        return LCMState.Unknown;
	}
	
	
private LCMState deduceLCMState(String assetId, boolean onlyRefreshGood, boolean markInrepairRepaired) {
	
		LCMState stateOld = this.loadState(assetId);
		//for asset already in following state, it should not be changed by re-mapping.
		if (stateOld==LCMState.NoManaged || stateOld==LCMState.Repaired){
			return stateOld;
		}
		
		//if onlyRefreshNecessary not refresh Down/Error/InRepair status
		if (onlyRefreshGood && (stateOld==LCMState.Down || stateOld==LCMState.InRepair || stateOld==LCMState.Error)){
			return stateOld;
		}	
			
		LCMState stateNew = LCMState.Unknown;
		
		Entity asset = StateServer.getInstance().asset(null, assetId, SOURCE.DEFAULT).getSingle();

		Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
                StateServer.SOURCE.DEFAULT).getFirst();
		
		int vmcount = 0;
		try{
			if(nodeServer!=null){
				String fqdn = nodeServer.get(StateConstants.FQDN);
				List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(fqdn, StateServer.SOURCE.DEFAULT).getResult();
				if(virtualMachines!=null){
					vmcount = virtualMachines.size();
				}
			}
		}catch(Exception ignore){}
		
		if (asset == null){
			stateNew = LCMState.NoAsset;
		}else if (AssetHealthStatus.seedetail.toString().equalsIgnoreCase(asset.get("healthstatus"))){
			stateNew = LCMState.NoManaged;
		}else{
			boolean bfOpen = false;
			boolean liveBfOpen = false;
			boolean markRepaired =  false;
    		List<Entity> tickets = getTicketsFromTraceOrSnow(assetId);
			LOG.DEBUG(this, String.format("%d trace tickets found for %s",tickets.size(), assetId));
			if (tickets!=null && tickets.size()>0){
				for (Entity ticket : tickets) {// already sorted by date desc
					if (ticket == null){
						continue;
					}
					boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
        			if(resolved){
        				continue;
        			}
					if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype")) && !BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type"))){
						continue;
					}		
					if (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get("type"))){
						liveBfOpen = true;
					}
					
					String title = ticket.get("title");
					String resolution = ticket.get("resolution");
            		String pending_status = ticket.get("pending_on");
            		if("RESOLUTION".equalsIgnoreCase(pending_status)){
            			continue;
            		}
            		bfOpen = true;
            		String ticket_status = ticket.get("sysadminservice_status");
            		String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");				
    				String requester_login = ticket.get("requester_login");	
    				
    				
            		if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))){
            			markRepaired = false;
            		}else if((StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) || "OTHER".equalsIgnoreCase(pending_status) || (StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) ) {
            			markRepaired = false;	    
            		}else{
            			markRepaired = true && markInrepairRepaired;
            		}
            		
					break;
				}

			}
	        switch(stateOld){         	
	        	case NoManaged:
	        	case Repaired:	        		        
		        	
		        	stateNew = stateOld; //for asset already in above state, it should not be changed by re-mapping.
		        	break;
		        	
		        case InRepair:
		        	if (!bfOpen && ticketCache.getTicketCacheSize()>0){//if trace is up and there is no ticket open, then make the asset as repaired
		        		stateNew = LCMState.Repaired;		        		
		        	}else if (markRepaired){		        	
		        		stateNew = LCMState.Repaired;
		        	}else{
		        		stateNew = stateOld;
		        	}
		        	break;
		        	
		        case Error:		
		        case NoAsset:
		        case New:
		        case Registered:
		        case Good:
		        case DownGraded:
		        case Down:
		        case Unknown: 
	        	
		        	String healthstatus = asset.get("healthstatus");
		    		boolean pingable = true;
		    		boolean inSACheck = false;
		    		if (nodeServer==null){
		    			pingable = false;
		    		}else{
			    		String ip = nodeServer.get(StateConstants.IPADDRESS);
			    		String fqdn = nodeServer.get(StateConstants.FQDN);
			    		String computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
			    		inSACheck = statusEquals(AdminStatus.SACHECK, nodeServer.get(StateConstants.ADMINSTATUS));
			    		if(ip!=null){
			    			pingable = NetworkUtil.ping(ip, 3);
			    		}
		    		}
		    		
					
		    		if (nodeServer==null){ //not has node server, so ping check and SAcheck is n/a
		    			if (bfOpen){
		    				if(asset != null && AssetHealthStatus.probation.toString().equalsIgnoreCase(asset.get("healthstatus"))){
		    					stateNew = LCMState.Repaired;
		    				}else {
		    					stateNew = LCMState.InRepair;
		    				}
		    			}else if (AssetHealthStatus.healthy.toString().equalsIgnoreCase(healthstatus)){
		    				stateNew = LCMState.Registered;
		    			}else if(AssetHealthStatus.maintenance.toString().equalsIgnoreCase(healthstatus)){
		    				stateNew = LCMState.Error;
		    			}else if(AssetHealthStatus.probation.toString().equalsIgnoreCase(healthstatus)){
		    				stateNew = LCMState.Registered;
		    			}else if(stateOld == LCMState.Unknown){
		    				stateNew = LCMState.Registered;
		    			}else{
		    				stateNew = LCMState.Unknown;
		    			}
		    			
		    		}else{ //has node server, need do adminstatus / ping check
		    			if(bfOpen && !inSACheck && pingable){ //for disk hot fix case, may have open bf ticket when server is in traffic
		    				stateNew = LCMState.DownGraded;
		    			}else if (AssetHealthStatus.healthy.toString().equalsIgnoreCase(healthstatus) || AssetHealthStatus.probation.toString().equalsIgnoreCase(healthstatus)){				
		    				if(pingable){
		    					stateNew = LCMState.Good;
		    				}else{
		    					if(stateOld==LCMState.Error){
		    						if(liveBfOpen || (bfOpen && vmcount>0)){ //not set lcm status to error that may cause vm offboard when a breakfix ticket already opened by user
		    							stateNew = LCMState.Down;
		    						}else{
		    							stateNew = LCMState.Error;
		    						}
		    					}else{
		    						stateNew = LCMState.Down;
		    					}
		    				}
		    			}else if(AssetHealthStatus.maintenance.toString().equalsIgnoreCase(healthstatus)){
		    				if (statusEquals(AdminStatus.SACHECK, nodeServer.get("adminstatus"))){	
		    					if(pingable){
		    						stateNew = LCMState.DownGraded;
		    					}else{
		    						if(liveBfOpen || (bfOpen && vmcount>0)){
		    							stateNew = LCMState.Down;
		    						}else{
		    							stateNew = LCMState.Error;
		    						}
		    					}
		    				}else{
		    					if(pingable){
		    						stateNew = LCMState.DownGraded;
		    					}else{
		    						if(stateOld==LCMState.Error){
		    							if(liveBfOpen || (bfOpen && vmcount>0)){
			    							stateNew = LCMState.Down;
			    						}else{
			    							stateNew = LCMState.Error;
			    						}
			    					}else{
			    						stateNew = LCMState.Down;
			    					}
		    					}
		    				}
		    			}else{
		    				stateNew = LCMState.Unknown;
		    			}
		    		}
		        	
		    			
	        }
	        
	        if(stateNew==LCMState.Unknown){
				stateNew = stateOld;
			}else if(LCMState.Down.equals(stateNew) && stateNew.equals(stateOld)){
				if(!bfOpen && AssetLifeManager.getInstance().errorState(assetId)){
					stateNew = LCMState.Error;
				}
			}
		}
		
		//double confirm health status is maintenance and sacheck set here in case anyone else changed it outside
		if(LCMState.InRepair.equals(stateNew)||LCMState.Repaired.equals(stateNew)){
		    if(asset != null && !AssetHealthStatus.probation.toString().equalsIgnoreCase(asset.get("healthstatus"))){
        	try {
        		StateUpdate.setHealthstatus(assetId,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), authuser, "sync with lcm "+stateNew+" status");
        		if(null != nodeServer){
        			StateUpdate.setAdminstatus(nodeServer.getName(), AdminStatus.SACHECK.toString(), authuser, "sync with lcm "+stateNew+" status");
        		}
			} catch (Exception e) {
				LOG.ERROR(this, String.format("healthstatus %s or admin status %s written failed",StateServerUtil.HEALTHSTATUS.Maintenance.toString(), AdminStatus.SACHECK.toString()));
			}
		    }
        }
		
		
    	
        if (stateNew!=stateOld && stateNew!=LCMState.NoManaged && stateNew!=LCMState.Repaired){
        	try {
        		//update cms userdata if lcmState is different with old data
				LifeCycleManager.getInstance().saveState(assetId, stateNew, "reparo_admin");
				//log history
				AssetLifeManager.getInstance().addLifeStatus(assetId, "deduceLCMState", LifeStatusDetail.Operation.FUNCTION, stateNew, true, "mapping lcm state");
			} catch (Exception e) {
				LOG.ERROR(this, String.format("%s lcm status written failed %s",assetId, stateNew.toString()));
			}

        }
        return stateNew;
			
	}

	
	
	<T extends Enum<?>> boolean statusEquals(T status, String value) {
		return status.toString().equalsIgnoreCase(value);
	}

	
	public LCMState getLCMState(String assetId, boolean onlyRefreshGood, boolean markInrepairRepaired) {
		return deduceLCMState(assetId, onlyRefreshGood, markInrepairRepaired);
	}

	public void setJobContext(JobContext ctx, LCMState state, boolean markInrepairRepaired) throws JobException {
		final JSONObject jsonInput = ctx.getJsonInput();
		final JSONObject jsonResult = ctx.getJsonResult();

		final String targets = jsonInput.getString(JobConstants.TARGETS);
		if (state == null || LCMState.Unknown == state) {
			state = getLCMState(targets, false, markInrepairRepaired);
		}
		jsonResult.put(JobConstants.LCM_STATUS, state.toString());
		ctx.setResult(jsonResult);
		ctx.changeJobData(JobStatusEnum.EXECUTING,
				"LCM managed target: " + targets + ". state:'" + state.toString() + "'");

	}

}