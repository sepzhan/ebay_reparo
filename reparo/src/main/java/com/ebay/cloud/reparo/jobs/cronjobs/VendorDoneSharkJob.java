package com.ebay.cloud.reparo.jobs.cronjobs;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.ARecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.fqdn.FQDNManager;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.IPMIOperationAudit;
import com.ebay.cloud.reparo.ipmi.IPMIStatus;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.BreakfixTicketHistoryLog;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.lifemanagement.RemediationAuditAccess;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateValidate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.ElasticSearchClient;
import com.ebay.cloud.reparo.util.JacksonUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;


/**
 * VendorDoneSharkJob: automate kicking off a HealthyAssetJob on servers automatically after the vendor has performed their repairs
 *
 */
public class VendorDoneSharkJob extends CronJob implements SchedulerJob {
    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "VendorDoneSharkJob";

    //Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    @Override
	public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            PaasContext.getProperty("job.VendorDoneShark.describe"));
    }

    
    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_VENDORDONESHARK)) {
            LOG.WARN(this,
                "Vendor Done Shark NOT PERFORMING tasks, Reparo is not healthy or a site outage is in effect."
            );
            return;
        }

        
        final JSONObject jsonResult = cronContext.getJsonResult();
        final long start = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, start);
        
        LOG.INFO(this, "VendorDoneSharkJob Start.");
        
        /*
        try {
	        JobStatusEnum[] CLEANUP_STATUS = { JobStatusEnum.CANCELLED,
	                JobStatusEnum.COMPLETED, JobStatusEnum.ERROR };
	        int LIMIT = 1000;		        
	        for (JobStatusEnum status : CLEANUP_STATUS) {
	            try {
	                int skip = 0;
	                boolean done = false;
	                do {
	                    final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
	                    filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
	                    filter.skip = skip;
	                    filter.limit = LIMIT;
	                    filter.jobStatus = status;	                    
	                    //filter.postLimit = true;
		 	  			LOG.INFO(this, "start to copy jobs");
	                    List<JobStatusDetails> jobDetails = s_scheduler.copyJobs(filter);
	                    if (jobDetails == null || jobDetails.size() < LIMIT) {
	                        done = true;
	                    }
	                    
	                    LOG.INFO(this, "total job copied>>>"+(skip+jobDetails.size()));                    
	
	                    if (jobDetails != null) {
	                        skip += LIMIT;                        
	                    }
	                } while (!done);
	            } catch (final Exception e) {
	                LOG.ERROR(this, e, "Job copy unexpected exception occurred>>>"+e.getMessage());
	            }
	        }
	        
	        LOG.INFO(this, "job copy Done.");
	        
        }catch(Exception e) {
        	LOG.ERROR(this, e, "Job copy unexpected exception occurred>>>"+e.getMessage());
        }*/
        
        
		/////////////
		        
	    try {
	    	
	    	
	    	/////
	    	/*
	    	
	    	String jodId = "2026-02-10|RegisterAssetJob.4acbd5a419c0a9fad41773aefffffff5|reparo";
	    	LOG.INFO(this, ">>> Start to cancelled job>>>"+jodId);
			try {
				BaseJobDo result = MongoBaseJobDAO.getInstance().findJobAndModify(jodId, "jobStatus", JobStatusEnum.CANCELLED.name());
				if(result!=null && StringUtils.equalsIgnoreCase(result.getJobStatus(), JobStatusEnum.CANCELLED.name())) {
					LOG.INFO(this, "base job status modification succeed>>>"+jodId+">>>"+JobStatusEnum.CANCELLED.name());
				}else {
					LOG.INFO(this, "base job status modification failed>>>"+jodId+">>>"+JobStatusEnum.CANCELLED.name());
				}
			}catch(Exception e) {
				LOG.ERROR(this, "base job status modification failed>>>"+jodId+">>>"+e.getMessage());
			}
			try {
				JobId jId = JobId.createFromString(jodId);
				ReparoJobDo result = MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jId, JobStatusEnum.CANCELLED);
				if(result!=null && StringUtils.equalsIgnoreCase(result.getJobStatus(), JobStatusEnum.CANCELLED.name())) {
					LOG.INFO(this, "Reparo job status modification succeed>>>"+jodId+">>>"+JobStatusEnum.CANCELLED.name());
				}else {
					LOG.INFO(this, "Reparo job status modification failed>>>"+jodId+">>>"+JobStatusEnum.CANCELLED.name());
				}
			}catch(Exception e) {
				LOG.ERROR(this, "Reparo job status modification failed>>>"+jodId+">>>"+e.getMessage());
			}
			*/
			
			
	    	LOG.INFO(this, ">>> Start fetch cancelled job list");
	    	Iterator<ReparoJobDo> it = MongoReparoJobDAO.getInstance().fetchCancelledJobs().iterator();			
			while (it.hasNext()) {
				ReparoJobDo reparoJobDo = it.next();
				try {
					LOG.INFO(this, "cancelled job found>>>"+reparoJobDo.getJobId());
					BaseJobDo baseJobDo = MongoBaseJobDAO.getInstance().findJob(reparoJobDo.getJobId());
					String jobStatus = baseJobDo.getJobStatus();					
					if (!(StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.COMPLETED.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.ERROR.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCELLED.name()))) {
						LOG.INFO(this, "base job status mismatch found>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
						BaseJobDo result = MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
								JobStatusEnum.CANCELLED.name());
						if(result!=null && StringUtils.equalsIgnoreCase(result.getJobStatus(), JobStatusEnum.CANCELLED.name())) {
							LOG.INFO(this, "base job status modification succeed>>>"+reparoJobDo.getJobId()+">>>"+JobStatusEnum.CANCELLED.name());
						}else {
							LOG.INFO(this, "base job status modification failed>>>"+reparoJobDo.getJobId()+">>>"+JobStatusEnum.CANCELLED.name());
						}
					}
				}catch(Exception e) {
					LOG.ERROR(this, "base job status modification failed>>>"+reparoJobDo.getJobId()+">>>"+e.getMessage());
				}
			}
	    }catch(Exception ignore) {}
	    LOG.INFO(this, "fetch cancelled job list Done.");
		    
        
        ////////////////////////////////////////////////////////////////
        try {
        	LOG.INFO(this, ">>> Start fetch bmc remedition dependency list");
        	try {
        		String sql = "select * from reparo_bmc_remediation where enabled=1 and archived=0";
    			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
    			for (PSUBlackList tr : list) {
    				try {
    					if(tr.getEnabled()==1 && tr.getArchived()==0) {
	    					String pending_status = tr.getType().trim().toUpperCase();
				            int days = -2;
				    		if(pending_status!=null && (pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES"))){ 
				    			try {
				    				days = TraceAndSnowService.getService().openDays(pending_status);
				    			}catch(Exception ignore) {}
				    		}else if(pending_status!=null && (pending_status.startsWith("NSE-")||pending_status.startsWith("TESS-")||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("HWSUPP-")||pending_status.startsWith("NESGCS-")||pending_status.startsWith("CCC-")||pending_status.startsWith("INFRAOPS-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-"))){
				    			try {
				    				days = JiraClient.getJiraClient().openDays(pending_status);	
				    				LOG.INFO(this, "get jira ticket status successfully for "+pending_status+">>>"+days);
				    			}catch(Exception e) {
				    				LOG.ERROR(this, "get jira ticket status failed for "+pending_status+">>>"+e.getMessage());
				    			}
				         	}else if(pending_status!=null && SnowClient.isSnowSCTicket(pending_status)){
				         		try {
					         		SnowClient sClient = SnowClient.getService();
					    			days = sClient.openDays(pending_status);				    			
				         		}catch(Exception ignore) {}
				         	}else if(pending_status.equalsIgnoreCase("EndDate")){
				         		try {
				         			Date endDate = new SimpleDateFormat("MM/dd/yyyy").parse(tr.getEnd_date());
				         			if(endDate.before(new Date())) {
				         				int c = DBAccess.updateNewDB("update reparo_bmc_remediation set archived=1 where id=? ", tr.getId());
						    			LOG.INFO(this, "bmc remedition dependency archived per endDate>>>"+tr.getId()+">>>"+tr.getEnd_date()+">>>"+c);
				         			}
				         		}catch(Exception ignore) {}
				         		
				         	}else if(StringUtils.equalsIgnoreCase(pending_status, "NoMAFsupport")||StringUtils.equalsIgnoreCase(pending_status, "PendingAppOwner") || StringUtils.equalsIgnoreCase(pending_status, "MAFisBlocked") ||StringUtils.equalsIgnoreCase(pending_status, "MAF")){
				         		//todo
				         		String targets = tr.getTargets();
				         		final List<String> targetAssetList = new ArrayList<String>();
				    			try {
				    				if (StringUtils.isNotBlank(targets)) {
				    					for (String targetId : targets.split("[\\s,]+")) {
			    							if (Validator.isRack(targetId) || Validator.isLocation(targetId)) {
			    								if (Validator.isLocation(targetId)) {
			    									targetId = Validator.getRack(targetId);
			    								}
			    								List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
			    								if (list2 != null) {
			    									for (Entity at : list2) {
			    										if(!targetAssetList.contains(at.get("resourceId"))) {
			    											targetAssetList.add(at.get("resourceId"));
			    										}
			    									}
			    								}
			    							} else if (Validator.isAsset(targetId)) {
			    								if(!targetAssetList.contains(targetId)) {
			    									targetAssetList.add(targetId);
			    								}
			    							}
				    					}
				    				}
				    				
				    				boolean needArc = true;
				    				String ticketId = null;
				    				List<String> lomStatusList = IPMIStatusAccess.getLatestUnpingableLomStatus(targetAssetList);
				    				if(lomStatusList!=null && lomStatusList.size()>0) {				    								    				
					    				for (String assetid: targetAssetList) {					    				    
					    				    if (lomStatusList.contains(assetid)) {
					    				    	boolean hasTicket = false;
					    				    	try {
						    	                    List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
						    	                    if(null != tickets && !tickets.isEmpty()){
						    	                    	for(Entity ticket : tickets){
						    	                    		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
						    	                    			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
						    	                    			if(!resolved){
						    	                    				hasTicket = true;
						    	                    				ticketId = ticket.get(StateConstants.ID);
						    	                    			}
						    	                    		}
						    	                    	}
						    	                    }
					    				    	}catch(Exception ignore) {}
					    	                    if(!hasTicket) {
					    	                    	needArc = false;
						    				        break;
					    	                    }
					    				        
					    				    }
					    				}
					    			}
					    			if(needArc) {
					    				int c = DBAccess.updateNewDB("update reparo_bmc_remediation set archived=1 where id=? ", tr.getId());
						    			LOG.INFO(this, "bmc remedition dependency archived>>>"+tr.getId()+">>>"+c+">>>no unpingable>>>or has open ticket:"+ticketId);
					    			}
				    				
				    			}catch(Exception ignore) {}
				         	}
				    		if(days==-1) {
				    			int c = DBAccess.updateNewDB("update reparo_bmc_remediation set archived=1 where id=? ", tr.getId());
				    			LOG.INFO(this, "bmc remedition dependency archived>>>"+tr.getId()+">>>"+c+">>>open ticket closed "+pending_status);
				    		}
    					}
    				} catch (Exception ignore) {
    				}
    			}
    			
    		} catch (Exception e) {
    			LOG.ERROR(IPMIStatusAccess.class, "bmc remedition dependency error>>"+e.getMessage());
    		}
        	
        }catch(Exception ignore) {}
        LOG.INFO(this, "bmc remedition dependency list Done.");
        
        
        
        try {
        	LOG.INFO(this, ">>> Start fetch cmos remedition dependency list");
        	try {
        		String sql = "select * from reparo_cmos_remediation";
    			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
    			for (PSUBlackList tr : list) {
    				try {
    					if(tr.getEnabled()==1 && tr.getArchived()==0) {
	    					String pending_status = tr.getType().trim().toUpperCase();
				            int days = -2;
				    		if(pending_status!=null && (pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES"))){ 
				    			try {
				    				days = TraceAndSnowService.getService().openDays(pending_status);
				    			}catch(Exception ignore) {}
				    		}else if(pending_status!=null && (pending_status.startsWith("NSE-")||pending_status.startsWith("TESS-")||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("HWSUPP-")||pending_status.startsWith("NESGCS-")||pending_status.startsWith("CCC-")||pending_status.startsWith("INFRAOPS-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-"))){
				    			try {
				    				days = JiraClient.getJiraClient().openDays(pending_status);		
				    			}catch(Exception ignore) {}
				         	}else if(pending_status!=null && SnowClient.isSnowSCTicket(pending_status)){
				         		try {
					         		SnowClient sClient = SnowClient.getService();
					    			days = sClient.openDays(pending_status);				    			
				         		}catch(Exception ignore) {}
				         	}else if(pending_status.equalsIgnoreCase("EndDate")){
				         		try {
				         			Date endDate = new SimpleDateFormat("MM/dd/yyyy").parse(tr.getEnd_date());
				         			if(endDate.before(new Date())) {
				         				int c = DBAccess.updateNewDB("update reparo_cmos_remediation set archived=1 where id=? ", tr.getId());
						    			LOG.INFO(this, "cmos remedition dependency archived per endDate>>>"+tr.getId()+">>>"+tr.getEnd_date()+">>>"+c);
				         			}
				         		}catch(Exception ignore) {}
				         		
				         	}else if(StringUtils.equalsIgnoreCase(pending_status, "NoMAFsupport")||StringUtils.equalsIgnoreCase(pending_status, "PendingAppOwner") || StringUtils.equalsIgnoreCase(pending_status, "MAFisBlocked") ||StringUtils.equalsIgnoreCase(pending_status, "MAF")){
				         		String targets = tr.getTargets();
				         		final List<String> targetAssetList = new ArrayList<String>();
				    			try {
				    				if (StringUtils.isNotBlank(targets)) {
				    					for (String targetId : targets.split("[\\s,]+")) {
			    							if (Validator.isRack(targetId) || Validator.isLocation(targetId)) {
			    								if (Validator.isLocation(targetId)) {
			    									targetId = Validator.getRack(targetId);
			    								}
			    								List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
			    								if (list2 != null) {
			    									for (Entity at : list2) {
			    										if(!targetAssetList.contains(at.get("resourceId"))) {
			    											targetAssetList.add(at.get("resourceId"));
			    										}
			    									}
			    								}
			    							} else if (Validator.isAsset(targetId)) {
			    								if(!targetAssetList.contains(targetId)) {
			    									targetAssetList.add(targetId);
			    								}
			    							}
				    					}
				    				}
				    				
				    				boolean needArc = true;
				    				
				    				for(String assetid: targetAssetList) {
				    					String sql2 = "SELECT assetid as targets FROM reparo_heatmap_sensor_records where assetid='"+assetid+"' and hasAlert=0 and record_time> NOW() - INTERVAL 1 DAY";
						    			List<PSUBlackList> list2 = DBAccess.queryNewDB(PSUBlackList.class, sql2);
						    			if(list2.size()==0) {
						    				needArc = false;
						    				break;
						    			}
				    				}
				    				
				    				if(needArc) {
					    				List<String> typeNameList = Arrays.asList("sensor");
						            	List<String> subTypesNameList = Arrays.asList("Battery");
						            	StorageManager faultyStorageManager = StorageFactory.createStorageManager();
						    			Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(targetAssetList, typeNameList, subTypesNameList, null,null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
						    			List<Entity> tickets = null;	    			
						    			if (null != eMap && !eMap.isEmpty()){
						    				for (String assetid: targetAssetList) {					    				    
						    				    if (eMap.containsKey(assetid)) {
						    				    	boolean hasTicket = false;
						    				    	try {
							    	                    tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetid);
							    	                    if(null != tickets && !tickets.isEmpty()){
							    	                    	for(Entity ticket : tickets){
							    	                    		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE))){
							    	                    			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
							    	                    			if(!resolved){
							    	                    				hasTicket = true;
							    	                    			}
							    	                    		}
							    	                    	}
							    	                    }
						    				    	}catch(Exception ignore) {}
						    	                    if(!hasTicket) {
						    	                    	needArc = false;					    	                    	
						    	                    	int c = DBAccess.updateNewDB("update reparo_cmos_remediation set success_count=0 where id=? ", tr.getId());
										    			LOG.INFO(this, "CMOS remedition dependency success_count reset>>>"+tr.getId()+">>>"+c);									    			
							    				        break;
						    	                    }						    				        
						    				    }
						    				}
						    			}
						    			
						    			if(needArc) {
			    	                    	LOG.INFO(this, "CMOS remedition dependency need archieve detected>>>"+tr.getId()+">>>fsize="+(eMap==null?0:eMap.size())+">>>ticketsize="+(tickets==null?0:tickets.size()));
			    	                    }
				    				}
					    			if(needArc) {
					    				if(tr.getSuccess_count()==13) {
						    				int c = DBAccess.updateNewDB("update reparo_cmos_remediation set archived=1 where id=? ", tr.getId());
							    			LOG.INFO(this, "CMOS remedition dependency archived>>>"+tr.getId()+">>>"+c);
					    				}else {
					    					int c = DBAccess.updateNewDB("update reparo_cmos_remediation set success_count=success_count+1 where id=? ", tr.getId());
							    			LOG.INFO(this, "CMOS remedition dependency success_count increased>>>"+tr.getId()+">>>"+c);
					    				}
					    			}
				    				
				    			}catch(Exception ignore) {}
				         	}
				    		if(days==-1) {
				    			int c = DBAccess.updateNewDB("update reparo_cmos_remediation set archived=1 where id=? ", tr.getId());
				    			LOG.INFO(this, "CMOS remedition dependency archived>>>"+tr.getId()+">>>"+c);
				    		}
    					}
    				} catch (Exception ignore) {
    				}
    			}
    			
    		} catch (Exception e) {
    			LOG.ERROR(IPMIStatusAccess.class, "cmos remedition dependency error>>"+e.getMessage());
    		}
        	
        }catch(Exception ignore) {}
        LOG.INFO(this, "cmos remedition dependency list Done.");
        
        
        
		///////////		
        
        
        ///////////		
		try {
			LOG.INFO(this, ">>> Start fetch snow wc states");
			EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
					"asset*", 999999, true);
			if (result != null && result.getTotalNum() > 0) {
				ExecutorService executorService = PaasContext.newFixedThreadPool(10, 3000);
				Map<String, Boolean> allocatedMap = new HashMap<String, Boolean>();	
				Collections.synchronizedMap(allocatedMap);
				List<String> assetIDs = new ArrayList<String>();
				for (Entity en : result.getResult()) {
					final String assetid = en.get("assetid");
					if (StringUtils.isNotBlank(assetid)
							&& StringUtils.equalsIgnoreCase(en.get("computetype"), "Warm Cache")) {
						if (StringUtils.equalsIgnoreCase(en.get("healthstatus"), "seedetail")) {
							continue;
						}
						if (StringUtils.equalsIgnoreCase(en.get("capacitysubstate"), "techrefresh")) {
							continue;
						}
						assetIDs.add(assetid);
						if(assetIDs.size()>=100) {
							List<String> newList = new ArrayList<>(assetIDs);
							assetIDs.clear();
							executorService.submit(new Callable<Void>() {
								@Override
								public Void call() throws Exception {								
									try {
										List<Entity> entities = SnowClient.getService().queryWCStateByIds(newList);
										if(entities!=null && entities.size()>0) {
											for(Entity e: entities) {
												String state = e.get("x_ebay_dc_asset_u_capacity_state");
												String assetid = e.get("assetId");
												if(StringUtils.equalsIgnoreCase(state, "Allocated")) {
													allocatedMap.put(assetid, Boolean.TRUE);
												}
											}
										}
									} catch (Exception e) {
										LOG.ERROR(HeatMapUtil.class, e, "error load snow state for " + assetid);
									}
									return null;
								}
							});
							
						}
					}
				}
				executorService.shutdown();
	            try {
	            	executorService.awaitTermination(90, TimeUnit.MINUTES);
	            } catch (Exception ex) {
	            	LOG.ERROR(VendorDoneSharkJob.class, "fetch snow wc states executor timed out");
	            }
	            if(allocatedMap.size()>0) {
	            	LOG.INFO(VendorDoneSharkJob.class, "snow wc states cache set>>>"+allocatedMap.size());
	            	CacheManager.getInstance().set("snow.allocatedmap", allocatedMap, 3600*24);
	            }
			}
		} catch (Exception ignore) {
		}
        
        
        
        
        ///////////
        try {
        	LOG.INFO(this, ">>> Start base job status sync");
        	JobStatusEnum[] CLEANUP_STATUS = { JobStatusEnum.SUBMITTED,
        	        JobStatusEnum.EXECUTING, JobStatusEnum.PAUSED };
        	int LIMIT = 10000;
        	Calendar calendar = Calendar.getInstance();
		    calendar.setTime(new Date());
		    calendar.add(Calendar.DATE, -1);
		    Date threshold = calendar.getTime();
		    
        	for (JobStatusEnum status : CLEANUP_STATUS) {
                try {
                    int skip = 0;
                    boolean done = false;
                    do {
                        final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
                        filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
                        filter.skip = skip;
                        filter.limit = LIMIT;
                        filter.jobStatus = status;
                        //filter.postLimit = true;
                        List<JobStatusDetails> jobDetails = s_scheduler.listJobs(filter);
                        if (jobDetails == null || jobDetails.size() < LIMIT) {
                            done = true;
                        }

                        if (jobDetails != null) {
                            skip += LIMIT;
                            for (JobStatusDetails jobDetail : jobDetails) {
                            	try {
                            		ReparoJobDo reparoJobDo = MongoReparoJobDAO.getInstance().findByJobId(jobDetail.getId().toString());
                					String jobStatus = reparoJobDo.getJobStatus();					
                					if (StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.COMPLETED.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.ERROR.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCELLED.name()) || StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCEL_IN_PROGRESS.name())) {
                						LOG.INFO(this, "base job status mismatch found>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
                						BaseJobDo result = MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
                								jobStatus);
                						if(result!=null && StringUtils.equalsIgnoreCase(result.getJobStatus(), jobStatus)) {
                							LOG.INFO(this, "clean shark base job status modification succeed>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
                						}else {
                							LOG.INFO(this, "clean shark base job status modification failed>>>"+reparoJobDo.getJobId()+">>>"+jobStatus);
                						}
                					}else if(reparoJobDo.getLastUpdated().before(threshold) && StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.EXECUTING.name()) && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"Shark") && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"HWValidation") && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"OnBoardRack") && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"BootstrapJob")) {
            							JobId jId = JobId.createFromString(reparoJobDo.getJobId());
                					    SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd"); 
                					    Date jobDate = null;
                					    try{
                					    	jobDate = formatter.parse(jId.getGroup());
                					    }catch(Exception ignore) {}
                					    if(jobDate!=null && jobDate.before(threshold)) {
                					    	LOG.INFO(this, ">>> find long running job need cancel, date is"+jobDate+" for>>>"+reparoJobDo.getJobId());
	                					    try {
	        									MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jId, JobStatusEnum.CANCELLED);
	        									MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
	        											JobStatusEnum.CANCELLED.name());
	        									LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" flip the running job is updated to cancelled >>> %s", reparoJobDo.getJobId()));
	        								} catch (Exception e) {
	        									LOG.ERROR(this, e, String.format("Failed to set job status[CANCELLED] from id: %s>>>"+e.getMessage(), reparoJobDo.getJobId()));
	        								}
                					    }
                					}
                            	}catch(Exception ignore) {}
                            }
                        }
                    } while (!done);
                } catch (final Exception e) {
                    LOG.ERROR(this, e, "Job Cleanup unexpected exception occurred");
                }
            }
        }catch(Exception ignore) {}
        LOG.INFO(this, "base job status sync Done.");
        /////////////
        
        
        LOG.INFO(this, "deleteOldLomStatus Start.");
        try {        	
        	IPMIStatusAccess.deleteOldLomStatus();
        }catch(Exception ignore) {}
		LOG.INFO(this, "deleteOldLomStatus Done.");
        
        
        
//        try {
//        	LOG.INFO(this, "SkuPerformanceBaselineDAO Start.");
//        	Map<String, Float> existingSkuPerfMap = SkuPerformanceBaselineDAO.instance().findAllLinpackScores();
//        	for(String sku: existingSkuPerfMap.keySet()) {
//        		Float score = existingSkuPerfMap.get(sku);
//                SkuPerformanceBaselineDAO.instance().updateLinpackScoreInNudoc(sku, score);
//        	}
//        }catch(Exception e) {
//        	LOG.INFO(this, "SkuPerformanceBaselineDAO error>>>"+e.getMessage());
//        }
//        LOG.INFO(this, "SkuPerformanceBaselineDAO Done.");
//        
//        
//        try {
//        	LOG.INFO(this, "CalendarDAO Start.");
//        	List<CalendarSchedule> calendarScheduleList = CalendarDAO.instance().getAllSchedulers();
//        	for(CalendarSchedule schedule: calendarScheduleList) {
//        		CalendarDAO.instance().createScheduleInNudoc(schedule);
//        	}
//        }catch(Exception e) {
//        	LOG.INFO(this, "CalendarDAO error>>>"+e.getMessage());
//        }
//        LOG.INFO(this, "CalendarDAO Done.");
        
        try {
            List<IPMIStatus> listDistinct = IPMIStatusAccess.getDistinctLomIp(null, null);
            EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
                        "asset*", 999999, true);
            
            final HashMap<String, Entity> assetMap = new HashMap<String, Entity>(); 	            
    		if(result!=null && result.getTotalNum()>0) {
	            for(Entity en : result.getResult()) {
	            	String assetId = en.get("assetid");
	            	if(StringUtils.isNotBlank(assetId)){
	            		assetMap.put(assetId, en);
	            	}
	            	
	            	
                	try {
                		final String rackId = en.get(StateConstants.RACKID);
                		final String healthStatus = en.get(StateConstants.HEALTHSTATUS);
                		final String capacitysubstate = en.get(StateConstants.CAPACITY_SUBSTATE);
                		if(StringUtils.isNotBlank(rackId) && !(StringUtils.equalsIgnoreCase(healthStatus, StateServerUtil.HEALTHSTATUS.SeeDetail.toString()) || StringUtils.equalsIgnoreCase(capacitysubstate, "techrefresh"))) {
                			Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackId), false);
                			Calendar calendar = Calendar.getInstance();
                		    calendar.setTime(new Date());
                		    calendar.add(Calendar.DATE, 60);
                		    Date threshold = calendar.getTime();
                			if(logicalTR!=null && threshold.after(logicalTR)) {
                				if(StringUtils.equalsIgnoreCase(healthStatus, StateServerUtil.HEALTHSTATUS.Maintenance.toString())){
	                				StateUpdate.setHealthstatus(assetId,StateServerUtil.HEALTHSTATUS.SeeDetail.toString(), ctx.getJobStateData().getOwner(), "Auto flipping to seedetail as breached logical decom date in SNow");
	                				LOG.INFO(this, "auto maintain to seedetail flip>>>"+assetId);
                				}
                			}
                		}else if(StringUtils.isNotBlank(rackId)){
                			Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackId), false);
                			Calendar calendar = Calendar.getInstance();
                		    calendar.setTime(new Date());
                		    calendar.add(Calendar.DATE, 60);
                		    Date threshold = calendar.getTime();
                			if(logicalTR!=null && threshold.before(logicalTR)) {
                				//StateUpdate.setHealthstatus(assetId,StateServerUtil.HEALTHSTATUS.Healthy.toString(), ctx.getJobStateData().getOwner(), "Auto flipping to Normal as Logical Decom Date Extended in SNow");
                				//LOG.INFO(this, "auto seedetail remove flip>>>"+assetId);
                			}
                		}
                	}catch(Exception ignore) {}
	            }
    		}
            		
            		
    		ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);
    		for(final IPMIStatus s:listDistinct) {
            	executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						String lomIp = s.getLom_ip();
						try {
			            	if(StringUtils.isNotBlank(lomIp)) {
			            		EntityResult res = StateServer.getInstance().getAssetByLomIp(lomIp);
			            		if(res!=null && res.getTotalNum()>0) {
			            			String assetId = res.getResult().get(0).getName();
			            			if(StringUtils.isNotBlank(assetId)) {
			            				s.setAsset_id(assetId);
			            				Entity en = assetMap.get(assetId);				            				
			            				if(en!=null) {	            			            		
            			            		s.setRack_id(en.get("rackid"));
            			            		s.setRr(en.get("reservedResource"));
            			            		s.setSku(en.get("sku"));
            			            		s.setAdmin_status(en.get("adminstatus"));
            			            		s.setHealth_status(en.get("healthstatus"));
            			            		s.setTicketed(en.contains("ticket")?1:0);			            			            			            			            		
		            		            }else{				            					
            			            		s.setRack_id("");
            			            		s.setRr("");
            			            		s.setSku("");
            			            		s.setAdmin_status("");
            			            		s.setHealth_status("");
            			            		s.setTicketed(0);	            			            		
			            				}
			            			}else {
			            				s.setAsset_id("");
        			            		s.setRack_id("");
        			            		s.setRr("");
        			            		s.setSku("");
        			            		s.setAdmin_status("");
        			            		s.setHealth_status("");
        			            		s.setTicketed(0);            			            		
			            			}
			            		}else {
			            			s.setAsset_id("");
    			            		s.setRack_id("");
    			            		s.setRr("");
    			            		s.setSku("");
    			            		s.setAdmin_status("");
    			            		s.setHealth_status("");
    			            		s.setTicketed(0);
			            		}
			            		IPMIStatusAccess.updateAttachedInfo(s);
			            	}
						} catch (Exception e) {
							LOG.ERROR(HeatMapUtil.class, e, "error load asset for "+lomIp);
						}	
						return null;
					}
				});
            	
            }
    		
    		executorService.shutdown();
            try {
            	executorService.awaitTermination(120, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.DEBUG(HeatMapUtil.class, "Executor timed out");
            }
    		
            
        }catch(Throwable t) {
        	LOG.ERROR(HeatMapUtil.class, t, "lomupdate error"+t.getMessage());
        	
        }
        try {
        	int days = PaasContext.getIntProperty("ipmi.audit.maxkeep.days", 30);
        	DBAccess.updateNewDB("delete FROM reparo_ipmi_operation_audit where operation_date< NOW() - INTERVAL "+days+" DAY");
        	int threshold = PaasContext.getIntProperty("ipmi.audit.alert.threshold", 60000);
        	
        	String sql = "select distinct(lom_ip) from reparo_ipmi_operation_audit where status<0 and operation_date > curdate() - interval 1 day";    		
    		try {
    			List<IPMIOperationAudit> r = DBAccess.queryNewDB(IPMIOperationAudit.class,sql);
    			if(r!=null && r.size()>threshold) {
    				String toList = PaasContext.getProperty("ctx.mail.maf.notify.to", "svenumbaka@ebay.com,jingzhang1@ebay.com");
    				EmailNotify.notifyWithOriginMessage("lom password rotation failure rate alert","lom password rotation failure rate exceed threshold "+threshold, null, toList);
    			}
    		} catch (Exception e) {
    			LOG.ERROR(IPMIStatusAccess.class, "getIpmiAuditLog error, "+e.getMessage());
    			
    		}
        }catch(Exception ignore) {}
        
        
        try {        	
        	int threshold = PaasContext.getIntProperty("ipmi.rotation.retry.threshold", 10);
        	
        	String sql = "SELECT lom_ip, count(*) as ct FROM reparo_ipmi_operation_audit where account='root' and operation_log like 'latest password%' and status<0 and operation_date> curdate() - interval 7 day and lom_ip not in (select lom_ip from reparo_ipmi_operation_audit where account='root' and status>=0 and operation_date> curdate() - interval 30 day) and lom_ip not in (select lom_ip from reparo_lom_status where status>=0 or rack_id='' or asset_id='' or ticketed=1) group by lom_ip having ct>"+threshold;    		
    		try {
    			List<IPMIOperationAudit> r = DBAccess.queryNewDB(IPMIOperationAudit.class,sql);
    			if(r!=null && r.size()>0) {
    				String lomIps = "";
    				for (IPMIOperationAudit l: r) {
    					lomIps += (l.getLom_ip()+",");
    				}
    				if(StringUtils.endsWith(lomIps, ",")) {
    					lomIps = lomIps.substring(0, lomIps.length()-1);
    				}
    				String toList = PaasContext.getProperty("ctx.mail.maf.notify.to", "svenumbaka@ebay.com,jingzhang1@ebay.com");
    				EmailNotify.notifyWithOriginMessage("lom root password rotation failure alert","lom root password rotation failure retry exceed threshold "+threshold+">>>"+lomIps, null, toList);
    			}
    		} catch (Exception e) {
    			LOG.ERROR(IPMIStatusAccess.class, "getIpmiAuditLog error, "+e.getMessage());
    			
    		}
        }catch(Exception ignore) {}

        final long lomupdateend = (new Date()).getTime() / 1000;
        
        LOG.INFO(this, "lomupdateend take "+(lomupdateend-start)/60+" minutes");
        
//
//        LifeCycleManager lcmManager = LifeCycleManager.getInstance();
//        List<Entity> ticketList = lcmManager.getRecentVendorDoneTickets();
//        int ticketCount = ticketList.size();
//        int validCount = 0;
//		for(Entity ticket: ticketList){
//			String id = ticket.getName();
//			try{
//				if(StringUtils.isBlank(id))				
//					continue;
//				EntityResult assetResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ id.toLowerCase(), 1, false);
//	
//				Entity asset = assetResult.getFirst();
//				String computeType = asset.get(StateConstants.COMPUTETYPE);
//				//we only apply auto vendor done on hadoop/cassini for now
//				if((!DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI,id)) && (!DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,id))){					
//					continue;
//				}
//				
//				
//				String rackid = asset.get(StateConstants.RACKID);
//				
//				
//				EntityResponse r = new EntityResponse("healthyasset", id, null, null, null);
//	            r.setLabel(id);
//	            r.setParent(rackid);
//	            r.setUser("_VendorDoneShark");
//                Validate.notEmpty(rackid, "rackid may not be empty");	                
//                Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//                Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
//                
//                
//                LCMState state = LifeCycleManager.getInstance().getLCMState(id, false);
//                if(LCMState.Good == state) {
//                	LOG.INFO(this, id+" is already in good lcm status, skipped.");
//                    continue;
//                }
//                EntityResult result = StateServer.getInstance().asset(rackid, id, 
//                        StateServer.SOURCE.DEFAULT);
//                r.setResult(result);
//                Validate.isTrue((result.getTotalNum() == 1),
//                    String.format("Asset '%s' doesn't exist in CMS", id));
//                asset = result.getSingle();
//            	EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
//                Validate.isTrue((rackResult.getTotalNum() == 1),
//                        String.format("Rack '%s' doesn't exist in CMS", id));
//                
//                Entity rack = rackResult.getSingle();
//                Validate.isTrue(Validator.isStratusRack(rack.get(StateConstants.OWNER)), "Unable to pxe: Asset does not belong to a Stratus rack");
//                
//                Assets.assetExtensions(r.getSource(), asset);                
//                String assetTag = asset.get("tag");
//                String fqdn = null;
//                String ipaddress = null;
//                String serverType = null;
//                String adminStatus = null;
//                boolean hasCapacity = false;
//                
//                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
//                    StateServer.SOURCE.DEFAULT);
//                
//                Entity nodeServer = noderesult.getFirst();
//                if (nodeServer != null) {
//                    fqdn = nodeServer.get(StateConstants.FQDN);
//                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
//                    serverType = nodeServer.get(StateConstants.TYPE);
//                    adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
//                    Validate.isTrue(!StringUtils.isBlank(fqdn),
//                        String.format("Node Server for asset '%s' doesn't have a FQDN", id));
//                    if ("NORMAL".equalsIgnoreCase(nodeServer.get(StateConstants.ADMINSTATUS))) {
//                    	LOG.INFO(this, fqdn+" is in normal admin status, skipped.");
//                        continue;
//                    }
//                    Assets.fqdnExtensions(r.getSource(), nodeServer);
//                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
//                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
//                                StateServer.SOURCE.DEFAULT).getResult();
//                        if (virtualMachines != null && virtualMachines.size() <= 4) {
//                            hasCapacity = true;
//                        }
//                        if (virtualMachines != null && virtualMachines.size()>0) {
//                        	LOG.INFO(this, fqdn+" has vms unmigrated, skipped.");
//                            continue;
//                        }
//                    }
//                    computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
//                }
//                if (StringUtils.isBlank(computeType)) {
//                    computeType = asset.get(StateConstants.COMPUTETYPE);
//                }
//                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
//                if(!PaasContext.getBooleanProperty("job.vendordonesharkjob.dryrun",false)){
//                	JobsManager.getInstance().healthyasset(r, id, rackid, fqdn, 
//                    asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC),                     
//                    asset.get(StateConstants.MANUFACTURER), 
//                    asset.get(StateConstants.ETHMAC),
//                    asset.get(StateConstants.BMC_IPADDRESS), 
//                    asset.get(StateConstants.CLASS_OF_SERVICE), 
//                    assetTag, ipaddress, 
//                    asset.get(StateConstants.RESERVED_RESOURCE),
//                    asset.get(StateConstants.ACCOUNT_LABEL),
//                    asset.get(StateConstants.ACCOUNT_ODB_ID),
//                    availabilityZone, hasCapacity, serverType, 
//                    asset.get(StateConstants.SKU), adminStatus, computeType,
//                    asset.get(StateConstants.MODEL), LCMState.Repaired);
//                	LOG.INFO(this, "healthyasset job kicked off on asset>>>" + id);
//                }else{
//                	validCount++;                	
//                }
//			}catch(Exception e){
//  			  LOG.ERROR(this, "Trigger healthyasset job failed for :" + id + " "+e.getMessage());
//  		    }
//		}
		
        
        //need set pending status to "For VALIDATION" if pending tickets closed
        try {
	        long lastTicketIndex = IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TICKETS_INDEX).getIndexTime();
            Date now = new Date();
            long different = now.getTime() - lastTicketIndex;
            long timeout = PaasContext.getLongProperty("trace.validate.timeout", 7200);
            if(different > timeout * 1000) {
                LOG.INFO(this, "Last ticket index time is too early. Trace service may have issue. Skip the set pending on step");

            }else {
            	EntityResult tickets = IndexManager.getInstance().tickets(IndexManager.getInstance().getMaster());
		        for(Entity ticket : tickets.getResult()) {  
		        	try {
			            if(ticket != null) {
				        	String ticketId = ticket.get(StateConstants.ID);
				        	String pending_status = ticket.get("pending_on");
				            int days = -2;
				    		if(pending_status!=null && (pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES"))){ 
				    			try {
				    				days = TraceAndSnowService.getService().openDays(pending_status);
				    			}catch(Exception ignore) {}
				    		}else if(pending_status!=null && (pending_status.startsWith("NSE-")||pending_status.startsWith("TESS-")||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("HWSUPP-")||pending_status.startsWith("NESGCS-")||pending_status.startsWith("CCC-")||pending_status.startsWith("INFRAOPS-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-"))){
				    			try {
				    				days = JiraClient.getJiraClient().openDays(pending_status);		
				    			}catch(Exception ignore) {}
				         	}else if(pending_status!=null && SnowClient.isSnowSCTicket(pending_status)){
				         		try {
					         		SnowClient sClient = SnowClient.getService();
					    			days = sClient.openDays(pending_status);
					    			if(days!=-1 && SnowClient.isSnowTicket(pending_status)) {
					    				String scTaskId = TraceAndSnowService.getService().getScTaskTicketNumber(pending_status);
					    				if(StringUtils.isBlank(scTaskId)) {
					    					Integer count = (Integer)CacheManager.getInstance().get("pendingstatus."+pending_status);
					    					if(count!=null) {
					    						if(count>8) {
							    					try{
									    				TraceAndSnowService.getService().updateTicket(ticketId, "CLEAR", "Pending verify "+pending_status+" which has been not exist.");
											        	LOG.INFO(this, "ticket status pending "+pending_status+" not exist more than 24 hours, need clear");
									    			}catch(Exception ignore){}
					    						}else {
					    							CacheManager.getInstance().set("pendingstatus."+pending_status, count+1, 3600*24);
					    						}
					    					}else {
					    						CacheManager.getInstance().set("pendingstatus."+pending_status, 1, 3600*24);
					    					}
					    				}else {
					    					try{
							    				TraceAndSnowService.getService().updateTicket(ticketId, scTaskId, "Pending "+pending_status+" changed to "+ scTaskId);
							    				LOG.INFO(this, "ticket status pending "+pending_status+" need change to "+scTaskId);
							    			}catch(Exception ignore){}
					    				}
					    				
					    			}
				         		}catch(Exception ignore) {}
				         	}
				        	LOG.INFO(this, "ticket status flip detected >>"+(ticket.get("sctask_id")==null?ticketId:ticket.get("sctask_id"))+" pending "+pending_status+", days"+days);
				    		if(days == -1){	 	                			
				    			try{
				    				TraceAndSnowService.getService().updateTicket(ticketId, "CLEAR", "Pending verify "+pending_status+" which has been closed.");
				    			}catch(Exception ignore){}
				    			pending_status = "";
				    		}
				            
				        }
		        	}catch(Exception e) {
		        		LOG.INFO(this, "flipstatus error>>"+e.getMessage());
		        	}
		        }
            }
        }catch(Exception e) {
        	LOG.INFO(this, "flipstatus error>>"+e.getMessage());
        	
        }
        final long flipstatusend = (new Date()).getTime() / 1000;
        LOG.INFO(this, "flipstatusend take "+(flipstatusend-start)/60+" minutes");
        
        //need change bf ticket pending status for disposed asset
        
        try{
        	EntityResult r = StateServer.getInstance().getAllSwappedOutAssets(StateServer.SOURCE.DEFAULT);
            if (r != null && r.getTotalNum() > 0) {
            	for (final Entity e : r.getResult()) {
            		String assetId = e.get("resourceId");
            		List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetId);
                    if(null != tickets && !tickets.isEmpty()){
                    	for(Entity ticket : tickets){
                    		if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))){
                    			boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
                    			if(!resolved){
                    				try{
	                    				String ticketId = ticket.get(StateConstants.TICKET_ID);
	                    		    	String disable_automation = ticket.get("disable_automation");
	                    		    	if(!StringUtils.equalsIgnoreCase(disable_automation, "true")) {
	                    		    		TraceAndSnowService.getService().updateTicket(ticketId, "DECOM", "");
	                    		    		LOG.INFO(this, "Asset "+assetId+" is disposed. disable_automation is "+disable_automation+" Set breakfix ticket "+ticketId+" pending status to DECOM.");
	                    		    	}else {
	                    		    		LOG.INFO(this, "Asset "+assetId+" is disposed. disable_automation is "+disable_automation+" Skipped set breakfix ticket "+ticketId+" pending status to DECOM.");

	                    		    	}
                    				}catch(Exception ignore){}
                    				
                    			}
                    		}
                    	}
                    }
            	}
            }
        }catch(Exception ignore){}
        
        
        final long ticketupdate = (new Date()).getTime() / 1000;
        
        LOG.INFO(this, "ticket update take "+(ticketupdate-lomupdateend)/60+" minutes");
        
        if (PaasContext.getBooleanProperty("remediation.breakfixlog.enable", true)) {
        	
        	
            try {
            	//List<Entity> results = new ArrayList<Entity>();
            	EntityResult er = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
            			"asset*Maintenance", 200000, true);
            	
            	final List<Entity> results = Collections.synchronizedList(new ArrayList<Entity>());
            	ExecutorService executor = PaasContext.newFixedThreadPool(100, 90000);
    			List<Future<Void>> futures = new ArrayList<Future<Void>>();
    			
    			if (er != null && er.getTotalNum() > 0) {
                  for (Entity s : er.getResult()) {
                	final String assetId = s.get(StateConstants.ASSETID);
                	final String computeType = s.get(StateConstants.COMPUTETYPE);
                	final String manufacturer = s.get(StateConstants.MANUFACTURER);
                	final String sku = s.get(StateConstants.SKU);
            		List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetId);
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
    	    					
    	    					futures.add(executor.submit(new Callable<Void>() {
        			                public Void call() throws Exception {
    			    					String ticketId = ticket.get(StateConstants.TICKET_ID);
    			    					String resolution = ticket.get("resolution");
    			                		String pending_status = ticket.get("pending_on");
    			                		if ("vendor".equalsIgnoreCase(pending_status)){
    			                			if (StringUtils.isNotBlank(manufacturer)){
    			                				pending_status = pending_status + "("+manufacturer+")";
    			                			}
    			                		}
    			                		SnowClient sClient = SnowClient.getService();
    			                		int days = -2;
    			                		String category = null;
    			                		if(pending_status!=null && (pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES"))){ 
    			                			days = TraceAndSnowService.getService().openDays(pending_status);			                			
    			                		}else if(pending_status!=null && (pending_status.startsWith("NSE-")||pending_status.startsWith("INFRAOPS-") || pending_status.startsWith("HWSUPP-") || pending_status.startsWith("CCC-")||pending_status.startsWith("TESS-")||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-"))){
    			                			days = JiraClient.getJiraClient().openDays(pending_status);			                			
    			                     	}else if(sClient.isSnowSCTicket(pending_status)){
    			                			days = sClient.openDays(pending_status);
    			                			category = sClient.getCategoryById(pending_status);
    			                     	}
    			                		if(StringUtils.isNotBlank(category)) {
    			                			pending_status +="("+category+")";
    			                		}
    			                		if(days == -1){
    			                			pending_status +="(closed)";
    			                			try{
    			                				//TraceAndSnowService.getService().updateTicket(ticketId, "For VALIDATION", "Pending verify "+pending_status);
    			                			}catch(Exception ignore){}
    			                		}
    			                		
    			                		
    			                		String ticket_status = ticket.get("sysadminservice_status");
    			                		String requester_login = ticket.get("requester_login");
    			                		String create_timestamp = ticket.get("create_timestamp");
    			                		String ticket_number = ticket.get("sctask_number");
    			                		if(create_timestamp!=null && create_timestamp.length()>18){
    			                			create_timestamp=create_timestamp.substring(0,19);
    			                		}
    			                		String message = null;
    			                		try{
    			                			message = TraceAndSnowService.getService().getLastReparoMessageForBreakfixTraceTicket(ticketId);
    			                			Pattern p = Pattern.compile(".*HARDWARE\\{(.*\\*\\*Disk error detected.*?)\\}.*",Pattern.DOTALL);
    				                		Matcher m = p.matcher(message);
    				                		if (m.matches()){
    				                			String value = m.group(1);
    				                			if (value.length()>1024){
    				                				value = value.substring(0, 1024)+"...";
    				                			}
    				                			message = message.replaceFirst("HARDWARE\\{.*\\*\\*Disk error detected.*?\\}", "HARDWARE{BurninFailed-"+value+"}");
    				                		}
    			                		}catch(Exception ignore){};
    			                		
    			                		Entity e = new Entity("RemediationAuditLog", null, null);
    			                		String rackid = "";
    			                		try{
    				                		EntityResult assetResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetId.toLowerCase(), 1, false);                		
    				        				Entity asset = assetResult.getFirst();
    				        				rackid = asset.get(StateConstants.RACKID);
    			                		}catch(Exception ignore){}
    			    					e.set("sku", sku);
    			    					e.set("asset_id", assetId);
    			    					e.set("compute_type", computeType);
    			    					e.set("ticket_id", ticketId);
    			    					e.set("ticket_owner", requester_login);
    			    					e.set("ticket_status", ticket_status);
    			    					e.set("pending_status", pending_status);
    			    					e.set("pending_days", days+"");
    			    					e.set("message", message);
    			    					e.set("resolution", resolution);
    			    					e.set("rack_id", rackid);
    			    					e.set("create_timestamp", create_timestamp);
    			    					e.set("ticket_number", ticket_number);
    			    					
    			    					results.add(e);	
    			    					return null;
        			                }
    	    					}));
        					}catch(Exception ignore){}
        					
        				}
        			}
                  }
                  executor.shutdown();
                  // Wait for up to 4 minutes for all threads to finish
                  try {
                	  executor.awaitTermination(360, TimeUnit.SECONDS);
                  } catch (Exception ex) {
                	  LOG.ERROR(this, "Executor timed out");
                	  executor.shutdownNow();
                  }
    			}
    			for (Entity e :results) {
    				try {
	    				String sku = e.get("sku");
						String assetId = e.get("asset_id");
						String computeType = e.get("compute_type");
						String ticketId = e.get("ticket_id");
						String ticketStatus = e.get("ticket_status");
						String pendingStatus = e.get("pending_status");
						int pendingDays = Integer.parseInt(e.get("pending_days"));
						String errorMessage = e.get("message");
						String resolution = e.get("resolution");
						String rackId = e.get("rack_id");
						String createTime = e.get("create_timestamp");
						String ticketNumber = e.get("ticket_number");
						Date utilDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(createTime);
	
						BreakfixTicketHistoryLog breakfixTicketHistoryLog = new BreakfixTicketHistoryLog(assetId,
								rackId, sku, ticketId,
								ticketNumber, new java.sql.Date(utilDate.getTime()),
								new java.sql.Date(System.currentTimeMillis()), pendingStatus, computeType, ticketStatus,
								resolution,
								errorMessage,
								pendingDays);
						RemediationAuditAccess.insertBreakfixLog(breakfixTicketHistoryLog);
    				}catch(Exception e1) {
    	                LOG.ERROR(this, "error: " + e1.getMessage());

    				}
					
					
    			}
            } catch (Exception e) {
                LOG.ERROR(this, "error: " + e.getMessage());
            }
        }
        
        final long breaklogupdate = (new Date()).getTime() / 1000;
        
        LOG.INFO(this, "breaklog update take "+(breaklogupdate - ticketupdate)/60+" minutes");
        
        //need cleanup phx dangling lom
        try {
	        List<Entity> list = StateServer.getInstance().getPhxLoms();
	        ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);
			for(final Entity l : list) {
				executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						try {
							String lomip = l.getName();
							EntityResult r = StateServer.getInstance().getAssetByLomIp(lomip);
							if(r==null || r.getTotalNum()<=0) {
								LOG.INFO(this, "dangling lom cleanup >>> "+lomip);
								List<Entity> lomFqdns = StateServer.getInstance().fqdnOnLom(lomip,StateServer.SOURCE.DEFAULT);
								String fqdnToRemove = "";
								if(lomFqdns!= null && lomFqdns.size() == 1){
									fqdnToRemove = lomFqdns.get(0).getName();
									LOG.INFO(this, "dangling dns cleanup >>>"+fqdnToRemove);
									try {
										if(null != DnsClient.getInstance().getForwardDnsRecord(fqdnToRemove)){
											if(DnsClient.getInstance().removeDns(fqdnToRemove, lomip)){
												LOG.INFO(this, "dangling dns cleanup >>>Removed DNS entry for old LOM fqdn (" +fqdnToRemove+")");
											}else{
												LOG.INFO(this, "dangling dns cleanup >>>Failure removing LOM DNS entry: " + fqdnToRemove);								
											}
										}
									}catch(Exception ignore) {
										LOG.INFO(this, "dangling dns cleanup >>>Failure removing LOM DNS entry: " + fqdnToRemove+", "+ignore.getMessage());
									}
									try {
										if (FQDNManager.getInstance().deleteFqdn(fqdnToRemove, lomip, "_REPARO_ADMIN")){
											LOG.INFO(this, "dangling dns cleanup >>>Removed old LOM fqdn (" +fqdnToRemove+")");
										}else {
											LOG.INFO(this, "dangling dns cleanup >>>Failed to remove old LOM fqdn (" +fqdnToRemove+")");
										}
									}catch(Exception ignore) {
										LOG.INFO(this, "dangling dns cleanup >>>Failed to remove old LOM fqdn (" +fqdnToRemove+"), "+ignore.getMessage());
									}
									
									try {
										CMSUpdate.deleteNodeLomById(lomip, "_REPARO_ADMIN");
						                LOG.INFO(this,
						                    "dangling dns cleanup >>>Successfully deleted nodelom entity from cms: " + lomip);
									}catch(Exception ignore) {
										LOG.INFO(this,
							                    "dangling dns cleanup >>>Failed to delete nodelom entity from cms: " + lomip);
									}
									
								}	
							}
						}catch(Exception ignore) {}
						return null;
					}
					
				});
			}
			executorService.shutdown();
            try {
            	executorService.awaitTermination(60, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.DEBUG(HeatMapUtil.class, "Executor timed out");
            }
        }catch(Throwable ignore) {}
        
        final long danglinglomclean = (new Date()).getTime() / 1000;
        
        LOG.INFO(this, "dangling lom clean up take "+(danglinglomclean - breaklogupdate)/60+" minutes");
        
        
        //need cleanup disposed asset server module
        
        if (PaasContext.getBooleanProperty("asset.disposed.cleanup.enable", false)) {
	        try{
	        	EntityResult r = StateServer.getInstance().getAllSwappedOutAssets(StateServer.SOURCE.DEFAULT);
	            if (r != null && r.getTotalNum() > 0) {
	            	for (final Entity e : r.getResult()) {
	            		String assetId = e.get("resourceId");
	            		String rackid = StateServer.getInstance().getRack( 
	                            assetId, StateServer.SOURCE.DEFAULT);
	            		EntityResult result = StateServer.getInstance().asset(null, 
	                    assetId, StateServer.SOURCE.DEFAULT);
			            Entity asset = result.getSingle();
			        	Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
			            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
			            Entity nodeServer = noderesult.getSingle();
			            if (nodeServer != null) {
			            	boolean pingable = false;
			            	String ip = nodeServer.get(StateConstants.IPADDRESS);
			            	String fqdn = nodeServer.get(StateConstants.FQDN);
			            	if(ip!=null){
				    			pingable = NetworkUtil.ping(ip, 3);
				    		}
			            	if(pingable){
			            		continue;
			            	}
			                if (StateServerUtil.hasVMs(asset)) {
//			                    List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
//			                    if (virtualMachines != null && virtualMachines.size() > 0) {
//			                    	EntityResponse rsp = new EntityResponse(JobConstants.FIXASSETJOBACTION,  assetId, null, null, null);
//			                        rsp.setUser("_REPARO_ADMIN");
//			                        String ipaddress = nodeServer.get("ipaddress");
//			                        String serverType = nodeServer.get("type");
//			                        
//			                        JobsManager.getInstance().offboard(rsp, assetId, rackid, 
//			                                asset.get(StateConstants.CLASS_OF_SERVICE), assetId, fqdn, ipaddress, 
//			                                serverType, false, false,
//			                                asset.get(StateConstants.RESERVED_RESOURCE), false,
//			                                asset.get(StateConstants.SERIAL),
//			                                asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
//			                                asset.get(StateConstants.BMC_IPADDRESS), nodeServer.get(StateConstants.COMPUTETYPE), false, false);
//			                        
//			                        if(!StringUtils.isBlank(rsp.getId()) && rsp.getId().contains("OffBoardJob")){
//			                        	LOG.INFO(this, "Kicked of OffBoard Reparo JOB "+rsp.getId());
//			                        } else {
//			                        	LOG.INFO(this, "Failed kicking of OffBoard Reparo JOB "+rsp.getId()+" "+rsp.getStatus().getMessage());
//			                        }
//			                    	
//			                    }
			                	LOG.INFO(this, "Skip kicking of OffBoard Reparo JOB on asset "+asset);
			                }else{
			                	
			                	//delete compute
			                	try {
			                        PaasResponse rsp = new PaasResponse("deleteCompute", fqdn, null, null, null);
			                        String computeip=fqdn;		                                        
			                        if (StringUtils.isEmpty(computeip)) {               
			                            LOG.INFO(this, "No IP address found for the node server");
			                        }
			                        
			                        //retry 3 times if delete compute fails
			                        int tries = 0;
			                        boolean ok = false;
			                        while (tries < 3 && !ok) {
			                            tries++;
			                            ok = IaasManager.getInstance().deleteCompute(rsp, assetId, computeip, true);
			                            if (!ok) {
			                                try {
			                                    Thread.sleep(10*1000);
			                                } catch (Exception ignore) {
			                                    //ignore
			                                }
			                            }
			                        }
			                        if (!ok) {
			                            String message = "Failure in delete compute on " + assetId + 
			                                " [" + computeip + "] : " + rsp.getStatus().getMessage();
	
			                            LOG.INFO(this, message);
			                            FaultMap fmap = IaasFaults.find(rsp.getStatus().getMessageCode());
			                            FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
			                            if (fmap != null) {
			                                fault = fmap.getFault();
			                            }
			                            
			                        } else {
			                            LOG.INFO(this, "DeleteCompute initiated on " + computeip + 
				                                ". IAAS Job id:" + rsp.getId());
			                        }
			                    } catch (Exception xe) {
			                        String message = "Failure in delete compute on " + assetId;
			                        LOG.ERROR(this, message);		                        
			                    }
			                }
			            }else{
			            	//unbootstrape
			            	
			            	
							String faultMsg = null;

							try {
								String lomip = asset.get(StateConstants.LOMIP);
								if (StringUtils.isBlank(lomip)) {
									EntityResult lomResult = StateServer.getInstance().lomOnAsset(assetId, SOURCE.CMS);
									if (null != lomResult && lomResult.getTotalNum() == 1) {
										lomip = lomResult.getSingle().getName();
									}
								}
								String mfg = asset.get(StateConstants.MANUFACTURER);
								String mac = asset.get(StateConstants.MAC);
								String ethmac = asset.get(StateConstants.ETHMAC);
								BMC bmc = new BMC(rackid, assetId, mfg, mac, ethmac, null, null, null);

								EntityResult ns = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
										SOURCE.DEFAULT);

								final String fqdnattr = bmc.getLOMFQDN();
								List<Entity> fqdnsOnNodeLom = StateServer.getInstance().fqdnOnLom(lomip,
										StateServer.SOURCE.DEFAULT);
								if (fqdnsOnNodeLom != null && fqdnsOnNodeLom.size() > 0) {

									for (Entity fqdnEntity : fqdnsOnNodeLom) {
										String lomfqdn = fqdnEntity.getName();
										if (lomfqdn.contains("-sp")) {
											LOG.INFO(this, "LOM FQDN/IP found for " + bmc.getMAC() + " : " + lomfqdn
													+ " : " + lomip);

											if (!DnsClient.getInstance().removeDns(lomfqdn, lomip)) {
												LOG.ERROR(this, "Failure removing LOM DNS entry: " + lomfqdn);
												continue;
											}

											LOG.INFO(this, "Removed DNS entry for LOM");

											boolean isDeleted = DHCPSPCIntegrationService.getInstance()
													.deleteReservation(null, bmc, bmc.getMAC());
											if (!isDeleted) {
												LOG.INFO(this, "DHCP delete failed and try the DHCP comand to try.");
												isDeleted = bmc.removeDHCP(lomfqdn);
											}
											if (!isDeleted) {
												LOG.INFO(this, "Failure removing LOM DNS entry: " + lomfqdn);
												continue;
											}

											LOG.INFO(this, "Removed DNS entry for LOM");

											boolean isReset = Boolean.valueOf(BMCSPCIntegrationService.getInstance()
													.bmcApi(bmc, BMCOperation.BMCRESET));
											if (!isReset) {
												LOG.INFO(this, "Failure doing bmc reset.");
											} else {
												LOG.INFO(this, "BMC reset performed.");
											}

											List<Entity> fqdnEntityList = StateServer.getInstance().searchFqdn(lomfqdn,
													StateServer.SOURCE.DEFAULT);
											if (fqdnEntityList != null && fqdnEntityList.size() > 0) {
												if (!FQDNManager.getInstance().deleteFqdn(lomfqdn, lomip,
														"_REPARO_ADMIN")) {
													LOG.ERROR(this, "REPARO Failure removing LOM FQDN entry");
													continue;
												} else {
													LOG.INFO(this,
															"WARNING! REPARO Removed fqdn entry for LOM: " + lomfqdn);
												}
											}
										}
									}

									LOG.INFO(this, "Removed fqdn entry for LOM");

								} else if ((ns = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
										SOURCE.DEFAULT)).getTotalNum() == 1) {

									LOG.INFO(ns, "No Node lom but there is a node server, "
											+ "will attempt to delete the Lom FQDN derived from Node servers FQDN in DNS: "
											+ assetId);
									String nsFqdn = ns.getSingle().get("fqdn");
									if (nsFqdn != null && StringUtils.containsIgnoreCase(nsFqdn, ".")) {
										String hostname = nsFqdn.substring(0, nsFqdn.indexOf('.'));
										String domain = nsFqdn.substring(nsFqdn.indexOf('.') + 1, nsFqdn.length());
										String nlHostName = hostname + "-sp";
										ARecord nlARec = DnsClient.getInstance()
												.getForwardDnsRecord(nlHostName + "." + domain);

										if (nlARec != null && nlARec.getIpAddresses() != null
												&& nlARec.getIpAddresses().length > 0) {
											if (!DnsClient.getInstance().removeDns(nlHostName + "." + domain,
													nlARec.getIpAddresses()[0])) {
												LOG.INFO(nlHostName + "." + domain, "Failed to delete FQDN from UDNS");
												LOG.INFO(this, "Failure removing LOM FQDN entry");
											}
										}
									}
								} else {
									LOG.INFO(this, "No LOM DNS/DHCP entry found for " + bmc.getMAC() + " : " + fqdnattr
											+ " : " + lomip);
								}

							} catch (Exception e2) {
								LOG.ERROR(this, "Failure removing network configuration " + " : " + assetId + " "
										+ e2.getMessage());
							}

							// Record SKU Information
							String skutrackInfo = null;
							try {
								skutrackInfo = StateUpdate.addSKUChangeHistory(assetId, "_REPARO_ADMIN");
							} catch (Exception error) {
								skutrackInfo = "SKU track failed.";
							}
							LOG.INFO(this, skutrackInfo);

							try {
								StateDelete.unregisterAssetModel(assetId, true, "_REPARO_ADMIN", assetId);
								LOG.INFO(this, "Asset model removed from CMS");

								// Adding delay for CMS updates to propagate
								Thread.sleep(PaasContext.getIntProperty("cms.consistency.delay", 10) * 1000);

							} catch (Exception e4) {
								LOG.ERROR(this, "Failure unregisterAssetModel assetserver for: " + assetId);

							}

							/*
							 * PaasResponse r2 = new PaasResponse("removeReservedResource", assetId, null,
							 * null, null); try { Entity reservedResource =
							 * StateServer.getInstance().reservedResourceOnAsset(assetId,
							 * StateServer.SOURCE.DEFAULT); boolean success = false; if (reservedResource !=
							 * null) { String rrName = reservedResource.getName(); if
							 * (StringUtils.isNotBlank(rrName)) { success =
							 * IaasManager.getInstance().removeReservedResource(r2, assetId, rrName); } if
							 * (!success) { String message = "Failed removing reserved resource on " +
							 * assetId + " : " + r2.getStatus().getMessage(); LOG.ERROR(this, message);
							 * FaultMap fmap = IaasFaults.find(r2.getStatus().getMessageCode());
							 * FaultReport.FAULT fault = FaultReport.FAULT.IAAS; if (fmap != null) { fault =
							 * fmap.getFault(); }
							 * 
							 * continue; } else { LOG.INFO(this, "DeleteReservedResource initiated on " +
							 * assetId + ". IAAS Job id:" + r2.getId()); } } else { LOG.INFO(this,
							 * "No Reserved Resource to Delete"); continue; } } catch (Exception e2) {
							 * LOG.ERROR(this, "Failed to remove reserved resource on " + assetId);
							 * continue; }
							 */

							StringBuilder fault = new StringBuilder();
							if (!StateValidate.validateAssetUnregistered(assetId, fault)) {
								String message = "Validate unregister failed - " + fault.toString();
								LOG.INFO(this, message);
							} else {
								try {
									CMSUpdate.deleteAssetServerAndRelationship(assetId, "_REPARO_ADMIN");
									LOG.INFO(this, "AssetServer entity deleted");
								} catch (Exception e3) {
									LOG.ERROR(this, "Failure deleting assetserver for: " + assetId);
								}
							}
							
							
			            }
	            	}
	            }
	        }catch(Exception e){
	        	LOG.ERROR(this, "Error occrued when cleaning up modules on disposed assets "+e.getMessage());
	        }
        }
        
        final long disposecleanup = (new Date()).getTime() / 1000;
        
        LOG.INFO(this, "dispose cleanup take "+(disposecleanup - breaklogupdate)/60+" minutes");
        
//		//another task can execute here is to close all reimage tickets on already healthy assets
//		try{
//			JiraClient jclient = JiraClient.getJiraClient();    		
//			EntityResult openTickets = jclient.findOpenTicketsWithKeyword(JiraClient.TYPES.COMP, "Reimage server job failed for ");
//			if(openTickets!=null && openTickets.getTotalNum()>0){
//	        	List<Entity>  tList = openTickets.getResult();
//	        	for(Entity t : tList){
//	        		String ticketId = t.get("jira_id");
//	        		String reporter = t.get("reporter");
//	        		String status = t.get("status");
//	        		String assetid = t.getName();
//	        		if(StringUtils.isNotBlank(reporter)&&reporter.equalsIgnoreCase(PaasContext.getProperty("jira.username","_stratus_iaas_reparo"))){
//	        			if(StringUtils.isNotBlank(status)&&status.equalsIgnoreCase("open")){
//	        				if(StringUtils.isNotBlank(assetid)&&Validator.isAsset(assetid)){
//	        					LCMState lcmstatus = LifeCycleManager.getInstance().getLCMState(assetid, false, false);
//	        					if(LCMState.Good == lcmstatus || LCMState.DownGraded == lcmstatus){
//		        					jclient.closeJiraTicket(ticketId, assetid+" already healthy. close related reimage ticket "+ticketId, PaasContext.getProperty("jira.username","_stratus_iaas_reparo"));
//		        					LOG.INFO(this, ticketId+" for "+assetid+" closed as already in healthy status");		        	        		
//	        					}
//			        		}
//		        		}
//	        		}
//	        	}
//	        	
//			}
//		}catch(Exception e){
//			LOG.ERROR(this, "Error occrued when closing all reimage tickets on already healthy assets "+e.getMessage());
//		}
		
		//
		try{
			EntityResult r = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
				"asset*Healthy", 200000, true);
				
	        int inrepairtogoodcount = 0;
	        int inrepairtomaintenancecount = 0;
	        int repairedtogoodcount = 0;
	        int repairedtomaintenancecount = 0;
	          
	          
	        if (r != null && r.getTotalNum() > 0) {
				List<String> assetIds = new ArrayList<String>();
				for (Entity entity : r.getResult()) {
					LCMState lcmStatus = LCMState.parse(entity.get("lcmstatus"));
					if (LCMState.Unknown == lcmStatus || LCMState.Repaired == lcmStatus
							|| LCMState.InRepair == lcmStatus) {
						assetIds.add(entity.get("assetid"));
					}
				}
				Map<String, Entity> dataByAsset = StateServer.getInstance().getReparoAssetData(assetIds);

	              for (Entity s : r.getResult()) {
	            	  try{
			            	String assetId = s.get("assetid");
							Entity assetData = dataByAsset.get(assetId);
			            	LCMState lcmStatus = LCMState.parse(s.get("lcmstatus"));
			              	
			              	if (LCMState.Unknown == lcmStatus){
								net.sf.json.JSONObject userData = null;
								if (assetData != null && StringUtils.isNotBlank(assetData.get(StateConstants.USERDATA))) {
									userData = JSONObject.fromObject(assetData.get(StateConstants.USERDATA));
								}
			        	        if(userData != null && userData.containsKey("lcm_state")) {
			        	            lcmStatus = LCMState.parse(userData.getString("lcm_state"));        	            
			        	        }
			              	}
			              	
			              	
			              	if (LCMState.Repaired == lcmStatus){
								String healthState = assetData == null ? null : assetData.get(StateConstants.HEALTHSTATUS);
			              		if ("healthy".equalsIgnoreCase(healthState)){
				              		LifeCycleManager.getInstance().saveState(assetId, LCMState.Good, "reparo_admin");
				      				AssetLifeManager.getInstance().addLifeStatus(assetId, "toolFunction", LifeStatusDetail.Operation.FUNCTION, LCMState.Good, true, "one time sync repaired to good as asset is healthy and no bf ticket open");
				      				repairedtogoodcount++;
				      				LOG.INFO(this, assetId+">>>repairedtogood");
			              		}
			            	
		        			}
			              	else if (LCMState.InRepair == lcmStatus){			              		
			              		boolean bfOpen = false;
			            		List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(assetId);        			
			        			if (tickets!=null && tickets.size()>0){
			        				for (Entity ticket : tickets) {// already sorted by date desc
			        					if (ticket == null){
			        						continue;
			        					}
			        					boolean resolved = "TRUE".equalsIgnoreCase(ticket.get("resolved"));
			                			if(resolved){
			                				continue;
			                			}
			        					if (!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get("tickettype"))){
			        						continue;
			        					}		    					
			        					String pending_status = ticket.get("pending_on");
			        					if("RESOLUTION".equalsIgnoreCase(pending_status)){
			                                continue;
			                            }
			        					bfOpen = true;
			        					break;
			        				}
		
			        			}
			        			if(!bfOpen){
									String healthState = assetData == null ? null : assetData.get(StateConstants.HEALTHSTATUS);
									if ("healthy".equalsIgnoreCase(healthState)){
				        				LifeCycleManager.getInstance().saveState(assetId, LCMState.Good, "reparo_admin");
					      				AssetLifeManager.getInstance().addLifeStatus(assetId, "toolFunction", LifeStatusDetail.Operation.FUNCTION, LCMState.Good, true, "one time sync inrepair to good as asset is healthy and no bf ticket open");
					      				inrepairtogoodcount++;
					      				LOG.INFO(this, assetId+">>>inrepairtogood");
									}
			        			}
//			        			else{
//				            		Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetId,
//                                            StateServer.SOURCE.DEFAULT).getFirst();
//                            		StateUpdate.setHealthstatus(assetId,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), "reparo_admin", "sync with lcm status, which is in "+lcmStatus);
//                            		if(null != nodeServer){
//                            			StateUpdate.setAdminstatus(nodeServer.getName(), AdminStatus.SACHECK.toString(), "reparo_admin", "sync with lcm status which is in "+lcmStatus);
//                            		}
//                            		inrepairtomaintenancecount++;
//                            		LOG.INFO(this, assetId+">>>inrepairtomaintenance");
//				            	}
			              		
			              	}
	            	  }catch(Exception e){
	            		  LOG.ERROR(this, "Error occrued when scan incorrect health status "+e.getMessage());
	            	  }
	              }
	              
	          }
	          LOG.INFO(this, "inrepairtogoodcount>>>"+inrepairtogoodcount);
	          LOG.INFO(this, "inrepairtomaintenancecount>>>"+inrepairtomaintenancecount);
	          LOG.INFO(this, "repairedtogoodcount>>>"+repairedtogoodcount);
	          LOG.INFO(this, "repairedtomaintenancecount>>>"+repairedtomaintenancecount);
	          
	          
		}catch(Throwable e){
			LOG.ERROR(this, "Error occrued when scan incorrect health status "+e.getMessage());
		}
		
/////////////
	    LOG.INFO(this, "start payload db sync to es");
	    final long payloaddbsyncstart = (new Date()).getTime() / 1000;
			
		try {
			String sql = "select * from reparo_asset_payload where createTime BETWEEN NOW() - INTERVAL 1 DAY AND NOW()";    		
			List<PayloadRecord> r = DBAccess.queryNewDB(PayloadRecord.class,sql);
			try {
				SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				ArrayList<String> docs = new ArrayList<String>();
				String assetid = null;
				for(PayloadRecord en: r) {
					try {
						JSONObject o = new JSONObject();
						assetid = en.getAssetid();
						String rack = en.getRack();
						String lastreport = en.getLastReport();
						String payload = en.getPayload();
						Date createDate = new Date(en.getCreateTime().getTime());
						o.put("createDate", sdf.format(createDate));
						o.put("_id", assetid);
						o.put("assetid", assetid);
						o.put("rack", rack);
						o.put("lastReport", lastreport);
						o.put("payload", payload);
						
						docs.add(o.toString());
					}catch(Exception e) {
						LOG.ERROR(this, e,"error loading payload info for asset "+assetid+">>>"+e.getMessage());
					}
					
				}
				LOG.INFO(this, "payload doc size is "+docs.size());
				ElasticSearchClient.getService().bulkIndex("dcts_payload_latest", "_doc", docs);
    			
    		} catch (Exception e) {
    			LOG.ERROR(this, e,"error export to es for loading payload info>>>"+e.getMessage());
    		}
				
	    }catch(Exception e) {
	    	LOG.ERROR(this, e,"error get asset payload info>>>"+e.getMessage());
	    }
	
	    final long payloaddbsyncend = (new Date()).getTime() / 1000;
	    
	    LOG.INFO(this, "payload db sync take "+(payloaddbsyncend-payloaddbsyncstart)/60+" minutes");
		
	    //////////////////
	    
	    
	    LOG.INFO(this, "start lom ping db sync to es");
	    final long lompingdbsyncstart = (new Date()).getTime() / 1000;
		
	    HashMap<String, String> assetSKUMap = new HashMap<String, String>();
	    HashMap<String, String> assetTicketMap = new HashMap<String, String>();
	    HashMap<String, String> assetRackMap = new HashMap<String, String>();
	    HashMap<String, String> assetStatusMap = new HashMap<String, String>();
	    HashMap<String, String> assetCapSubStateMap = new HashMap<String, String>();
	    HashMap<String, String> assetTypeMap = new HashMap<String, String>();
	    HashMap<String, String> skuRatioMap = new HashMap<String, String>();
	    HashMap<String, String> rackSwitchMap = new HashMap<String, String>();
	    try {
			EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
				      "asset*", 999999, true);
			if(result!=null && result.getTotalNum()>0) {
		      for(Entity en : result.getResult()) {
		      	if(StringUtils.isNotBlank(en.get("assetid"))){
		      		try {
		      			if(en.contains(StateConstants.TICKET) && StringUtils.isNotBlank(StateConstants.TICKET)){
		      				assetTicketMap.put(en.get("assetid"), en.get(StateConstants.TICKET));	
		      			}      			
		      			assetRackMap.put(en.get("assetid"), en.get("rackid"));
		      			assetSKUMap.put(en.get("assetid"), en.get("sku"));
			      		assetTypeMap.put(en.get("assetid"), en.get("computetype"));
			      		assetStatusMap.put(en.get("assetid"), en.get("healthstatus"));
			      		assetCapSubStateMap.put(en.get("assetid"), en.get("capacitysubstate"));
		      		}catch(Exception ignore) {}
		      	}
		      }
			}
		}catch(Exception ignore) {}
	    
	    Integer prodTotal = 0;
    	Integer warmTotal = 0;
    	try {
	    	prodTotal = (Integer)CacheManager.getInstance().get("lomstatus.prod.total");
	    	warmTotal = (Integer)CacheManager.getInstance().get("lomstatus.warm.total");
	    	if(prodTotal==null || warmTotal==null) {
	    		prodTotal = 0;
	        	warmTotal = 0;
	        	List<LOMStatus> lomStatusList = IPMIStatusAccess.getLatestLomStatus();				
		  		for(LOMStatus lomStatus: lomStatusList) {
		  			String assetid = lomStatus.getAssetid();		  			
		  			if(StringUtils.isBlank(assetid) || StringUtils.equalsIgnoreCase(assetStatusMap.get(assetid), "seedetail") || StringUtils.equalsIgnoreCase(assetCapSubStateMap.get(assetid), "techrefresh")) {
		  				continue;
		  			}
		  			if(!assetTypeMap.containsKey(assetid) || StringUtils.equalsIgnoreCase(assetTypeMap.get(assetid), "Warm Cache")) {
		  				warmTotal++;		  				
		  			}else {
		  				prodTotal++;		  				
		  			}
		  		}		  			
			}
    	}catch(Exception ignore) {}
		
		try {
			DateTimeFormatter formatters = DateTimeFormatter.ofPattern("yyyy-MM-dd");
			String date = LocalDate.now().minusDays(1).format(formatters);
			String year = LocalDate.now().minusDays(1).getYear()+"";
						
			String assetids = "";

			List<LOMStatus> lomStatusList = IPMIStatusAccess.getLatestUnpingableLomStatus(date, true);

			for(LOMStatus lomStatus: lomStatusList){
				String assetid = lomStatus.getAssetid();
				if(StringUtils.isNotBlank(assetid)){
					assetids+=("'"+assetid+"',");
				}
				String status = assetStatusMap.get(assetid);
				if(StringUtils.equalsIgnoreCase(status, "seedetail")){
					continue;
				}		
				String capsubstate = assetCapSubStateMap.get(assetid);
				if(StringUtils.equalsIgnoreCase(capsubstate, "techrefresh")){
					continue;
				}		
				
			}
			if(StringUtils.isNotBlank(assetids)){
				assetids=assetids.substring(0, assetids.length()-1);
			}
			final HashMap<String, String> lomPingDateMap = new HashMap<String, String>();
			try {
				String sql = "select assetid, max(date) as date from reparo_lom_status_history where assetid in ("+assetids+") and (status=0 or error_type=3) group by assetid;";
				List<LOMStatus> pingableList = DBAccess.queryNewDB(LOMStatus.class,sql);
				if(pingableList!=null && pingableList.size()>0){
					for(LOMStatus ls: pingableList){
						lomPingDateMap.put(ls.getAssetid(), ls.getDate());
					}
				}
			} catch (Exception ignore) {}
			
			
			
			ArrayList<String> docs = new ArrayList<String>();
			for(LOMStatus lomStatus: lomStatusList){
				String assetid = lomStatus.getAssetid();
				String type = assetTypeMap.get(assetid); //"Warm Cache", "Server"
				String status = assetStatusMap.get(assetid);
				if(StringUtils.equalsIgnoreCase(status, "seedetail")){
					continue;
				}				
				String capsubstate = assetCapSubStateMap.get(assetid);
				if(StringUtils.equalsIgnoreCase(capsubstate, "techrefresh")){
					continue;
				}	
				String pendingon = lomStatus.getType();	
				if(StringUtils.isBlank(pendingon)){
					pendingon = "None";
				}
				String checkDate = lomStatus.getDate();
				int alertType = lomStatus.getError_type();
				String aType = "Unknown";
				if(alertType==1){
					aType = "Exist";
				}else if(alertType==2){
					aType = "Ping";
				}else if(alertType==4){
					aType = "Match";
				}
				String lomip = lomStatus.getLomip();
				
				String pingDate = lomPingDateMap.get(assetid);
				if(StringUtils.isBlank(assetid)){
					pingDate = "N/A"; 
				}
				if(StringUtils.isBlank(pingDate)){
					pingDate = ">30 days";
				}
				String rackid = assetRackMap.get(assetid);
				String region = StateServerUtil.getDataCenter(rackid);
				String az = lomStatus.getAz();
				String sku = assetSKUMap.get(assetid);
				String ratio = skuRatioMap.get(sku);
				if(StringUtils.isBlank(ratio)){
					int totalcount = 0;
					int unpingablecount = 0;
					for(String key: assetSKUMap.keySet()){
						if(StringUtils.equalsIgnoreCase(assetSKUMap.get(key), sku)){
							totalcount ++;
						}
					}	
					for(LOMStatus lomStatus2: lomStatusList){	
						if(StringUtils.equalsIgnoreCase(assetSKUMap.get(lomStatus2.getAssetid()), sku)){
							unpingablecount ++;
						}
					}		
					if(totalcount>0){
						ratio = String.format("%.02f", ((float)(totalcount-unpingablecount))*100/totalcount)+"%";			
					}else{
						ratio = "n/a";			
					}
					skuRatioMap.put(sku, ratio);
				}
				String switchKey = null;
				if(assetid!=null && StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(rackid)) {
					try {
						switchKey = rackid+"_"+lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".")+1));
					}catch(Exception ignore) {}
				}
				String switchLabel =  null;
				if(StringUtils.isNotBlank(switchKey)) {
					switchLabel = rackSwitchMap.get(switchKey);
				}
				String ticket = "";
				if(assetid!=null){
					ticket = assetTicketMap.get(assetid);
					if(StringUtils.isBlank(ticket)){
						ticket = "none";
					}else{
						String tid = TraceAndSnowService.getService().getScTaskTicketNumber(ticket);
						if(StringUtils.isNotBlank(tid)){
							ticket = tid; 
						}
					}
				}
				
				try {
					JSONObject o = new JSONObject();										
					o.put("_id", assetid+"_"+date);
					o.put("asset_id", assetid);
					o.put("stratus_state", type);
					o.put("type", aType);
					o.put("check_date", checkDate);
					o.put("pending_on", pendingon);
					o.put("last_online_date", pingDate);
					o.put("bmc_ip", lomip);
					o.put("bmc_switch", switchLabel);
					o.put("location", rackid);
					o.put("region", region);
					o.put("az", az);
					o.put("server_healthState", status);
					o.put("sctask_number", ticket);
					o.put("sku", sku);
					o.put("sku_online_ratio", ratio);
					o.put("prod_total_loms", prodTotal);
					o.put("warmcache_total_loms", warmTotal);
					
					docs.add(o.toString());
				}catch(Exception e) {
					LOG.ERROR(this, e,"error lom ping history for asset "+assetid+">>>"+e.getMessage());
				}
			}
			
			LOG.INFO(this, "payload doc size is "+docs.size());
			ElasticSearchClient.getService().bulkIndex("reparo_lom_unpingable_daily-"+year, "_doc", docs);			
	    }catch(Exception e) {
	    	LOG.ERROR(this, e,"error get lom ping status info>>>"+e.getMessage());
	    }
	
	    final long lompingdbsyncend = (new Date()).getTime() / 1000;
	    
	    LOG.INFO(this, "lom ping db sync take "+(lompingdbsyncstart-lompingdbsyncend)/60+" minutes");
		
	    //////////////////
	    
	    LOG.INFO(this, "start sync reparo_breakfix_replacement_history");
	    final long rphistorysyncstart = (new Date()).getTime() / 1000;
	    try {
		    Calendar calendar = Calendar.getInstance();			
			calendar.add(Calendar.DAY_OF_MONTH, -3);
			SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss");
			String startDate = formatter.format(calendar.getTime());
			String query = String.format(
					"{\r\n" + 
					"  \"size\":10000,\r\n" +
					"  \"query\": {\r\n" + 
					"    \"range\": {\r\n" + 
					"      \"sys_created_on\": {\r\n" + 					
					"        \"gte\": \""+startDate+"\", \r\n" + 
					"        \"lte\": \"now\"                  \r\n" + 
					"      }\r\n" + 
					"    }\r\n" + 
					"  }\r\n" + 
					"}");
			String resp = ElasticSearchClient.getService().search("part_tracking", query);			
			ObjectNode respJson = JacksonUtils.readValue(resp, ObjectNode.class);
			ObjectNode hits = (ObjectNode) respJson.get("hits");
			ArrayNode hitsPaylod = (ArrayNode) hits.get("hits");			
			ArrayNode data = new ArrayNode(JsonNodeFactory.instance);
			for (JsonNode hit : hitsPaylod) {
				data.add(hit.get("_source"));
			}
			
			List<String> sqlList = new ArrayList<String>();
			if (data != null && data.size() > 0) {
				ExecutorService executor = PaasContext.newFixedThreadPool(5, 30000);
				List<Future<Void>> futures = new ArrayList<Future<Void>>();
				for (int i = 0; i < data.size(); i++) {
					JsonNode r = data.get(i);
					String id= r.get("sys_id").asText();
					String asset_id = r.get("asset_id").asText();
					
					String failed_part_sn = r.get("failed_part_sn").asText();
					if(StringUtils.contains(failed_part_sn, "'")) {
						failed_part_sn = StringUtils.replaceChars(failed_part_sn, "'", "");
					}
					String date_failed = r.get("date_failed").asText();
					String date_replaced = r.get("date_replaced").asText();
					String sys_created_on = r.get("sys_created_on").asText();
					String fp_part_type = r.get("fp_part_type").asText();
					String location = r.get("location").asText();
					String rackid = null;
					if (StringUtils.isNotBlank(location)) {
						rackid = Validator.getRack(location);
					}
					String sql = String.format(
							"insert into reparo_breakfix_replacement_history (id,asset_id,rack_id,date_failed,date_replaced,fp_part_type,failed_part_sn,sys_created_on) values ('%s','%s','%s','%s','%s','%s','%s','%s') ON DUPLICATE KEY UPDATE rack_id='%s'",
							id, asset_id, rackid, date_failed, date_replaced, fp_part_type, failed_part_sn, sys_created_on, rackid);
					sqlList.add(sql);
	
					if ((i != 0 && i % 100 == 0) || (i % 100 != 0 && i == data.size() - 1)) {
						final List<String> sqls = new ArrayList<String>();
						sqls.addAll(sqlList);
						sqlList.clear();
						futures.add(executor.submit(new Callable<Void>() {
							public Void call() throws Exception {
								try {
									int successCount = 0;
									for (String sql : sqls) {
										int rowsUpdated = DBAccess.updateNewDB(sql);
										if (rowsUpdated > 0) {
											successCount++;
										} else {
											throw new Exception("insert reparo_breakfix_replacement_history error>>>no rows updated");
										}
									}
									if (successCount == sqls.size()) {
										System.out.println(sqls.size()+" inserted");
									} else {
										for (String sql : sqls) {
											System.out.println(sql);
										}
										LOG.ERROR(this, "insert reparo_breakfix_replacement_history error>>>rows updated " + successCount + "/" + sqls.size());
									}
								} catch (Exception e) {
									for(String sql: sqls) {
										System.out.println(sql);
									}
									LOG.ERROR(this, e, "insert reparo_breakfix_replacement_history error>>>" + e.getMessage());
								}
								return null;
							}
						}));
	
					}
	
				}
	
				executor.shutdown();
				try {
					executor.awaitTermination(10, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, e, "reparo_breakfix_replacement_history check timeout");
				}
	
			}
			final long rphistorysyncend = (new Date()).getTime() / 1000;
		    LOG.INFO(this, "reparo_breakfix_replacement_history sync take "+(rphistorysyncend-rphistorysyncstart)/60+" minutes");
	    }catch(Exception ignore) {}
	    
		final long end = (new Date()).getTime() / 1000;
		LOG.INFO(this, "VendorDoneSharkJob take "+(end - start)/60+" minutes");
		
//   		if(PaasContext.getBooleanProperty("job.vendordonesharkjob.dryrun",false)){
//   			Map<String, String> properties = PaasContext.getProperties();
//   			boolean result = ticketCount>0 && (validCount<=ticketCount);
//			properties.put("job.vendordonesharkjob.dryrun.result", result+"");
//   		}
        
        cronContext.setResult(jsonResult);
        LOG.INFO(this, "VendorDoneSharkJob Done.");
    }
}
