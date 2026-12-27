package com.ebay.cloud.reparo.api;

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

import com.ebay.cloud.reparo.api.data.ConfigureTORRequest;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.switchconfig.InvalidPayloadException;
import com.ebay.cloud.reparo.switchconfig.TORConfigPayloadUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
@SwaggerDefinition(tags = @Tag(name = "Network",
        description = "Network validation of an asset's switch/port configuration."))
@Api(value = "/network", tags = "Network")
@Path("/network")
public class Network {
	
	
//	/**
//	 * This API will configure the TORs of a given rack. This API is mainly intended to be called from TRACE.
//	 * It will
//	 * 	a. Add each of the listed TOR to Netdb
//	 * 	b. Add each of the listed TOR to Inventory
//	 * 	c. Configure cyclades for each of the TOR
//	 * 	d. Restart pollers
//	 * 	e. Validate configuration
//	 *
//	 * @param assetPayload
//	 * @param rackLocation
//	 * @param headers
//	 * @param request
//	 * @param uriInfo
//	 * @return the json status object
//	 */
//	@POST
//	@Path("/traceconfigure/{rackLocation}")
//	@Consumes({ MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML })
//    @Produces({ MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML })
//    public Response traceConfigureTOR(
//    	ConfigureTORRequest assetPayload,
//        @PathParam("rackLocation") final String rackLocation,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo){
//
//        EntityResponse r = new EntityResponse("configureTOR", rackLocation, uriInfo, headers, request);
//        r.setLabel(rackLocation);
//        if ("anonymous".equalsIgnoreCase(r.getUser())) {
//            r.setUser(PaasContext.getProperty("trace.auto.user", "trace_auto_user"));
//        }
//        String  rack = null;
//        try {
//            Validate.notEmpty(rackLocation, "rack location may not be empty");
//            rack = rackLocation;
//            if (!Validator.isRack(rackLocation)) {
//            	rack = Validator.getRack(rackLocation);
//            }
//
//            Validate.isTrue(Validator.isRack(rack), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//
//            if( !TORConfigPayloadUtils.validatePayload(assetPayload) ) {
//            	 r.getStatus().setStatusCode(PaasStatus.ERROR);
//                 r.getStatus().setMessage("Payload validation failed. Please check the payload and re-submit");
//            }
//            JobsManager.getInstance().configureTOR(r, assetPayload.getTraceTicketId(), assetPayload	, rack);
//
//        } catch (InvalidPayloadException e) {
//            LOG.ERROR(this, e, "Configure TORs failed: " + uriInfo.getPath());
//            return r.finish("json", null, null, e);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Configure TORs failed: " + uriInfo.getPath());
//            return r.finish("json", null, null, e);
//        }
//
//        return r.finish("json", null, null);
//
//	}

//	/**
//	 * This API will configure the TORs of a given rack.
//	 * It will
//	 * 	a. Add each of the listed TOR to Netdb
//	 * 	b. Add each of the listed TOR to Inventory
//	 * 	c. Configure cyclades for each of the TOR
//	 * 	d. Restart pollers
//	 * 	e. Validate configuration
//	 *
//	 * @param assetPayload
//	 * @param rackLocation
//	 * @param headers
//	 * @param request
//	 * @param uriInfo
//	 * @return the json status object
//	 */
//	@POST
//	@Path("/configure/{rack}")
//	public Response configureTOR(
//            @PathParam("rack") final String rack,
//            @FormParam("payload") String payload,
//            @FormParam("output") String output,
//            @FormParam("callback") String callback,
//    		@Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo){
//
//		EntityResponse r = new EntityResponse("configureTOR", rack, uriInfo, headers, request);
//	    r.setLabel(rack);
//
//        if ("anonymous".equalsIgnoreCase(r.getUser())) {
//            r.setUser(PaasContext.getProperty("trace.auto.user", "trace_auto_user"));
//        }
//	    try {
//	    	Validate.isTrue(payload != null, "Payload cannot be null; Please make sure the form is properly filled");
//            Validate.isTrue(Validator.isRack(rack), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Gson gson = new Gson();
//            ConfigureTORRequest torPayload = gson.fromJson(payload, ConfigureTORRequest.class);
//
//           if( !TORConfigPayloadUtils.validatePayload(torPayload) ) {
//            	 r.getStatus().setStatusCode(PaasStatus.ERROR);
//                 r.getStatus().setMessage("Payload validation failed. Please check the payload and re-submit");
//            }
//            JobsManager.getInstance().configureTOR(r, torPayload.getTraceTicketId(), torPayload	, rack);
//            return r.redirectJob(null, null, "/dashboard/rack.jsp", false);
//
//        } catch (InvalidPayloadException e) {
//            LOG.ERROR(this, e, "Configure TORs failed: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/tools/configureswitch.jsp", e);
//       } catch (Exception e) {
//            LOG.ERROR(this, e, "Configure TORs failed: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/tools/configureswitch.jsp", e);
//        }
//
//	}
	
	
    /**
     * Validate network detail for asset
     *
     * @param rackid Path parameter: rackid
    * @param assetid Path parameter: assetid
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
    @Path("validate/{rackid}/{assetid}")
    @Produces("application/json")
    public Response networkConfigValidate(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("networkConfigValidate", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().asset(rackid, assetid,
                        StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", assetid));
                Entity asset = result.getSingle();
                result = StateServer.getInstance().rack(rackid,
                        false, StateServer.SOURCE.DEFAULT);
                    Entity rack = result.getSingle();
                Assets.assetExtensions(r.getSource(), asset);
                FaultReport faultReport = new FaultReport(rack, asset,
                        null, 0, false, false, false);
                Entity networkConfig = faultReport.compareNetworkInfo();
                asset.addChild("networkConfig", networkConfig);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/assetnetworkvalidate.jsp");
    }
}

