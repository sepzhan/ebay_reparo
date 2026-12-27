package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.Remediate;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;


/**
 * NewBreakfixScanSharkJob: automate kicking off a FixAssetJob on servers automatically after new breakfix open manually
 *
 */
public class NewBreakfixScanSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "NewBreakfixScanSharkJob";

    //Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    @Override
	public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            PaasContext.getProperty("job.NewBreakfixScanShark.describe"));
    }

    
    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_NEWBREAKFIXSCANSHARK)) {
            LOG.WARN(this,
                "NewBreakfixScanSharkJob NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
            );
            return;
        }

        
        final JSONObject jsonResult = cronContext.getJsonResult();
        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);

        if (PaasContext.getBooleanProperty("remediation.newmanualbreakfixscan.enable", true)) {
        	
        	
            try {
            	EntityResult result = StateServer.getInstance().getAllMaintenanceAsset();
            	
            	ExecutorService executor = PaasContext.newFixedThreadPool(10, 90000);
    			
    			if(result != null && result.getTotalNum() > 0) {
                  for (final Entity entity : result.getResult()) {
                	final String assetId = entity.getName();
					try{
    					if (assetId == null){
    						continue;
    					}
    					
    					executor.submit(new Callable<Void>() {
			                public Void call() throws Exception {
			                	if(entity.contains("userData")) {
									String userData = entity.get("userData");
									if(StringUtils.containsIgnoreCase(userData, "latest_breakfixreason")) {
										org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(userData);
										String ticketId = (String)o.getJSONObject("latest_breakfixreason").get("ticket");
										if(StringUtils.isNotBlank(ticketId)) {
											
											List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetId);
											boolean found = false;
				                    	    if (tickets != null && tickets.size() > 0) {
				                    	        for (Entity ticket : tickets) {
				                    	            if (ticket == null) {
				                    	                continue;
				                    	            }
				                    	            boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
				                    	            if (resolved) {
				                    	                continue;
				                    	            }
				                    	            if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("type"))) {
				                    	                continue;
				                    	            }
				                    	            String tid = ticket.get(StateConstants.TICKET_ID);
				                    	            //LOG.INFO(this, String.format("find opening break fix ticket for %s>>%s", assetId, tid));
				                    	            if(ticketId.equalsIgnoreCase(tid)) {
				                    	            	found = true;
				                    	            	break;
				                    	            }
				                    	        }
				                    	    }
				                    	    if(found) {
				                    	    	return null;
				                    	    }
										}
									}
								}
								List<Entity> list = SnowClient.getService().queryOpenBreakfixTicketByAssetId(assetId);
								if(list!=null && list.size()>0) {
									for(Entity ticket : list) {
										String pending_status = ticket.get("pending_on");
				                		String wfinc_category = ticket.get("wfinc_category");
				                		String status = ticket.get("sysadminservice_status");
										if(StringUtils.equalsIgnoreCase(status, "Closed") || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) ||
												//"Underperforming".equalsIgnoreCase(wfinc_category) || "Server Unstable".equalsIgnoreCase(wfinc_category) || "EXTENDED BURN-IN".equalsIgnoreCase(pending_status) || 
												"Performance Validation".equalsIgnoreCase(pending_status) || "EXTENDED BURN-IN".equalsIgnoreCase(pending_status) || "Test Ticket".equalsIgnoreCase(wfinc_category) || "VENDOR".equalsIgnoreCase(pending_status) || "L1".equalsIgnoreCase(pending_status) || (StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) || (StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) ||
				                				"OTHER".equalsIgnoreCase(pending_status)){
				                			continue;
				                		}
										
										int c = -1;
										try {
											c = JobsManager.getInstance().getJobCount(assetId,1,"FixAssetJob", null);
										}catch(Exception ignore) {}
										if(c>0 || c==-1) {
											continue;
										}
										LOG.INFO(this,"NewBreakfixScanSharkJob detected>>>"+assetId);
										EntityResponse r = new EntityResponse("fixasset", assetId, null, null, null);
										r.setUser("_REPARO_ADMIN");
										 
										String rackid = StateServer.getInstance().getRack(assetId, SOURCE.DEFAULT);
								        try{
								        	Remediate.doFixAsset(r, rackid, assetId, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
									    	if (r!=null && StringUtils.isNotBlank(r.getId())){
												LOG.INFO(this,"NewBreakfixScanSharkJob FAJ kickoff success>>>"+assetId+">>>"+r.getId());
									    	}else{
												LOG.INFO(this,"NewBreakfixScanSharkJob FAJ kickoff fail>>>"+assetId);
									    	}
								        }catch(Exception e){
											LOG.ERROR(this,"NewBreakfixScanSharkJob FAJ kickoff fail>>>"+assetId);
								        }
									}
								}
		    					return null;
			                }
    					});
					}catch(Exception ignore){}
        					
        				
        			
                  }
                  executor.shutdown();
                  // Wait for up to 4 minutes for all threads to finish
                  try {
                	  executor.awaitTermination(14, TimeUnit.MINUTES);                	  
                  } catch (Exception ex) {
                	  LOG.ERROR(this, "Executor timed out");
                	  executor.shutdownNow();
                  }
    			}
    			
            } catch (Throwable e) {
                LOG.ERROR(this, "error: " + e.getMessage());
            }
        }
        
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "NewBreakfixScanSharkJob Done with "+((new Date()).getTime() / 1000 - curTime)/60+" minutes");
    }
}
