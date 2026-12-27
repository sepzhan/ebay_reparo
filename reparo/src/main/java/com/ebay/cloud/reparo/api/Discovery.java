package com.ebay.cloud.reparo.api;

import java.io.File;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.lang.StringBuffer;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.DefaultValue;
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
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.helpers.SiteOverview;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.SearchIndex;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;

/**
 * Discovery APIs
 */
@Path ("/discovery")
public class Discovery {
    
    /**
     * Prepare content for the reparo discovery page.
     *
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
	/*
    @GET
    @Produces("application/json")
    public Response discovery(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("discovery", null, uriInfo, headers, request);
        
        try {
            
            if (!IndexManager.getInstance().hasIndex(r.getSource(),
                IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, "/dashboard/discovery.jsp");
            }
            EntityResult result = new EntityResult();
            Entity  e = new Entity("discovery",null,null);
            SearchIndex sindex = (SearchIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null) {
                result.setIndexTime(sindex.getIndexTime());
            }

            SiteOverview.indexOverview(r.getSource(), e, true);
            populateDiscoveryIndex(r.getSource(), e);

            result.setResult(e);
            r.setResult(result);            
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Alerts failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/discovery.jsp");
        }
        
        return r.finish(output, callback, "/dashboard/discovery.jsp");
    }
*/

	/*
    private void populateDiscoveryIndex(final String source, Entity discovery) {
    	DiscoveryIndex sindex = (DiscoveryIndex) IndexManager.getInstance().getIndex(source, IndexManager.DISCOVERY_INDEX);
    	if (sindex == null || sindex.getList() == null) {
            return;
        }

    	int totalServers = 0;
    	int totalServersWithAgent = 0;
    	int totalServersWithAgentPercent = 0;
    	int totalServersReportingOS = 0;
    	int totalServersReportingOSPercent = 0;
    	Map<String, Integer> osMap = new HashMap<String, Integer>();
    	
    	int totalVMs = 0;
    	int totalVMsWithAgent = 0;
    	int totalVMsWithAgentPercent = 0;
    	int totalVMsReportingOS = 0;
    	int totalVMsReportingOSPercent = 0;
    	Map<String, Integer> vmMap = new HashMap<String, Integer>();

        for (Entity e : sindex.getList()) {
            if (IndexManager.SERVER.equals(e.getType())) {
                totalServers++;
                if (FaultReport.STATUS.OK.toString().equals(e.get(StateConstants.AGENTSTATUS)) || 
                    FaultReport.STATUS.WARNING.toString().equals(e.get(StateConstants.AGENTSTATUS))) {
                    totalServersWithAgent++;
                }
                String os = e.get(StateConstants.OSVERSION);
                if ("Unknown".equalsIgnoreCase(os) && !StringUtils.isBlank(os)) {
                    totalServersReportingOS++;
                    SiteOverview.incrMap(osMap, os);
                }
            } else if (IndexManager.VM.equals(e.getType())) {
                totalVMs++;
                if (FaultReport.STATUS.OK.toString().equals(e.get(StateConstants.AGENTSTATUS)) || 
                    FaultReport.STATUS.WARNING.toString().equals(e.get(StateConstants.AGENTSTATUS))) {
                    totalVMsWithAgent++;
                }
                String os = e.get(StateConstants.OSVERSION);
                if ("Unknown".equalsIgnoreCase(os) && !StringUtils.isBlank(os)) {
                    totalVMsReportingOS++;
                    SiteOverview.incrMap(vmMap, os);
                }
            }
        }

        if (totalServers > 0) {
            totalServersWithAgentPercent = Math.round((((float)totalServersWithAgent) / (float)totalServers) * 100);
            totalServersReportingOSPercent = Math.round(((float)totalServersReportingOS / (float)totalServers) * 100);
        }
            
        if (totalVMs > 0) {
            totalVMsWithAgentPercent = Math.round(((float)totalVMsWithAgent / (float)totalVMs) * 100);
            totalVMsReportingOSPercent = Math.round(((float)totalVMsReportingOS / (float)totalVMs) * 100);
    	}

        discovery.set("totalDiscoveredServers", String.valueOf(totalServers));
        discovery.set("totalServersWithAgent", String.valueOf(totalServersWithAgent));
        discovery.set("totalServersReportingOS", String.valueOf(totalServersReportingOS));
        discovery.set("totalServerUniqueOS", String.valueOf(osMap.size()));
        discovery.set("totalServersWithAgentPercent", String.valueOf(totalServersWithAgentPercent));
        discovery.set("totalServersReportingOSPercent", String.valueOf(totalServersReportingOSPercent));
        
        discovery.set("totalDiscoveredVMs", String.valueOf(totalVMs));
        discovery.set("totalVMsWithAgent", String.valueOf(totalVMsWithAgent));
        discovery.set("totalVMsReportingOS", String.valueOf(totalVMsReportingOS));
        discovery.set("totalVMUniqueOS", String.valueOf(vmMap.size()));
        discovery.set("totalVMsWithAgentPercent", String.valueOf(totalVMsWithAgentPercent));
        discovery.set("totalVMsReportingOSPercent", String.valueOf(totalVMsReportingOSPercent));
    
        SiteOverview.addMap(discovery, osMap, "serverosmap", totalServersReportingOS, false);
        SiteOverview.addMap(discovery, vmMap, "vmosmap", totalVMsReportingOS, false);
    }
*/
}

