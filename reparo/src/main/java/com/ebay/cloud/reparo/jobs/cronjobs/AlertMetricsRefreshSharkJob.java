package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO.FaultComponent;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.heatmap.sel.SelManager;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.lifemanagement.AssetAlertMetrics;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.ElasticSearchClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;


/**
 * AlertMetricsRefreshSharkJob: automate kicking off assets alert metrics refresh
 *
 */
public class AlertMetricsRefreshSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "AlertMetricsRefreshSharkJob";

    //Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    @Override
	public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
					PaasContext.getProperty("job.AlertMetricsRefreshShark.describe"));
    }

    
    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_ALERTMETRICSREFRESHSHARK)) {
            LOG.WARN(this,
                "AlertMetricsRefreshSharkJob NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
            );
            return;
        }

        
        final JSONObject jsonResult = cronContext.getJsonResult();
        final long start = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, start);

        LOG.INFO(this, "AlertMetricsRefresh SharkJob Start.");
        
        HashMap<String, String> assetSkuMap = new HashMap<String, String>();
        HashMap<String, String> lomSkuMap = new HashMap<String, String>();
		///////////////////
		final long start2 = (new Date()).getTime() / 1000;
        if (PaasContext.getBooleanProperty("cms.fwversion.refresh.enable", true)) {

	        try{
	        	final CMSClientContext context = CMSUpdate.buildContext("_REPARO_ADMIN", "Update asset attributes");
			    final CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
	        	ExecutorService executor = PaasContext.newFixedThreadPool(30, 90000);
		  		EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
		  	  		      "asset*", 999999, true);
	  			if(result!=null && result.getTotalNum()>0) {
	  		      for(final Entity en : result.getResult()) {
	  		    	final String assetid = en.get("assetid");
			      	if(StringUtils.isNotBlank(assetid)){
			      		executor.submit(new Callable<Void>() {
			                public Void call() throws Exception {
			                	
			                	try {
				  		      		MongoStorageManager mongoStorageManager = new MongoStorageManager();
				    				Entity assetSelEntity = mongoStorageManager.getFromCache(assetid, null);
				    				List<Entity> selEntities = new ArrayList<>(0);
				    				if(null != assetSelEntity){
				    					selEntities = Arrays.asList(assetSelEntity);
				    				}
									if(selEntities!=null && selEntities.size()>0){
										SelMetric e = (SelMetric)selEntities.get(0);
										if(e.contains("modificationDate") && StringUtils.isNotBlank(e.get("modificationDate"))) {
											Date modificationDate = new Date(Long.parseLong(e.get("modificationDate")));
											Date compareDate = new Date(new Date().getTime() - 2*3600000*24);
											if(modificationDate.after(compareDate)) {
												String fwversion = e.getBmcFMVersion();
												if(StringUtils.isNotBlank(fwversion)){
													fwversion= fwversion.trim();
													ICMSEntity assetEntity = CMSUpdate.getAssetServer(assetid);
													String bmcInfo = assetEntity.getFieldValue("bmc").toString();
													JSONObject bmcJson = JSONObject.fromObject(bmcInfo);
													String oldValue = bmcJson.getString("bmc_version");
													if(!StringUtils.equalsIgnoreCase(oldValue, fwversion)) {
														bmcJson.put("bmc_version", fwversion);		
														assetEntity.setFieldValue("bmc", CMSUpdate.getJSON(bmcJson.toString()));
													    cmsClient.updateEntity(assetEntity, context);
														LOG.INFO(this, "fwversion update executed on asset "+assetid+">>>from "+oldValue+" to "+fwversion);
													}else {
														LOG.DEBUG(this, "fwversion update skipped as no change on asset "+assetid+">>>"+fwversion);

													}
												}else {
													LOG.DEBUG(this, "fwversion update skipped as new version is blank on asset "+assetid+">>>"+modificationDate);

												}
											}else {
												LOG.DEBUG(this, "fwversion update skipped as not latest on asset "+assetid+">>>"+modificationDate);
											}
										}
										
									}
				  		      	}catch(Exception e) {
									LOG.ERROR(this, "fwversion update error on asset "+assetid+">>>"+e.getMessage());

				  		      	}
		    						
		    					return null;
			                }
    					});
			      	}
	  		      }
	  			}


				executor.shutdown();
				executor.awaitTermination(2, TimeUnit.HOURS);
	            
	        }catch(Exception e){
	        	LOG.ERROR(this, "Error occrued when executing fwversion sync task. "+e.getMessage());
	        }
        }
        
        final long end2 = (new Date()).getTime() / 1000;
		LOG.INFO(this, "fw version sync task take "+(end2 - start2)/60+" minutes");
		
		/////////////////////////////////////
		
		
        if (PaasContext.getBooleanProperty("alert.metrics.refresh.enable", true)) {
	        try{
	        	ExecutorService executor = PaasContext.newFixedThreadPool(50, 90000);
	        	List<LOMStatus> lomStatusList = IPMIStatusAccess.getLatestLomStatus();
	        	final List<String> sqlList = Collections.synchronizedList(new ArrayList<String>());
	        	Map<String, Integer> lomStatusMap = new HashMap<String, Integer>();
	        	for (LOMStatus status: lomStatusList) {
	        		lomStatusMap.put(status.getAssetid(), status.getError_type());
	        	}
	        	
		  		EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
		  	  		      "asset*", 999999, true);
	  			if(result!=null && result.getTotalNum()>0) {
	  			  int count = 0;
	  			  LOG.INFO(this, "AlertMetricsRefresh total count "+result.getTotalNum());
	  		      for(final Entity en : result.getResult()) {
	  		      	
	  		    	String assetid = en.get("assetid");
	  		    	String lomip = en.get("lomip");
//	  		    	String rackid = null;
//	  		    	String computetype = null;
//	  		    	String healthstatus = null;
//	  		    	String adminstatus = null;
//	  		    	String fqdn = null;
//	  		    	String ticketid = null;
			      	if(StringUtils.isNotBlank(assetid)){
//			      		rackid = en.get("rackid");
//			      		computetype = en.get("computetype");
//			      		healthstatus = en.get("healthstatus");
			      		assetSkuMap.put(assetid, en.get("sku"));
			      		lomSkuMap.put(lomip, en.get("sku"));
//	  		      		if(!StringUtils.equalsIgnoreCase(computetype, "warmcache")) {
//	  		      			try {
//			  		      		result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
//			  	  	  		      "server*"+assetid, 999999, true);
//			  		      		if(result!=null && result.getTotalNum()>0) {
//			  		      			Entity en2 = result.getResult().get(0);
//			  		      			adminstatus = en2.get("adminstatus");
//			  		      			fqdn = en2.get("hostname");
//			  		      		}
//	  		      			}catch(Exception ignore) {}
//	  		      		}
//		  		      	try {
//		  					EntityResult tresult = IndexManager.getInstance().tickets(PaasContext.getProperty("indexer.master", "eBay"), assetid, false);
//		  					if (tresult != null && tresult.getTotalNum() > 0) {
//		  		                for (Entity ticket : tresult.getResult()) {
//		  		                	ticketid = ticket.get(StateConstants.SNOW_WFINC_NUMBER);
//    			                	if(StringUtils.isBlank(ticketid)) {
//    			                		ticketid = ticket.get(StateConstants.TICKET_ID);
//    			                	}
//		  		                }
//		  					}
//		  		      	}catch(Exception ignore) {}
			      	}
	  		    	
			      	executor.submit(new UpdateTessCompute(en,lomStatusMap, count++, sqlList));
	  		      }
	  			}

//				List<String> azs = ExpiringTMEndpointCache.getAZs();
//				for (String az: azs) {					
//					List<String> nsList = ExpiringTMEndpointCache.getNameSpacesByAz(az);
//					if(nsList!=null) {
//						for (String ns: nsList) {							
//							executor.submit(new UpdateTessCompute(az, ns));
//						}
//					}
//				}
	  			try {
	  				CacheManager.getInstance().set("lomip.sku.map", lomSkuMap, 24*3600);
	  			}catch(Exception ignore) {}
				executor.shutdown();
				executor.awaitTermination(10, TimeUnit.HOURS);
				
				
				LOG.INFO(this, "AlertMetricsRefreshSharkJob insert number is >>>"+sqlList.size());
				int successCount = 0;
				if (sqlList != null && !sqlList.isEmpty()) {
					List<String> pendingSqlBatch = new ArrayList<>();
					int batchStartIndex = 0;
					for (int i = 0; i < sqlList.size(); i++) {
						pendingSqlBatch.add(sqlList.get(i));
						if ((i != 0 && i % 1000 == 0) || (i % 1000 != 0 && i == sqlList.size() - 1)) {
							for (int j = 0; j < pendingSqlBatch.size(); j++) {
								String sql = pendingSqlBatch.get(j);
								int rowsUpdated = DBAccess.update(sql);
								if (rowsUpdated > 0) {
									successCount++;
								} else {
									LOG.WARN(this, "AlertMetricsRefreshSharkJob update failed or no-op at index=" + (batchStartIndex + j) + ", sql=" + sql);
								}
							}
							pendingSqlBatch.clear();
							batchStartIndex = i + 1;
						}
					}
				}
				LOG.INFO(this, "AlertMetricsRefreshSharkJob updates success count >>>" + successCount);
	            
	        }catch(Exception e){
	        	LOG.ERROR(this, "Error occrued when executing AlertMetricsRefreshSharkJob. "+e.getMessage());
	        }
        }
        
        final long end = (new Date()).getTime() / 1000;
		LOG.INFO(this, "AlertMetricsRefreshSharkJob take "+(end - start)/60+" minutes");
		
		//////////////////////////
		
		LOG.INFO(this, "start breakfix tickets sync");
	    final long breakfixticketstart = (new Date()).getTime() / 1000;
		try {
			EntityResult sBreakfix=null;
			SnowClient sClient = SnowClient.getService();
            if(sClient!=null && sClient.isSnowEnabled()){
    			try{
    				sBreakfix = new EntityResult(sClient.queryTicketCreatedInDays(365));
    			}catch(Exception e){
    				
    			}
    		}
            
            if(sBreakfix != null && sBreakfix.getTotalNum()>0) {
            	ArrayList<String> docs = new ArrayList<String>();
            	for (Entity e : sBreakfix.getResult()) {
            		try {
	            		String assetid= e.getName();
	                    String resolved = e.get("resolved");
	                    String resolution = e.get("resolution");
	                    
	                    if(StringUtils.isNotBlank(assetid) && (StringUtils.equalsIgnoreCase(resolved, "true") || StringUtils.isNotBlank(resolution))) {
	                    	String rackid = e.get(StateConstants.RACKID);
		                    String createDate = e.get(StateConstants.CREATED);
		                    String taskid = e.get(StateConstants.TICKET_ID);
		                    String sctask_id = e.get("sctask_id");
		                    String wfinc_number = e.get("wfinc_number");
		                    String title = e.get(StateConstants.TITLE);
		                    String resolution_subtype = e.get("resolution_subtype");
		                    String sku = assetSkuMap.get(assetid);
		                    
	                    	JSONObject o = new JSONObject();
	    					o.put("createDate", createDate);
	    					o.put("_id", taskid);
	    					o.put("assetid", assetid);
	    					o.put("rack", rackid);
	    					o.put("sctask_id", sctask_id);
	    					o.put("wfinc_number", wfinc_number);
	    					o.put("title", title);
	    					o.put("resolution", resolution);
	    					o.put("resolution_subtype", resolution_subtype);
	    					o.put("sku", sku);

	    					docs.add(o.toString());
	                    }
            		}catch(Exception ignore) {}
					
                }
            	LOG.INFO(this, "breakfix tickets payload doc size is "+docs.size());
    			ElasticSearchClient.getService().bulkIndex("reparo_tickets_latest", "_doc", docs);
            }
            
            
			
	    }catch(Exception e) {
	    	LOG.ERROR(this, e,"breakfix tickets sync>>>"+e.getMessage());
	    }
	
	    final long breakfixticketend = (new Date()).getTime() / 1000;
	    
	    LOG.INFO(this, "breakfix tickets sync take "+(breakfixticketend-breakfixticketstart)/60+" minutes");
	    
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "AlertMetricsRefresh SharkJob Done.");
    }


    public static class UpdateTessCompute implements Runnable {
//		private String assetid;
//		private String rackid = null;
//		private String computetype = null;
//		private String healthstatus = null;
//		private String adminstatus = null;
//		private String fqdn = null;
//		private String ticketid = null;
    	private Entity en = null;
		private int count = -1;
		Map<String, Integer> lomStatusMap =null;
		List<String> sqlList = null;
		//private final Statement batchStmt;
		
		public UpdateTessCompute(Entity en, Map<String, Integer> lomStatusMap, int count, List<String> sqlList) {
//			this.assetid = assetid;
//			this.rackid = rackid;
//			this.computetype = computetype;
//			this.healthstatus = healthstatus;
//			this.adminstatus = adminstatus;
//			this.fqdn = fqdn;
//			this.ticketid = ticketid;
			this.lomStatusMap = lomStatusMap;
			this.en = en;
			this.count = count;
			this.sqlList = sqlList;
			//this.batchStmt = batchStmt;
		}

		@Override
		public void run() {
			final long start = (new Date()).getTime() / 1000;
			String assetid = null;
			try {
				
				assetid = en.get("assetid");
  		    	//String lomip = en.get("lomip");
  		    	String rackid = null;
  		    	String computetype = null;
  		    	String healthstatus = null;
  		    	String adminstatus = null;
  		    	String fqdn = null;
  		    	String ticketid = null;
		      	if(StringUtils.isNotBlank(assetid)){
		      		rackid = en.get("rackid");
		      		computetype = en.get("computetype");
		      		healthstatus = en.get("healthstatus");
  		      		if(!StringUtils.equalsIgnoreCase(computetype, "warmcache")) {
  		      			try {
  		      				EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
		  	  	  		      "server*"+assetid, 999999, true);
		  		      		if(result!=null && result.getTotalNum()>0) {
		  		      			Entity en2 = result.getResult().get(0);
		  		      			adminstatus = en2.get("adminstatus");
		  		      			fqdn = en2.get("hostname");
		  		      		}
  		      			}catch(Exception ignore) {}
  		      		}
	  		      	try {
	  					EntityResult tresult = IndexManager.getInstance().tickets(PaasContext.getProperty("indexer.master", "eBay"), assetid, false);
	  					if (tresult != null && tresult.getTotalNum() > 0) {
	  		                for (Entity ticket : tresult.getResult()) {
	  		                	ticketid = ticket.get(StateConstants.SNOW_WFINC_NUMBER);
			                	if(StringUtils.isBlank(ticketid)) {
			                		ticketid = ticket.get(StateConstants.TICKET_ID);
			                	}
	  		                }
	  					}
	  		      	}catch(Exception ignore) {}
		      	}
				
				
				
				//LOG.INFO(this, "alert metrics refresh start on count>>>"+count+" on asset>>>"+assetid);
				boolean alert_disk = false;
				boolean alert_cpu = false;
				boolean alert_mem = false;
				boolean alert_mb = false;
				boolean alert_raid = false;
				boolean alert_psu = false;
				boolean alert_sku = false;
				boolean alert_lom = false;
				boolean alert_battery = false;
				boolean alert_nic = false;
				boolean alert_gpu = false;
				
				String message_disk = "";
				String message_cpu = "";
				String message_mem = "";
				String message_mb = "";
				String message_raid = "";
				String message_psu = "";
				String message_sku = "";
				String message_lom = "";
				String message_battery = "";
				String message_nic = "";
				String message_gpu = "";
				
				int lomError = lomStatusMap.get(assetid);
				if(lomError>0) {
					alert_lom = true;
					message_lom = "lom check failed";
				}
				String hisMap = "";
				try{
            		try{
            			
//	            		if(lomErrorType>0){
////	            			ctx.changeJobData(JobStatusEnum.EXECUTING, 
////	                                "refreshing latest sel log.");
//		            		SELCollector selCollector = new SELCollector();
//		            		selCollector.collector(assetid, null);
//	            		}
            			long DAY_IN_MS = 1000 * 60 * 60 * 24;
            			Date d = new Date(System.currentTimeMillis() - (2 * DAY_IN_MS));
            			Date timebarBegin = AssetHWFaultsDAO.instance().getAssetSelTimeBarDate(assetid);
            			if(timebarBegin==null || timebarBegin.before(d)) {
		    				MongoStorageManager mongoStorageManager = new MongoStorageManager();
		    				Entity assetSelEntity = mongoStorageManager.getFromCache(assetid, null);
		    				List<Entity> selEntities = new ArrayList<>(0);
		    				if(null != assetSelEntity){
		    					selEntities = Arrays.asList(assetSelEntity);
		    				}
							if(selEntities!=null && selEntities.size()>0){
								SelMetric e = (SelMetric)selEntities.get(0);
								String items = e.getSelItems();
								if(StringUtils.isNotBlank(items)){
									JsonParser jParser = new JsonParser();
									JsonArray selList = jParser.parse(items).getAsJsonArray();
									if(selList!=null && selList.size()>0){
										//Date lastRepairTime = AssetLifeManager.getInstance().getLatestRepairedDate(assetid);
										Calendar cal = Calendar.getInstance();
										cal.add(Calendar.MONTH, -3);
										
//										if(lastRepairTime==null || lastRepairTime.before(cal.getTime())){
//											lastRepairTime = cal.getTime();
//										}
										Date lastRepairTime = cal.getTime();
										
										//Date timebarBegin = AssetHWFaultsDAO.instance().getAssetSelTimeBarDate(assetid);
										JsonArray temp = new JsonArray();
										for(int i=0;i<selList.size();i++){
											JsonObject sel = selList.get(i).getAsJsonObject();
											SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
										    Date date = null;
										    try{
										    	date = simpleDateFormat.parse(sel.get("date").getAsString());
										    }catch(Exception e1){
										    	date = null;
										    }	
										    
										    if(date != null){
										    	if(timebarBegin==null) {
										    		temp.add(sel);
										    	}else if(date.after(timebarBegin)){
										    		temp.add(sel);
										    	}
										    }
										}
										
										
										
										JsonObject[] objects = new JsonObject[temp.size()];
										for (int i = 0; i < objects.length; i++) {
										    objects[i] = temp.get(i).getAsJsonObject();		    
										}
										
										Arrays.sort(
										    objects,
										    new Comparator<JsonObject>() {
										        @Override
										        public int compare(JsonObject o1, JsonObject o2) {
										        	SimpleDateFormat simpleDateFormat = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");
										        	String timestamp1 = o1.get("date").getAsString();
										        	String timestamp2 = o2.get("date").getAsString();
										        	try{
										        		Date time1 = simpleDateFormat.parse(timestamp1);
										        		Date time2 = simpleDateFormat.parse(timestamp2);
										        		return time1.compareTo(time2);
										        	}catch(Exception ignore){}
										            return timestamp1.compareTo(timestamp2);
										        }
										    });
										
										selList = new JsonArray();
										for (JsonObject o : objects) {
											selList.add(o);
										}
	
										AssetHWFaultsDAO.instance().updateAssetSelFaults(assetid, selList, lastRepairTime, true, "AlertMetricsRefreshSharkJob", false); 
										//String timebarEnd = AssetHWFaultsDAO.instance().getAssetSelTimeBar(assetid);
										//LOG.INFO(this, assetid +">>>Sel log time bar begin with"+ timebarBegin+". And end with "+timebarEnd+".");  
										final long end = (new Date()).getTime() / 1000;
										LOG.INFO(this, assetid +">>>Sel log refreshed for "+assetid +" in "+(end-start)/1000 + " secs"); 
									}					 
								}
							}
            			}
            		}catch(Exception e){
            			LOG.ERROR(this, assetid +" refresh sel log failed. "+e.getMessage());
            		}
            		
					
					Map<FaultComponent, ArrayList<JsonObject>> hwFaultMap = AssetHWFaultsDAO.getActiveFaultsByType(assetid, null);
					
					if(hwFaultMap!=null){
						for(FaultComponent type : hwFaultMap.keySet()){
							String msg = ""; 
							ArrayList<JsonObject> fList = hwFaultMap.get(type);
							if(fList!=null){
								for(JsonObject f: fList){
									String time = f.get("opentime").getAsString();
									String opener = f.get("opener").getAsString();
									String message = f.get("message").getAsString();
									if(type.equals(FaultComponent.DISK) && "sel_shark".equalsIgnoreCase(opener) && message!=null && message.contains("Drive Fault")){
										continue;
									}
									if(type.equals(FaultComponent.MAINBOARD) && "sel_shark".equalsIgnoreCase(opener) && StringUtils.containsIgnoreCase(message, "Battery") && StringUtils.containsIgnoreCase(message, "Low")){
										continue;
									}
									msg+=(message+"; ");									
								}
							}
							if(StringUtils.isNotBlank(msg)){
								switch(type){
									case SKU:
										alert_sku = true;
										hisMap += "s";
										message_sku = msg;
										break;
									case MEMORY:
										alert_mem = true;
										hisMap += "m";
										message_mem = msg;
										break;
									case DISK:
										alert_disk = true;
										hisMap += "d";
										message_disk = msg;
										break;
									case CPU:
										alert_cpu = true;
										hisMap += "c";
										message_cpu = msg;
										break;
									case GPU:
										alert_gpu = true;
										hisMap += "g";
										message_gpu = msg;
										break;
									case NIC:
										alert_nic = true;
										hisMap += "n";
										message_nic = msg;
										break;										
									case RAID:
										alert_raid = true;
										hisMap += "r";
										message_raid = msg;
										break;
									case MAINBOARD:
										alert_mb = true;
										hisMap += "b";
										message_mb = msg;
										break;
								}
							}
						}
					}
    			}catch(Exception e){
    				LOG.ERROR(this, assetid +" get db active faults failed. "+e.getMessage());
    			}
            	try {
            		//SensorCollector sensorCollector = new SensorCollector();
        			//BMCFade bfFade = sensorCollector.internalLoadComponentMetrics(assetid, SENSOR.BATTERY);
            		
            		SelManager selManager  = new SelManager();
//        			List<SelFilter> selItemFilters = new ArrayList<>();
//        			SelFilter containFilter = new ContainFilter("all",searchKeys);
//        			selItemFilters.add(containFilter);
//        			if(StringUtils.isNotBlank(startTime)) {
//        				if(StringUtils.isBlank(endTime)) {
//        					endTime = DateUtil.formatSel(null);
//        				}
//        				SelFilter selFilter = new RangeFilter("date",startTime+","+endTime,"date");
//        				selItemFilters.add(selFilter);
//        			}
        			List<String> typeList = new ArrayList<String>();
        			typeList.add(SENSOR.BATTERY.getName());
        			
        			
        			List<String> assetList = new ArrayList<String>();
        			assetList.add("'"+assetid+"'");
        			
        			
        			List<Entity> selEntities = selManager.searchSDR(".*", typeList, assetList);
        			LOG.INFO(this, "filter size " + selEntities.size());
            		
            		
        			JsonParser parser = new JsonParser();
    				for(Entity itElement : selEntities){
    					JsonObject itJsonObject =  parser.parse(itElement.get("selitems")).getAsJsonObject();
    					String status = itJsonObject.get("status").getAsString();
    					String name = itJsonObject.get("name").getAsString();
    					String checkTime = itJsonObject.get("checkTime").getAsString();
    					String msg = name+"="+status+"@"+checkTime;
    					if(StringUtils.isNotBlank(status) && !StringUtils.equalsIgnoreCase(status, "ns") && !StringUtils.equalsIgnoreCase(status, "ok")) {
    						alert_battery = true;
							message_battery = msg;
							break;
    					}
    				}
            	}catch(Exception e){
    				LOG.ERROR(this, assetid +" get battery sensor failed. "+e.getMessage());
    			}
            	
            	AssetAlertMetrics alertMetrics = new AssetAlertMetrics(assetid, rackid, computetype, healthstatus, adminstatus, fqdn, ticketid);
            	alertMetrics.setAlert_battery(alert_battery);
            	alertMetrics.setAlert_cpu(alert_cpu);
            	alertMetrics.setAlert_disk(alert_disk);
            	alertMetrics.setAlert_gpu(alert_gpu);
            	alertMetrics.setAlert_lom(alert_lom);
            	alertMetrics.setAlert_mb(alert_mb);
            	alertMetrics.setAlert_mem(alert_mem);
            	alertMetrics.setAlert_nic(alert_nic);
            	alertMetrics.setAlert_psu(alert_psu);
            	alertMetrics.setAlert_raid(alert_raid);
            	alertMetrics.setAlert_sku(alert_sku);
            	alertMetrics.setHistory(StringUtils.isBlank(hisMap)?"":(hisMap+"@"+new SimpleDateFormat("MM/dd/yyyy").format(new Date())+";"));
            	
            	if(message_battery!=null && message_battery.length()>400) {
            		message_battery = message_battery.substring(0, 400);
            	}
            	if(message_cpu!=null && message_cpu.length()>400) {
            		message_cpu = message_cpu.substring(0, 400);
            	}
            	if(message_disk!=null && message_disk.length()>400) {
            		message_disk = message_disk.substring(0, 400);
            	}
            	if(message_gpu!=null && message_gpu.length()>400) {
            		message_gpu = message_gpu.substring(0, 400);
            	}
            	if(message_lom!=null && message_lom.length()>400) {
            		message_lom = message_lom.substring(0, 400);
            	}
            	if(message_mb!=null && message_mb.length()>400) {
            		message_mb = message_mb.substring(0, 400);
            	}
            	if(message_mem!=null && message_mem.length()>400) {
            		message_mem = message_mem.substring(0, 400);
            	}
            	if(message_nic!=null && message_nic.length()>400) {
            		message_nic = message_nic.substring(0, 400);
            	}
            	if(message_psu!=null && message_psu.length()>400) {
            		message_psu = message_psu.substring(0, 400);
            	}
            	if(message_raid!=null && message_raid.length()>400) {
            		message_raid = message_raid.substring(0, 400);
            	}
            	if(message_sku!=null && message_sku.length()>400) {
            		message_sku = message_sku.substring(0, 400);
            	}
            	alertMetrics.setMessage_battery(message_battery);
            	alertMetrics.setMessage_cpu(message_cpu);
            	alertMetrics.setMessage_disk(message_disk);
            	alertMetrics.setMessage_gpu(message_gpu);
            	alertMetrics.setMessage_lom(message_lom);
            	alertMetrics.setMessage_mb(message_mb);
            	alertMetrics.setMessage_mem(message_mem);
            	alertMetrics.setMessage_nic(message_nic);
            	alertMetrics.setMessage_psu(message_psu);
            	alertMetrics.setMessage_raid(message_raid);
            	alertMetrics.setMessage_sku(message_sku);
            	
            
				String sql = alertMetrics.InsertOrUpdate();
				sqlList.add(sql);
				//DBAccess.update(sql);
				//batchStmt.addBatch(sql);

			} catch (Exception e) {
				LOG.ERROR(this, "alert.metrics.refresh error>>>"+e.getMessage());
			}
			
			LOG.INFO(this, "amr end on count>>>"+count+" on asset>>>"+assetid);
		}

	}
    
   
    
}
