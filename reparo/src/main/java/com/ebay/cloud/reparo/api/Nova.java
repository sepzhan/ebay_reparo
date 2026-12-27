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
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.LOG;

/**
 * Nova APIs.
 *
 */
@Path ("/nova")
public class Nova {
    /**
     * Reboot a KVM.
     *
     * @param region    The region to which the KVM belongs.
     * @param zone      The zone to which the KVM belongs.
     * @param serverid  The KVM server id.
     * @param ip        The IP of the VM being rebooted
     * @param output    Optional output type: json | html (default)
     * @param callback  The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	/*
    @GET
    @Path("rebootkvm/{region}/{zone}/{serverid}")
    @Produces("application/json")
    public Response rebootKVM(
        @PathParam("region") final String region,
        @PathParam("zone") final String zone,
        @PathParam("serverid") final String serverid,
        @QueryParam("ip") final String ip,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("rebootKVM", ip, uriInfo, headers, request);
        r.setLabel(ip);
        r.setParent(zone);

        try {
            Validate.notEmpty(zone, "zone may not be empty");
            Validate.notEmpty(region, "region may not be empty");
            Validate.notEmpty(serverid, "serverid may not be empty");
            Validate.notEmpty(ip, "ip may not be empty");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, null);
            }

            if (JobsManager.getInstance().isHealthy(r)) {
            	JobsManager.getInstance().rebootKVM(r, region, zone, serverid, ip);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }

            if (r.getId() == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Failure rebooting KVM [server id = " + serverid + ", ip = " + ip + "], please contact the reparo team " + PaasContext.getProperty("ctx.email"));
                return r.finish(output, callback, "/dashboard/asset.jsp");
            }
            return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to reboot KVM: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
    }
*/
}

