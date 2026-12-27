package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.DefaultValue;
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
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.db.Opsviews.OpsviewObject;
import com.ebay.cloud.reparo.helpers.OutageReport;
import com.ebay.cloud.reparo.index.AppmonIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.opsview.OpsviewManager;
import com.ebay.cloud.reparo.opsview.OpsviewMetadata;
import com.ebay.cloud.reparo.opsview.OpsviewModel;
import com.ebay.cloud.reparo.opsview.OpsviewMonitor;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.map.IMap;

/**
 * Opsview monitoring and management
 */
@Path ("/opsview")
public class Opsview {

    /**
     * Retrieve existing views and metrics.
     *
     * @param page   Optional page to display output: /opsview/index.jsp (default)
     * @param filter   Optional filter for display
     * @param label   Optional label for display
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
    @Path("lumos")
    @Produces("application/json")
    public Response opsview(
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("label") String label,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsview", 
                null, uriInfo, headers, request);
        r.setFilter(StringUtils.isBlank(filter) ? label : filter);
        String opage = "/opsview/index.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/opsview")) {
            opage = page;
        }

        try {
            if (OpsviewManager.getInstance().isHealthy(r)) {
                EntityResult result = OpsviewMonitor.getMonitors();
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                }
                result.setMetadata(OpsviewMetadata.getMetadata());
                r.setResult(result);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }

        return r.finish(output, callback, opage);
    }
*/

    /**
     * Retrieve details for a view.
     *
     * @param id  The ID associated with the view to retrieve
     * @param name  The name of the view to retrieve (ignored)
     * @param page   Optional page to display output: /opsview/view.jsp (default)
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
	/*
    @GET
    @Path("details/{id}/{name}")
    @Produces("application/json")
    public Response opsviewDetails(
        @PathParam("id") long id,
        @PathParam("name") String name,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsviewDetails", 
            name, uriInfo, headers, request);
        String opage = "/opsview/view.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/opsview")) {
            opage = page;
        }
        try {
            Validate.notEmpty(name, "Node name may not be empty");
            Validate.isTrue(id > 0, "id must be greater than zero");

            if (OpsviewManager.getInstance().isHealthy(r)) {
                Entity entity = OpsviewMonitor.getMonitor(id);
                if (entity == null) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("The view is not available for display.");
                } else {
                    EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), "VIEW" + entity.get("id"));
                    if (mresult != null && mresult.getTotalNum() > 0) {
                        entity.addChildren("messages", mresult.getResult());
                    }
                    EntityResult result = new EntityResult(entity);
                    result.setMetadata(OpsviewMetadata.getMetadata());
                    r.setResult(result);
                    r.getStatus().setStatusCode(PaasStatus.OK);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }

        return r.finish(output, callback, opage);
    }
*/
    /**
     * Refresh the ops model.
     *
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
	/*
    @GET
    @Path("refresh")
    @Produces("application/json")
    public Response opsviewRefresh(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsviewRefresh",
                null, uriInfo, headers, request);
        try {
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/opsview/index.jsp");
            }

            if (OpsviewManager.getInstance().isHealthy(r)) {
                OpsviewModel.reloadModel();
                OpsviewMonitor.forceMonitor();
                return r.redirect("/opsview/lumos", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/opsview/index.jsp", e);
        }

        return r.finish(output, callback, "/opsview/index.jsp");
    }
*/
    /**
     * Add a new view.
     *
     * @param name  The name of the view being monitored (must be unique)
     * @param type  The type of the view being monitored: Container | ApplicationService | ResourceGroup
     * @param subtype   The subtype of the view: GenericApp | RaptorApp etc.
     * @param category   The category of the view: Infrastructure | C3 etc.
     * @param isroot    Should the view be displayed on the root console?
     * @param ismonitored   Is the service being monitored?
     * @param serviceid     (optional)The applicationService id or resource group id bf the view.
     * @param links     (optional)One or more links/dependencies (via ID)
     * @param email   (optional)Team or user email notification contats on alerts.
     * @param serviceurl   (optional)Service URL for the L2/L3 health service.
     * @param description   (optional)A description of the view.
     * @param data   (optional)JSON argument data.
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
	/*
    @POST
    @Path("add")
    @Produces("application/json")
    public Response opsviewAdd(
        @FormParam("name") String name,
        @FormParam("type") String type,
        @FormParam("subtype") String subtype,
        @FormParam("category") String category,
        @DefaultValue("false") @FormParam("isroot") boolean isroot,
        @DefaultValue("false") @FormParam("ismonitored") boolean ismonitored,
        @FormParam("serviceid") String serviceid,
        @FormParam("links") List<String> links,
        @FormParam("email") String email,
        @FormParam("serviceurl") String serviceurl,
        @FormParam("description") String description,
        @FormParam("data") String data,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsviewAdd",
                name, uriInfo, headers, request);
        try {
            Validate.notEmpty(name, "Node name may not be empty");
            Validate.isTrue(OpsviewUtil.isType(type), "Node type is not valid, must be one of: " +
                StringUtils.join(OpsviewUtil.TYPES.values(), ", "));
            Validate.isTrue(OpsviewUtil.isSubtype(subtype), "Node subtype is not valid, must be one of: " +
                StringUtils.join(OpsviewUtil.SUBTYPES.values(), ", "));
            Validate.isTrue(OpsviewUtil.isCategory(category), "Node category is not valid, must be one of: " +
                StringUtils.join(OpsviewUtil.CATEGORIES.values(), ", "));

            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/opsview/index.jsp");
            }
            if (OpsviewManager.getInstance().isHealthy(r)) {
                OpsviewObject opsview = new OpsviewObject(0, null, isroot, ismonitored,
                    name, description, r.getUser(), email, serviceurl, type, subtype,
                    category, serviceid, data);
                if (!OpsviewModel.addNode(opsview)) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Creation of view failed");
                } else {
                    r.getStatus().setMessage("Creation of view succeeded");

                    if (links != null) {
                        // Force reload/refresh so the ID can be retrieved.
                        OpsviewModel.reloadModel();
                        String id = OpsviewModel.getId(name);
                        if (id == null) {
                            r.getStatus().setStatusCode(PaasStatus.ERROR);
                            r.getStatus().setMessage("Created view, but failed updating dependencies");
                        } else {
                            for (String link : links) {
                                try {
                                    OpsviewModel.addLink(Long.parseLong(id), Long.parseLong(link));
                                } catch (Exception le) {
                                    LOG.ERROR(this, le, "Failure updating dependencies: " +
                                        name + " / " + id + " -> " + link);
                                }
                            }
                        }
                    }
                    // Force a refresh of all views
                    OpsviewModel.reloadModel();
                }

                return r.redirect("/opsview/lumos", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/opsview/index.jsp", e);
        }

        return r.finish(output, callback, "/opsview/index.jsp");
    }
*/
    /**
     * Update a view.
     *
     * @param id  The ID associated with the view being updated
     * @param name  The name of the view being updated
     * @param type  The type of the view being monitored: Container | ApplicationService | ResourceGroup
     * @param subtype   The subtype of the view: GenericApp | RaptorApp etc.
     * @param category   The category of the view: Infrastructure | C3 etc.
     * @param isroot    Should the view be displayed on the root console?
     * @param ismonitored   Is the service being monitored?
     * @param serviceid     (optional)The applicationService id or resource group id bf the view.
     * @param links     (optional)One or more links/dependencies (via ID)
     * @param email   (optional)Team or user email notification contats on alerts.
     * @param serviceurl   (optional)Link to the L2/L3 service health console.
     * @param description   (optional)A description of the view.
     * @param data   (optional)JSON argument data.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param viewname Form parameter: viewname
     * @param dependencies Form parameter: dependencies
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	/*
    @POST
    @Path("update/{id}/{name}")
    @Produces("application/json")
    public Response opsviewAdd(
        @PathParam("id") long id,
        @PathParam("name") String name,
        @FormParam("type") String type,
        @FormParam("subtype") String subtype,
        @FormParam("category") String category,
        @DefaultValue("false") @FormParam("isroot") boolean isroot,
        @DefaultValue("false") @FormParam("ismonitored") boolean ismonitored,
        @FormParam("serviceid") String serviceid,
        @FormParam("viewname") String viewname,
        @FormParam("dependencies") String dependencies,
        @FormParam("email") String email,
        @FormParam("serviceurl") String serviceurl,
        @FormParam("description") String description,
        @FormParam("data") String data,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsviewUpdate",
            name, uriInfo, headers, request);
        try {
            Validate.notEmpty(name, "Node name may not be empty");
            Validate.isTrue(id > 0, "id must be greater than zero");
            Validate.isTrue(OpsviewUtil.isType(type), "Node type is not valid, must be one of: " +
                StringUtils.join(OpsviewUtil.TYPES.values(), ", "));
            Validate.isTrue(OpsviewUtil.isSubtype(subtype), "Node subtype is not valid, must be one of: " +
                StringUtils.join(OpsviewUtil.SUBTYPES.values(), ", "));
            Validate.isTrue(OpsviewUtil.isCategory(category), "Node category is not valid, must be one of: " +
                StringUtils.join(OpsviewUtil.CATEGORIES.values(), ", "));

            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/opsview/index.jsp");
            }
            name = StringUtils.isBlank(viewname) ? name : viewname;
            List<String> links = new ArrayList<String>();
            if (StringUtils.isNotBlank(dependencies)) {
                String[] tempDepenedencies = dependencies.split(",");
                for (String dependency : tempDepenedencies) {
                    links.add(dependency);
                }
            }

            if (OpsviewManager.getInstance().isHealthy(r)) {
                OpsviewObject opsview = new OpsviewObject(id, null, isroot, ismonitored,
                    name, description, r.getUser(), email, serviceurl, type, subtype,
                    category, serviceid, data);
                if (!OpsviewModel.updateNode(opsview, links)) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Update of view failed");
                } else {
                    r.getStatus().setMessage("Update of view succeeded");
                }

                // Force a refresh of all views
                OpsviewModel.reloadModel();
                return r.redirect("/opsview/lumos", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/opsview/index.jsp", e);
        }

        return r.finish(output, callback, "/opsview/index.jsp");
    }
*/
    /**
     * Enable/disable monitoring of a view.
     *
     * @param id  The ID associated with the view being updated
     * @param name  The name of the view being updated
     * @param enable  Enable or disable monitoring for the node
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
	/*
    @GET
    @Path("monitoring/{id}/{name}")
    @Produces("application/json")
    public Response opsviewMonitoring(
        @PathParam("id") long id,
        @PathParam("name") String name,
        @DefaultValue("true") @QueryParam("enable") boolean enable,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsviewMonitoring",
            name, uriInfo, headers, request);
        try {
            Validate.notEmpty(name, "Node name may not be empty");
            Validate.isTrue(id > 0, "id must be greater than zero");

            if (OpsviewManager.getInstance().isHealthy(r)) {
                r.getStatus().setStatusCode(PaasStatus.OK);
                if (!OpsviewModel.monitorNode(name, id, enable)) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Monitoring status change failed");
                } else {
                    r.getStatus().setMessage("Monitor status changed");
                }

                // Force a refresh of all views
                OpsviewModel.reloadModel();
                return r.redirect("/opsview/lumos", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/opsview/index.jsp", e);
        }

        return r.finish(output, callback, "/opsview/index.jsp");
    }
*/
    /**
     * Delete a view.
     *
     * @param id  The ID associated with the view being removed
     * @param name  The name of the view being removed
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
	/*
    @GET
    @Path("delete/{id}/{name}")
    @Produces("application/json")
    public Response opsviewDelete(
        @PathParam("id") long id,
        @PathParam("name") String name,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("opsviewDelete",
                name, uriInfo, headers, request);
        try {
            Validate.notEmpty(name, "Node name may not be empty");
            Validate.isTrue(id > 0, "id must be greater than zero");

            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/opsview/index.jsp");
            }

            if (OpsviewManager.getInstance().isHealthy(r)) {
                r.getStatus().setStatusCode(PaasStatus.OK);
                if (!OpsviewModel.deleteNode(name, id)) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Deletion of view failed");
                } else {
                    r.getStatus().setMessage("Deletion of view succeeded");
                }

                // Force a refresh of all views
                OpsviewModel.reloadModel();
                return r.redirect("/opsview/lumos", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/opsview/index.jsp", e);
        }

        return r.finish(output, callback, "/opsview/index.jsp");
    }
*/
    /**
     * Retrieve all applicaiton monitoring data from the appmon index.
     *
     * @param page   Optional page to display output: /opsview/appmon.jsp (default)
     * @param filter   Assets to filter on in ui (optional).
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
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
    @Path("appmon")
    @Produces("application/json")
    public Response appmon(
        @QueryParam("page") String page,
        @QueryParam("filter") String filter,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("appmon", null, uriInfo, headers, request);
        r.setFilter(filter);
        String opage = "/opsview/appmon.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/opsview")) {
            opage = page;
        }
        try {
            if (!IndexManager.getInstance().hasIndex(r.getSource(), IndexManager.APPMON_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The application monitoring index is currently offline.");
                return r.finish(output, callback, opage);
            }
            AppmonIndex aindex = (AppmonIndex)IndexManager.getInstance().getIndex(r.getSource(), IndexManager.APPMON_INDEX);
            if (aindex != null && aindex.getMap() != null) {
                EntityResult result = new EntityResult(new ArrayList<Entity>(aindex.getMap().values()));
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                }
                result.setIndexTime(aindex.getIndexTime());
                result.setMetadata(OpsviewMetadata.getMetadata());
                r.setResult(result);
            }

            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from discovery index: " + 
                uriInfo.getPath());
            return r.finish(output, callback, opage);
        }

        return r.finish(output, callback, opage);
    }
*/    
    /**
     * Retrieve all apps that are currently rolling code.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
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
    @Path("coderoll")
    @Produces("application/json")
    public Response coderoll(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("coderoll", null, uriInfo, headers, request);
        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_WSM_ALERTS);
            if (model == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The code roll monitoring cache is currently offline.");
                return r.finish(output, callback, "/opsview/coderoll.jsp");
            }

            List<Entity> wsmList = new ArrayList<Entity>();
            for (Object o : model.values()) {
                Entity e = (Entity)o;
                wsmList.add(e);
            }
            EntityResult result = addMap(wsmList);
            result.setMetadata(OpsviewMetadata.getMetadata());
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure reading entities from discovery index: " +
                uriInfo.getPath());
            return r.finish(output, callback, "/opsview/coderoll.jsp");
        }

        return r.finish(output, callback, "/opsview/coderoll.jsp");
    }
*/
    /**
     * Generate outage report details for all outages.
     *
     * @param view  The view to filter on (optional)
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
	/*
    @GET
    @Path("outagereport")
    @Produces("application/json")
    public Response outageReport(
        @QueryParam("view") String view,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("outageReport", null, uriInfo, headers, request);
        try {
            OutageReport report = new OutageReport(r.getSource(), view);
            report.buildReport();
            EntityResult result = new EntityResult(report.getReport());
            result.setMetadata(OpsviewMetadata.getMetadata());
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Outage report failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/opsview/outagereport.jsp", e);
        }
        return r.finish(output, callback, "/opsview/outagereport.jsp");
    }
*/
    /*
    private EntityResult addMap(List<Entity> entities) {
        List<Entity> list = new ArrayList<Entity>();
        Map<String, Entity> appMap= new HashMap<String, Entity>();
        for (Entity e : entities) {
            if (!e.contains(StateConstants.APPSERVICE)) {
                continue;
            }
            Entity obj = (Entity)appMap.get(e.get(StateConstants.APPSERVICE));
            if (obj ==  null) {
                obj = new Entity(Entity.WSM_MSG, "ApplicationService", 
                    e.get(StateConstants.APPSERVICE));
                obj.addChild("appChild", e);
                appMap.put(e.get(StateConstants.APPSERVICE), obj);
                list.add(obj);
            } else {
                obj.addChild("appChild", e);
                appMap.put(e.get(StateConstants.APPSERVICE), obj);              
            }
        }
        return new EntityResult(list);
    }
*/
}

