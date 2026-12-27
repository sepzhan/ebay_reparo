package com.ebay.cloud.reparo.api;

import java.util.HashMap;
import java.util.Map;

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

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.RackReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackProfile;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
/**
 * Diagnostics on an asset
 */
@SwaggerDefinition(tags = @Tag(name = "Diagnostics",
        description = "Run IPMI/BMC diagnostics against a single asset and return the results."))
@Api(value = "/diagnostics", tags = "Diagnostics")
@Path ("/diagnostics")
public class Diagnostics {

	/**
     * Perform diagnostics on an asset and return the details.
     *
     * @param rackid  The rack to perform the diagnostics against
     * @param assetid  The asset to perform the diagnostics against (i.e. ASSET00225212)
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
    @Path("{rackid}/{assetid}")
    @Produces("application/json")
    public Response assetDiagnostics(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("assetDiagnostics", assetid, uriInfo, headers, request);
        try {
            diagnostics(r, rackid, assetid);
        } catch (Exception e) {
            LOG.ERROR(this, e, "IPMI status failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/diagnostics.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/diagnostics.jsp");
    }

//    /**
//     * Perform diagnostics on the server specified (IP or FQDN) and return the details.
//     *
//     * @param id  The identifier of the asset: ASSETID, FQDN or IP address of the server.
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("{id}")
//    @Produces("application/json")
//    public Response diagnostics(
//        @PathParam("id") final String id,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("diagnostics", id, uriInfo, headers, request);
//        r.setLabel(id);
//        try {
//            Validate.notEmpty(id, "The id may not be empty.");
//
//            String rackid = null;
//            String assetid = null;
//            EntityResult sresult = IndexManager.getInstance().find(r.getSource(), id, 5, true);
//            if (sresult != null && sresult.getResult() != null) {
//                for (Entity s : sresult.getResult()) {
//                    if (s.contains(StateConstants.ASSETID) &&
//                        s.contains(StateConstants.RACKID)) {
//                        assetid = s.get(StateConstants.ASSETID);
//                        rackid = s.get(StateConstants.RACKID);
//                        break;
//                    }
//                }
//            }
//
//            if (StringUtils.isBlank(rackid) || StringUtils.isBlank(assetid)) {
//                r.getStatus().setStatusCode(PaasStatus.ERROR);
//                r.getStatus().setMessage("Asset not found for " + id);
//            } else {
//                diagnostics(r, rackid, assetid);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "IPMI status failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/diagnostics.jsp", e);
//        }
//        return r.finish(output, callback, "/dashboard/diagnostics.jsp");
//    }

    private void diagnostics(final EntityResponse r, final String rackid, 
        final String assetid) throws Exception
    {
        r.setLabel(assetid);
        r.setParent(rackid);

        Validate.notEmpty(rackid, "The rackid may not be empty.");
        Validate.notEmpty(assetid, "The assetid may not be empty.");
        Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
        Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
        if (StateServer.getInstance().isHealthy(r)) {
            int vmcount = Assets.loadAsset(r, rackid.trim(), assetid.trim(), false, false, true);
            EntityResult result = r.getResult();
            Entity asset = result.getSingle();
            if (asset == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Asset not found: " + rackid + "/" + assetid);
            } else {
                Entity rack = asset.getSingleChild("rack");
                Entity server = asset.getSingleChild("phy_server");

                FaultReport report = new FaultReport(rack, asset, server, vmcount, 
                    true, true, false);
                if (asset.contains("ticket")) {
                    report.addStatus("ticket", asset.get("ticket"));
                }
                
                report.run("diagnosticsAPI_"+r.getUser());
                asset.addChild("diagnostics", report.getStatus());
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        }
    }
}

