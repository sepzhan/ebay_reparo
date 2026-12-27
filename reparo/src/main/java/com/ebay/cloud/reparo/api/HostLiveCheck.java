package com.ebay.cloud.reparo.api;


import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.NetRanger;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpStatus;
import org.codehaus.jettison.json.JSONArray;
import org.codehaus.jettison.json.JSONException;
import org.codehaus.jettison.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.*;
import org.jsoup.select.*;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.*;
import javax.ws.rs.core.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import io.swagger.annotations.Api;

/**
 * Check hosts for live status
 */
@SwaggerDefinition(tags = @Tag(name = "Host Live Check",
        description = "Bulk liveness check of hosts or rack locations, resolved through CMS."))
@Api(value = "/hostlivecheck", tags = "Host Live Check")
@Path("/hostlivecheck")
public class HostLiveCheck {
    private CMSManager m_cmsManager;

    private static final String NETRANGER_URI = PaasContext.getProperty("diagnostics.netranger.uri");
    private static final String NETRANGER_GUI = PaasContext.getProperty("diagnostics.netranger.gui");

    private enum HostType {
        FQDN, LABEL
    }

    public HostLiveCheck() {
        m_cmsManager = new CMSManager();
    }

    /**
     * Check hosts
     *
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @param body Request parameter
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("checkhosts")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces("application/json")
    public Response checkHosts(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo,
            String body
    ) {
        EntityResponse r = new EntityResponse("cmsGet", "checkhosts", uriInfo, headers, request);

        List<String> hosts = new ArrayList<>();
        List<String> rackLocations = new ArrayList<>();

        try {
            // Read JSON body from "hosts" key
            // Determines which hosts to check
            final JSONObject jo = new JSONObject(body);

            JSONArray hostsArray = new JSONArray();

            if (jo.has("hosts")) {
                hostsArray = jo.getJSONArray("hosts");
            }

            for (int i = 0; i < hostsArray.length(); i++) {
                hosts.add(hostsArray.getString(i));
            }

            JSONArray rackLocationsArray = new JSONArray();
            if (jo.has("racklocations")) {
                rackLocationsArray = jo.getJSONArray("racklocations");
            }

            for (int i = 0; i < rackLocationsArray.length(); i++) {
                rackLocations.add(rackLocationsArray.getString(i));
            }

        } catch (JSONException e) {
            LOG.ERROR(this, "JSONException: " + e);

            r.getStatus().setStatusCode(HttpStatus.SC_OK);
            return r.finish(output, callback, null);
        }

        output = "json";

        // Process hosts
        ExecutorService executor = PaasContext.newFixedThreadPool(48, 10000);
        List<Future<Void>> futuresList = new ArrayList<Future<Void>>();

        final List<Entity> hostsResult = new ArrayList<>();
        for (final String host : hosts) {
            Future<Void> processHostFuture = executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    processHosts(host, hostsResult);
                    return null;
                }
            });
            futuresList.add(processHostFuture);
        }

        // Process rack locations
        final List<Entity> racksResult = new ArrayList<>();
        for (final String rackLocation : rackLocations) {
            try {
                Future<Void> processRackLocationFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        processRackLocations(rackLocation, racksResult);
                        return null;
                    }
                });
                futuresList.add(processRackLocationFuture);
            } catch (Exception e) {
                LOG.WARN(this, "Issue getting assets for rack location " + rackLocation);
                LOG.ERROR(this, e, "Failure");
                r.getStatus().setStatusCode(HttpStatus.SC_OK);
                return r.finish(output, callback, null);
            }
        }

        try {
            executor.shutdown();
            // Wait until all threads are finish
            executor.awaitTermination(300, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            LOG.ERROR(this, e, "Interrupted Exception in HostLiveCheck");
        } finally {
            if (executor != null) {
                executor.shutdownNow();
            }
        }

        EntityResult entityResult = new EntityResult();

        if (hostsResult.size() != 0) {
            Entity hostEnt = new Entity(Entity.NETRANGER_SERVICE, "Host", "Host");
            hostEnt.addChildren("hosts", hostsResult);
            entityResult.appendResult(hostEnt);
        }

        if (racksResult.size() != 0) {
            Entity rackEnt = new Entity(Entity.C3_SERVICE, "Location", "Location");
            rackEnt.addChildren("locations", racksResult);
            entityResult.appendResult(rackEnt);
        }

        r.setResult(entityResult);
        r.getStatus().setStatusCode(HttpStatus.SC_OK);

        return r.finish(output, callback, null);
    }

    private void processRackLocations(String rackLocation, List<Entity> racksResult) throws Exception {
        List<Entity> nonStratusResult = new ArrayList<>();


        final EntityResult rack = StateServer.getInstance().rack(rackLocation, true, StateServer.SOURCE.DEFAULT);
        if (rack != null) {
            List<Entity> res = rack.getResult();

            for (Entity ent : res) {
                final String owner = ent.get("owner");

                // If it is a stratus rack
                if (StringUtils.equals(owner, "stratusrack") || StringUtils.equals(owner, "ironic")) {
                    addToStratusRack(racksResult, rackLocation);
                }
                // Otherwise, if it is non-stratus
                else {
                    List<Entity> racks = getAssetsFromNonStratusRack(rackLocation.trim());

                    if (racks != null) {
                        boolean nonstratus = true;
                        for (Entity asset : racks) {
                            // If labels are null, then it's actually probably a stratus rack
                            if (asset.get("label") == null) {
                                addToStratusRack(racksResult, rackLocation);
                                nonstratus = false;
                                break;
                            } else {
                                nonstratus = true;
                                processHosts(asset.get("label"), nonStratusResult);
                            }
                        }

                        // Adding non-stratus as children of the entity
                        if (nonstratus) {
                            Entity m_nonstratus = new Entity(Entity.C3_SERVICE, "Non-Stratus", "Non-Stratus");
                            m_nonstratus.set("location", rackLocation);
                            m_nonstratus.set("rack_type", "non-stratus");
                            m_nonstratus.addChildren("Host", nonStratusResult);
                            racksResult.add(m_nonstratus);
                        }
                    }
                }
            }
        }

    }

    private void processHosts(String label, List<Entity> hostsResult) {
        Entity result = searchNetRanger(label);
        processNetRangerEntity(result);

        hostsResult.add(result);
    }

    private void processNetRangerEntity(Entity result) {
        Map<String, List<Entity>> resultMap = result.getChildren();
        boolean servingTraffic = false;
        for (Map.Entry<String, List<Entity>> entry : resultMap.entrySet()) {
            for (Entity ent : entry.getValue()) {
                if (!StringUtils.equals(ent.get("message"), "No results found")) {
                    if (StringUtils.equals(ent.get("netranger_serving_traffic"), "true")) {
                        servingTraffic = true;
                    }
                }
            }
        }

        final String cmsStatus = getAssetStatusFromCMS(result.getName(), HostType.LABEL);
        result.set("assetStatus", cmsStatus);

        if (StringUtils.equals(cmsStatus, "live") || servingTraffic) {
            result.set("status", "live");
        } else {
            result.set("status", "inactive");
        }
    }

    private Entity searchNetRanger(String host) {
        final StringBuilder url = new StringBuilder();

        String netrangerProtocol = PaasContext.getProperty("netranger.base.protocol", "http://");
        String netrangerDomain = PaasContext.getProperty("netranger.base.domain", "phx4-nms-1.net.ebay.com");

        url.append(netrangerProtocol);
        url.append(netrangerDomain);

        url.append("/cgi-bin/netranger/nr-searchmenu.cgi?searchonly=no&custom=no&location=&name=&unit=bps&desc=");
        url.append(host).append("&searchbutton=Search");

        String html = "";
        try {
            html = NetworkUtil.perform(url.toString(), NetworkUtil.ODB_TIMEOUT);
        } catch (Exception nre) {
            LOG.DEBUG(this, "Netranger query failure: " + url.toString() +
                    " Error: " + nre.getMessage());
        }

        // Parse HTML
        Document doc = Jsoup.parse(html);
        Elements tables = doc.select("table");

        List<Entity> ports = new ArrayList<>();
        NetRanger nr = new NetRanger(null, null);
        Long threshold = 30L * 1024; // 30 Kb

        if (tables != null) {
            Elements tr = tables.get(1).select("tbody").select("tr");

            if (tr != null) {

                // If no results found
                if (tr.get(1).select("td").size() == 1) {
                    Entity m_server = new Entity(Entity.NETRANGER_SERVICE, "Port", "No results");

                    m_server.set("message", "No results found");
                    ports.add(m_server);
                } else {
                    for (int i = 1; i < tr.size(); i++) {
                        Elements cols = tr.get(i).select("td");

                        String portUrl = cols.get(2).select("a").attr("href");

                        String dev = portUrl.split("\\?")[1].split("&")[0];
                        String server = portUrl.split("/")[2];
                        String index = dev.substring(4);
                        String label = cols.get(1).text();
                        String port = cols.get(2).text();
                        String description = cols.get(3).text();
                        String vlan = cols.get(4).text();

                        Entity m_server = new Entity(Entity.NETRANGER_SERVICE, "Port", label);

                        String neturl = "http://" + server + NETRANGER_URI +
                                "&dev=" + index.replace('!', '_');

                        m_server.set("netranger_url",
                                "http://" + server + NETRANGER_GUI + "&dev=" + index);

                        m_server.set("label", label);
                        m_server.set("port", port);
                        m_server.set("description", description);
                        m_server.set("vlan", vlan);

                        final Long traffic = nr.getTrafficFromNetRanger(neturl);

                        m_server.set("message",
                                ((traffic < threshold) ?
                                        "Server appears OUT OF TRAFFIC [" :
                                        "Server is IN TRAFFIC [") +
                                        ConverterUtils.readableSize(traffic, true) + " in+out avg/10 min]");

                        m_server.set("netranger_serving_traffic",
                                (traffic < threshold ? "false" : "true"));

                        ports.add(m_server);
                    }
                }
            }
        }

        Entity m_server = new Entity(Entity.NETRANGER_SERVICE, "Result", host);
        m_server.addChildren("Ports", ports);

        return m_server;
    }

    private void addToStratusRack(List<Entity> stratusList, String rackLocation) throws Exception {
        Entity m_rack = new Entity(Entity.C3_SERVICE, "Locations", rackLocation);
        m_rack.set("location", rackLocation);
        m_rack.set("status", isStratusRackLive(rackLocation));
        m_rack.set("rack_type", "stratus");

        stratusList.add(m_rack);
    }

    private List<Entity> getAssetsFromNonStratusRack(String rackLocation) {
        StringBuilder queryStr = new StringBuilder();
        queryStr.append("Rack[@resourceId=\"");
        queryStr.append(rackLocation).append("\"]");
        queryStr.append(".assets[@assetType=\"Server\"]");

        try {
            List<Entity> assets = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");

            return assets;
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying assets for rack location: " + rackLocation);
        }

        return null;
    }

    private String isStratusRackLive(String rackLocation) throws Exception {
        EntityResult assets = StateServer.getInstance().assets(rackLocation.trim(), true, StateServer.SOURCE.DEFAULT);

        int used = assets.countEntities("state", "used");
        int bootstrapped = assets.countContains(StateConstants.FAULTDOMAIN);

        return used == 0 && bootstrapped == 0 ? "inactive" : "live";
    }

    private String getAssetStatusFromCMS(String host, HostType TYPE) {
        StringBuilder queryStr = new StringBuilder();

        if (TYPE == HostType.FQDN) {
            queryStr.append("NodeServer[@label=\"");
            queryStr.append(host).append("\"]");
        } else if (TYPE == HostType.LABEL) {
            queryStr.append("Asset[@label=\"");
            queryStr.append(host).append("\"]");
            queryStr.append(".asset!AssetServer.nodeServer");
        }

        try {
            List<Entity> nodeServer = m_cmsManager.getClient().search(queryStr.toString(), "resourceId");

            if (nodeServer != null && nodeServer.size() != 0) {
                return nodeServer.get(0).get("assetstatus");
            }
        } catch (Exception e) {
            LOG.WARN(this, e, "Failure querying Interfaces for Server: " + host);
        }

        return "n/a";
    }
}

