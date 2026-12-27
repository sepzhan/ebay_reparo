package com.ebay.cloud.reparo.api.v2;

import java.sql.Date;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.Consumes;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.heatmap.MetricManagerFade;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.action.EventAction;
import com.ebay.cloud.reparo.heatmap.action.TicketAction;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlertRecord;
import com.ebay.cloud.reparo.heatmap.report.HeatMapReport;
import com.ebay.cloud.reparo.heatmap.sel.SELCollector;
import com.ebay.cloud.reparo.heatmap.sel.SelManager;
import com.ebay.cloud.reparo.heatmap.sel.SelManager.ContainFilter;
import com.ebay.cloud.reparo.heatmap.sel.SelManager.RangeFilter;
import com.ebay.cloud.reparo.heatmap.sel.SelManager.SelFilter;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.PSUSensorUtil;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCache;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.sensor.SensorManager;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.jobs.EmailNotify;
import com.ebay.cloud.reparo.lcm.LifeCycleManager.AssetHealthStatus;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import edu.emory.mathcs.backport.java.util.Collections;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path("/v2/heatmap")
public class HeatMap {

	@GET
	@Produces("application/json")
	@Path("assetalert/{assetid}")
	public Response assetAlerts(@PathParam("assetid")String assetid,@QueryParam("types")String types,@QueryParam("callback") String callback, @QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/helpers/metricsalert.jsp";
		EntityResponse response = new EntityResponse("assetmetricalerts", null, uriInfo, headers, hReq);
		Entity metricEntity = new Entity("metrics", "metrics", assetid);
		try {
			MetricManagerFade metricManagerFade = new MetricManagerFade();
			metricManagerFade.setMetricTypes(Arrays.asList(types.split(",")));
			List<Alert> alerts = metricManagerFade.getAssetAlerts(assetid);
			if(null != alerts && !alerts.isEmpty()){
				for(Alert alert: alerts){
					metricEntity.set(alert.alertName(), alert.alertStatus());
				}
			}
			// determine whether  items is  faulty or not
			StorageManager sManager = StorageFactory.createStorageManager();
			List<String> faultyItems = new ArrayList<>();
			Map<String,EventAlert> eventAlertMap = sManager.getFaultEvents(Arrays.asList(assetid), Arrays.asList(types.split(",")), null, null, null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
			if(null != eventAlertMap && eventAlertMap.containsKey(assetid)){
				List<FaultyAlert> faultyAlerts = eventAlertMap.get(assetid).getFaultyAlerts();
				for(FaultyAlert fAlert : faultyAlerts){
					faultyItems.add(fAlert.getAlert().alertName());
				}
			}
			if(!faultyItems.isEmpty()){
				metricEntity.set("faultyitems", StringUtils.join(faultyItems, ","));
			}
			response.setStatusMessage(PaasStatus.OK, "loaded asset alerts");
		} catch (Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, "load alert error "+e.getMessage());
		}
		response.setResult(new EntityResult(metricEntity));
		return response.finish(output, callback, page);
	}
	
	
	@POST
	@Produces("application/json")
	@Path("realtime/sensors")
	public Response realtimeSensors(
			@FormParam("racks")String racks,			
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers,
			@Context UriInfo uriInfo,
			@Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("heatmapmetrics", null, uriInfo, headers, hReq);
		if (StringUtils.isBlank(output)) {
			output = "json";
		}
		try {
			if(StringUtils.isBlank(racks)) {				
				response.setResult(new EntityResult());
				response.setStatusMessage(PaasStatus.BADREQUEST, "invalid input. racks is null.");
				return response.finish(output, callback, null);
			}
			List<String> rackList = Arrays.asList(racks.split(","));
			String msg = "";
			
			for(int i=0; i<rackList.size(); i++) {
				String rack = rackList.get(i);
				if(Validator.isRoomLocation(rack) || Validator.isRowLocation(rack)) {
					rack = Validator.getIdFromLocation(rack);
					rackList.set(i, rack);
				}
				if(!Validator.isRack(rack.trim()) && !Validator.isLocation(rack.trim()) && !Validator.isRackRow(rack.trim()) 
						&& !Validator.isRackRoom(rack.trim()) && !Validator.isAsset(rack.trim())) {
					msg+=(rack+" is not a valid location/rack/row/room/asset id;");
				}
			}
			if(StringUtils.isNotBlank(msg)) {
				response.setResult(new EntityResult());
				response.setStatusMessage(PaasStatus.BADREQUEST, msg);
				return response.finish(output, callback, null);
			}
			SensorCollector sensorCollector = new SensorCollector();
			List<Entity> result = new ArrayList<Entity>();
			List<String> assetIdList = new ArrayList<String>();
			Map<String,String> rackUnitNoMap = new HashMap<String,String>();
			Map<String,String> assetTagMap = new HashMap<String,String>();
			for(String rack: rackList) {
				if(StringUtils.isNotBlank(rack)) {
					rack = rack.trim();
					if (Validator.isLocation(rack)) {
						rack = Validator.getRack(rack);
					}
					if(StringUtils.isNotBlank(rack)) {
						rack = rack.toUpperCase();
					}
					List<Entity> assetList = null;
					if(Validator.isRack(rack)) {
						assetList = StateServer.getInstance().getAllAssetsWithinSameRack(rack);
					}else if(Validator.isRackRow(rack)) {
						assetList = StateServer.getInstance().getAllAssetsWithinSameRackRow(rack);
					}else if(Validator.isRackRoom(rack)) {
						assetList = StateServer.getInstance().getAllAssetsWithinSameRackRoom(rack);
					}else if(Validator.isAsset(rack)) {
						assetList = StateServer.getInstance().getAsset(rack);
					}
										
					if (assetList != null) {
						for (Entity asset : assetList) {
							String assetId = asset.get("resourceId");							
							if(Validator.isAsset(assetId)) {
								assetIdList.add(assetId);								
								rackUnitNoMap.put(assetId, asset.get("rackUnitNo"));
								assetTagMap.put(assetId, asset.get("tag"));
							}
						}
					}									
				}
			}
			ArrayList<String> limitedAssets = new ArrayList<String>();
			if(assetIdList.size()>0) {
				String sql = "select asset_id as assetid from reparo_lom_visit_log where latest_date > DATE_SUB(NOW(), INTERVAL 10 MINUTE)";    		
	    		try {
	    			List<PayloadRecord> rList = DBAccess.queryNewDB(PayloadRecord.class,sql);	    			
	    			for(PayloadRecord r: rList) {
	    				limitedAssets.add(r.getAssetid());
	    			}	    			
	    		} catch (Exception e) {
	    			LOG.ERROR(IPMIStatusAccess.class, "query reparo_lom_visit_log error, "+e.getMessage());	    			
	    		}
			}
			
			Map<String,String> reasonMap = new HashMap<String,String>();
			if(assetIdList.size()>0) {
				String sql = "select asset_id as assetid, reason as payload from reparo_lom_ticket_audit where date > DATE_SUB(NOW(), INTERVAL 30 DAY)";    		
	    		try {
	    			List<PayloadRecord> rList = DBAccess.queryNewDB(PayloadRecord.class,sql);	    			
	    			for(PayloadRecord r: rList) {
	    				if(StringUtils.isNotBlank(r.getPayload())) {
	    					reasonMap.put(r.getAssetid(), r.getPayload());
	    				}
	    			}	    			
	    		} catch (Exception e) {
	    			LOG.ERROR(IPMIStatusAccess.class, "query reparo_lom_ticket_audit error, "+e.getMessage());	    			
	    		}
			}
			
			if(assetIdList.size()>0) {
				List<BMCFade> assets = HeatMapUtil.loadAssetsBMC(assetIdList);				
				sensorCollector.bulkFetchSensorMetrics(assets, limitedAssets, reasonMap);
				for(BMCFade at: assets) {
					Entity ate = at.getMetricEntity();
					ate.set("assetid", at.getAssetId());
					ate.set("rackid",at.getRackid());
					ate.set("location",Validator.getRackLocation(at.getRackid()));
					ate.set("rackUnitNo",rackUnitNoMap.get(at.getAssetId()));
					ate.set("assetTag",assetTagMap.get(at.getAssetId()));
					result.add(ate);
				}
			}
		
			EntityResult pageResult = new EntityResult(result);			
			response.setResult(pageResult);
			response.setStatusMessage(PaasStatus.OK, "");
		} catch (Exception e) {
			response.setResult(new EntityResult());
			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return response.finish(output, callback, null);
	}
	
	@GET
	@Produces("application/json")
	@Path("metricsdetail/{assetid}")
	public Response assetMetricsDetail(@PathParam("assetid")String assetid,@QueryParam("callback") String callback, @QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/helpers/metricsdetails.jsp";
		EntityResponse response = new EntityResponse("assetmetricsdetails", assetid, uriInfo, headers, hReq);
		String rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
		response.setParent(rackid);
		response.setLabel(assetid);
		Entity metricEntity = null;
		try {
			MetricManagerFade metricManagerFade = new MetricManagerFade();
			metricEntity = metricManagerFade.getAssetMetric(assetid);
			if(null != metricEntity){
				List<Alert> alerts = metricManagerFade.getAssetAlerts(assetid);
				if(null != alerts && !alerts.isEmpty()){
					for(Alert alert: alerts){
						metricEntity.set(alert.alertName(), alert.alertStatus());
					}
				}
				StorageManager faultyStorage = StorageFactory.createStorageManager();
				List<EventAlert> eventAlerts =  faultyStorage.getAssetFaultEvent(assetid);
				if(null != eventAlerts && !eventAlerts.isEmpty()){
					for(EventAlert eAlert : eventAlerts){
						EventAlertRecord elAlertRecord = (EventAlertRecord)eAlert;
						String faultyKey = elAlertRecord.getAlertType()+".faulty";
						metricEntity.set(faultyKey, elAlertRecord.toJsonRecord());
					}
				}
				List<EventAlert> historyEventAlerts = faultyStorage.getAssetHistoryEvent(assetid);
				if(null != historyEventAlerts  && !historyEventAlerts.isEmpty()){
					for(EventAlert eAlert : historyEventAlerts){
						EventAlertRecord elAlertRecord = (EventAlertRecord)eAlert;
						String historyFaultyKey = elAlertRecord.getAlertType()+".faulty.history";
						metricEntity.set(historyFaultyKey, elAlertRecord.toJsonRecord());
					}
				}
				response.setResult(new EntityResult(metricEntity));
			}
			response.setStatusMessage(PaasStatus.OK, "");
		} catch (Exception e) {
			LOG.ERROR(this, e,"load asset metric error");
			response.setStatusMessage(PaasStatus.ERROR, "load asset metric error "+e.getMessage());
		}
		return response.finish(output, callback, page);
	}
	
	
	@GET
	@Produces("application/json")
	@Path("metricsdetail/{assetid}/new")
	public Response assetMetricsDetail2(@PathParam("assetid")String assetid,@QueryParam("callback") String callback, @QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/helpers/metricsdetails2.jsp";
		EntityResponse response = new EntityResponse("assetmetricsdetails", assetid, uriInfo, headers, hReq);
		String rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
		response.setParent(rackid);
		response.setLabel(assetid);
		Entity metricEntity = null;
		try {
			MetricManagerFade metricManagerFade = new MetricManagerFade();
			metricEntity = metricManagerFade.getAssetMetric(assetid);
			if(null != metricEntity){
				List<Alert> alerts = metricManagerFade.getAssetAlerts(assetid);
				if(null != alerts && !alerts.isEmpty()){
					for(Alert alert: alerts){
						metricEntity.set(alert.alertName(), alert.alertStatus());
					}
				}
				StorageManager faultyStorage = StorageFactory.createStorageManager();
				List<EventAlert> eventAlerts =  faultyStorage.getAssetFaultEvent(assetid);
				if(null != eventAlerts && !eventAlerts.isEmpty()){
					for(EventAlert eAlert : eventAlerts){
						EventAlertRecord elAlertRecord = (EventAlertRecord)eAlert;
						String faultyKey = elAlertRecord.getAlertType()+".faulty";
						metricEntity.set(faultyKey, elAlertRecord.toJsonRecord());
					}
				}
				List<EventAlert> historyEventAlerts = faultyStorage.getAssetHistoryEvent(assetid);
				if(null != historyEventAlerts  && !historyEventAlerts.isEmpty()){
					for(EventAlert eAlert : historyEventAlerts){
						EventAlertRecord elAlertRecord = (EventAlertRecord)eAlert;
						String historyFaultyKey = elAlertRecord.getAlertType()+".faulty.history";
						metricEntity.set(historyFaultyKey, elAlertRecord.toJsonRecord());
					}
				}
				response.setResult(new EntityResult(metricEntity));
			}
			response.setStatusMessage(PaasStatus.OK, "");
		} catch (Exception e) {
			LOG.ERROR(this, e,"load asset metric error");
			response.setStatusMessage(PaasStatus.ERROR, "load asset metric error "+e.getMessage());
		}
		return response.finish(output, callback, page);
	}


	@GET
	@Produces("application/json")
	@Path("breakfixtrend/{rackid}")
	public Response rackBreakfixTrend(@PathParam("rackid")String rackid,@QueryParam("callback") String callback, @QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/helpers/rackbftrend.jsp";
		EntityResponse response = new EntityResponse("breakfixtrend", rackid, uriInfo, headers, hReq);
		response.setParent(rackid);
		response.setLabel(rackid);
		Entity metricEntity = null;
		try {
			response.setResult(new EntityResult(metricEntity));
			response.setStatusMessage(PaasStatus.OK, "");
		} catch (Exception e) {
			LOG.ERROR(this, e,"load breakfixtrend error");
			response.setStatusMessage(PaasStatus.ERROR, "load breakfixtrend error "+e.getMessage());
		}
		return response.finish(output, callback, page);
	}

//
//	@GET
//	@Produces("application/json")
//	@Path("heatmapmetricspage/{current}/{limit}")
//	public Response heatMapMetricsPageResult(@PathParam("current")String currentPage,@PathParam("limit")String limit,@QueryParam("callback") String callback, @QueryParam("output") String output,
//			@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq) {
//		EntityResponse response = new EntityResponse("heatmapmetrics", null, uriInfo, headers, hReq);
//		if (StringUtils.isBlank(output)) {
//			output = "json";
//		}
//		try {
//			int defaultPageSize = 50;
//			int current = 0;
//			if(StringUtils.isNotBlank(limit)){
//				try {
//					defaultPageSize = Integer.valueOf(limit.trim());
//				} catch (Exception ignore) {}
//			}
//			if(StringUtils.isNotBlank(currentPage)){
//				try {
//					current = Integer.valueOf(currentPage.trim());
//				} catch (Exception ignore) {}
//			}
//			EntityResult pageResult = new EntityResult();
//			IMetricManager metricManager = new SensorManager();
//			metricManager.setStorage(new MetricsStorage(MetricType.SENSOR_METRIC,false));
//			/*for(Entity entity : metricManager.getAllMetric()){
//				String assetid = entity.getName();
//				String assetMO = assetid.substring(5);
//				int pageNum = Integer.valueOf(assetMO)%defaultPageSize;
//				if(pageNum == current){
//					List<Alert> alerts = metricManager.getAssetAlerts(assetid);
//					if(null != alerts && !alerts.isEmpty()){
//						for(Alert alert: alerts){
//							entity.set(alert.alertName(), alert.alertStatus());
//						}
//					}
//					pageResult.appendResult(entity);
//				}
//			}*/
//			for(Map.Entry<String, List<Alert>> entry : metricManager.getAllAlerts().entrySet()){
//				String assetid = entry.getKey();
//				String assetMO = assetid.substring(5);
//				int pageNum = Integer.valueOf(assetMO)%defaultPageSize;
//				if(pageNum == current){
//					Entity alertEntity = new Entity("alert", "alert", assetid);
//					List<Alert> alerts = entry.getValue();
//					if(null != alerts && !alerts.isEmpty()){
//						for(Alert alert: alerts){
//							alertEntity.set(alert.alertName(), alert.alertStatus());
//						}
//						pageResult.appendResult(alertEntity);
//					}
//				}
//
//			}
//			response.setResult(pageResult);
//			response.setStatusMessage(PaasStatus.OK, "loaded page heatmap metrics result :"+ current);
//		} catch (Exception e) {
//			response.setResult(new EntityResult());
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish(output, callback, null);
//	}
//
	
	/**
	 * 
	 * @param filter search condition used to filter the alerts, allowed values : 'all' or 'dc:~LVS,sku:'
	 * @param callback
	 * @param output
	 * @param headers
	 * @param uriInfo
	 * @param hReq
	 * @return
	 */
	@GET
	@Path("alerted")
	@Produces({MediaType.APPLICATION_JSON})
	public Response loadAlertedAssets(@QueryParam("type")String type,final @QueryParam("filter")String filter,@QueryParam("callback")String callback,@QueryParam("output")String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("alertedAssets", null, uriInfo, headers, hReq);
		String page = "/dashboard/alertedasset.jsp";
		try {
			final MetricManagerFade metricManagerFade = new MetricManagerFade();
			List<Entity> alertedEntities = new ArrayList<>();
			final List<String> fields = Arrays.asList(StateConstants.RACKID,StateConstants.SKU,StateConstants.LOMIP,StateConstants.HEALTHSTATUS,StateConstants.DATACENTER,StateConstants.OWNER,
					StateConstants.MANUFACTURER,StateConstants.HW_MODEL,StateConstants.RESERVED_RESOURCE,StateConstants.COMPUTETYPE,StateConstants.TICKET);			
			EntityResult alertedResult = new EntityResult();
			Set<String> dupAlerted = new HashSet<>();
			Map<String, List<Alert>> alertsMap = null;
			if(StringUtils.isNotBlank(type)){
				MetricType metricType = MetricType.parseMetric(type);
				if(null != metricType){
					alertsMap = metricManagerFade.getAllAlarmAlerts(metricType);
				}else{
					alertsMap = metricManagerFade.getAllAlarmAlerts();
				}
			}else{
				alertsMap = metricManagerFade.getAllAlarmAlerts();
			}
			
			List<String> filteredAsset = new ArrayList<>();
			long start = System.currentTimeMillis();
			int totalScan = alertsMap.size();
			if(!PaasContext.isProduction()){
				for(Map.Entry<String, List<Alert>> entry : alertsMap.entrySet()){
					List<Alert> alerts = entry.getValue();
					List<String> rawAlerts = new ArrayList<>();
					List<String> alertItems = new ArrayList<>();
					if(null != alerts && !alerts.isEmpty()){
						String assetid = entry.getKey();
						Entity alertEntity = new Entity("alerted", "alerted", assetid);
						for(Alert alert : alerts){
							alertEntity.set(alert.alertName(), alert.alertStatus());
							alertEntity.set(StateConstants.ALERT_DATE, alert.getAlertDate());
							alertItems.add(alert.itemName());
							rawAlerts.add(alert.alertName());
						}
						alertEntity.set(StateConstants.RAW_ALERT, StringUtils.join(rawAlerts, ","));
						alertEntity.set(StateConstants.ALERT, StringUtils.join(alertItems, ","));
						alertedEntities.add(alertEntity);
					}
				}
			}else{
				for(Map.Entry<String, List<Alert>> entry : alertsMap.entrySet()){
					String assetid = entry.getKey();
					List<Alert> alerts = entry.getValue();
					List<String> rawAlerts = new ArrayList<>();
					if(null != alerts && !alerts.isEmpty()){
						Entity alertEntity =  null;
						List<String> alertedItems = new ArrayList<>();
						for(Alert alert : alerts){
							if(alert.isAlert()){
								if(null == alertEntity){
									alertEntity = new Entity("alerted", "alerted", assetid);
								}
								alertedItems.add(alert.itemName());
								rawAlerts.add(alert.alertName());
								alertEntity.set(alert.alertName(), alert.alertStatus());
								alertEntity.set(StateConstants.ALERT_DATE, alert.getAlertDate());
								if(!dupAlerted.contains(assetid)){
									dupAlerted.add(assetid);
									alertedEntities.add(alertEntity);
								}
							}
						}
						if(null != alertEntity){
							alertEntity.set(StateConstants.ALERT, StringUtils.join(alertedItems, ","));
							alertEntity.set(StateConstants.RAW_ALERT, StringUtils.join(rawAlerts, ","));
						}
					}
				}
			}
			LOG.INFO(this, "the alerted entities size is "+alertedEntities.size());
			if(!alertedEntities.isEmpty()){
				StorageManager storageManager = StorageFactory.createStorageManager();
				final List<EventAction> eventActions = storageManager.getFaultyAlertsActions(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null,null,false);
				
				ExecutorService executor = PaasContext.newFixedThreadPool(50, 90000);
				
				Iterator<Entity> iterator = alertedEntities.iterator();
				while(iterator.hasNext()){
					final Entity alertedEntity = iterator.next();
					final String assetid =alertedEntity.getName();
					if(StringUtils.isNotBlank(assetid)){
			      		executor.submit(new Callable<Void>() {
			                public Void call() throws Exception {			                	
								try {
									for(String attr : fields){
										EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
												"asset:" + assetid.toLowerCase(), 1, false);
										if(null != result && null != result.getResult()){
											Entity indexedAsset = result.getSingle();							
											if(StringUtils.equalsIgnoreCase(attr, StateConstants.DATACENTER)){
												alertedEntity.set(attr, StateServerUtil.getRackTLA(indexedAsset.get(StateConstants.RACKID)).toUpperCase());
											}if(StringUtils.equalsIgnoreCase(attr, StateConstants.TICKET)){
												LOG.INFO(this, String.format("get alert ticket for asset %s %s", alertedEntity.getName(), attr+"="+indexedAsset.get(attr)));
												alertedEntity.set("ticket_breakfix", indexedAsset.get(attr));
											}else{
												alertedEntity.set(attr, indexedAsset.get(attr));
											}
										}
									}
									Entity tags = StateServer.getInstance().getAssetAndParentTags(assetid, SOURCE.DEFAULT);
									if(tags!=null) {
										String assetTag = tags.get("assetTag");
					            		String serial = tags.get("serial");
					            		String parentTag = tags.get("parentTag");
					            		String parentSerial = tags.get("parentSerial");
					            		String subType = tags.get("subType");
					            		alertedEntity.set("_Asset tag", assetTag);
					            		alertedEntity.set("_Asset SN#", serial);
					            		alertedEntity.set("_Asset parent tag", parentTag);
					            		alertedEntity.set("_Asset parent SN#", parentSerial);
					            		alertedEntity.set("_Asset parent model", subType);
									}
								} catch (Exception e) {
									LOG.ERROR(this,e, String.format("encapsulate asset %s error", alertedEntity.getName()));
								}
								if(StringUtils.containsIgnoreCase(filter, "sensor.PSU.needalert:=true") || StringUtils.containsIgnoreCase(filter, "sensor.Battery.needalert:=true")) {
									try {
										Entity metricEntity = metricManagerFade.getAssetMetric(assetid);
										if(null != metricEntity){
											List<Alert> alerts = metricManagerFade.getAssetAlerts(assetid);
											if(null != alerts && !alerts.isEmpty()){
												for(Alert alert: alerts){
													metricEntity.set(alert.alertName(), alert.alertStatus());
												}
											}
											Map<String, List<String>> metricMap = new HashMap<String, List<String>>();
											EntityResult re = new EntityResult(metricEntity);
											Entity previousMetricEntity = metricEntity.getSingleChild("previous");
											Entity currentMetricEntity = metricEntity.getSingleChild("current");
											for (String key : metricEntity.getKeys()) {					
												if (StringUtils.endsWithIgnoreCase(key, "needalert") && StringUtils.equalsIgnoreCase(metricEntity.get(key),"true")) {
													String[] typeStrings = key.split("\\.");
													String component = typeStrings[0];
													if (!StringUtils.equalsIgnoreCase(component, "sensor")) {
														continue;
													}
													String item = typeStrings[1];
													if (!StringUtils.equalsIgnoreCase(item, "PSU") && !StringUtils.equalsIgnoreCase(item, "Battery")) {
														continue;
													}
													List<String> items = null;
													if (metricMap.containsKey(component)) {
														items = metricMap.get(component);
													} else {
														items = new ArrayList<String>();
													}
													items.add(item);
													metricMap.put(component, items);
												}
											}
											for (Map.Entry<String, List<String>> entry : metricMap.entrySet()) {
												String component = entry.getKey();
												List<String> items = entry.getValue();
					
												JsonParser jsonParser = new JsonParser();
												JsonObject previousJsonObject = null;
												JsonObject currentJsonObject = null;
												if (null != previousMetricEntity) {
													String componenetDetail = previousMetricEntity.get(component);
													if (StringUtils.isNotBlank(componenetDetail)) {
														previousJsonObject = jsonParser.parse(componenetDetail).getAsJsonObject();
					
													}
												}
												if (null != currentMetricEntity) {
													String componenetDetail = currentMetricEntity.get(component);
													if (StringUtils.isNotBlank(componenetDetail)) {
														currentJsonObject = jsonParser.parse(componenetDetail).getAsJsonObject();
													}
												}
												for (String item : items) {
													JsonArray premetricArray = null;
													JsonArray curmetricArray = null;
													Map<String, String> premetricMap = new HashMap<String, String>();
													Map<String, String> alertTimeMap = new HashMap<String, String>();
													Map<String, String> curmetricMap = new HashMap<String, String>();
													Set<String> itemMetrcis = new HashSet<String>();
													if (null != previousJsonObject) {
														premetricArray = previousJsonObject.has(item) ? previousJsonObject.getAsJsonArray(item)
																: null;
														if (null != premetricArray) {
															for (JsonElement element : premetricArray) {
																JsonObject ele = element.getAsJsonObject();
																String name = ele.get("name").getAsString();
																String checkTime = null;
																if (ele.has("checkTime")) {
																	checkTime = ele.get("checkTime").getAsString();
																}
																String value = ele.get("status").getAsString() + " | "
																		+ ele.get("value").getAsString();
																if (StringUtils.isNotBlank(checkTime)) {
																	checkTime = checkTime.substring(0, checkTime.indexOf("GMT") - 1).trim();
																	value += " | " + checkTime;
																}
																if (ele.has("alertTime")) {
																	String alertTime = ele.get("alertTime").getAsString();
																	alertTime = alertTime.substring(0, alertTime.indexOf("GMT") - 1).trim();
																	alertTimeMap.put(name, alertTime);
																}
																premetricMap.put(name, value);
																itemMetrcis.add(name);
															}
														}
					
													}
													if (null != currentJsonObject) {
														curmetricArray = currentJsonObject.has(item) ? currentJsonObject.getAsJsonArray(item)
																: null;
														if (null != curmetricArray) {
															for (JsonElement element : curmetricArray) {
																JsonObject ele = element.getAsJsonObject();
																String checkTime = null;
																if (ele.has("checkTime")) {
																	checkTime = ele.get("checkTime").getAsString();
																}
																String value = ele.get("status").getAsString() + " | "
																		+ ele.get("value").getAsString();
																if (StringUtils.isNotBlank(checkTime)) {
																	checkTime = checkTime.substring(0, checkTime.indexOf("GMT") - 1).trim();
																	value += " | " + checkTime;
																}
																curmetricMap.put(ele.get("name").getAsString(), value);
																itemMetrcis.add(ele.get("name").getAsString());
															}
														}
													}
													ArrayList<String> optionList = new ArrayList<String>();
													try {
														String sku = alertedEntity.get(StateConstants.SKU);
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
													
													String preStatus = "";
													for(String name: premetricMap.keySet()) {
														String nameA = PSUSensorUtil.getSensorName(name);
														if (StringUtils.equalsIgnoreCase(item, "PSU")) {
															if(!PSUSensorUtil.isConfigured(optionList, nameA)) {
																continue;
															}
														}
														String value = premetricMap.get(name);
														if(StringUtils.isNotBlank(name) && StringUtils.isNotBlank(value)) {
															preStatus += (name +"="+value+"\n");
														}
													}
													
													alertedEntity.set("checked healthy status", preStatus);
													
													String curStatus = "";
													for(String name: curmetricMap.keySet()) {
														String nameA = PSUSensorUtil.getSensorName(name);
														if (StringUtils.equalsIgnoreCase(item, "PSU")) {
															if(!PSUSensorUtil.isConfigured(optionList, nameA)) {
																continue;
															}
														}
														String value = curmetricMap.get(name);
														if(StringUtils.isNotBlank(name) && StringUtils.isNotBlank(value)) {
															curStatus += (name +" = "+value+"\n");
														}
													}
													
													alertedEntity.set("checked current status", curStatus);
													
												}
											}
					
										}
									}catch(Exception e) {
										LOG.ERROR(this,e, String.format("get alert detail for asset %s error", alertedEntity.getName()));
									}
									
									try {
										
										JsonParser jsonParser = new JsonParser();
										for(EventAction eAction : eventActions){
											String detail = eAction.getDetail();
											JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();
											
											String assetids = jsonDetail.get("target").getAsString();
											if(StringUtils.containsIgnoreCase(assetids, assetid)) {
												String ticketId = jsonDetail.get("ticket").getAsString();
												String tNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketId);
												if(StringUtils.isNotBlank(tNumber)) {
													alertedEntity.set("ticket_psu", tNumber);
												}
											}
										}
									}catch(Exception e) {
										LOG.ERROR(this,e, String.format("get alert ticket for asset %s error", alertedEntity.getName()));
									}
								}
								return null;
			                }
    					});
					}
				}
				
				executor.shutdown();
				executor.awaitTermination(15, TimeUnit.MINUTES);
			
			}
			alertedResult.setResult(alertedEntities);
			alertedResult.setTotalScanned(totalScan);
			if(StringUtils.isNotBlank(filter)){
				alertedResult = alertedResult.applyMutipleValueFilter(filter, false);
			}
			for(Entity aEntity : alertedResult.getResult()){
				filteredAsset.add(aEntity.getName());
			}
			LOG.INFO(this, "the filtered alerted size "+filteredAsset.size());
			StorageManager faultyStorage = StorageFactory.createStorageManager();
			Entity metaEntity = new Entity("", "", "meta");
			Map<String, Integer> alertMap = faultyStorage.determineFaultyAlert(filteredAsset);
			for(Map.Entry<String, Integer> entry : alertMap.entrySet()){
				if(StringUtils.isNotBlank(type)){
					if(StringUtils.equalsIgnoreCase(type, entry.getKey())){
						metaEntity.set(entry.getKey()+".faultAlertedAsset", String.valueOf(entry.getValue()));
						break;
					}
				}else{
					metaEntity.set(entry.getKey()+".faultAlertedAsset", String.valueOf(entry.getValue()));
				}
			}
			alertedResult.setMetadata(metaEntity);
			response.setFilter(filter);
			response.setResult(alertedResult);
			response.setStatusMessage(PaasStatus.OK, "load alerted assets successfully, time cost "+(System.currentTimeMillis() - start)/1000);
		} catch (Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, String.format("failure to load alerted assets %s", e.getMessage()));
		}
		return response.finish(output, callback, page);
	}
	
	@lombok.Generated
    @GET
    @Path("psublacklist")
    @Produces("application/json")
    public Response psuBlackList(
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("psublacklist", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
        try {   	       		       
        	String sql = "select * from reparo_psu_blacklist where type<>'99'";    		
			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
        	for (PSUBlackList tr : list){
        		try{
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId()+"");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled()+"");						
					results.add(e);						
        		}catch(Exception ignore){}
			}
        	EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);			
			r.getStatus().setStatusCode(PaasStatus.OK);			
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/psublacklist.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/psublacklist.jsp");
    }
	
	@lombok.Generated
    @GET
    @Path("gpublacklist")
    @Produces("application/json")
    public Response gpuBlackList(
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("gpublacklist", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
        try {   	       		       
        	String sql = "select * from reparo_psu_blacklist where type='99'";    		
			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
        	for (PSUBlackList tr : list){
        		try{
					Entity e = new Entity("GPUBlackList", null, null);
					e.set("id", tr.getId()+"");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled()+"");						
					results.add(e);						
        		}catch(Exception ignore){}
			}
        	EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);			
			r.getStatus().setStatusCode(PaasStatus.OK);			
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/gpublacklist.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/gpublacklist.jsp");
    }
	
	@lombok.Generated
    @GET
    @Path("defineselerror")
    @Produces("application/json")
    public Response defineSelError(
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("defineselerror", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
        try {   	       		       
        	String sql = "select id, keywords as targets, type, user, enabled, create_date from reparo_sel_errors";
			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
        	for (PSUBlackList tr : list){
        		try{
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId()+"");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());					
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled()+"");
                    String createDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(tr.getCreate_date());
                    e.set("createdate", createDate);
					results.add(e);						
        		}catch(Exception ignore){}
			}
        	EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);			
			r.getStatus().setStatusCode(PaasStatus.OK);			
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/defineselerror.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/defineselerror.jsp");
    }
	
	
	@lombok.Generated
    @GET
    @Path("cmosremediation")
    @Produces("application/json")
    public Response cmosRemediation(
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("psublacklist",
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
        try {
        	String sql = "select * from reparo_cmos_remediation where archived=0 or create_date > NOW() - INTERVAL 30 DAY";
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class,sql);
        	for (PSUBlackList tr : list){
        		try{
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId()+"");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled()+"");
					e.set("archived", tr.getArchived() + "");
                    String createDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(tr.getCreate_date());
                    e.set("createdate", createDate);
					results.add(e);
        		}catch(Exception ignore){}
			}
        	EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/cmosremediation.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/cmosremediation.jsp");
    }
	
	
	@lombok.Generated
    @GET
    @Path("bmcremediation")
    @Produces("application/json")
    public Response bmcRemediation(
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("psublacklist", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
        try {   	       		       
        	String sql = "select * from reparo_bmc_remediation where archived=0 or create_date > NOW() - INTERVAL 30 DAY";    		
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class,sql);
        	for (PSUBlackList tr : list){
        		try{
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId()+"");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled()+"");	
					e.set("archived", tr.getArchived() + "");
                    String createDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(tr.getCreate_date());
                    e.set("createdate", createDate);
					results.add(e);						
        		}catch(Exception ignore){}
			}
        	EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);			
			r.getStatus().setStatusCode(PaasStatus.OK);			
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/bmcremediation.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/bmcremediation.jsp");
    }
	
	
	@lombok.Generated
   	@POST
    @Path("selerror/add")
    @Produces("application/json")
    public Response selerroradd(
    		@FormParam("targets") String targets,
    		@FormParam("type") String type,
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
	   EntityResponse r = new EntityResponse("psublacklistadd", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();      
	    boolean result = false;
	    String msg = null;
	    String errMsg = "";
		try {

			final List<String> keywordList = new ArrayList<String>();
			if (StringUtils.isBlank(targets)) {
				errMsg += "keyword is not valid;";
				
			}
			
			if(StringUtils.isBlank(type)) {
				errMsg += "type is not valid;";
			}

			if (StringUtils.isNotBlank(errMsg)) {
				r.getStatus().setMessage("input validation failed: " + errMsg);
			} else {
				int c = DBAccess.update(
						"insert into reparo_sel_errors (keywords, type, user) values (?,?,?) ",
						targets, type, r.getUser());
				if (c > 0) {
					result = true;
				}
			}

			String sql = "select id, keywords as targets, type, user, enabled from reparo_sel_errors";
			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class, sql);
			for (PSUBlackList tr : list) {
				try {
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId() + "");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled() + "");
					results.add(e);
				} catch (Exception ignore) {
				}
			}

			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
		} catch (Exception e) {
			LOG.ERROR(this, e, "addselerrors failure: " + e.getMessage());
			msg = e.getMessage();
		}
        if(result) {
    		if(StringUtils.isNotBlank(errMsg)) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    		}else {
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		}
    	}else {
    		if(StringUtils.isBlank(errMsg)) {
    			r.getStatus().setMessage("addselerrors failure. " + (msg==null?"":msg));
    		}
    		r.getStatus().setStatusCode(PaasStatus.ERROR);
    	}
        return r.finish(output, callback, "/dashboard/defineselerror.jsp");
    }
	
	
	@lombok.Generated
    @POST
    @Path("selerror/delete")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response selerrordelete(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("selerrordelete", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            
            int c = DBAccess.update("delete from reparo_sel_errors where id=? ", id);
        	          
            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }						
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "selerrordelete failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	
	
	@lombok.Generated
    @POST
    @Path("selerror/flipstatus")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response selerrorflipstatus(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("selerrorflipstatus",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            int enabled = inputs.get("status").asInt();

            int c = DBAccess.update("update reparo_sel_errors set enabled=? where id=? ", enabled, id);

            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "selerrorflipstatus failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

	@lombok.Generated
   	@POST
    @Path("psublacklist/add")
    @Produces("application/json")
    public Response addpsublacklist(
    		@FormParam("targets") String targets,
    		@FormParam("type") String type,
    		@FormParam("startdate") String startDate,
    		@FormParam("enddate") String endDate,
    		@FormParam("comment") String comment,
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
	   EntityResponse r = new EntityResponse("psublacklistadd",
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
	    boolean result = false;
	    String msg = null;
	    String errMsg = "";
		try {

			final List<String> blackListedAssetList = new ArrayList<String>();
			try {
				if (StringUtils.isNotBlank(targets)) {
					for (String targetId : targets.split("[\\s,]+")) {
						try {
							if (Validator.isRack(targetId) || Validator.isLocation(targetId)) {
								if (Validator.isLocation(targetId)) {
									targetId = Validator.getRack(targetId);
								}
								List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
								if (list2 != null) {
									for (Entity at : list2) {
										if(!blackListedAssetList.contains(at.get("resourceId"))) {
											blackListedAssetList.add(at.get("resourceId"));
										}
									}
								}
							} else if (Validator.isAsset(targetId)) {
								if(!blackListedAssetList.contains(targetId)) {
									blackListedAssetList.add(targetId);
								}
							} else {
								errMsg += (targetId + " is not a valid asset/rack id;");
							}
						} catch (Exception ignore) {}
					}
				}
			} catch (Exception ignore) {
			}
			if (StringUtils.equalsIgnoreCase(type, "1")) {
				final List<String> existingBlackListedAssetList = new ArrayList<>();
				try {
					String sql = "select * from reparo_psu_blacklist where type<>'99'";
					List<PSUBlackList> list = DBAccess.query(PSUBlackList.class, sql);
					for (PSUBlackList tr : list) {
						String targets2 = tr.getTargets();
						if (StringUtils.isNotBlank(targets2)) {
							for (String targetId : targets2.split("[\\s,]+")) {
								try {
									if (Validator.isRack(targetId)) {
										List<Entity> list2 = StateServer.getInstance()
												.getAllAssetsWithinSameRack(targetId);
										if (list2 != null) {
											for (Entity at : list2) {
												existingBlackListedAssetList.add(at.get("resourceId"));
											}
										}
									} else if (Validator.isAsset(targetId)) {
										existingBlackListedAssetList.add(targetId);
									}
								} catch (Exception ignore) {
								}
							}
						}
					}
				} catch (Exception ignore) {
				}

				ArrayList<String> skuList = new ArrayList<String>();
				skuList.add("P2G5-HP-XL230-CFG".toUpperCase());
				skuList.add("BD2G4-Dell-DCS8420G-CFG".toUpperCase());
				skuList.add("GPU3G5-HP-XL270-CFG".toUpperCase());
				skuList.add("BD1G4-Dell-DCS8420G-CFG".toUpperCase());

				List<String> realTargetList = new ArrayList<String>();
				Map<String, Integer> chassisCountMap = new HashMap<String, Integer>();
				Map<String, List<String>> chassisTotalCountMap = new HashMap<String, List<String>>();
				for (String assetid : blackListedAssetList) {
					EntityResult result2 = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
							"asset:" + assetid.toLowerCase(), 1, false);
					String rackid = null;
					String sku = null;
					if (result2 != null && result2.getTotalNum() > 0) {
						rackid = result2.getSingle().get(StateConstants.RACKID);
						sku = result2.getSingle().get(StateConstants.SKU);
					}
					if (StringUtils.isBlank(rackid)) {
						rackid = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
					}

					if (StringUtils.isBlank(sku) && StringUtils.isNotBlank(rackid)) {
						sku = StateServer.getInstance().getSkuByRack(rackid, StateServer.SOURCE.DEFAULT);
					}

					if (StringUtils.isNotBlank(sku) && !skuList.contains(sku.toUpperCase())) {
						String tag = StateServer.getInstance().getChassisTagByAsset(assetid);
						if (StringUtils.isNotBlank(tag)) {
							List<String> allAssets = chassisTotalCountMap.get(tag);
							if (allAssets == null) {
								allAssets = StateServer.getInstance().getAssetListByChassisTag(tag);
								chassisTotalCountMap.put(tag, allAssets);
							}
							int countLimit = allAssets.size() / 2;
							Integer exCount = chassisCountMap.get(tag);
							if (exCount == null) {
								exCount = 0;
								for (String asset : allAssets) {
									if (existingBlackListedAssetList.contains(asset)) {
										exCount++;
									}
								}
							}
							if (exCount >= countLimit) {
								errMsg += (assetid + " is not added(over 50%);");
							} else {
								realTargetList.add(assetid);
								exCount++;
								chassisCountMap.put(tag, exCount);
							}
						} else {
							errMsg += (assetid + " is not added(server type);");
						}

					} else {
						realTargetList.add(assetid);
					}
				}
			}

			if (StringUtils.isNotBlank(errMsg)) {
				r.getStatus().setMessage("input validation failed: " + errMsg);
			} else {
				int c = DBAccess.update(
						"insert into reparo_psu_blacklist (targets, type, start_date, end_date, comment, user) values (?,?,?,?,?,?) ",
						targets, type, startDate, endDate, comment, r.getUser());
				if (c > 0) {
					result = true;
				}
			}

			String sql = "select * from reparo_psu_blacklist where type<>'99'";
			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class, sql);
			for (PSUBlackList tr : list) {
				try {
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId() + "");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled() + "");
					results.add(e);
				} catch (Exception ignore) {
				}
			}

			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
		} catch (Exception e) {
			LOG.ERROR(this, e, "addpsublacklist failure: " + e.getMessage());
			msg = e.getMessage();
		}
        if(result) {
    		if(StringUtils.isNotBlank(errMsg)) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    		}else {
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		}
    	}else {
    		if(StringUtils.isBlank(errMsg)) {
    			r.getStatus().setMessage("addpsublacklist failure. " + (msg==null?"":msg));
    		}
    		r.getStatus().setStatusCode(PaasStatus.ERROR);
    	}
        return r.finish(output, callback, "/dashboard/psublacklist.jsp");
    }
	
	
	
	@lombok.Generated
   	@POST
    @Path("gpublacklist/add")
    @Produces("application/json")
    public Response addgpublacklist(
    		@FormParam("targets") String targets,
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
	   EntityResponse r = new EntityResponse("gpublacklistadd",
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();
	    boolean result = false;
	    String msg = null;
	    String errMsg = "";
		try {

			final List<String> blackListedAssetList = new ArrayList<String>();
			try {
				if (StringUtils.isNotBlank(targets)) {
					for (String targetId : targets.split("[\\s,]+")) {
						try {
							if (Validator.isRack(targetId) || Validator.isLocation(targetId)) {
								if (Validator.isLocation(targetId)) {
									targetId = Validator.getRack(targetId);
								}
								List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
								if (list2 != null) {
									for (Entity at : list2) {
										if(!blackListedAssetList.contains(at.get("resourceId"))) {
											blackListedAssetList.add(at.get("resourceId"));
										}
									}
								}
							} else if (Validator.isAsset(targetId)) {
								if(!blackListedAssetList.contains(targetId)) {
									blackListedAssetList.add(targetId);
								}
							} else {
								errMsg += (targetId + " is not a valid asset/rack id;");
							}
						} catch (Exception ignore) {}
					}
				}
			} catch (Exception ignore) {
			}

			if (StringUtils.isNotBlank(errMsg)) {
				r.getStatus().setMessage("input validation failed: " + errMsg);
			} else {
				int c = DBAccess.update(
						"insert into reparo_psu_blacklist (targets, type, user) values (?,?,?) ",
						targets, "99", r.getUser());
				if (c > 0) {
					result = true;
				}
			}

			String sql = "select * from reparo_psu_blacklist where type='99'";
			List<PSUBlackList> list = DBAccess.query(PSUBlackList.class, sql);
			for (PSUBlackList tr : list) {
				try {
					Entity e = new Entity("GPUBlackList", null, null);
					e.set("id", tr.getId() + "");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled() + "");
					results.add(e);
				} catch (Exception ignore) {
				}
			}

			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
		} catch (Exception e) {
			LOG.ERROR(this, e, "addgpublacklist failure: " + e.getMessage());
			msg = e.getMessage();
		}
        if(result) {
    		if(StringUtils.isNotBlank(errMsg)) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    		}else {
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		}
    	}else {
    		if(StringUtils.isBlank(errMsg)) {
    			r.getStatus().setMessage("addgpublacklist failure. " + (msg==null?"":msg));
    		}
    		r.getStatus().setStatusCode(PaasStatus.ERROR);
    	}
        return r.finish(output, callback, "/dashboard/gpublacklist.jsp");
    }


	@lombok.Generated
    @POST
    @Path("psublacklist/delete")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response l1autoticketrulesdelete(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("psublacklistdelete",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();

            int c = DBAccess.update("delete from reparo_psu_blacklist where id=? ", id);

            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "psublacklistdelete failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }


	@lombok.Generated
    @POST
    @Path("smcipmifaults/update")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response smcipmifaultsupdate(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("smcipmifaults",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String faults = inputs.get("faults").asText();

            int c = DBAccess.update("update reparo_smcipmitool_faults set faults=? where id=1 ", faults);

            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "smcipmifaults update failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }


	@lombok.Generated
    @POST
    @Path("psublacklist/flipstatus")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response l1autoticketrulesflipstatus(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("psublacklistflipstatus",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            int enabled = inputs.get("status").asInt();

            int c = DBAccess.update("update reparo_psu_blacklist set enabled=? where id=? ", enabled, id);

            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "psublacklistflipstatus failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	
	
	//////////////////
	@lombok.Generated
   	@POST
    @Path("cmosremediation/add")
    @Produces("application/json")
    public Response cmosremediationAdd(
    		@FormParam("targets") String targets,
    		@FormParam("type") String type,
    		@FormParam("startdate") String startDate,
    		@FormParam("enddate") String endDate,
    		@FormParam("comment") String comment,
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
	   EntityResponse r = new EntityResponse("psublacklistadd", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();      
	    boolean result = false;
	    String msg = null;
	    String errMsg = "";
		try {

			final List<String> targetAssetList = new ArrayList<String>();
			try {
				if (StringUtils.isNotBlank(targets)) {
					for (String targetId : targets.split("[\\s,]+")) {
						try {
							if (Validator.isRack(targetId) || Validator.isLocation(targetId)) {
								errMsg += (targetId + " is not valid, only asset id supported;");
							} else if (Validator.isAsset(targetId)) {
								if(!targetAssetList.contains(targetId)) {
									targetAssetList.add(targetId);
								}
							} else {
								errMsg += (targetId + " is not a valid asset id;");
							}
						} catch (Exception ignore) {}
					}
				}
				boolean valid = false;
				String pending_status = type;
				if(StringUtils.equalsIgnoreCase(type, "EndDate")||StringUtils.equalsIgnoreCase(type, "NoMAFsupport")||StringUtils.equalsIgnoreCase(type, "PendingAppOwner")||StringUtils.equalsIgnoreCase(type, "MAF")||StringUtils.equalsIgnoreCase(type, "MAFisBlocked")||SnowClient.isSnowSCTicket(pending_status)||pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")
						||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES")||pending_status.startsWith("NSE-")||pending_status.startsWith("TESS-")
						||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("HWSUPP-")||pending_status.startsWith("NESGCS-")
						||pending_status.startsWith("CCC-")||pending_status.startsWith("INFRAOPS-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")
						||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-")) {
					valid = true;
				}				
				if(StringUtils.isBlank(type) || !valid) {
					errMsg += (type + " is not a valid pending on value, which should be a ticket number or 'MAFisBlocked' or 'NoMAFsupport' or 'PendingAppOwner' or 'EndDate'");
				}
			} catch (Exception ignore) {
			}			

			if (StringUtils.isNotBlank(errMsg)) {
				r.getStatus().setMessage("input validation failed: " + errMsg);
			} else {
				int c = DBAccess.updateNewDB(
						"insert into reparo_cmos_remediation (targets, type, start_date, end_date, comment, user, targets_asset) values (?,?,?,?,?,?,?) ",
						targets, type, startDate, endDate, comment, r.getUser(), targetAssetList.toString());
				if (c > 0) {
					result = true;
				}
			}

			String sql = "select * from reparo_cmos_remediation where archived=0 or create_date > NOW() - INTERVAL 30 DAY";
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
			for (PSUBlackList tr : list) {
				try {
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId() + "");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled() + "");
					e.set("archived", tr.getArchived() + "");
					results.add(e);
				} catch (Exception ignore) {
				}
			}

			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
		} catch (Exception e) {
			LOG.ERROR(this, e, "add cmos remediation failure: " + e.getMessage());
			msg = e.getMessage();
		}
        if(result) {
    		if(StringUtils.isNotBlank(errMsg)) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    		}else {
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		}
    	}else {
    		if(StringUtils.isBlank(errMsg)) {
    			r.getStatus().setMessage("add cmos remediation failure. " + (msg==null?"":msg));
    		}
    		r.getStatus().setStatusCode(PaasStatus.ERROR);
    	}
        return r.finish(output, callback, "/dashboard/cmosremediation.jsp");
    }
	
	
	@lombok.Generated
    @POST
    @Path("cmosremediation/delete")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response cmosremediationdelete(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("cmosremediationdelete", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            
            int c = DBAccess.updateNewDB("delete from reparo_cmos_remediation where id=? ", id);
        	          
            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }						
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "cmos remediation delete failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	
	
	@lombok.Generated
    @POST
    @Path("cmosremediation/flipstatus")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response cmosremediationflipstatus(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("cmosremediationflipstatus",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            int enabled = inputs.get("status").asInt();

            int c = DBAccess.updateNewDB("update reparo_cmos_remediation set enabled=? where id=? ", enabled, id);

            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "cmos remediation flipstatus failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	/////////////////////////////////////////
	
	@lombok.Generated
   	@POST
    @Path("bmcremediation/add")
    @Produces("application/json")
    public Response bmcremediationAdd(
    		@FormParam("targets") String targets,
    		@FormParam("type") String type,
    		@FormParam("startdate") String startDate,
    		@FormParam("enddate") String endDate,
    		@FormParam("comment") String comment,
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
	   EntityResponse r = new EntityResponse("psublacklistadd", 
                null, uriInfo, headers, request);
        List<Entity> results = new ArrayList<Entity>();      
	    boolean result = false;
	    String msg = null;
	    String errMsg = "";
		try {

			final List<String> targetAssetList = new ArrayList<String>();
			try {
				if (StringUtils.isNotBlank(targets)) {
					for (String targetId : targets.split("[\\s,]+")) {
						try {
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
							} else {
								errMsg += (targetId + " is not a valid asset/rack id;");
							}
						} catch (Exception ignore) {}
					}
				}
				boolean valid = false;
				String pending_status = type;
				if(StringUtils.equalsIgnoreCase(type, "EndDate")||StringUtils.equalsIgnoreCase(type, "NoMAFsupport")||StringUtils.equalsIgnoreCase(type, "PendingAppOwner")||StringUtils.equalsIgnoreCase(type, "MAF")||StringUtils.equalsIgnoreCase(type, "MAFisBlocked")||SnowClient.isSnowSCTicket(pending_status)||pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")
						||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES")||pending_status.startsWith("NSE-")||pending_status.startsWith("TESS-")
						||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("HWSUPP-")||pending_status.startsWith("NESGCS-")
						||pending_status.startsWith("CCC-")||pending_status.startsWith("INFRAOPS-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")
						||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-")) {
					valid = true;
				}				
				if(StringUtils.isBlank(type) || !valid) {
					errMsg += (type + " is not a valid pending on value, which should be a ticket number or 'MAFisBlocked' or 'NoMAFsupport' or 'PendingAppOwner' or 'EndDate'");
				}
			} catch (Exception ignore) {
			}			

			if (StringUtils.isNotBlank(errMsg)) {
				r.getStatus().setMessage("input validation failed: " + errMsg);
			} else {
				int c = DBAccess.updateNewDB(
						"insert into reparo_bmc_remediation (targets, type, start_date, end_date, comment, user, targets_asset) values (?,?,?,?,?,?,?) ",
						targets, type, startDate, endDate, comment, r.getUser(), targetAssetList.toString());
				if (c > 0) {
					result = true;
				}
			}

			String sql = "select * from reparo_bmc_remediation where archived=0 or create_date > NOW() - INTERVAL 30 DAY";
			List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
			for (PSUBlackList tr : list) {
				try {
					Entity e = new Entity("PSUBlackList", null, null);
					e.set("id", tr.getId() + "");
					e.set("targets", tr.getTargets());
					e.set("type", tr.getType());
					e.set("startdate", tr.getStart_date());
					e.set("enddate", tr.getEnd_date());
					e.set("comment", tr.getComment());
					e.set("userid", tr.getUser());
					e.set("enabled", tr.getEnabled() + "");
					e.set("archived", tr.getArchived() + "");
					results.add(e);
				} catch (Exception ignore) {
				}
			}

			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
		} catch (Exception e) {
			LOG.ERROR(this, e, "add bmc remediation failure: " + e.getMessage());
			msg = e.getMessage();
		}
        if(result) {
    		if(StringUtils.isNotBlank(errMsg)) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    		}else {
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		}
    	}else {
    		if(StringUtils.isBlank(errMsg)) {
    			r.getStatus().setMessage("add bmc remediation failure. " + (msg==null?"":msg));
    		}
    		r.getStatus().setStatusCode(PaasStatus.ERROR);
    	}
        return r.finish(output, callback, "/dashboard/bmcremediation.jsp");
    }
	
	
	@lombok.Generated
    @POST
    @Path("bmcremediation/delete")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response bmcremediationdelete(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("reparo_bmc_remediation delete", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            
            int c = DBAccess.updateNewDB("delete from reparo_bmc_remediation where id=? ", id);
        	          
            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }						
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "reparo_bmc_remediation delete failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	
	
	@lombok.Generated
    @POST
    @Path("bmcremediation/flipstatus")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response bmcremediationflipstatus(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("bmcremediationflipstatus", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int id = inputs.get("id").asInt();
            int enabled = inputs.get("status").asInt();
            
            int c = DBAccess.updateNewDB("update reparo_bmc_remediation set enabled=? where id=? ", enabled, id);
	          
            if(c>0){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }							
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "bmc remediation flipstatus failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	
	@GET
	@Path("alertedhistory")
	@Produces({MediaType.APPLICATION_JSON})
	public Response loadAlertedHistory(
			@QueryParam("alerttype") String alerttype, 
			@QueryParam("date") String date, 
			@QueryParam("recheck") String recheck,
			@QueryParam("baselinedate") String baselinedate,
			@QueryParam("callback")String callback,
			@QueryParam("output")String output,
			@Context HttpHeaders headers,
			@Context UriInfo uriInfo,
			@Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("alertedAssetsHistory", null, uriInfo, headers, hReq);
		String page = "/dashboard/alertedassethistory.jsp";
		try {
			long start = System.currentTimeMillis();
			
			if(StringUtils.equalsIgnoreCase(recheck, "true")) {
				Calendar calendar = Calendar.getInstance();		    	
		    	calendar.add(Calendar.DAY_OF_MONTH, -1);
		    	String date1 = DateUtil.formatLocal(calendar.getTime());
				String sql = "SELECT max(createTime) as create_date FROM reparo_orch.reparo_asset_alert_event;";    		
				List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
		    	for (PSUBlackList tr : list){
		    		date1 = DateUtil.formatLocal(tr.getCreate_date());		    		
		    	}
		    	if(date1!=null && date1.length()>9) {
		    		date = date1.substring(0,10);
		    	}
		    	
				String startDate = date+" 00:00:00";
	    		String endDate = date+" 23:59:59";
	    		List<String> assetIdList = new ArrayList<String>();
	    		StorageManager faultyStorageManager = StorageFactory.createStorageManager();	    		
				Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.LATEST);				
				if(null != eMap && !eMap.isEmpty()){
					for(EventAlert eAlert : eMap.values()){
						String target = eAlert.getTarget();
						boolean isSeedetail = false;
						EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + target.toLowerCase(), 1, false);	            
			            if (sresult != null && sresult.getResult() != null) {
			                for (Entity s : sresult.getResult()) {
			                	if(StringUtils.isNotBlank(s.get(StateConstants.HEALTHSTATUS))){
			                		String healthstatus = s.get(StateConstants.HEALTHSTATUS);	
			                		if(StringUtils.equalsIgnoreCase(healthstatus,"seedetail")) {
			                			isSeedetail = true;
			                			continue;
			                		}
				      			}
			                	if(StringUtils.isNotBlank(s.get(StateConstants.CAPACITY_SUBSTATE))){
			                		String capSubstate = s.get(StateConstants.CAPACITY_SUBSTATE);	
			                		if(StringUtils.equalsIgnoreCase(capSubstate,"TechRefresh")) {
			                			isSeedetail = true;
			                			continue;
			                		}
				      			}
			                }
			            }
			            if(!isSeedetail) {
			            	assetIdList.add(target);
			            }
					}
				}								
				List<BMCFade> assets = new ArrayList<BMCFade>();
				if(assetIdList.size()>0) {
					assets = HeatMapUtil.loadAssetsBMC(assetIdList);
				}
				SensorCollector sensorCollector = new SensorCollector();
				sensorCollector.bulkRefreshPSUFaults(assets, false);				
			}
						
			StorageManager faultyStorageManager = StorageFactory.createStorageManager();
			final EntityResult result = new EntityResult();
			result.setResult(Collections.synchronizedList(new ArrayList<Entity>()));
			if(StringUtils.isNotBlank(baselinedate)) {
				Map<String, EventAlert> eMap1 = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, date+" 00:00:00", date+" 23:59:59", FAULTY_ALERTS_QUERY_TYPE.ALL);
				Map<String, EventAlert> eMap2 = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, baselinedate+" 00:00:00", baselinedate+" 23:59:59", FAULTY_ALERTS_QUERY_TYPE.ALL);
				if(null != eMap1 && !eMap1.isEmpty()){
					for(EventAlert eAlert : eMap1.values()){
						String target = eAlert.getTarget();
						List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
						for(FaultyAlert fAlert : faultyAlerts){
							Entity fAlertEntity = new Entity("assetFaultyAlert", fAlert.getAlert().getType(), target);
							fAlertEntity.set("alertType", fAlert.getAlert().getType());
							fAlertEntity.set("subType", fAlert.getAlert().itemName());
							fAlertEntity.set("faulty", fAlert.getFaultyTypes());
							fAlertEntity.set("status", fAlert.getStatus());
							fAlertEntity.set("faultyMessage", fAlert.getFaultyMessage());
							fAlertEntity.set("createTime", fAlert.getCreateTime());
							fAlertEntity.set("diff", "1");
							result.appendResult(fAlertEntity);
							break;
						}
					}
				}
				
				if(null != eMap2 && !eMap2.isEmpty()){
					for(EventAlert eAlert : eMap2.values()){
						String target = eAlert.getTarget();
						List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
						for(FaultyAlert fAlert : faultyAlerts){
							String subType = fAlert.getAlert().itemName();
							boolean found = false;
							for(Entity ex: result.getResult()) {
								if(StringUtils.equalsIgnoreCase(ex.getName(),target) && StringUtils.equalsIgnoreCase(ex.get("subType"),subType)) {
									ex.set("diff", "0");
									found = true;
									break;
								}
							}
							if(!found) {
								Entity fAlertEntity = new Entity("assetFaultyAlert", fAlert.getAlert().getType(), target);
								fAlertEntity.set("alertType", fAlert.getAlert().getType());
								fAlertEntity.set("subType", fAlert.getAlert().itemName());
								fAlertEntity.set("faulty", fAlert.getFaultyTypes());
								fAlertEntity.set("status", fAlert.getStatus());
								fAlertEntity.set("faultyMessage", fAlert.getFaultyMessage());
								fAlertEntity.set("createTime", fAlert.getCreateTime());
								fAlertEntity.set("diff", "-1");
								result.appendResult(fAlertEntity);
							}
							break;
						}
					}
					
				}
				
				
			}else {
				String startDate = null;
				String endDate = null;
				if(StringUtils.isNotBlank(date)) {
		    		startDate = date+" 00:00:00";
		    		endDate = date+" 23:59:59";
		    	}else {
					Calendar calendar = Calendar.getInstance();		    	
			    	calendar.add(Calendar.DAY_OF_MONTH, -1);
			    	String date1 = DateUtil.formatLocal(calendar.getTime());
					String sql = "SELECT max(createTime) as create_date FROM reparo_orch.reparo_asset_alert_event;";    		
					List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
			    	for (PSUBlackList tr : list){
			    		date1 = DateUtil.formatLocal(tr.getCreate_date());
			    		if(StringUtils.isNotBlank(date1) && date1.length()>9) {
			    			date1 = date1.substring(0,10);
			    		}
			    	}
			    	
			    	startDate = date1+" 00:00:00";
		    		endDate = date1+" 23:59:59";
		    	}
		    	
				Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.ALL);
				
				final List<String> blackListedAssetList = new ArrayList<>();
				try {
					String now = new SimpleDateFormat("MM/dd/yyyy").format(new java.util.Date());
					String sql = "select * from reparo_psu_blacklist where enabled=1 and type<>'99' and start_date<=? and end_date>=? ";    		
					List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql,now,now);
			    	for (PSUBlackList tr : list){
			    		try{
							String targets = tr.getTargets();
							if(StringUtils.isNotBlank(targets)) {
								for(String targetId : targets.split("[\\s,]+")){
									try {
										if(Validator.isRack(targetId) || Validator.isLocation(targetId)) {
											if (Validator.isLocation(targetId)) {
												targetId = Validator.getRack(targetId);
											}
											List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
											if(list2!=null) {
												for (Entity at: list2) {
													blackListedAssetList.add(at.get("resourceId"));
												}
											}
										}else if(Validator.isAsset(targetId)){
											blackListedAssetList.add(targetId);
										}
									}catch(Exception ignore) {}
								}
							}
			    		}catch(Exception ignore){}
					}
				}catch(Exception ignore) {}
				
				if(null != eMap && !eMap.isEmpty()){
					ExecutorService executorService = PaasContext.newFixedThreadPool(150, 3000);
					for(final EventAlert eAlert : eMap.values()){
						
						executorService.submit(new Callable<Void>() {
							@Override
							public Void call() throws Exception {
								String target = eAlert.getTarget();
								String rackId = "";
								String sku = "";
								String region = "";
								String mfg = "";
								String dc = "";
								String ticket = "none";
								String healthstatus = "";
								try {
									EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + target.toLowerCase(), 1, false);	            
						            if (sresult != null && sresult.getResult() != null) {
						                for (Entity s : sresult.getResult()) {
						                	if (s.contains(StateConstants.RACKID) && Validator.isRack(s.get(StateConstants.RACKID))) {
						                		rackId = s.get(StateConstants.RACKID);
						                    	region = StateServerUtil.getRegion(s.get(StateConstants.RACKID));
						                    	dc = StateServerUtil.getDataCenter(s.get(StateConstants.RACKID));
						                    	
						                    }
						                	if (s.contains(StateConstants.RACKID)) {
						                		sku = s.get(StateConstants.SKU);
						                	}
						                	if (s.contains(StateConstants.MANUFACTURER)) {
						                		mfg = s.get(StateConstants.MANUFACTURER);
						                	}
						                	if(StringUtils.isNotBlank(s.get(StateConstants.TICKET))){
							      				ticket = s.get(StateConstants.TICKET);	
							      			}
						                	if(StringUtils.isNotBlank(s.get(StateConstants.HEALTHSTATUS))){
						                		healthstatus = s.get(StateConstants.HEALTHSTATUS);	
						                		if(StringUtils.equalsIgnoreCase(healthstatus,"seedetail")) {
						                			return null;
						                		}
							      			}
						                	if(StringUtils.isNotBlank(s.get(StateConstants.CAPACITY_SUBSTATE))){
						                		String capSubstate = s.get(StateConstants.CAPACITY_SUBSTATE);	
						                		if(StringUtils.equalsIgnoreCase(capSubstate,"TechRefresh")) {
						                			return null;
						                		}
							      			}
						                	
						                }
						            }
								}catch(Exception ignore) {}
								
								Map<String, String> premetricMap = new HashMap<String, String>();
								try {												
									MetricManagerFade metricManagerFade = new MetricManagerFade();							
									Entity metricEntity = metricManagerFade.getAssetMetric(target);
									Entity previousMetricEntity = metricEntity.getSingleChild("previous");					
									JsonParser jsonParser = new JsonParser();
									JsonObject previousJsonObject = null;			
									if (null != previousMetricEntity) {
										String componenetDetail = previousMetricEntity.get("sensor");
										if (StringUtils.isNotBlank(componenetDetail)) {
											previousJsonObject = jsonParser.parse(componenetDetail).getAsJsonObject();
										}
									}							
									
									if (null != previousJsonObject) {
										JsonArray premetricArray = null;
										premetricArray = previousJsonObject.has("PSU") ? previousJsonObject.getAsJsonArray("PSU") : null;
										if (null != premetricArray) {
											for (JsonElement element : premetricArray) {
												JsonObject ele = element.getAsJsonObject();
												String value = ele.get("status").getAsString();
												if(StringUtils.equalsIgnoreCase(value, "ok")) {
													String name = ele.get("name").getAsString();
													if(StringUtils.isNotBlank(name)) {
														String checkTime = null;
														if (ele.has("checkTime")) {
															checkTime = ele.get("checkTime").getAsString();
														}							
														if (StringUtils.isNotBlank(checkTime)) {
															checkTime = checkTime.substring(0, checkTime.indexOf("GMT") - 1).trim();							
														}
														if (StringUtils.isNotBlank(checkTime)) {
															premetricMap.put(name, checkTime);
														}
													}
												}
											}
										}
									}
								}catch(Exception ignore) {}
								
								List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
								for(FaultyAlert fAlert : faultyAlerts){
									String faultMsg = fAlert.getFaultyMessage();
									String lastOkDate = "";
									try {
										faultMsg = faultMsg.substring(faultMsg.indexOf("[")+1);
										faultMsg = faultMsg.substring(0, faultMsg.lastIndexOf("]"));
										String name = null;
										if(faultMsg.contains("]=")) {
											name = faultMsg.substring(0, faultMsg.indexOf("]=")+1).trim();
										}else {
											name = faultMsg.substring(0, faultMsg.indexOf("=")).trim();
										}
										lastOkDate = premetricMap.get(name);
									}catch(Exception ignore) {}
									Entity fAlertEntity = new Entity("assetFaultyAlert", fAlert.getAlert().getType(), target);
									fAlertEntity.set("alertType", fAlert.getAlert().getType());
									fAlertEntity.set("subType", fAlert.getAlert().itemName());
									fAlertEntity.set("faulty", fAlert.getFaultyTypes());
									fAlertEntity.set("status", fAlert.getStatus());
									fAlertEntity.set("sku", sku);
									fAlertEntity.set("rackId", rackId);
									fAlertEntity.set("mfg", mfg);
									fAlertEntity.set("region", region);
									fAlertEntity.set("dc", dc);
									fAlertEntity.set("ticket", ticket);
									fAlertEntity.set("healthStatus", healthstatus);
									fAlertEntity.set("blackListed", blackListedAssetList.contains(target)+"");
									fAlertEntity.set("faultyMessage", faultMsg);
									fAlertEntity.set("alertTime", fAlert.getCreateTime());
									fAlertEntity.set("checkTime", fAlert.getCreateTime());
									fAlertEntity.set("lastOkDate", lastOkDate);
									result.appendResult(fAlertEntity);
									break;
								}
								return null;
							}
							
						});
						
						
					}
					
					executorService.shutdown();
		            try {
		            	executorService.awaitTermination(10, TimeUnit.MINUTES);
		            } catch (Exception ex) {
		            	LOG.DEBUG(HeatMapUtil.class, "Executor timed out");
		            }
				}
			}
			response.setFilter("type:=PSU,date:="+date+",baselinedate:="+baselinedate);
			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "load alerted history successfully, time cost "+(System.currentTimeMillis() - start)/1000);
		} catch (Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, String.format("failure to load alerted assets %s", e.getMessage()));
		}
		return response.finish(output, callback, page);
	}
	
	@GET
	@Path("faultyalerts")
	@Produces({MediaType.APPLICATION_JSON})
	public Response loadFaultyAlerts(@QueryParam("filter")String filter,@QueryParam("callback")String callback,@QueryParam("output")String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("faultyAlerts", null, uriInfo, headers, hReq);
		String page = "/dashboard/faultyalerts.jsp";
		StorageManager faultyStorage = StorageFactory.createStorageManager();
		List<EventAlert> eventAlerts = faultyStorage.getAllLatestFaulyEvents();
		EntityResult result = new EntityResult();
		if(null != eventAlerts && !eventAlerts.isEmpty()){
			for(EventAlert eAlert : eventAlerts){
				String assetid = eAlert.getTarget();
				EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
						"asset:" + assetid.toLowerCase(), 1, false);
				String manufactuer = null;
				String sku = null;
				String rr = null;
				String rackid = null;
				String dc = null;
				String healthStatus = null;
				if(null != indexedResult && indexedResult.getTotalNum() > 0){
					Entity indexedAsset = indexedResult.getSingle();
					manufactuer = indexedAsset.get(StateConstants.MANUFACTURER);
					sku = indexedAsset.get(StateConstants.SKU);
					rr = indexedAsset.get(StateConstants.RESERVED_RESOURCE);
					rackid = indexedAsset.get(StateConstants.RACKID);
					healthStatus = indexedAsset.get(StateConstants.HEALTHSTATUS);
					dc = StateServerUtil.getRackTLA(indexedAsset.get(StateConstants.RACKID)).toUpperCase();
				}
				// ONLY for healthy asset
				if(StringUtils.isNotBlank(healthStatus) && !StringUtils.equalsIgnoreCase(healthStatus, AssetHealthStatus.healthy.name())){
					continue;
				}
				List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
				if(null != faultyAlerts && !faultyAlerts.isEmpty()){
					for(FaultyAlert fAlert : faultyAlerts){
						Entity fEntity = new Entity("", "faulty_alert", fAlert.getAlert().getTarget());
						fEntity.set("alertType", fAlert.getAlert().getType());
						fEntity.set("subType", fAlert.getAlert().itemName());
						fEntity.set("faulty", fAlert.getFaultyTypes());
						fEntity.set("status", fAlert.getStatus());
						fEntity.set("faultyMessage", fAlert.getFaultyMessage());
						fEntity.set("createTime", fAlert.getCreateTime());
						fEntity.set("processTime", fAlert.getProcessTime());
						fEntity.set(StateConstants.SKU, sku);
						fEntity.set(StateConstants.MANUFACTURER, manufactuer);
						fEntity.set(StateConstants.RESERVED_RESOURCE, rr);
						fEntity.set(StateConstants.RACKID, rackid);
						fEntity.set(StateConstants.DATACENTER, dc);
						result.appendResult(fEntity);
						
					}
				}
			}
		}
		Entity metaEntity = new Entity("", "", "meta");
		result.setMetadata(metaEntity);
		if(StringUtils.isNotBlank(filter)){
			result = result.applyMutipleValueFilter(filter, false);
		}
		response.setResult(result);
		response.setFilter(filter);
		response.setStatusMessage(PaasStatus.OK, "faulty alerts loaded");
		return response.finish(output, callback, page);
	}
	
	/*@Deprecated
	@GET
	@Path("dumpmetrics/{cacheName}")
	@Produces({MediaType.APPLICATION_JSON})
	public Response dumpMemoryMetrics(@PathParam("cacheName")String cacheName,@QueryParam("callback")String callback,@QueryParam("output")String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("faultyAlerts", null, uriInfo, headers, hReq);
		IMap<String, Entity> inMomoryCache = CacheManager.getInstance().getMap(cacheName);
		Collection<Entity> metrics = inMomoryCache.values();
		StorageManager storageManager = StorageFactory.createStorageManager();
		storageManager.cache(new ArrayList<>(metrics), "reparo_heatmap_sensor_records");
		return response.finish("json", callback, null); 
	}*/
	
//	@Deprecated
//	@GET
//	@Path("cleanup/{cacheName}/{asset}")
//	@Produces({MediaType.APPLICATION_JSON})
//	public Response cleanupMetrics(@PathParam("cacheName")String cacheName,@PathParam("asset")String assetid,@QueryParam("callback")String callback,@QueryParam("output")String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("cleanupmetrics", null, uriInfo, headers, hReq);
//		try {
//			IMap<String, Entity> inMomoryCache  = CacheManager.getInstance().getMap(cacheName);
//			inMomoryCache.remove(assetid);
//			LOG.INFO(this, "removed from cache "+assetid);
//			StorageManager storageManager = StorageFactory.createStorageManager();
//			storageManager.deleteFromCache(assetid, "reparo_heatmap_sensor_records");
//		} catch (Exception e) {
//			LOG.ERROR(this, e,"delete error");
//		}
//		return response.finish("json", callback, null);
//	}
	
	@GET
	@Path("report")
	@Produces({MediaType.APPLICATION_JSON})
	public Response report(@QueryParam("start")String start,@QueryParam("end")String end,
			@QueryParam("type")String type,@QueryParam("subType")String subType,@QueryParam("faultyTypes")String faultTypes,
			@QueryParam("output")String output,@QueryParam("callback")String callback,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/faultyalertsreportdetail.jsp";
		if(StringUtils.equalsIgnoreCase(type, "all")){
			type = "";
		}
		EntityResponse reportRes = new EntityResponse("heatmapReport", "", uriInfo, headers, hReq);
		EntityResult result = faultyAlerts(type,subType,faultTypes,start,end);
		reportRes.setResult(result);
		reportRes.setStatusMessage(PaasStatus.OK, "loaded report");
		return reportRes.finish(output, callback, page);
	}
	
	@GET
	@Path("remediationreport")
	@Produces({MediaType.APPLICATION_JSON})
	public Response remediationReport(@QueryParam("start")String start,@QueryParam("end")String end,@QueryParam("filter")String filter,
			@QueryParam("output")String output,@QueryParam("callback")String callback,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/faultyalertsremediationreport.jsp";
		EntityResponse reportRes = new EntityResponse("heatmapRemediationReport", "", uriInfo, headers, hReq);
		EntityResult result = remediationReports();
		if(StringUtils.isNotBlank(filter)){
			result = result.applyFilter(filter, false);
		}
		reportRes.setResult(result);
		reportRes.setStatusMessage(PaasStatus.OK, "loaded remediation report");
		return reportRes.finish(output, callback, page);
	}
	
	@GET
	@Path("remediationdashboard")
	@Produces({MediaType.APPLICATION_JSON})
	public Response remediationDashboard(@QueryParam("output")String output,@QueryParam("callback")String callback,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq ){
		output = "json";
		EntityResponse reportRes = new EntityResponse("heatmapRemediationDashboard", "", uriInfo, headers, hReq);
		EntityResult result = remediationDashboard();
		reportRes.setResult(result);
		reportRes.setStatusMessage(PaasStatus.OK, "loaded remediation dashboard");
		return reportRes.finish(output, null, null);
				
	}
	
	
	@POST
	@Path("sendreport")
	@Produces({MediaType.APPLICATION_JSON})
	public Response sendReport(@QueryParam("start")String start,@QueryParam("end")String end,
			@QueryParam("type")String type,@QueryParam("subType")String subType,@QueryParam("faultyTypes")String faultTypes,@QueryParam("output")String output,@QueryParam("callback")String callback,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){

		EntityResponse reportRes = new EntityResponse("heatmapReport", "", uriInfo, headers, hReq);
		EntityResult faultyReport = faultyAlerts(type,subType,faultTypes,start,end);
		String to = PaasContext.getProperty("heatmap.faulty.notification.emaillist", "lege@ebay.com");
		try {
			EmailNotify.notifyFaultyAlertReport(faultyReport.getResult(), start,end,to, null, null);
			reportRes.setStatusMessage(PaasStatus.OK, "report sent succesfully");
		} catch (Exception e) {
		    reportRes.setStatusMessage(PaasStatus.ERROR, "error sent report "+e.getMessage());
		}
		return reportRes.finish(output, callback, null);
	}
//
//
//
//	@GET
//	@Path("assetfaultyalerts/{assetid}")
//	@Produces({MediaType.APPLICATION_JSON})
//	public Response assetFaultyAlerts(@PathParam("assetid")String assetid,
//			@QueryParam("type")String type,
//			@QueryParam("subtype")String subType,
//			@QueryParam("startTime")String startTime,
//			@QueryParam("endTime")String endTime,
//			@QueryParam("output")String output,@QueryParam("callback")String callback,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("heatmapFaultyAlertsQuery", assetid, uriInfo, headers, hReq);
//		String jsp = "";
//		StorageManager faultyStorageManager = StorageFactory.createStorageManager();
//		List<String> subTypes = new ArrayList<>();
//		if(StringUtils.isNotBlank(subType)){
//			subTypes.addAll(Arrays.asList(subType.split(",")));
//		}
//		List<String> types = new ArrayList<>();
//		if(StringUtils.isNotBlank(type)){
//			types.addAll(Arrays.asList(type.split(",")));
//		}
//		Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(Arrays.asList(assetid), types, subTypes, null,startTime, endTime, FAULTY_ALERTS_QUERY_TYPE.ALL);
//		EntityResult result = new EntityResult();
//		if(null != eMap && !eMap.isEmpty()){
//			for(EventAlert eAlert : eMap.values()){
//				String target = eAlert.getTarget();
//				List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
//				for(FaultyAlert fAlert : faultyAlerts){
//					Entity fAlertEntity = new Entity("assetFaultyAlert", fAlert.getAlert().getType(), target);
//					fAlertEntity.set("alertType", fAlert.getAlert().getType());
//					fAlertEntity.set("subType", fAlert.getAlert().itemName());
//					fAlertEntity.set("faulty", fAlert.getFaultyTypes());
//					fAlertEntity.set("status", fAlert.getStatus());
//					fAlertEntity.set("faultyMessage", fAlert.getFaultyMessage());
//					fAlertEntity.set("createTime", fAlert.getCreateTime());
//					result.appendResult(fAlertEntity);
//				}
//			}
//		}
//		response.setResult(result);
//		response.setStatusMessage(PaasStatus.OK, "loaded asset faulty alerts");
//		return response.finish(output, callback, jsp);
//	}
//
//
//	@POST
//	@Path("assetmetricsandalerts")
//	@Consumes({MediaType.APPLICATION_JSON})
//	@Produces({MediaType.APPLICATION_JSON})
//	public Response assetMeticsAndAlerts(final String payload,@DefaultValue("false")@QueryParam("alertsonly")boolean faultyonly,@QueryParam("output")String output,@QueryParam("callback")String callback,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("assetsMetrics", "assetsMetrics", uriInfo, headers, hReq);
//		MetricManagerFade metricManagerFade = new MetricManagerFade();
//		try {
//			JSONObject jsonPayload = JSONObject.fromObject(payload);
//			if(!jsonPayload.containsKey("assets")){
//				throw new Exception("please specify assets list in the payload");
//			}
//			JSONArray assetsArray =jsonPayload.getJSONArray("assets");
//			List<String> assetids = new ArrayList<>();
//			for(int i = 0 ; i < assetsArray.size() ; i++){
//				assetids.add(assetsArray.get(i).toString());
//			}
//			Map<String, Entity> assetsMetricMap  = null;
//			List<MetricType> types = new ArrayList<>();
//			List<String> typeNameList = new ArrayList<>();
//			List<String> subTypesNameList = new ArrayList<>();
//			if(jsonPayload.containsKey("types")){
//				JSONArray typesArray = jsonPayload.getJSONArray("types");
//				for(int i = 0; i < typesArray.size() ; i++){
//					JSONObject typeJsonObject = typesArray.getJSONObject(i);
//					if(typeJsonObject.containsKey("name")){
//						String typeName = typeJsonObject.getString("name");
//						MetricType parsedType = MetricType.parseMetric(typeName);
//						if(null != parsedType){
//							types.add(parsedType);
//							typeNameList.add(typeName);
//							if(typeJsonObject.containsKey("subTypes")){
//								JSONArray subTypesJsonArray = typeJsonObject.getJSONArray("subTypes");
//								for(int j = 0 ;j < subTypesJsonArray.size() ; j++){
//									subTypesNameList.add(subTypesJsonArray.getString(j));
//								}
//							}else{
//								subTypesNameList.addAll(parsedType.getItems());
//							}
//						}
//					}
//				}
//				if(!faultyonly){
//					assetsMetricMap = metricManagerFade.getAssetsMetricMap(assetids, types);
//				}
//			}else{
//				if(!faultyonly){
//					assetsMetricMap = metricManagerFade.getAssetsMetricMap(assetids);
//				}
//			}
//			StorageManager faultyStorageManager = StorageFactory.createStorageManager();
//			Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(assetids, typeNameList, subTypesNameList, null,null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
//			Map<String, Map<String,JsonArray>> faultyMap = new HashMap<>();
//			for(Map.Entry<String, EventAlert> entry : eMap.entrySet()){
//				EventAlert eventAlert = entry.getValue();
//				Map<String, JsonArray> faultyAlertMap = new HashMap<>();
//				for(FaultyAlert faultyAlert : eventAlert.getFaultyAlerts()){
//					String faultyType = faultyAlert.getAlert().getType();
//			        JsonArray faultyArray = null;
//					if(faultyAlertMap.containsKey(faultyType)){
//						faultyArray = faultyAlertMap.get(faultyType);
//					}else{
//						faultyArray = new JsonArray();
//					}
//					faultyArray.add(faultyAlert.toJsonObject());
//					faultyAlertMap.put(faultyType, faultyArray);
//				}
//				faultyMap.put(entry.getKey(), faultyAlertMap);
//			}
//
//			EntityResult result = new EntityResult();
//			JsonParser jsonParser = new JsonParser();
//			for(String assetid : assetids){
//				Entity resultEntity = new Entity("assetMetric", "assetMetric", assetid);
//				JsonObject metricJson = new JsonObject();
//				List<MetricType> queryTypes = new ArrayList<>();
//				if(types.isEmpty()){
//					queryTypes.addAll(Arrays.asList(MetricType.values()));
//				}else{
//					queryTypes.addAll(types);
//				}
//				for(MetricType metricType : queryTypes){
//					String typeName = metricType.getType();
//					JsonObject typeJsonObject = new JsonObject();
//					if(!faultyonly && null != assetsMetricMap && assetsMetricMap.containsKey(assetid)){
//						Entity metricEntity = assetsMetricMap.get(assetid);
//						if(metricEntity.hasSingleChild(MetricConstants.METRICS_CURRENT) && metricEntity.getSingleChild(MetricConstants.METRICS_CURRENT).contains(typeName)){
//							typeJsonObject.add("metrics", jsonParser.parse(metricEntity.getSingleChild(MetricConstants.METRICS_CURRENT).get(typeName)));
//						}
//					}
//					if(faultyMap.containsKey(assetid) && faultyMap.get(assetid).containsKey(typeName)){
//						typeJsonObject.add("alerts", faultyMap.get(assetid).get(typeName));
//					}
//					metricJson.add(typeName, typeJsonObject);
//				}
//				resultEntity.set("metric_info", metricJson.toString());
//				result.appendResult(resultEntity);
//			}
//			response.setResult(result);
//			response.setStatusMessage(PaasStatus.OK, "loaded asset metric and alerts");
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "failure to load assets metrics and faulty events");
//			response.setStatusMessage(PaasStatus.ERROR, "failure to load assets metrics and faulty events");
//		}
//		return response.finish(callback);
//
//
//	}
//
//	@GET
//	@Path("spcstresstest/{spc}")
//	@Produces({MediaType.APPLICATION_JSON})
//	public Response spcStressTest(final @PathParam("spc")String spc,@QueryParam("num")String num,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
//		try {
//			final int connectionNum = Integer.valueOf(num);
//			new Thread(new Runnable() {
//				@Override
//				public void run() {
//					for(int i = 0; i <connectionNum ; i++){
//						String username = PaasContext.getProperty("ipmi.username", "cloudmgr");
//						final SSHManager ssh = new SSHManager(username, spc);
//						String keypath = PaasContext.getHome() + "/WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
//						try {
//							ssh.setKey(keypath, null);
//							ssh.login(15);
//							LOG.DEBUG(this, "is connected "+ssh.isConnected());
//						} catch (Exception e) {
//							LOG.ERROR(this, e,"connection error");
//						}
//					}
//
//				}
//			}).start();
//		} catch (Exception e) {
//			//ignore
//		}
//		response.setStatusMessage(PaasStatus.OK, "performed stress test for "+spc);
//		return response.finish(null);
//	}
//
//	@Deprecated
////	@POST
////	@Path("reportdiskmetrics/{serverName}")
////	@Consumes({MediaType.APPLICATION_JSON})
////	@Produces({MediaType.APPLICATION_JSON})
////	public Response reportDiskMetrics(final String payload,@PathParam("serverName")String serverName,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
////		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
////		RequestBuffer.acceptRequest(serverName, payload);
////		RequestBuffer.proceedBufferRequests();
////		response.setStatusMessage(PaasStatus.OK, "accepted disk report");
////		return response.finish(null);
////
////	}
//	@GET
//	@Path("smartdisk")
//	@Produces({MediaType.APPLICATION_JSON})
//	public Response loadSMARTDisk(@DefaultValue("true")@QueryParam("all")boolean all,@DefaultValue("100") @QueryParam("totalpagers") int pagers,@DefaultValue("0")@QueryParam("currentpage") int currentpage,
//			@QueryParam("output")String output,
//			@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		output = "json";
//		EntityResponse smartResponse = new EntityResponse("smartdisk", "", uriInfo, headers, hReq);
//		StorageManager storageManager = StorageFactory.createStorageManager();
//		String cacheName = "reparo_heatmap_disk_records";
//		List<Entity> allDiskMetrics = storageManager.getAllFromCache(cacheName);
//		List<Entity> allDiskMetricsWrapper = new ArrayList<>();
//		if(null != allDiskMetrics && !allDiskMetrics.isEmpty()){
//			allDiskMetricsWrapper = new ArrayList<>(allDiskMetrics);
//		}
//		List<Entity> resultEntities = new ArrayList<>();
//		JsonParser jsonParser = new JsonParser();
//		for(Entity dEntity: allDiskMetricsWrapper){
//			String assetid = dEntity.getName();
//			String assetMO = assetid.substring(5);
//			int pageNum = Integer.valueOf(assetMO)%pagers;
//			if(!all){
//				if(pageNum != currentpage){
//					continue;
//				}
//			}
//			try {
//				if(dEntity.hasSingleChild(MetricConstants.METRICS_CURRENT)){
//					Entity cEntity = dEntity.getSingleChild(MetricConstants.METRICS_CURRENT);
//					String diskPayload = cEntity.get("disk");
//					JsonObject jsonResult = jsonParser.parse(diskPayload).getAsJsonObject().get("disk_check_result").getAsJsonObject();
//					JsonArray attributeArray = new JsonArray();
//					if(jsonResult.has("smart check result")){
//						JsonArray smartArray = jsonResult.get("smart check result").getAsJsonArray();
//						for(int i = 0 ; i < smartArray.size() ; i++){
//							if(smartArray.get(i).getAsJsonObject().has("attributes")){
//								JsonArray attributes = smartArray.get(i).getAsJsonObject().get("attributes").getAsJsonArray();
//								if(attributes.size() > 0){
//									attributeArray.add(smartArray.get(i));
//								}
//						}
//					}
//					if(attributeArray.size() > 0){
//						EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
//						if(null != indexedResult && null != indexedResult.getSingle()){
//							Entity attributeEntity =  indexedResult.getSingle();
//							JsonObject atttributeJson = new JsonObject();
//							atttributeJson.add("smart_attributes", attributeArray);
//							attributeEntity.set("smart", atttributeJson.toString());
//							resultEntities.add(attributeEntity);
//						}
//					}
//
//				}
//			}
//		}catch (Exception e) {
//			    LOG.ERROR(this, e,"error get disk smart data "+assetid);
//			}
//
//		}
//		smartResponse.setResult(new EntityResult(resultEntities));
//		smartResponse.setStatusMessage(PaasStatus.OK, "loaded disk smart data");
//		return smartResponse.finish(output, null, null);
//	}

	@GET
	@Path("c3readonly")
	@Produces({MediaType.APPLICATION_JSON})
	public Response c3readonly(@QueryParam("output")String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/c3readonlyreport.jsp";
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		try {
			EntityResult result = HeatMapReport.c3readonlyReport();
			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "loaded c3 readonly");
		} catch (Exception e) {
			LOG.ERROR(this, e,"load c3 readonly error");
		}
		return response.finish(output, null, page);
	}
	
	
	@POST
	@Path("sensorcollector")
	@Consumes({MediaType.APPLICATION_JSON})
	@Produces({MediaType.APPLICATION_JSON})
	public Response sensorCollector(final String assets,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		JSONObject jsonTargets = JSONObject.fromObject(assets);
		JSONArray targets = jsonTargets.getJSONArray("assets");
		final List<String> assetids = new ArrayList<>();
		for(int i = 0 ; i < targets.size(); i ++){
			assetids.add(targets.getString(i));
		}
		new Thread(new Runnable() {
			@Override
			public void run() {
				IMetricManager sensorMetricManager = new SensorManager();
				Collector sensorCollector = new SensorCollector();
				sensorCollector.setCollectorTargets(assetids);
				BaseOperationalCache sensorCache = new SensorCache(assetids);
				sensorCollector.setCache(sensorCache);
				sensorMetricManager.setCollector(sensorCollector);
				sensorMetricManager.setStorage(new MetricsStorage(MetricType.SENSOR_METRIC,true));
				LOG.INFO(this, String.format("start to load sensor sdr status for %s assets on instance %s", assetids.size(),PaasContext.getFQDN()));
				sensorMetricManager.loadMetrics();
			}
		}).start();
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		response.setStatusMessage(PaasStatus.OK, String.format("distribute %s assets for sensor data collection", assetids.size()));
		return response.finish("json", null, null);
	}
	
	@POST
	@Path("selcollector")
	@Consumes({MediaType.APPLICATION_JSON})
	@Produces({MediaType.APPLICATION_JSON})
	public Response selCollector(final String assets,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		JSONObject jsonTargets = JSONObject.fromObject(assets);
		JSONArray targets = jsonTargets.getJSONArray("assets");
		final List<String> assetids = new ArrayList<>();
		for(int i = 0 ; i < targets.size(); i ++){
			assetids.add(targets.getString(i));
		}
		new Thread(new Runnable() {
			@Override
			public void run() {
				IMetricManager selMetricManager = new SelManager();
				Collector selCollector = new SELCollector();
				selCollector.setCollectorTargets(assetids);
				selMetricManager.setCollector(selCollector);
				selMetricManager.setStorage(new MetricsStorage(MetricType.SEL_METRIC,new MongoStorageManager(),true));
				LOG.INFO(this, String.format("start to load sel logs for %s assets on instance %s", assetids, PaasContext.getFQDN()));
				selMetricManager.loadMetrics();
			}
		}).start();
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		response.setStatusMessage(PaasStatus.OK, String.format("distribute %s assets for SEL data collection", assetids.size()));
		return response.finish("json", null, null);
	}
	
	
	@GET
	@Path("selsearch/{keywords}")
	@Produces({MediaType.APPLICATION_JSON})
	public Response selSearch(@PathParam("keywords")String searchKeys,@QueryParam("filter")String filter,@QueryParam("startTime") String startTime,@QueryParam("endTime") String endTime,
			@QueryParam("resultType")String resultType,@QueryParam("detail")String detail,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/selresult.jsp";
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		try {
			SelManager selManager  = new SelManager();
			List<SelFilter> selItemFilters = new ArrayList<>();
			SelFilter containFilter = new ContainFilter("all",searchKeys);
			selItemFilters.add(containFilter);
			if(StringUtils.isNotBlank(startTime)) {
				if(StringUtils.isBlank(endTime)) {
					endTime = DateUtil.formatSel(null);
				}
				SelFilter selFilter = new RangeFilter("date",startTime+","+endTime,"date");
				selItemFilters.add(selFilter);
			}
			List<Entity> selEntities = selManager.search(searchKeys,resultType, selItemFilters);
			LOG.INFO(this, "filter size " + selEntities.size());
			EntityResult  result = new EntityResult(selEntities);
			if(StringUtils.isNotBlank(filter)){
				result =  result.applyMutipleValueFilter(filter, false);
			}
			int size = null != result.getResult() ? result.getResult().size():0;
			result.setTotalScanned(size);
			if(StringUtils.isNotBlank(detail)){
				result.setMetadata("detail", "true");
			}
			if(StringUtils.isNotBlank(resultType)){
				result.setMetadata("resulttype", resultType);
			}
			result.setMetadata("keywords", searchKeys);
			response.setFilter(filter);
			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "loaded sel logs");
		} catch (Exception e) {
			LOG.ERROR(this, e,e.getMessage());
		}
		
		return response.finish(output, null, page);
	}


	@GET
	@Path("selhistorysearch/{jobId}")
	@Produces({MediaType.APPLICATION_JSON})
	public Response selHisorySearch(@PathParam("jobId")String jobId,
	                          @QueryParam("cbAll")String cbAll,@QueryParam("cbBattery")String cbBattery,@QueryParam("cbHDD")String cbHDD,@QueryParam("cbPSU")String cbPSU,@QueryParam("cbPOW")String cbPOW,@QueryParam("cbFAN")String cbFAN,@QueryParam("cbTEMP")String cbTEMP,@QueryParam("cbVOL")String cbVOL,@QueryParam("cbCPU")String cbCPU,@QueryParam("cbMEM")String cbMEM,@QueryParam("detail")String detail,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/selresult.jsp";
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);

		try {
			JobStatus j = JobsManager.getInstance().details(jobId.trim(), SchedulerManager.StatusDetailLevel.ALL, 0, 0);
			JsonNode jobResult = JacksonUtil.readValue(j.getResult(), JsonNode.class);
			final String assetid = jobResult.get(JobConstants.ID).asText();
			JsonNode selRecord = jobResult.get(JobConstants.SEL_LOG_RECORD);
			List<SelFilter> selItemFilters = new ArrayList<>();
			SelFilter containFilter = new ContainFilter("all",assetid);
			selItemFilters.add(containFilter);
			SelManager selManager  = new SelManager();
			List<Entity> selEntities = selManager.search(assetid,"0", selItemFilters);
			List<Entity> safeSelEntities = selEntities == null ? new ArrayList<Entity>() : new ArrayList<Entity>(selEntities);
			if (safeSelEntities.isEmpty()) {
				response.setResult(new EntityResult(new ArrayList<Entity>()));
				response.setStatusMessage(PaasStatus.OK, "no sel logs found");
				return response.finish(output, null, page);
			}
			Entity e = safeSelEntities.get(0);

			if(selRecord != null) {
				String selItems = selRecord.toString();
//				String selItems = "[{\"date\":\"11/12/2025 02:23:52\",\"sensor\":\"Management Subsys Health\",\"status\":\"Management controller off-line ()\"},{\"date\":\"11/11/2025 19:25:22\",\"sensor\":\"Power Supply PS1 Status\",\"status\":\"Presence detected ()\"},{\"date\":\"11/11/2025 19:25:22\",\"sensor\":\"Power Supply PS2 Status\",\"status\":\"Presence detected ()\"},{\"date\":\"11/12/2025 02:26:53\",\"sensor\":\"Management Subsys Health\",\"status\":\"Management controller off-line ()\"},{\"date\":\"11/11/2025 19:28:25\",\"sensor\":\"Power Supply PS1 Status\",\"status\":\"Presence detected ()\"},{\"date\":\"11/11/2025 19:28:25\",\"sensor\":\"Power Supply PS2 Status\",\"status\":\"Presence detected ()\"},{\"date\":\"11/12/2025 18:42:00\",\"sensor\":\"Management Subsys Health\",\"status\":\"Management controller off-line ()\"},{\"date\":\"11/12/2025 11:43:32\",\"sensor\":\"Power Supply PS1 Status\",\"status\":\"Presence detected ()\"},{\"date\":\"11/12/2025 11:43:32\",\"sensor\":\"Power Supply PS2 Status\",\"status\":\"Presence detected ()\"},{\"date\":\"11/12/2025 18:44:31\",\"sensor\":\"Management Subsys Health\",\"status\":\"Management controller off-line ()\"},{\"date\":\"11/12/2025 18:45:45\",\"sensor\":\"Management Subsys Health\",\"status\":\"Management controller off-line ()\"}]";
				e.set(StateConstants.SEL_ITEMS, selItems);
				e.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(selRecord.size()));
			}else{
				e.set(StateConstants.SEL_ITEMS, "[]");
				e.set(StateConstants.SEL_ITEMS_COUNT, "0");
			}

			LOG.INFO(this, "filter size " + safeSelEntities.size());
			EntityResult result = new EntityResult(safeSelEntities);

			int size = null != result.getResult() ? result.getResult().size():0;
			result.setTotalScanned(size);
			result.setMetadata("resulttype", "0");
			result.setMetadata("keywords", "");

			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "loaded sel logs");
		} catch (Exception e) {
			LOG.ERROR(this, e,e.getMessage());
		}

		return response.finish(output, null, page);
	}
	
	
	
	@GET
	@Path("smartsearch/{keywords}")
	@Produces({MediaType.APPLICATION_JSON})
	public Response smartSearch(@PathParam("keywords")String searchKeys,@QueryParam("filter")String filter,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/smartresult.jsp";
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		try {
			SelManager selManager  = new SelManager();
			List<SelFilter> selItemFilters = new ArrayList<>();
			SelFilter containFilter = new ContainFilter("all",searchKeys);
			selItemFilters.add(containFilter);
			
			
			
			EntityResult result = null;
			List<String> assetList = new ArrayList<String>();
			try {
				if(StringUtils.isNotBlank(filter)){
					if(StringUtils.containsIgnoreCase(filter,"rackid:")){
						String prefix = filter.substring(0, filter.indexOf("rackid:")+7);
						String temp = filter.substring(filter.indexOf("rackid:")+7);
						String suffix = "";
						if(temp.contains(",")) {
							suffix = temp.substring(temp.indexOf(","));
							temp = temp.substring(0, temp.indexOf(","));
						}
						filter = prefix+temp.replaceAll(":", "__")+suffix;
					}
					result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
				  		      "asset*", 999999, true);
					result =  result.applyMutipleValueFilter(filter, false);
		  			if(result!=null && result.getTotalNum()>0) {
		  		      for(Entity en : result.getResult()) {
		  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
		  		      		try {
		  		      			assetList.add("'"+en.get("assetid")+"'");
		  		      		}catch(Exception ignore) {}
		  		      	}
		  		      }
		  			}
				}
			}catch(Exception ignore) {}
			
			List<Entity> selEntities = selManager.searchSMART(searchKeys, assetList);
			LOG.INFO(this, "filter size " + selEntities.size());
			result = new EntityResult(selEntities);
			
			int size = null != result.getResult() ? result.getResult().size():0;
			result.setTotalScanned(size);
			result.setMetadata("keywords", searchKeys);
			response.setFilter(filter);
			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "loaded smart attributes");
		} catch (Exception e) {
			LOG.ERROR(this, e,e.getMessage());
		}
		
		return response.finish(output, null, page);
	}
	
	
	@GET
	@Path("sdrsearch/{keywords}")
	@Produces({MediaType.APPLICATION_JSON})
	public Response sdrSearch(@PathParam("keywords")String searchKeys,@QueryParam("filter")String filter,@QueryParam("startTime") String startTime,@QueryParam("endTime") String endTime,
			@QueryParam("cbAll")String cbAll,@QueryParam("cbBattery")String cbBattery,@QueryParam("cbHDD")String cbHDD,@QueryParam("cbPSU")String cbPSU,@QueryParam("cbPOW")String cbPOW,@QueryParam("cbFAN")String cbFAN,@QueryParam("cbTEMP")String cbTEMP,@QueryParam("cbVOL")String cbVOL,@QueryParam("cbCPU")String cbCPU,@QueryParam("cbMEM")String cbMEM,@QueryParam("detail")String detail,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/sdrresult.jsp";
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		try {
			SelManager selManager  = new SelManager();
			List<SelFilter> selItemFilters = new ArrayList<>();
			SelFilter containFilter = new ContainFilter("all",searchKeys);
			selItemFilters.add(containFilter);
			if(StringUtils.isNotBlank(startTime)) {
				if(StringUtils.isBlank(endTime)) {
					endTime = DateUtil.formatSel(null);
				}
				SelFilter selFilter = new RangeFilter("date",startTime+","+endTime,"date");
				selItemFilters.add(selFilter);
			}
			List<String> typeList = new ArrayList<String>();
			if(StringUtils.equalsIgnoreCase(cbAll,"on")) {
				typeList.add(SENSOR.BATTERY.getName());
				typeList.add(SENSOR.CPU.getName());
				typeList.add(SENSOR.MEMORY.getName());
				typeList.add(SENSOR.HDD.getName());
				typeList.add(SENSOR.TEMP.getName());
				typeList.add(SENSOR.FAN.getName());
				typeList.add(SENSOR.PSU.getName());
				typeList.add(SENSOR.PWR.getName());
				typeList.add(SENSOR.VOLTAGE.getName());
			}else {
				if(StringUtils.equalsIgnoreCase(cbBattery,"on")) {
					typeList.add(SENSOR.BATTERY.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbCPU,"on")) {
					typeList.add(SENSOR.CPU.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbMEM,"on")) {
					typeList.add(SENSOR.MEMORY.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbHDD,"on")) {
					typeList.add(SENSOR.HDD.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbTEMP,"on")) {
					typeList.add(SENSOR.TEMP.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbFAN,"on")) {
					typeList.add(SENSOR.FAN.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbPSU,"on")) {
					typeList.add(SENSOR.PSU.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbPOW,"on")) {
					typeList.add(SENSOR.PWR.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbVOL,"on")) {
					typeList.add(SENSOR.VOLTAGE.getName());
				}
			}
			
			EntityResult result = null;
			List<String> assetList = new ArrayList<String>();
			try {
				if(StringUtils.isNotBlank(filter)){
					if(StringUtils.containsIgnoreCase(filter,"rackid:")){
						String prefix = filter.substring(0, filter.indexOf("rackid:")+7);
						String temp = filter.substring(filter.indexOf("rackid:")+7);
						String suffix = "";
						if(temp.contains(",")) {
							suffix = temp.substring(temp.indexOf(","));
							temp = temp.substring(0, temp.indexOf(","));
						}
						filter = prefix+temp.replaceAll(":", "__")+suffix;
					}
					result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
				  		      "asset*", 999999, true);
					result =  result.applyMutipleValueFilter(filter, false);
		  			if(result!=null && result.getTotalNum()>0) {
		  		      for(Entity en : result.getResult()) {
		  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
		  		      		try {
		  		      			assetList.add("'"+en.get("assetid")+"'");
		  		      			if(assetList.size()>=5000) {
		  		      				break;
		  		      			}
		  		      		}catch(Exception ignore) {}
		  		      	}
		  		      }
		  			}
				}
			}catch(Exception ignore) {}
			
			List<Entity> selEntities = selManager.searchSDR(searchKeys, typeList, assetList);
			LOG.INFO(this, "filter size " + selEntities.size());
			// XStream may fail on synchronized wrappers; serialize a plain list instead.
			List<Entity> safeSelEntities = selEntities == null ? new ArrayList<Entity>() : new ArrayList<Entity>(selEntities);
			result = new EntityResult(safeSelEntities);
			
			int size = null != result.getResult() ? result.getResult().size():0;
			result.setTotalScanned(size);
			if(StringUtils.isNotBlank(detail)){
				result.setMetadata("detail", "true");
			}
			result.setMetadata("cbAll", cbAll);
			result.setMetadata("cbBattery", cbBattery);
			result.setMetadata("cbCPU", cbCPU);
			result.setMetadata("cbMEM", cbMEM);

			result.setMetadata("keywords", searchKeys);
			response.setFilter(filter);
			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "loaded sel logs");
		} catch (Exception e) {
			LOG.ERROR(this, e,e.getMessage());
		}
		
		return response.finish(output, null, page);
	}


	@GET
	@Path("sdrhistorysearch/{jobId}")
	@Produces({MediaType.APPLICATION_JSON})
	public Response sdrHistorySearch(@PathParam("jobId")String jobId,
	                          @QueryParam("cbAll")String cbAll,@QueryParam("cbBattery")String cbBattery,@QueryParam("cbHDD")String cbHDD,@QueryParam("cbPSU")String cbPSU,@QueryParam("cbPOW")String cbPOW,@QueryParam("cbFAN")String cbFAN,@QueryParam("cbTEMP")String cbTEMP,@QueryParam("cbVOL")String cbVOL,@QueryParam("cbCPU")String cbCPU,@QueryParam("cbMEM")String cbMEM,@QueryParam("detail")String detail,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		String page = "/dashboard/sdrresult.jsp";
		EntityResponse response = new EntityResponse("", "", uriInfo, headers, hReq);
		try {
			List<String> typeList = new ArrayList<String>();
			if(StringUtils.equalsIgnoreCase(cbAll,"on")) {
				typeList.add(SENSOR.BATTERY.getName());
				typeList.add(SENSOR.CPU.getName());
				typeList.add(SENSOR.MEMORY.getName());
				typeList.add(SENSOR.HDD.getName());
				typeList.add(SENSOR.TEMP.getName());
				typeList.add(SENSOR.FAN.getName());
				typeList.add(SENSOR.PSU.getName());
				typeList.add(SENSOR.PWR.getName());
				typeList.add(SENSOR.VOLTAGE.getName());
			}else {
				if(StringUtils.equalsIgnoreCase(cbBattery,"on")) {
					typeList.add(SENSOR.BATTERY.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbCPU,"on")) {
					typeList.add(SENSOR.CPU.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbMEM,"on")) {
					typeList.add(SENSOR.MEMORY.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbHDD,"on")) {
					typeList.add(SENSOR.HDD.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbTEMP,"on")) {
					typeList.add(SENSOR.TEMP.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbFAN,"on")) {
					typeList.add(SENSOR.FAN.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbPSU,"on")) {
					typeList.add(SENSOR.PSU.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbPOW,"on")) {
					typeList.add(SENSOR.PWR.getName());
				}
				if(StringUtils.equalsIgnoreCase(cbVOL,"on")) {
					typeList.add(SENSOR.VOLTAGE.getName());
				}
			}

			EntityResult result = null;
			JobStatus j = JobsManager.getInstance().details(jobId.trim(), SchedulerManager.StatusDetailLevel.ALL, 0, 0);
			JsonNode jobResult = JacksonUtil.readValue(j.getResult(), JsonNode.class);

			final String assetid = jobResult.get(JobConstants.ID).asText();
			BMC.BMCFade bfFade = HeatMapUtil.loadAssetBMC(assetid);
			Entity metricEntity = bfFade.getMetricEntity();

			List<Entity> selEntities = new ArrayList<>();
			JsonNode sensorRecord = jobResult.get(JobConstants.SENSOR_RECORD);
			for (String s : typeList) {
				Entity e = new Entity("sensorlog", null, assetid);
				e.set(StateConstants.SKU, metricEntity.get(StateConstants.SKU));
				e.set(StateConstants.SERIAL, metricEntity.get(StateConstants.SERIAL));
				e.set(StateConstants.REGION, metricEntity.get(StateConstants.DATACENTER));
				e.set(StateConstants.RACKID, metricEntity.get(StateConstants.RACKID));
				e.set(StateConstants.MANUFACTURER, metricEntity.get(StateConstants.MANUFACTURER));
				if (sensorRecord.has(s)) {
					String selItems = sensorRecord.get(s).toString();
					e.set(StateConstants.SEL_ITEMS, selItems);
					e.set(StateConstants.SEL_ITEMS_COUNT, String.valueOf(sensorRecord.get(s).size()));
//					e.set(StateConstants.SEL_ITEMS, "[{\"status\": \"er\",\"value\": \"Low, Failed, Presence Detected\",\"name\": \"CMOS Battery\",\"checkTime\": \"2025-08-25 04:44:03 GMT-07:00\",\"type\": \"Battery\"}]");
//					e.set(StateConstants.SEL_ITEMS_COUNT, "1");
				} else {
					e.set(StateConstants.SEL_ITEMS, "[]");
					e.set(StateConstants.SEL_ITEMS_COUNT, "0");
				}
				selEntities.add(e);
			}

			LOG.INFO(this, "filter size " + selEntities.size());
			result = new EntityResult(selEntities);

			int size = null != result.getResult() ? result.getResult().size():0;
			result.setTotalScanned(size);
			if(StringUtils.isNotBlank(detail)){
				result.setMetadata("detail", "true");
			}
			result.setMetadata("cbAll", cbAll);
			result.setMetadata("cbBattery", cbBattery);
			result.setMetadata("cbCPU", cbCPU);
			result.setMetadata("cbMEM", cbMEM);

			response.setResult(result);
			response.setStatusMessage(PaasStatus.OK, "loaded sel logs");
		} catch (Exception e) {
			LOG.ERROR(this, e,e.getMessage());
		}

		return response.finish(output, null, page);
	}
	
	
	
	private EntityResult faultyAlerts(String type,String subType,String faultyTypes,String start,String end){
		List<FAULTY_TYPE> faultyTypeList  = null;
		if(StringUtils.isNotBlank(faultyTypes)){
			faultyTypeList = new ArrayList<>();
			for(String ftString : faultyTypes.split(",")){
				FAULTY_TYPE fType = FAULTY_TYPE.parseFaulty(ftString);
				if(null != fType){
					faultyTypeList.add(fType);
				}
			}
		}
		List<String> subTypes = new ArrayList<>();
		if(StringUtils.isNotBlank(subType)){
			subTypes.addAll(Arrays.asList(subType.split(",")));
		}
		Map<String,Set<String>> faultyMap = HeatMapReport.faultyAlertReport(type,subTypes,faultyTypeList,start,end);
		EntityResult result = new EntityResult();
		for(Map.Entry<String, Set<String>> entry : faultyMap.entrySet()){
			String assetid = entry.getKey();
			Entity rEntity = new Entity("heatmap", "report", assetid);
			rEntity.set(MetricConstants.FAULTY_ITEMS, StringUtils.join(entry.getValue(), ","));
			EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
					"asset:" + assetid.toLowerCase(), 1, false);
			if(null != indexedResult && null != indexedResult.getSingle()){
				Entity indexedEntity = indexedResult.getSingle();
				String rr = indexedEntity.get(StateConstants.RESERVED_RESOURCE);
				String manufactuer = indexedEntity.get(StateConstants.MANUFACTURER);
				String sku = indexedEntity.get(StateConstants.SKU);
				String rackid = indexedEntity.get(StateConstants.RACKID);
				String dc = StateServerUtil.getRackTLA(indexedEntity.get(StateConstants.RACKID)).toUpperCase();
				rEntity.set(StateConstants.RESERVED_RESOURCE, rr);
				rEntity.set(StateConstants.SKU, sku);
				rEntity.set(StateConstants.MANUFACTURER, manufactuer);
				rEntity.set(StateConstants.RESERVED_RESOURCE, rr);
				rEntity.set(StateConstants.RACKID, rackid);
				rEntity.set(StateConstants.DATACENTER, dc);
				result.appendResult(rEntity);
			}
		}
		return result;
	}
	
	
	private EntityResult remediationReports(){
		StorageManager storageManager = StorageFactory.createStorageManager();
		int days = PaasContext.getIntProperty("heatmap.alerts.remediaiton.interval.days", 90);
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.DAY_OF_MONTH, -days);
		String startTime = DateUtil.day(calendar);
		List<EventAction> eventActions = storageManager.getFaultyAlertsActions(null, null, null, startTime, null, null);
		EntityResult result = new EntityResult();
		JsonParser jsonParser = new JsonParser();
		if(null != eventActions && !eventActions.isEmpty()){
			for(EventAction eAction : eventActions){
				try {
					Entity entity = new Entity("", "", eAction.getTargetid());
					entity.set("type", eAction.getType());
					entity.set("item", eAction.getItem());
					String detail = eAction.getDetail();
					JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();
					entity.set(TicketAction.TICKET, jsonDetail.get(TicketAction.TICKET).getAsString());
					entity.set(TicketAction.TARGETS, jsonDetail.get(TicketAction.TARGETS).getAsString());
					if(eAction.isStatus()){
						entity.set("status", "Resolved");
					}else{
						entity.set("status", "Open");
					}
					result.appendResult(entity);
				} catch (Exception e) {
					// TODO: handle exception
				}
				
			}
		}
		return result;
	}
	
	
	private EntityResult remediationDashboard(){
		StorageManager storageManager = StorageFactory.createStorageManager();
		List<EventAction> eventActions = storageManager.getFaultyAlertsActions(null, null, null, null, null, null);
		JsonParser jsonParser = new JsonParser();
		EntityResult result = new EntityResult();
		if (null != eventActions && !eventActions.isEmpty()){
			for(EventAction eAction : eventActions){
				String target = eAction.getTargetid();
				String type = eAction.getType();
				
				String item = eAction.getItem();
				String detail = eAction.getDetail();
				Date createDate = eAction.getCreateDate();
				JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();
				if(StringUtils.equalsIgnoreCase(type, "sensor") && StringUtils.equalsIgnoreCase(item, "PSU")){
					String targets = jsonDetail.get(TicketAction.TARGETS).getAsString();
					String ticket = jsonDetail.get(TicketAction.TICKET).getAsString();
					for(String assetid : targets.split(",")){
						Entity assetEntity  = null;
						EntityResult indexedAsset = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
						if (null != indexedAsset && null != indexedAsset.getSingle()){
							assetEntity = indexedAsset.getSingle(); 
						}else{
							assetEntity = new Entity("remediationDashboard", "", assetid);
							assetEntity.set(StateConstants.ASSETID, assetid);
						}
						assetEntity.set("type", type);
						assetEntity.set(StateConstants.CHASSIS, target);
						assetEntity.set(StateConstants.REMEDIATION_DETAIL, detail);
						assetEntity.set(StateConstants.CREATED, DateUtil.day(createDate));
						assetEntity.set(StateConstants.REMEDIATION_STATUS, String.valueOf(eAction.isStatus()));
						result.appendResult(assetEntity);
						
					}
				}else{
					// for other remediation, currently leave it blank
				}
				
			}
		}
		return result;
		
	}
}
