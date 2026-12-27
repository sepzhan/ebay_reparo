package com.ebay.cloud.reparo.api;

import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.powermanagement.PowerManagementDao;
import com.ebay.cloud.reparo.util.LOG;

@Path ("/powermanagement")
public class PowerManagement {
	
    /**
     * Return a list of all the warm-cache assets with unreachable LOMs post SITES resolution3 
     *
     * @param filter   Asset status to filter on from ui TechRefresh/Warmcache (optional).
     * @param page   Optional page to display output: /dashboard/patch/genericdashboard.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("unreachablelom")
    @Produces("application/json")
	public Response genericHosts(@QueryParam("filter") String filter, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("hosts", "hosts", uriInfo, headers, request);
		if (StringUtils.isBlank(filter)) {
			filter = "all";
		}
		r.setFilter(filter);

		String opage = "/dashboard/powermanagement/unreachablelom.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			PowerManagementDao pmdao =  new PowerManagementDao();
			List<Entity> assets = pmdao.unreachableLoms();
			Entity e = new Entity("metrics", null, null);
			e.set("unreachablelom", String.valueOf(assets.size()));

			EntityResult result = new EntityResult();
			if (StringUtils.equals(filter, "all")) {
				result.setResult(assets);
				result.setMetadata(e);
				r.setResult(result);
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
    
    /**
     * Return the list of all assets powered off by PowerManagementSharkJob 
     *
     * @param filter (optional).
     * @param page   Optional page to display
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("assetspoweredoff")
    @Produces("application/json")
	public Response poweredOffAssets(@QueryParam("filter") String filter, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
    	
		EntityResponse r = new EntityResponse("hosts", "hosts", uriInfo, headers, request);
		if (StringUtils.isBlank(filter)) {
			filter = "all";
		}
		r.setFilter(filter);

		String opage = "/dashboard/powermanagement/assetspoweredoff.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			PowerManagementDao pmdao =  new PowerManagementDao();
			List<Entity> assets = pmdao.assetsPoweredOff();
			Entity e = new Entity("metrics", null, null);
			e.set("offcount", String.valueOf(assets.size()));

			EntityResult result = new EntityResult();
			if (StringUtils.equals(filter, "all")) {
				result.setResult(assets);
				result.setMetadata(e);
				r.setResult(result);
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
}

