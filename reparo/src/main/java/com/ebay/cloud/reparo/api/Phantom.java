package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.FormParam;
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

import org.apache.commons.lang.StringUtils;
import org.jsoup.helper.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Phantom C3 Capacity and Remediation
 */
@Path ("/phantom")
public class Phantom {
	
	/**
	 * Phantom Status page, shows C3 capacity by availability zone
	 * @param page   		Optional page to display output: /dashboard/phantom/index.jsp (default)
     * @param output   		Optional output type: json | html (default)
     * @param callback   	The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param filter Optional query parameter: filter
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
	 */
	/*
    @GET
    @Path("/status")
    @Produces("application/json")
    public Response phantomStatus(
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("phantomStatus",
                null, uriInfo, headers, request);
        String opage = "/dashboard/phantom/index.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            r.setResult(PhantomManager.getInstance().getStatus(null));
        	r.getStatus().setStatusCode(PaasStatus.OK);
        	r.finish(output, callback, opage);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage,e);
        }

        return r.finish(output, callback, opage);
    }
*/

	/**
	 * Phantom Status for a single AZ page
	 * @param id   		    The AZ to retrieve for display and action
	 * @param page   		Optional page to display output: /dashboard/phantom/index.jsp (default)
     * @param output   		Optional output type: json | html (default)
     * @param callback   	The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param filter Optional query parameter: filter
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
	 */
	/*
    @GET
    @Path("/status/{id}")
    @Produces("application/json")
    public Response phantomStatusDetail(
        @PathParam("id") String id,
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("phantomStatusDetail", 
            id, uriInfo, headers, request);
        r.setLabel(id);

        String opage = "/dashboard/phantom/az.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(id, "AZ id may not be empty");
            EntityResult result = PhantomManager.getInstance().getStatus(id);
            if (result != null) {
                Entity entity = result.getSingle();
                if (entity != null) {
                    EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), "C3AZ" + id);
                    if (mresult != null && mresult.getTotalNum() > 0) {
                        entity.addChildren("messages", mresult.getResult());
                    }
                }
            }
            r.setResult(result);
        	r.getStatus().setStatusCode(PaasStatus.OK);
        	r.finish(output, callback, opage);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage,e);
        }

        return r.finish(output, callback, opage);
    }
*/
    /**
	 * Add Capacity
	 * @param hostgroup         The hostgroup name in foreman
	 * @param count   		    The number of hypervisors to be onboarded
	 * @param availabilityzone  The AZ to which hypervisors have to be onboarded
	 * @param cell  		    The cell to which hypervisors have to be onboarded
	 * @param vpc   		    The vpc name to which hypervisors have to be onboarded
	 * @param flavor   		    The flavor of hypervisor
	 * @param page   		Optional page to display output: /dashboard/phantom/index.jsp (default)
     * @param output   		Optional output type: json | html (default)
     * @param callback   	The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param sku Form parameter: sku
     * @param method Form parameter: method
     * @param assets Form parameter: assets
     * @param osprofile Form parameter: osprofile
     * @param profilever Form parameter: profilever
     * @param rack Form parameter: rack
     * @param hosts Form parameter: hosts
     * @param filter Optional query parameter: filter
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
	 */
	/*
    @POST
    @Path("/addcapacity")
    @Produces("application/json")
    public Response addCapacity(
    	@FormParam("count") String count,
    	@FormParam("availabilityzone") String availabilityzone,
    	@FormParam("cell") String cell,
    	@FormParam("vpc") String vpc,
    	@FormParam("flavor") String flavor,
    	@FormParam("sku") String sku,
    	@FormParam("method") String method,
    	@FormParam("assets") String assets,
    	@FormParam("osprofile") String osprofile,
    @FormParam("profilever") String profilever,
    	@FormParam("rack") String rack,
    	@FormParam("hosts") String hosts,
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("addCapacity",
            availabilityzone, uriInfo, headers, request);

        String opage = "/dashboard/phantom/Capadd.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        if (!r.hasPermission(request, false)) {
			return r.finish(output, callback, opage);
		}

        try {
        	EntityResult result = PhantomManager.getInstance().getStatus(availabilityzone);
        	String targetAssets = "";
        	if (result != null) {
        		StringBuilder sb = new StringBuilder();
        		if(!StringUtils.isBlank(assets)){
        			for (String id : assets.split("[\\s,]+")) {
    				    id = id.trim();

    				    if(!id.startsWith("ASSET00")){
    				    	continue;
    				    }
    				    if(sb.length() > 1){
    				    	sb.append(",");
    				    }
    				    sb.append(id);
            		}
        			targetAssets = sb.toString();
        		}

        		if(StringUtils.isBlank(method)){
               	 	method = PaasContext.getProperty("phantom.capadd.provisioning.default","IAAS");
        		}
        		if (StringUtils.isBlank(osprofile) || osprofile.equalsIgnoreCase("default")) {
        			osprofile = null;
        			profilever = null;
        		}
        	    if (JobsManager.getInstance().isHealthy(r)) {
                    JobsManager.getInstance().addcapacity(r, count, availabilityzone, cell, vpc, flavor, sku, method, targetAssets, rack, hosts, null, false, osprofile, profilever);
                    return r.redirectJob(output, callback, opage, false);
                }
        	}
        } catch (Exception e) {
            LOG.ERROR(this, e, "Cap-add failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage,e);
        }

        return r.finish(output, callback, opage);
    }
*/ 
//    /**
//	 * C3 Hypervisors Health Report
//	 * @param page   		Optional page to display output: /dashboard/phantom/hypervisorsreport.jsp (default)
//     * @param output   		Optional output type: json | html (default)
//     * @param callback   	The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//	 */
//    @GET
//    @Path("/hypervisorshealthreport")
//    @Produces("application/json")
//    public Response hypervisorsHealthReport(
//        @QueryParam("page") String page,
//        @QueryParam("filter") String filter,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("hypervisorsReport",
//                null, uriInfo, headers, request);
//        String opage = "/dashboard/phantom/hypervisorsreport.jsp";
//        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
//            opage = page;
//        }
//        try {
//            r.setResult(PhantomManager.getInstance().hypervisorsHealthReport());
//        	r.getStatus().setStatusCode(PaasStatus.OK);
//        	r.finish(output, callback, opage);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, opage,e);
//        }
//
//        return r.finish(output, callback, opage);
//    }
    
    public FaultReport.STATUS status(FaultReport report, String fqdn) {
    	String errors = PhantomManager.getInstance().hypervisorDiagnostics(fqdn);
    	if (errors != null) {
    		report.addFault(FaultReport.FAULT.C3ERROR, 
                    "c3_diagnostics", errors, "C3 health check returned the errors: " + errors);
            return FaultReport.STATUS.DOWN;
    	}
    	return FaultReport.STATUS.OK;
    }
}

