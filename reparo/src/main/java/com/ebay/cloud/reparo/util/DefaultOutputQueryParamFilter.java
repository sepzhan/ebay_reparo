package com.ebay.cloud.reparo.util;

import com.sun.jersey.spi.container.ContainerRequest;
import com.sun.jersey.spi.container.ContainerRequestFilter;
import java.net.URI;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.MultivaluedMap;
import javax.ws.rs.core.Response;

/**
 * Ensures a default query parameter value for Jersey @QueryParam injection.
 *
 * Note: Servlet request wrappers (HttpServletRequest.getParameter overrides)
 * do not affect Jersey's @QueryParam resolution, because Jersey parses query
 * parameters from the request URI.
 */
public class DefaultOutputQueryParamFilter implements ContainerRequestFilter {

    private static final String CALLBACK_PARAM = "callback";
    private static final String OUTPUT_PARAM = "output";
    private static final String DEFAULT_OUTPUT = "json";

    private static final String MAF = "maf";
    private static final String INVENTORY_MANAGEMENT = "inventorymanagement";
    private static final String BMMaintenance = "bmmaintenancejob";

    @Override
    public ContainerRequest filter(ContainerRequest request) {
        if (request == null) {
            return null;
        }

        MultivaluedMap<String, String> params = request.getQueryParameters();
        if (params == null) {
            return request;
        }

        MediaType mediaType = request.getMediaType();
        boolean hasFormCallback = mediaType != null
            && MediaType.APPLICATION_FORM_URLENCODED_TYPE.isCompatible(mediaType)
            && request.getFormParameters().containsKey(CALLBACK_PARAM);
        if (params.containsKey(CALLBACK_PARAM) || hasFormCallback) {
            throw new WebApplicationException(Response.status(Response.Status.BAD_REQUEST)
                .type(MediaType.APPLICATION_JSON)
                .entity("{\"error\":\"JSONP callbacks are not supported\"}")
                .build());
        }

        String existing = params.getFirst(OUTPUT_PARAM);

        if (existing == null) {
            URI uri = request.getRequestUri();
            String path = uri == null ? "" : String.valueOf(uri.getPath());
            String pathLower = path.toLowerCase();

            // Do not force JSON default for MAF/InventoryManagement pages and APIs.
            // Those flows often expect HTML output when 'output' is not provided.
            boolean skipDefaulting = pathLower.contains(MAF) || pathLower.contains(INVENTORY_MANAGEMENT) || pathLower.contains(BMMaintenance);
            if (!skipDefaulting) {
                params.putSingle(OUTPUT_PARAM, DEFAULT_OUTPUT);
            }
        }

        return request;
    }
}
