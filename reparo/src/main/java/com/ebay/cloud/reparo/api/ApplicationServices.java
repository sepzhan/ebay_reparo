package com.ebay.cloud.reparo.api;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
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

import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.ar.ARManager;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.helpers.ServiceHealth;
import com.ebay.cloud.reparo.helpers.VipHealth;
import com.ebay.cloud.reparo.index.AppmonIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.ServletUtils;



/**
 * CMS query
 */
@Path ("/applicationServices")

public class ApplicationServices
{
    /**
     * Return a list of all application services using the in-memory typeahead query index lookup of type app
     *
     * @param filter   Assets to filter on in ui (optional).
     * @param page   Optional page to display output: /dashboard/apps.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    @ApiOperation(value = "List application services", notes = "Returns all application services")
    public Response applications(
        @QueryParam("filter") String filter,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("applications",
            "app*", uriInfo, headers, request);
        r.setFilter(filter);

        String opage =  "/dashboard/apps.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager == null ||
                !indexManager.hasIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, opage);
            }
            
            EntityResult result = indexManager.find(r.getSource(), "app*", 999999, true);
            if (result != null) { 
                Entity e = new Entity("metrics", null, null);
                e.set("totalcount",  String.valueOf(result.getTotalNum()));
                e.set("cmpaas",  String.valueOf(result.countEntities(StateConstants.MANIFEST, "true")));
                e.set("production",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Production")));
                e.set("pre-prod",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Pre-Production")));
                e.set("qa",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "QA")));
                e.set("infrastructure",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Infrastructure")));
                e.set("sandbox",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Sandbox")));
                addMap(result, e, "managedBy", StateConstants.MANAGEDBY, false, false);
                
                if (StringUtils.isNotBlank(filter)) {
                    result = result.applyFilter(filter, false);
                    result.setMetadata(e);
                    r.setResult(result);
                } else {
                    result.setMetadata(e);
                    r.setResult(result);
                }
                
            }
            
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Server search failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * Return a list of all application services using the in-memory typeahead query index lookup of type app
     *
     * @param filter   Assets to filter on in ui (optional).
     * @param page   Optional page to display output: /dashboard/apps.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param response
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("clawapplications")
    @Produces("application/json")
    public Response clawApplications(
        @QueryParam("filter") String filter,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("applications",
            "app*", uriInfo, headers, request);
        r.setFilter(filter);

        String opage =  "/dashboard/compactionapps.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager == null ||
                !indexManager.hasIndex(r.getSource(), IndexManager.TYPEAHEAD_INDEX)) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("The search index is currently offline.");
                return r.finish(output, callback, opage);
            }
            if(StringUtils.isBlank(filter)){
            	filter = PaasContext.getProperty("windowscompaction.clawapplication.filter",
            			"managedby:=CLAW,classOfService:=Production,architecture:=v3");
            }

            EntityResult result = indexManager.find(r.getSource(), "app*", 999999, true);
            if (result != null) {
            	result = result.applyFilter(filter, false);
                Entity e = new Entity("metrics", null, null);
                e.set("totalcount",  String.valueOf(result.getTotalNum()));
                e.set("cmpaas",  String.valueOf(result.countEntities(StateConstants.MANIFEST, "true")));
                e.set("production",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Production")));
                e.set("pre-prod",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Pre-Production")));
                e.set("qa",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "QA")));
                e.set("infrastructure",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Infrastructure")));
                e.set("sandbox",  String.valueOf(result.countEntities(StateConstants.CLASS_OF_SERVICE, "Sandbox")));
                addMap(result, e, "managedBy", StateConstants.MANAGEDBY, false, false);

                result.setMetadata(e);
                r.setResult(result);
            }

            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Server search failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
*/

    /**
     * Retrieve the service metadata associated with a given application service.
     *
     * @param serviceid  The serviceid identifies the application service to search for service metadata (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/appservice.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("details/{serviceid}")
    @Produces("application/json")
    public Response applicationService(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("applicationService",
            serviceid, uriInfo, headers, request);

        String opage = "/dashboard/appservice.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                String label = EntityUtil.getLabel(result, null, true, null);
                if (JobUtil.isRollingCode(label)) {
                    app.set("coderolling", Boolean.toString(true));
                }
                stateApp.webTierInfo(app);
                ApplicationServices.appmonExtensions(r.getSource(), app);
                JobUtil.checkLocks(result);
                StateServerUtil.calculateCost(result);
                r.setResult(result);

                IndexManager indexManager = IndexManager.getInstance();
                if (indexManager != null) {
                    EntityResult mresult = indexManager.messages(r.getSource(), label);
                    if (mresult != null && mresult.getTotalNum() > 0) {
                        mresult = filterApps(mresult, app.get(StateConstants.CLASS_OF_SERVICE));
                        app.addChildren("messages", mresult.getResult());
                    }
                }
                r.setLabel(label);
                r.setParent(EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null));
                r.setParentId(app.get(StateConstants.ENVIRONMENT_ID));
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * Retrieve the health of a given application service.
     *
     * @param serviceid  The serviceid identifies the application service to calculate the health of (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/apphealth.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("health/{serviceid}")
    @Produces("application/json")
    public Response applicationHealth(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        final EntityResponse r = new EntityResponse("applicationHealth",
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/apphealth.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                final EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                final Entity app = result.getSingle();
                final String label = EntityUtil.getLabel(result, null, true, null);

                ExecutorService executor = PaasContext.newFixedThreadPool(4, 300000);
                List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
                Future<Void> cmsFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        stateApp.appTierInfo(app);
                        ApplicationServices.escalationExtensions(app);
                        ApplicationServices.appmonExtensions(r.getSource(), app);
                        stateApp.webTierInfo(app);
                        if (app.getChildren("webTiers") != null) {
                            for (Entity webTier : app.getChildren("webTiers")) {
                                VipHealth vhealth = new VipHealth(app, webTier);
                                vhealth.marshallHealth();
                            }
                        }
                        return null;
                    }
                });
                futuresList.add(cmsFuture);
                
                Future<Void> lockFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        if (JobUtil.isRollingCode(label)) {
                            app.set("coderolling", Boolean.toString(true));
                        }
                        JobUtil.checkLocks(result);
                        StateServerUtil.calculateCost(result);
                        return null;
                    }
                });
                futuresList.add(lockFuture);

                Future<Void> instancesFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        // Load instances, we need adminStatus from compute
                        EntityResult instances = stateApp.serviceInstances(app.getName());
                        ServiceHealth shealth = new ServiceHealth(app, instances, false);
                        shealth.marshallHealth();
                        return null;
                    }
                });
                futuresList.add(instancesFuture);

                try {
                    executor.shutdown();
                    // Wait until all threads are finish
                    executor.awaitTermination(300, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    executor.shutdownNow();
                }

                r.setResult(result);
                r.setLabel(label);
                r.setParent(EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null));
                r.setParentId(app.get(StateConstants.ENVIRONMENT_ID));
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }

    /**
     *  Decommission the app service. It includes deleting the instances and clearing out the odb data and if possible delete environment if no other appsvc exist
     *
     * @param serviceid  The serviceid identifies the application service to calculate the health of (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param reason    Reason for which the application service is being decommed
     * @param page   Optional page to display output: /dashboard/appservice.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("decommission/{serviceid}")
    @Produces("application/json")
    public Response decommission(
        @PathParam("serviceid") String serviceid,
        @QueryParam("reason") String reason,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("decommission",
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/appservice.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.notEmpty(reason, "Reason may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                String cos = app.get(StateConstants.CLASS_OF_SERVICE);
                Validate.isTrue((!("prod".equalsIgnoreCase(cos) ||
                    "Production".equalsIgnoreCase(cos) ||
                    "Secure".equalsIgnoreCase(cos)) ||
                    "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))),
                    "You cannot decommission a Production/Secure COS pool.");
                if (StateServerUtil.ASSETSTATUS.decommed.toString().equalsIgnoreCase(app.get(StateConstants.STATUS))) {
                    serviceid = URLDecoder.decode(serviceid, "UTF-8");
                    StateUpdate.setAppStatus(serviceid, StateServerUtil.ASSETSTATUS.sunset.toString(),
                            "_REPARO_ADMIN", "Moving the app to sunset");
                }
                JobUtil.checkLocks(result);
                r.setResult(result);

                String env = app.get(StateConstants.ENVIRONMENT_ID);
                String parent = EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null);
                String label = EntityUtil.getLabel(result, null, true, null);
                r.setParent(parent);
                r.setParentId(env);
                r.setLabel(label);
                String topology = StateServerUtil.extractTopology(app.get(StateConstants.TOPOLOGY));
                String envlbl = app.get(StateConstants.ENVIRONMENT);
                if (JobsManager.getInstance().isHealthy(r)) {
                    JobsManager.getInstance().decommissionApp(r, serviceid, label,
                        app.get(StateConstants.NUGGET), topology, cos,
                        env, envlbl, parent, app.get(StateConstants.SIZE),
                        app.get(StateConstants.ODB_ID),
                        app.get(StateConstants.CREATED), null, reason);
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * Prepare a view of the application service for migration.
     *
     * @param serviceid  The serviceid identifies the application service to search for service metadata (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/migrate.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("migrateraptorview/{serviceid}")
    @Produces("application/json")
    public Response migrateraptorview(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("migrateraptorview", serviceid, uriInfo, headers, request);
        String opage = "/dashboard/migrate.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                JobUtil.checkLocks(result);
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, null, true, null));
                r.setParent(EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null));
                r.setParentId(app.get(StateConstants.ENVIRONMENT_ID));
                EntityResult instances = stateApp.serviceInstances(serviceid.trim());
                // FIX THIS sambar - evaluate how many are already on Open Stratus...
                app.addChildren("instances", instances.getResult());
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
*/    
    /**
     * Add more servers(flexup) to the application service
     *
     * @param serviceid  The serviceid identifies the application service to search for service metadata (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/flexup.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("flexupview/{serviceid}")
    @Produces("application/json")
    public Response flexupview(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("flexupview", serviceid, uriInfo, headers, request);
        String opage = "/dashboard/flexup.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                r.setLabel(EntityUtil.getLabel(result, null, true, null));
                r.setParent(EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null));
                r.setParentId(app.get(StateConstants.ENVIRONMENT_ID));

                result = stateApp.serviceInstances(serviceid.trim());
                r.setResult(result);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
*/    
    /**
     * Initiate the flexup of the service.
     *
     * @param serviceid  The serviceid identifies the application service to search for service metadata (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param datacenters Name of datacenter where servers needs to be added
     * @param flexupcount Count of the servers that need to be flexedup in each datacenter
     * @param page   Optional page to display output: /dashboard/appservice.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @param isopenstratus Optional query parameter: isopenstratus
     * @param response Request parameter
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("flexup/{serviceid}")
    @Produces("application/json")
    public Response flexup(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("datacenters") String datacenters,
        @QueryParam("flexupcount") String flexupcount,
        @QueryParam("isopenstratus") String isopenstratus,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context HttpServletResponse response,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("flexup",
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/appservice.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, null, true, null));
                r.setParent(EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null));
                r.setParentId(app.get(StateConstants.ENVIRONMENT_ID));
                EntityResult instanceResult = stateApp.serviceInstances(serviceid.trim());
                String fqdn = "";
                if (instanceResult.getResult() != null && instanceResult.getTotalNum() > 0) {
                    Entity instance = instanceResult.getFirst();
                    fqdn = instance.get("fqdn");
                }
                LOG.DEBUG(this, "flexup source"+fqdn);
                if (JobsManager.getInstance().isHealthy(r)) {
                    String applbl = app.get(StateConstants.LABEL);
                    String envlbl = app.get(StateConstants.ENVIRONMENT_ID);

                    JobsManager.getInstance().flexup(r, serviceid, r.getLabel(), r.getParent(),
                    applbl, envlbl, datacenters, flexupcount,
                    app.get(JobConstants.CLASS_OF_SERVICE), fqdn, ServletUtils.parseBoolean(isopenstratus), null);
                    return r.redirectJob(output, callback, opage, true);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }
*/    
    
    /**
     * Mark the appservice as sunset and send email notification
     *
     * @param serviceid  The serviceid identifies the application service to move to sunset (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param reason Reason for which the app is being sunsetted
     * @param loggedinuser User for logging purposes
     * @param page   Optional page to display output: /dashboard/appservice.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Form parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("sunset")
    @Produces("application/json")
    public Response sunset(
        @FormParam("serviceid") final String serviceid,
        @FormParam("reason") final String reason,
        @FormParam("loggedinuser") final String loggedinuser,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("sunset",
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/appservice.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.notEmpty(reason, "sunset reason may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                String cos = app.get(StateConstants.CLASS_OF_SERVICE);
                Validate.isTrue((!("prod".equalsIgnoreCase(cos) ||
                    "Production".equalsIgnoreCase(cos) ||
                    "Secure".equalsIgnoreCase(cos)) ||
                    "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))),
                    "You cannot decommission a Production/Secure COS pool.");

                JobUtil.checkLocks(result);
                r.setResult(result);

                String parent = EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null);
                String env = app.get(StateConstants.ENVIRONMENT_ID);
                String label = EntityUtil.getLabel(result, null, true, null);
                r.setParent(parent);
                r.setParentId(env);
                r.setLabel(label);
                String envlbl = app.get(StateConstants.ENVIRONMENT);
                if (JobsManager.getInstance().isHealthy(r)) {
                    JobsManager.getInstance().sunsetApp(r, serviceid, label,
                        app.get(StateConstants.NUGGET), cos, env, envlbl, parent,
                        app.get(StateConstants.SIZE), app.get(StateConstants.ODB_ID), reason);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }

    /**
     * Mark in Use view
     *
     * @param serviceid  The serviceid identifies the application service to move out of sunset (i.e. %2FENV12345%2Fabc-app_ENV12345)x
     * @param page   Optional page to display output: /dashboard/markinuse.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("markinuseview/{serviceid}")
    @Produces("application/json")
    public Response markinuseview(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("markinuseview",
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/markinuse.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");
            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                ApplicationServices.escalationExtensions(app);
                JobUtil.checkLocks(result);
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, null, true, null));
                r.setParent(EntityUtil.getLabel(result, StateConstants.ENVIRONMENT, true, null));
                r.setParentId(app.get(StateConstants.ENVIRONMENT_ID));
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage);
        }
        return r.finish(output, callback, opage);
    }
    
    /**
     * Mark the appservice as In Use.
     *
     * @param serviceid  The serviceid identifies the application service to move to sunset (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param reason Reason for which the app is being sunsetted
     * @param userid User for logging purposes
     * @param loggedinuser User for logging purposes
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Form parameter: serviceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("markinuse")
    @Produces("application/json")
    public Response markinuse(
        @FormParam("serviceid") final String serviceid,
        @FormParam("reason") final String reason,
        @FormParam("userid") final String userid,
        @FormParam("loggedinuser") final String loggedinuser,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("markinuse",
            serviceid, uriInfo, headers, request);
        try {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");
            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.applicationService(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("App service '%s' doesn't exist in CMS", serviceid));
                Entity app = result.getSingle();
                JobUtil.checkLocks(result);
                StateUpdate.setAppStatus(app.get(StateConstants.ODB_ID), "prep", loggedinuser,
                    "Moving the app out of sunset");
                r.getStatus().setMessage("Successfully marked the service as In Use");
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(null, callback, null);
        }
        return r.finish(null, callback, null);
    }
    
    public static void escalationExtensions(Entity app) throws Exception {
        if (!app.contains("contact") && !app.contains("userid") && !app.contains("teamdl")) {
            ARManager.getInstance().contactDetailsAR(app);
        }
    }

    public static void appmonExtensions(final String source, Entity app) {
        IndexManager indexManager = IndexManager.getInstance();
        if (indexManager == null) {
            return;
        }
        AppmonIndex aindex = (AppmonIndex)indexManager.getIndex(source,
            IndexManager.APPMON_INDEX);
        if (aindex != null && aindex.getMap() != null) {
            Entity e = aindex.getMap().get(app.getName());
            if (e != null) {
                app.addChild(StateConstants.APPMON, e);
            }
        }
    }
    
    private static void addMap(final EntityResult result, final Entity metric, 
        String name, String attribute, boolean incEmpty, boolean split) {
        Map<String, Integer> map = result.getMap(attribute, incEmpty, split);
        if (map != null) {
            TreeSet<String> sorted = new TreeSet(map.keySet());
            for (String key : sorted) {
                Entity entity = new Entity(Entity.INDEX_SERVICE, name, metric.getName());
                entity.set("name", key);
                entity.set("count", String.valueOf(map.get(key)));
                metric.addChild(name, entity);
            }
        }
     }
    
    private static EntityResult filterApps(EntityResult mresult, final String cos) {
        EntityResult result = new EntityResult();
        if (StringUtils.isBlank(cos)) {
            return mresult;
        }
        final Pattern COS_REGEX = Pattern.compile("affects ([A-Z_a-z]*)");
        for (Entity e : mresult.getResult()) {
            String msg = e.get("message");
            Matcher u = COS_REGEX.matcher(msg);
            String msgcos = null;
            if (u.find()) {
                msgcos = u.group(1);
            }
            if (StringUtils.isNotBlank(msgcos) && cos.equalsIgnoreCase(msgcos)) {
                result.appendResult(e);
            }
        }
        return result;
    }
}

