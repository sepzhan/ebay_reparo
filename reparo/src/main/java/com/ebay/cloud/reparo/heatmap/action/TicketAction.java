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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
import com.ebay.cloud.reparo.heatmap.sel.SelManager;
import com.ebay.cloud.reparo.heatmap.sensor.PSUSensorUtil;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;


/**
 * deal with faulty alerts per item and type
 *
 */
public class TicketAction implements ActionHook {
    
	private String type;
	private String item;
	
	public static final String TARGETS = "target";
	public static final String TICKET = "ticket";
	
	
	public TicketAction(String type,String item) {
		this.type = type;
		this.item = item;

	}
    
	@Override
	public void processEvent(Map<String, EventAlert> eventMap, boolean checkExisting, boolean manual) {
		if(null  == eventMap || eventMap.isEmpty()){
			return;
		}
		//StorageManager storageManager = StorageFactory.createStorageManager();
		//List<EventAction> existingOpenActions = storageManager.getFaultyAlertsActions(null, Arrays.asList(this.type), Arrays.asList(this.item), null,null,false);
		//LOG.INFO(this,String.format("existing %s open actions before opening new tickets", existingOpenActions.size()));
		
		Map<String, List<EventAlert>> rackEventMap = new HashMap<>();
		processInternal(eventMap, rackEventMap, checkExisting, manual);
		
		/**
		 * 
		int assetGroupSize = PaasContext.getIntProperty("heatmap.ticket.asset.groups", 100);
		int currentGroupIndex = 0;
		StringBuffer assetBuffer = new StringBuffer();
		String cmsQuery = "";
		List<EventAlert> eventAlerts = new ArrayList<>(eventMap.values());
		int size = eventAlerts.size();
		LOG.INFO(this, String.format("start remediation actions for %s with item %s , num of alerts %s", type,item,size));
		for(int k = 0 ; k < size ; k++){
			String target = eventAlerts.get(k).getTarget();
			if(k/assetGroupSize == currentGroupIndex){
				if(k < size - 1){
					assetBuffer.append("\"").append(target).append("\",");
				}else{
					assetBuffer.append("\"").append(target).append("\"");
				}
			}else{
				int commaIndex = assetBuffer.lastIndexOf(",");
				if(commaIndex == assetBuffer.length() - 1){
					assetBuffer = assetBuffer.deleteCharAt(commaIndex);
				}
				cmsQuery = "Asset[@resourceId in ("+assetBuffer.toString()+")]{@resourceId,@parentTag}";
				loadChassis(chassisEventMap,eventMap,cmsQuery);
				assetBuffer = new StringBuffer();
				if(k < size - 1){
					assetBuffer.append("\"").append(target).append("\",");
				}else{
					assetBuffer.append("\"").append(target).append("\"");
				}
				currentGroupIndex++;
			}
		}
		cmsQuery = "Asset[@resourceId in ("+assetBuffer.toString()+")]{@resourceId,@parentTag}";
		loadChassis(chassisEventMap,eventMap,cmsQuery);
		LOG.INFO(this, String.format("total %s chassis ", chassisEventMap.size()));
		try {
			int groupSize = PaasContext.getIntProperty("heatmap.sensor.ticket.group.size", 20);
			int currentGroup = 0;
			int currentIndex = 0;
			final Map<String, List<EventAlert>> groupMap = new HashMap<>();
			ExecutorService executorService = PaasContext.newFixedThreadPool(10, 2000);
			List<Future<?>> futures = new ArrayList<>();
			for(Map.Entry<String, List<EventAlert>> entry : chassisEventMap.entrySet()){
				String chassis = entry.getKey();
				if(currentIndex / groupSize == currentGroup){
					groupMap.put(chassis, entry.getValue());
				}else{
					final Map<String, List<EventAlert>> tmpMap = new HashMap<>(groupMap);
					Future<?> future = executorService.submit(new Runnable() {
						@Override
						public void run() {
							openTickets(tmpMap);
						}
					});
					futures.add(future);
					groupMap.clear();
					groupMap.put(chassis, entry.getValue());
					++currentGroup;
				}
				currentIndex ++;
			}
			if(!groupMap.isEmpty()){
				futures.add(executorService.submit(new Runnable() {
					@Override
					public void run() {
						openTickets(groupMap);
					}
				}));
			}
			executorService.shutdown();
			for(Future<?> future : futures){
				try {
					future.get(10, TimeUnit.MINUTES);
				} catch (Exception e) {
					LOG.ERROR(this, e,"failure to open tickets");
				}
			}
			
			
			
		} catch (Exception e) {
			LOG.ERROR(this, e,"error querying assets chassis info");
		}
		**/
		/*
		Map<String,String> actionMap = new HashMap<>();
		JsonParser jsonParser = new JsonParser();
        Set<String> proceededSet = rackEventMap.keySet();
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
		}*/
		
	}
	/***
	 * 
	 * 
	 * for PSU alert
	 *                                                       ------alert1
	 *                 -------------assetxxx ----- ------alert2
	 *                 |                                     
	 *                 |
	 *                 |                                      ------alert1
	 *                 |-------------assetxxx ----- ------alert2
	 * chassis ---|
	 *                  -------------assetxxx ......
	 *                 |
	 *                 |
	 *                 |-------------assetxxx ....
	 * 
	 * 
	 * @param chassisEventMap
	 */
	/*
	private void openTickets(Map<String, List<EventAlert>> chassisEventMap){
		
		LOG.INFO(this, "start to open tickets for "+chassisEventMap.size()+" chassis");
		StorageManager storageManager = StorageFactory.createStorageManager();
		Map<String, String> chassisResolvedTicketMap = new HashMap<>();
		Map<String, String> chassisOpenTicketMap = new HashMap<>();
		Map<String, String> chassisPendingTicketMap = new HashMap<>();
		Map<String, String> chassisAssetsMap = new HashMap<>();
		List<EventAction> eventActions = storageManager.getFaultyAlertsActions(new ArrayList<>(chassisEventMap.keySet()), Arrays.asList(this.type), Arrays.asList(this.item), null,null,false);
		JsonParser jsonParser = new JsonParser();
		for(EventAction eAction : eventActions){
			String detail = eAction.getDetail();
			JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();
			String ticketId = jsonDetail.get(TICKET).getAsString();
			String assetids = jsonDetail.get(TARGETS).getAsString();
			String target = eAction.getTargetid();
			
			chassisAssetsMap.put(target, assetids);
			String ticketStatus = "unknow";
			try {
				if(PaasContext.isDev()){
					ticketStatus = "Resolved";
				}else{
					ticketStatus = TraceAndSnowService.getService().getTicketStatusForWorkflow(ticketId, "FIND_SASRV");
				}
			} catch (Exception e) {
				LOG.ERROR(this, e,"failure to query status of ticket "+ticketId);
			}
			LOG.DEBUG(this, String.format("status of ticket %s is %s", ticketId,ticketStatus));
			if(StringUtils.equalsIgnoreCase(ticketStatus, "Resolved") || StringUtils.equalsIgnoreCase(ticketStatus, "Closed")){
				chassisResolvedTicketMap.put(target, ticketId);
			}else{
				chassisPendingTicketMap.put(target,ticketId);
			}
		}

		int index = 0;
		for(Map.Entry<String, List<EventAlert>> entry : chassisEventMap.entrySet()){
			if(!PaasContext.isProduction()){
				if(index > 0){
					LOG.INFO(this, "only test ticket in pp env");
					break;
				}else{
					LOG.DEBUG(this, "only test - create ticket");
				}
			}
			String rackid = null;
			String chassis = entry.getKey();
			//random pick an asset to query its rack info
			EventAlert eventAlert = entry.getValue().get(0);
			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					"asset:" + eventAlert.getTarget().toLowerCase(), 1, false);
			if(null != result){
				rackid = result.getSingle().get(StateConstants.RACKID);
			}
			Map<String, List<FaultyAlert>> faultyAlertsMap = new HashMap<>();
			List<FaultyAlert> chassisFaultyAlerts = new ArrayList<>();
			for(EventAlert eAlert : entry.getValue()){
				chassisFaultyAlerts.addAll(eAlert.getFaultyAlerts());
			}
			for(FaultyAlert faultyAlert : chassisFaultyAlerts){
				String item = faultyAlert.getAlert().itemName();
				List<FAULTY_TYPE> faultyTypes = faultyAlert.getFaultyTypeList();
				if(faultyTypes.contains(FAULTY_TYPE.SENSOR_STATUS_ERROR) && (faultyTypes.contains(FAULTY_TYPE.CHASSIS_ERROR)  || faultyTypes.contains(FAULTY_TYPE.SEL_ERROR) )){
					List<FaultyAlert> tmpFaultyAlerts = null;
					if(faultyAlertsMap.containsKey(item)){
						tmpFaultyAlerts = faultyAlertsMap.get(item);
					}else{
						tmpFaultyAlerts = new ArrayList<>();
					}
					tmpFaultyAlerts.add(faultyAlert);
					faultyAlertsMap.put(item,tmpFaultyAlerts);
				}
			}
			
			if(chassisPendingTicketMap.containsKey(chassis)){
				LOG.DEBUG(this, "chassis "+chassis+" already have an open ticket "+chassisPendingTicketMap.get(chassis));
			}else{
				++index;
				for(Map.Entry<String, List<FaultyAlert>> itemEntry: faultyAlertsMap.entrySet()){
					String desc = itemEntry.getValue().get(0).getFaultyMessage();
					String item = itemEntry.getKey();
					Set<String> assets = new HashSet<>();
					boolean skipseedetail = false;
					String seedetailAsset = null;
					for(FaultyAlert fAlert : itemEntry.getValue()){
						EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+fAlert.getAlert().getTarget().toLowerCase(), 1, false);
						if(null != indexedResult && indexedResult.getTotalNum() ==1){
							if("seedetail".equalsIgnoreCase(indexedResult.getSingle().get(StateConstants.HEALTHSTATUS))
									|| "techrefresh".equalsIgnoreCase(indexedResult.getSingle().get(StateConstants.CAPACITY_SUBSTATE))){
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
						LOG.INFO(this, "skip open tickets on SeeDetail or TechRefresh assets :" +seedetailAsset);
						continue;
					};
					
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
							LOG.INFO(this, "cms query : "+cmsQueryBuffer.toString());
							JsonArray assetsResult = jsonParser.parse(assetQueryResponse).getAsJsonObject().get("result").getAsJsonArray();
							List<Entity> assetEntities = new ArrayList<>();
							for(int j = 0 ; j < assetsResult.size() ; j++){
								JsonObject assetJson = assetsResult.get(j).getAsJsonObject();
								Entity assetEntity = new Entity("", "", assetJson.get("resourceId").getAsString());
								assetEntity.set(StateConstants.TAG, assetJson.get("assetTag").getAsString());
								assetEntity.set(StateConstants.SERIAL, assetJson.get("serial").getAsString());
								assetEntities.add(assetEntity);
							}
							
							CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
							CMSClientContext context = new CMSClientContext();
							String chassisQuery = "Asset[@assetTag=\""+chassis+"\"]{@resourceId,@serial,@locationCode,@parentTag,@assetType}";
							List<GenericCMSEntity> entities = cmsClient.getEntities(chassisQuery, context);
							if(null != entities && !entities.isEmpty() && entities.size() == 1){
								GenericCMSEntity entity = entities.get(0);
								String chassisSerial = entity.getFieldValue("serial").toString();
								String chassisParentTag = entity.getFieldValue("parentTag").toString();
								String chassisLocation = entity.getFieldValue("locationCode").toString();
								String assetType = entity.getFieldValue("assetType").toString();
								if(StringUtils.equalsIgnoreCase(assetType, "Server Chassis")){
									ticketId = TraceAndSnowService.getService().createSensorChassisAlertTicket(rackid, chassis, chassisSerial, chassisParentTag, chassisLocation, assetEntities,  item, desc, null,true);
									if(StringUtils.isNotBlank(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")){
										LOG.INFO(this, String.format("created ticket %s for %s issue on chassis %s", ticketId,item,chassis));
										jsonDetail.addProperty(TICKET, ticketId);
										chassisOpenTicketMap.put(chassis, jsonDetail.toString());
									}
								}else{
									LOG.INFO(this, String.format("asset with tag %s is not a chassis but a %s and need to open ticket on the asset directly", chassis, assetType));
									List<EventAction> assetEventActions = storageManager.getFaultyAlertsActions(new ArrayList<>(assets), Arrays.asList(this.type), Arrays.asList(this.item), null,null,false);
									if(null != assetEventActions && !assetEventActions.isEmpty()){
										for(EventAction eAction : assetEventActions){
											String detail = eAction.getDetail();
											JsonObject detailJson = jsonParser.parse(detail).getAsJsonObject();
											String assetTicketId = detailJson.get(TICKET).getAsString();
											String target = eAction.getTargetid();
											String ticketStatus = "unknow";
											try {
												if(PaasContext.isDev()){
													ticketStatus = "Resolved";
												}else{
													ticketStatus = TraceAndSnowService.getService().getTicketStatusForWorkflow(assetTicketId, "FIND_SASRV");
												}
											} catch (Exception e) {
												LOG.ERROR(this, e,"failure to query status of ticket "+assetTicketId);
											}
											LOG.DEBUG(this, String.format("status of ticket %s is %s", assetTicketId,ticketStatus));
											if(StringUtils.equalsIgnoreCase(ticketStatus, "Resolved") || StringUtils.equalsIgnoreCase(ticketStatus, "Closed")){
												chassisResolvedTicketMap.put(target, assetTicketId);
											}else{
												chassisPendingTicketMap.put(target,assetTicketId);
											}
											
										}
									}
									for(Entity assetEntity :  assetEntities){
										String assetid = assetEntity.getName();
										String serialNum = assetEntity.get(StateConstants.SERIAL);
										
										if(chassisPendingTicketMap.containsKey(assetid)){
											LOG.INFO(this, String.format("ticket % already opened on asset %s", chassisPendingTicketMap.get(assetid),assetid));
										}else{
											String assetTicket = TraceAndSnowService.getService().createSensorChassisAlertTicket(rackid, assetid, serialNum, chassis, null, Arrays.asList(assetEntity),  item, desc, null,false);
											if(StringUtils.isNotBlank(assetTicket)){
												LOG.INFO(this, String.format("created ticket %s for %s issue on chassis %s", assetTicket,item,assetid));
												jsonDetail.addProperty(TICKET, assetTicket);
												jsonDetail.addProperty(TARGETS, assetid);
												chassisOpenTicketMap.put(assetid, jsonDetail.toString());
											}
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
		if(!chassisOpenTicketMap.isEmpty()){
			storageManager.updateOrCreateFaultyAlertsAction(chassisOpenTicketMap, this.type, this.item, "insert");
			LOG.INFO(this, String.format("created %s tickets", chassisOpenTicketMap.size()));
		}
		if(!chassisResolvedTicketMap.isEmpty()){
			storageManager.updateOrCreateFaultyAlertsAction(chassisResolvedTicketMap, this.type, this.item, "update");
			LOG.INFO(this, String.format("resolved %s tickets", chassisResolvedTicketMap.size()));
		}
	
	}

	
	private void loadChassis(Map<String, List<EventAlert>> chassisEventMap,Map<String, EventAlert> eventMap,String cmsQuery){
		try {
			
			String chassisResponse = NetworkUtil.performCMS(cmsQuery, null, OpType.GET, null,
					null, null, null, MetricConstants.CMS_BATCHQUERY_TIMEOUT, true, null, null);
			JsonParser jParser = new JsonParser();
			JsonArray assetChassisArray = jParser.parse(chassisResponse).getAsJsonObject().get("result").getAsJsonArray();
			LOG.DEBUG(this, String.format("loaded %s chassis with cms query %s", assetChassisArray.size(),cmsQuery));
			for(int i = 0; i < assetChassisArray.size() ; i++){
				JsonObject assetChassis = assetChassisArray.get(i).getAsJsonObject();
				String chassis = assetChassis.get("parentTag").getAsString();
				String asset = assetChassis.get("resourceId").getAsString();
				EventAlert event = eventMap.get(asset);
				List<EventAlert> chassisEvents = null;
				if(chassisEventMap.containsKey(chassis)){
					chassisEvents = chassisEventMap.get(chassis);
				}else{
					chassisEvents = new ArrayList<>();
				}
				chassisEvents.add(event);
				chassisEventMap.put(chassis, chassisEvents);
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e,"error loading chassis info");
		}

	}
	*/
	
	private void processInternal(Map<String, EventAlert> eventMap, Map<String, List<EventAlert>> rackMap, boolean checkExisting, boolean manual) {
		groupAssetByRack(eventMap, rackMap);
		openRackLevelTicket(rackMap, checkExisting, manual);
		
	}
	
	private void groupAssetByRack(Map<String, EventAlert> eventMap, Map<String, List<EventAlert>> rackEventAlertMap) {
		
		ArrayList<String> skuList = new ArrayList<String>();
		skuList.add("P2G5-HP-XL230-CFG".toUpperCase());
		skuList.add("BD2G4-Dell-DCS8420G-CFG".toUpperCase());
		skuList.add("GPU3G5-HP-XL270-CFG".toUpperCase());
		skuList.add("BD1G4-Dell-DCS8420G-CFG".toUpperCase());
		
		for(Map.Entry<String, EventAlert> entry : eventMap.entrySet()) {
			String assetid = entry.getKey();
			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					"asset:" + assetid.toLowerCase(), 1, false);
			String rackid = null;
			String sku = null;
			String targetid = null;
			if(result!=null && result.getTotalNum()>0) {
				rackid = result.getSingle().get(StateConstants.RACKID);
				sku = result.getSingle().get(StateConstants.SKU);
			}
			if(StringUtils.isBlank(rackid)) {
				rackid = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
			}
			
			if(StringUtils.isBlank(sku) && StringUtils.isNotBlank(rackid)) {
				sku = StateServer.getInstance().getSkuByRack(rackid, StateServer.SOURCE.DEFAULT);
			}
			
			targetid = rackid;
			if((StringUtils.isBlank(sku) || !skuList.contains(sku.toUpperCase())) || StringUtils.isBlank(targetid)) {
				String tag = StateServer.getInstance().getChassisTagByAsset(assetid);
				if(StringUtils.isNotBlank(tag)) {
					targetid =  tag;
				}else {
					targetid = assetid;
				}
			}
			if(StringUtils.isBlank(targetid)) {
				targetid = assetid;
			}
			if (rackEventAlertMap.containsKey(targetid)) {
				rackEventAlertMap.get(targetid).add(entry.getValue());
			} else {
				rackEventAlertMap.put(targetid, new ArrayList<EventAlert>());
				rackEventAlertMap.get(targetid).add(entry.getValue());
			}
			
			
		}
		
		
	}
	
	
	private void openRackLevelTicket(Map<String, List<EventAlert>> rackEventAlertMap, boolean checkExisting, boolean manual) {
		
		LOG.INFO(this, "start to open tickets for "+rackEventAlertMap.size()+" rack");
		StorageManager storageManager = StorageFactory.createStorageManager();
		Map<String, String> resolvedTicketMap = new HashMap<>();
		Map<String, String> openTicketMap = new HashMap<>();
		Map<String, String> pendingTicketMap = new HashMap<>();
		JsonParser jsonParser = new JsonParser();
		if(checkExisting) {
			List<EventAction> eventActions = storageManager.getFaultyAlertsActions(null, Arrays.asList(this.type), Arrays.asList(this.item), null,null,false);
			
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
					LOG.ERROR(this, e,"failure to query status of ticket "+ticketId);
				}
				LOG.DEBUG(this, String.format("status of ticket %s is %s", ticketId,ticketStatus));
				if(StringUtils.equalsIgnoreCase(ticketStatus, "Resolved") || StringUtils.equalsIgnoreCase(ticketStatus, "Closed")){				
					resolvedTicketMap.put(target, ticketId);
				}else if (StringUtils.isBlank(ticketStatus)) {				
					try{			        
				        String error = SnowClient.getService().querySTDRequestErrorByTransactionId(ticketId);
				        if(StringUtils.isNotBlank(error)){
				        	resolvedTicketMap.put(target, ticketId);
				        }
		        	}catch(Exception ignore){}
					
				}else{
					pendingTicketMap.put(target,ticketId);
				}
			}
			
			/*
			try {
				if(pendingTicketMap.size()>0) {
					for (String rackId:pendingTicketMap.keySet()) {
						if(!rackEventAlertMap.entrySet().contains(rackId)) {
							String ticketId = pendingTicketMap.get(rackId);						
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
	            						TraceAndSnowService.getService().updateTicket(ticketId, "RESOLUTION", "sensor is back to healthy");
	                		    	}
	 
	                    		}
	                		}
							
	
						}
					}
				}
			}catch(Exception ignore) {}
			*/
		}
		int index = 0;
		int batteryTicketCount = 1;
		int batteryTicketLimit = 10;
		for(Map.Entry<String, List<EventAlert>> entry : rackEventAlertMap.entrySet()){
			if(!PaasContext.isProduction()){
				if(index > 0){
					LOG.INFO(this, "only test ticket in pp env");
					break;
				}else{
					LOG.DEBUG(this, "only test - create ticket");
				}
			}
			String rackid = entry.getKey();
			LOG.INFO(this, "Snow createSensorRackAlertTicket start on target: "+ rackid);
			
			Map<String, List<FaultyAlert>> faultyAlertsMap = new HashMap<>();
			List<FaultyAlert> chassisFaultyAlerts = new ArrayList<>();
			for(EventAlert eAlert : entry.getValue()){
				chassisFaultyAlerts.addAll(eAlert.getFaultyAlerts());
			}
			for(FaultyAlert faultyAlert : chassisFaultyAlerts){
				String item = faultyAlert.getAlert().itemName();
				List<FAULTY_TYPE> faultyTypes = faultyAlert.getFaultyTypeList();
				if(faultyTypes.contains(FAULTY_TYPE.SENSOR_STATUS_ERROR)){
					List<FaultyAlert> tmpFaultyAlerts = null;
					if(faultyAlertsMap.containsKey(item)){
						tmpFaultyAlerts = faultyAlertsMap.get(item);
					}else{
						tmpFaultyAlerts = new ArrayList<>();
					}
					tmpFaultyAlerts.add(faultyAlert);
					faultyAlertsMap.put(item,tmpFaultyAlerts);
				}
			}
			
			if(pendingTicketMap.containsKey(rackid)){
				LOG.INFO(this, "rack "+rackid+" already have an open ticket "+pendingTicketMap.get(rackid));
			}else{
				++index;
				
				for(Map.Entry<String, List<FaultyAlert>> itemEntry: faultyAlertsMap.entrySet()){
					String desc = "";
					try {
						for (FaultyAlert item: itemEntry.getValue()) {
							desc += (item.getFaultyMessage()+"  ");
						}	
					}catch(Exception e) {
						desc = itemEntry.getValue().get(0).getFaultyMessage();
					}
					String item = itemEntry.getKey();
					
					if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName()) && batteryTicketCount>batteryTicketLimit) {
						LOG.INFO(this, "skip open battery ticket on rack "+rackid+" as limit reached>>" +batteryTicketLimit);
						continue;
					};
					
					Set<String> assets = new HashSet<>();
					boolean skipseedetail = false;
					boolean skipnondell = false;
					String seedetailAsset = null;
					String nondellAsset = null;
					String sku = null;
					for(FaultyAlert fAlert : itemEntry.getValue()){
						EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+fAlert.getAlert().getTarget().toLowerCase(), 1, false);
						if(null != indexedResult && indexedResult.getTotalNum() ==1){
							try {
								if(StringUtils.isBlank(sku)) {
									sku = indexedResult.getSingle().get(StateConstants.SKU);
								}
							}catch(Exception ignore) {}
							if("seedetail".equalsIgnoreCase(indexedResult.getSingle().get(StateConstants.HEALTHSTATUS)) || "techrefresh".equalsIgnoreCase(indexedResult.getSingle().get(StateConstants.CAPACITY_SUBSTATE))){
								skipseedetail = true;
								seedetailAsset = fAlert.getAlert().getTarget();
								break;
							}else if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName()) && !StringUtils.containsIgnoreCase(indexedResult.getSingle().get(StateConstants.MANUFACTURER), "dell")){
//								skipnondell = true;
//								nondellAsset = fAlert.getAlert().getTarget();
//								break;
							}else if(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())) {
								try {								
					    			Entity asset = indexedResult.getSingle();			    			
					    			if(StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "SUN") || StringUtils.equalsIgnoreCase(asset.get(StateConstants.MANUFACTURER), "ORACLE")) {
					    				LOG.INFO(this,"Not creating new PSU ticket as manufacturer is ORACLE>>>"+fAlert.getAlert().getTarget());										
				        				continue;
				                    }					    											
								}catch(Exception ignore) {}
								
								try {								
					    			Entity asset = indexedResult.getSingle();			    			
					    			if(StringUtils.equalsIgnoreCase(asset.get(StateConstants.CAPACITY_SUBSTATE), "FailinPlace")) {
					    				LOG.INFO(this,"Not creating new PSU ticket as capacity substate is FailinPlace>>>"+fAlert.getAlert().getTarget());										
				        				continue;
				                    }					    											
								}catch(Exception ignore) {}
								
								try {
									JSONObject assetUserData = StateServer.getInstance().getReparoUserData(fAlert.getAlert().getTarget());
									if (assetUserData != null && StringUtils.containsIgnoreCase(assetUserData.toString(),"harvest_open\":true")) {
	                            		Pattern p = Pattern.compile(".*harvest_part\":\"(.*?)\".*");
	                            		Matcher m = p.matcher(assetUserData.toString());
	                            		if(m.matches()) {
	                            			String part = m.group(1);
	                            			if(StringUtils.startsWithIgnoreCase(part, "PSU")) {
	                            				continue;
	                            			}
	                            		}
									}
								}catch(Exception ignore) {}
								
								try {
				                    Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(rackid), false);
			            			Calendar calendar = Calendar.getInstance();
			            		    calendar.setTime(new Date());
			            		    calendar.add(Calendar.DATE, 30);
			            		    Date threshold = calendar.getTime();
			            		    String assetid = fAlert.getAlert().getTarget();
			            			if(logicalTR!=null && threshold.after(logicalTR)) {
			            				LOG.INFO(this,"Not creating new PSU ticket as coming(in 1 month) logical decom date in SNow>>>"+assetid);
			            				continue;
			            			}
			                    }catch(Exception ignore) {}

								try {
									String assetid = fAlert.getAlert().getTarget();
									String rackid2 = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
									EntityResult result = StateServer.getInstance().asset(rackid2, assetid, StateServer.SOURCE.DEFAULT);
									Entity asset = result.getSingle();
									if (StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())){
										BMC bmc = new BMC(rackid2, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC),
												asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
										String response = bmc.exeCommonIPMICommand("power status", 15, 1);
										if(StringUtils.containsIgnoreCase(response, "power is off")){
											LOG.INFO(this, assetid + "skipped psu check powerstatus is off for "+assetid+">>>"+fAlert.getFaultyMessage());
											continue;
										}
									}
								}catch(Exception ignore) {}
								
								//NSE-8061 Update PSU scan to disregard unit off tag
								/*
								if((StringUtils.containsIgnoreCase(fAlert.getFaultyMessage(),"[unit is off]") || StringUtils.containsIgnoreCase(fAlert.getFaultyMessage(),"[OFF]"))&& StringUtils.containsIgnoreCase(fAlert.getFaultyMessage(),"[Module")) {
									try {
										String assetid = fAlert.getAlert().getTarget();
										LOG.INFO(this, assetid + "skipped psu check [unit is off] for "+assetid+">>>"+fAlert.getFaultyMessage());
						            	continue;
									}catch(Exception ignore) {}
								}*/
								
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
					if(skipnondell && StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())) {
						//LOG.INFO(this, "skip open battery ticket on non dell asset " +nondellAsset+ "for rack " +rackid);
						//continue;
					};
					
					try {	                    
            			if(StringUtils.endsWith(rackid, "00:00")) {
            				LOG.INFO(this,"Not creating new PSU ticket as rack is in storage location "+rackid);
            				continue;
            			}
                    }catch(Exception ignore) {}
					
					if(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())) {
						try {
							List<BMCFade> assets2 = new ArrayList<BMCFade>();
							if(assets.size()>0) {
								ArrayList<String> aList = new ArrayList<String>();
								aList.addAll(assets);
								assets2 = HeatMapUtil.loadAssetsBMC(aList);
							}
							SensorCollector sensorCollector = new SensorCollector();
							List<String> okList = sensorCollector.bulkCheckPSUFaults(assets2);
							if(okList!=null) {
								for(String a: okList) {
									assets.remove(a);
									LOG.INFO(this, "skip open PSU ticket on asset as recheck passed: " +a);
								}
							}
							
						}catch(Exception ignore) {}
					}
					
					if(assets.size()==0) {
						LOG.INFO(this, "skip open tickets on empty assets :" +rackid);
						continue;
					};
					
					String ticketId = null;
					JsonObject jsonDetail = new JsonObject();
					jsonDetail.addProperty(TARGETS, StringUtils.join(assets, ","));
					try {
						if(!PaasContext.isProduction()){
							ticketId = "SASRV"+new Random().nextInt(1000);
						}else{
							LOG.INFO(this, "Create sensor alerts ticket for target start: "+rackid);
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
							
							
							/////////////////////////
							
							
							if(StringUtils.equalsIgnoreCase(item, SENSOR.PSU.getName())) {
								StringBuffer tBuffer = new StringBuffer();
								String detail = ""; 
								try {
									detail = itemEntry.getValue().get(0).getFaultyMessage();
									detail = detail.substring(0, detail.indexOf("issued assets"))+"Issued assets:";
								}catch(Exception ignore) {}
								
								
								
								tBuffer.append("SKU: ").append(sku).append("\n\n");
								tBuffer.append(detail).append("\n");
								for(Entity assetEntity: assetEntities){					        	
						        	tBuffer.append(assetEntity.getName()).append("\t").append(assetEntity.get(StateConstants.SERIAL)).append("\t").append(assetEntity.get(StateConstants.TAG)).append("\n");
						        }
						        
								tBuffer.append("\n").append("Sensor readings: ").append("\n");
								
								List<String> typeList = new ArrayList<String>();
								typeList.add(SENSOR.PSU.getName());
								List<String> assetList2 = new ArrayList<String>();
								for(Entity assetEntity: assetEntities){					        	
						        	assetList2.add("'"+assetEntity.getName()+"'");
						        }
								
								ArrayList<String> optionList = new ArrayList<String>();
								try {								
									Entity skuconfig = SKUHelper.getSkuSensorConfiguration(sku);
									List<Entity> componEntities = skuconfig
											.getChildren("ComponentConfigurations");
									if (null != componEntities && componEntities.size() != 0) {
										for (Entity comp : componEntities) {
											if (StringUtils.equalsIgnoreCase(comp.get("component"),
													"PSU")) {
												List<Entity> cpDetails = comp
														.getChildren("configurationDetails");
												if (null != cpDetails && cpDetails.size() != 0) {
													for (Entity it : cpDetails) {
														String option = it.get("value");
														if (StringUtils.isNotBlank(option)) {
															optionList.add(option);
														}
													}
												}
											}
										}
									}
								} catch (Exception ignore) {}
								
								
								SelManager selManager  = new SelManager();
								List<Entity> selEntities = selManager.searchSDR("", typeList, assetList2);
								boolean allOK = true;
								boolean isPmInfo = false;
								for (Entity sel: selEntities) {
									try {
										tBuffer.append(sel.getName()).append("\n");
										JsonParser jParser = new JsonParser();
										JsonArray selItems = jParser.parse(sel.get("selItems")).getAsJsonArray();
										Iterator<JsonElement> itemIterator = selItems.iterator();
										while(itemIterator.hasNext()) {
											JsonObject selObj =itemIterator.next().getAsJsonObject();
											String name = selObj.get("name").getAsString();
											String nameA = PSUSensorUtil.getSensorName(name);
											if(!PSUSensorUtil.isConfigured(optionList, nameA)) {
												continue;
											}
											if(StringUtils.containsIgnoreCase(nameA, "[Module")) {
												isPmInfo = true;
											}
											String status = selObj.get("status").getAsString();
											String value = selObj.get("value").getAsString();
											if(!PSUSensorUtil.isHealthy(nameA, status, value)) {
												allOK = false;
											}
											String checkTime = selObj.get("checkTime").getAsString();
											tBuffer.append(name).append(" | ").append(status).append(" | ").append(value).append(" | ").append(checkTime).append("").append("\n");
										}
										tBuffer.append("\n");
									}catch(Exception ignore) {}
								}
								
								if(allOK) {
									LOG.INFO(this, "skip open tickets on allOK assets :" +rackid);
									continue;
								}
								try {
									if(isPmInfo) {
										for(String assetid: assetList2) {
											assetid = assetid.substring(1,assetid.length()-1);
											String rackid2 = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
											EntityResult result = StateServer.getInstance().asset(rackid2, assetid, StateServer.SOURCE.DEFAULT);
								            Entity asset = result.getSingle();
								        	BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
													asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
								        	
											String response = bmc.exeSMCIPMICommand("pminfo", 40, 1);
											if(StringUtils.isNotBlank(response)) {
												tBuffer.append("\n").append(response).append("\n");
											}
																					
										}
									}
								}catch(Exception ignore) {}
								
								
								desc = tBuffer.toString();
								
								
							}
							///////////////////////////////////
							
							
							if(Validator.isRack(rackid)) {
								LOG.INFO(this, "Snow createSensorRackAlertTicket start on target: for rack>>>"+ rackid);
								String locationCode = Validator.getRackLocation(rackid);
								CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
								CMSClientContext context = new CMSClientContext();
								String chassisQuery = "Asset[@locationCode=\""+locationCode+"\" and @assetType=\"Rack\"]{@serial, @assetTag}";
								List<GenericCMSEntity> entities = cmsClient.getEntities(chassisQuery, context);
								if (null != entities && entities.size() == 1) {
									String serialNum = entities.get(0).getFieldValue("serial").toString();
									String rackTag = entities.get(0).getFieldValue("assetTag").toString();
									ticketId = TraceAndSnowService.getService().createSensorRackAlertTicket(rackid, rackTag, assetEntities, serialNum, item, desc, null, manual);
									boolean success = true;
									LOG.INFO(this, "Snow createSensorRackAlertTicket start on target: for rack>>>"+ rackid+">>>"+ticketId);
									if(StringUtils.isBlank(ticketId)) {
										success = false;
									}
									if(StringUtils.isNotBlank(ticketId)){
							        	try{
									        Thread.sleep(5000);
									        String error = SnowClient.getService().querySTDRequestErrorByTransactionId(ticketId);
									        if(StringUtils.isNotBlank(error)){
									        	LOG.ERROR(this, "Snow createSensorRackAlertTicket failed on target: for rack>>>"+ rackid +">>>"+error);
									        	success = false;
									        }
							        	}catch(Exception ignore){}
							        }
									LOG.INFO(this, "Snow createSensorRackAlertTicket start on target: "+ rackid+">>>"+ticketId+">>>"+success);
									if(success) {
										String tNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketId);
										if(StringUtils.isNotBlank(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")){
											LOG.INFO(this, String.format("created ticket for PSU issue on target %s>>>%s", rackid, StringUtils.isNotBlank(tNumber)?(tNumber+"("+ticketId+")"):ticketId));
											jsonDetail.addProperty(TICKET, ticketId);
											openTicketMap.put(rackid, jsonDetail.toString());
											if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())) {
												batteryTicketCount ++;
											}
										}
									}
								}
							}else {
								LOG.INFO(this, "Create sensor alerts ticket for target start2:"+rackid);
								String targetid = rackid;
								if(Validator.isAsset(targetid)) {
									rackid = StateServer.getInstance().getRack(targetid,SOURCE.CMS);
								}else {
									rackid = StateServer.getInstance().getRackIdByChassis(targetid);
								}
								ticketId = TraceAndSnowService.getService().createSensorRackAlertTicket(rackid, targetid, assetEntities, "notracklevel", item, desc, null, manual);
								boolean success = true;
								if(StringUtils.isBlank(ticketId)) {
									success = false;
								}
								if(StringUtils.isNotBlank(ticketId)){
						        	try{
								        Thread.sleep(5000);
								        String error = SnowClient.getService().querySTDRequestErrorByTransactionId(ticketId);
								        if(StringUtils.isNotBlank(error)){
								        	LOG.ERROR(this, "Snow createSensorRackAlertTicket failed on target: "+ targetid +">>>"+error);
								        	success = false;
								        }
						        	}catch(Exception ignore){}
						        }
								if(success) {
									String tNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketId);
									if(StringUtils.isNotBlank(ticketId) && !StringUtils.startsWithIgnoreCase(ticketId, "Failure creating ticket")){
										LOG.INFO(this, String.format("created ticket for PSU issue on target %s>>>%s", targetid, StringUtils.isNotBlank(tNumber)?(tNumber+"("+ticketId+")"):ticketId));
										jsonDetail.addProperty(TICKET, ticketId);
										openTicketMap.put(targetid, jsonDetail.toString());
										if(StringUtils.equalsIgnoreCase(item, SENSOR.BATTERY.getName())) {
											batteryTicketCount ++;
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
