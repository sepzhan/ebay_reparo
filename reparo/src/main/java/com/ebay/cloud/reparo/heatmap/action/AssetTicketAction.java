package com.ebay.cloud.reparo.heatmap.action;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;



public class AssetTicketAction implements ActionHook {
    
	private String type;
	private String item;
	
	public static final String TARGETS = "target";
	public static final String TICKET = "ticket";
	
	
	public AssetTicketAction(String type,String item) {
		this.type = type;
		this.item = item;

	}
    
	@Override
	public void processEvent(Map<String, EventAlert> eventMap, boolean checkExisting, boolean manual) {
		if(null  == eventMap || eventMap.isEmpty()){
			return;
		}
		StorageManager storageManager = StorageFactory.createStorageManager();
		List<EventAction> existingOpenActions = storageManager.getFaultyAlertsActions(null, Arrays.asList(this.type), Arrays.asList(this.item), null,null,false);
		LOG.INFO(this,String.format("existing %s open actions before opening new tickets", existingOpenActions.size()));
		
		processInternal(eventMap);
		
		Map<String,String> actionMap = new HashMap<>();
		JsonParser jsonParser = new JsonParser();
        Set<String> proceededSet = eventMap.keySet();
		if(null != existingOpenActions && !existingOpenActions.isEmpty()){
			for(EventAction eAction : existingOpenActions){
				if(proceededSet.contains(eAction.getTargetid())){
					continue;
				}else{
					String detail = eAction.getDetail();
					JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();
					if (jsonDetail.has(TICKET) && ! (jsonDetail.get(TICKET) instanceof JsonNull)){
						String ticketId = jsonDetail.get(TICKET).getAsString();
						
						try {
							String ticketStatus = TraceAndSnowService.getService().getTicketStatusForWorkflow(ticketId, "FIND_SASRV");
							if(StringUtils.equalsIgnoreCase(ticketStatus, "Resolved") || StringUtils.equalsIgnoreCase(ticketStatus, "Closed")){
								actionMap.put(eAction.getTargetid(), ticketId);
							}
						} catch (Exception e) {
							
						}
						
					}else{
						LOG.INFO(this, "error detail "+jsonDetail);
					}
					
				}
			}
			storageManager.updateOrCreateFaultyAlertsAction(actionMap, type, item, "update");
			LOG.INFO(this, String.format("updated %s exsiting open tickets", actionMap.size()));
		}
		
	}
	
	private void processInternal(Map<String, EventAlert> eventMap) {
		openAssetLevelTicket(eventMap);
	}
	
	
	
	
	private void openAssetLevelTicket(Map<String, EventAlert> assetEventAlertMap) {
		
		StorageManager storageManager = StorageFactory.createStorageManager();
		Map<String, String> resolvedTicketMap = new HashMap<>();
		Map<String, String> openTicketMap = new HashMap<>();
		Map<String, String> pendingTicketMap = new HashMap<>();
		List<EventAction> eventActions = storageManager.getFaultyAlertsActions(null, Arrays.asList(this.type), Arrays.asList(this.item), null,null,false);
		JsonParser jsonParser = new JsonParser();
		for(EventAction eAction : eventActions){
			String detail = eAction.getDetail();
			JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();
			String ticketId = jsonDetail.get(TICKET).getAsString();
			String target = eAction.getTargetid();
			
			String ticketStatus = "unknow";
			try {
				if(PaasContext.isDev()){
					ticketStatus = "Resolved";
				}else{
					ticketStatus = TraceAndSnowService.getService().getTicketStatusForWorkflow(ticketId, "FIND_SASRV");
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"failure to query status of ticket " + ticketId);
			}
			LOG.DEBUG(this, String.format("status of ticket %s is %s", ticketId, ticketStatus));
			if(StringUtils.equalsIgnoreCase(ticketStatus, "Resolved") || StringUtils.equalsIgnoreCase(ticketStatus, "Closed")){
				resolvedTicketMap.put(target, ticketId);
			}else{
				pendingTicketMap.put(target, ticketId);
			}
		}
		Map<String,Integer> cassiniBatteryTicketRegionCount = new HashMap<String,Integer>();
		Map<String,Integer> tessBatteryTicketRegionCount = new HashMap<String,Integer>();
		Map<String,Integer> batteryTicketRegionCount = new HashMap<String,Integer>();
		Set<String> batteryTicketRackSet = new HashSet<String>();
		try {
			if(pendingTicketMap.size()>0) {
				for (String assetId:pendingTicketMap.keySet()) {					
					boolean closed = false;					 
					/*
					try {
						if(assetEventAlertMap.keySet().size()>0 && !assetEventAlertMap.keySet().contains(assetId)) {
							String ticketId = pendingTicketMap.get(assetId);						
							if(StringUtils.isNotBlank(ticketId)) {
								List<Entity> entities = SnowClient.getService().queryBreakfixByTransactionId(ticketId);
	                    		if(entities!=null && entities.size()>0){
	                        		Entity e = entities.get(0);
	                        		String pending_status = e.get("pendingon");
	                        		String disable_automation = e.get("disable_automation");
	                        		if(!(StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) && 
	                		    			!(StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) 
	                		    					&& !StringUtils.equalsIgnoreCase(disable_automation, "true")){
	            						//alert disappear, mark ticket to pending resolution
	            						TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "asset sensor is back to healthy");
	            						closed = true;
	                		    	} 
	                    		}
	                		}						
						}
					}catch(Exception ignore) {}
					*/
					if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())) {
						try {
							if(!closed) {
								boolean isHadoop = false;
								boolean isCassini = false;
								boolean isTess = false;
								String rackid = null;
		    		    		EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "server*" + assetId.toUpperCase(), 1, false);	            
					            if (sresult != null && sresult.getResult() != null) {
					                for (Entity s : sresult.getResult()) {
					                    if (s.contains(StateConstants.COMPUTETYPE)) {
					                    	String computetype = s.get(StateConstants.COMPUTETYPE);
					                    	if(!StringUtils.equalsIgnoreCase(computetype, "warm cache")) {
								            	
								            	if(StringUtils.equalsIgnoreCase(computetype, "hadoop")) {
								            		isHadoop = true;
								            	}else if(StringUtils.equalsIgnoreCase(computetype, "cassini")) {
								            		isCassini = true;
								            	}else if(StringUtils.equalsIgnoreCase(computetype, "tess")) {
								            		isTess = true;
								            	}
								            	
								            	if (s.contains(StateConstants.RACKID) && Validator.isRack(s.get(StateConstants.RACKID))) {
								            		rackid = s.get(StateConstants.RACKID);
							                    	String region = s.get(StateConstants.RACKID).substring(0, 3);
							                    	if(StringUtils.isNotBlank(region)) {								                    	
								                    	if(isCassini) {
								                    		Integer count = cassiniBatteryTicketRegionCount.get(region);
									                    	if(count==null) {
									                    		count = 1;
									                    	}else {
									                    		count = count + 1;
									                    	}
								                    		cassiniBatteryTicketRegionCount.put(region, count);
								                    	}else if(isTess) {
								                    		Integer count = tessBatteryTicketRegionCount.get(region);
									                    	if(count==null) {
									                    		count = 1;
									                    	}else {
									                    		count = count + 1;
									                    	}
								                    		tessBatteryTicketRegionCount.put(region, count);
								                    	}else {
								                    		Integer count = batteryTicketRegionCount.get(region);
									                    	if(count==null) {
									                    		count = 1;
									                    	}else {
									                    		count = count + 1;
									                    	}
								                    		batteryTicketRegionCount.put(region, count);
								                    	}
							                    	}
							                    }
								            }
					                    }
					                    if (s.contains(StateConstants.RESERVED_RESOURCE) && StringUtils.equalsIgnoreCase(s.get(StateConstants.RESERVED_RESOURCE), "RR-Hadoop")) {
					                    	isHadoop = true;
					                    }
					                }
					            }
					            if(isHadoop && StringUtils.isNotBlank(rackid)) {
									batteryTicketRackSet.add(rackid);
								}
							}
							
						}catch(Exception ignore) {}
					}
				}
			}
		}catch(Exception ignore) {}
		Integer batteryTicketCount = 1;
		Integer cassiniBatteryTicketCount = 1;
		Integer tessBatteryTicketCount = 1;
		int batteryTicketLimit = 10;
		int cassiniBatteryTicketLimit = 10;
		int tessBatteryTicketLimit = 10;
		int batteryTicketHadoopRackLimit = 2;
		for(Map.Entry<String, EventAlert> entry : assetEventAlertMap.entrySet()){
			String assetid = entry.getKey();
			String rackid = null;
			List<FaultyAlert> assetFaultyAlerts = entry.getValue().getFaultyAlerts();
			Map<String, List<FaultyAlert>> faultyAlertsMap = new HashMap<>();
			for(FaultyAlert faultyAlert : assetFaultyAlerts){
				String item = faultyAlert.getAlert().itemName();
				List<FaultyAlert> tmpFaultyAlerts = null;
				if(faultyAlertsMap.containsKey(item)){
					tmpFaultyAlerts = faultyAlertsMap.get(item);
				}else{
					tmpFaultyAlerts = new ArrayList<>();
				}
				tmpFaultyAlerts.add(faultyAlert);
				faultyAlertsMap.put(item, tmpFaultyAlerts);
			}
			
			
			if(pendingTicketMap.containsKey(assetid)){
				LOG.DEBUG(this, "asset "+assetid+" already have an open ticket "+pendingTicketMap.get(assetid));
			}else{
				
				for(Map.Entry<String, List<FaultyAlert>> itemEntry: faultyAlertsMap.entrySet()){
					String desc = itemEntry.getValue().get(0).getFaultyMessage();
					String item = itemEntry.getKey();
					String region = "";
					boolean isHadoop = false;
					boolean isCassini = false;
					boolean isTess = false;
					try {
						if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())){
							try {
								String sql = "select * from reparo_cmos_remediation where archived=0 and enabled=1 and targets like '%"+assetid+"%'";
								List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
								
								if(list!=null && list.size()>0) {
									LOG.INFO(this, "skip open tickets on battery fault with dependency detected :" +list.get(0).getId());
									continue;
								}
							}catch(Exception ignore) {}
							
							String computetype = "n/a";
							String vendor = "n/a";
							String capsubstate = "n/a";
							boolean needContinue = false;
				    		try {				    			
					    		EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetid.toLowerCase(), 1, false);	            
					            if (sresult != null && sresult.getResult() != null) {
					                for (Entity s : sresult.getResult()) {
					                	try {															    						    		
							    			if(StringUtils.equalsIgnoreCase(s.get(StateConstants.CAPACITY_SUBSTATE), "FailinPlace")) {
							    				LOG.INFO(this,"Not creating new battery ticket as capacity substate is FailinPlace: "+ assetid);										
							    				needContinue = true;
						                    	break;
						                    }					    											
										}catch(Exception ignore) {}
					                	
					                	if (s.contains(StateConstants.RACKID) && Validator.isRack(s.get(StateConstants.RACKID))) {
					                    	region = s.get(StateConstants.RACKID).substring(0, 3);
					                    }
					                    if (s.contains(StateConstants.COMPUTETYPE)) {
					                    	computetype = s.get(StateConstants.COMPUTETYPE);
					                    	if(StringUtils.equalsIgnoreCase(computetype, "hadoop")) {
					                    		isHadoop = true;
					                    	}else if(StringUtils.equalsIgnoreCase(computetype, "cassini")) {
					                    		isCassini = true;
					                    	}else if(StringUtils.equalsIgnoreCase(computetype, "tess")) {
					                    		isTess = true;
					                    	}
					                    }
					                    if (s.contains(StateConstants.MANUFACTURER)) {
					                    	vendor = s.get(StateConstants.MANUFACTURER);
					                    }
					                    if (s.contains(StateConstants.RESERVED_RESOURCE)) {
					                    	if(StringUtils.equalsIgnoreCase(s.get(StateConstants.RESERVED_RESOURCE), "RR-Hadoop")) {
					                    		isHadoop = true;
					                    	}else if(StringUtils.equalsIgnoreCase(s.get(StateConstants.RESERVED_RESOURCE), "RR-Cassini")) {
					                    		isCassini = true;
					                    	}else if(StringUtils.equalsIgnoreCase(s.get(StateConstants.RESERVED_RESOURCE), "RR-TessIO")) {
					                    		isTess = true;
					                    	}
					                    }
					                    DateFormat dateFormat = new SimpleDateFormat("hh.mm aa");
				            	    	String dateString = dateFormat.format(new Date()).toString();
				                    	
					                    if(StringUtils.equalsIgnoreCase(computetype, "warm cache") && StringUtils.containsIgnoreCase(dateString, "AM")) {
					                    	LOG.INFO(this, "skip open tickets on battery fault for warmcache on AM :" + assetid+"("+region+")");
					                    	needContinue = true;
					                    	break;
					                    }else if(!StringUtils.equalsIgnoreCase(computetype, "warm cache") && StringUtils.containsIgnoreCase(dateString, "PM")) {
					                    	LOG.INFO(this, "skip open tickets on battery fault for server on PM :" + assetid+"("+region+")");
					                    	needContinue = true;
					                    	break;
					                    }
					                }
					                if(needContinue) {
					                	continue;
					                }
					            }else {
					            	LOG.INFO(this, "skip open tickets on battery fault for unknown target :" + assetid);
					            	continue;
					            }
				    		}catch(Exception ignore) {}
				    			
				    		if(StringUtils.containsIgnoreCase(vendor, "SUPERMICRO") || StringUtils.containsIgnoreCase(vendor, "ORACLE") || StringUtils.containsIgnoreCase(vendor, "SUN")) {
								LOG.INFO(this, "skip open tickets on battery fault with vendor :" +vendor +" on asset "+assetid+"("+region+")");
								continue;
							}
				    		
				    		if(isCassini) {
				    			cassiniBatteryTicketCount = cassiniBatteryTicketRegionCount.get(region);
				    			if(cassiniBatteryTicketCount!=null && cassiniBatteryTicketCount>=cassiniBatteryTicketLimit) {
									LOG.INFO(this, "skip open tickets on battery fault with limit :" +cassiniBatteryTicketLimit +" on cassini asset "+assetid+"("+region+")");
									continue;
								}
				    		}else if(isTess) {
				    			tessBatteryTicketCount = tessBatteryTicketRegionCount.get(region);
				    			if(tessBatteryTicketCount!=null && tessBatteryTicketCount>=tessBatteryTicketLimit) {
									LOG.INFO(this, "skip open tickets on battery fault with limit :" +tessBatteryTicketLimit +" on tess asset "+assetid+"("+region+")");
									continue;
								}
				    		}else {
				    			batteryTicketCount = batteryTicketRegionCount.get(region);
								if(batteryTicketCount!=null && batteryTicketCount>=batteryTicketLimit) {
									LOG.INFO(this, "skip open tickets on battery fault with limit :" +batteryTicketLimit +" on asset "+assetid+"("+region+")");
									continue;
								}
				    		}
							
							if(isHadoop && batteryTicketRackSet.size()>=batteryTicketHadoopRackLimit) {
								LOG.INFO(this, "skip open tickets on battery fault with hadoop rack limit :" +batteryTicketHadoopRackLimit +" on asset "+assetid+"("+computetype+")");
								continue;
							}
							//batteryTicketCount++;
						}
					}catch(Exception ignore) {}
					Set<String> assets = new HashSet<>();
					boolean skipseedetail = false;
					String seedetailAsset = null;
					for(FaultyAlert fAlert : itemEntry.getValue()){
						EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+fAlert.getAlert().getTarget().toLowerCase(), 1, false);
						rackid = indexedResult.getSingle().get(StateConstants.RACKID);
						if(null != indexedResult && indexedResult.getTotalNum() ==1){
							if("seedetail".equalsIgnoreCase(indexedResult.getSingle().get(StateConstants.HEALTHSTATUS)) || "techrefresh".equalsIgnoreCase(indexedResult.getSingle().get(StateConstants.CAPACITY_SUBSTATE))){
								skipseedetail = true;
								seedetailAsset = fAlert.getAlert().getTarget();
								break;
							}
						}else{
							continue;
						}
						assets.add(fAlert.getAlert().getTarget());
					}
					if(skipseedetail) {
						LOG.INFO(this, "skip open tickets on see detail assets :" +seedetailAsset);
						continue;
					};
					
					
					try {
	                    Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackid), false);
            			Calendar calendar = Calendar.getInstance();
            		    calendar.setTime(new Date());
            		    calendar.add(Calendar.DATE, 30);
            		    Date threshold = calendar.getTime();
            			if(logicalTR!=null && threshold.after(logicalTR)) {
            				LOG.INFO(this,"Not creating new battery ticket as coming(in 1 month) logical decom date in SNow");
            				continue;
            			}
                    }catch(Exception ignore) {}
					
					
					try {	                    
            			if(StringUtils.endsWith(rackid, "00:00")) {
            				LOG.INFO(this,"Not creating new battery ticket as rack is in storage location "+rackid);
            				continue;
            			}
                    }catch(Exception ignore) {}
					
					String ticketId = null;
					JsonObject jsonDetail = new JsonObject();
					jsonDetail.addProperty(TARGETS, StringUtils.join(assets, ","));
					try {
						if(!PaasContext.isProduction()){
							ticketId = "SASRV"+new Random().nextInt(1000);
						}else{
							int i = 0 ;
							int size = assets.size();
							StringBuffer cmsQueryBuffer = new StringBuffer();
							cmsQueryBuffer.append("Asset[@resourceId in (");
							Iterator<String> assetIterator = assets.iterator();
							while(assetIterator.hasNext()){
								if(i < size - 1){
									cmsQueryBuffer.append("\"").append(assetIterator.next()).append("\",");
								}else{
									cmsQueryBuffer.append("\"").append(assetIterator.next()).append("\"");
								}
								i++;
							}
							cmsQueryBuffer.append(")]").append("{@resourceId,@serial,@assetTag}");
							String assetQueryResponse = NetworkUtil.performCMS(cmsQueryBuffer.toString(), null, OpType.GET, null,
									null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);
							JsonArray assetsResult = jsonParser.parse(assetQueryResponse).getAsJsonObject().get("result").getAsJsonArray();
							List<Entity> assetEntities = new ArrayList<>();
							for(int j = 0 ; j < assetsResult.size() ; j++){
								JsonObject assetJson = assetsResult.get(j).getAsJsonObject();
								Entity assetEntity = new Entity("", "", assetJson.get("resourceId").getAsString());
								assetEntity.set(StateConstants.TAG, assetJson.get("assetTag").getAsString());
								assetEntity.set(StateConstants.SERIAL, assetJson.get("serial").getAsString());
								assetEntities.add(assetEntity);
							}
							String locationCode = Validator.getRackLocation(rackid);
							
							CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
							CMSClientContext context = new CMSClientContext();
							String chassisQuery = "Asset[@locationCode=\""+locationCode+"\" and @assetType=\"Rack\"]{@serial, @assetTag}";
							List<GenericCMSEntity> entities = cmsClient.getEntities(chassisQuery, context);
							if (null != entities && entities.size() == 1) {
								String serialNum = entities.get(0).getFieldValue("serial").toString();
								String rackTag = entities.get(0).getFieldValue("assetTag").toString();
								if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName()) && StringUtils.contains(desc, "Sensor Battery with")) {
									desc = StringUtils.substringAfter(desc, "Sensor Battery with");
								}		
								//desc += ("\n\nDCTS Work Summary:\n\nDCTS TROUBLESHOOTING STEPS/ACTIONS:\n\nDCTS TROUBLESHOOTING SUMMARY:\n\nDCTS LOGS SPECIFIC TO THE ROOT CAUSE:\n\n--END DCTS Work Summary");
						        //desc += ("\n\nSMC WORK SUMMARY:\n\nSMC TROUBLESHOOTING STEPS/ACTIONS:\n\nSMC TROUBLESHOOTING SUMMARY:\n\nSMC LOGS SPECIFIC TO THE ROOT CAUSE:\n\n--END SMC WORK SUMMARY");

						        
								/*desc += "\n\nDCTS Work Summary:\n"
										+ "\n"
										+ "DCTS TROUBLESHOOTING STEPS/ACTIONS:\n"
										+ "1 <Case problem statement summary>\n"
										+ "\n"
										+ "2 <Error validation steps>\n"
										+ "2a\n"
										+ "2b\n"
										+ "2c\n"
										+ "2d See dcts_rcl, Excerpt logs showing the HW/Logical Issue section for root cause of the Logical/HW issue\n"
										+ "<add more steps here if needed>\n"
										+ "\n"
										+ "3 <Dispatch to either SMC or L1 or other dependencies like network, sites and other teams>\n"
										+ "3a <Other dependency dispatch - multiple dispatches>\n"
										+ "3b <enumerate all your dependencies one line item at a time>\n"
										+ "<add more steps here if needed>\n"
										+ "\n"
										+ "4 <Dependency validation steps eg. SMC and/or IH4WS>\n"
										+ "4a <Add more if there are many other dependencies>\n"
										+ "4b <ensure to provide the detailed steps of the dependency one line item at a time>\n"
										+ "<add more steps here if needed>\n"
										+ "\n"
										+ "5 See dcts_rcl, Excerpt logs showing the HW/Logical Issue is fixed section to see validation logs\n"
										+ "\n"
										+ "DCTS TROUBLESHOOTING SUMMARY:\n"
										+ "\n"
										+ "DCTS LOGS SPECIFIC TO THE ROOT CAUSE:\n"
										+ "Excerpt logs showing the HW/Logical Issue\n"
										+ "<provide root case logs that shows the error here. Ensure to provide multiple set of logs if the ticket is having multiple issues >\n"
										+ "\n"
										+ "Excerpt logs showing the HW/Logical Issue is fixed\n"
										+ "<provide logs here showing that the previous error is no longer present. If there are multiple issues, ensure to show all logs that reference to those issues>\n"
										+ "NOTE* For full logs, go to the ticket number and see the bottom of ticket description\n"
										+ "\n"
										+ "--END DCTS Work Summary\n"
										+ "\n"
										+ "SMC WORK SUMMARY:\n"
										+ "SMC TROUBLESHOOTING STEPS/ACTIONS:\n"
										+ "SMC TROUBLESHOOTING SUMMARY:\n"
										+ "SMC LOGS SPECIFIC TO THE ROOT CAUSE:\n"
										+ "--END SMC WORK SUMMARY\n"
										+ "FULL LOGS:\n"
										+ "Full logs showing the HW/Logical Issue\n"
										+ "<ensure to provide multiple set of logs if the ticket was having multiple issues>\n"
										+ "Full logs showing the HW/Logical Issue is fixed\n"
										+ "<ensure to provide multiple set of logs if the ticket was having multiple issues>";*/
						        
						        
								LOG.INFO(this, String.format("ticket action created ticket>>> for %s with size %s and desc %s", assetEntities.get(0).getName(), assetEntities.size(), desc));
								ticketId = TraceAndSnowService.getService().createSensorRackAlertTicket(rackid, assetid, assetEntities, "notracklevel", item, desc, null, false);
								if(StringUtils.isNotBlank(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")){
									LOG.INFO(this, String.format("created ticket %s for %s issue on asset %s", ticketId, item, assetid));
									jsonDetail.addProperty(TICKET, ticketId);
									openTicketMap.put(assetid, jsonDetail.toString());
									if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())) {
										if(isCassini) {
											cassiniBatteryTicketCount = cassiniBatteryTicketRegionCount.get(region);
											if(cassiniBatteryTicketCount==null) {
												cassiniBatteryTicketRegionCount.put(region, 1);
											}else {
												cassiniBatteryTicketRegionCount.put(region, (cassiniBatteryTicketCount+1));
											}
										}else if(isTess) {
											tessBatteryTicketCount = tessBatteryTicketRegionCount.get(region);
											if(tessBatteryTicketCount==null) {
												tessBatteryTicketRegionCount.put(region, 1);
											}else {
												tessBatteryTicketRegionCount.put(region, (tessBatteryTicketCount+1));
											}
										}else {
											batteryTicketCount = batteryTicketRegionCount.get(region);
											if(batteryTicketCount==null) {
												batteryTicketRegionCount.put(region, 1);
											}else {
												batteryTicketRegionCount.put(region, (batteryTicketCount+1));
											}		
										}
										if(isHadoop) {
											batteryTicketRackSet.add(rackid);
										}
									}
								}
							}
							
							
						}
						
					} catch (Exception e) {
						LOG.ERROR(this, e,"failure to create bf ticket");
					}
				}
				
			}
		}
		
		if(!openTicketMap.isEmpty()){
			storageManager.updateOrCreateFaultyAlertsAction(openTicketMap, this.type, this.item, "insert");
			LOG.INFO(this, String.format("created %s tickets", openTicketMap.size()));
		}
		if(!resolvedTicketMap.isEmpty()){
			storageManager.updateOrCreateFaultyAlertsAction(resolvedTicketMap, this.type, this.item, "update");
			LOG.INFO(this, String.format("resolved %s tickets", resolvedTicketMap.size()));
		}
		
	}
}
