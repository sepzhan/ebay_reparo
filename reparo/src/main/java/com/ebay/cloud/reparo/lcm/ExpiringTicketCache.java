package com.ebay.cloud.reparo.lcm;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.TicketComparable;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

public class ExpiringTicketCache {
	
	private Map<String, EntityResult> ticketCache = new HashMap<String, EntityResult>();
	private long lastUpdate = 0;
	private boolean lastUpateSucceeded = false;
	private boolean initiated = false;
	private Boolean syncing = false;

	/***
	 * Expiring time in seconds
	 * @return
	 */
	public int getExpiringTime(){
		return PaasContext.getIntProperty("reparo.lcm.tickets.trace.expire_time", 300);
	}
	
	public int getTraceUnstableTime(){
		return PaasContext.getIntProperty("reparo.lcm.tickets.trace.expire_time", 12 * 3600);
	}
	
	public int getRecentTicketDays(){
		return PaasContext.getIntProperty("reparo.lcm.tickets.trace.recent_days", 1);
	}

	public int getAllTicketDays() {
		return PaasContext.getIntProperty("trace.find.daysOld", 60);
	}

	public int getTicketMaxDays() {
		return PaasContext.getIntProperty("reparo.lcm.tickets.trace.max_days", 365 * 2);
	}
	
	public List<Entity> getTickets(String id) {
		Boolean updateResult = true;
		if(System.currentTimeMillis() - lastUpdate > getExpiringTime() * 1000){
			updateResult = updateCache();
		}

//		if(!updateResult) {
//			if(System.currentTimeMillis() - lastUpdate >  getTraceUnstableTime() * 1000){
//				throw new Exception("Failed to get latest tickets from Trace Service");
//			}
//		}

		EntityResult er = ticketCache.get(id);
		if(er == null)
			return new ArrayList<Entity>();
		List<Entity> list = er.getResult();
		Collections.sort(list, new TicketComparable());
		return new ArrayList<Entity>(list);
	}
	
//	synchronized public List<Entity> getRecentVendorDoneTickets(){
//		if(System.currentTimeMillis() - lastUpdate > getExpiringTime() * 1000){
//			updateCache();
//		}
//		List<Entity> result = new ArrayList<Entity>();
//		for (Map.Entry<String, EntityResult> entry : ticketCache.entrySet())
//		{
//			EntityResult er = entry.getValue();
//			if(er == null)
//				continue;
//			
//			for(Entity ticket: er.getResult()){
//				if(ticket == null || "true".equalsIgnoreCase(ticket.get("resolved"))){
//					continue;
//				}
//				
//
//				String traceUser = PaasContext.getProperty("trace.user", "api_cloud_paas");				
//				String requester_login = ticket.get("requester_login");	
//				if (requester_login==null || !requester_login.equalsIgnoreCase(traceUser)){
//					continue;
//				}				
//				String pending_status = ticket.get("pending_on");
//				String vendordone = PaasContext.getProperty("trace.vendordone", "VENDOR DONE");
//				
//				if (pending_status==null || !pending_status.equalsIgnoreCase(vendordone)){
//					continue;
//				}
//				LOG.INFO(this, "find vendor done task on asset>>>" + ticket.getName());
//				result.add(ticket);
//				
//			}
//		}
//		return result;
//	}
	
	private void addToTicketCache(EntityResult er){
		if(er == null)
			return;
		
		for(Entity ticket: er.getResult()){
			if(ticket == null)
				continue;
			String assetid = ticket.getName();
			if(StringUtils.isBlank(assetid))
				continue;
			
			EntityResult list = ticketCache.get(assetid);
			if(list == null){
				list = new EntityResult();
				ticketCache.put(assetid, list);
			}
			
			if(!this.hasTicket(list, ticket)) {
				addExtraAttr(ticket);
				list.appendResult(ticket);
			}
		}
	}
	
	private boolean hasTicket(EntityResult list, Entity ticket) {
		String id = ticket.get(StateConstants.TICKET_ID);
		return list.containsEntity(StateConstants.TICKET_ID, id);
	}

	private void updateTicketCache(EntityResult er){
		if(er == null)
			return;

		for(Entity ticket: er.getResult()){
			if(ticket == null)
				continue;
			String assetid = ticket.getName();
			if(StringUtils.isBlank(assetid))
				continue;

			EntityResult list = ticketCache.get(assetid);
			if(list == null){
				list = new EntityResult();
				list.setResult(new ArrayList<Entity>());
				ticketCache.put(assetid, list);
			}

			addExtraAttr(ticket);
			String id = ticket.get(StateConstants.TICKET_ID);
			if (id == null) {
				LOG.ERROR(this, String.format("Expiring Ticket Cache: ticket id is null for %s", assetid));
			}
			ticket.set(StateConstants.TICKET_ID, id);
			boolean found = false;
			List<Entity> expiredEntities = new ArrayList<Entity>();
			for (Entity existingTicket : list.getResult()) {
				if (!StringUtils.isBlank(id) && id.equals(existingTicket.get(StateConstants.ID))) {
					existingTicket.putAll(ticket.getAll());
					found = true;
				}
				String create_timestamp = existingTicket.get("create_timestamp");
				if (DateUtil.daysBetween(create_timestamp, DateUtil.now()) > this.getTicketMaxDays()) {
					expiredEntities.add(existingTicket);
				}
			}
			if (!found) {
				list.appendResult(ticket);
			}
			if (!expiredEntities.isEmpty()) {
				for (Entity expiredEntity : expiredEntities) {
					list.getResult().remove(expiredEntity);
				}
			}
		}
	}

	private void addExtraAttr(Entity ticket) {
		ticket.set("tickettype", ticket.get("type"));
		String status = ticket.get("sysadminservice_status");
		ticket.set("status", status);
		ticket.set("date", ticket.get("ops_original_commit_date"));
		ticket.set("completed", ticket.get("actual_complete_time"));
		
		boolean resolved = ("Resolved".equals(status) ||
                "Closed".equals(status) || "Cancelled".equals(status));
		ticket.set("resolved", Boolean.toString(resolved));
		
	}

	private boolean initCache(){
		TraceAndSnowService traceService=null;
		SnowClient sClient = SnowClient.getService();	
		try{
			traceService = TraceAndSnowService.getService();
		}catch(Exception e){
			LOG.ERROR(this, e, "cannot get Trace Service");
		}
		this.ticketCache.clear();
		/*
		if(traceService!=null){
			EntityResult tBreakfix, tBreakfix2, tHVR, tBreakfixOpen, tBreakfixOpen2, tHVROpen;
			try{
				tBreakfix = traceService.findRecentTickets("FIND_SASRV", "BreakFix", Integer.toString(getAllTicketDays()));
				if(tBreakfix != null) {
					addToTicketCache(tBreakfix);
				}
				
				tBreakfix2 = traceService.findRecentTickets("FIND_SASRV", "LiveBreakFix", Integer.toString(getAllTicketDays()));
				if(tBreakfix2!=null){
					addToTicketCache(tBreakfix2);
				}
				tHVR = traceService.findRecentTickets("FIND_SASRV", "Hypervisor Repair", Integer.toString(getAllTicketDays()));
				if(tHVR != null) {
					addToTicketCache(tHVR);
				}
				
			}catch(Exception e){
				LOG.ERROR(this, e, "cannot get tickets from Trace Service.");
			}
	
			try{
				tBreakfixOpen = traceService.findOpenTickets("FIND_SASRV", "BreakFix");
				if(tBreakfixOpen != null) {
					updateTicketCache(tBreakfixOpen);
				}
				
				tBreakfixOpen2 = traceService.findOpenTickets("FIND_SASRV", "LiveBreakFix");
				if(tBreakfixOpen2!= null){
					updateTicketCache(tBreakfixOpen2);
				}
				tHVROpen = traceService.findOpenTickets("FIND_SASRV", "Hypervisor Repair");
				if(tHVROpen != null) {
					updateTicketCache(tHVROpen);
				}
				
			}catch(Exception e){
				LOG.ERROR(this, e, "cannot get open tickets from Trace Service.");
			}
		}*/
		if(sClient!=null && sClient.isSnowEnabled()){
			try{
				EntityResult sBreakfix=null;
				int i = 5;
				while(i>0){
					sBreakfix = new EntityResult(sClient.queryOpenBreakfixTicketOrCreatedInDays(getAllTicketDays()));
					if(sBreakfix != null && sBreakfix.getTotalNum()>0) {
						break;
					}else{
						i--;
					}
				}
				if(sBreakfix != null && sBreakfix.getTotalNum()>0) {
					LOG.INFO(this, "queryOpenBreakfixTicketOrCreatedInDays returns size "+sBreakfix.getTotalNum()+" @"+new Date());
					addToTicketCache(sBreakfix);
				}else{
					LOG.ERROR(this, "queryOpenBreakfixTicketOrCreatedInDays returns empty. @"+new Date());
				}
			}catch(Exception e){
				LOG.ERROR(this, e, "queryOpenBreakfixTicketOrCreatedInDays cannot get tickets from Snow Service. @"+new Date());
			}
		}
		if(this.ticketCache==null || this.ticketCache.size()==0){
			return false;
		}
		
		this.lastUpdate = System.currentTimeMillis();
		this.initiated = true;
		return true;
	}

	private Boolean updateCache() {
		synchronized (syncing) {
			if (syncing) {
				return false;
			}
			syncing = true;
		}

		// final ExpiringTicketCache expiringTicketCache = this;
		final ExecutorService executorService = Executors.newSingleThreadExecutor();
		Future<Boolean> future = executorService.submit(new Callable<Boolean>() {
			public Boolean call() throws Exception {
				if (!initiated) {
					return initCache();
				}

				TraceAndSnowService traceService = null;
				try {
					traceService = TraceAndSnowService.getService();
				} catch (Exception e) {
					LOG.ERROR(this, e, "cannot get Trace Service");
				}
				boolean traceError = false;
				/*if(traceService!=null){
					EntityResult tBreakfix=null, tBreakfix2=null, tHVR=null;
					try {
						tBreakfix = traceService.findRecentUpdatedTickets("FIND_SASRV", "BreakFix",
								Integer.toString(getRecentTicketDays()));
						tBreakfix2 = traceService.findRecentUpdatedTickets("FIND_SASRV", "LiveBreakFix",
								Integer.toString(getRecentTicketDays()));
						tHVR = traceService.findRecentUpdatedTickets("FIND_SASRV", "Hypervisor Repair",
								Integer.toString(getRecentTicketDays()));
					} catch (Exception e) {
						traceError = true;
						LOG.ERROR(this, e, "cannot update tickets from Trace Service.");
					}
	
					if (tBreakfix == null || tHVR == null) {// null indicates query
						traceError = true;
						LOG.ERROR(this, "cannot get any update tickets from Trace Service.");
					}
					if(tBreakfix!=null){
						updateTicketCache(tBreakfix);
					}
					if(tBreakfix2!=null){
						updateTicketCache(tBreakfix2);
					}
					if(tHVR!=null){
						updateTicketCache(tHVR);
					}
					
				}*/
				SnowClient sClient = SnowClient.getService();	
				boolean snowError = false;
				if(sClient!=null && sClient.isSnowEnabled()){
					try{
						EntityResult sBreakfix;
						sBreakfix = new EntityResult(sClient.queryRecentUpdatedBreakfixTicketInDays(getRecentTicketDays()));
						if(sBreakfix != null) {
							updateTicketCache(sBreakfix);
						}
					}catch(Exception e){
						snowError = true;
						LOG.ERROR(this, e, "cannot get tickets from Snow Service.");
					}
				}
				if(snowError){
					return false;
				}else{
					return true;
				}
			}
		});
		try {
			Boolean result = future.get(PaasContext.getIntProperty("trace.ticket.update.timeout", 590),
					TimeUnit.SECONDS);
			if (result) {
				setLastUpdate(System.currentTimeMillis());
				setLastUpateSucceeded(true);
			}
			return result;
		} catch (Exception ex) {
			LOG.ERROR(this, ex, "Failed to update trace ticket cacahe, error: " + ex.getMessage());
			setLastUpateSucceeded(false);
		} finally {
			syncing = false;

			if (future != null && !future.isDone()) {
				future.cancel(true);
			}
			executorService.shutdownNow();
		}
		return false;
	}

	public boolean isLastUpateSucceeded() {
		return lastUpateSucceeded;
	}
	
	public void setLastUpateSucceeded(Boolean lastUpateSucceeded) {
		this.lastUpateSucceeded = lastUpateSucceeded;
	}
	
	public void setLastUpdate(Long lastUpdateTime) {
		this.lastUpdate = lastUpdateTime;
	}
	
	public int getTicketCacheSize() {
		return ticketCache==null?0:ticketCache.size();
	}
	
	

}
