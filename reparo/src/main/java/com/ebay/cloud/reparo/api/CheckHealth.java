package com.ebay.cloud.reparo.api;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.kernel.presentation.config.ServeTrafficCfg;

import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;

/**
 * Health Check
 */
@Path ("/checkHealth")
public class CheckHealth {
    /**
     * Return "Traffic Enabled" or "DOWN" and corresponding 200/500 status for SLB.
     *
     * @response.representation.200.mediaType plain/text
     * @response.representation.200.doc Traffic Enabled
     * @response.representation.500.mediaType plain/text
     * @response.representation.500.doc DOWN
     * @return the json status object
     */
    @GET
    @Produces("text/plain")
    public Response checkHealth() {
        try {
            if (!ServeTrafficCfg.isTrafficEnabled()) {
                return Response.status(Status.SERVICE_UNAVAILABLE).entity("TrafficDisabled").build();
            } else {
                return Response.status(Status.OK).entity("TrafficEnabled").build();
            }
        } catch (Throwable e) {
        	//will it get here? need verify
        	LOG.ERROR(this, e,"error in check traffic flag");
        	//fall back to healthy check
        	try {
                if (!PaasContext.isHealthy()) {
                    return Response.status(Status.SERVICE_UNAVAILABLE).entity("TrafficDisabled").build();
                } else {
                    return Response.status(Status.OK).entity("TrafficEnabled").build();
                }
            } catch (Exception ex) {
                return Response.serverError().build();
            }
        }
    }
}

