package com.ebay.cloud.reparo.api;

import java.io.StringWriter;
import java.io.PrintWriter;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Vector;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;
import org.jclouds.openstack.keystone.v1_1.config.AuthenticationServiceModule.GetAuth;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.Report;
import com.ebay.cloud.reparo.db.mongo.data.CalendarDAO;
import com.ebay.cloud.reparo.db.mongo.data.CalendarSchedule;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.ReportsIndex;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMAutoAlertSetting;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.ipmi.RegionStatus;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetAlertAccess;
import com.ebay.cloud.reparo.lifemanagement.AssetAlertMetrics;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketAssignee;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketAssigneeAccess;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketRule;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketRuleAccess;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.lifemanagement.RemediationAuditAccess;
import com.ebay.cloud.reparo.lifemanagement.RemediationAuditLog;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.Chart;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;
import net.sf.json.JSONArray;

/**
 * LCM Status APIs.
 *
 */
@Path ("/lcmstatus")
public class LcmStatus {
	   private static final String LOM_ALERTS_HISTORY_CACHE_KEY = "ipmi.lomhistroy";
	   private static final String LOM_ALERTS_HISTORY_RAW_CACHE_KEY = LOM_ALERTS_HISTORY_CACHE_KEY + ":raw";
	   private static final String LOM_ALERTS_HISTORY_OVERVIEW_CACHE_KEY = LOM_ALERTS_HISTORY_CACHE_KEY + ":overview";
	   private static final String LOM_ALERTS_HISTORY_SWITCHES_CACHE_KEY = LOM_ALERTS_HISTORY_CACHE_KEY + ":switches";
	   private static final String LOM_ALERTS_ASSET_CACHE_KEY = "ipmi.lomalerts.assetmap";
	   private static final String LOM_ALERTS_SWITCH_CACHE_KEY = "ipmi.lomalerts.switchmap";
	   private static final Pattern SUBNET_RESOURCE_ID_PATTERN =
	           Pattern.compile("(?:\\d{1,3}\\.){3}\\d{1,3}/\\d{1,2}");

    private static final class LomAlertsContext {
        private final List<LOMStatus> lomStatusList;
        private final Map<String, ArrayList<LOMStatus>> lomStatusDateMap;
        private final List<String> dateList;
        private final List<String> regionList;

        private LomAlertsContext(List<LOMStatus> lomStatusList, Map<String, ArrayList<LOMStatus>> lomStatusDateMap,
                List<String> dateList, List<String> regionList) {
            this.lomStatusList = lomStatusList;
            this.lomStatusDateMap = lomStatusDateMap;
            this.dateList = dateList;
            this.regionList = regionList;
        }
    }

    private static final class LomAlertsAssetContext implements java.io.Serializable {
        private static final long serialVersionUID = 1L;
        private final Map<String, String> assetRegionMap;
        private final Map<String, String> assetRackMap;
        private final Map<String, String> assetStatusMap;
        private final Map<String, String> assetTypeMap;

        private LomAlertsAssetContext(Map<String, String> assetRegionMap, Map<String, String> assetRackMap,
                Map<String, String> assetStatusMap, Map<String, String> assetTypeMap) {
            this.assetRegionMap = assetRegionMap;
            this.assetRackMap = assetRackMap;
            this.assetStatusMap = assetStatusMap;
            this.assetTypeMap = assetTypeMap;
        }
    }

//	/**
//	    * Query LCM status of a given fqdn
//	    *
//	    * @param fqdn  The fqdn of the hypervisor
//	    * @param output   Optional output type: json | html (default)
//	    * @param callback   The JSON callback method to be returned with the response object (optional)
//	    * @param headers
//	    * @param request
//	    * @param uriInfo
//	    * @response.representation.200.mediaType application/json
//	    * @return the json status object
//	    */
//	   @GET
//	   @Path("query/{fqdn}")
//	   @Produces("application/json")
//	   public Response queryLCMStatus(
//	   		@PathParam("fqdn")  final String fqdn,
//	   		@QueryParam("output") String output,
//	   		@QueryParam("callback") String callback,
//	   		@Context final HttpHeaders headers,
//	   		@Context HttpServletRequest request,
//	   		@Context final UriInfo uriInfo) {
//
//
//        EntityResponse r = new EntityResponse("queryLCMStatus", fqdn, uriInfo, headers, request);
//        try {
//        	if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//        	String assetid = null;
//        	if(Validator.isAsset(fqdn)){
//        		assetid = fqdn;
//        	}else{
//	            Validate.notEmpty(fqdn, "fqdn may not be empty");
//				assetid =  StateServer.getInstance().findAsset(fqdn);
//				if (assetid==null){
//		            EntityResult noderesult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
//					Validate.isTrue(noderesult.getTotalNum() ==1,
//							"Hypervisor not found." + fqdn);
//					Entity nodeserver = noderesult.getFirst();
//					assetid =  nodeserver.get(StateConstants.ASSETID);
//				}
//        	}
//			Validate.notEmpty(assetid, "assetid not found");
//
//			LCMState status = LifeCycleManager.getInstance().getLCMState(assetid, false, false);
//
//			String _status = "Unknown";
//			switch(status){
//			case New:
//			case Registered:
//			case Good:
//				_status="Asset_Is_Healthy";
//				break;
//			case Down:
//			case DownGraded:
//				_status="In_Domain_Remediation";
//				break;
//			case Error:
//				String jobStatus = null;
//				try{
//					jobStatus = LifeCycleManager.getInstance().getJobHistoryState(assetid, "OffBoard");
//				}catch(Exception ignore){}
//				if (StringUtils.isNotBlank(jobStatus) && JobStatusEnum.EXECUTING.toString().equalsIgnoreCase(jobStatus)){
//					_status="In_Domain_Offboard";
//				}else{
//					_status="In_Asset_Remediation";
//				}
//				break;
//			case InRepair:
//				_status="In_BreakFix_Remediation";
//				break;
//			case Repaired:
//				_status="In_BreakFix_Verification";
//				break;
//			case NoManaged:
//				_status="No_Remediation_Actions_Allowed";
//				break;
//			case Unknown:
//			default:
//				_status="Unknown";
//				break;
//
//			}
//
//
//			Entity e = new Entity("reparo_lcm_status_query", null, null);
//			//parameter information
//			e.set("internal_status", status.name());
//			e.set("status", _status);
//			e.set("asset_id", assetid);
//			EntityResult er = new EntityResult(e);
//			r.setResult(er);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//
//        } catch (Exception e) {
//            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
//            return r.finish(output, callback, "/dashboard/lcmstatus.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/lcmstatus.jsp");
//    }
	
	
	   
	   /**
	    * Query LCM status history of a given fqdn
	    * 
	    * @param fqdn  The fqdn of the hypervisor
	    * @param output   Optional output type: json | html (default)
	    * @param callback   The JSON callback method to be returned with the response object (optional)
	    * @param headers Raw HTTP headers for the request. Typically include:
	    *                - Content-Type: application/json
	    *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	    * @param request
	    * @param uriInfo
	    * @response.representation.200.mediaType application/json
	    * @return the json status object
	    */
	   @GET
	   @Path("queryhistory/{fqdn}")
	   @Produces("application/json")
	   public Response queryLCMStatusHistory(
	   		@PathParam("fqdn")  final String fqdn,
	   		@QueryParam("output") String output,		   		
	   		@QueryParam("callback") String callback,
	   		@Context final HttpHeaders headers,
	   		@Context HttpServletRequest request,
	   		@Context final UriInfo uriInfo) {
		   
		
        EntityResponse r = new EntityResponse("queryLCMStatusHistory", fqdn, uriInfo, headers, request);
        try {
        	if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
        	String assetid = null;
        	if(Validator.isAsset(fqdn)){
        		assetid = fqdn;
        	}else{
	            Validate.notEmpty(fqdn, "fqdn may not be empty");
	            EntityResult noderesult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
				Validate.isTrue(noderesult.getTotalNum() ==1,
						"Hypervisor not found." + fqdn);
				Entity nodeserver = noderesult.getFirst();
				assetid =  nodeserver.get(StateConstants.ASSETID);
        	}
			Validate.notEmpty(assetid, "assetid not found");	 
			List<LifeStatusDetail> list = AssetLifeManager.getInstance().getLifeStatusDetail(assetid, null, null, null, null, null, null, null);
			List<Entity> results = new ArrayList<Entity>();
			SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			if (list!=null && list.size()>0){
				for (LifeStatusDetail d : list){
					Entity e = new Entity("reparo_lcm_status_history_query", null, null);
					e.set("asset_id", assetid);
					
					LCMState status = d.getLcmState();
					String _status = "Unknown";
					switch(status){
						case New:
						case Registered:
						case Good:
							_status="Asset_Is_Healthy";
							break;
						case Down:
						case DownGraded:
							_status="In_Domain_Remediation";
							break;
						case Error:
							_status="In_Asset_Remediation";						
							break;
						case InRepair:
							_status="In_BreakFix_Remediation";
							break;
						case Repaired:
							_status="In_BreakFix_Verification";
							break;
						case NoManaged:
							_status="No_Remediation_Actions_Allowed";
							break;
						case Unknown:
						default:
							_status="Unknown";
							break;					
					}
					
					e.set("internal_status", status.name());
					e.set("status", _status);					
					e.set("update_time", sdfDate.format(d.getUpdateTime()));
					e.set("operation_name", d.getOperationName());
					e.set("operation_detail", d.getOperationDetail());
					results.add(e);
					
				}
				
			}
			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
            
        } catch (Exception e) {
            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/lcmstatushistory.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/lcmstatushistory.jsp");
    }
	   
	   
	   
//	   /**
//	    * Query Asset maintenance history of a given date range
//	    *
//	    * @param startdate  start date of the time range
//	    * @param enddate  end date of the time range
//	    * @param output   Optional output type: json | html (default)
//	    * @param callback   The JSON callback method to be returned with the response object (optional)
//	    * @param headers
//	    * @param request
//	    * @param uriInfo
//	    * @response.representation.200.mediaType application/json
//	    * @return the json status object
//	    */
//	   @GET
//	   @Path("queryhistory/maintenance")
//	   @Produces("application/json")
//	   public Response queryLCMStatusHistory(
//			@QueryParam("startdate") String startdate,
//			@QueryParam("enddate") String enddate,
//	   		@QueryParam("output") String output,
//	   		@QueryParam("callback") String callback,
//	   		@Context final HttpHeaders headers,
//	   		@Context HttpServletRequest request,
//	   		@Context final UriInfo uriInfo) {
//
//
//        EntityResponse r = new EntityResponse("queryhistory", "maintenance", uriInfo, headers, request);
//        try {
//        	if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//			Validate.notEmpty(startdate, "startdate can not be empty");
//			SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd");
//			Date startDate = null;
//			try {
//				startDate = sdfDate.parse(startdate);
//			}catch(Exception e) {
//				throw new Exception("start date not in format yyyy-MM-dd");
//			}
//
//			if(StringUtils.isBlank(enddate)) {
//				enddate = sdfDate.format(new Date());
//			}
//
//			Date endDate = null;
//			try {
//				endDate = sdfDate.parse(enddate);
//			}catch(Exception e) {
//				throw new Exception("start date not in format yyyy-MM-dd");
//			}
//
//
//			IndexManager indexManager = IndexManager.getInstance();
//			List<Entity> historic = null;
//			if (!indexManager.hasIndex(indexManager.getMaster(), IndexManager.REPORTS_INDEX)) {
//				historic = Report.load();
//			} else {
//				ReportsIndex reports = (ReportsIndex) indexManager.getIndex(indexManager.getMaster(),
//						IndexManager.REPORTS_INDEX);
//				if (reports != null) {
//					historic = reports.getList();
//				}
//			}
//
//			List<Entity> results = new ArrayList<Entity>();
//			if (historic!=null && historic.size()>0){
//				for(Entity e: historic) {
//					try {
//						Date date = sdfDate.parse(e.getName());
//						if(date.before(startDate) || date.after(endDate)) {
//							continue;
//						}
//						results.add(e);
//					}catch(Exception ignore) {}
//				}
//			}
//
//			EntityResult entityResult = new EntityResult(results);
//			r.setResult(entityResult);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//
//
//        } catch (Exception e) {
//            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
//            return r.finish(output, callback, null, e);
//        }
//
//        return r.finish(output, callback, null);
//    }
	   
	   
	   /**
	    * Query all audit log for health status change
	    * 
	    * @param fqdn  The fqdn of the hypervisor
	    * @param output   Optional output type: json | html (default)
	    * @param callback   The JSON callback method to be returned with the response object (optional)
	    * @param headers Raw HTTP headers for the request. Typically include:
	    *                - Content-Type: application/json
	    *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	    * @param request
	    * @param uriInfo
	    * @response.representation.200.mediaType application/json
	    * @return the json status object
	    */
	   @GET
	   @Path("latestremediationhistory")
	   @Produces("application/json")
	   public Response queryAuditLogHistory(	   		
	   		@QueryParam("output") String output,		   		
	   		@QueryParam("callback") String callback,
	   		@Context final HttpHeaders headers,
	   		@Context HttpServletRequest request,
	   		@Context final UriInfo uriInfo) {
		   
		
        EntityResponse r = new EntityResponse("queryAuditLogHistory", null, uriInfo, headers, request);
        try {
        	if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
        	List<RemediationAuditLog> list = RemediationAuditAccess.getLatestRemediationAuditLog();	 			
			List<Entity> results = new ArrayList<Entity>();
			SimpleDateFormat sdfDate = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			if (list!=null && list.size()>0){
				for (RemediationAuditLog d : list){
					Entity e = new Entity("RemediationAuditLog", null, null);
					e.set("asset_id", d.getAsset_id());
					String rackid = "";
					String computeType="";
					try{
						EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ d.getAsset_id().toLowerCase(), 1, false);
						if(assetresult.getTotalNum()>0){
							Entity asset = assetresult.getFirst();
							computeType =  asset.get(StateConstants.COMPUTETYPE);
							rackid = asset.get(StateConstants.RACKID);
						}
					}catch(Exception ignore){}
					e.set("rack_id", rackid);
					e.set("compute_type", computeType);
					e.set("old_status", d.getOld_status());
					e.set("new_status", d.getNew_status());
					e.set("user_id", d.getUser_id());
					e.set("comment", d.getComment());
					e.set("change_time", sdfDate.format(d.getChange_time()));
					e.set("index_time", sdfDate.format(d.getAudit_time()));
					results.add(e);					
				}
				
			}
			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
            
        } catch (Exception e) {
            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/lcmindexchangehistory.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/lcmindexchangehistory.jsp");
    }
	   
	   
	   @lombok.Generated
	    /**
	     * Get all rules for l1 auto ticketing
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("l1autoticketrules")
	    @Produces("application/json")
	    public Response l1autoticketrules(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("l1autoticketrules", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
	        try {   	       		       
	        	List<L1AutoTicketRule> list = L1AutoTicketRuleAccess.getAllL1AutoTicketRules();
	        	for (L1AutoTicketRule tr : list){
	        		try{
						Entity e = new Entity("L1AutoTicketRule", null, null);	
						e.set("type", "rule");
						e.set("id", tr.getId()+"");
						e.set("fault_type", tr.getFault_type());
						e.set("keyword", tr.getKeyword());
						e.set("nokeyword", tr.getNokeyword());
						e.set("l1_subtype", tr.getL1_subtype());
						e.set("sku_list", tr.getSku_list());
						e.set("vendor_list", tr.getVendor_list());
						e.set("enabled", tr.getEnabled()+"");						
						results.add(e);	
						
	        		}catch(Exception ignore){}
				}
	        	
//	        	List<L1AutoTicketAssignee> aList = L1AutoTicketAssigneeAccess.getAllL1AutoTicketAssignees();
//	        	for (L1AutoTicketAssignee a : aList){
//	        		try{
//						Entity e = new Entity("L1AutoTicketAssignee", null, null);
//						e.set("user_id", a.getUser_id());
//						e.set("weight", a.getWeight()+"");
//						e.set("region", a.getRegion()+"");
//						e.set("ava_date", (StringUtils.isBlank(a.getAva_date()) || a.getAva_date().equalsIgnoreCase("null") || a.getAva_date().equalsIgnoreCase("\"\""))?"":a.getAva_date());
//						e.set("unava_date", (StringUtils.isBlank(a.getUnava_date()) || a.getUnava_date().equalsIgnoreCase("null") || a.getUnava_date().equalsIgnoreCase("\"\""))?"":a.getUnava_date());
//						e.set("enabled", a.getEnabled()+"");
//						results.add(e);	
//						
//	        		}catch(Exception ignore){}
//				}
	        	
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
				r.getStatus().setStatusCode(PaasStatus.OK);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, "/dashboard/autoticketrules.jsp", e);
	        }

	        return r.finish(output, callback, "/dashboard/autoticketrules.jsp");
	    }
	   
	   

//	   /////////////
	   /**
	    * Get alerts for specific rack
	    *
	    * @param rackid Path parameter: rackid
	    * @param domain Path parameter: domain
	    * @param healthstatus Path parameter: healthstatus
	    * @param alerttype Path parameter: alerttype
	    * @param output Optional output type: json | html (default)
	    * @param callback The JSON callback method to be returned with the response object (optional)
	    * @param headers Raw HTTP headers for the request. Typically include:
	    *                - Content-Type: application/json
	    *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	    * @param request The HTTP servlet request
	    * @param uriInfo URI information for the request
	    * @response.representation.200.mediaType application/json
	    * @return the json status object
	    */
	   @GET
	   @Path("alerts/{domain}/{alerttype}/{healthstatus}/{rackid}")
	   @Produces("application/json")
	   public Response rackAlerts(
	   		@PathParam("rackid")  final String rackid,
	   		@PathParam("domain")  final String domain,
	   		@PathParam("healthstatus")  final String healthstatus,
	   		@PathParam("alerttype")  final String alerttype,
	   		@QueryParam("output") String output,
	   		@QueryParam("callback") String callback,
	   		@Context final HttpHeaders headers,
	   		@Context HttpServletRequest request,
	   		@Context final UriInfo uriInfo) {


        EntityResponse r = new EntityResponse("rackAlerts", rackid, uriInfo, headers, request);
        try {
        	if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
        	Validate.notEmpty(rackid, "rackid may not be empty");
        	List<Entity> results = new ArrayList<Entity>();
        	List<AssetAlertMetrics> alertList = AssetAlertAccess.getRackAlertStatus(domain, alerttype, healthstatus, rackid);
        	for (AssetAlertMetrics a : alertList){
        		try{
					Entity e = new Entity("AssetAlertMetrics", null, null);
					e.set("id", a.getAsset_id());
					e.set("name", (StringUtils.isNotBlank(a.getFqdn()) && !StringUtils.equalsIgnoreCase(a.getFqdn(), "null"))?a.getFqdn():a.getAsset_id());
					e.set("pid", rackid);
					e.set("fqdn", a.getFqdn());
					e.set("status", a.getHealth_status());
					e.set("adminstatus", a.getAdmin_status());
					String ticket = "None";
					if(StringUtils.isNotBlank(a.getTicket())) {
						ticket = a.getTicket();
					}
					e.set("ticket", ticket);
					e.set("isAlert_battery", a.isAlert_battery()+"");
					e.set("isAlert_cpu", a.isAlert_cpu()+"");
					e.set("isAlert_disk", a.isAlert_disk()+"");
					e.set("isAlert_fw", a.isAlert_raid()+"");
					e.set("isAlert_gpu", a.isAlert_gpu()+"");
					e.set("isAlert_lom", a.isAlert_lom()+"");
					e.set("isAlert_mb", a.isAlert_mb()+"");
					e.set("isAlert_mem", a.isAlert_mem()+"");
					e.set("isAlert_nic", a.isAlert_nic()+"");
					e.set("isAlert_psu", a.isAlert_psu()+"");
					e.set("isAlert_sku", a.isAlert_sku()+"");

					e.set("message_battery", a.getMessage_battery());
					e.set("message_cpu", a.getMessage_cpu());
					e.set("message_disk", a.getMessage_disk());
					e.set("message_fw", a.getMessage_raid());
					e.set("message_gpu", a.getMessage_gpu());
					e.set("message_lom", a.getMessage_lom());
					e.set("message_mb", a.getMessage_mb());
					e.set("message_mem", a.getMessage_mem());
					e.set("message_nic", a.getMessage_nic());
					e.set("message_psu", a.getMessage_psu());
					e.set("message_sku", a.getMessage_sku());

					for(String key: e.getKeys()) {
						if(StringUtils.equalsIgnoreCase(e.get(key),"null")) {
							e.set(key, "None");
						}
					}

					results.add(e);

        		}catch(Exception ignore){}
			}

			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);


        } catch (Exception e) {
            LOG.ERROR(this, "rackAlerts query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
        }

        return r.finish(output, null, null);
    }
	   
	   
/////////////
  /**
   * Get alerts for specific health status
   *
   * @param domain Path parameter: domain
   * @param alerttype Path parameter: alerttype
   * @param healthstatus Path parameter: healthstatus
   * @param output Optional output type: json | html (default)
   * @param callback The JSON callback method to be returned with the response object (optional)
   * @param headers Raw HTTP headers for the request. Typically include:
   *                - Content-Type: application/json
   *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
   * @param request The HTTP servlet request
   * @param uriInfo URI information for the request
   * @response.representation.200.mediaType application/json
   * @return the json status object
   */
  @GET
  @Path("alerts/{domain}/{alerttype}/{healthstatus}")
  @Produces("application/json")
  public Response alerts(
		@PathParam("domain")  final String domain,
		@PathParam("alerttype")  final String alerttype,
		@PathParam("healthstatus")  final String healthstatus,

  		@QueryParam("output") String output,		   		
  		@QueryParam("callback") String callback,
  		@Context final HttpHeaders headers,
  		@Context HttpServletRequest request,
  		@Context final UriInfo uriInfo) {
	   
	
   EntityResponse r = new EntityResponse("alerts", "alerts", uriInfo, headers, request);
   try {
   	if (!r.hasPermission(request, false)) {
           return r.finish(output, callback, "/dashboard/index.jsp");
       }
		List<Entity> results = new ArrayList<Entity>();
		List<AssetAlertMetrics> alertList = AssetAlertAccess.getRackList(domain, alerttype, healthstatus);
		int totalCount = 0;
		for (AssetAlertMetrics a : alertList){
			try{
				Entity e = new Entity("AssetAlertMetrics", null, null);
				e.set("id", a.getRack_id());
				e.set("name", a.getRack_id()+" ("+a.getCount()+")");
				e.set("status", a.getHealth_status());
				e.set("pid", "0");
				results.add(e);	
				totalCount += a.getCount();
				
			}catch(Exception ignore){}
		}
		
		EntityResult entityResult = new EntityResult(results);
		r.setResult(entityResult);
		r.setFilter(totalCount+"");
		r.getStatus().setStatusCode(PaasStatus.OK);
		
       
   } catch (Exception e) {
       LOG.ERROR(this, "alerts query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
   }

   return r.finish(output, null, null);
}
	   
	   ////////////
  
  /**
   * Get all assets in techrefresh for domain
   *
   * @param domain Path parameter: domain
   * @param output Optional output type: json | html (default)
   * @param callback The JSON callback method to be returned with the response object (optional)
   * @param headers Raw HTTP headers for the request. Typically include:
   *                - Content-Type: application/json
   *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
   * @param request The HTTP servlet request
   * @param uriInfo URI information for the request
   * @response.representation.200.mediaType application/json
   * @return the json status object
   */
  @GET
  @Path("techrefresh/{domain}/")
  @Produces("application/json")
  public Response techrefreshInsight(
		@PathParam("domain")  final String domain,
		@QueryParam("output") String output,		   		
  		@QueryParam("callback") String callback,
  		@Context final HttpHeaders headers,
  		@Context HttpServletRequest request,
  		@Context final UriInfo uriInfo) {
	   
	
   EntityResponse r = new EntityResponse("techrefreshInsight", "techrefreshInsight", uriInfo, headers, request);
   try {
   	if (!r.hasPermission(request, false)) {
           return r.finish(output, callback, "/dashboard/index.jsp");
       }
		List<Entity> results = new ArrayList<Entity>();
		List<AssetAlertMetrics> alertList = AssetAlertAccess.getRackList(domain, "all", "all");
		int totalCount = 0;
		for (AssetAlertMetrics a : alertList){
			try{
				boolean pendingTR = false;
				Date logicalTR = SnowClient.getService().getRackDeadLine(Validator.getRackLocation(a.getRack_id()), false);
		        DateFormat dateFormat = new SimpleDateFormat("MM-yyyy");
		        String date = dateFormat.format(logicalTR);		        
		        Calendar c = Calendar.getInstance();
		        c.setTime(new Date());
		        c.add(Calendar.DATE, -90);
		        if(logicalTR.after(c.getTime())) {
		        	pendingTR = true;
		        }else {
		        	continue;
		        }
				Entity e = new Entity("AssetAlertMetrics", null, null);
				e.set("id", a.getRack_id());
				e.set("tfdate", date);
				e.set("name", a.getRack_id()+" ("+date+")");
				e.set("status", pendingTR+"");
				e.set("pid", "0");
				results.add(e);	
				totalCount += 1;
				
			}catch(Exception ignore){}
		}
		Collections.sort(results, new Comparator<Entity>(){
		   public int compare(Entity e1, Entity e2){
			      return e1.get("tfdate").compareTo(e2.get("tfdate"));
		   }
		});
		EntityResult entityResult = new EntityResult(results);
		r.setResult(entityResult);
		r.setFilter(totalCount+"");
		r.getStatus().setStatusCode(PaasStatus.OK);
		
       
   } catch (Exception e) {
       LOG.ERROR(this, "alerts query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
   }

   return r.finish(output, null, null);
}
	   
	   
  		//////////
	   @lombok.Generated
	    /**
	     * Get dcts calendar
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("dctscalendar")
	    @Produces("application/json")
	    public Response dctscalendar(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("dctscalendar", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
//	        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");
//	        List<CalendarSchedule> hwfList = CalendarDAO.instance().getAllSchedulers();
//	        for(CalendarSchedule schedule: hwfList) {
//	        	try {
//		        	String id = schedule.getId();
//		        	String calendarId = schedule.getCalendarId();
//		        	String category = schedule.getCategory();
//		        	String state = schedule.getState();
//		        	String start = sdf.format(schedule.getStart());
//		        	String end = sdf.format(schedule.getEnd());
//		        	String title = schedule.getTitle();
//		        	String location = schedule.getLocation();
//		        	String color = schedule.getColor();
//		        	String bgColor = schedule.getBgColor();
//		        	String dragBgColor = schedule.getDragBgColor();
//		        	String borderColor = schedule.getBorderColor();
//		        	boolean isFocused = schedule.isFocused();
//		        	boolean isPending = schedule.isPending();
//		        	boolean isVisible = schedule.isVisible();
//		        	boolean isAllDay = schedule.isAllDay();
//		        	boolean isPrivate = schedule.isPrivate();
//		        	boolean isReadOnly = schedule.isReadOnly();
//		        	Entity e = new Entity("dctscalendar", null, null);
//		        	e.set("id", id);
//		        	e.set("calendarId", calendarId);
//		        	e.set("category", category);
//		        	e.set("state", state);
//		        	e.set("start", start);
//		        	e.set("end", end);
//		        	e.set("title", title);
//		        	e.set("location", location);
//		        	e.set("color", color);
//		        	e.set("bgColor", bgColor);
//		        	e.set("dragBgColor", dragBgColor);
//		        	e.set("borderColor", borderColor);
//		        	e.set("isFocused", isFocused+"");
//		        	e.set("isPending", isPending+"");
//		        	e.set("isVisible", isVisible+"");
//		        	e.set("isAllDay", isAllDay+"");
//		        	e.set("isPrivate", isPrivate+"");
//		        	e.set("isReadOnly", isReadOnly+"");
//		        	results.add(e);
//	        	}catch(Throwable ignore) {}
//	        }
	        
	        List<L1AutoTicketAssignee> aList = L1AutoTicketAssigneeAccess.getAllL1AutoTicketAssignees();
        	for (L1AutoTicketAssignee a : aList){
        		try{
					Entity e = new Entity("L1AutoTicketAssignee", null, null);
					e.set("user_id", a.getUser_id());
					e.set("weight", a.getWeight()+"");
					e.set("region", a.getRegion()+"");
					e.set("function", a.getFunction()+"");
					e.set("enabled", a.getEnabled()+"");
					results.add(e);	
					
        		}catch(Exception ignore){}
			}
        	
	        try {   	       		       
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
				r.getStatus().setStatusCode(PaasStatus.OK);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, "/dashboard/dctscalendar.jsp", e);
	        }

	        return r.finish(output, callback, "/dashboard/dctscalendar.jsp");
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Get dcts calendar schedules
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("dctscalendarschedules")
	    @Produces("application/json")
	    public Response dctscalendarschedules(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("dctscalendarschedules", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
	        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");
	        sdf.setTimeZone(TimeZone.getTimeZone("GMT"));
	        List<CalendarSchedule> scheduleList = CalendarDAO.instance().getAllSchedulers();
	        LOG.INFO(this, "DCTS calendar schedules served: host=" + PaasContext.getHostname()
                        + ", scheduleCount=" + scheduleList.size());
	        for(CalendarSchedule schedule: scheduleList) {
	        	try {
		        	String id = schedule.getId();
		        	String calendarId = schedule.getCalendarId();
		        	String category = schedule.getCategory();
		        	String state = schedule.getState();
		        	String weight = schedule.getWeight();
		        	String start = sdf.format(schedule.getStart());
		        	String end = sdf.format(schedule.getEnd());
		        	String title = schedule.getTitle();
		        	String location = schedule.getLocation();
		        	String color = schedule.getColor();
		        	String bgColor = schedule.getBgColor();
		        	String dragBgColor = schedule.getDragBgColor();
		        	String borderColor = schedule.getBorderColor();
		        	boolean isFocused = schedule.isFocused();
		        	boolean isPending = schedule.isPending();
		        	boolean isVisible = schedule.isVisible();
		        	boolean isAllDay = schedule.isAllDay();
		        	boolean isPrivate = schedule.isPrivate();
		        	boolean isReadOnly = schedule.isReadOnly();
		        	Entity e = new Entity("dctscalendar", null, null);
		        	e.set("id", id);
		        	e.set("calendarId", calendarId);
		        	e.set("category", category);
		        	e.set("state", state);
		        	e.set("weight", weight);
		        	e.set("start", start);
		        	e.set("end", end);
		        	e.set("title", title);
		        	e.set("location", location);
		        	e.set("color", color);
		        	e.set("bgColor", bgColor);
		        	e.set("dragBgColor", dragBgColor);
		        	e.set("borderColor", borderColor);
		        	e.set("isFocused", isFocused+"");
		        	e.set("isPending", isPending+"");
		        	e.set("isVisible", isVisible+"");
		        	e.set("isAllDay", isAllDay+"");
		        	e.set("isPrivate", isPrivate+"");
		        	e.set("isReadOnly", isReadOnly+"");
		        	results.add(e);
	        	}catch(Throwable ignore) {}
	        }
	        try {   	       		       
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
				r.getStatus().setStatusCode(PaasStatus.OK);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        Response response = r.finish(output, callback, null);
	        return Response.fromResponse(response)
                        .header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0, private")
                        .header("Pragma", "no-cache")
                        .header("Expires", "0")
                        .build();
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Download dcts calendar
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("downloaddctscalendar")
	    @Produces("application/json")
	    public Response downloaddctscalendar(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("downloaddctscalendar", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
	        List<CalendarSchedule> scheduleList = CalendarDAO.instance().getAllSchedulers();
	        
			DateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");					
			TimeZone pstTimeZone = TimeZone.getTimeZone("America/Los_Angeles");
			sdf.setTimeZone(pstTimeZone);
			if(scheduleList==null) {
				scheduleList = new ArrayList<CalendarSchedule>();
			}
	        for(CalendarSchedule schedule: scheduleList) {
	        	try {
		        	String state = schedule.getState();
		        	String weight = schedule.getWeight();
		        	String start = sdf.format(schedule.getStart());
		        	String end = sdf.format(schedule.getEnd());
		        	String title = schedule.getTitle();
		        	String location = schedule.getLocation();
		        	Entity e = new Entity("dctscalendar", null, null);
		        	e.set("userid", state);
		        	e.set("title", title);
		        	e.set("weight", weight);
		        	e.set("start", start);
		        	e.set("end", end);		        	
		        	e.set("comment", location);		        	
		        	results.add(e);
	        	}catch(Throwable ignore) {}
	        }
	        
	        Collections.sort(results, new Comparator<Entity>(){
	        	   public int compare(Entity e1, Entity e2){
	        	      return e1.get("start").compareTo(e2.get("start"));
	        	   }
	        	});
	        
	        try {   	       		       
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
				r.getStatus().setStatusCode(PaasStatus.OK);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   @lombok.Generated
	    /**
	     * Get all offline PSU
	     *
	     * @param output Optional output type: json | html (default)
	     * @param isWarmCache Optional query parameter: warmcache
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("offlinepsu")
	    @Produces("application/json")
	    public Response offlinepsu(
	    		@QueryParam("output") String output,
	    		@QueryParam("warmcache") boolean isWarmCache,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("offlinepsu",
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();


	        Map<String, Integer> dateMap = new HashMap<String, Integer>();
    		Integer total = 0;

    		try {
    			if(isWarmCache) {
    				dateMap = (Map<String, Integer>)CacheManager.getInstance().get("psustatus.warm.history.data");
    				total = (Integer)CacheManager.getInstance().get("psustatus.warm.history.total");
    			}else {
    				dateMap = (Map<String, Integer>)CacheManager.getInstance().get("psustatus.prod.history.data");
    				total = (Integer)CacheManager.getInstance().get("psustatus.prod.history.total");
    			}

    			if(dateMap==null || dateMap.size()==0 || total==null || total==0) {
    				Calendar calendar = Calendar.getInstance();
    		    	calendar.add(Calendar.DAY_OF_MONTH, -1);
    		    	String date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);
    	    		String endDate = date+" 23:59:59";

    	    		calendar = Calendar.getInstance();
    		    	calendar.add(Calendar.DAY_OF_MONTH, -31);
    		    	date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);
    	    		String startDate = date+" 00:00:00";

    	    		StorageManager faultyStorageManager = StorageFactory.createStorageManager();
    	    		Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null, startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.ALL);

    	    		if(eMap!=null && eMap.size()>0) {

    	    			final HashMap<String, Boolean> assetTypeMap = new HashMap<String, Boolean>();
        		  		final HashMap<String, Boolean> assetStatusMap = new HashMap<String, Boolean>();

        		  		Integer warmTotal = 0;
        		  		Integer prodTotal = 0;

    		        	EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
    			  	  		      "asset*", 999999, true);
    		  			if(result!=null && result.getTotalNum()>0) {
    		  		      for(Entity en : result.getResult()) {
    		  		    	String assetid = en.get("assetid");
    		  		        if(StringUtils.isNotBlank(assetid)){
    		  		        	boolean isWC = StringUtils.equalsIgnoreCase(en.get("computetype"),"Warm Cache");
    		  		      		assetTypeMap.put(assetid, isWC);
    		  		      		boolean isSeedetail = StringUtils.equalsIgnoreCase(en.get("healthstatus"),"seedetail");
    		  		      		if(!isSeedetail) {
    		  		      			isSeedetail = StringUtils.equalsIgnoreCase(en.get("capacitysubstate"),"techrefresh");
    		  		      		}
    		  		      		assetStatusMap.put(assetid, isSeedetail);
    		  		      		if(!isSeedetail) {
		  		      				if(isWC) {
		  		      					warmTotal++;
		  		      				}else {
		  		      					prodTotal++;
		  		      				}
		  		      			}
    		  		      	}
    		  		      }
    		  			}

    		  			Map<String, Integer> prodDateMap = new HashMap<String, Integer>();
    		  			Map<String, Integer> warmDateMap = new HashMap<String, Integer>();


    		  			for(EventAlert eAlert : eMap.values()){
        	    			List<FaultyAlert> faultyAlerts = eAlert.getFaultyAlerts();
        	    			String target = eAlert.getTarget();
        	    			if(assetStatusMap.containsKey(target) && assetStatusMap.get(target)) {
                    			continue;
                    		}

          		      		if((assetTypeMap.containsKey(target) && assetTypeMap.get(target))) {
	          		      		for(FaultyAlert fAlert : faultyAlerts){
	        						String d = fAlert.getCreateTime().substring(0,10);
	        						if(warmDateMap.containsKey(d)) {
	        							warmDateMap.put(d, warmDateMap.get(d)+1);
	        						}else {
	        							warmDateMap.put(d, 1);
	        						}
	        						break;
	        					}
          		      		}else {
	        					for(FaultyAlert fAlert : faultyAlerts){
	        						String d = fAlert.getCreateTime().substring(0,10);
	        						if(prodDateMap.containsKey(d)) {
	        							prodDateMap.put(d, prodDateMap.get(d)+1);
	        						}else {
	        							prodDateMap.put(d, 1);
	        						}
	        						break;
	        					}
          		      		}
        	    		}

    		  			if(isWarmCache) {
    		  				dateMap = warmDateMap;
    		  				total = warmTotal;
    		  			}else {
    		  				dateMap = prodDateMap;
    		  				total = prodTotal;
    		  			}
    		  			if(warmDateMap.size()>0) {
    		  				CacheManager.getInstance().set("psustatus.warm.history.data", warmDateMap, 3600*12);
    		  			}

    		  			if(prodDateMap.size()>0) {
    		  				CacheManager.getInstance().set("psustatus.prod.history.data", prodDateMap, 3600*12);
    		  			}

    		  			if(warmTotal>0) {
    		  				CacheManager.getInstance().set("psustatus.warm.history.total", warmTotal, 3600*12);
    		  			}

    		  			if(prodTotal>0) {
    		  				CacheManager.getInstance().set("psustatus.prod.history.total", prodTotal, 3600*12);
    		  			}


    	    		}


    			}


    		}catch(Exception ignore) {}

    		Map<String, String> dateMap2 = null;
	        try {
	        	if(isWarmCache) {
	        		dateMap2 = (Map<String, String>)CacheManager.getInstance().get("lomstatus.offline.warm.history");
	        	}else {
	        		dateMap2 = (Map<String, String>)CacheManager.getInstance().get("lomstatus.offline.prod.history");
	        	}
	        	if(dateMap2==null || dateMap2.size()==0) {
	        		dateMap2 = IPMIStatusAccess.getOfflineLomStatus(isWarmCache);
	        		if(dateMap2!=null && dateMap2.size()>0) {
	        			if(isWarmCache) {
	        				CacheManager.getInstance().set("lomstatus.offline.warm.history", dateMap2, 3600*1);
	        			}else {
	        				CacheManager.getInstance().set("lomstatus.offline.prod.history", dateMap2, 3600*1);
	        			}
	        		}
	        	}
	        }catch(Exception ignore) {}

            ArrayList<String> sortedDates = new ArrayList<String>(dateMap.keySet());
	        Collections.sort(sortedDates);
            long utcdelta = Chart.getLocalToUtcDelta();
            DateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            for (String date : sortedDates) {
            	try {

	                long utc = 0;
	                try {
	                    Date dutc = DateUtil.parse(date);
	                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
	                } catch (Exception dpe) {
	                    //ignore
	                }

	                Integer count = dateMap.get(date);

	                if(dateMap2!=null && dateMap2.size()>0) {
		                String counts = dateMap2.get(date);
		                if(StringUtils.isNotBlank(counts)) {
			                String[] countArray = counts.split("__");
			                total = Integer.parseInt(countArray[0]) + Integer.parseInt(countArray[1]);
		                }
	                }

	                float mpercent = 0f;
	                try {
	                    mpercent = (float)count /
	                        (float)(total) * 100;
	                } catch (Exception nfe) {
	                    //ignore
	                }

	                Entity e = new Entity(isWarmCache?"offlinepsu_warmcache":"offlinepsu_prod", null, null);
		        	e.set("date", sdf.format(new Date(utc)));
		        	e.set("total", total+"");
		        	e.set("maintenance_percent", String.format("%.2f", mpercent));
		        	results.add(e);
	        	}catch(Throwable ignore) {}

            }

	        try {
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   
	   
	   
	   @lombok.Generated
	    /**
	     * Get all offline BMC
	     *
	     * @param output Optional output type: json | html (default)
	     * @param isWarmCache Optional query parameter: warmcache
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("offlinebmc")
	    @Produces("application/json")
	    public Response offlinebmc(
	    		@QueryParam("output") String output,
	    		@QueryParam("warmcache") boolean isWarmCache,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("offlinebmc",
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();


	        Map<String, String> dateMap = null;
	        try {
	        	dateMap = (Map<String, String>)CacheManager.getInstance().get("lomstatus.offline.history."+(isWarmCache?"warmcache":"prod"));
	        	if(dateMap==null || dateMap.size()==0) {
	        		dateMap = IPMIStatusAccess.getOfflineLomStatus(isWarmCache);
	        		if(dateMap!=null && dateMap.size()>0) {
	        			CacheManager.getInstance().set("lomstatus.offline.history."+(isWarmCache?"warmcache":"prod"), dateMap, 3600*1);
	        		}
	        	}
	        }catch(Exception ignore) {}
	        DateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            ArrayList<String> sortedDates = new ArrayList<String>(dateMap.keySet());
	        Collections.sort(sortedDates);
            long utcdelta = Chart.getLocalToUtcDelta();
            for (String date : sortedDates) {
            	try {
	                long utc = 0;
	                try {
	                    Date dutc = DateUtil.parse(date);
	                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
	                } catch (Exception dpe) {
	                    //ignore
	                }



	                String counts = dateMap.get(date);
	                String[] countArray = counts.split("__");
	                int total = Integer.parseInt(countArray[0]) + Integer.parseInt(countArray[1]);
	                int unping = Integer.parseInt(countArray[1]);

	                float mpercent = 0f;
	                try {
	                    mpercent = (float)unping /
	                        (float)(total) * 100;
	                } catch (Exception nfe) {
	                    //ignore
	                }

	                Entity e = new Entity(isWarmCache?"offlinebmc_warmcache":"offlinebmc_prod", null, null);
		        	e.set("date", sdf.format(new Date(utc)));
		        	e.set("total", total+"");
		        	e.set("maintenance_percent", String.format("%.2f", mpercent));
		        	results.add(e);
            	}catch(Throwable ignore) {}
            }

	        try {
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   
	   
	   @lombok.Generated
	    /**
	     * Get remediation metrics for provisioned server
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("remediationmetricsprod")
	    @Produces("application/json")
	    public Response remediationmetricsprod(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("remediationmetricsprod", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
	        
	        IndexManager indexManager = IndexManager.getInstance();
            ReportsIndex reports = (ReportsIndex)indexManager.getIndex(indexManager.getMaster(),
                IndexManager.REPORTS_INDEX);
            
            long utcdelta = Chart.getLocalToUtcDelta();
            DateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
            if(reports!=null && reports.getList()!=null) {
	            for (Entity report : reports.getList()) {
	            	try {
		            	if (Integer.parseInt(report.get("maintenance_warmcache")) == 0) {
		                    continue;
		                }                
		                long utc = 0;
		                try {
		                    Date dutc = DateUtil.parse(report.getName());
		                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
		                } catch (Exception dpe) {
		                    //ignore
		                }
		                
		                float mpercent = 0f;
		                try {
		                    mpercent = (float)((((Integer.parseInt(report.get("maintenance_managed"))) - (Integer.parseInt(report.get("maintenance_warmcache")))) /
		                        (float)(Integer.parseInt(report.get("servers")))) * 100);
		                } catch (Exception nfe) {
		                    //ignore
		                }
		                
		                Entity e = new Entity("remediationmetrics_prod", null, null);
			        	e.set("date", sdf.format(new Date(utc)));
			        	e.set("total", report.get("servers"));
			        	e.set("maintenance_percent", String.format("%.2f", mpercent));
			        	results.add(e);
	            	}catch(Throwable ignore) {}
	            }
            }
			
	        Collections.sort(results, new Comparator<Entity>(){
	        	   public int compare(Entity e1, Entity e2){
	        	      return e1.get("date").compareTo(e2.get("date"));
	        	   }
	        	});
	        
	        try {   	       		       
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
				r.getStatus().setStatusCode(PaasStatus.OK);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   
	   
	   @lombok.Generated
	    /**
	     * Get remediation metrics for warmcache
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("remediationmetricswarmcache")
	    @Produces("application/json")
	    public Response remediationmetricswarmcache(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("remediationmetricswarmcache",
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();

	        IndexManager indexManager = IndexManager.getInstance();
           ReportsIndex reports = (ReportsIndex)indexManager.getIndex(indexManager.getMaster(),
               IndexManager.REPORTS_INDEX);

           long utcdelta = Chart.getLocalToUtcDelta();
           DateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
           if(reports!=null && reports.getList()!=null) {
	            for (Entity report : reports.getList()) {
	            	try {
		            	if (Integer.parseInt(report.get("maintenance_warmcache")) == 0) {
		                    continue;
		                }
		                long utc = 0;
		                try {
		                    Date dutc = DateUtil.parse(report.getName());
		                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
		                } catch (Exception dpe) {
		                    //ignore
		                }

		                float mpercent = 0f;
		                try {
		                	mpercent = (float)Integer.parseInt(report.get("maintenance_warmcache")) /
		                            (float)(Integer.parseInt(report.get("assets")) - Integer.parseInt(report.get("servers"))) * 100;
		                } catch (Exception nfe) {
		                    //ignore
		                }

		                Entity e = new Entity("remediationmetrics_warmcache", null, null);
			        	e.set("date", sdf.format(new Date(utc)));
			        	e.set("total", (Integer.parseInt(report.get("assets")) - Integer.parseInt(report.get("servers")))+"");
			        	e.set("maintenance_percent", String.format("%.2f", mpercent));
			        	results.add(e);
	            	}catch(Throwable ignore) {}
	            }
           }

	        Collections.sort(results, new Comparator<Entity>(){
	        	   public int compare(Entity e1, Entity e2){
	        	      return e1.get("date").compareTo(e2.get("date"));
	        	   }
	        	});

	        try {
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Get remediation metrics for all assets
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("remediationmetricsall")
	    @Produces("application/json")
	    public Response remediationmetricsall(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("remediationmetricsall",
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();

	        IndexManager indexManager = IndexManager.getInstance();
           ReportsIndex reports = (ReportsIndex)indexManager.getIndex(indexManager.getMaster(),
               IndexManager.REPORTS_INDEX);

           long utcdelta = Chart.getLocalToUtcDelta();
           DateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
           if(reports!=null && reports.getList()!=null) {
	            for (Entity report : reports.getList()) {
	            	try {
		            	long utc = 0;
		                try {
		                    Date dutc = DateUtil.parse(report.getName());
		                    utc = ((long)((dutc.getTime() - utcdelta) / 60000)) * 60000;
		                } catch (Exception dpe) {
		                    //ignore
		                }

		                float mpercent = 0f;
		                try {
		                	mpercent = (float)(((Integer.parseInt(report.get("maintenance_managed"))) /
		                            (float)(Integer.parseInt(report.get("assets")))) * 100);
		                } catch (Exception nfe) {
		                    //ignore
		                }

		                Entity e = new Entity("remediationmetrics_all", null, null);
			        	e.set("date", sdf.format(new Date(utc)));
			        	e.set("total", report.get("assets"));
			        	e.set("maintenance_percent", String.format("%.2f", mpercent));
			        	results.add(e);
	            	}catch(Throwable ignore) {}
	            }
           }

	        Collections.sort(results, new Comparator<Entity>(){
	        	   public int compare(Entity e1, Entity e2){
	        	      return e1.get("date").compareTo(e2.get("date"));
	        	   }
	        	});

	        try {
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   
	   
	   @lombok.Generated
	    /**
	     * Get L1 auto ticketing assignees
	     *
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @GET
	    @Path("l1autoticketassignees")
	    @Produces("application/json")
	    public Response l1autoticketassignees(
	    		@QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
	        EntityResponse r = new EntityResponse("l1autoticketassignees", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
	        try {   	       		       
	        	HashMap<String, Float> oooSetPairs = L1AutoTicketAssigneeAccess.getAllOOOAssignee();
	        	Set<String> oooSet = null;
	        	if(oooSetPairs!=null) {
	        		oooSet = oooSetPairs.keySet();
	        	}
	        	List<L1AutoTicketAssignee> aList = L1AutoTicketAssigneeAccess.getAllL1AutoTicketAssignees();
	        	for (L1AutoTicketAssignee a : aList){
	        		try{
						Entity e = new Entity("L1AutoTicketAssignee", null, null);
						if(oooSet!=null && oooSet.contains(a.getUser_id())) {
							e.set("user_id", a.getUser_id()+"(OOO)");
						}else {
							e.set("user_id", a.getUser_id());
						}
						e.set("user_origin", a.getUser_id());
						e.set("weight", a.getWeight()+"");
						e.set("weight_override", oooSetPairs==null?"n/a":oooSetPairs.get(a.getUser_id())+"");
						e.set("region", a.getRegion()+"");
						e.set("function", a.getFunction()+"");
						e.set("ava_date", (StringUtils.isBlank(a.getAva_date()) || a.getAva_date().equalsIgnoreCase("null") || a.getAva_date().equalsIgnoreCase("\"\""))?"":a.getAva_date());
						e.set("unava_date", (StringUtils.isBlank(a.getUnava_date()) || a.getUnava_date().equalsIgnoreCase("null") || a.getUnava_date().equalsIgnoreCase("\"\""))?"":a.getUnava_date());
						e.set("enabled", a.getEnabled()+"");
						results.add(e);	
						
	        		}catch(Exception ignore){}
				}
	        	
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
				r.getStatus().setStatusCode(PaasStatus.OK);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
	            return r.finish(output, callback, null, e);
	        }

	        return r.finish(output, callback, null);
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Add L1 auto ticketing rule
	     *
	     * @param faultType Form parameter: faulttype
	     * @param vendors Form parameter: vendors
	     * @param skus Form parameter: sku
	     * @param keyword Form parameter: keyword
	     * @param nokeyword Form parameter: nokeyword
	     * @param l1Category Form parameter: l1category
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	   	@POST
	    @Path("l1autoticketrules/add")
	    @Produces("application/json")
	    public Response addl1autoticketrule(
	    		@FormParam("faulttype") String faultType,
	    		@FormParam("vendors") List<String> vendors,
	    		@FormParam("sku") List<String> skus,
	    		@FormParam("keyword") String keyword,
	    		@FormParam("nokeyword") String nokeyword,
	    		@FormParam("l1category") String l1Category,
	            @QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
		   EntityResponse r = new EntityResponse("l1autoticketrules", 
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();      
		    boolean result = false;
		    String msg = null;
	        try {   
	       	
	        	if(StringUtils.isNotBlank(faultType)) {
	        		L1AutoTicketRule l1AutoTicketRule = new L1AutoTicketRule(faultType, StringUtils.join(vendors, ","), l1Category, keyword, nokeyword, StringUtils.join(skus, ","), 1);
	        		result = L1AutoTicketRuleAccess.insertL1AutoTicketRule(l1AutoTicketRule);
	        	}	
	        	List<L1AutoTicketRule> list = L1AutoTicketRuleAccess.getAllL1AutoTicketRules();
	        	for (L1AutoTicketRule tr : list){
	        		try{
						Entity e = new Entity("L1AutoTicketRule", null, null);
						e.set("type", "rule");
						e.set("id", tr.getId()+"");
						e.set("fault_type", tr.getFault_type());
						e.set("keyword", tr.getKeyword());
						e.set("nokeyword", tr.getNokeyword());
						e.set("l1_subtype", tr.getL1_subtype());
						e.set("sku_list", tr.getSku_list());
						e.set("vendor_list", tr.getVendor_list());
						e.set("enabled", tr.getEnabled()+"");						
						results.add(e);	
						
	        		}catch(Exception ignore){}
				}
	        	
	        	List<L1AutoTicketAssignee> aList = L1AutoTicketAssigneeAccess.getAllL1AutoTicketAssignees();
	        	for (L1AutoTicketAssignee a : aList){
	        		try{
						Entity e = new Entity("L1AutoTicketAssignee", null, null);
						e.set("user_id", a.getUser_id());
						e.set("weight", a.getWeight()+"");
						e.set("region", a.getRegion()+"");
						e.set("function", a.getFunction()+"");
						e.set("ava_date", a.getAva_date());
						e.set("unava_date", a.getUnava_date());
						e.set("enabled", a.getEnabled()+"");
						results.add(e);	
						
	        		}catch(Exception ignore){}
				}
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);			
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Create new rule failure: " + e.getMessage());
	            msg = e.getMessage();
	        }
	        if(result) {
        		r.getStatus().setStatusCode(PaasStatus.OK);
        	}else {
        		r.getStatus().setMessage("Create new rule failure. " + (msg==null?"":msg));
        		r.getStatus().setStatusCode(PaasStatus.ERROR);
        	}
	        return r.finish(output, callback, "/dashboard/autoticketrules.jsp");
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Add L1 auto ticketing assignee
	     *
	     * @param userId Form parameter: user_id
	     * @param weight Form parameter: weight
	     * @param region Form parameter: region
	     * @param function Form parameter: function
	     * @param append Form parameter: append
	     * @param avaDate Form parameter: date_ava
	     * @param unavaDate Form parameter: date_unava
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param request The HTTP servlet request
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	   	@POST
	    @Path("l1autoticketassignee/add")
	    @Produces("application/json")
	    public Response addl1autoticketassignee(
	    		@FormParam("user_id") String userId,
	    		@FormParam("weight") String weight,
	    		@FormParam("region") String region,
	    		@FormParam("function") String function,
	    		@FormParam("append") boolean append,
	    		@FormParam("date_ava") String avaDate,
	    		@FormParam("date_unava") String unavaDate,
	            @QueryParam("output") String output,
	            @QueryParam("callback") String callback,
	            @Context HttpServletRequest request,
	            @Context HttpHeaders headers,
	            @Context UriInfo uriInfo)
	    {
		   EntityResponse r = new EntityResponse("l1autoticketassignee",
	                null, uriInfo, headers, request);
	        List<Entity> results = new ArrayList<Entity>();
		    boolean result = false;
		    String msg = null;
		    float w = 1;
		    if(StringUtils.isNotBlank(weight)) {
		    	w = Float.parseFloat(weight);
		    }

		    if(w<0) {
		    	w = 0;
		    }

		    if(w>1) {
		    	w = 1;
		    }
	        try {

	        	if(StringUtils.isNotBlank(userId)) {
	        		L1AutoTicketAssignee l1AutoTicketAssignee = new L1AutoTicketAssignee(userId, w, region, function, avaDate, unavaDate, 1);
	        		result = L1AutoTicketAssigneeAccess.overwriteL1AutoTicketAssignee(l1AutoTicketAssignee, false);
	        	}

	        	List<L1AutoTicketAssignee> aList = L1AutoTicketAssigneeAccess.getAllL1AutoTicketAssignees();
	        	for (L1AutoTicketAssignee a : aList){
	        		try{
						Entity e = new Entity("L1AutoTicketAssignee", null, null);
						e.set("user_id", a.getUser_id());
						e.set("weight", a.getWeight()+"");
						e.set("region", a.getRegion()+"");
						e.set("function", a.getFunction()+"");
						e.set("enabled", a.getEnabled()+"");
						results.add(e);

	        		}catch(Exception ignore){}
				}
	        	EntityResult entityResult = new EntityResult(results);
				r.setResult(entityResult);
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "Create new assignee failure: " + e.getMessage());
	            msg = e.getMessage();
	        }
	        if(result) {
	       		r.getStatus().setStatusCode(PaasStatus.OK);
	       	}else {
	       		r.getStatus().setMessage("Create new rule failure. " + (msg==null?"":msg));
	       		r.getStatus().setStatusCode(PaasStatus.ERROR);
	       	}
	        return r.finish(output, callback, "/dashboard/dctscalendar.jsp");
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Flip status for L1 auto ticketing rule
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/flipstatus")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesflipstatus(
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("l1autoticketrulesflipstatus",
	                 null, uriInfo, headers, request);
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {

	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            int id = inputs.get("id").asInt();
	            int enabled = inputs.get("status").asInt();

	            boolean result = L1AutoTicketRuleAccess.updateEnableStatusById(id, enabled);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }

	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesflipstatus failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }

	   @GET
	   @Path("lomalerts/overview")
	   @Produces(MediaType.APPLICATION_JSON)
	   public Response getLomAlertsData(
	           @QueryParam("region") String region,
	           @QueryParam("seedetail") String seeDetail,
	           @QueryParam("computetype") String computeType,
	           @QueryParam("baselinedate") String baselineDate,
	           @QueryParam("targetdate") String targetDate,
	           @QueryParam("threshold") String threshold,
	           @QueryParam("baselinedate2") String baselineDate2,
	           @QueryParam("targetdate2") String targetDate2,
	           @QueryParam("threshold2") String threshold2,
	           @Context HttpHeaders headers,
	           @Context HttpServletRequest request,
	           @Context UriInfo uriInfo) {

	       try {
	           LomAlertsContext context = loadLomAlertsContext(false, true);
	           List<String> dateList = context.dateList;

	           String selectedRegion = StringUtils.defaultIfBlank(region, "all");
	           String selectedSeeDetail = StringUtils.defaultIfBlank(seeDetail, "exclude");
	           String selectedComputeType = StringUtils.defaultIfBlank(computeType, "all");
	           String selectedBaselineDate = resolveDateSelection(baselineDate, dateList, dateList.isEmpty() ? null : dateList.get(Math.max(dateList.size() - 2, 0)));
	           String selectedTargetDate = resolveDateSelection(targetDate, dateList, dateList.isEmpty() ? null : dateList.get(Math.max(dateList.size() - 1, 0)));
	           String selectedThreshold = resolveThresholdSelection(threshold);
	           String selectedBaselineDate2 = resolveDateSelection(baselineDate2, dateList, dateList.isEmpty() ? null : dateList.get(Math.max(dateList.size() - 2, 0)));
	           String selectedTargetDate2 = resolveDateSelection(targetDate2, dateList, dateList.isEmpty() ? null : dateList.get(Math.max(dateList.size() - 1, 0)));
	           String selectedThreshold2 = resolveThresholdSelection(threshold2);
	           int thresholdNumber = Integer.parseInt(selectedThreshold);

	           LOMAutoAlertSetting autoAlertSetting = loadLomAutoAlertSetting();
	           Map<String, RegionStatus> baselineRegionMap = buildRegionStatusMap(context.lomStatusDateMap.get(selectedBaselineDate));
	           Map<String, RegionStatus> targetRegionMap = buildRegionStatusMap(context.lomStatusDateMap.get(selectedTargetDate));
	           populateDrops(baselineRegionMap, targetRegionMap);

	           Map<String, Object> result = new LinkedHashMap<String, Object>();
	           Map<String, Object> selections = new LinkedHashMap<String, Object>();
	           selections.put("region", selectedRegion);
	           selections.put("seedetail", selectedSeeDetail);
	           selections.put("computetype", selectedComputeType);
	           selections.put("baselinedate", selectedBaselineDate);
	           selections.put("targetdate", selectedTargetDate);
	           selections.put("threshold", selectedThreshold);
	           selections.put("baselinedate2", selectedBaselineDate2);
	           selections.put("targetdate2", selectedTargetDate2);
	           selections.put("threshold2", selectedThreshold2);
	           selections.put("mailAlertEnabled", autoAlertSetting.getEnabled() == 1);
	           selections.put("mailAlertBaselineDays", String.valueOf(autoAlertSetting.getInterval_days()));
	           selections.put("mailAlertThreshold", String.valueOf(autoAlertSetting.getThreshold()));
	           result.put("selections", selections);

	           result.put("dataCenterTrendOptions", buildOptions(context.regionList, selectedRegion, "all", "All"));
	           result.put("seeDetailOptions", buildStaticOptions(new String[][] {
	                   {"exclude", "Exclude"},
	                   {"include", "Include"}
	           }, selectedSeeDetail));
	           result.put("computeTypeOptions", buildStaticOptions(new String[][] {
	                   {"all", "All"},
	                   {"warmcache", "WarmCache"},
	                   {"production", "Production"}
	           }, selectedComputeType));
	           result.put("alertsDcsBaselineOptions", buildOptions(dateList, selectedBaselineDate, null, null));
	           result.put("alertsDcsTargetOptions", buildOptions(dateList, selectedTargetDate, null, null));
	           result.put("alertsDcsThresholdOptions", buildThresholdOptions(selectedThreshold));
	           result.put("mailAlertBaselineOptions", buildStaticOptions(new String[][] {
	                   {"1", "1 day ago"},
	                   {"3", "3 days ago"},
	                   {"7", "7 days ago"}
	           }, String.valueOf(autoAlertSetting.getInterval_days())));
	           result.put("mailAlertThresholdOptions", buildThresholdOptions(String.valueOf(autoAlertSetting.getThreshold())));
	           result.put("alertsSwitchesBaselineOptions", buildOptions(dateList, selectedBaselineDate2, null, null));
	           result.put("alertsSwitchesTargetOptions", buildOptions(dateList, selectedTargetDate2, null, null));
	           result.put("alertsSwitchesThresholdOptions", buildThresholdOptions(selectedThreshold2));

	           result.put("chartData", buildChartData(context.lomStatusList, selectedRegion, selectedSeeDetail, selectedComputeType));
	           result.put("alertsDcsData", buildAlertsDcData(baselineRegionMap, targetRegionMap, thresholdNumber));

	           Map<String, Object> response = new LinkedHashMap<String, Object>();
	           response.put("status", buildStatus(PaasStatus.OK, null));
	           response.put("result", result);
	           return Response.ok(response).build();
	       } catch (Exception e) {
	           Map<String, Object> response = new LinkedHashMap<String, Object>();
	           response.put("status", buildStatus(PaasStatus.ERROR, e.getMessage()));
	           response.put("result", new LinkedHashMap<String, Object>());
	           return Response.serverError().entity(response).build();
	       }
	   }

	   @GET
	   @Path("lomalerts/switches")
	   @Produces(MediaType.APPLICATION_JSON)
	   public Response getLomAlertsSwitchesData(
	           @QueryParam("baselinedate2") String baselineDate2,
	           @QueryParam("targetdate2") String targetDate2,
	           @QueryParam("threshold2") String threshold2,
	           @Context HttpHeaders headers,
	           @Context HttpServletRequest request,
	           @Context UriInfo uriInfo) {

	       try {
	           LomAlertsContext context = loadLomAlertsContext(true, false);
	           List<String> dateList = context.dateList;
	           String selectedBaselineDate2 = resolveDateSelection(baselineDate2, dateList,
	                   dateList.isEmpty() ? null : dateList.get(Math.max(dateList.size() - 2, 0)));
	           String selectedTargetDate2 = resolveDateSelection(targetDate2, dateList,
	                   dateList.isEmpty() ? null : dateList.get(Math.max(dateList.size() - 1, 0)));
	           String selectedThreshold2 = resolveThresholdSelection(threshold2);
	           int thresholdNumber2 = Integer.parseInt(selectedThreshold2);

	       Map<String, Object> result = buildAlertsSwitchesResult(context, selectedBaselineDate2, selectedTargetDate2,
	                   selectedThreshold2, thresholdNumber2);

	           Map<String, Object> response = new LinkedHashMap<String, Object>();
	           response.put("status", buildStatus(PaasStatus.OK, null));
	           response.put("result", result);
	           return Response.ok(response).build();
	       } catch (Exception e) {
	           Map<String, Object> response = new LinkedHashMap<String, Object>();
	           response.put("status", buildStatus(PaasStatus.ERROR, e.getMessage()));
	           response.put("result", new LinkedHashMap<String, Object>());
	           return Response.serverError().entity(response).build();
	       }
	   }

	   private LomAlertsContext loadLomAlertsContext(boolean includeSwitches, boolean includeRegionList) throws Exception {
	       String cacheKey = includeSwitches ? LOM_ALERTS_HISTORY_SWITCHES_CACHE_KEY
	               : LOM_ALERTS_HISTORY_OVERVIEW_CACHE_KEY;
	       List<LOMStatus> lomStatusList = (List<LOMStatus>) CacheManager.getInstance().get(cacheKey);
	       if (lomStatusList == null || lomStatusList.isEmpty()) {
	           List<LOMStatus> rawLomStatusList = loadRawLomStatusList();
	           if (rawLomStatusList == null) {
	               lomStatusList = new ArrayList<LOMStatus>();
	           } else {
	               lomStatusList = cloneLomStatusList(rawLomStatusList);
	           }
	           if (!lomStatusList.isEmpty()) {
	               enrichLomStatusList(lomStatusList, includeSwitches);
	               CacheManager.getInstance().set(cacheKey, lomStatusList, 3 * 3600);
	           }
	       }

	       Map<String, ArrayList<LOMStatus>> lomStatusDateMap = new HashMap<String, ArrayList<LOMStatus>>();
	       for (LOMStatus lomStatus : lomStatusList) {
	           String date = lomStatus.getDate();
	           if (StringUtils.isBlank(date)) {
	               continue;
	           }
	           ArrayList<LOMStatus> lomByDateList = lomStatusDateMap.get(date);
	           if (lomByDateList == null) {
	               lomByDateList = new ArrayList<LOMStatus>();
	               lomStatusDateMap.put(date, lomByDateList);
	           }
	           lomByDateList.add(lomStatus);
	           lomStatus.setLatest(false);
	       }

	       List<String> dateList = new ArrayList<String>(lomStatusDateMap.keySet());
	       Collections.sort(dateList);
	       if (!dateList.isEmpty()) {
	           String latestDate = dateList.get(dateList.size() - 1);
	           for (LOMStatus lomStatus : lomStatusList) {
	               lomStatus.setLatest(StringUtils.equalsIgnoreCase(latestDate, lomStatus.getDate()));
	           }
	       }

	       List<String> regionList = Collections.<String>emptyList();
	       if (includeRegionList) {
	           regionList = loadDataCenterTrendOptions(lomStatusList);
	       }
	       return new LomAlertsContext(lomStatusList, lomStatusDateMap, dateList, regionList);
	   }

	   private List<LOMStatus> loadRawLomStatusList() throws Exception {
	       List<LOMStatus> cached = (List<LOMStatus>) CacheManager.getInstance().get(LOM_ALERTS_HISTORY_RAW_CACHE_KEY);
	       if (cached != null && !cached.isEmpty()) {
	           return cached;
	       }

	       List<LOMStatus> lomStatusList = IPMIStatusAccess.getLomStatus();
	       if (lomStatusList == null) {
	           lomStatusList = new ArrayList<LOMStatus>();
	       }
	       if (!lomStatusList.isEmpty()) {
	           CacheManager.getInstance().set(LOM_ALERTS_HISTORY_RAW_CACHE_KEY, lomStatusList, 3 * 3600);
	       }
	       return lomStatusList;
	   }

	   private List<LOMStatus> cloneLomStatusList(List<LOMStatus> lomStatusList) {
	       List<LOMStatus> clones = new ArrayList<LOMStatus>(lomStatusList.size());
	       for (LOMStatus lomStatus : lomStatusList) {
	           clones.add(cloneLomStatus(lomStatus));
	       }
	       return clones;
	   }

	   private LOMStatus cloneLomStatus(LOMStatus source) {
	       LOMStatus target = new LOMStatus();
	       target.setLomip(source.getLomip());
	       target.setAssetid(source.getAssetid());
	       target.setDate(source.getDate());
	       target.setStatus(source.getStatus());
	       target.setError_type(source.getError_type());
	       target.setRegion(source.getRegion());
	       target.setSwitchLabel(source.getSwitchLabel());
	       target.setRackid(source.getRackid());
	       target.setLatest(source.isLatest());
	       target.setHealthstatus(source.getHealthstatus());
	       target.setComputetype(source.getComputetype());
	       target.setType(source.getType());
	       target.setAz(source.getAz());
	       target.setIs_warmcache(source.getIs_warmcache());
	       target.setIs_seedetail(source.getIs_seedetail());
	       return target;
	   }

	   private void enrichLomStatusList(List<LOMStatus> lomStatusList, boolean includeSwitches) throws Exception {
	       LomAlertsAssetContext assetContext = loadLomAlertsAssetContext();
	       final Map<String, String> assetRegionMap = assetContext.assetRegionMap;
	       final Map<String, String> assetRackMap = assetContext.assetRackMap;
	       final Map<String, String> assetStatusMap = assetContext.assetStatusMap;
	       final Map<String, String> assetTypeMap = assetContext.assetTypeMap;

	       final Map<String, String> rackSwitchMap = new HashMap<String, String>();
	       if (includeSwitches) {
	           rackSwitchMap.putAll(loadRackSwitchMap());
	       }

	       for (LOMStatus lomStatus : lomStatusList) {
	           String assetid = lomStatus.getAssetid();
	           String lomip = lomStatus.getLomip();
	           lomStatus.setRegion(assetRegionMap.get(assetid));
	           lomStatus.setRackid(assetRackMap.get(assetid));
	           lomStatus.setHealthstatus(assetStatusMap.get(assetid));
	           lomStatus.setComputetype(assetTypeMap.get(assetid));
	           if (includeSwitches) {
	               String switchKey2 = null;
	               String switchKey3 = null;
	               if (StringUtils.isNotBlank(assetid) && StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(assetRackMap.get(assetid))) {
	                   try {
	                       switchKey2 = assetRackMap.get(assetid) + "_" + lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".") + 1));
	                       switchKey3 = assetRackMap.get(assetid) + "_" + lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".", lomip.indexOf(".") + 1) + 1));
	                   } catch (Exception ignore) {}
	               }
	               String switchLabel = null;
	               if (StringUtils.isNotBlank(switchKey3)) {
	                   switchLabel = rackSwitchMap.get(switchKey3);
	               }
	               if (StringUtils.isBlank(switchLabel) && StringUtils.isNotBlank(switchKey2)) {
	                   switchLabel = rackSwitchMap.get(switchKey2);
	               }
	               lomStatus.setSwitchLabel(switchLabel);
	           }
	       }
	   }

	   private LomAlertsAssetContext loadLomAlertsAssetContext() throws Exception {
	       LomAlertsAssetContext cached = (LomAlertsAssetContext) CacheManager.getInstance().get(LOM_ALERTS_ASSET_CACHE_KEY);
	       if (cached != null) {
	           return cached;
	       }

	       EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
	               "asset*", 999999, true);

	       final HashMap<String, String> assetRegionMap = new HashMap<String, String>();
	       final HashMap<String, String> assetRackMap = new HashMap<String, String>();
	       final HashMap<String, String> assetStatusMap = new HashMap<String, String>();
	       final HashMap<String, String> assetTypeMap = new HashMap<String, String>();
	       if (result != null && result.getTotalNum() > 0) {
	           for (Entity en : result.getResult()) {
	               if (StringUtils.isBlank(en.get("assetid"))) {
	                   continue;
	               }
	               try {
	                   assetRackMap.put(en.get("assetid"), en.get("rackid"));
	                   assetRegionMap.put(en.get("assetid"), StateServerUtil.getDataCenter(en.get("rackid")));
	                   assetTypeMap.put(en.get("assetid"), en.get("computetype"));
	                   assetStatusMap.put(en.get("assetid"), en.get("healthstatus"));
	               } catch (Exception ignore) {}
	           }
	       }

	       LomAlertsAssetContext assetContext = new LomAlertsAssetContext(assetRegionMap, assetRackMap, assetStatusMap, assetTypeMap);
	       CacheManager.getInstance().set(LOM_ALERTS_ASSET_CACHE_KEY, assetContext, 3 * 3600);
	       return assetContext;
	   }

	   private Map<String, String> loadRackSwitchMap() throws Exception {
	       Map<String, String> cached = (Map<String, String>) CacheManager.getInstance().get(LOM_ALERTS_SWITCH_CACHE_KEY);
	       if (cached != null && !cached.isEmpty()) {
	           return cached;
	       }

	       final Map<String, String> rackSwitchMap = Collections.synchronizedMap(new HashMap<String, String>());
	       EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
	               "switch*", 999999, true);
	       final Map<String, String> switchRackMap = new HashMap<String, String>();
	       if (result != null && result.getTotalNum() > 0) {
	           for (Entity en : result.getResult()) {
	               if (StringUtils.isBlank(en.get("rackid")) || StringUtils.isBlank(en.get("ip"))) {
	                   continue;
	               }
	               try {
	                   String prefix2 = en.get("ip").substring(0, en.get("ip").indexOf(".", en.get("ip").indexOf(".") + 1));
	                   rackSwitchMap.put(en.get("rackid") + "_" + prefix2, en.getName());
	                   if (StringUtils.isNotBlank(en.getName())) {
	                       switchRackMap.put(en.getName(), en.get("rackid"));
	                   }
	               } catch (Exception ignore) {}
	           }
	       }

	       List<Entity> switchSubnets = StateServer.getInstance().getSubnetsFromAllSwitches(StateServer.SOURCE.DEFAULT);

	       if (switchSubnets != null) {
	           for (Entity switchSubnet : switchSubnets) {
	               String switchLabel = switchSubnet.get("switchLabel");
	               String rackid = switchRackMap.get(switchLabel);
	               for (String subnet : extractSubnetResourceIds(switchSubnet)) {
	                   if (StringUtils.isBlank(rackid) || !StringUtils.endsWithIgnoreCase(subnet, "/24")) {
	                       continue;
	                   }
	                   try {
	                       String prefix3 = subnet.substring(0,
	                               subnet.indexOf(".", subnet.indexOf(".", subnet.indexOf(".") + 1) + 1));
	                       rackSwitchMap.put(rackid + "_" + prefix3, switchLabel);
	                   } catch (Exception ignore) {}
	               }
	           }
	       }
	       if (!rackSwitchMap.isEmpty()) {
	           CacheManager.getInstance().set(LOM_ALERTS_SWITCH_CACHE_KEY, new HashMap<String, String>(rackSwitchMap), 3 * 3600);
	       }
	       return rackSwitchMap;
	   }

	   private List<String> extractSubnetResourceIds(Entity entity) {
	       HashSet<String> resourceIds = new HashSet<String>();
	       if (entity == null) {
	           return new ArrayList<String>(resourceIds);
	       }
	       for (String key : entity.getKeys()) {
	           collectSubnetResourceIds(entity.get(key), resourceIds);
	       }
	       return new ArrayList<String>(resourceIds);
	   }

	   private void collectSubnetResourceIds(Object value, Set<String> resourceIds) {
	       if (value == null) {
	           return;
	       }
	       if (value instanceof JSONArray) {
	           for (Object item : (JSONArray) value) {
	               collectSubnetResourceIds(item, resourceIds);
	           }
	           return;
	       }
	       if (value instanceof JSONObject) {
	           JSONObject json = (JSONObject) value;
	           for (Object key : json.keySet()) {
	               collectSubnetResourceIds(json.get(key), resourceIds);
	           }
	           return;
	       }

	       String text = value.toString();
	       if (StringUtils.isBlank(text)) {
	           return;
	       }

	       Matcher matcher = SUBNET_RESOURCE_ID_PATTERN.matcher(text);
	       while (matcher.find()) {
	           resourceIds.add(matcher.group());
	       }

	       String trimmed = text.trim();
	       if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
	           try {
	               JSONArray array = JSONArray.fromObject(trimmed);
	               for (Object item : array) {
	                   collectSubnetResourceIds(item, resourceIds);
	               }
	           } catch (Exception ignore) {}
	       } else if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
	           try {
	               JSONObject json = JSONObject.fromObject(trimmed);
	               for (Object key : json.keySet()) {
	                   collectSubnetResourceIds(json.get(key), resourceIds);
	               }
	           } catch (Exception ignore) {}
	       }
	   }

	   private Map<String, Object> buildAlertsSwitchesResult(LomAlertsContext context, String selectedBaselineDate2,
	           String selectedTargetDate2, String selectedThreshold2, int thresholdNumber2) {
	       Map<String, RegionStatus> baselineSwitchMap = buildSwitchStatusMap(context.lomStatusDateMap.get(selectedBaselineDate2));
	       Map<String, RegionStatus> targetSwitchMap = buildSwitchStatusMap(context.lomStatusDateMap.get(selectedTargetDate2));
	       populateDrops(baselineSwitchMap, targetSwitchMap);

	       Map<String, Object> result = new LinkedHashMap<String, Object>();
	       Map<String, Object> selections = new LinkedHashMap<String, Object>();
	       selections.put("baselinedate2", selectedBaselineDate2);
	       selections.put("targetdate2", selectedTargetDate2);
	       selections.put("threshold2", selectedThreshold2);
	       result.put("selections", selections);
	       result.put("alertsSwitchesBaselineOptions", buildOptions(context.dateList, selectedBaselineDate2, null, null));
	       result.put("alertsSwitchesTargetOptions", buildOptions(context.dateList, selectedTargetDate2, null, null));
	       result.put("alertsSwitchesThresholdOptions", buildThresholdOptions(selectedThreshold2));
	       result.put("alertsSwitchesData", buildAlertsSwitchesData(baselineSwitchMap, targetSwitchMap, thresholdNumber2));
	       return result;
	   }

	   private List<String> loadDataCenterTrendOptions(List<LOMStatus> lomStatusList) {
	       TreeSet<String> regionSet = new TreeSet<String>();
	       SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);
	       if (sindex != null && sindex.getList() != null) {
	           for (Entity entity : sindex.getList()) {
	               if (!IndexManager.RACK.equals(entity.getType())) {
	                   continue;
	               }
	               String region = StateServerUtil.getDataCenter(entity.get(StateConstants.RACKID));
	               if (StringUtils.isNotBlank(region)) {
	                   regionSet.add(region);
	               }
	           }
	       }
	       if (regionSet.isEmpty() && lomStatusList != null) {
	           for (LOMStatus lomStatus : lomStatusList) {
	               if (StringUtils.isNotBlank(lomStatus.getRegion())) {
	                   regionSet.add(lomStatus.getRegion());
	               }
	           }
	       }
	       return new ArrayList<String>(regionSet);
	   }

	   private String resolveDateSelection(String requestedDate, List<String> dateList, String defaultDate) {
	       if (StringUtils.isBlank(requestedDate)) {
	           return defaultDate;
	       }
	       if (dateList == null || dateList.isEmpty()) {
	           return requestedDate;
	       }
	       return dateList.contains(requestedDate) ? requestedDate : defaultDate;
	   }

	   private String resolveThresholdSelection(String threshold) {
	       List<String> supportedThresholds = Arrays.asList("10", "20", "30", "40", "50", "60", "70", "80", "90");
	       return supportedThresholds.contains(threshold) ? threshold : "30";
	   }

	   private LOMAutoAlertSetting loadLomAutoAlertSetting() {
	       LOMAutoAlertSetting setting = null;
	       List<LOMAutoAlertSetting> settingList = IPMIStatusAccess.getLomAutoAlertSettings();
	       if (settingList != null && !settingList.isEmpty()) {
	           setting = settingList.get(0);
	       }
	       if (setting == null) {
	           setting = new LOMAutoAlertSetting();
	           setting.setEnabled(0);
	           setting.setInterval_days(1);
	           setting.setThreshold(30);
	       }
	       return setting;
	   }

	   private Map<String, RegionStatus> buildRegionStatusMap(List<LOMStatus> lomStatusList) {
	       Map<String, RegionStatus> regionStatusMap = new HashMap<String, RegionStatus>();
	       if (lomStatusList == null) {
	           return regionStatusMap;
	       }
	       for (LOMStatus lomStatus : lomStatusList) {
	           addRegionStatus(regionStatusMap, lomStatus.getRegion(), null, lomStatus);
	           addRegionStatus(regionStatusMap, "all", null, lomStatus);
	       }
	       return regionStatusMap;
	   }

	   private Map<String, RegionStatus> buildSwitchStatusMap(List<LOMStatus> lomStatusList) {
	       Map<String, RegionStatus> switchStatusMap = new HashMap<String, RegionStatus>();
	       if (lomStatusList == null) {
	           return switchStatusMap;
	       }
	       for (LOMStatus lomStatus : lomStatusList) {
	           addRegionStatus(switchStatusMap, lomStatus.getSwitchLabel(), lomStatus.getRackid(), lomStatus);
	       }
	       return switchStatusMap;
	   }

	   private void addRegionStatus(Map<String, RegionStatus> statusMap, String key, String location, LOMStatus lomStatus) {
	       if (StringUtils.isBlank(key)) {
	           return;
	       }
	       RegionStatus regionStatus = statusMap.get(key);
	       if (regionStatus == null) {
	           regionStatus = new RegionStatus();
	           regionStatus.setRegionName(key);
	           regionStatus.setLocation(location);
	           statusMap.put(key, regionStatus);
	       } else if (StringUtils.isBlank(regionStatus.getLocation()) && StringUtils.isNotBlank(location)) {
	           regionStatus.setLocation(location);
	       }
	       regionStatus.setTotoal(regionStatus.getTotoal() + 1);
	       if (isUnpingable(lomStatus)) {
	           regionStatus.setUnpingableTotal(regionStatus.getUnpingableTotal() + 1);
	       } else {
	           regionStatus.setPingableTotal(regionStatus.getPingableTotal() + 1);
	       }
	   }

	   private void populateDrops(Map<String, RegionStatus> baselineMap, Map<String, RegionStatus> targetMap) {
	       if (targetMap == null || targetMap.isEmpty()) {
	           return;
	       }
	       for (Map.Entry<String, RegionStatus> entry : targetMap.entrySet()) {
	           RegionStatus baseline = baselineMap == null ? null : baselineMap.get(entry.getKey());
	           RegionStatus target = entry.getValue();
	           Double baselineRatio = calculateRatio(baseline == null ? 0 : baseline.getPingableTotal(), baseline == null ? 0 : baseline.getTotoal());
	           Double targetRatio = calculateRatio(target.getPingableTotal(), target.getTotoal());
	           if (baselineRatio == null || targetRatio == null || baselineRatio.doubleValue() == 0d) {
	               target.setDrop(Float.NaN);
	               continue;
	           }
	           double drop = ((baselineRatio.doubleValue() - targetRatio.doubleValue()) / baselineRatio.doubleValue()) * 100d;
	           target.setDrop(Double.isFinite(drop) ? (float) drop : Float.NaN);
	       }
	   }

	   private List<Map<String, Object>> buildChartData(List<LOMStatus> lomStatusList, String region, String seeDetail, String computeType) {
	       Map<String, long[]> dayCounts = new TreeMap<String, long[]>();
	       if (lomStatusList != null) {
	           for (LOMStatus lomStatus : lomStatusList) {
	               if (!matchesChartFilters(lomStatus, region, seeDetail, computeType)) {
	                   continue;
	               }
	               String day = lomStatus.getDate();
	               if (StringUtils.isBlank(day)) {
	                   continue;
	               }
	               int dayEnd = day.indexOf(' ');
	               if (dayEnd > 0) {
	                   day = day.substring(0, dayEnd);
	               }
	               long[] counts = dayCounts.get(day);
	               if (counts == null) {
	                   counts = new long[2];
	                   dayCounts.put(day, counts);
	               }
	               if (isUnpingable(lomStatus)) {
	                   counts[0]++;
	               } else {
	                   counts[1]++;
	               }
	           }
	       }

	       List<Map<String, Object>> chartData = new ArrayList<Map<String, Object>>();
	       for (Map.Entry<String, long[]> entry : dayCounts.entrySet()) {
	           long total = entry.getValue()[0] + entry.getValue()[1];
	           Map<String, Object> item = new LinkedHashMap<String, Object>();
	           item.put("date", entry.getKey());
	           item.put("lomUnpingable", entry.getValue()[0]);
	           item.put("lomPingable", entry.getValue()[1]);
	           item.put("total", total);
	           item.put("lomUnpingablePercent", calculatePercent(entry.getValue()[0], total));
	           item.put("lomPingablePercent", calculatePercent(entry.getValue()[1], total));
	           chartData.add(item);
	       }
	       return chartData;
	   }

	   private boolean matchesChartFilters(LOMStatus lomStatus, String region, String seeDetail, String computeType) {
	       if (lomStatus == null) {
	           return false;
	       }
	       if (!StringUtils.equalsIgnoreCase(region, "all") && !StringUtils.equalsIgnoreCase(region, lomStatus.getRegion())) {
	           return false;
	       }
	       if (StringUtils.equalsIgnoreCase(seeDetail, "exclude")
	               && StringUtils.equalsIgnoreCase("seedetail", lomStatus.getHealthstatus())) {
	           return false;
	       }
	       if (StringUtils.equalsIgnoreCase(computeType, "warmcache")
	               && !StringUtils.equalsIgnoreCase("Warm Cache", lomStatus.getComputetype())) {
	           return false;
	       }
	       if (StringUtils.equalsIgnoreCase(computeType, "production")
	               && StringUtils.equalsIgnoreCase("Warm Cache", lomStatus.getComputetype())) {
	           return false;
	       }
	       return true;
	   }

	   private List<Map<String, Object>> buildAlertsDcData(Map<String, RegionStatus> baselineRegionMap,
	           Map<String, RegionStatus> targetRegionMap, int threshold) {
	       List<String> regions = new ArrayList<String>(targetRegionMap.keySet());
	       Collections.sort(regions);
	       List<Map<String, Object>> alertsDcsData = new ArrayList<Map<String, Object>>();
	       for (String region : regions) {
	           if (StringUtils.equalsIgnoreCase(region, "all")) {
	               continue;
	           }
	           RegionStatus baseline = baselineRegionMap.get(region);
	           RegionStatus target = targetRegionMap.get(region);
	           if (baseline == null || target == null) {
	               continue;
	           }
	           alertsDcsData.add(buildAlertDataRow("dc", region, null, baseline, target, threshold));
	       }
	       return alertsDcsData;
	   }

	   private List<Map<String, Object>> buildAlertsSwitchesData(Map<String, RegionStatus> baselineSwitchMap,
	           Map<String, RegionStatus> targetSwitchMap, int threshold) {
	       List<String> switches = new ArrayList<String>(targetSwitchMap.keySet());
	       Collections.sort(switches);
	       List<Map<String, Object>> alertsSwitchesData = new ArrayList<Map<String, Object>>();
	       for (String switchLabel : switches) {
	           if (StringUtils.isBlank(switchLabel) || StringUtils.equalsIgnoreCase(switchLabel, "all")) {
	               continue;
	           }
	           RegionStatus baseline = baselineSwitchMap.get(switchLabel);
	           RegionStatus target = targetSwitchMap.get(switchLabel);
	           if (baseline == null || target == null) {
	               continue;
	           }
	           alertsSwitchesData.add(buildAlertDataRow("lomSwitch", switchLabel, target.getLocation(), baseline, target, threshold));
	       }
	       return alertsSwitchesData;
	   }

	   private Map<String, Object> buildAlertDataRow(String keyName, String keyValue, String location,
	           RegionStatus baseline, RegionStatus target, int threshold) {
	       Double baselinePercent = calculatePercent(baseline.getPingableTotal(), baseline.getTotoal());
	       Double targetPercent = calculatePercent(target.getPingableTotal(), target.getTotoal());
	       Double dropPercent = Float.isNaN(target.getDrop()) ? null : Double.valueOf(target.getDrop());

	       Map<String, Object> row = new LinkedHashMap<String, Object>();
	       row.put(keyName, keyValue);
	       if (location != null) {
	           row.put("location", location);
	       }
	       row.put("dropPercent", dropPercent);
	       row.put("dropDisplay", dropPercent == null ? "NaN" : dropPercent);
	       row.put("dropOverThreshold", dropPercent != null && dropPercent.doubleValue() > threshold);
	       row.put("dropColor", dropPercent != null && dropPercent.doubleValue() > threshold ? "red" : "green");
	       row.put("baselinePingable", baseline.getPingableTotal());
	       row.put("baselineTotal", baseline.getTotoal());
	       row.put("baselinePercent", baselinePercent);
	       row.put("baselineColor", resolvePercentColor(baselinePercent));
	       row.put("targetPingable", target.getPingableTotal());
	       row.put("targetTotal", target.getTotoal());
	       row.put("targetPercent", targetPercent);
	       row.put("targetColor", resolvePercentColor(targetPercent));
	       return row;
	   }

	   private List<Map<String, Object>> buildOptions(List<String> values, String selectedValue, String defaultValue, String defaultLabel) {
	       List<Map<String, Object>> options = new ArrayList<Map<String, Object>>();
	       if (defaultValue != null) {
	           options.add(buildOption(defaultValue, defaultLabel, StringUtils.equalsIgnoreCase(selectedValue, defaultValue)));
	       }
	       if (values != null) {
	           for (String value : values) {
	               options.add(buildOption(value, value, StringUtils.equalsIgnoreCase(selectedValue, value)));
	           }
	       }
	       return options;
	   }

	   private List<Map<String, Object>> buildStaticOptions(String[][] optionsConfig, String selectedValue) {
	       List<Map<String, Object>> options = new ArrayList<Map<String, Object>>();
	       for (String[] option : optionsConfig) {
	           options.add(buildOption(option[0], option[1], StringUtils.equalsIgnoreCase(selectedValue, option[0])));
	       }
	       return options;
	   }

	   private List<Map<String, Object>> buildThresholdOptions(String selectedValue) {
	       return buildStaticOptions(new String[][] {
	               {"10", "10%"},
	               {"20", "20%"},
	               {"30", "30%"},
	               {"40", "40%"},
	               {"50", "50%"},
	               {"60", "60%"},
	               {"70", "70%"},
	               {"80", "80%"},
	               {"90", "90%"}
	       }, selectedValue);
	   }

	   private Map<String, Object> buildOption(String value, String label, boolean selected) {
	       Map<String, Object> option = new LinkedHashMap<String, Object>();
	       option.put("value", value);
	       option.put("label", label);
	       option.put("selected", selected);
	       return option;
	   }

	   private Map<String, Object> buildStatus(int statusCode, String message) {
	       Map<String, Object> status = new LinkedHashMap<String, Object>();
	       status.put("statusCode", statusCode);
	       status.put("status", statusCode == PaasStatus.OK ? "OK" : "ERROR");
	       if (StringUtils.isNotBlank(message)) {
	           status.put("message", message);
	       }
	       return status;
	   }

	   private boolean isUnpingable(LOMStatus lomStatus) {
	       return lomStatus != null && lomStatus.getStatus() > 0 && lomStatus.getError_type() < 3;
	   }

	   private Double calculateRatio(long numerator, long denominator) {
	       if (denominator <= 0) {
	           return null;
	       }
	       return Double.valueOf((double) numerator / (double) denominator);
	   }

	   private Double calculatePercent(long numerator, long denominator) {
	       Double ratio = calculateRatio(numerator, denominator);
	       return ratio == null ? null : Double.valueOf(ratio.doubleValue() * 100d);
	   }

	   private String resolvePercentColor(Double percent) {
	       if (percent == null) {
	           return "red";
	       }
	       if (percent.doubleValue() > 90d) {
	           return "green";
	       }
	       if (percent.doubleValue() > 50d) {
	           return "yellow";
	       }
	       return "red";
	   }

	   
	   @lombok.Generated
	    /**
	     * Flip status for lom auto alert
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("lomautoalert/flipstatus")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response lomautoalertflipstatus(        
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("lomautoalertflipstatus", 
	                 null, uriInfo, headers, request); 
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {
	        	
	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            int enabled = inputs.get("status").asInt();
	            
	            boolean result = IPMIStatusAccess.updateAutoAlertEnableStatus(enabled);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }						
	            
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "lomautoalertflipstatus failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Save LOM auto alert status
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("lomautoalert/saveinterval")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response lomautoalertsaveinterval(
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("lomautoalertsaveinterval",
	                 null, uriInfo, headers, request);
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {

	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            int value = inputs.get("value").asInt();

	            boolean result = IPMIStatusAccess.updateAutoAlertInterval(value);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }

	        } catch (Exception e) {
	            LOG.ERROR(this, e, "lomautoalertsaveinterval failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   @lombok.Generated
	    /**
	     * Save threshold for LOM auto alerting
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("lomautoalert/savethreshold")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response lomautoalertsavethreshold(
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("lomautoalertsavethreshold",
	                 null, uriInfo, headers, request);
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {

	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            int value = inputs.get("value").asInt();

	            boolean result = IPMIStatusAccess.updateAutoAlertThreshold(value);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }

	        } catch (Exception e) {
	            LOG.ERROR(this, e, "lomautoalertsavethreshold failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Delete L1 auto ticketing rule
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/delete")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesdelete(
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("l1autoticketrulesdelete",
	                 null, uriInfo, headers, request);
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {

	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            int id = inputs.get("id").asInt();

	            boolean result = L1AutoTicketRuleAccess.deleteById(id);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }

	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesdelete failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   @lombok.Generated
	    /**
	     * Flip status for L1 auto ticketing assignee
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/flipassigneestatus")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesflipassigneestatus(        
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("l1autoticketrulesflipassigneestatus", 
	                 null, uriInfo, headers, request); 
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {
	        	
	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            String id = inputs.get("id").toString();
	            if(id!=null && id.length()>2 && id.startsWith("\"") && id.endsWith("\"")) {
	            	id = id.substring(1, id.length()-1);
	            }
	            int enabled = inputs.get("status").asInt();
	            
	            boolean result = L1AutoTicketAssigneeAccess.updateEnableStatusById(id, enabled);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }						
	            
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesflipassigneestatus failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   @lombok.Generated
	    /**
	     * Delete L1 auto ticketing assignee
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/deleteassignee")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesdeleteassignee(        
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("l1autoticketrulesdeleteassignee", 
	                 null, uriInfo, headers, request); 
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {
	        	
	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            String id = inputs.get("id").toString();
	            if(id!=null && id.length()>2 && id.startsWith("\"") && id.endsWith("\"")) {
	            	id = id.substring(1, id.length()-1);
	            }
	            
	            boolean result = L1AutoTicketAssigneeAccess.deleteById(id);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }						
	            
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesdeleteassignee failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   @lombok.Generated
	    /**
	     * Save L1 auto ticketing rules activate date
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/saveavadate")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulessaveavadate(
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("l1autoticketrulessaveavadate",
	                 null, uriInfo, headers, request);
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {

	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            String id = (String)inputs.get("id").toString();
	            if(id!=null && id.length()>2 && id.startsWith("\"") && id.endsWith("\"")) {
	            	id = id.substring(1, id.length()-1);
	            }
	            String value = inputs.get("value").toString();
	            if(value!=null && value.length()>2 && value.startsWith("\"") && value.endsWith("\"")) {
	            	value = value.substring(1, value.length()-1);
	            }
	            boolean result = L1AutoTicketAssigneeAccess.updateAvaDateById(id, value);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }

	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulessaveavadate failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   
	   @lombok.Generated
	    /**
	     * Save L1 auto ticketing rules deactivate date
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/saveunavadate")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulessaveunavadate(
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

	    	 EntityResponse r = new EntityResponse("l1autoticketrulessaveunavadate",
	                 null, uriInfo, headers, request);
	    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {

	            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
	            String id = (String)inputs.get("id").toString();
	            if(id!=null && id.length()>2 && id.startsWith("\"") && id.endsWith("\"")) {
	            	id = id.substring(1, id.length()-1);
	            }
	            String value = inputs.get("value").toString();
	            if(value!=null && value.length()>2 && value.startsWith("\"") && value.endsWith("\"")) {
	            	value = value.substring(1, value.length()-1);
	            }

	            boolean result = L1AutoTicketAssigneeAccess.updateUnAvaDateById(id, value);
	            if(result){
	            	r.getStatus().setStatusCode(PaasStatus.OK);
	            }

	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulessaveunavadate failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	  
	   
	   @lombok.Generated
	    /**
	     * Add schedule for L1 auto ticketing rules
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/addschedule")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesaddschedule(        
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {
			String user = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
	    	EntityResponse r = new EntityResponse("l1autoticketrulesaddschedule", 
	            	null, uriInfo, headers, request); 
	    	r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {
	        	JSONObject scheduleJson = JSONObject.fromObject(input.toString());
	        	CalendarSchedule schedule = new CalendarSchedule(scheduleJson);
	        	CalendarDAO.instance().createSchedule(schedule);
	            r.getStatus().setStatusCode(PaasStatus.OK);
				notifyScheduleChange(scheduleJson, user, "add");
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesaddschedule failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   @lombok.Generated
	    /**
	     * Delete schedule for L1 auto ticketing rules
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/deleteschedule")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesdeleteschedule(        
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

			String user = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
	    	EntityResponse r = new EntityResponse("l1autoticketrulesdeleteschedule", 
	                null, uriInfo, headers, request); 
	    	r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {
				JSONObject scheduleJson = JSONObject.fromObject(input.toString());
	        	CalendarSchedule schedule = new CalendarSchedule(scheduleJson.getJSONObject("schedule"));
	        	CalendarDAO.instance().deleteSchedule(schedule);
	            r.getStatus().setStatusCode(PaasStatus.OK);
				notifyScheduleChange(scheduleJson, user, "delete");
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesdeleteschedule failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   @lombok.Generated
	    /**
	     * Update schedule for L1 auto ticketing rules
	     *
	     * @param input Request parameter
	     * @param output Optional output type: json | html (default)
	     * @param callback The JSON callback method to be returned with the response object (optional)
	     * @param headers Raw HTTP headers for the request. Typically include:
	     *                - Content-Type: application/json
	     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	     * @param request The HTTP servlet request
	     * @param uriInfo URI information for the request
	     * @response.representation.200.mediaType application/json
	     * @return the json status object
	     */
	    @POST
	    @Path("l1autoticketrules/updateschedule")
	    @Consumes(MediaType.APPLICATION_JSON)
		@Produces(MediaType.APPLICATION_JSON)
	    public Response l1autoticketrulesupdateschedule(        
	        String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

			String user = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
	    	EntityResponse r = new EntityResponse("l1autoticketrulesupdateschedule", 
	                null, uriInfo, headers, request); 
	    	r.getStatus().setStatusCode(PaasStatus.ERROR);

	        try {
				JSONObject scheduleJson = JSONObject.fromObject(input.toString());
				CalendarSchedule schedule = new CalendarSchedule(scheduleJson.getJSONObject("schedule"));
	        	JSONObject changesJson = scheduleJson.getJSONObject("changes");
	        	if(changesJson.containsKey("start") && changesJson.containsKey("startUTC")) {
	        		changesJson.put("start", changesJson.getJSONObject("startUTC"));
	        		changesJson.remove("startUTC");
	        	}
	        	if(changesJson.containsKey("end") && changesJson.containsKey("endUTC")) {
	        		changesJson.put("end", changesJson.getJSONObject("endUTC"));
	        		changesJson.remove("endUTC");
	        	}
				CalendarDAO.instance().updateSchedule(schedule, changesJson);
	            r.getStatus().setStatusCode(PaasStatus.OK);
				notifyScheduleChange(scheduleJson, user, "edit");
	        } catch (Exception e) {
	            LOG.ERROR(this, e, "l1autoticketrulesupdateschedule failure: " + e.getMessage());
	            return r.finish(callback, e);
	        }
	        return r.finish(callback);
	    }
	   
	   /**
	    * Get site support candidates
	    *
	    * @param output Optional output type: json | html (default)
	    * @param callback The JSON callback method to be returned with the response object (optional)
	    * @param headers Raw HTTP headers for the request. Typically include:
	    *                - Content-Type: application/json
	    *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	    * @param request The HTTP servlet request
	    * @param uriInfo URI information for the request
	    * @response.representation.200.mediaType application/json
	    * @return the json status object
	    */
	   @GET
	   @Path("sitesupportcandidates")
	   @Produces("application/json")
	   public Response queryL1SupportCandidates(	   		
	   		@QueryParam("output") String output,		   		
	   		@QueryParam("callback") String callback,
	   		@Context final HttpHeaders headers,
	   		@Context HttpServletRequest request,
	   		@Context final UriInfo uriInfo) {
		   
		
        EntityResponse r = new EntityResponse("queryL1SupportCandidates", null, uriInfo, headers, request);
        try {
        	if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
        	
        	//List<Entity> results = new ArrayList<Entity>();
        	EntityResult er = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
        			"asset*Maintenance", 200000, true);
        	
        	final List<Entity> results = Collections.synchronizedList(new ArrayList<Entity>());
        	ExecutorService executor = PaasContext.newFixedThreadPool(30, 90000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();
			
			if (er != null && er.getTotalNum() > 0) {
				
			  int i = 0;
              for (Entity s : er.getResult()) {
            	//if(i>20) {break;}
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
	    					
	    					if (!StringUtils.equalsIgnoreCase(ticket.get("pending_on"),"failed healthy")){
	    						continue;
	    					}
	    					
	    					i++;
	    	            	
	    					
	    					futures.add(executor.submit(new Callable<Void>() {
    			                public Void call() throws Exception {
    			                	
    			                	String ticketNumber = ticket.get(StateConstants.SNOW_WFINC_NUMBER);
    			                	if(StringUtils.isBlank(ticketNumber)) {
    			                		ticketNumber = ticket.get(StateConstants.TICKET_ID);
    			                	}
        			                String ticketId = ticket.get(StateConstants.TICKET_ID);
			    					String resolution = ticket.get("resolution");
			                		String pending_status = ticket.get("pending_on");
			                		if ("vendor".equalsIgnoreCase(pending_status)){
			                			if (StringUtils.isNotBlank(manufacturer)){
			                				pending_status = pending_status + "("+manufacturer+")";
			                			}
			                		}
			                		SnowClient sClient = SnowClient.getService();
			                		
			                		
			                		String ticket_status = ticket.get("sysadminservice_status");
			                		String requester_login = ticket.get("requester_login");
			                		String create_timestamp = ticket.get("create_timestamp");
			                		if(create_timestamp!=null && create_timestamp.length()>18){
			                			create_timestamp=create_timestamp.substring(0,19);
			                		}
			                		String message = null;
			                		String reseatId = null;
			                		String reseatMsg = null;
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
				                		if(!StringUtils.containsIgnoreCase(message, "LOM{") && !StringUtils.containsIgnoreCase(message, "PXEBOOT{")) {
				                			return null;
				                		}
				                		try {
					                		String reseatMessage = SnowClient.getService().getLatestCommentById(ticketId, "to reseat asset first as");
					                		p = Pattern.compile(".*Set pending on (.*) to reseat asset.*",Pattern.DOTALL);
					                		m = p.matcher(reseatMessage);
					                		if (m.matches()){
					                			reseatId = m.group(1);
					                			reseatMsg = TraceAndSnowService.getService().getLastThreeMessageForTicket(reseatId);
					                		}
				                		}catch(Exception ignore) {}
				                		
				                		if(StringUtils.isBlank(reseatId)) {
				                			return null;
				                		}
				                		
			                		}catch(Exception ignore){
			                			return null;
			                		};
			                		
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
			    					e.set("ticket_id", ticketNumber);
			    					e.set("ticket_owner", requester_login);
			    					e.set("ticket_status", ticket_status);
			    					e.set("pending_status", pending_status);
			    					e.set("message", message);
			    					e.set("resolution", resolution);
			    					e.set("rack_id", rackid);
			    					e.set("reseat_msg", reseatMsg);
			    					e.set("reseat_id", reseatId);
			    					e.set("create_timestamp", create_timestamp);
			    					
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
            	  LOG.DEBUG(this, "Executor timed out");
              }
			}
			
			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
            
        } catch (Exception e) {
            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/sitesupportcandidates.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/sitesupportcandidates.jsp");
    }
	   
	   
	   
	   /**
	    * Query all audit log for health status change
	    * 
	    * @param fqdn  The fqdn of the hypervisor
	    * @param output   Optional output type: json | html (default)
	    * @param callback   The JSON callback method to be returned with the response object (optional)
	    * @param headers Raw HTTP headers for the request. Typically include:
	    *                - Content-Type: application/json
	    *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	    * @param request
	    * @param uriInfo
	    * @response.representation.200.mediaType application/json
	    * @return the json status object
	    */
	   @GET
	   @Path("latestbreakfixstatus")
	   @Produces("application/json")
	   public Response queryBreakfixTicketStatus(	   		
	   		@QueryParam("output") String output,		   		
	   		@QueryParam("callback") String callback,
	   		@Context final HttpHeaders headers,
	   		@Context HttpServletRequest request,
	   		@Context final UriInfo uriInfo) {
		   
		
        EntityResponse r = new EntityResponse("queryBreakfixTicketStatus", null, uriInfo, headers, request);
        try {
        	if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
        	
        	//List<Entity> results = new ArrayList<Entity>();
        	EntityResult er = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
        			"asset*Maintenance", 200000, true);
        	
        	final List<Entity> results = Collections.synchronizedList(new ArrayList<Entity>());
        	ExecutorService executor = PaasContext.newFixedThreadPool(200, 90000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();
			
			if (er != null && er.getTotalNum() > 0) {
              for (Entity s : er.getResult()) {
            	final String assetId = s.get(StateConstants.ASSETID);
            	final String computeType = s.get(StateConstants.COMPUTETYPE);
            	final String manufacturer = s.get(StateConstants.MANUFACTURER);
            	final String sku = s.get(StateConstants.SKU);

        		final String rackid = s.get(StateConstants.RACKID);
				try {
					futures.add(executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							Entity ticket = LifeCycleManager.getInstance().getLatestOpenBreakfixTicketFromTraceOrSnow(assetId);
							if(ticket==null) {
								return null;
							}
							String ticketId = ticket.get(StateConstants.TICKET_ID);
							String sctaskId = ticket.get("sctask_id");
							String resolution = ticket.get("resolution");
							String pending_status = ticket.get("pending_on");
							if ("vendor".equalsIgnoreCase(pending_status)) {
								if (StringUtils.isNotBlank(manufacturer)) {
									pending_status = pending_status + "(" + manufacturer + ")";
								}
							}
//			                		SnowClient sClient = SnowClient.getService();
//			                		int days = -2;
//			                		String category = null;
//			                		if(pending_status!=null && (pending_status.startsWith("NETWK")||pending_status.startsWith("RESTR")||pending_status.startsWith("SASRV")||pending_status.startsWith("CHNGE")||pending_status.startsWith("SITES"))){ 
//			                			days = TraceAndSnowService.getService().openDays(pending_status);			                			
//			                		}else if(pending_status!=null && (pending_status.startsWith("INFRAOPS-") || pending_status.startsWith("HWSUPP-") || pending_status.startsWith("CCC-")||pending_status.startsWith("TESS-")||pending_status.startsWith("SHWE-")||pending_status.startsWith("ILCM-")||pending_status.startsWith("CLCM-")||pending_status.startsWith("COMP-")||pending_status.startsWith("CLDINFRA-")||pending_status.startsWith("HADP-")||pending_status.startsWith("APDSUPPORT-"))){
//			                			days = JiraClient.getJiraClient().openDays(pending_status);			                			
//			                     	}else if(sClient.isSnowSCTicket(pending_status)){
//			                			days = sClient.openDays(pending_status);
//			                			category = sClient.getCategoryById(pending_status);
//			                     	}
//			                		if(StringUtils.isNotBlank(category)) {
//			                			pending_status +="("+category+")";
//			                		}
//			                		if(days == -1){
//			                			pending_status +="(closed)";
//			                			try{
//			                				//TraceAndSnowService.getService().updateTicket(ticketId, "For VALIDATION", "Pending verify "+pending_status);
//			                			}catch(Exception ignore){}
//			                		}

							String ticket_status = ticket.get("sysadminservice_status");
							String requester_login = ticket.get("requester_login");
							String create_timestamp = ticket.get("create_timestamp");
							if (create_timestamp != null && create_timestamp.length() > 18) {
								create_timestamp = create_timestamp.substring(0, 19);
							}
							
							int openDays = -1;
							String agedDays = null;
							try {
								SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd"); 
			                    Date startTime = null;
			                    Date endTime = new Date();
			                    try {
			                    	startTime = formatter.parse(create_timestamp);
			        			} catch (Exception ignore) {}
			                	
			                    if (startTime != null){
			                    	openDays = (int) ((endTime.getTime() - startTime.getTime()) / (1000 * 60 * 60 * 24));
			                    }
							}catch(Exception ignore) {}
		                    
		                    if(openDays>=0 && openDays<=30) {
		                    	agedDays = "1 - 30 days";
		                    }else if(openDays>30 && openDays<=60) {
		                    	agedDays = "30 - 60 days";
		                    }else if(openDays>60 && openDays<=90) {
		                    	agedDays = "60 - 90 days";
		                    }else if(openDays>90) {
		                    	agedDays = "> 90 days";
		                    }else {
		                    	agedDays = "n/a";
		                    }
							String message = null;
							try {

								JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
								if (userData != null && userData.containsKey("latest_breakfixreason")) {
									JSONObject breakfixreason = userData.getJSONObject("latest_breakfixreason");
									String reason = breakfixreason.getString("reason");
									if (StringUtils.isNotBlank(reason)) {
										String time = "";
										try {
											time = new Date(breakfixreason.getLong("time")).toString();
										} catch (Exception ignore) {
										}
										message = reason + " @ " + time;
									}
								}

								if (StringUtils.isBlank(message)) {
									message = TraceAndSnowService.getService()
											.getLastReparoMessageForBreakfixTraceTicket(ticketId);
									Pattern p = Pattern.compile(
											".*HARDWARE\\{(.*\\*\\*Disk error detected.*?)\\}.*", Pattern.DOTALL);
									Matcher m = p.matcher(message);
									if (m.matches()) {
										String value = m.group(1);
										if (value.length() > 1024) {
											value = value.substring(0, 1024) + "...";
										}
										message = message.replaceFirst(
												"HARDWARE\\{.*\\*\\*Disk error detected.*?\\}",
												"HARDWARE{BurninFailed-" + value + "}");
									}
								}
							} catch (Exception ignore) {
							}
							;

							Entity e = new Entity("RemediationAuditLog", null, null);
//							String rackid = "";
//							try {
//								EntityResult assetResult = IndexManager.getInstance().find(
//										IndexManager.getInstance().getMaster(), "asset:" + assetId.toLowerCase(), 1,
//										false);
//								Entity asset = assetResult.getFirst();
//								rackid = asset.get(StateConstants.RACKID);
//							} catch (Exception ignore) {
//							}
							e.set("sku", sku);
							e.set("asset_id", assetId);
							e.set("compute_type", computeType);
							e.set("ticket_id", StringUtils.isNotBlank(sctaskId) ? sctaskId : ticketId);
							e.set("ticket_owner", requester_login);
							e.set("ticket_status", ticket_status);
							e.set("pending_status", pending_status);
							// e.set("pending_days", days+"");
							e.set("message", message);
							e.set("resolution", resolution);
							e.set("rack_id", rackid);
							e.set("create_timestamp", create_timestamp);
							e.set("open_days", agedDays);

							results.add(e);
							return null;
						}
					}));
				} catch (Exception ignore) {
				}
    			
              }
              executor.shutdown();
              // Wait for up to 4 minutes for all threads to finish
              try {
            	  executor.awaitTermination(360, TimeUnit.SECONDS);
              } catch (Exception ex) {
            	  LOG.DEBUG(this, "Executor timed out");
              }
			}
			
			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
            
        } catch (Exception e) {
            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/lcmbreakfixdetail.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/lcmbreakfixdetail.jsp");
    }

	   /**
	    * Query reson for all non-ticket faulty assets
	    * 
	    * @param fqdn  The fqdn of the hypervisor
	    * @param output   Optional output type: json | html (default)
	    * @param callback   The JSON callback method to be returned with the response object (optional)
	    * @param headers Raw HTTP headers for the request. Typically include:
	    *                - Content-Type: application/json
	    *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	    * @param request
	    * @param uriInfo
	    * @response.representation.200.mediaType application/json
	    * @return the json status object
	    */
	   @GET
	   @Path("latestnonticketreason")
	   @Produces("application/json")
	   public Response queryLatestNonTicketReason(	   		
	   		@QueryParam("output") String output,		   		
	   		@QueryParam("callback") String callback,
	   		@Context final HttpHeaders headers,
	   		@Context HttpServletRequest request,
	   		@Context final UriInfo uriInfo) {
		   
		
        EntityResponse r = new EntityResponse("queryLatestNonTicketReason", null, uriInfo, headers, request);
        try {
        	if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
        	
        	final List<Entity> results = Collections.synchronizedList(new ArrayList<Entity>());
        	ExecutorService executor = PaasContext.newFixedThreadPool(200, 90000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();
			
        	EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
        			"asset*Maintenance", 8000, true);        			
        			if (result != null && result.getTotalNum() > 0) {
                      for (final Entity s : result.getResult()) {                    	
                    	String ticketed = s.get(StateConstants.TICKET);
                    	
                    	
                    	if(ticketed==null){
                    		
        						futures.add(executor.submit(new Callable<Void>() {
        			                public Void call() throws Exception {
        			                	  
        			                	String assetId = s.get(StateConstants.ASSETID);
        		                    	String action = s.get(StateConstants.FAULTACTION);
        		                    	LCMState lcmstatus = LCMState.parse(s.get(StateConstants.LCMSTATUS));
        		                    	String rackId=s.get(StateConstants.RACKID);
        		                    	String pendingTechrefreshRacks=null;
        		                    	/*String pendingTechrefreshRacks = PaasContext.getProperty("job.Techrefresh.pending.racks",null);
        		                    	try {
        		            				String sql = "select value as targets from reparo_properties where name = 'job.Techrefresh.pending.racks'";
        		            				List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
        		            				if(list!=null && list.size()>0){
        		            					for(PSUBlackList ls: list){
        		            						String v = ls.getTargets();
        		            						if(StringUtils.isNotBlank(v)) {
        		            							pendingTechrefreshRacks = v;
        		            							LOG.INFO(this, "reparo_properties value get for job.Techrefresh.pending.racks>>>"+v);
        		            							break;
        		            						}
        		            					}
        		            				}
        		            			} catch (Exception ignore) {}*/
        			                	Entity e = new Entity("NonTicketReason", null, null);
        	                    		e.set("asset_id", assetId);
        	        					e.set("faulty_action", action);
        	        					e.set("rackid", rackId);
        	        					if(StringUtils.isBlank(action)){
        	        						e.set("comment", "in expectation to not open breakfix ticket yet as server is just marking as maintenance and waiting for next round of breakfix shark to process");
        	        					}else if(LCMState.DownGraded==lcmstatus) {
        	        						e.set("comment", "in expectation to not open breakfix ticket as server is still pingable and may serving traffic");
        	        					}else if(LCMState.Down==lcmstatus) {
        	        						e.set("comment", "in expectation to not open breakfix ticket as server is not down>3 days");
        	        					}else if (StringUtils.isNotBlank(pendingTechrefreshRacks) && StringUtils.isNotBlank(rackId) && pendingTechrefreshRacks.indexOf(rackId)>=0){
        	        						e.set("comment", "in expectation to not open breakfix ticket as server's rack " +rackId+" is pending techrefresh");
        	        					}else if (StringUtils.isNotBlank(action)&&(action.equalsIgnoreCase("FIXASSET")||action.equalsIgnoreCase("FIXC3HYPERVISOR"))){
        	        						
        	        						SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
        	            	 	            filter.searchNames = new String[] { JobConstants.ID};
        	            	 	            filter.values = new Object[] { assetId };
        	            	 	            filter.jobName = "OffBoardJob";
        	            	 	            filter.limit=3;
        	            	 	            boolean inMigrate = false;
        	            	 	            String jobLink = null;
        	            	 	            try{
        	            	 		            List<JobStatusDetails> jobDetails = SchedulerManager.getInstance().listJobs(filter);
        	            	 		            
        	            	 		            if (jobDetails != null && jobDetails.size() > 0) {
        	            	 		            	for (JobStatusDetails jobDetail : jobDetails) {
        	             		                	    if (jobDetail.getStatus() == JobStatusEnum.ERROR){
        	             		                        	inMigrate=true;
        	             		                        	jobLink = jobDetail.getId().toString();
        	             		                        	break;
        	             		                        }else if (jobDetail.getStatus() == JobStatusEnum.COMPLETED){
        	             		                        	inMigrate=false;
        	             		                        	break;
        	             		                        } 		                    
        	            	 		            	}
        	            	 		            	 
        	            	 		            }
        	            	 	            }catch(Exception ignore){}
        	            	 				if(inMigrate){
        	            	 					e.set("comment", "blocked by VM offboard step. OffBoardJob id: "+jobLink);
        	            	 				}else{
        	            	 					filter = new SchedulerManager.JobsListFilter();
        	                	 	            filter.searchNames = new String[] { JobConstants.ID};
        	                	 	            filter.values = new Object[] { assetId };
        	                	 	            filter.jobName = "FixAssetJob";
        	                	 	            filter.limit=1;
        	                	 	            Calendar c = Calendar.getInstance();
        	                	 	            c.add(Calendar.DAY_OF_MONTH, -2);
        	                	 	  			filter.startDate = c.getTime();
        	                	 	            boolean hasJob = false;
        	                	 	            jobLink = null;
        	                	 	            try{
        	                	 		            List<JobStatusDetails> jobDetails = SchedulerManager.getInstance().listJobs(filter);
        	                	 		            if (jobDetails != null && jobDetails.size() > 0) {
        	                	 		            	for (JobStatusDetails jobDetail : jobDetails) {
        	                	 		            		hasJob=true;
        	             		                        	jobLink = jobDetail.getId().toString();
        	             		                        	break;
        	                	 		            	}
        	                	 		            	 
        	                	 		            }
        	                	 	            }catch(Exception ignore){}
        	            	 					if (!hasJob){
        	            	 						e.set("comment", "blocked by no chance to execute fixassetjob in 2 days");
        	            	 					}else{
        	            	 						e.set("comment", "blocked by fixassetjob failure. jobid: "+jobLink);
        	            	 					}
        	            	 				}
        	                        	}else{
        	                        		e.set("comment", "in expectation to not open breakfix ticket as action item is "+action);
        	                        	}
        	        					results.add(e);	
        	        						
        			                    return null;
        			                }
        			            }));
        						
        						
        			            
                        		
                    	}
                      }
                      
                      executor.shutdown();
			          // Wait for up to 4 minutes for all threads to finish
			          try {
			              executor.awaitTermination(240, TimeUnit.SECONDS);
			          } catch (Exception ex) {
			              LOG.DEBUG(this, "Executor timed out");
			          }
        			}
        	
        	
			EntityResult entityResult = new EntityResult(results);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			
            
        } catch (Exception e) {
            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/lcmnonticketreason.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/lcmnonticketreason.jsp");
    }
	   
//    @GET
//    @Path("offboardstuck")
//    @Produces("application/json")
//    public Response queryStuckOffboardHV(@QueryParam("callback") String callback,
//            @Context final HttpHeaders headers, @Context HttpServletRequest request, @Context final UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("queryStuckOffboardHV", null, uriInfo, headers, request);
//        String output = "json";
//        try {
//            if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            final Vector<Entity> results = new Vector<Entity>();
//            ExecutorService executor = PaasContext.newFixedThreadPool(200, 90000);
//            List<Future<Void>> futures = new ArrayList<Future<Void>>();
//
//            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
//                    "asset*Maintenance", 8000, true);
//            if (result != null && result.getTotalNum() > 0) {
//                for (final Entity s : result.getResult()) {
//                    String ticketed = s.get(StateConstants.TICKET);
//
//                    if (ticketed == null) {
//                        futures.add(executor.submit(new Callable<Void>() {
//                            public Void call() throws Exception {
//
//                                String assetId = s.get(StateConstants.ASSETID);
//                                String action = s.get(StateConstants.FAULTACTION);
//                                String rackId = s.get(StateConstants.RACKID);
//
//                                if (StringUtils.isNotBlank(action) && (action.equalsIgnoreCase("FIXASSET")
//                                        || action.equalsIgnoreCase("FIXC3HYPERVISOR"))) {
//
//                                    SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
//                                    filter.searchNames = new String[] { JobConstants.ID };
//                                    filter.values = new Object[] { assetId };
//                                    filter.jobName = "OffBoardJob";
//                                    filter.limit = 3;
//                                    String jobLink = null;
//                                    String jobResult = null;
//                                    try {
//                                        List<JobStatusDetails> jobDetails = SchedulerManager.getInstance()
//                                                .listJobs(filter);
//
//                                        if (jobDetails != null && jobDetails.size() > 0) {
//                                            for (JobStatusDetails jobDetail : jobDetails) {
//                                                if (jobDetail.getStatus() == JobStatusEnum.ERROR) {
//                                                    jobLink = jobDetail.getId().toString();
//                                                    jobResult = jobDetail.getStatusMsg();
//                                                    Entity e = new Entity("offboardstuck", null, null);
//                                                    e.set("asset_id", assetId);
//                                                    e.set("faulty_action", action);
//                                                    e.set("rackid", rackId);
//                                                    e.set("job_result", jobResult);
//                                                    e.set("job_link", jobLink);
//
//                                                    Map<String, Entity> hardwares = StateServer.getInstance()
//                                                            .hardwares(rackId, assetId);
//                                                    final Entity nodeServer = hardwares.get("nodeserver");
//                                                    final Entity asset = hardwares.get("asset");
//                                                    Boolean hasVMs = null;
//                                                    if (nodeServer != null) {
//                                                        hasVMs = StateServerUtil.hasVMs(nodeServer, true)
//                                                                || StateServerUtil.hasVMs(asset, true);
//                                                        if (hasVMs != null && hasVMs) {
//                                                            List<Entity> virtualMachines = StateServer.getInstance()
//                                                                    .virtualMachinesOnServer(nodeServer.getName(), true,
//                                                                            StateServer.SOURCE.DEFAULT)
//                                                                    .getResult();
//
//                                                            if (virtualMachines != null && virtualMachines.size() > 0) {
//                                                                for (final Entity vm : virtualMachines) {
//                                                                    Assets.fqdnExtensions(
//                                                                            IndexManager.getInstance().getMaster(), vm);
//                                                                }
//                                                            }
//
//                                                            e.addChildren("VmList", virtualMachines);
//                                                        }
//                                                    }
//                                                    results.add(e);
//                                                    break;
//                                                } else {
//                                                    break;
//                                                }
//                                            }
//
//                                        }
//                                    } catch (Exception ignore) {
//                                    }
//                                }
//
//                                return null;
//                            }
//                        }));
//
//                    }
//                }
//
//                executor.shutdown();
//                // Wait for up to 4 minutes for all threads to finish
//                try {
//                    executor.awaitTermination(240, TimeUnit.SECONDS);
//                } catch (Exception ex) {
//                    LOG.DEBUG(this, "Executor timed out");
//                }
//            }
//
//            EntityResult entityResult = new EntityResult();
//            entityResult.setResult(results);
//            r.setResult(entityResult);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//
//        } catch (Exception e) {
//            LOG.ERROR(this, "Query failure: " + uriInfo.getPath() + ", error: " + e.getMessage());
//            return r.finish(output, callback, null, e);
//        }
//
//        return r.finish(output, callback, null);
//    }


	private void notifyScheduleChange(JSONObject scheduleJson, String user, String action) {
		String emailTo = user + "@ebay.com";
		String emailCC = PaasContext.getProperty("dcts.calendar.mail.notify.cc", "DL-eBay-DCTS-Reparo-Calendar-Notifications@ebay.com");
		String emailSubject = "DCTS Calendar Schedule Change Notification";
		String changes;

		CalendarDAO calendarDAO = CalendarDAO.instance();

		if (action.equals("add")) {
			String entryUser = scheduleJson.getString("state");
			String type = calendarDAO.mapCalendarIdToString(scheduleJson.getInt("calendarId"));
			String description = scheduleJson.getString("location");
			String weight = scheduleJson.getString("weight");
			String start = convertUtcDateTimeToPst(scheduleJson.getJSONObject("start").getString("_date"));
			String end = convertUtcDateTimeToPst(scheduleJson.getJSONObject("end").getString("_date"));
			changes = user + " " + action + " " + entryUser + " " + type + " from " + start + " to " + end + " " + description + " " + weight;
		}
		else if (action.equals("edit")) {
			String entryUser = scheduleJson.getJSONObject("schedule").getString("state");
			String type = calendarDAO.mapCalendarIdToString(scheduleJson.getJSONObject("schedule").getInt("calendarId"));
			String description = scheduleJson.getJSONObject("schedule").getString("location");
			String weight = scheduleJson.getJSONObject("schedule").getString("weight");
			String start = convertUtcDateTimeToPst(scheduleJson.getJSONObject("schedule").getJSONObject("start").getJSONObject("d").getString("d"));
			String end = convertUtcDateTimeToPst(scheduleJson.getJSONObject("schedule").getJSONObject("end").getJSONObject("d").getString("d"));
			changes = "edit from:\n" + user + " " + action + " " + entryUser + " " + type + " from " + start + " to " + end + " " + description + " " + weight + "\n\n";

			entryUser = scheduleJson.getJSONObject("changes").getString("state");
			type = calendarDAO.mapCalendarIdToString(scheduleJson.getJSONObject("changes").getInt("calendarId"));
			start = convertUtcDateTimeToPst(scheduleJson.getJSONObject("changes").getJSONObject("start").getString("_date"));
			end = convertUtcDateTimeToPst(scheduleJson.getJSONObject("changes").getJSONObject("end").getString("_date"));
			description = scheduleJson.getJSONObject("changes").getString("location");
			weight = scheduleJson.getJSONObject("changes").getString("weight");
			changes += "edit to:\n" + user + " " + action + " " + entryUser + " " + type + " from " + start + " to " + end + " " + description + " " + weight + "\n\n";
		} else if (action.equals("delete")) {
			String entryUser = scheduleJson.getJSONObject("schedule").getString("state");
			String type = calendarDAO.mapCalendarIdToString(scheduleJson.getJSONObject("schedule").getInt("calendarId"));
			String description = scheduleJson.getJSONObject("schedule").getString("location");
			String weight = scheduleJson.getJSONObject("schedule").getString("weight");
			String start = convertUtcDateTimeToPst(scheduleJson.getJSONObject("schedule").getJSONObject("start").getJSONObject("d").getString("d"));
			String end = convertUtcDateTimeToPst(scheduleJson.getJSONObject("schedule").getJSONObject("end").getJSONObject("d").getString("d"));
			changes = user + " " + action + " " + entryUser + " " + type + " from " + start + " to " + end + " " + description + " " + weight;
		} else {
			LOG.ERROR(this, "Invalid DCTS schedule change action: " + action);
			return;
		}

		EmailClient client = EmailClient.getInstance();
        try {
            Map<String, String> properties = new HashMap<String, String>();
			properties.put("user", user);
			properties.put("changes", changes);

			String emailFrom = PaasContext.getProperty("dcts.calendar.mail.notify.from");
			String payloadHtml = PropertyExpander.expandFile(PaasContext.getHome() + PaasContext.getProperty("dcts.calendar.mail.notify.template"), properties);
            if (!client.sendHTML(emailSubject, payloadHtml, emailFrom, emailTo, emailCC, null)) {
            	client.sendHTML("Failed alerting on DCTS Calendar changes", "Failed alerting on DCTS Calendar changes, sendHTML returns false after retries.", emailCC, null, null);
            }
        } catch (Exception e) {
			LOG.ERROR(this, "Failure sending DCTS Calendar changes email notificaiton, error: " + e.getMessage());
            StringWriter sw = new StringWriter();
			e.printStackTrace(new PrintWriter(sw));
			String exceptionAsString = sw.toString();
			client.sendHTML("Failed alerting on DCTS Calendar changes", "Failed alerting on DCTS Calendar: " + e.getMessage() + "\n\n" + exceptionAsString, emailCC, null, null);
        }
	}

	private String convertUtcDateTimeToPst(String utcDateTime) {
		if (StringUtils.isBlank(utcDateTime)) {
			return utcDateTime;
		}
		try {
			DateFormat utcFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'");
			utcFormat.setTimeZone(TimeZone.getTimeZone("UTC"));
			Date date = utcFormat.parse(utcDateTime);

			DateFormat pstFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'PST'");
			pstFormat.setTimeZone(TimeZone.getTimeZone("GMT-08:00"));
			return pstFormat.format(date);
		} catch (Exception e) {
			LOG.WARN(this, e, "Failure converting UTC date time to PST: " + utcDateTime);
			return utcDateTime;
		}
	}

}
