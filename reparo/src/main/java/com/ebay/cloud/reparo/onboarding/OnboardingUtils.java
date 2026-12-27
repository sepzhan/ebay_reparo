package com.ebay.cloud.reparo.onboarding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapJob;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackJob;
import com.ebay.cloud.reparo.jobs.network.ConfigureTORsJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager.StatusDetailLevel;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.ebay.cloud.v1.common.types.TaskStatus;
import com.ebay.trace.ws.client.common.vo.KeyValue;

public class OnboardingUtils {
	public static void refreshRackDetails(String rackId, Date startDate, Date endDate){
		
		HashMap<String, OnboardingRackDetail> rackMap = new HashMap<String, OnboardingRackDetail>();
		ExecutorService executor = PaasContext.newFixedThreadPool(1, 90000);
		try{
			EntityResult tSWPFA = new EntityResult(new ArrayList<Entity>());
		
			if(rackId==null){
				tSWPFA = TraceAndSnowService.getService().findRecentTickets("FIND_SWPFA", null, startDate, endDate);
			}else{
				if(rackId.indexOf(":")>-1 && (rackId.indexOf(":")!=rackId.lastIndexOf(":"))){
					rackId=rackId.substring(rackId.indexOf(":")+1);
					rackId=rackId.substring(0,rackId.lastIndexOf(":"))+rackId.substring(rackId.lastIndexOf(":")+1);
					rackId=rackId.replaceAll(":", "-");
				}
				final KeyValue[] params = { 
        				new KeyValue("rack_location", rackId),       	            
        		};
				tSWPFA = TraceAndSnowService.getService().findTickets("FIND_SWPFA", params);
			}
			
			for(int i =1; i<=tSWPFA.getResult().size(); i++){
				try{
		    		Entity ticket = tSWPFA.getResult().get(tSWPFA.getResult().size()-i);
		    		String status = ticket.get("status_label");
					if("cancelled".equalsIgnoreCase(status) && rackId==null){
						String swpfaId = ticket.get("id");
						OnboardingRackDetailAccess.deleteRackBySWPFA(swpfaId);
						continue;
					}
		    		String rack_id = ticket.get("rack_location");    	
		    		String lgsrv_id = ticket.get("parent_task_id");
		    		String rqsvr_id = ticket.get("request_id");        		
		    		String isRNR = ticket.get("isRNR");
		    		if(!rackMap.containsKey(rack_id) && "yes".equalsIgnoreCase(isRNR)){
		    			OnboardingRackDetail detail = new OnboardingRackDetail();
		    			detail.setRack_id(rack_id);
		    			if(rqsvr_id!=null && !rqsvr_id.startsWith("RQSVR")){
		    				String title = ticket.get("title");
		    				Pattern RQSVR_REGEX = Pattern.compile("RQSVR[0-9]{6,10}");
		    				Matcher matcher = RQSVR_REGEX.matcher(title);
		    	            if (matcher.find()) {
		    	                rqsvr_id = matcher.group();
		    	            }else{
		    	            	continue;
		    	            }
		    			}
		    			detail.setRqsvr_id(rqsvr_id);
		    			detail.setLgsrv_id(lgsrv_id);
		    			rackMap.put(rack_id, detail);
		    		}
				}catch(Exception ignore){}
			}
			
			int count = 0;
			System.out.println("total size>>>"+rackMap.size());
			for(String key: rackMap.keySet()){ 
				try{
					count++;
					executor.submit( new GetRackDetail(rackMap.get(key), key, count));
				}catch(Exception e){
					e.printStackTrace();
				}
			}
			
	        // Wait for up to 4 minutes for all threads to finish
	        try {
	        	executor.shutdown();
	        	executor.awaitTermination(300, TimeUnit.SECONDS);
	        } catch (Exception ex) {
	        }
	        
		}catch(Exception ignore){}
		  
	}
	
	public static class GetRackDetail implements Runnable{
		private final OnboardingRackDetail detail;
		private final String key;
		private final int number;
		
		public GetRackDetail(OnboardingRackDetail detail, String key, int count) {			
			this.detail = detail;
			this.key = key;
			this.number = count;
		}


		@Override
		public void run() {
			try{
				SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    			//OnboardingRackDetail detail = rackMap.get(key);
    			String rackId=key.substring(0,3)+":"+key.replaceAll("-", ":");
    			rackId=rackId.substring(0,rackId.length()-2)+":"+rackId.substring(rackId.length()-2);
    			rackId=rackId.substring(0, rackId.indexOf(":", 11))+"-"+rackId.substring(rackId.indexOf(":", 11)+1);
    			if(rackId.startsWith("MCC:MCC")){
    				rackId="RNO"+rackId.substring(3);
    			}
    			
    			OnboardingRackDetailMgmt mgmtDetail = new OnboardingRackDetailMgmt(); 
    			OnboardingRackDetailTraffic trafficDetail = new OnboardingRackDetailTraffic();
    			mgmtDetail.setRack_id(rackId);
    			trafficDetail.setRack_id(rackId);
    			String rack_id = detail.getRack_id();
    			detail.setRack_id(rackId);
    			String rqsvr_id = detail.getRqsvr_id();
    			String lgsrv_id = detail.getLgsrv_id();
    			String site_id = null;
    			if (StringUtils.isNotBlank(rqsvr_id)){
	        		final KeyValue[] params = { 
	        				new KeyValue("request_id", rqsvr_id),       	            
	        		};
	        		EntityResult tempResult = TraceAndSnowService.getService().findTickets("FIND_RQSVR", params);
	        		for(Entity ticket: tempResult.getResult()){		
	        			String status = ticket.get("status");
	        			String rrLabel = ticket.get("purpose");
	        			String dataCenter = ticket.get("install_location");
	        			detail.setRr_label(rrLabel);
	        			detail.setData_center(dataCenter);
	        			detail.setRqsvr_status(status);
	        			if("cancelled".equalsIgnoreCase(status)){
	        				continue;
	        			}
	        			//detail.setRqsvr_id(rqsvr_id);				        			
	        			detail.setRqsvr_open_time(toTime(ticket.get("create_timestamp")));
	        			detail.setRqsvr_lastupdate_time(toTime(ticket.get("actual_complete_time")));	
	        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
	        				detail.setRqsvr_lastupdate_time(toTime(ticket.get("modified_timestamp")));
	        			}
	        			if(StringUtils.isNotBlank(detail.getRqsvr_lastupdate_time()) && StringUtils.isNotBlank(detail.getRqsvr_open_time())){
    						Date lastdate = sdf.parse(detail.getRqsvr_lastupdate_time());
    						Date firstdate = sdf.parse(detail.getRqsvr_open_time());
    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
    					    float diff = diffInMillies/(24*3600*1000);
    					    detail.setRqsvr_duration(diff);
    					}
	        		}
        		}
    			if (StringUtils.isNotBlank(lgsrv_id)){
	        		final KeyValue[] params = { 
	        			new KeyValue("task_id", lgsrv_id),       	            
	        		};
	        		 
	        		try{
	        			EntityResult tempResult = TraceAndSnowService.getService().findTickets("FIND_LGSRV", params);		        				        	
		        		for(Entity ticket: tempResult.getResult()){
		        			String status = ticket.get("status_label");
		        			detail.setLgsrv_status(status);
		        			if("cancelled".equalsIgnoreCase(status)){
		        				continue;
		        			}
		        			site_id = ticket.get("id");
		        			detail.setLgsrv_id(toTime(ticket.get("id")));
		        			detail.setLgsrv_open_time(toTime(ticket.get("Create Date")));
		        			detail.setLgsrv_lastupdate_time(toTime(ticket.get("actual_complete_time")));
		        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
		        				detail.setLgsrv_lastupdate_time(toTime(ticket.get("Modified Date")));
		        			}
		        			if(StringUtils.isNotBlank(detail.getLgsrv_lastupdate_time()) && StringUtils.isNotBlank(detail.getLgsrv_open_time())){
	    						Date lastdate = sdf.parse(detail.getLgsrv_lastupdate_time());
	    						Date firstdate = sdf.parse(detail.getLgsrv_open_time());
	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
	    					    float diff = diffInMillies/(24*3600*1000);
	    					    detail.setLgsrv_duration(diff);
	    					}
		        		}
	        		}catch(Exception ignore){}
        		}
    			
    			if (StringUtils.isNotBlank(lgsrv_id)){
	        		final KeyValue[] params = { 
	        				new KeyValue("parent_task_id", lgsrv_id),       	            
	        		};
	        		try{
		        		EntityResult tempResult = TraceAndSnowService.getService().findTickets("FIND_SITES", params);
		        		for(Entity ticket: tempResult.getResult()){
		        			String status = ticket.get("siteservice_status");
		        			if("cancelled".equalsIgnoreCase(status)){
		        				continue;
		        			}
		        			if(("closed".equalsIgnoreCase(detail.getLgsrv_status())||"resolved".equalsIgnoreCase(detail.getLgsrv_status())) 
		        					&& (!"closed".equalsIgnoreCase(status)&&!"resolved".equalsIgnoreCase(status))){
		        				continue;
		        			}
		        			detail.setSite_receive_status(status);		        			
		        			site_id = ticket.get("id");
		        			detail.setSite_receive_id(toTime(ticket.get("id")));		        			
		        			detail.setSite_receive_open_time(toTime(ticket.get("create_timestamp")));
		        			detail.setSite_receive_lastupdate_time(toTime(ticket.get("actual_complete_time")));	
		        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
		        				detail.setSite_receive_lastupdate_time(toTime(ticket.get("modified_timestamp")));
		        			}
	        			
		        			if(StringUtils.isNotBlank(detail.getSite_receive_lastupdate_time()) && StringUtils.isNotBlank(detail.getSite_receive_open_time())){
	    						Date lastdate = sdf.parse(detail.getSite_receive_lastupdate_time());
	    						Date firstdate = sdf.parse(detail.getSite_receive_open_time());
	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
	    					    float diff = diffInMillies/(24*3600*1000);
	    					    detail.setSite_receive_duration(diff);
	    					}
		        		}
	        		}catch(Exception ignore){}
        		}
    			
    			if (StringUtils.isNotBlank(rack_id)){
	        		final KeyValue[] params = { 
	        				new KeyValue("rack_location", rack_id),
	        				new KeyValue("subtype", "MoveScanInstall")
	        		};
	        		try{
	        		EntityResult tempResult = TraceAndSnowService.getService().findTickets("FIND_SITES", params);
	        		for(Entity ticket: tempResult.getResult()){
	        			String status = ticket.get("siteservice_status");		        			
	        			if("cancelled".equalsIgnoreCase(status)){
	        				continue;
	        			}
	        			site_id = ticket.get("id");
	        			String title = ticket.get("title");
	        			if(title!=null && title.toLowerCase().indexOf("mgmt")>-1){
	        				mgmtDetail.setSite_mgmt_scanmoveinstall_status(status);
	        				mgmtDetail.setSite_mgmt_scanmoveinstall_id(toTime(ticket.get("id")));
	        				mgmtDetail.setSite_mgmt_scanmoveinstall_open_time(toTime(ticket.get("create_timestamp")));
	        				mgmtDetail.setSite_mgmt_scanmoveinstall_lastupdate_time(toTime(ticket.get("actual_complete_time")));	
		        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
		        				mgmtDetail.setSite_mgmt_scanmoveinstall_lastupdate_time(toTime(ticket.get("modified_timestamp")));
		        			}
		        			if(StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_scanmoveinstall_lastupdate_time()) && StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_scanmoveinstall_open_time())){
	    						Date lastdate = sdf.parse(mgmtDetail.getSite_mgmt_scanmoveinstall_lastupdate_time());
	    						Date firstdate = sdf.parse(mgmtDetail.getSite_mgmt_scanmoveinstall_open_time());
	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
	    					    float diff = diffInMillies/(24*3600*1000);
	    					    mgmtDetail.setSite_mgmt_scanmoveinstall_duration(diff);
	    					}
	        			}else{
	        				trafficDetail.setSite_traffic_scanmoveinstall_status(status);
	        				trafficDetail.setSite_traffic_scanmoveinstall_id(toTime(ticket.get("id")));
	        				trafficDetail.setSite_traffic_scanmoveinstall_open_time(toTime(ticket.get("create_timestamp")));
	        				trafficDetail.setSite_traffic_scanmoveinstall_lastupdate_time(toTime(ticket.get("actual_complete_time")));	
		        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
		        				trafficDetail.setSite_traffic_scanmoveinstall_lastupdate_time(toTime(ticket.get("modified_timestamp")));
		        			}
		        			if(StringUtils.isNotBlank(trafficDetail.getSite_traffic_scanmoveinstall_lastupdate_time()) && StringUtils.isNotBlank(trafficDetail.getSite_traffic_scanmoveinstall_open_time())){
	    						Date lastdate = sdf.parse(trafficDetail.getSite_traffic_scanmoveinstall_lastupdate_time());
	    						Date firstdate = sdf.parse(trafficDetail.getSite_traffic_scanmoveinstall_open_time());
	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
	    					    float diff = diffInMillies/(24*3600*1000);
	    					    trafficDetail.setSite_traffic_scanmoveinstall_duration(diff);
	    					}
	        			}
	        		}
	        		}catch(Exception ignore){}
        		}
    			
    			if (StringUtils.isNotBlank(lgsrv_id)){				        		
	        		final KeyValue[] params = { 
	        				new KeyValue("parent_task_id", lgsrv_id),       	            
	        		};
	        		String sasrv_id_list = null;
	        		try{
	        		EntityResult tempResult = TraceAndSnowService.getService().findTickets("FIND_SWPFA", params);
	        		for(Entity ticket: tempResult.getResult()){
	        			String status = ticket.get("status_label");
	        			if("cancelled".equalsIgnoreCase(status)){
	        				continue;
	        			}
	        			String swpfa_id = ticket.get("id");
	        			String title = ticket.get("title");
	        			if (StringUtils.isNotBlank(swpfa_id)){
    		        		final KeyValue[] params2 = { 
    		        				new KeyValue("parent_task_id", swpfa_id),
    		        				new KeyValue("subtype", "PlanVSInstall")
    		        		};
    		        		EntityResult tempResult2 = TraceAndSnowService.getService().findTickets("FIND_SITES", params2);
    		        		for(Entity ticket2: tempResult2.getResult()){
    		        			String status2 = ticket2.get("siteservice_status");
    		        			detail.setSite_planvsinstall_status(status2);
    		        			if("cancelled".equalsIgnoreCase(status2)){
    		        				continue;
    		        			}
    		        			site_id = ticket2.get("id");
    		        			detail.setSite_planvsinstall_id(toTime(ticket2.get("id")));
    		        			detail.setSite_planvsinstall_open_time(toTime(ticket2.get("create_timestamp")));
    		        			detail.setSite_planvsinstall_lastupdate_time(toTime(ticket2.get("actual_complete_time")));	
    		        			if(StringUtils.isBlank(ticket2.get("actual_complete_time"))){
    		        				detail.setSite_planvsinstall_lastupdate_time(toTime(ticket2.get("modified_timestamp")));
    		        			}
    		        			if(StringUtils.isNotBlank(detail.getSite_planvsinstall_lastupdate_time()) && StringUtils.isNotBlank(detail.getSite_planvsinstall_open_time())){
    	    						Date lastdate = sdf.parse(detail.getSite_planvsinstall_lastupdate_time());
    	    						Date firstdate = sdf.parse(detail.getSite_planvsinstall_open_time());
    	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
    	    					    float diff = diffInMillies/(24*3600*1000);
    	    					    detail.setSite_planvsinstall_duration(diff);
    	    					}
    		        		}
    	        		}
	        			if(title!=null && title.toLowerCase().indexOf("mgmt")>-1){		        				
	        				mgmtDetail.setSwpfa_mgmt_id(swpfa_id);
	        				mgmtDetail.setSwpfa_mgmt_status(status);
	        				mgmtDetail.setSwpfa_mgmt_open_time(toTime(ticket.get("Create Date")));
	        				mgmtDetail.setSwpfa_mgmt_lastupdate_time(toTime(ticket.get("actual_complete_time")));
		        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
		        				mgmtDetail.setSwpfa_mgmt_lastupdate_time(toTime(ticket.get("Modified Date")));
		        			}
		        			if(StringUtils.isNotBlank(mgmtDetail.getSwpfa_mgmt_lastupdate_time()) && StringUtils.isNotBlank(mgmtDetail.getSwpfa_mgmt_open_time())){
	    						Date lastdate = sdf.parse(mgmtDetail.getSwpfa_mgmt_lastupdate_time());
	    						Date firstdate = sdf.parse(mgmtDetail.getSwpfa_mgmt_open_time());
	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
	    					    float diff = diffInMillies/(24*3600*1000);
	    					    mgmtDetail.setSwpfa_mgmt_duration(diff);
	    					}
		        			if (StringUtils.isNotBlank(swpfa_id)){
				        		final KeyValue[] params2 = { 
				        				new KeyValue("parent_task_id", swpfa_id),       	            
				        		};
				        		try{
					        		EntityResult tempResult2 = TraceAndSnowService.getService().findTickets("FIND_NETWK_PPM", params2);
					        		for(Entity ticket1: tempResult2.getResult()){
					        			status = ticket1.get("status_label");
					        			if("cancelled".equalsIgnoreCase(status)){
					        				continue;
					        			}
					        			String id = ticket1.get("id");
					        			String subtype = ticket1.get("subtype");
					        			if(subtype!=null && subtype.toLowerCase().indexOf("pre-configure switch")<0){
					        				mgmtDetail.setNetwork_mgmt_post_id(id);
					        				mgmtDetail.setNetwork_mgmt_post_status(status);
					        				mgmtDetail.setNetwork_mgmt_post_open_time(toTime(ticket1.get("create_timestamp")));
					        				mgmtDetail.setNetwork_mgmt_post_lastupdate_time(toTime(ticket1.get("actual_complete_time")));
						        			if(StringUtils.isBlank(ticket1.get("actual_complete_time"))){
						        				mgmtDetail.setNetwork_mgmt_post_lastupdate_time(toTime(ticket1.get("modified_timestamp")));
						        			}
						        			if(StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_post_lastupdate_time()) && StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_post_open_time())){
					    						Date lastdate = sdf.parse(mgmtDetail.getNetwork_mgmt_post_lastupdate_time());
					    						Date firstdate = sdf.parse(mgmtDetail.getNetwork_mgmt_post_open_time());
					    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    					    float diff = diffInMillies/(24*3600*1000);
					    					    mgmtDetail.setNetwork_mgmt_post_duration(diff);
					    					}
					        			}else{
					        				mgmtDetail.setNetwork_mgmt_pre_id(id);
					        				mgmtDetail.setNetwork_mgmt_pre_status(status);
					        				mgmtDetail.setNetwork_mgmt_pre_open_time(toTime(ticket1.get("create_timestamp")));
					        				mgmtDetail.setNetwork_mgmt_pre_lastupdate_time(toTime(ticket1.get("actual_complete_time")));
						        			if(StringUtils.isBlank(ticket1.get("actual_complete_time"))){
						        				mgmtDetail.setNetwork_mgmt_pre_lastupdate_time(toTime(ticket1.get("modified_timestamp")));
						        			}
						        			if(StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_pre_lastupdate_time()) && StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_pre_open_time())){
					    						Date lastdate = sdf.parse(mgmtDetail.getNetwork_mgmt_pre_lastupdate_time());
					    						Date firstdate = sdf.parse(mgmtDetail.getNetwork_mgmt_pre_open_time());
					    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    					    float diff = diffInMillies/(24*3600*1000);
					    					    mgmtDetail.setNetwork_mgmt_pre_duration(diff);
					    					}
					        			}
					        		}
				        		}catch(Exception ignore){}
				        		
				        		
				        		
				        		KeyValue[] params3 = {
				        				new KeyValue("parent_task_id", swpfa_id),
				        				new KeyValue("rack_location", rack_id),
				        				new KeyValue("subtype", "Network Pre-cabling")
				        		};
				        		try{
				        			EntityResult tempResult3 = TraceAndSnowService.getService().findTickets("FIND_SITES", params3);
					        		for(Entity ticket2: tempResult3.getResult()){
					        			String status2 = ticket2.get("siteservice_status");		        								        			
					        			if("cancelled".equalsIgnoreCase(status2)){
					        				continue;
					        			}
					        			mgmtDetail.setSite_mgmt_precabling_status(status2);
				        				mgmtDetail.setSite_mgmt_precabling_id(toTime(ticket2.get("id")));
				        				mgmtDetail.setSite_mgmt_precabling_open_time(toTime(ticket2.get("create_timestamp")));
				        				mgmtDetail.setSite_mgmt_precabling_lastupdate_time(toTime(ticket2.get("actual_complete_time")));	
					        			if(StringUtils.isBlank(ticket2.get("actual_complete_time"))){
					        				mgmtDetail.setSite_mgmt_precabling_lastupdate_time(toTime(ticket2.get("modified_timestamp")));
					        			}
					        			if(StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_precabling_lastupdate_time()) && StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_precabling_open_time())){
				    						Date lastdate = sdf.parse(mgmtDetail.getSite_mgmt_precabling_lastupdate_time());
				    						Date firstdate = sdf.parse(mgmtDetail.getSite_mgmt_precabling_open_time());
				    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
				    					    float diff = diffInMillies/(24*3600*1000);
				    					    mgmtDetail.setSite_mgmt_precabling_duration(diff);
				    					}
				        			
					        		}
				        		}catch(Exception ignore){}
				        		
			        		}
	        			}else{
	        				trafficDetail.setSwpfa_traffic_id(swpfa_id);
	        				trafficDetail.setSwpfa_traffic_status(status);
	        				trafficDetail.setSwpfa_traffic_open_time(toTime(ticket.get("Create Date")));
	        				trafficDetail.setSwpfa_traffic_lastupdate_time(toTime(ticket.get("actual_complete_time")));
		        			if(StringUtils.isBlank(ticket.get("actual_complete_time"))){
		        				trafficDetail.setSwpfa_traffic_lastupdate_time(toTime(ticket.get("Modified Date")));
		        			}
		        			if(StringUtils.isNotBlank(trafficDetail.getSwpfa_traffic_lastupdate_time()) && StringUtils.isNotBlank(trafficDetail.getSwpfa_traffic_open_time())){
	    						Date lastdate = sdf.parse(trafficDetail.getSwpfa_traffic_lastupdate_time());
	    						Date firstdate = sdf.parse(trafficDetail.getSwpfa_traffic_open_time());
	    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
	    					    float diff = diffInMillies/(24*3600*1000);
	    					    trafficDetail.setSwpfa_traffic_duration(diff);
	    					}
		        			if (StringUtils.isNotBlank(swpfa_id)){
				        		final KeyValue[] params2 = { 
				        				new KeyValue("parent_task_id", swpfa_id),       	            
				        		};
				        		try{
					        		EntityResult tempResult2 = TraceAndSnowService.getService().findTickets("FIND_NETWK_PPM", params2);
					        		for(Entity ticket1: tempResult2.getResult()){
					        			status = ticket1.get("status_label");
					        			if("cancelled".equalsIgnoreCase(status)){
					        				continue;
					        			}
					        			String id = ticket1.get("id");
					        			String subtype = ticket1.get("subtype");
					        			if(subtype!=null && subtype.toLowerCase().indexOf("pre-configure switch")<0){
					        				trafficDetail.setNetwork_traffic_post_id(id);
					        				trafficDetail.setNetwork_traffic_post_status(status);
					        				trafficDetail.setNetwork_traffic_post_open_time(toTime(ticket1.get("create_timestamp")));
					        				trafficDetail.setNetwork_traffic_post_lastupdate_time(toTime(ticket1.get("actual_complete_time")));
						        			if(StringUtils.isBlank(ticket1.get("actual_complete_time"))){
						        				trafficDetail.setNetwork_traffic_post_lastupdate_time(toTime(ticket1.get("modified_timestamp")));
						        			}
						        			if(StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_post_lastupdate_time()) && StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_post_open_time())){
					    						Date lastdate = sdf.parse(trafficDetail.getNetwork_traffic_post_lastupdate_time());
					    						Date firstdate = sdf.parse(trafficDetail.getNetwork_traffic_post_open_time());
					    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    					    float diff = diffInMillies/(24*3600*1000);
					    					    trafficDetail.setNetwork_traffic_post_duration(diff);
					    					}
					        			}else{
					        				trafficDetail.setNetwork_traffic_pre_id(id);
					        				trafficDetail.setNetwork_traffic_pre_status(status);
					        				trafficDetail.setNetwork_traffic_pre_open_time(toTime(ticket1.get("create_timestamp")));
					        				trafficDetail.setNetwork_traffic_pre_lastupdate_time(toTime(ticket1.get("actual_complete_time")));
						        			if(StringUtils.isBlank(ticket1.get("actual_complete_time"))){
						        				trafficDetail.setNetwork_traffic_pre_lastupdate_time(toTime(ticket1.get("modified_timestamp")));
						        			}
						        			if(StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_pre_lastupdate_time()) && StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_pre_open_time())){
					    						Date lastdate = sdf.parse(trafficDetail.getNetwork_traffic_pre_lastupdate_time());
					    						Date firstdate = sdf.parse(trafficDetail.getNetwork_traffic_pre_open_time());
					    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    					    float diff = diffInMillies/(24*3600*1000);
					    					    trafficDetail.setNetwork_traffic_pre_duration(diff);
					    					}
					        			}
					        		}
				        		}catch(Exception ignore){}
				        		
				        		
				        		KeyValue[] params3 = {
				        				new KeyValue("parent_task_id", swpfa_id),
				        				new KeyValue("rack_location", rack_id),
				        				new KeyValue("subtype", "Network Pre-cabling")
				        		};
				        		try{
				        			EntityResult tempResult3 = TraceAndSnowService.getService().findTickets("FIND_SITES", params3);
					        		for(Entity ticket2: tempResult3.getResult()){
					        			String status2 = ticket2.get("siteservice_status");		        								        			
					        			if("cancelled".equalsIgnoreCase(status2)){
					        				continue;
					        			}
					        			trafficDetail.setSite_traffic_precabling_status(status2);
				        				trafficDetail.setSite_traffic_precabling_id(toTime(ticket2.get("id")));
				        				trafficDetail.setSite_traffic_precabling_open_time(toTime(ticket2.get("create_timestamp")));
				        				trafficDetail.setSite_traffic_precabling_lastupdate_time(toTime(ticket2.get("actual_complete_time")));	
					        			if(StringUtils.isBlank(ticket2.get("actual_complete_time"))){
					        				trafficDetail.setSite_traffic_precabling_lastupdate_time(toTime(ticket2.get("modified_timestamp")));
					        			}
					        			if(StringUtils.isNotBlank(trafficDetail.getSite_traffic_precabling_lastupdate_time()) && StringUtils.isNotBlank(trafficDetail.getSite_traffic_precabling_open_time())){
				    						Date lastdate = sdf.parse(trafficDetail.getSite_traffic_precabling_lastupdate_time());
				    						Date firstdate = sdf.parse(trafficDetail.getSite_traffic_precabling_open_time());
				    						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
				    					    float diff = diffInMillies/(24*3600*1000);
				    					    trafficDetail.setSite_traffic_precabling_duration(diff);
				    					}
				        			
					        		}
				        		}catch(Exception ignore){}
			        		}
	        			}
	        			
	        			if (StringUtils.isNotBlank(swpfa_id)){
			        		final KeyValue[] params5 = { 
			        				new KeyValue("parent_task_id", swpfa_id),       	            
			        		};
			        		EntityResult tempResult2 = TraceAndSnowService.getService().findTickets("FIND_SASRV", params5);
			        		
			        		for(Entity ticket1: tempResult2.getResult()){
			        			status = ticket1.get("sysadminservice_status");
			        			if("cancelled".equalsIgnoreCase(status)){
			        				continue;
			        			}
			        			String id = ticket1.get("id");
			        			detail.setSasrv_id_list(StringUtils.isBlank(detail.getSasrv_id_list())?id:detail.getSasrv_id_list()+","+id);
			        			String start = toTime(ticket1.get("create_timestamp"));
			        			String lastupdate = toTime(ticket1.get("actual_complete_time"));
			        			String pendingOn = ticket1.get("pending_on");
			        			detail.setSasrv_status_list(StringUtils.isBlank(detail.getSasrv_status_list())?(status+(StringUtils.isBlank(pendingOn)?"":("("+pendingOn+")"))):(detail.getSasrv_status_list()+","+status+(StringUtils.isBlank(pendingOn)?"":("("+pendingOn+")"))));
			        			if(StringUtils.isBlank(ticket1.get("actual_complete_time"))){
			        				lastupdate = toTime(ticket1.get("modified_timestamp"));
			        			}
			        			
			        			String laststart = detail.getSasrv_start_time();
		    			        if (StringUtils.isNotBlank(laststart)){
		    			        	Date lastdate = sdf.parse(laststart);
		    			        	if(lastdate.after(sdf.parse(start))){
		    			        		detail.setSasrv_start_time(start);
		    			        	}
		    			        }else{
		    			        	detail.setSasrv_start_time(start);
		    			        }
		    			        
		    			        String lastupdateTime = detail.getSasrv_lastupdate_time();
		    			        if (StringUtils.isNotBlank(lastupdateTime)){
		    			        	Date date = sdf.parse(lastupdateTime);
		    			        	if(date.before(sdf.parse(lastupdate))){
		    			        		detail.setSasrv_lastupdate_time(lastupdate);
		    			        	}
		    			        }else{
		    			        	detail.setSasrv_lastupdate_time(lastupdate);
		    			        }		    			        
			        		}			        		
		        		}
	        			
	        		}
	        		if(StringUtils.isNotBlank(detail.getSasrv_lastupdate_time()) && StringUtils.isNotBlank(detail.getSasrv_start_time())){
						Date lastdate = sdf.parse(detail.getSasrv_lastupdate_time());
						Date firstdate = sdf.parse(detail.getSasrv_start_time());
						float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    float diff = diffInMillies/(24*3600*1000);
					    detail.setSasrv_duration(diff);
					}
	        		}catch(Exception ignore){}
    			}
    			
    			if(("Complete".equalsIgnoreCase(detail.getSite_receive_status()) || "Resolved".equalsIgnoreCase(detail.getSite_receive_status())||"Closed".equalsIgnoreCase(detail.getSite_receive_status())) && StringUtils.isNotBlank(detail.getSite_receive_lastupdate_time())){
					detail.setRack_arrive_time(detail.getSite_receive_lastupdate_time());
				}else if( StringUtils.isBlank(detail.getSite_receive_status()) && ("Closed".equalsIgnoreCase(detail.getLgsrv_status())) && StringUtils.isNotBlank(detail.getLgsrv_lastupdate_time())){
					detail.setRack_arrive_time(detail.getLgsrv_lastupdate_time());
				}else{
					detail.setRack_arrive_time("n/a");
				}
    			
    			List<OnboardingRackDetail> list = OnboardingRackDetailAccess.getOnboardingRackDetails(rackId, null, null, false);
    			//start on job
    			//bootstrap				
    			float bootstraptotal = 0;
    			float bootstrapsuccess = 0;
				try{
					JobsResult result = JobsManager.getInstance().jobs(rackId, StatusDetailLevel.JOB_SUMMARY, null, null,
							null, null, null, null, BootstrapJob.class.getSimpleName(),null, null, null, true, null);
					List<JobStatus> jobs = new ArrayList<JobStatus>();
                    if(result!=null && result.getTotalNum()>0){
                    	jobs = result.getResult();
                    }
					if(list!=null && list.size()>0 && jobs!=null && list.get(0).getBootstrap_job_count()>jobs.size()){
						OnboardingRackDetail d = list.get(0);						
						detail.setBootstrap_job_count(d.getBootstrap_job_count());
						detail.setBootstrap_job_duration(d.getBootstrap_job_duration());
						detail.setBootstrap_job_first_start_time(d.getBootstrap_job_first_start_time());
						detail.setBootstrap_job_last_start_time(d.getBootstrap_job_last_start_time());
						detail.setBootstrap_job_success_rate(d.getBootstrap_job_success_rate());
													
					}else{
						for (JobStatus job : jobs) {
							ExecutionStatus status = job.getExecutionStatus();	
							if(status==ExecutionStatus.COMPLETED || status==ExecutionStatus.FAILED){
								Date newStartTime = job.getCreated().toGregorianCalendar().getTime();
								String rackarrivedate = detail.getRack_arrive_time();
		    					if (StringUtils.isNotBlank(rackarrivedate)){
		    			        	Date arrivedate = sdf.parse(rackarrivedate);
		    			        	if(arrivedate.after(newStartTime)){
		    			        		continue;
		    			        	}
		    			        }
								String firststart = detail.getBootstrap_job_first_start_time();
						        if (StringUtils.isNotBlank(firststart)){
						        	Date firstdate = sdf.parse(firststart);
						        	if(firstdate.after(newStartTime)){
						        		detail.setBootstrap_job_first_start_time(sdf.format(newStartTime));
						        	}
						        }else{
						        	detail.setBootstrap_job_first_start_time(sdf.format(newStartTime));
						        }
						        String laststart = detail.getBootstrap_job_last_start_time();
						        if (StringUtils.isNotBlank(laststart)){
						        	Date lastdate = sdf.parse(laststart);
						        	if(lastdate.before(newStartTime)){
						        		detail.setBootstrap_job_last_start_time(sdf.format(newStartTime));
						        	}
						        }else{
						        	detail.setBootstrap_job_last_start_time(sdf.format(newStartTime));
						        }
							}
							if(status==ExecutionStatus.COMPLETED){							
								bootstrapsuccess++;
								bootstraptotal++;						
							}else if(status==ExecutionStatus.FAILED){
								bootstraptotal++;
							}
						}	
						detail.setBootstrap_job_count((int)bootstraptotal);
						if(bootstraptotal>0){
							detail.setBootstrap_job_success_rate(bootstrapsuccess/bootstraptotal);
						}
						
						String firstbootstrapstart = detail.getBootstrap_job_first_start_time();
						String lastbootstrapstart = detail.getBootstrap_job_last_start_time();
						if(StringUtils.isNotBlank(firstbootstrapstart) && StringUtils.isNotBlank(lastbootstrapstart)){
							Date firstdate = sdf.parse(firstbootstrapstart);
							Date lastdate = sdf.parse(lastbootstrapstart);
							float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    float diff = diffInMillies/(24*3600*1000);
						    detail.setBootstrap_job_duration(diff);
						}
					}
					
				}catch(Exception ignore){}
				
				
    			//validaterack job
    			float validateracktotal = 0;
    			int validateracksuccess = 0;
    			float totalassets = 0;
    			int successassets = 0;
    			
    			try{
					JobsResult result = JobsManager.getInstance().jobs(rackId, StatusDetailLevel.JOB_SUMMARY, null, null,
							null, null, null, null, ValidateRackJob.class.getSimpleName(),null, null, null, true, null);
					List<JobStatus> jobs = new ArrayList<JobStatus>();
                    if(result!=null && result.getTotalNum()>0){
                    	jobs = result.getResult();
                    }
                       
					if(list!=null && list.size()>0 && jobs!=null && list.get(0).getValidaterack_job_count()>jobs.size()){
						OnboardingRackDetail d = list.get(0);					
						detail.setValidaterack_job_count(d.getValidaterack_job_count());
						detail.setValidaterack_job_duration(d.getValidaterack_job_duration());
						detail.setValidaterack_job_first_start_time(d.getValidaterack_job_first_start_time());
						detail.setValidaterack_job_last_start_time(d.getValidaterack_job_last_start_time());
						detail.setValidaterack_job_success_rate(d.getValidaterack_job_success_rate());																		
					}else{
					
						for (JobStatus job : jobs) {
							ExecutionStatus status = job.getExecutionStatus();	
							if(status==ExecutionStatus.COMPLETED || status==ExecutionStatus.FAILED){
		    						
		    					Date newStartTime = job.getCreated().toGregorianCalendar().getTime();
		    					String rackarrivedate = detail.getRack_arrive_time();
		    					if (StringUtils.isNotBlank(rackarrivedate)){
		    			        	Date arrivedate = sdf.parse(rackarrivedate);
		    			        	if(arrivedate.after(newStartTime)){
		    			        		continue;
		    			        	}
		    			        }
		    					
		    					String lastbootstrap = detail.getBootstrap_job_last_start_time();
		    					float successrate = detail.getBootstrap_job_success_rate();
		    					if (successrate>0 && StringUtils.isNotBlank(lastbootstrap)){
		    			        	Date bootstrapTime = sdf.parse(lastbootstrap);
		    			        	if(newStartTime.after(bootstrapTime)){
		    			        		continue;
		    			        	}
		    			        }
		    					
		    					net.sf.json.JSONObject jsonResult = net.sf.json.JSONObject.fromObject(job.getResult());
		    					totalassets = jsonResult.getJSONObject("details").getInt("totalTargets");
		    					successassets = jsonResult.getJSONObject("details").getInt("completedTargets");
		    					
		    			        String firststart = detail.getValidaterack_job_first_start_time();
		    			        if (StringUtils.isNotBlank(firststart)){
		    			        	Date firstdate = sdf.parse(firststart);
		    			        	if(firstdate.after(newStartTime)){
		    			        		detail.setValidaterack_job_first_start_time(sdf.format(newStartTime));
		    			        	}
		    			        }else{
		    			        	detail.setValidaterack_job_first_start_time(sdf.format(newStartTime));
		    			        }
		    			        String laststart = detail.getValidaterack_job_last_start_time();
		    			        if (StringUtils.isNotBlank(laststart)){
		    			        	Date lastdate = sdf.parse(laststart);
		    			        	if(lastdate.before(newStartTime)){
		    			        		detail.setValidaterack_job_last_start_time(sdf.format(newStartTime));
		    			        	}
		    			        }else{
		    			        	detail.setValidaterack_job_last_start_time(sdf.format(newStartTime));
		    			        }
							}
							if(status==ExecutionStatus.COMPLETED){
								if(totalassets>0 && successassets/totalassets>=0.9){
									validateracksuccess++;
									validateracktotal++;
								}else{
									validateracktotal++;
								}
							}else if(status==ExecutionStatus.FAILED){
								validateracktotal++;
							}
						}	
						detail.setValidaterack_job_count((int)validateracktotal);
						if(validateracktotal>0){
							detail.setValidaterack_job_success_rate(validateracksuccess/validateracktotal);
						}
						String firstvalidaterackstart = detail.getValidaterack_job_first_start_time();
						String lastvalidaterackstart = detail.getValidaterack_job_last_start_time();
						if(StringUtils.isNotBlank(firstvalidaterackstart) && StringUtils.isNotBlank(lastvalidaterackstart)){
							Date firstdate = sdf.parse(firstvalidaterackstart);
							Date lastdate = sdf.parse(lastvalidaterackstart);
							float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    float diff = diffInMillies/(24*3600*1000);
						    detail.setValidaterack_job_duration(diff);
						}
					}
    			}catch(Exception ignore){}
				
				
				
				
				//cofigtor
    			String configTorErrorMessage = null;
    			float mgmttotal = 0;
    			float traffictotal = 0;
    			int mgmtsuccess = 0;
    			int trafficsuccess = 0;
    			HashMap <String,OnboardingRackDetailMgmt> mgmtMap = OnboardingRackDetailAccess.getOnboardingRackDetailsMgmt(rackId);
    			HashMap <String,OnboardingRackDetailTraffic> trafficMap = OnboardingRackDetailAccess.getOnboardingRackDetailsTraffic(rackId);
    			try{
	    			JobsResult result = JobsManager.getInstance().jobs(rackId, StatusDetailLevel.JOB_SUMMARY, null, null,
							null, null, null, null, ConfigureTORsJob.class.getSimpleName(),null, null, null, true, null);
					List<JobStatus> jobs = new ArrayList<JobStatus>();
                    if(result!=null && result.getTotalNum()>0){
                    	jobs = result.getResult();
                    }
                    
	    			int mgmtCount = 0;
	    			if(mgmtMap!=null && mgmtMap.get(rackId)!=null && mgmtMap.get(rackId).getConfigtor_mgmt_job_count()>0){
	    				mgmtCount+=mgmtMap.get(rackId).getConfigtor_mgmt_job_count();
	    			}	
	    			int trafficCount = 0;
	    			if(trafficMap!=null && trafficMap.get(rackId)!=null && trafficMap.get(rackId).getConfigtor_traffic_job_count()>0){
	    				trafficCount+=trafficMap.get(rackId).getConfigtor_traffic_job_count();
	    			}
	    			
	    			if(jobs!=null && (mgmtCount+trafficCount)>jobs.size()){
	    				if(mgmtCount>0){
	    					mgmtDetail.setConfigtor_mgmt_job_count(mgmtMap.get(rackId).getConfigtor_mgmt_job_count());
	    					mgmtDetail.setConfigtor_mgmt_job_duration(mgmtMap.get(rackId).getConfigtor_mgmt_job_duration());
	    					mgmtDetail.setConfigtor_mgmt_job_first_start_time(mgmtMap.get(rackId).getConfigtor_mgmt_job_first_start_time());
	    					mgmtDetail.setConfigtor_mgmt_job_last_start_time(mgmtMap.get(rackId).getConfigtor_mgmt_job_last_start_time());
	    					mgmtDetail.setConfigtor_mgmt_job_success_rate(mgmtMap.get(rackId).getConfigtor_mgmt_job_success_rate());
	    						    					
	    				}	    				
	    				if(trafficCount>0){
	    					trafficDetail.setConfigtor_traffic_job_count(trafficMap.get(rackId).getConfigtor_traffic_job_count());
	    					trafficDetail.setConfigtor_traffic_job_duration(trafficMap.get(rackId).getConfigtor_traffic_job_duration());
	    					trafficDetail.setConfigtor_traffic_job_first_start_time(trafficMap.get(rackId).getConfigtor_traffic_job_first_start_time());
	    					trafficDetail.setConfigtor_traffic_job_last_start_time(trafficMap.get(rackId).getConfigtor_traffic_job_last_start_time());
	    					trafficDetail.setConfigtor_traffic_job_success_rate(trafficMap.get(rackId).getConfigtor_traffic_job_success_rate());
	    						    					
	    				}
													
					}else{
						for (JobStatus job : jobs) {
							ExecutionStatus status = job.getExecutionStatus();	
							if(status==ExecutionStatus.COMPLETED || status==ExecutionStatus.FAILED){
		    					Date newStartTime = job.getCreated().toGregorianCalendar().getTime();
		    					String rackarrivedate = detail.getRack_arrive_time();
		    					if (StringUtils.isNotBlank(rackarrivedate)){
		    			        	Date arrivedate = sdf.parse(rackarrivedate);
		    			        	if(arrivedate.after(newStartTime)){
		    			        		continue;
		    			        	}
		    			        }
		    					String lastbootstrap = detail.getBootstrap_job_last_start_time();
		    					float successrate = detail.getBootstrap_job_success_rate();
		    					if (successrate>0 && StringUtils.isNotBlank(lastbootstrap)){
		    			        	Date bootstrapTime = sdf.parse(lastbootstrap);
		    			        	if(newStartTime.after(bootstrapTime)){
		    			        		continue;
		    			        	}
		    			        }
		    					net.sf.json.JSONObject jsonInput = net.sf.json.JSONObject.fromObject(job.getResult()).getJSONObject("input");
		    					String ticketId = jsonInput.getString("ticketId");
		    					
		    					if(status==ExecutionStatus.FAILED){
		    						String msg = job.getStatusMessage()+"@"+job.getCreated();
		    						String jobId = job.getJobId().getId();
			    					JobStatus j = JobsManager.getInstance().details(jobId, 
			    							SchedulerManager.StatusDetailLevel.ALL, 0, 0);
			    					if(j!=null && j.getTaskStatus()!=null){
			    						for(int i=0;i<j.getTaskStatus().size();i++){
			    							TaskStatus taskStatus = j.getTaskStatus().get(i);
			    							if(taskStatus!=null && taskStatus.getExecutionStatus()==ExecutionStatus.FAILED && taskStatus.getStatusUpdate()!=null && taskStatus.getStatusUpdate().size()>0){
			    								if(StringUtils.isBlank(msg)){
			    									msg = taskStatus.getStatusUpdate().get(taskStatus.getStatusUpdate().size()-1).getStatusMessage();
			    								}else{
			    									msg += "\r\n"+taskStatus.getStatusUpdate().get(taskStatus.getStatusUpdate().size()-1).getStatusMessage();
			    								}
			    							}
			    						}
			    					}
			    					
		    						
			    					if(StringUtils.isNotBlank(msg)){
			    						if(configTorErrorMessage==null){
			    							configTorErrorMessage = msg;
			    						}else{
			    							configTorErrorMessage += "\r\n"+msg;
			    						}
			    					}
		    					}
		    					
		    					
		    					
		    					final KeyValue[] params2 = { 
				        				new KeyValue("task_id", ticketId),       	            
				        		};
				        		EntityResult tempResult2 = TraceAndSnowService.getService().findTickets("FIND_NETWK_PPM", params2);
				        		for(Entity ticket1: tempResult2.getResult()){
				        			String title = ticket1.get("title");
				        			if(title!=null && title.toLowerCase().indexOf("mgmt")>-1){
				        				String firststart = mgmtDetail.getConfigtor_mgmt_job_first_start_time();
				    			        if (StringUtils.isNotBlank(firststart)){
				    			        	Date firstdate = sdf.parse(firststart);
				    			        	if(firstdate.after(newStartTime)){
				    			        		mgmtDetail.setConfigtor_mgmt_job_first_start_time(sdf.format(newStartTime));
				    			        	}
				    			        }else{
				    			        	mgmtDetail.setConfigtor_mgmt_job_first_start_time(sdf.format(newStartTime));
				    			        }
				    			        String laststart = mgmtDetail.getConfigtor_mgmt_job_last_start_time();
				    			        if (StringUtils.isNotBlank(laststart)){
				    			        	Date lastdate = sdf.parse(laststart);
				    			        	if(lastdate.before(newStartTime)){
				    			        		mgmtDetail.setConfigtor_mgmt_job_last_start_time(sdf.format(newStartTime));
				    			        	}
				    			        }else{
				    			        	mgmtDetail.setConfigtor_mgmt_job_last_start_time(sdf.format(newStartTime));
				    			        }
				    			        if(status==ExecutionStatus.COMPLETED){
				    						mgmtsuccess++;
				    						mgmttotal++;
				    					}else if(status==ExecutionStatus.FAILED){
				    						mgmttotal++;
				    					}
				        			}else{
				        				String firststart = trafficDetail.getConfigtor_traffic_job_first_start_time();
				    			        if (StringUtils.isNotBlank(firststart)){
				    			        	Date firstdate = sdf.parse(firststart);
				    			        	if(firstdate.after(newStartTime)){
				    			        		trafficDetail.setConfigtor_traffic_job_first_start_time(sdf.format(newStartTime));
				    			        	}
				    			        }else{
				    			        	trafficDetail.setConfigtor_traffic_job_first_start_time(sdf.format(newStartTime));
				    			        }
				    			        String laststart = trafficDetail.getConfigtor_traffic_job_last_start_time();
				    			        if (StringUtils.isNotBlank(laststart)){
				    			        	Date lastdate = sdf.parse(laststart);
				    			        	if(lastdate.before(newStartTime)){
				    			        		trafficDetail.setConfigtor_traffic_job_last_start_time(sdf.format(newStartTime));
				    			        	}
				    			        }else{
				    			        	trafficDetail.setConfigtor_traffic_job_last_start_time(sdf.format(newStartTime));
				    			        }
				    			        if(status==ExecutionStatus.COMPLETED){
				    						trafficsuccess++;
				    						traffictotal++;
				    					}else if(status==ExecutionStatus.FAILED){
				    						traffictotal++;
				    					}
				        			}
				        		}
		    			        
							}
							
						}	
						mgmtDetail.setConfigtor_mgmt_job_count((int)mgmttotal);
						if(mgmttotal>0){
							mgmtDetail.setConfigtor_mgmt_job_success_rate(mgmtsuccess/mgmttotal);
						}				
						String firststart = mgmtDetail.getConfigtor_mgmt_job_first_start_time();
						String laststart = mgmtDetail.getConfigtor_mgmt_job_last_start_time();
						if(StringUtils.isNotBlank(firststart) && StringUtils.isNotBlank(laststart)){
							Date firstdate = sdf.parse(firststart);
							Date lastdate = sdf.parse(laststart);
							float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    float diff = diffInMillies/(24*3600*1000);
						    mgmtDetail.setConfigtor_mgmt_job_duration(diff);
						}
						
						
						trafficDetail.setConfigtor_traffic_job_count((int)traffictotal);
						if(traffictotal>0){
							trafficDetail.setConfigtor_traffic_job_success_rate(trafficsuccess/traffictotal);
						}				
						firststart = trafficDetail.getConfigtor_traffic_job_first_start_time();
						laststart = trafficDetail.getConfigtor_traffic_job_last_start_time();
						if(StringUtils.isNotBlank(firststart) && StringUtils.isNotBlank(laststart)){
							Date firstdate = sdf.parse(firststart);
							Date lastdate = sdf.parse(laststart);
							float diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    float diff = diffInMillies/(24*3600*1000);
						    trafficDetail.setConfigtor_traffic_job_duration(diff);
						}
					}
    			
    			}catch(Exception ignore){}
    			
    			
				
					
				
	            boolean alertDetected = false;
	            String alertStage = null;
				if(detail.getBootstrap_job_success_rate()>0 || (detail.getBootstrap_job_count()==0 && "Complete".equalsIgnoreCase(detail.getRqsvr_status()))){
					if(StringUtils.isBlank(trafficDetail.getSwpfa_traffic_id()) && StringUtils.isBlank(mgmtDetail.getSwpfa_mgmt_id())){
						detail.setOverall_status("Cancelled");
					}else{
						detail.setOverall_status("Completed");
					}
				}else{
					String status = "In Progress";
					if(StringUtils.isNotBlank(detail.getRqsvr_status())){
						status = "RQSVR Opened";
					};
					
					if(StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_pre_status()) || StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_pre_status())){
						if(!"n/a".equalsIgnoreCase(detail.getRack_arrive_time())){
							status = "Received (Network Preconfigure Open/In Progress)";
						}else{
							status = "Wait for receive (Network Preconfigure Open/In Progress)";
						}
					};
												
					if((status.indexOf("Preconfigure")>-1)  && (StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_precabling_status()) 
							|| StringUtils.isNotBlank(trafficDetail.getSite_traffic_precabling_status())) 
						&& (StringUtils.isBlank(mgmtDetail.getNetwork_mgmt_pre_status()) || "Resolved".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status()) 
							|| "Closed".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status())) 
						&& (StringUtils.isBlank(trafficDetail.getNetwork_traffic_pre_status()) || "Resolved".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status()) 
							|| "Closed".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status()))){
						if(!"n/a".equalsIgnoreCase(detail.getRack_arrive_time())){	
							status = "Received (Network Precabling Open/In Progress)";
						}else{
							status = "Wait for receive (Network Precabling Open/In Progress)";
						}						
					};
					
					if((status.indexOf("Precabling")>-1 || status.indexOf("Preconfigure")>-1) 
						&& (StringUtils.isBlank(mgmtDetail.getSite_mgmt_precabling_status()) || "Resolved".equalsIgnoreCase(mgmtDetail.getSite_mgmt_precabling_status()) 
							|| "Closed".equalsIgnoreCase(mgmtDetail.getSite_mgmt_precabling_status())) 
						&& (StringUtils.isBlank(trafficDetail.getSite_traffic_precabling_status()) || "Resolved".equalsIgnoreCase(trafficDetail.getSite_traffic_precabling_status()) 
							|| "Closed".equalsIgnoreCase(trafficDetail.getSite_traffic_precabling_status()))
						&& (StringUtils.isBlank(mgmtDetail.getNetwork_mgmt_pre_status()) || "Resolved".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status()) 
							|| "Closed".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status())) 
						&& (StringUtils.isBlank(trafficDetail.getNetwork_traffic_pre_status()) || "Resolved".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status()) 
							|| "Closed".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status()))){
						if(!"n/a".equalsIgnoreCase(detail.getRack_arrive_time())){
							status = "ScanMoveInstalling";
						}else{
							status = "Wait for receive (Network Preconfigure/Precabling Done)";
						}						
					};
																	
					if("ScanMoveInstalling".equalsIgnoreCase(status) && (StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_scanmoveinstall_status()) 
							|| StringUtils.isNotBlank(trafficDetail.getSite_traffic_scanmoveinstall_status())) && (StringUtils.isNotBlank(detail.getSite_planvsinstall_status()))
						&& (StringUtils.isBlank(mgmtDetail.getSite_mgmt_scanmoveinstall_status()) || "Resolved".equalsIgnoreCase(mgmtDetail.getSite_mgmt_scanmoveinstall_status()) 
							|| "Closed".equalsIgnoreCase(mgmtDetail.getSite_mgmt_scanmoveinstall_status())) 
						&& (StringUtils.isBlank(trafficDetail.getSite_traffic_scanmoveinstall_status()) || "Resolved".equalsIgnoreCase(trafficDetail.getSite_traffic_scanmoveinstall_status()) 
							|| "Closed".equalsIgnoreCase(trafficDetail.getSite_traffic_scanmoveinstall_status()))){
						status = "PlanVsInstalling";
					};
					
					if(mgmtDetail.getConfigtor_mgmt_job_count()>0 || trafficDetail.getConfigtor_traffic_job_count()>0){
						status = "Configuring Tor";
					};
											
					if(detail.getValidaterack_job_count()>0){
						status = "Reparo Rack Validating";
					}
					if(detail.getBootstrap_job_count()>0){
						status = "Reparo Bootstrapping";
					}
					detail.setOverall_status(status);
				}
				try{
					detail.setOosla_status("false");				
					if(StringUtils.isNotBlank(detail.getRack_arrive_time()) && !"n/a".equalsIgnoreCase(detail.getRack_arrive_time())){
						Date arrive = sdf.parse(detail.getRack_arrive_time());
						
						if(!"Completed".equalsIgnoreCase(detail.getOverall_status())){
							if("Cancelled".equalsIgnoreCase(detail.getOverall_status())){
								detail.setOosla_status("false");	
							}else{
								Date now = new Date();
								if(now.getTime()<arrive.getTime()+5*24*3600*1000L){
									detail.setOosla_status("false");	
								}else{
									detail.setOosla_status("true");	
								}
							}
						}else{
							Date complete = null;
							if(StringUtils.isNotBlank(detail.getBootstrap_job_last_start_time()) && !"n/a".equalsIgnoreCase(detail.getBootstrap_job_last_start_time())){
								complete = sdf.parse(detail.getBootstrap_job_last_start_time());
							}else if(StringUtils.isNotBlank(detail.getRqsvr_lastupdate_time()) && !"n/a".equalsIgnoreCase(detail.getRqsvr_lastupdate_time())){
								complete = sdf.parse(detail.getRqsvr_lastupdate_time());
							}
							if(complete!=null){							
								if(complete.getTime()<arrive.getTime()+5*24*3600*1000L){
									detail.setOosla_status("false");
								}else{
									detail.setOosla_status("true");
								}
							}
						
						}
					}else{
						detail.setOosla_status("false");
					}
				}catch(Exception ignore){}
				
				try{
					if("true".equalsIgnoreCase(PaasContext.getProperty("eo.auto.jiraticketing", "true")) && "true".equalsIgnoreCase(detail.getOosla_status())){
						String ticketId = null;
						JiraClient jclient = JiraClient.getJiraClient();    	
						EntityResult tickets = jclient.findTicketsWithKeywordAndLabel(JiraClient.TYPES.CLCM, rackId, "EO-OOSLA");
						if(null == tickets || null == tickets.getResult() || tickets.getTotalNum() == 0){
							if(!"Completed".equalsIgnoreCase(detail.getOverall_status())){
								ticketId = jclient.createRackOnboardingOOSLATicket(JiraClient.TYPES.CLCM, rackId);
							}
						}else{						
				        	List<Entity>  tList = tickets.getResult();
				        	for(Entity t : tList){
				        		ticketId = t.get("jira_id");
				        		String status = t.get("status");
				        		if("Closed".equalsIgnoreCase(status)||"Resolved".equalsIgnoreCase(status)){
				        			ticketId = "<del>"+ticketId+"</del>";
				        		}
				        	}
						}
						detail.setOosla_ticket(ticketId);
					}
				}catch(Exception ignore){}
				
				
				
				if(!"n/a".equalsIgnoreCase(detail.getRack_arrive_time())){
					String arrive_time = detail.getRack_arrive_time();
					String now = sdf.format(new Date());
					
					//set preconfig_duration_after_receive
					String ticket_status = mgmtDetail.getNetwork_mgmt_pre_status();
					String close_time1 = null;
					if("Complete".equalsIgnoreCase(ticket_status) || "Resolved".equalsIgnoreCase(ticket_status)||"Closed".equalsIgnoreCase(ticket_status)){
						close_time1 = mgmtDetail.getNetwork_mgmt_pre_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status)){
						close_time1 = now;
					}
												
					String ticket_status2 = trafficDetail.getNetwork_traffic_pre_status();
					String close_time2 = null;
					if("Complete".equalsIgnoreCase(ticket_status2) || "Resolved".equalsIgnoreCase(ticket_status2)||"Closed".equalsIgnoreCase(ticket_status2)){								
						close_time2 = trafficDetail.getNetwork_traffic_pre_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status2)){
						close_time2 = now;
					}
					
					
					
					String max_time = maxDate(close_time1, close_time2);
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);						
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate);					    
					    if(diff<0){
					    	diff=0;
					    }
						detail.setPreconfig_duration_after_receive(diff);
						
					}
					
					
					//set precabling_duration_after_receive
					
					
					String ticket_status3 = trafficDetail.getSite_traffic_precabling_status();
					String close_time3 = null;
					if("Complete".equalsIgnoreCase(ticket_status3) || "Resolved".equalsIgnoreCase(ticket_status3)||"Closed".equalsIgnoreCase(ticket_status3)){								
						close_time3 = trafficDetail.getSite_traffic_precabling_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status3)){
						close_time3 = now;
					}
					
					String ticket_status4 = mgmtDetail.getSite_mgmt_precabling_status();
					String close_time4 = null;
					if("Complete".equalsIgnoreCase(ticket_status4) || "Resolved".equalsIgnoreCase(ticket_status4)||"Closed".equalsIgnoreCase(ticket_status4)){								
						close_time4 = mgmtDetail.getSite_mgmt_precabling_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status4)){
						close_time4 = now;
					}
					
					max_time = maxDate(close_time3, close_time4);
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate)-(detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive());
					    if(diff<0){
					    	diff=0;
					    }
						detail.setPrecabling_duration_after_receive(diff);
						
					}
					
					
					
					//set scanmoveinstall_duration_after_receive
					ticket_status = mgmtDetail.getSite_mgmt_scanmoveinstall_status();
					close_time1 = null;
					if("Complete".equalsIgnoreCase(ticket_status) || "Resolved".equalsIgnoreCase(ticket_status)||"Closed".equalsIgnoreCase(ticket_status)){
						close_time1 = mgmtDetail.getSite_mgmt_scanmoveinstall_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status)){
						close_time1 = now;
					}
												
					ticket_status2 = trafficDetail.getSite_traffic_scanmoveinstall_status();
					close_time2 = null;
					if("Complete".equalsIgnoreCase(ticket_status2) || "Resolved".equalsIgnoreCase(ticket_status2)||"Closed".equalsIgnoreCase(ticket_status2)){								
						close_time2 = trafficDetail.getSite_traffic_scanmoveinstall_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status2)){
						close_time2 = now;
					}							
					
					max_time = maxDate(close_time1, close_time2);
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate) - (detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive()) - (detail.getPrecabling_duration_after_receive()<0?0:detail.getPrecabling_duration_after_receive());
					    if(diff<0){
					    	diff=0;
					    }
					    
						detail.setScanmoveinstall_duration_after_receive(diff);								
					}
					
					
					//set planvsinstall_duration_after_receive
					ticket_status = detail.getSite_planvsinstall_status();
					close_time1 = null;
					if("Complete".equalsIgnoreCase(ticket_status) || "Resolved".equalsIgnoreCase(ticket_status)||"Closed".equalsIgnoreCase(ticket_status)){
						close_time1 = detail.getSite_planvsinstall_lastupdate_time();
					}else if (StringUtils.isNotBlank(ticket_status)){
						close_time1 = now;
					}
					
					max_time = close_time1;
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate) - (detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive()) - (detail.getPrecabling_duration_after_receive()<0?0:detail.getPrecabling_duration_after_receive()) - (detail.getScanmoveinstall_duration_after_receive()<0?0:detail.getScanmoveinstall_duration_after_receive());
					    if(diff<0){
					    	diff=0;
					    }
					    
						detail.setPlanvsinstall_duration_after_receive(diff);								
					}
					
					
					
					
					//set configtor_duration_after_receive
					String old_max_time = max_time;
					int job_count = mgmtDetail.getConfigtor_mgmt_job_count();
					close_time1 = null;
					if(job_count>0){
						close_time1 = mgmtDetail.getConfigtor_mgmt_job_last_start_time();
					}							
												
					job_count = trafficDetail.getConfigtor_traffic_job_count();
					close_time2 = null;
					if(job_count>0){
						close_time2 = trafficDetail.getConfigtor_traffic_job_last_start_time();
					}							
					
					max_time = maxDate(close_time1, close_time2);
					if(max_time!=null && detail.getValidaterack_job_count()==0&&detail.getBootstrap_job_count()==0){
						if((mgmtDetail.getConfigtor_mgmt_job_success_rate()>0||mgmtDetail.getConfigtor_mgmt_job_count()==0) && 
							(trafficDetail.getConfigtor_traffic_job_success_rate()>0||trafficDetail.getConfigtor_traffic_job_count()==0)){
							Date startDate = sdf.parse(max_time);
							Date endDate = sdf.parse(now);
							float diffInMillies = Math.abs(endDate.getTime() - startDate.getTime());
						    float diff = diffInMillies/(24*3600*1000);
						    if(diff>0.5){
						    	alertDetected = true;
						    	alertStage= "Reparo Rack Validating";
						    }
						}else{
							max_time=now;
						}
					}else if(max_time!=null){
						String max_time2 = detail.getValidaterack_job_first_start_time();
						if(max_time2==null){
							max_time2=detail.getBootstrap_job_first_start_time();
						}
						max_time = maxDate(max_time, max_time2);
					}else if(detail.getValidaterack_job_count()==0&&detail.getBootstrap_job_count()==0){
						Date startDate = sdf.parse(old_max_time);
						Date endDate = sdf.parse(now);
						float diffInMillies = Math.abs(endDate.getTime() - startDate.getTime());
					    float diff = diffInMillies/(24*3600*1000);
						if(diff>0.5){
							alertDetected = true;
					    	alertStage= "Configuring Tor";
						}
					}
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate) - (detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive()) - (detail.getPrecabling_duration_after_receive()<0?0:detail.getPrecabling_duration_after_receive()) - (detail.getScanmoveinstall_duration_after_receive()<0?0:detail.getScanmoveinstall_duration_after_receive()) - (detail.getPlanvsinstall_duration_after_receive()<0?0:detail.getPlanvsinstall_duration_after_receive());
					    if(diff<0){
					    	diff=0;
					    }
					    
						detail.setConfigtor_duration_after_receive(diff);								
					}
					
					
					//set validaterack_duration_after_receive
					job_count = detail.getValidaterack_job_count();
					close_time1 = null;
					if(job_count>0){
						close_time1 = detail.getValidaterack_job_last_start_time();
					}
					max_time = close_time1;
					if(max_time!=null && detail.getBootstrap_job_count()==0){
						max_time=now;
					}else if(max_time!=null){
						max_time=maxDate(max_time,detail.getBootstrap_job_first_start_time());
					}
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate) - (detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive()) - (detail.getPrecabling_duration_after_receive()<0?0:detail.getPrecabling_duration_after_receive()) - (detail.getScanmoveinstall_duration_after_receive()<0?0:detail.getScanmoveinstall_duration_after_receive()) - (detail.getPlanvsinstall_duration_after_receive()<0?0:detail.getPlanvsinstall_duration_after_receive()) - (detail.getConfigtor_duration_after_receive()<0?0:detail.getConfigtor_duration_after_receive());
					    if(diff<0){
					    	diff=0;
					    }
					    
						detail.setValidaterack_duration_after_receive(diff);								
					}
					
					
					
					//set bootstrap_duration_after_receive
					old_max_time = max_time;
					job_count = detail.getBootstrap_job_count();
					close_time1 = null;
					if(job_count>0){
						close_time1 = detail.getBootstrap_job_last_start_time();
					}
					max_time = close_time1;
					if(max_time!=null && detail.getBootstrap_job_success_rate()<=0){
						max_time=now;
					}
					if(max_time!=null){								
						Date firstdate = sdf.parse(arrive_time);
						Date lastdate = sdf.parse(max_time);
						//float diffInMillies = lastdate.getTime() - firstdate.getTime();
						float diff = getWorkingDaysBetweenTwoDates(firstdate, lastdate) - (detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive()) - (detail.getPrecabling_duration_after_receive()<0?0:detail.getPrecabling_duration_after_receive()) - (detail.getScanmoveinstall_duration_after_receive()<0?0:detail.getScanmoveinstall_duration_after_receive()) - (detail.getPlanvsinstall_duration_after_receive()<0?0:detail.getPlanvsinstall_duration_after_receive()) - (detail.getConfigtor_duration_after_receive()<0?0:detail.getConfigtor_duration_after_receive())- (detail.getValidaterack_duration_after_receive()<0?0:detail.getValidaterack_duration_after_receive());
					    if(diff<0){
					    	diff=0;
					    }					    
						detail.setBootstrap_duration_after_receive(diff);								
					}else{
						Date startDate = sdf.parse(old_max_time);
						Date endDate = sdf.parse(now);
						float diffInMillies = Math.abs(endDate.getTime() - startDate.getTime());
					    float diff = diffInMillies/(24*3600*1000);
						if(diff>0.5){
							alertDetected = true;
					    	alertStage= "Reparo Bootstrapping";
						}
					}
					
					
					detail.setOnboarding_duration_after_receive(
						 (detail.getPreconfig_duration_after_receive()<0?0:detail.getPreconfig_duration_after_receive())
						+(detail.getPrecabling_duration_after_receive()<0?0:detail.getPrecabling_duration_after_receive())
						+(detail.getScanmoveinstall_duration_after_receive()<0?0:detail.getScanmoveinstall_duration_after_receive())
						+(detail.getPlanvsinstall_duration_after_receive()<0?0:detail.getPlanvsinstall_duration_after_receive())
						+(detail.getConfigtor_duration_after_receive()<0?0:detail.getConfigtor_duration_after_receive())
						+(detail.getValidaterack_duration_after_receive()<0?0:detail.getValidaterack_duration_after_receive())
						+(detail.getBootstrap_duration_after_receive()<0?0:detail.getBootstrap_duration_after_receive())
					);
					
					
					try{
						String alertedStage = null;
						if(list!=null && list.size()>0){
							OnboardingRackDetail d = list.get(0);						
							alertedStage = d.getAlert_stage();
						}
						boolean enableAlert = PaasContext.getBooleanProperty("rack.onboard.alert.enable", false);
						
						if(alertStage!=null){
							if(alertStage.equalsIgnoreCase(alertedStage)){
								enableAlert = false;
							}else{
								detail.setAlert_stage(alertStage);
							}
						}
						
						if(enableAlert && alertDetected){
							EmailClient client = EmailClient.getInstance();
				            client.sentInternalText("Reparo Rack Onboarding Delay Alert", 
				            		"Alert: Rack "+rackId+" has been stuck in "+alertStage+" for more than 12 hours and no following up job triggered detected. Please find more details on https://reparo.stratus.ebay.com/reparo/racks/onboardingracks", PaasContext.getProperty("rack.onboard.alert.email"));
						}
					}catch(Exception ignore){}
					
					
					String message = null;
					String messagepreconfig = null;
					String messageprecab = null;
					String messagesmi = null;
					String messagepvi = null;
					String messageconfigtor = null;
					String messagesasrv = null;
					if(detail.getPreconfig_duration_after_receive()>0){
							if (!(StringUtils.isBlank(mgmtDetail.getNetwork_mgmt_pre_status()))){
								messagepreconfig = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(mgmtDetail.getNetwork_mgmt_pre_id());
							}
							
							if (!(StringUtils.isBlank(trafficDetail.getNetwork_traffic_pre_status()))){
								if(messagepreconfig==null){
									messagepreconfig = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getNetwork_traffic_pre_id());
								}else{
									String msg = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getNetwork_traffic_pre_id()); 
									messagepreconfig += msg==null?"":("\r\n\r\n"+msg);
								}
							}
							if(messagepreconfig!=null){
								message = ">>>preconfig tickets comments:\r\n"+messagepreconfig;								
							}
							
					}
					
					if(detail.getPrecabling_duration_after_receive()>0){
						if (!(StringUtils.isBlank(mgmtDetail.getSite_mgmt_precabling_status()))){
							messageprecab = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(mgmtDetail.getSite_mgmt_precabling_id());
						}
						
						if (!(StringUtils.isBlank(trafficDetail.getSite_traffic_precabling_status()))){
							if(messageprecab==null){
								messageprecab = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getSite_traffic_precabling_id());
							}else{
								String msg = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getSite_traffic_precabling_id());
								messageprecab += msg==null?"":(". "+msg);
							}
						}
						if(messageprecab!=null){
							if(message==null){
								message = ">>>precabling tickets comments:\r\n"+messageprecab;
							}else{
								message += "\r\n\r\n>>>precabling tickets comments:\r\n"+messageprecab;
							}
						}
						
					}
					
					if(detail.getScanmoveinstall_duration_after_receive()>4){
						if (!(StringUtils.isBlank(mgmtDetail.getSite_mgmt_scanmoveinstall_status()))){
							messagesmi = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(mgmtDetail.getSite_mgmt_scanmoveinstall_id());
						}
						
						if (!(StringUtils.isBlank(trafficDetail.getSite_traffic_scanmoveinstall_status()))){
							if(messagesmi==null){
								messagesmi = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getSite_traffic_scanmoveinstall_id());
							}else{
								String msg = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getSite_traffic_scanmoveinstall_id());
								messagesmi += msg==null?"":(". "+msg);
							}
						}
						if(messagesmi!=null){
							if(message==null){
								message = ">>>scanmoveinstall tickets comments:\r\n"+messagesmi;
							}else{
								message += "\r\n\r\n>>>scanmoveinstall tickets comments:\r\n"+messagesmi;
							}
						}
						
					}
					
					if(detail.getPlanvsinstall_duration_after_receive()>1){
						messagepvi = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(detail.getSite_planvsinstall_id());
						if(messagepvi!=null){
							if(message==null){
								message = ">>>planvsinstall tickets comments:\r\n"+messagepvi;
							}else{
								message += "\r\n\r\n>>>planvsinstall tickets comments:\r\n"+messagepvi;
							}
						}
					}
					
					if(detail.getConfigtor_duration_after_receive()>0.5){
						if (!(StringUtils.isBlank(mgmtDetail.getNetwork_mgmt_post_status()))){
							messageconfigtor = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(mgmtDetail.getNetwork_mgmt_post_id());
						}
						
						if (!(StringUtils.isBlank(trafficDetail.getNetwork_traffic_post_status()))){
							if(messageconfigtor==null){
								messageconfigtor = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getNetwork_traffic_post_id());
							}else{
								String msg = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(trafficDetail.getNetwork_traffic_post_id());
								messageconfigtor += msg==null?"":(". "+msg);
							}
						}	
						if(messageconfigtor!=null){
							if(message==null){
								message = ">>>configtor tickets comments:\r\n"+messageconfigtor;
							}else{
								message += "\r\n\r\n>>>configtor tickets comments:\r\n"+messageconfigtor;
							}
						}
						
					}
					
					if(configTorErrorMessage!=null){
						detail.setConfigtor_error(configTorErrorMessage.replaceAll("'", "\""));
						if(message==null){
							message = ">>>configTor job error:\r\n"+configTorErrorMessage;
						}else{
							message += "\r\n\r\n>>>configTor job error:\r\n"+configTorErrorMessage;
						}
					}
					
					if(StringUtils.isNotBlank(detail.getSasrv_id_list())){
						String idStr = detail.getSasrv_id_list();
						String[] idList = idStr.split(",");
						for(String id:idList){							
							String msg = TraceAndSnowService.getService().getLastMessageForBreakfixTraceTicket(id);
							if(StringUtils.isNotBlank(msg)){
								if(messagesasrv==null){
									messagesasrv = msg;
								}else{
									messagesasrv += ("\r\n\r\n"+msg);
								}
							}
						}
						if(messagesasrv!=null){
							if(message==null){
								message = ">>>sasrv tickets comments:\r\n"+messagesasrv;
							}else{
								message += "\r\n\r\n>>>sasrv tickets comments:\r\n"+messagesasrv;
							}
						}
						
					}
					
					
					
					if(message!=null){
						detail.setLast_message(message.replaceAll("'", "\""));
					}
					
					
					
					
					
				}
				
				
				if(list==null || list.size()==0){
					if(DBAccess.update(detail.toInsertRackDetailSQL())>0){
						DBAccess.update(mgmtDetail.toInsertRackDetailMgmtSQL());
						DBAccess.update(trafficDetail.toInsertRackDetailTrafficSQL());
						System.out.println(number+">>>"+key+" inserted.");
						LOG.INFO(this,number+">>>"+key+" inserted.");
					}
					
				}else{
					if(DBAccess.update(detail.toUpdateRackTicketsDetailSQL())>=0){
						DBAccess.update(mgmtDetail.toUpdateRackTicketsDetailMgmtSQL());
						DBAccess.update(trafficDetail.toUpdateRackTicketsDetailTrafficSQL());						
						if(list!=null && list.size()>0){
							OnboardingRackDetail d = list.get(0);
							if(d.getBootstrap_job_count()<detail.getBootstrap_job_count() || d.getValidaterack_job_count()<detail.getValidaterack_job_count()){
								DBAccess.update(detail.toUpdateRackJobsDetailSQL());
								System.out.println(number+">>>"+key+" jobs updated.");
								LOG.INFO(this,number+">>>"+key+" jobs udpated.");
							}							
						}
						
						if(mgmtMap!=null && mgmtMap.get(rackId)!=null){
							OnboardingRackDetailMgmt d = mgmtMap.get(rackId);
							if(d.getConfigtor_mgmt_job_count()<mgmtDetail.getConfigtor_mgmt_job_count()){
								DBAccess.update(mgmtDetail.toUpdateRackJobsDetailMgmtSQL());
								System.out.println(number+">>>"+key+" mgmt jobs udpated.");
								LOG.INFO(this,number+">>>"+key+" mgmt jobs udpated.");
							}							
						}
						
						if(trafficMap!=null && trafficMap.get(rackId)!=null){
							OnboardingRackDetailTraffic d = trafficMap.get(rackId);
							if(d.getConfigtor_traffic_job_count()<trafficDetail.getConfigtor_traffic_job_count()){
								DBAccess.update(trafficDetail.toUpdateRackJobsDetailTrafficSQL());
								System.out.println(number+">>>"+key+" traffic jobs udpated.");
								LOG.INFO(this,number+">>>"+key+" traffic jobs udpated.");
							}							
						}
						System.out.println(number+">>>"+key+" udpated.");
						LOG.INFO(this,number+">>>"+key+" udpated.");
					}
				}
								
    		}catch(Exception e){
    			System.out.println("onboarding shark error detected and "+key+" skipped. "+e.getMessage());
    			LOG.ERROR(e,"onboarding shark error detected and "+key+" skipped. "+e.getMessage());
    		}
		}
		
		
	}
	private static String toTime(String date) {
		if (date != null && date.length() > 18) {
			return date.substring(0, 19);
		}
		return date;
	}
	private static String maxDate(String date1, String date2) {
		if(date1==null && date2!=null){
			return date2;
		}else if(date1!=null && date2==null){
			return date1;
		}else if(date1!=null && date2!=null){
			if(date1.compareTo(date2)>0){
				return date1;
			}else{
				return date2;
			}
		}else{
			return null;
		}
			
			
	}
	
	private static float getWorkingDaysBetweenTwoDates(Date startDate, Date endDate) {		  	    
	    Calendar startCal = Calendar.getInstance(); 
	    startCal.setTime(startDate); 
	    Calendar endCal = Calendar.getInstance(); 
	    endCal.setTime(endDate);
	    
	    if(endDate.before(startDate)){
	    	return 0;
	    }
	    
	    if (startCal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || startCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
	    	while (startCal.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY) {
	    		startCal.add(Calendar.DATE, 1);
	    	}
	    	startCal.set(startCal.get(Calendar.YEAR), startCal.get(Calendar.MONTH), startCal.get(Calendar.DATE), 0, 0, 0);		    			    	
	    }
	    Date newstart = startCal.getTime();
	    
	    if (endCal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || endCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
	    	while (endCal.get(Calendar.DAY_OF_WEEK) != Calendar.SATURDAY) {
	    		endCal.add(Calendar.DATE, -1);
	    	}
	    	endCal.set(endCal.get(Calendar.YEAR), endCal.get(Calendar.MONTH), endCal.get(Calendar.DATE), 0, 0, 0);		    			    	
	    }
	    Date newend = endCal.getTime();
	    
	    if(endCal.getTime().before(startCal.getTime())){
	    	float diffInMillies = Math.abs(endDate.getTime() - startDate.getTime());
		    float diff = diffInMillies/(24*3600*1000);
		    return diff;
	    }
	    int i = 0;
	    while(endCal.getTime().after(startCal.getTime())){
	    	startCal.add(Calendar.DATE, 1);
	    	if(startCal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY ){
	    		i++;
	    	}
	    }
	    
	    float diffInMillies = Math.abs(newend.getTime() - newstart.getTime());
	    float diff = diffInMillies/(24*3600*1000);
	    return diff-2*i;
	    
	}
}
