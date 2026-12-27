package com.ebay.cloud.reparo.heatmap.action;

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

import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.lom.LOM;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.healthstatus.FixAssetContext.Stage;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;



public class AssetLomTicketAction implements ActionHook {
    
	private String type;
	private String item;
	
	public static final String TARGETS = "target";
	public static final String TICKET = "ticket";
	
	
	public AssetLomTicketAction(String type,String item) {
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
		
		//Map<String,String> actionMap = new HashMap<>();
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
								//actionMap.put(eAction.getTargetid(), ticketId);
							}else if(StringUtils.isNotBlank(ticketStatus)) {
								try {
									String assetid = eAction.getTargetid(); 
									if(Validator.isAsset(assetid)) {
										String rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
										EntityResult sresult = StateServer.getInstance().asset(rackid, assetid,
												SOURCE.CMS);
										Entity asset = sresult.getSingle();
										String mfg = asset.get(StateConstants.MANUFACTURER);
										String serial_num = asset.get(StateConstants.SERIAL);
										BMC bmc = new BMC(rackid, assetid, mfg,
												asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC),
												asset.get(StateConstants.LOMIP), null, null);														                
					                	String command = "fru print 0 |grep -m 1 \"Product Serial\"";
					                	if(StringUtils.equalsIgnoreCase(mfg, "QCT") || StringUtils.equalsIgnoreCase(mfg, "SUN")) {
					                		command = "fru print |grep -m 1 \"Product Serial\"";
					                	}
					                	String response = bmc.exeCommonIPMICommand(command, 15, 2);
					                	int end = response.indexOf("\n")>-1?response.indexOf("\n"):response.length();
					                	LOG.INFO(this, "lom ticket action fru print resp>>>" + response + " with command:" +command +", end>>>"+end);
					        			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<end-1){
					        				String serial = response.substring(response.indexOf(":")+1, end).trim();
					        				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
					        					if(StringUtils.isNotBlank(ticketId)) {
						                			List<Entity> entities = SnowClient.getService().queryBreakfixByTransactionId(ticketId);
						                    		if(entities!=null && entities.size()>0){
						                        		Entity e = entities.get(0);
						                        		String pending_status = e.get("pendingon");
						                        		String disable_automation = e.get("disable_automation");
						                        		if(!(StringUtils.containsIgnoreCase(pending_status, "VENDOR") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) && 
						                		    			!(StringUtils.containsIgnoreCase(pending_status, "L1") && !StringUtils.containsIgnoreCase(pending_status, "Failed Healthy") && !StringUtils.containsIgnoreCase(pending_status, "Done")) 
						                		    					&& !StringUtils.equalsIgnoreCase(disable_automation, "true")){
						                        			LOG.INFO(this, "lom ticket action auto resolved ticket>>>" + ticketId + " with asset:" +assetid +" sn check passed>>>"+serial);
						            						TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "lom is back to healthy");
						                		    	}
						 
						                    		}
						                		}
					        				}
					        			}
									}
								}catch(Exception ignore) {}
																
							}
						} catch (Exception e) {
							
						}
						
					}else{
						LOG.INFO(this, "error detail "+jsonDetail);
					}
					
				}
			}
			//storageManager.updateOrCreateFaultyAlertsAction(actionMap, type, item, "update");
			//LOG.INFO(this, String.format("updated %s exsiting open tickets", actionMap.size()));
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
		Map<String,Integer> lomTicketRegionCount = new HashMap<String,Integer>();
		
		try {
			if(pendingTicketMap.size()>0) {
				for (String assetId:pendingTicketMap.keySet()) {					
					try {
						String rackid = null;
						EntityResult sresult = IndexManager.getInstance().find(
								PaasContext.getProperty("indexer.master", "eBay"),
								"server*" + assetId.toUpperCase(), 1, false);
						if (sresult != null && sresult.getResult() != null) {
							for (Entity s : sresult.getResult()) {
								if (s.contains(StateConstants.COMPUTETYPE)) {
									String computetype = s.get(StateConstants.COMPUTETYPE);
									if (!StringUtils.equalsIgnoreCase(computetype, "warm cache")) {

										if (s.contains(StateConstants.RACKID)
												&& Validator.isRack(s.get(StateConstants.RACKID))) {
											rackid = s.get(StateConstants.RACKID);
											String region = s.get(StateConstants.RACKID).substring(0, 3);
											if (StringUtils.isNotBlank(region)) {											
												Integer count = lomTicketRegionCount.get(region);
												if (count == null) {
													count = 1;
												} else {
													count = count + 1;
												}
												lomTicketRegionCount.put(region, count);										
											}
										}
									}
								}								
							}
						}

					} catch (Exception ignore) {}
				}
			}
		}catch(Exception ignore) {}
		
		Integer lomTicketCount = 1;
		int lomTicketLimit = 100;
		Map<String, Boolean> assetCheckMap = new HashMap<String, Boolean>();
		Map<String, Integer> rackCountMap = new HashMap<String, Integer>();
		Map<String, Integer> rackTotalMap = new HashMap<String, Integer>();
		try {
			for(Map.Entry<String, EventAlert> entry : assetEventAlertMap.entrySet()){
				String assetid = entry.getKey();
				String rackid = null;
				EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetid.toLowerCase(), 1, false);	            
	            if (sresult != null && sresult.getResult() != null) {
	                for (Entity s : sresult.getResult()) {
	                	if (s.contains(StateConstants.RACKID) && Validator.isRack(s.get(StateConstants.RACKID))) {
	                		rackid = s.get(StateConstants.RACKID);	                		
	                		Integer count = rackCountMap.get(rackid);
	                		if(count==null) {
	                			count = 1;
	                		}else {
	                			count = count + 1;
	                		}
	                		rackCountMap.put(rackid, count);
	                		Integer total = rackTotalMap.get(rackid);
	                		if(total==null) {
	                			List<Entity> assetEntities = StateServer.getInstance().getAllAssetsWithinSameRack(rackid);
	                			if(null != assetEntities){
	                				total = assetEntities.size();
	                				rackTotalMap.put(rackid, total);
	                			}
	                		}
	
	                		if(total!=null && total>0) {
	                			if(count>(total*0.35)) {
	                				assetCheckMap.put(assetid, true);
	                			}
	                		}
	                	}
	                }
	            }
			}
		}catch(Exception igore) {}
		
		for(Map.Entry<String, EventAlert> entry : assetEventAlertMap.entrySet()){
			String assetid = entry.getKey();
			LOG.INFO(this, "start to handle lom issue on "+assetid);
			String rackid = null;
			try {
				rackid = StateServer.getInstance().rackOnAsset(assetid);
				if(StringUtils.isBlank(rackid)) {
					String reason = "skip open ticket on lom as in rack id is blank:" + assetid;
					LOG.INFO(this, reason);
					continue;
				}
			}catch(Exception ignore) {}
			
			
        	try {
            	List<Entity> entities = SnowClient.getService().queryActiveOnboardTicketsByLocation(Validator.getRackLocation(rackid));
            	if(entities!=null && entities.size()>0){
        			String number = entities.get(0).get("number");			            		
        			String reason = "skip open lom ticker for "+assetid+" as an active onboarding ticket exists: "+number;
        			LOG.INFO(this, reason);
        			continue;
        		}		                    	
        	}catch(Exception ignore) {}
            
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
					String regionDetail = "";
					String computetype = "n/a";						
					String healthstatus = "n/a";
					String capacitysubstate = "n/a";
					String rr = "n/a";
					try {
						
						try {
							String sql = "select * from reparo_bmc_remediation where archived=0 and enabled=1 and targets like '%"+assetid+"%'";
							List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
							
							if(list!=null && list.size()>0) {								
								String reason = "skip open ticket on lom as in black list:" +list.get(0).getId();
								LOG.INFO(this, reason);
								try {
	    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
	    	            		} catch (Exception e) {
	    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
	    	            		}
								continue;
							}
						}catch(Exception ignore) {}
						
						
						
			    		try {				    			
				    		EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetid.toLowerCase(), 1, false);	            
				            if (sresult != null && sresult.getResult() != null) {
				                for (Entity s : sresult.getResult()) {
				                	if (s.contains(StateConstants.RACKID) && Validator.isRack(s.get(StateConstants.RACKID))) {
										regionDetail = StateServerUtil.getRegion(s.get(StateConstants.RACKID));
				                    	region = s.get(StateConstants.RACKID).substring(0, 3);
				                    }
				                    if (s.contains(StateConstants.COMPUTETYPE)) {
				                    	computetype = s.get(StateConstants.COMPUTETYPE);				                    	
				                    }
				                    if(s.contains(StateConstants.HEALTHSTATUS)) {
				                    	healthstatus = s.get(StateConstants.HEALTHSTATUS);
				                    }
				                    if(s.contains(StateConstants.CAPACITY_SUBSTATE)) {
				                    	capacitysubstate = s.get(StateConstants.CAPACITY_SUBSTATE);
				                    }
				                    if(s.contains(StateConstants.RESERVED_RESOURCE)) {
				                    	rr = s.get(StateConstants.RESERVED_RESOURCE);
				                    }
				                }				                
				            }else {				            	
				            	String reason = "skip open ticket on lom as unknown target :" + assetid;
								LOG.INFO(this, reason);
								try {
	    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
	    	            		} catch (Exception e) {
	    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
	    	            		}
				            	continue;
				            }
			    		}catch(Exception ignore) {}
			    		
			    		if("RR-Eval".equalsIgnoreCase(rr) || StringUtils.containsIgnoreCase(rr, "-ISO")){			    			
			    			String reason = "skip open ticket on lom as RR is "+rr+" for asset "+assetid;
							LOG.INFO(this, reason);
							try {
    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
    	            		} catch (Exception e) {
    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_ticket_audit error, "+e.getMessage());	    	            			
    	            		}
							continue;
						}

						if (StringUtils.isNotBlank(regionDetail) && StringUtils.equalsIgnoreCase(regionDetail, "SJC01")) {
							String reason = "skip open ticket on lom as lab asset "+assetid;
              LOG.INFO(this, reason);
							try {
								DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");
							} catch (Exception e) {
								LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_ticket_audit error, "+e.getMessage());
							}
							continue;
						}
            
						if("seedetail".equalsIgnoreCase(healthstatus) || StringUtils.containsIgnoreCase(healthstatus, "techrefresh") || StringUtils.containsIgnoreCase(capacitysubstate, "techrefresh")){
							String reason = "skip open ticket on lom as Health Status is seedetail or CapacitySubState is techrefresh asset "+assetid;
							LOG.INFO(this, reason);
							try {
								DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");
							} catch (Exception e) {
								LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_ticket_audit error, "+e.getMessage());
							}
							continue;
						}
						
						
						if("n/a".equalsIgnoreCase(healthstatus) || StringUtils.isBlank(healthstatus)){
							String reason = "skip open ticket on lom as Health Status is null asset "+assetid;
							LOG.INFO(this, reason);
							try {
								DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");
							} catch (Exception e) {
								LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_ticket_audit error, "+e.getMessage());
							}
							continue;
						}
			    		
			    		try {
			    			if(StringUtils.equalsIgnoreCase(item, "Ping")) {
			    				String lomip = null;
					    		EntityResult result = new EntityResult();
					    		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					    				"asset:" + assetid.toLowerCase(), 1, false);
					    		if(result.getTotalNum()==0){
					    			String rackid2 = StateServer.getInstance().rackOnAsset(assetid);
					    			if(StringUtils.isNotBlank(rackid2)){
					    				Entity entity = StateServer.getInstance().hardwares(rackid2,assetid).get("asset");
					    				result.setResult(entity);			
					    			}			    			
					    		}
		
					    		if(null != result && result.getTotalNum() == 1){
					    			Entity entity = result.getSingle();
					    			lomip = entity.get(StateConstants.LOMIP);
					    			if (StringUtils.isNotBlank(lomip)) {
										boolean pingable = NetworkUtil.ping(lomip, 2);
										if (pingable) {
											LOG.INFO(this, "lom is pingable now, skip open ticket for " + assetid+" - "+lomip);
											continue;
										}
					    			}
					    		}
			    			}else if(StringUtils.equalsIgnoreCase(item, "Exist")) {
			    				String lomip = null;
					    		EntityResult result = new EntityResult();
					    		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					    				"asset:" + assetid.toLowerCase(), 1, false);
					    		if(result.getTotalNum()==0){
					    			String rackid2 = StateServer.getInstance().rackOnAsset(assetid);
					    			if(StringUtils.isNotBlank(rackid2)){
					    				Entity entity = StateServer.getInstance().hardwares(rackid2,assetid).get("asset");
					    				result.setResult(entity);			
					    			}			    			
					    		}
		
					    		if(null != result && result.getTotalNum() == 1){
					    			Entity entity = result.getSingle();
					    			lomip = entity.get(StateConstants.LOMIP);
					    			if (StringUtils.isNotBlank(lomip)) {
					    				LOG.INFO(this, "lom exists now, skip open ticket for " + assetid +" - "+lomip);
										continue;
					    			}
					    		}
			    			}else{
			    				String lomip = null;
					    		EntityResult result = new EntityResult();
					    		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					    				"asset:" + assetid.toLowerCase(), 1, false);
					    		if(result.getTotalNum()==0){
					    			String rackid2 = StateServer.getInstance().rackOnAsset(assetid);
					    			if(StringUtils.isNotBlank(rackid2)){
					    				Entity entity = StateServer.getInstance().hardwares(rackid2,assetid).get("asset");
					    				result.setResult(entity);			
					    			}			    			
					    		}
		
					    		if(null != result && result.getTotalNum() == 1){
					    			Entity entity = result.getSingle();
					    			lomip = entity.get(StateConstants.LOMIP);
					    			BMCFade bmc = new BMCFade(entity.get(StateConstants.RACKID), assetid,
					    					entity.get(StateConstants.MANUFACTURER), entity.get(StateConstants.MAC),
					    					entity.get(StateConstants.ETHMAC), entity.get(StateConstants.HEALTHSTATUS),entity.get(StateConstants.SKU));
					    			bmc.setLomip(entity.get(StateConstants.LOMIP));
					    			if (StringUtils.isNotBlank(lomip)) {
					    				boolean pingable = NetworkUtil.ping(lomip, 2);
					    				if(pingable) {
					    					String matchedMac = bmc.getBmc().exeCommonIPMICommand("lan print |grep -i 'Mac Address'", 20, 2);
											String macAddress = "";
											if(matchedMac!=null) {
												macAddress = matchedMac.toString();
											}
											if (StringUtils.containsIgnoreCase(macAddress, "MAC Address")) {
												macAddress = macAddress.substring(macAddress.indexOf(":") + 1).trim();
											}
											if (StringUtils.isNotBlank(macAddress) && Validator.isMacAddress(macAddress)) {											
												if (StringUtils.equalsIgnoreCase(entity.get(StateConstants.MAC), macAddress)) {
								    				LOG.INFO(this, "lom serial# match now, skip open ticket for " + assetid +" - "+lomip +" - "+macAddress);
													continue;
												}
						    				}else {
						    					Thread.sleep(180*1000);
						    					matchedMac = bmc.getBmc().exeCommonIPMICommand("lan print |grep -i 'Mac Address'", 20, 2);
												macAddress = "";
												if(matchedMac!=null) {
													macAddress = matchedMac.toString();
												}
												if (StringUtils.containsIgnoreCase(macAddress, "MAC Address")) {
													macAddress = macAddress.substring(macAddress.indexOf(":") + 1).trim();
												}
												if (StringUtils.isNotBlank(macAddress) && Validator.isMacAddress(macAddress)) {											
													if (StringUtils.equalsIgnoreCase(entity.get(StateConstants.MAC), macAddress)) {
									    				LOG.INFO(this, "lom serial# match now, skip open ticket for " + assetid +" - "+lomip +" - "+macAddress);
														continue;
													}
							    				}else {
							    					LOG.INFO(this, "lom serial# still unmatch, need open ticket for " + assetid +" - "+lomip +" - "+matchedMac);						    					
							    				}
						    				}
						    			}
						    		}
				    			}
		    				}			    										
			    		}catch(Exception e) {
			    			LOG.ERROR(this, "lom recheck failed with error"+e.getMessage());
			    		}
						
						
						
			    		
			    		lomTicketCount = lomTicketRegionCount.get(region);
						if((assetCheckMap.get(assetid)==null || !assetCheckMap.get(assetid)) && lomTicketCount!=null && lomTicketCount>=lomTicketLimit) {
							if(!StringUtils.equalsIgnoreCase(computetype, "warm cache")) {
								String reason = "skip open ticket on lom as count limit :" +lomTicketLimit +" on asset "+assetid+"("+region+")";
								LOG.INFO(this, reason);
								try {
	    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
	    	            		} catch (Exception e) {
	    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
	    	            		}
								continue;
							}
						}
						
						
		    			
					}catch(Exception ignore) {}
					
					Set<String> assets = new HashSet<>();
					assets.add(assetid);					
					
					try {
	                    Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackid), false);
            			Calendar calendar = Calendar.getInstance();
            		    calendar.setTime(new Date());
            		    calendar.add(Calendar.DATE, 30);
            		    Date threshold = calendar.getTime();
            			if(logicalTR!=null && threshold.after(logicalTR)) {
            				String reason = "skip open lom ticket as coming(in 1 month) logical decom date in SNow";
            				LOG.INFO(this, reason);
							try {
    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
    	            		} catch (Exception e) {
    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
    	            		}
            				continue;
            			}
                    }catch(Exception ignore) {}
					
					try {	  
						if(StringUtils.endsWith(rackid, "00:00")) {
							String reason = "skip open lom ticket as rack is in storage location "+rackid; 
            				LOG.INFO(this, reason);
            				try {
    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
    	            		} catch (Exception e) {
    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
    	            		}
            				continue;
            			}            			
                    }catch(Exception ignore) {}
					
					
					try {
						EntityResult result = new EntityResult();
			    		result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
			    				"asset:" + assetid.toLowerCase(), 1, false);
			    		if(result.getTotalNum()==0){
			    			String rackid2 = StateServer.getInstance().rackOnAsset(assetid);
			    			if(StringUtils.isNotBlank(rackid2)){
			    				Entity entity = StateServer.getInstance().hardwares(rackid2,assetid).get("asset");
			    				result.setResult(entity);			
			    			}			    			
			    		}

			    		if(null != result && result.getTotalNum() == 1){
			    			Entity asset = result.getSingle();			    			
			    			if(StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "SUN") || StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "ORACLE")) {
								String reason = "skip open lom ticket as manufacturer is ORACLE";
		        				LOG.INFO(this, reason);
								try {
			            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
			            		} catch (Exception e) {
			            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_ticket_audit error, "+e.getMessage());	    	            			
			            		}
		        				continue;
		                    }
			    		}
						
					}catch(Exception ignore) {}
					
					try {
	        	        EntityResult result = StateServer.getInstance().asset(rackid, 
	        	            assetid, StateServer.SOURCE.DEFAULT);
	        	        Entity asset = result.getSingle();
	        	        if(asset!=null && !StringUtils.equalsIgnoreCase("IN SERVICE", asset.get(StateConstants.ASSETSTATUS))){
	        	        	String reason = "skip open lom ticket as asset not IN SERVICE";
	        				LOG.INFO(this, reason);
							try {
		            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
		            		} catch (Exception e) {
		            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_lom_ticket_audit error, "+e.getMessage());	    	            			
		            		}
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
														
							String sql = "SELECT assetid FROM reparo_orch.reparo_asset_alert_event_history where assetid=? and event_type='lom' and sub_type in ('Exist','Ping','Match','Login') and createTime < NOW() - INTERVAL 1 DAY and createTime >= NOW() - INTERVAL 3 DAY";
							List<LOMStatus> list = DBAccess.query(LOMStatus.class, sql, assetid);
			    			if(list!=null && list.size()>0) {
			    				desc +="(lasting more than 24 hours)";
			    			}else {			    				
			    				String reason = "skip open lom ticket as waiting time not enough(24h)";
	            				LOG.INFO(this, reason);
								try {
	    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
	    	            		} catch (Exception e) {
	    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
	    	            		}
	            				continue;
			    			}
			    			if(StringUtils.containsIgnoreCase(desc, "lom can not login") && (StringUtils.equalsIgnoreCase(rackid, "LVS:LVS05:01-0310:45:01") || StringUtils.equalsIgnoreCase(rackid, "LVS:LVS05:01-0310:46:01"))) {
			    				String reason = "skip open lom ticket as sub type is login and rack is in DCPX";
	            				LOG.INFO(this, reason);
								try {
	    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
	    	            		} catch (Exception e) {
	    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
	    	            		}
	            				continue;
			    			}
			    			if(StringUtils.isNotBlank(desc)) {
			    				desc = desc.replaceAll("lom can not login", "lom can not login or unable to get session");
			    			}
							LOG.INFO(this, String.format("ticket action created bmc ticket>>> for %s with size %s and desc %s", assetEntities.get(0).getName(), assetEntities.size(), desc));
							ticketId = TraceAndSnowService.getService().createLomAlertTicket(rackid, assetid, assetEntities, item, desc, !StringUtils.equalsIgnoreCase(computetype, "warm cache"));
							if(StringUtils.isNotBlank(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")){
								LOG.INFO(this, String.format("created bmc ticket for rack %s asset %s with healthstatus %s >>> %s", rackid, assetid, healthstatus, ticketId));
								jsonDetail.addProperty(TICKET, ticketId);
								openTicketMap.put(assetid, jsonDetail.toString());
								lomTicketCount = lomTicketRegionCount.get(region);
								if(lomTicketCount==null) {
									lomTicketRegionCount.put(region, 1);
								}else {
									lomTicketRegionCount.put(region, (lomTicketCount+1));
								}
							}else {
								String reason = "create lom ticket failed";
								if(StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")) {
									 reason = reason + " with reason "+ticketId;
								}
	            				LOG.INFO(this, reason);
								try {
	    	            			DBAccess.updateNewDB("insert into reparo_lom_ticket_audit (asset_id, reason) values ('"+assetid+"','"+reason+"') ON DUPLICATE KEY UPDATE date=now()");	    	            			
	    	            		} catch (Exception e) {
	    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());	    	            			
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
