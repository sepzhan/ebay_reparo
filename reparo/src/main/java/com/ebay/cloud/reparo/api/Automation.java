package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Automation
 */
@Path("/automation")
public class Automation {
	/**
	 * Initiate disk clean up
	 * 
	 * @param fqdn
	 *            The fqdn of the hypervisor
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	/*	
	@GET
	@Path("cleanupDisk/{fqdn}")
	@Produces("application/json")
	public Response cleanupDisk(
			@PathParam("fqdn") final String fqdn, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback, 
			@QueryParam("script") String script,
			@QueryParam("root") String root,
			@QueryParam("threshold") String threshold,
			@QueryParam("az") String az,
			@Context final HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context final UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("cleanupDisk", fqdn, uriInfo, headers, request);

        if (!r.hasPermission(request, true)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
		
		try {
    		Validate.notEmpty(fqdn, "fqdn may not be empty.");
    		Validate.notEmpty(az, "AZ may not be empty.");
    		
    		if (JobsManager.getInstance().isHealthy(r)) {
    			JobsManager.getInstance().cleanupDisk(r, fqdn, script, root, threshold, az);
    			return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
    		} else {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("Disk cleanup option is disabled because one of the underlying service is down.");
    		}
    	} catch (Exception e) {
    		LOG.ERROR(this, e, "Disk cleaup failure: " + uriInfo.getPath());
    		return r.finish(output, callback, "/dashboard/index.jsp", e);
    	}
    	return r.finish(output, callback, "/dashboard/index.jsp");
	}*/
}

