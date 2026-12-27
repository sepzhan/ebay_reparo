package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.*;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.helpers.Capacity;
import com.ebay.cloud.reparo.helpers.SiteOverview;
import com.ebay.cloud.reparo.helpers.Usage;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
/**
 * Overview APIs
 */
@SwaggerDefinition(tags = @Tag(name = "Overview",
        description = "Dashboard overview data: API usage, current user info, fleet capacity and faulty-asset percentage."))
@Api(value = "/overview", tags = "Overview")
@Path ("/overview")
public class Overview {
    
    /**
     * Prepare content for the reparo overview page.
     *
     * @param page   Optional page to display output: /dashboard/index.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    public Response overview(
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("overview", null, uriInfo, headers, request);
        //String opage = "/dashboard/index.jsp";
        String opage = "/dashboard/notice.jsp";
        try {
	        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
	            opage = page;
	            if (!IndexManager.getInstance().hasIndex(r.getSource(),
	                    IndexManager.TYPEAHEAD_INDEX)) {
	                    r.getStatus().setStatusCode(PaasStatus.ERROR);
	                    r.getStatus().setMessage("The search index is currently offline.");
	                    return r.finish(output, callback, opage);
	            }
	            EntityResult result = new EntityResult();
	            Entity  e = new Entity("overview",null,null);
	            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
	            if (sindex != null) {
	                result.setIndexTime(sindex.getIndexTime());
	            }
	            
	            SiteOverview.indexOverview(r.getSource(), e, false);
	            SiteOverview.reportOverview(r.getSource(), e);
	            SiteOverview.ticketOverview(r.getSource(), e);
	            SiteOverview.lomOverview(r.getSource(), e);
	            SiteOverview.psuOverview(r.getSource(), e);
	            
	            
	            result.setResult(e);
	            r.setResult(result);
	        }                   
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Overview failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }
        
        return r.finish(output, callback, opage);
    }
    

    /**
     * Prepare content for the reparo resource usage page.
     *
     * @param filter   Usage filter: Compute | Resource | Account | Manufacturer
    * RR filter (optional)
     * @param page   Optional page to display output: /dashboard/usage.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param reservedResource Optional query parameter: reservedResource
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("usage")
    @Produces("application/json")
    public Response usage(
        @QueryParam("filter") String filter,
        @QueryParam("reservedResource") String reservedResource,
        @DefaultValue("1") @QueryParam("version") String version,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("usage", null, uriInfo, headers, request);
        r.setFilter(filter);
        String opage = "/dashboard/usage.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        
        try {
            
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, opage);
            }
            EntityResult result = new EntityResult();
            Entity  e = new Entity("usage", null, null);
            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }

            String name = filter;
            if ("Account".equals(filter)) {
                name = StateConstants.ACCOUNT_LABEL;
            } else if ("Manufacturer".equals(filter)) {
                name = StateConstants.MANUFACTURER;
            } else if ("Compute".equals(filter)) {
                name = StateConstants.COMPUTETYPE;
            } else if ("Resource".equals(filter)) {
                name = StateConstants.RESERVED_RESOURCE;
            }
            if ("Faulty".equals(filter)) {
                r.setFilter(reservedResource);
            }
            if (version.equals("1")){
                Usage.usageOverview(r.getSource(), e, name, reservedResource);
            } else{
                Usage.usageOverviewV2(r.getSource(), e, name);
            }
            result.setResult(e);
            r.setResult(result);            
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Usage failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }
        
        return r.finish(output, callback, opage);
    }
    
    
    /**
     * Get user-info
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
    @Path("user-info")
    @Produces("application/json")
    public Response userInfo(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
    	String user = (String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
    	String isAdmin = (String)request.getAttribute(LoginUtil.AUTH_ISADMIN); 
    	String isCore = (String)request.getAttribute(LoginUtil.AUTH_ISCORE); 
    	String isSu = (String)request.getAttribute(LoginUtil.AUTH_ISSU);
    	JsonObject jsonObject = new JsonObject();
        try {        	
        	jsonObject.addProperty("username", user);
        	jsonObject.addProperty("isadmin", isAdmin);
        	jsonObject.addProperty("iscore", isCore);
        	jsonObject.addProperty("issu", isSu);
        	jsonObject.addProperty("isskueditor", AuthManager.getInstance().isSKUEditor(user)+"");
            jsonObject.addProperty("isNseTeamUser", AuthManager.getInstance().isNseTeamUser(user));
        	String role = "Public";
        	if(StringUtils.equalsIgnoreCase(isSu, "true")) {
        		role = "SU";
        	}else if(StringUtils.equalsIgnoreCase(isAdmin, "true")) {
        		role = "Admin";
        	}else if(StringUtils.equalsIgnoreCase(isCore, "true")) {
        		role = "Core";
        	}
        	jsonObject.addProperty("userrole", role);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Get userInfo failure: " + e.getMessage());            
        }
        
        return Response.status(PaasStatus.OK).entity(jsonObject.toString()).build();
    }

    /**
     * Prepare content for the reparo resource capacity page.
     *
    * RR filter (optional)
     * @param page   Optional page to display output: /dashboard/capacity.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param reservedResource Optional query parameter: reservedResource
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("capacity")
    @Produces("application/json")
    public Response capacity(
        @QueryParam("reservedResource") String reservedResource,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("capacity", null, uriInfo, headers, request);
        r.setFilter(reservedResource);
        String opage = "/dashboard/capacity.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        
        try {
            
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, opage);
            }
            EntityResult result = new EntityResult();
            Entity  e = new Entity("capacity", null, null);
            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }

            Capacity.capacityOverview(r.getSource(), e, reservedResource);
            result.setResult(e);
            r.setResult(result);            
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Capacity failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }
        
        return r.finish(output, callback, opage);
    }
    
    
    /**
     * API to see the faulty percentage of stratus assets. This will be used by Linneaus.
     *
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("faultypercentage")
    @Produces("application/json")
    public Response faultypercentage(
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("faultypercentage", null, uriInfo, headers, request);
        JSONObject faulty = new JSONObject();
        try {   
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                faulty.element("error", "Faulty percentage not available currently. Please contact Reparo team.");
                return Response.ok(faulty.toString(), MediaType.APPLICATION_JSON).build();
            }
            EntityResult result = new EntityResult();
            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }
            faulty = SiteOverview.faultyPercentage(r.getSource());
        } catch (Exception e) {
            LOG.ERROR(this, e, "Faulty percentage failure: " + uriInfo.getPath());
            faulty.element("error", "Exception occured while calculating fault percentage. Please contact Reparo team.");
            return Response.ok(faulty.toString(), MediaType.APPLICATION_JSON).build();
            
        }
        return Response.ok(faulty.toString(), MediaType.APPLICATION_JSON).build();
        
    }

}

