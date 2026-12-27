package com.ebay.cloud.reparo.api;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.collections.map.HashedMap;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.ESIndexManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus.SubStatus;
import com.ebay.cloud.reparo.techrefresh.TechrefreshVMDao;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Entry point for techrefresh
 */
@Path ("/techrefresh")
public class Techrefresh {

	/**
	 * List all the techrefresh vm in the db.
	 *
	 * @param output   Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo
	 * @param filter Optional query parameter: filter
	 * @param status Optional query parameter: status
	 * @param skip Optional query parameter: skip
	 * @param limit Optional query parameter: limit
	 * @param search Optional query parameter: search
	 * @param type Optional query parameter: searchType
	 * @param refresh Optional query parameter: techrefreshInDays
	 * @param request The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("vm")
	@Produces("application/json")
	public Response techrefreshVMs(
			@QueryParam("output") String output,
			@QueryParam("filter") String filter,
			@QueryParam("status") String status,
			@QueryParam("skip") int skip,
			@QueryParam("limit") int limit,
			@QueryParam("search") String search,
			@QueryParam("searchType") String type,
			@QueryParam("techrefreshInDays") String refresh,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo)
	{
		if (limit==0){
			limit=50;
		}
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		EntityResponse r = new EntityResponse("vms","vms", uriInfo, headers, request);
		String opage = "/dashboard/techrefresh/techrefreshvms.jsp";
		int CMS_BATCHQUERY_TIMEOUT = 30000;
		try{
			Map<String,Integer> vmCounts=vmDao.getVmCountByMigrationPath();
			int generic = (vmCounts.get(TechrefreshStatus.TechrefreshVMPath.GenericPool.toString())==null) ? 0:vmCounts.get(TechrefreshStatus.TechrefreshVMPath.GenericPool.toString());
			int nova = (vmCounts.get(TechrefreshStatus.TechrefreshVMPath.NovaColdMigrate.toString())==null) ? 0:vmCounts.get(TechrefreshStatus.TechrefreshVMPath.NovaColdMigrate.toString());
			int v3 = (vmCounts.get(TechrefreshStatus.TechrefreshVMPath.V3.toString())==null) ? 0: vmCounts.get(TechrefreshStatus.TechrefreshVMPath.V3.toString());
			int standalone =(vmCounts.get(TechrefreshStatus.TechrefreshVMPath.StandAlone.toString())==null) ?0:vmCounts.get(TechrefreshStatus.TechrefreshVMPath.StandAlone.toString());
			int c3Overlay = (vmCounts.get(TechrefreshStatus.TechrefreshVMPath.C3OverlayStandAlone.toString())==null) ?0:vmCounts.get(TechrefreshStatus.TechrefreshVMPath.C3OverlayStandAlone.toString());

			int total = generic + nova + v3 + standalone + c3Overlay;
			LOG.INFO(this, "generic: " + generic + " nova: " + nova + " v3: " + v3 + " standalone: " + standalone+ "C3Overlay: " + c3Overlay+" total: " + total);

			Map<String,Integer> vmStatusCounts=vmDao.getVmCountByMigrationStatus(null);
			int techrefreshed = (vmStatusCounts.get(TechrefreshStatus.Status.Techrefreshed.toString())==null) ? 0:vmStatusCounts.get(TechrefreshStatus.Status.Techrefreshed.toString());
			int failed = (vmStatusCounts.get(TechrefreshStatus.Status.Failed.toString())==null) ? 0:vmStatusCounts.get(TechrefreshStatus.Status.Failed.toString());
			int pending = (vmStatusCounts.get(TechrefreshStatus.Status.Pending.toString())==null) ? 0: vmStatusCounts.get(TechrefreshStatus.Status.Pending.toString());
			int scheduled =(vmStatusCounts.get(TechrefreshStatus.Status.Scheduled.toString())==null) ?0:vmStatusCounts.get(TechrefreshStatus.Status.Scheduled.toString());
			// default search for tech refresh date in 30 days
			int refreshDay = 30;

			EntityResult elist = null;
			String query=null;
			String orderBy="b.next_step_date_scheduled asc";
			List<String> params=new ArrayList<String>();
			List<String> tenantList = null;
			List<Entity> filterResult = new LinkedList<Entity>();
			
			boolean searchTenant = true;
			
			if (!StringUtils.isBlank(type) && StringUtils.equals(type, "project")) {
			    LOG.DEBUG(this, "search for project");
			    // if search for project, the default option is to search for VMs in scheduled
			    // status.
			    query = "v.status=?";
			    if (!StringUtils.isBlank(status) && !StringUtils.equals(status, "all")
			            && !StringUtils.equals(status, "null")) {
			        params.add(status);
			    } else {
			        status = TechrefreshStatus.Status.Scheduled.toString();
			        params.add(TechrefreshStatus.Status.Scheduled.toString());
			    }

			    // no less than 999999 for search as we do search and then filter
			    if(limit < 999999) {
			        limit = 999999;
			    }
			    
			    if (!StringUtils.isBlank(refresh)) {
			        try {
			            refreshDay = Integer.parseInt(refresh);
			        } catch (Exception e) {
			        }
			    }
			    if (query != null) {
			        query += " and ";
			    }
			    String searchStr = String.format(
			            "DATE(DATE_ADD(b.next_step_date_scheduled, INTERVAL - %d DAY)) < CURDATE() ", refreshDay);
			    query += searchStr;
			    if (!StringUtils.isBlank(search) && !StringUtils.equals(search, "null")) {
			        tenantList = Arrays.asList(search.split(","));
			    }
			} else {
			    LOG.DEBUG(this, "search for others");
			    searchTenant = false;

			    if (!StringUtils.isBlank(filter) && !StringUtils.equals(filter, "all")
			            && !StringUtils.equals(filter, "null")) {
			        query = "v.migration_path=?";
			        params.add(filter);
			    }
			    if (!StringUtils.isBlank(status) && !StringUtils.equals(status, "all")
			            && !StringUtils.equals(status, "null")) {
			        if (query != null) {
			            query = " and ";
			        }
			        query = "v.status=?";
			        params.add(status);
			    }

			    if (!StringUtils.isBlank(search) && !StringUtils.equals(search, "null")) {
			        if (query != null) {
			            query = " and ";
			        }
			        String searchStr = "%" + search + "%";
			        query = "(v.fqdn like ? or v.ip like ? or v.tenants like ? or v.sub_status like ? or v.note like ?)";
			        params.add(searchStr);
			        params.add(searchStr);
			        params.add(searchStr);
			        params.add(searchStr);
			        params.add(searchStr);
			    }
			}

			//add one more to see is there more records
			String limitStr=null;
			limitStr=skip+","+(limit+1);
			elist = vmDao.searchVMForView(query, orderBy, limitStr,
			        params.size() <= 0 ? null : params.toArray(new String[params.size()]));

			if (elist != null && elist.getResult() != null && elist.getResult().size() > 0) {
			    LOG.DEBUG(this, "db return result " + elist.getResult().size());
			    filterResult = elist.getResult();
			    
			    //Skip fetching project from ES, as this is resulting in a blank page for scheduled/pending/failed status
			    /*if(StringUtils.isBlank(status) || "Techrefreshed".equals(status) || "null".equals(status) || "all".equals(status)) {
			        filterResult = elist.getResult();
			    } else {
        			    ESIndexManager es = new ESIndexManager();
        
        			    int offset = 0;
        			    int index;
        
        			    while (offset < elist.getResult().size()) {
        			        Map<String, Entity> map = new HashMap<String, Entity>();
        			        List<String> uuid = new LinkedList<String>();
        			        for (index = offset; index < Math.min(offset + 100, elist.getResult().size()); index++) {
        			            Entity entry = elist.getResult().get(index);
        			            uuid.add(entry.get("uuid"));
        			            map.put(entry.get("uuid"), entry);
        
        			        }
        			        Map<String, String> result = es.getProjectName(uuid);
        			        for (String key : result.keySet()) {
        			            if (tenantList == null || tenantList != null && tenantList.contains(result.get(key))) {
        			                Entity e = map.get(key);
        			                e.set("project_name", result.get(key));
        			                filterResult.add(e);
        			            }
        			        }
        
        			        offset = index;
        			    }
			    }*/
			}

			EntityResult er = new EntityResult();
			Entity e = new Entity("metrics", null, null);
			er.setResult(filterResult);
			LOG.DEBUG(this, "Total filter result is " + filterResult.size());
			if(searchTenant) {
			    e.set("page_type", "tenant");
			} else {
			    e.set("page_type", "others");
			}
			e.set("total", String.valueOf(total));
			e.set(TechrefreshStatus.TechrefreshVMPath.GenericPool.toString(), String.valueOf(generic));
			e.set(TechrefreshStatus.TechrefreshVMPath.NovaColdMigrate.toString(), String.valueOf(nova));
			e.set(TechrefreshStatus.TechrefreshVMPath.V3.toString(), String.valueOf(v3));
			e.set(TechrefreshStatus.TechrefreshVMPath.StandAlone.toString(), String.valueOf(standalone));
			e.set(TechrefreshStatus.TechrefreshVMPath.C3OverlayStandAlone.toString(), String.valueOf(c3Overlay));

			e.set(TechrefreshStatus.Status.Techrefreshed.toString(), String.valueOf(techrefreshed));
			e.set(TechrefreshStatus.Status.Scheduled.toString(), String.valueOf(scheduled));
			e.set(TechrefreshStatus.Status.Pending.toString(), String.valueOf(pending));
			e.set(TechrefreshStatus.Status.Failed.toString(), String.valueOf(failed));

			//paging information
			e.set("page_skip", Integer.toString(skip));
			e.set("page_limit", Integer.toString(limit));
			e.set("page_filter", filter);
			e.set("page_status", status);
			e.set("page_search", search);
			e.set("page_days", Integer.toString(refreshDay));

			er.setMetadata(e);

			r.setResult(er);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, null, opage);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, null, opage, e);
		}
	}

	/**
	 * Get generic pool batch with batchid
	 *
	 * @param batchid Path parameter: batchid
	 * @param output Optional output type: json | html (default)
	 * @param succeed Optional query parameter: succeed
	 * @param filter Optional query parameter: filter
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("genericpoolbatch/{batchid}")
	@Produces("application/json")
	public Response techrefreshGenericPoolBatch(
			@PathParam("batchid") final String batchid,
			@QueryParam("output") String output,
			@QueryParam("succeed") String succeed,
			@QueryParam("filter") String filter,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo)
	{
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		//get last ack user of this batch
		String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
		EntityResponse r = new EntityResponse("genericpoolbatch","genericpoolbatch", uriInfo, headers, request);
		String opage = "/portal/techrefresh/genericpoolbatch.jsp";
		String batchNextStep=null;
		String batchNextStepFormat=null;
		String batchNextStepScheduled=null;
		String batchNextStepScheduledFormat=null;
		Entity batch =null;
		EntityResult elist=null;
		EntityResult er = new EntityResult();
		try{
			vmDao.updateBatchAck(batchid,uname);
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
					MessagingManager.TYPE.GENERICPOOLTECHREFRESHBATCH, batchid,
					"generic pool batch is ackknowleged",
					uname);

			elist =vmDao.searchBatch("batch_id=?", null, new Object[]{batchid});
			batch=elist.getFirst();
			if (batch !=null){
				batchNextStep=batch.get("next_step");
				if (TechrefreshStatus.BatchStatus.ConfirmCutOver.toString().equals(batchNextStep)){
					batchNextStepFormat="Flexdown";
				}
				batchNextStepScheduled=batch.get("next_step_date_scheduled");
				if (batchNextStep!=null && batchNextStepScheduled !=null){
					SimpleDateFormat ft1 = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss");
					Date nextDT=ft1.parse(batchNextStepScheduled);
					Calendar c = Calendar.getInstance();
					c.setTime(nextDT);

					SimpleDateFormat ft2 = new SimpleDateFormat("MM-dd-yyyy");
					batchNextStepScheduledFormat=ft2.format(c.getTime());
				}
			}

			elist=vmDao.searchVM("batch_id=? and migration_path=? ", "function", null, new Object[]{batchid,TechrefreshStatus.TechrefreshVMPath.GenericPool.toString()});
			er.setResult(elist.getResult());

			r.setResult(er);

			r.getStatus().setStatusCode(PaasStatus.OK);
			request.setAttribute("batchId", batchid);
			request.setAttribute("formSubmitSucceed", succeed);
			request.setAttribute("nextStep", batchNextStepFormat==null?"": batchNextStepFormat);
			request.setAttribute("nextStepScheduled", batchNextStepScheduledFormat==null?"":batchNextStepScheduledFormat);
			return r.finish(output, null, opage);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, null, opage, e);
		}
	}

	/**
	 * Update generic pool batch
	 *
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param output Optional output type: json | html (default)
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("genericpoolbatch")
	public Response techrefreshGenericPoolBatch(
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@QueryParam("output") String output,
			@Context UriInfo uriInfo)
	{
		String batchId=request.getParameter("batchId");
		String redirectUrl="techrefresh/genericpoolbatch/"+batchId;
		String CKREPLACE="ckReplaceName";
		String CKFLEXDOWN="ckFlexdownName";
		String CKFLEXDOWNPOOL="ckFlexdownPoolName";

		EntityResponse r = new EntityResponse("genericpoolbatchformsubmitconfirm","genericpoolformsubmitconfirm", uriInfo, headers, request);
		//get update user
		String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		// retrieve the map of all form parameters (regardless of how many there are)
		final Map<String, String[]> params = request.getParameterMap();
		Integer id=null;
		int startIndex;
		int endIndex;
		String fqdn;
		try{
			for(String fieldName : params.keySet())
			{
				//checkbox which is checked sumbit
				if (fieldName.startsWith(CKREPLACE)){
					//find the id which is checked to be replaced
					startIndex=CKREPLACE.length();
					endIndex=fieldName.indexOf(":");
					id=new Integer(fieldName.substring(startIndex,endIndex));
					fqdn=fieldName.substring(endIndex+1);
					vmDao.updateVMTechrefreshStatus(id, TechrefreshStatus.Status.Scheduled, TechrefreshStatus.SubStatus.TobeReplaced, null, null, uname);
					sendMessage(null,fqdn,TechrefreshStatus.SubStatus.TobeReplaced,uname);
				}

				//checkbox which is checked sumbit
				else if (fieldName.startsWith(CKFLEXDOWN)){
					//find the id which is checked for to be replaced
					startIndex=CKFLEXDOWN.length();
					endIndex=fieldName.indexOf(":");
					id=new Integer(fieldName.substring(startIndex,endIndex));
					fqdn=fieldName.substring(endIndex+1);
					vmDao.updateVMTechrefreshStatus(id, TechrefreshStatus.Status.Scheduled, TechrefreshStatus.SubStatus.TobeFlexdown, null, null, uname);
					sendMessage(null,fqdn,TechrefreshStatus.SubStatus.TobeFlexdown,uname);
				}

				//checkbox which is checked sumbit
				else if (fieldName.startsWith(CKFLEXDOWNPOOL)){
					//if a pool is marked as decommission
					String functionId=fieldName.substring(CKFLEXDOWNPOOL.length());
					//find all vms not techrefreshed in the pool still
					EntityResult vms=vmDao.searchVM("function_id=? and status<>? ", null, null, new Object[]{functionId,TechrefreshStatus.Status.Techrefreshed.toString()});
					if (vms !=null && vms.getTotalNum()>0){
						for (Entity e: vms.getResult()){
							id=new Integer(e.get("id"));
							vmDao.updateVMTechrefreshStatus(id, TechrefreshStatus.Status.Scheduled, TechrefreshStatus.SubStatus.TobePoolDecommission, null, null, uname);
						}
					}
					sendMessage(functionId,null,TechrefreshStatus.SubStatus.TobePoolDecommission,uname);
				}
			}

			return r.redirectSeeOther(redirectUrl+"?succeed=true");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Submit form failure: " + uriInfo.getPath());
			return r.redirectSeeOther(redirectUrl+"?succeed=false");
		}
	}

	/**
	 * Get standalone batch with batchid
	 *
	 * @param batchid Path parameter: batchid
	 * @param output Optional output type: json | html (default)
	 * @param succeed Optional query parameter: succeed
	 * @param filter Optional query parameter: filter
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("standalonebatch/{batchid}")
	@Produces("application/json")
	public Response techrefreshStandaloneBatch(
			@PathParam("batchid") final String batchid,
			@QueryParam("output") String output,
			@QueryParam("succeed") String succeed,
			@QueryParam("filter") String filter,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo)
	{
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		//get last ack user of this batch
		String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
		EntityResponse r = new EntityResponse("standalonebatch","standalonebatch", uriInfo, headers, request);
		String opage = "/portal/techrefresh/standalonebatch.jsp";
		String batchNextStep=null;
		String batchNextStepScheduled=null;
		String batchNextStepScheduledFormat=null;
		String batchNextNextStepScheduledFormat=null;
		Entity batch=null;
		EntityResult elist=null;
		try{
			vmDao.updateBatchAck(batchid,uname);
			elist =vmDao.searchBatch("batch_id=?", null, new Object[]{batchid});
			batch=elist.getFirst();
			if (batch !=null){
				batchNextStep=batch.get("next_step");
				batchNextStepScheduled=batch.get("next_step_date_scheduled");
				if (batchNextStep!=null && batchNextStepScheduled !=null){
					SimpleDateFormat ft1 = new SimpleDateFormat("MM-dd-yyyy HH:mm:ss");
					Date nextDT=ft1.parse(batchNextStepScheduled);
					Calendar c = Calendar.getInstance();
					c.setTime(nextDT);

					SimpleDateFormat ft2 = new SimpleDateFormat("MM-dd-yyyy");
					batchNextStepScheduledFormat=ft2.format(c.getTime());


					if (TechrefreshStatus.BatchStatus.ConfirmCutOver.toString().equals(batchNextStep)){
						c.add(Calendar.DAY_OF_MONTH, PaasContext.getIntProperty(
								"job.TechrefreshVMStandAloneShark.forcesdelete.indays", 7));
						batchNextNextStepScheduledFormat=ft2.format(c.getTime());
					}
				}

			}else{
				throw new Exception("Standalone techrefresh batch is not found.");
			}
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
					MessagingManager.TYPE.STANDALONEVMTECHREFRESHBATCH, batchid,
					"standalone batch is ackknowleged",
					uname);
			EntityResult er = new EntityResult();
			elist=vmDao.searchVM("batch_id=? and migration_path=? ", "fqdn", null, new Object[]{batchid,TechrefreshStatus.TechrefreshVMPath.StandAlone.toString()});
			er.setResult(elist.getResult());

			r.setResult(er);

			r.getStatus().setStatusCode(PaasStatus.OK);
			request.setAttribute("batchId", batchid);
			request.setAttribute("formSubmitSucceed", succeed);
			request.setAttribute("nextStep", batchNextStep==null?"":batchNextStep);
			request.setAttribute("nextStepScheduled", batchNextStepScheduledFormat==null?"":batchNextStepScheduledFormat);
			request.setAttribute("nextNextStepScheduled", batchNextNextStepScheduledFormat==null?"":batchNextNextStepScheduledFormat);
			return r.finish(output, null, opage);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, null, opage, e);
		}
	}

	/**
	 * Update standalone batch
	 *
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param output Optional output type: json | html (default)
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@POST
	@Path("standalonebatch")
	public Response techrefreshStandaloneBatch(
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@QueryParam("output") String output,
			@Context UriInfo uriInfo)
	{
		String batchId=request.getParameter("batchId");
		String redirectUrl="techrefresh/standalonebatch/"+batchId;
		String CKFLEXDOWN="ckFlexdownName";

		EntityResponse r = new EntityResponse("standalonebatchformsubmitconfirm","standalonebatchformsubmitconfirm", uriInfo, headers, request);
		//get update user
		String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		// retrieve the map of all form parameters (regardless of how many there are)
		final Map<String, String[]> params = request.getParameterMap();
		Integer id=null;
		int startIndex;
		int endIndex;
		String fqdn;
		try{
			for(String fieldName : params.keySet())
			{
				//checkbox which is checked sumbit
				if (fieldName.startsWith(CKFLEXDOWN)){
					//find the id which is checked for to be replaced
					startIndex=CKFLEXDOWN.length();
					endIndex=fieldName.indexOf(":");
					id=new Integer(fieldName.substring(startIndex,endIndex));
					fqdn=fieldName.substring(endIndex+1);
					vmDao.updateVMTechrefreshStatus(id, TechrefreshStatus.Status.Scheduled, TechrefreshStatus.SubStatus.TobeDecommissioned, null, null, uname);
					sendMessage(null,fqdn,TechrefreshStatus.SubStatus.TobeDecommissioned,uname);
				}
			}
			return r.redirectSeeOther(redirectUrl+"?succeed=true");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Submit form failure: " + uriInfo.getPath());
			return r.redirectSeeOther(redirectUrl+"?succeed=false");
		}
	}


	/**
	 * Get vm detail by fqdn
	 *
	 * @param fqdn Path parameter: fqdn
	 * @param output Optional output type: json | html (default)
	 * @param succeed Optional query parameter: succeed
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("/vmdetail/{fqdn}")
	@Produces("application/json")
	public Response techrefreshVMDetail(
			@PathParam("fqdn") final String fqdn,
			@QueryParam("output") String output,
			@QueryParam("succeed") String succeed,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo)
	{
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		EntityResponse r = new EntityResponse("techrefreshvmdetail","techrefreshvmdetail", uriInfo, headers, request);
		String opage = "/dashboard/techrefresh/vmdetail.jsp";
		String batchId=null;
		Entity batch =null;
		EntityResult elist=null;
		Entity vm=null;
		EntityResult batchVMs=null;
		EntityResult er=new EntityResult();


		try{
			elist=vmDao.searchVM("fqdn=?", null, null,new Object[]{fqdn});
			if (elist!=null && elist.getTotalNum()>0){
				vm=elist.getFirst();
			}
			if (vm.get("batch_id")!=null){
				batchId=vm.get("batch_id");
				//get batch info
				elist=vmDao.searchBatch("batch_id=?",null, new Object[]{batchId});
				if (elist!=null && elist.getTotalNum()>0){
					batch=elist.getFirst();
				}

				batchVMs =vmDao.searchVM("batch_id=? AND fqdn<>?", null,null, new Object[]{batchId,fqdn});
			}

			er.appendResult(vm);
			er.appendResult(batch);
			er.appendResult(batchVMs!=null?(batchVMs.getResult()):null);
            
			request.setAttribute("formSubmitSucceed", succeed);
			r.setResult(er);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, null, opage);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, null, opage, e);
		}
	}


	/**
	 * Update VM detail by fqdn
	 *
	 * @param fqdn Path parameter: fqdn
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("/vmdetail/{fqdn}")
	@Produces("application/json")
	public Response updateTechrefreshVMDetail(
			@PathParam("fqdn") final String fqdn,
			@QueryParam("output") String output,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo)
	{
		//only can update scheduled date for now
		TechrefreshVMDao vmDao=new TechrefreshVMDao();
		String batchId=null;
		EntityResult elist=null;
		Entity vm=null;
		String status=null;
		Long id=null;
		EntityResponse r = new EntityResponse("techrefreshvmdetail","techrefreshvmdetail", uriInfo, headers, request);
		String redirectUrl="techrefresh/vmdetail/"+fqdn;
		String newScheduledDateStr=request.getParameter("nextStepScheduled");
		Date  newScheduledDate=null;
		String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);

		try{
			//validation
			if (newScheduledDateStr==null){
				return r.redirectSeeOther(redirectUrl+"?succeed=false");
			}else{
				//format the date
				newScheduledDate=DateUtil.parse(newScheduledDateStr,"MM-dd-yyyy HH:mm:ss");
			}

			if (newScheduledDate==null){
				return r.redirectSeeOther(redirectUrl+"?succeed=false");
			}
			elist=vmDao.searchVM("fqdn=?", null, null,new Object[]{fqdn});
			if (elist!=null && elist.getTotalNum()>0){
				vm=elist.getFirst();
				if (vm!=null){
					id=new Long(vm.get("id"));
					status=vm.get("status");
					if (TechrefreshStatus.Status.Techrefreshed.toString().equalsIgnoreCase(status) 
							|| TechrefreshStatus.Status.Pending.toString().equalsIgnoreCase(status)){
						return r.redirectSeeOther(redirectUrl+"?succeed=false");
					}else{
						batchId=vm.get("batch_id");
						if (batchId!=null){
							//update batch
							vmDao.updateBatchTechrefreshScheduledDate(batchId, newScheduledDate);
							this.sendScheduleExtendedMessage(batchId, fqdn, newScheduledDateStr,uname);
						}else{
							//update vm 
							vmDao.updateVMTechrefreshScheduledDate(id, newScheduledDate,uname);
							this.sendScheduleExtendedMessage(null, fqdn, newScheduledDateStr,uname);
						}
					}

				}else{
					return r.redirectSeeOther(redirectUrl+"?succeed=false");
				}
			}
			return r.redirectSeeOther(redirectUrl+"?succeed=true");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Submit form failure: " + uriInfo.getPath());
			return r.redirectSeeOther(redirectUrl+"?succeed=false");
		}
	}



	private void sendMessage(String function,String fqdn, SubStatus status, String uname) {
		if (function !=null){
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
					MessagingManager.TYPE.APP, function,
					"is marked "+status.toString(),
					uname);
		}
		if (fqdn !=null){
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
					MessagingManager.TYPE.SERVER, fqdn,
					"is marked "+status.toString(),
					uname);
		}
	}

	private void sendScheduleExtendedMessage(String batchId, String fqdn, String newScheduledDate, String uname) throws Exception {
		StringBuffer msg=new StringBuffer("scheduled date is extended to  "+newScheduledDate);
		TechrefreshVMDao vmDao=new TechrefreshVMDao();	
		if (batchId!=null){
			//get other vms from the same batch
			EntityResult re=vmDao.searchVM("batch_id=? and fqdn<>? and status<>? and status<>?", null,null, new Object[]
					{batchId,fqdn,TechrefreshStatus.Status.Techrefreshed.toString(),TechrefreshStatus.Status.Pending.toString()});
			if (re !=null && re.getResult()!=null && re.getTotalNum()>0){
				msg.append("other extended computes:");
				for (Entity e: re.getResult()){
					msg.append(e.get("fqdn"));
					msg.append(" ");
				}
			}
		}

		if (fqdn !=null){
			MessagingManager.getInstance().send(MessagingManager.CATEGORY.techrefresh,
					MessagingManager.TYPE.SERVER, fqdn,
					msg.toString(),
					uname);
		}
	}



}

