package com.ebay.cloud.reparo.api;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.List;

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
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.Service;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lbms.LbmsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.Architecture;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateSearch;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.SherlockHealth;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

/**
 * CMS query
 */
@SwaggerDefinition(tags = @Tag(name = "Service Instances",
        description = "Service instances and VMs: instance details, admin status, reboot/reset/flex-down/delete of VMs, Windows distribution/compaction and LB membership."))
@Api(value = "/serviceInstances", tags = "Service Instances")
@Path ("/serviceInstances")
public class ServiceInstances {

    private static final int MAX_LIMIT = PaasContext.getIntProperty("statehub.limit.max",200);

    /**
     * List service instances (nodes) for a given application service.
     *
        * @param serviceid  The serviceid identifies the application service to search for service instances (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/instances.jsp (default)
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
    @GET
    @Path("{serviceid}")
    @Produces("application/json")
    public Response serviceInstances(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("serviceInstances", 
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/instances.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try
        {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");
            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                r.setResult(stateApp.serviceInstances(serviceid.trim()));
                computeHealth(r.getResult());
                ServiceInstances.assetExtensions(r.getSource(), r.getResult());
                EntityResult result = r.getResult();
                if (result != null && result.getTotalNum() > 0) {
                    Entity instance = result.getFirst();
                    if (instance != null) {
                        r.setLabel(instance.get(StateConstants.APPSERVICE));
                        if (StringUtils.isBlank(r.getLabel())) {
                            r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                        }
                        r.setParent(instance.get(StateConstants.ENVIRONMENT));
                        r.setParentId(instance.get(StateConstants.ENVIRONMENT_ID));
                    }
                }
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * List service instances (nodes) for a given application service along with details of compaction.
     *
        * @param serviceid  The serviceid identifies the application service to search for service instances (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/instances.jsp (default)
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
    @GET
    @Path("windowsdistribution/{serviceid}")
    @Produces("application/json")
    public Response windowsDistribution(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("serviceInstances",
            serviceid, uriInfo, headers, request);
        String opage = "/dashboard/compactiontargets.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try
        {
            Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");
            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                r.setResult(stateApp.serviceInstances(serviceid.trim()));
                computeHealth(r.getResult());
                ServiceInstances.assetExtensions(r.getSource(), r.getResult());
                EntityResult result = r.getResult();
                if (result != null && result.getTotalNum() > 0) {
                    Entity instance = result.getFirst();
                    if (instance != null) {
                        r.setLabel(instance.get(StateConstants.APPSERVICE));
                        if (StringUtils.isBlank(r.getLabel())) {
                            r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                        }
                        r.setParent(instance.get(StateConstants.ENVIRONMENT));
                        r.setParentId(instance.get(StateConstants.ENVIRONMENT_ID));
                    }
                }

                for(Entity entity: result.getResult()){
                	EntityResult hypervisorResult = IndexManager.getInstance().findVmsOnHypervisor(entity.get("serviceInstanceBMNodeServer"));
                	if(hypervisorResult != null && hypervisorResult.getTotalNum() > 0){
                		List<Entity> vmServers = hypervisorResult.getResult();
                		int count = 0;
                		if (vmServers != null && vmServers.size() >= 0) {
                			for (Entity vmServer : vmServers) {
                				String osProfile = vmServer.get(StateConstants.OSPROFILE);
                				if(StringUtils.isNotBlank(osProfile) && StringUtils.containsIgnoreCase(osProfile, "win2k")){
                					count++;
                				}
                			}
                            LOG.DEBUG(null,serviceid+": "+"Count of windows vms: "+count);
                			entity.set("windowsCount", Integer.toString(count));
                		} else {
                			entity.set("windowsCount","n/a");
                		}

                	} else {
                		entity.set("windowsCount","n/a");
                	}
                }

                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }

    /**
     * List service instances (nodes) for a given application service along with details of compaction.
     *
        * @param serviceid  The serviceid identifies the application service to search for service instances (i.e. %2FENV12345%2Fabc-app_ENV12345)
     * @param page   Optional page to display output: /dashboard/instances.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param instances Path parameter: instances
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("windowscompaction/{serviceid}/{instances}")
    @Produces("application/json")
    public Response compactServiceInstances(
		@PathParam("serviceid") final String serviceid,
        @PathParam("instances") final String instances,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
		@Context HttpServletRequest request,
		@Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("serviceInstances",
        		instances, uriInfo, headers, request);
        String opage = "/dashboard/compactiontargets.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        if (!r.hasPermission(request, true)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
 		}

 		if (!PaasContext.getBooleanProperty("windows.compaction.enable", false)){
 			return r.finish(output, callback, "/dashboard/index.jsp");
 		}
        try
        {
			Validate.notEmpty(serviceid, "serviceid may not be empty");
            Validate.notEmpty(instances, "instances may not be empty");
			Validate.isTrue(Validator.isAppService(serviceid), "The application service is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345)");
            if (StateServer.getInstance().isHealthy(r)) {
                //Call CLAW here to compact these instances

            	String[] tokens = instances.split(",");
            	StringBuilder sb = new StringBuilder();
            	int maxjobs = PaasContext.getIntProperty("windows.compaction.maxvmsperjob", 10);
            	int count = 0;
            	for(String instance: tokens){
            		LOG.INFO(this, "Instance chosen: "+instance);
            		count++;
            		if(count <= maxjobs){
            			sb.append(instance+",");
            		} else {
            			break;
            		}
            	}

            	if (StateServer.getInstance().isHealthy(r) &&
                        JobsManager.getInstance().isHealthy(r)) {
                    JobsManager.getInstance().windowsCompaction(r, serviceid, sb.toString());
     			}

                r.getStatus().setStatusCode(PaasStatus.OK);
                return r.redirectJob(output, callback, opage, false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
	*/
    /**
     * Retrieve a specific service instance.
     *
        * @param instanceid  The instanceid identifies the service instance to fetch (i.e. %2FENV12345%2Fabc-app__ENV12345%2Ftarget-001__abc-app__ENV12345)
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @GET
    @Path("details/{instanceid}")
    @Produces("application/json")
    public Response serviceInstance(
        @PathParam("instanceid") final String instanceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("serviceInstance", 
            instanceid, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(instanceid, "instanceid may not be empty");
            Validate.isTrue(Validator.isServiceInstance(instanceid), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
            if (StateServer.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.serviceInstance(instanceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Service instance '%s' doesn't exist in CMS", instanceid));
                Entity instance = result.getSingle();
                stateApp.lbmsInfo(instance, false);
               
                String architecture = instance.get(StateConstants.ARCHITECTURE);
                r.setParent(instance.get(StateConstants.APPSERVICE));
                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
                if (StringUtils.isBlank(r.getParent())) {
                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                }
                
                Architecture arch = new Architecture(architecture, null,
                    instance.get(StateConstants.FQDN));
                instance.set(StateConstants.SERVICE_HEALTHY, 
                    arch.checkECV(instance).toString());
                Service.buildAgentEcvURL(instance);
                DiscoveryUtil.agentStatus(instance);
                Assets.osExtensions(r.getSource(), instance);

                SherlockHealth sherlock = new SherlockHealth();
                sherlock.sherlockHealthStatus(r.getSource(), instance, false, 
                    PaasContext.getIntProperty("sherlock.time.duration", -120));
                computeHealth(result);
                ServiceInstances.assetExtensions(r.getSource(), result);
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }

//    /**
//     * Retrieve the LBMS details associated with the service instance.
//     *
//     * @param id  The instanceid identifies the service instance to fetch (i.e. %2FENV12345%2Fabc-app__ENV12345%2Ftarget-001__abc-app__ENV12345)
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("lb/{instanceid}")
//    @Produces("application/json")
//    public Response serviceInstanceLB(
//        @PathParam("instanceid") final String id,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo)
//    {
//        EntityResponse r = new EntityResponse("serviceInstanceLB",
//            id, uriInfo, headers, request);
//        try {
//            Validate.notEmpty(id, "instanceid may not be empty");
//            Validate.isTrue(Validator.isServiceInstance(id), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
//            if (StateServer.getInstance().isHealthy(r)) {
//                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
//                EntityResult result = stateApp.serviceInstance(id.trim());
//                Validate.isTrue((result.getTotalNum() == 1),
//                    String.format("Service instance '%s' doesn't exist in CMS", id));
//                Entity instance = result.getSingle();
//                stateApp.lbmsInfo(instance, false);
//
//                String cos = instance.get(StateConstants.CLASS_OF_SERVICE);
//                r.setParent(instance.get(StateConstants.APPSERVICE));
//                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
//                if (StringUtils.isBlank(r.getParent())) {
//                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
//                }
//
//                r.setResult(LbmsManager.getInstance().getLBStatus(instance, cos));
//                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null, e);
//        }
//
//        return r.finish(output, callback, null);
//    }

    /**
     * Reboot a specific service instance.
     *
        * @param fqdn  The fqdn(s) identifies the service instance(s) to reboot (i.e. phx7b01c-4bfc.stratus.phx.ebay.com)
     * @param type  The type of operation. instance | assetvm
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @Path("reboot/{fqdn}")
    @Produces("application/json")
    public Response rebootInstance(
        @PathParam("fqdn") final String fqdn,
        @QueryParam("type") final String type,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("rebootInstance", 
            fqdn, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(fqdn, "fqdn may not be empty");
            Validate.notEmpty(type, "type of operation may not be empty");
            Validate.isTrue(IndexManager.INSTANCE.equalsIgnoreCase(type) || IndexManager.VM.equalsIgnoreCase(type), "The type must be VM or Instance");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r) &&
                IaasManager.getInstance().isHealthy(r)) {
                String[] fqdns = fqdn.split(",");
                for (String id : fqdns) {
                    String inputid = "";
                    String cos = "";
                    if (IndexManager.INSTANCE.equalsIgnoreCase(type)) {
                        EntityResult result = IndexManager.getInstance().find(r.getSource(),
                            "inst:" + id, 1, false);
                        if (result != null && result.getTotalNum() == 1) {
                            Entity e = result.getSingle();                       
                            inputid = URLDecoder.decode(e.get(StateConstants.INSTANCE_ID), "UTF-8");
                            cos = e.get(StateConstants.CLASS_OF_SERVICE);
                            r.setLabel(e.get(StateConstants.APPSERVICE_ID));
                            r.setParent(e.get(StateConstants.APPSERVICE));
                            r.setParentId(e.get(StateConstants.APPSERVICE_ID));
                        }
                    } else if (IndexManager.VM.equalsIgnoreCase(type)) {
                        EntityResult result = IndexManager.getInstance().find(r.getSource(),
                            "vm:" + id, 1, false);
                        if (result != null && result.getResult() != null) {                        
                            Entity e = result.getSingle();
                            inputid = e.get(StateConstants.ASSETID);
                            cos = e.get(StateConstants.CLASS_OF_SERVICE);
                            r.setLabel(e.get(StateConstants.ASSETID));
                            r.setParent(e.get(StateConstants.RACKID));
                        }
                    }
                    JobsManager.getInstance().rebootInstance(r, inputid, r.getParent(), 
                            id, type, cos);
                }
                
                if (fqdns.length > 1) {
                    JobsResponse rs = new JobsResponse("jobsRecent", null, uriInfo, headers, request);
                    rs.setResult(JobsManager.getInstance().jobs(null, 
                    		SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null,
                            0, 50, null, null, null, null, null));
                    rs.getStatus().setStatusCode(PaasStatus.OK);
                    return rs.finish(output, callback, "/dashboard/jobs.jsp");                   
                } else {
                    return r.redirectJob(output, callback, opage, true);
                }
                
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Reboot failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * Initiate the flexdown of the instance.
     *
        * @param instanceid  The instanceid identifies the service instance to flexdown (i.e. %2FENV12345%2Fabc-app__ENV12345%2Ftarget-001__abc-app__ENV12345)
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: instanceid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @GET
    @Path("flexdown/{instanceid}")
    @Produces("application/json")
    public Response flexdown(
          @PathParam("instanceid") final String instanceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("flexdown",
            instanceid, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(instanceid, "instanceid may not be empty");
            Validate.isTrue(Validator.isServiceInstance(instanceid), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.serviceInstance(instanceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Service instance '%s' doesn't exist in CMS", instanceid));
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
                Entity instance = result.getSingle();

                r.setParent(instance.get(StateConstants.APPSERVICE));
                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
                if (StringUtils.isBlank(r.getParent())) {
                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                }
                String appService = instance.get(StateConstants.APPSERVICE_ID);
                String envlbl = instance.get(StateConstants.ENVIRONMENT_ID);
                Entity appsvc = StateSearch.getAppServiceDetails(appService);
                String applbl = appsvc.get(StateConstants.LABEL);
                String fqdn = EntityUtil.getLabel(result, StateConstants.FQDN, false, null);
				JobsManager.getInstance().flexdown(r, instanceid, r.getLabel(), r.getParent(),
                        applbl, envlbl, appService, result.getSingle().get("odbMoName"), fqdn);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }*/
    
    
    
    
    
    /**
     * Reboot tess vm by instanceid
     *
        * @param instanceid Path parameter: instanceid
     * @param page Optional query parameter: page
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
    @Path("reboottessvm/{instanceid}")
    @Produces("application/json")
    public Response reboottessvm(
        @PathParam("instanceid") final String instanceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("reboottessvm",
            instanceid, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(instanceid, "instanceid may not be empty");
            Validate.isTrue(Validator.isServiceInstance(instanceid), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.serviceInstance(instanceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Service instance '%s' doesn't exist in CMS", instanceid));
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
                Entity instance = result.getSingle();
                
                r.setParent(instance.get(StateConstants.APPSERVICE));
                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
                if (StringUtils.isBlank(r.getParent())) {
                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                }
                String ip = instance.get(StateConstants.IP);
                String appService = instance.get(StateConstants.APPSERVICE_ID);
                String envlbl = instance.get(StateConstants.ENVIRONMENT_ID);
                Entity appsvc = StateSearch.getAppServiceDetails(appService);
                String applbl = appsvc.get(StateConstants.LABEL);
                String fqdn = EntityUtil.getLabel(result, StateConstants.FQDN, false, null);
                if(StringUtils.isBlank(ip)) {
                	ip = fqdn;
                }
                JobsManager.getInstance().reboottessvm(r, instanceid, r.getLabel(), r.getParent(), 
                        applbl, envlbl, appService, result.getSingle().get("odbMoName"), ip);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }
    
    
    
    
    /**
     * Reboot tess pdlc vm by instanceid
     *
     * @param instanceid Path parameter: instanceid
     * @param page Optional query parameter: page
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
    @Path("reboottesspdlcvm/{instanceid}")
    @Produces("application/json")
    public Response reboottesspdlcvm(
        @PathParam("instanceid") final String instanceid,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("reboottesspdlcvm",
        		instanceid, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {

        	Validate.notEmpty(instanceid, "instanceid may not be empty");
            Validate.isTrue(Validator.isServiceInstance(instanceid), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r)) {

            	final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.serviceInstance(instanceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Service instance '%s' doesn't exist in CMS", instanceid));
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
                Entity instance = result.getSingle();

                r.setParent(instance.get(StateConstants.APPSERVICE));
                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
                if (StringUtils.isBlank(r.getParent())) {
                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                }
                String podname = instance.get(JobConstants.TESS_PODNAME);
                String cluster = instance.get(JobConstants.TESS_CLUSTER);
                String namespace = instance.get(JobConstants.TESS_NAMESPACE);

                JobsManager.getInstance().reboottesspdlcvm(r, cluster, namespace, podname, instance.get(StateConstants.APPSERVICE_ID), result.getSingle().get("odbMoName"));
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }

    /**
     * Modify the admin status of an instance
     *
        * @param serviceid  The instance id to change the admin status
     * @param action  The action to take on the asset: SACHECK | BRCHECK | NORMAL
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @Path("adminstatus/{serviceid}")
    @Produces("application/json")
    public Response adminstatusInstance(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("action") String action,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("adminstatusInstance", serviceid, uriInfo, headers, request);
        r.setLabel(serviceid);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(serviceid, "instanceid may not be empty");
            Validate.isTrue(Validator.isServiceInstance(serviceid), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
            Validate.notEmpty(action, "action may not be empty");
            Validate.isTrue(StateServerUtil.isAdminstatus(action), "The action is not valid (i.e. SACHECK, BRCHECK or NORMAL)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                
                EntityResult result = stateApp.serviceInstance(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Service instance '%s' doesn't exist in CMS", serviceid));
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
                Entity instance = result.getSingle();
                String cos = instance.get(StateConstants.CLASS_OF_SERVICE);
                r.setParent(instance.get(StateConstants.APPSERVICE));
                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
                if (StringUtils.isBlank(r.getParent())) {
                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                }
                JobsManager.getInstance().adminStatusServiceInstance(r, serviceid, 
                    r.getParent(), instance.get(StateConstants.IP), action,
                    cos);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Instance admin status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }
    
    
    /**
     * Bulk AdminStatus change on selected VM's in an Asset
     *
     * @param fqdn  VM fqdn's seperated by comma
     * @param vmrackid  Rack id of the vm
     * @param vmassetid  Asset id of the vm
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param action Optional query parameter: action
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("bulkadminstatus/{fqdn}")
    @Produces("application/json")
    public Response bulkvmsacheck(
        @PathParam("fqdn") final String fqdn,
        @QueryParam("vmrackid") final String vmrackid,
        @QueryParam("vmassetid") final String vmassetid,
        @QueryParam("action") final String action,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	EntityResponse r = new EntityResponse("bulkvmsacheck", fqdn, uriInfo, headers, request);
        r.setLabel(fqdn);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(fqdn, "fqdn may not be empty");
            Validate.notEmpty(vmrackid, "rackid may not be empty");
            Validate.notEmpty(vmassetid, "assetid may not be empty");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            String[] fqdns = fqdn.split(",");
            if (StateServer.getInstance().isHealthy(r) && 
            		JobsManager.getInstance().isHealthy(r)) {
                int vmcount = Assets.loadAsset(r, vmrackid.trim(), vmassetid.trim(), true, false, false);
                Validate.isTrue(vmcount > 0, "No VM's found for Asset : " + vmassetid);
                Entity asset = r.getResult().getSingle();
                if (asset.hasSingleChild("phy_server")) {
	                Entity phyServer = asset.getSingleChild("phy_server");
	                if (phyServer != null && phyServer.hasChildren()) {
	                	List<Entity> vmServers = phyServer.getChildren("vms");
		                if (vmServers != null && vmServers.size() > 0) {
			                for (Entity vmentity : vmServers) {
			                	if (Arrays.asList(fqdns).contains(vmentity.get(StateConstants.FQDN))) {
			                		if (vmentity.contains(StateConstants.INSTANCE_ID)) {
				                		String serviceinstanceid = URLDecoder.decode(vmentity.get(StateConstants.INSTANCE_ID), "UTF-8");
				                		final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
				                		EntityResult result = stateApp.serviceInstance(serviceinstanceid.trim());
				     	                Validate.isTrue((result.getTotalNum() == 1),
				     	                    String.format("Service instance '%s' doesn't exist in CMS", serviceinstanceid));
				     	                r.setResult(result);
				     	                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
				     	                Entity instance = result.getSingle();
				     	                String cos = instance.get(StateConstants.CLASS_OF_SERVICE);
				     	                r.setParent(instance.get(StateConstants.APPSERVICE));
				     	                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
				     	                if (StringUtils.isBlank(r.getParent())) {
				     	                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
				     	                }
				     	
				     	                JobsManager.getInstance().adminStatusServiceInstance(r, serviceinstanceid, 
				     	                    r.getParent(), instance.get(StateConstants.IP), action,
				     	                    cos);
			                		} else {
			                			String ip = vmentity.getName();
			                			LOG.INFO(this, "VM entity - no serviceinstanceid "+ ip);
			                			Servers servers = new Servers();
			                			EntityResult result = servers.loadServer(r.getSource(), vmrackid, vmassetid, ip);
			                            final Entity nodeServer = result.getSingle();
			                            Validate.isTrue(
			                                nodeServer.contains(StateConstants.RACKID) &&
			                                nodeServer.contains(StateConstants.ASSETID),
			                                String.format("Server '%s' does not appear to match an ASSET or RACK", ip));
			                            r.setParent(nodeServer.get(StateConstants.RACKID));
			                            r.setLabel(nodeServer.get(StateConstants.ASSETID));
			                            r.setResult(result);
			
			                            JobsManager.getInstance().adminStatus(r, 
			                                nodeServer.get(StateConstants.ASSETID), 
			                                nodeServer.get(StateConstants.RACKID), vmentity.getName(), null,
			                                action);
			                        }
			                	}
			                }
		                }
	                }
                }
            }
            if (fqdns.length > 1) {
                JobsResponse rs = new JobsResponse("jobsRecent", null, uriInfo, headers, request);
                rs.setResult(JobsManager.getInstance().jobs(null, 
                		SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null,
                        0, 50, null, null, null, null, null));
                rs.getStatus().setStatusCode(PaasStatus.OK);
                return rs.finish(output, callback, "/dashboard/jobs.jsp");                   
            } else {
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Instance admin status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
    }
    
    
    /**
     * Reset a specific service instance.
     *
     * @param id  The fqdn identifies the service instance to reboot (i.e. phx7b01c-4bfc.stratus.phx.ebay.com)
     * @param type  The type of operation. instance | vm
     * @param action  The action to perform: reset | start | stop | restartservice
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @Path("instanceoperation/{id}")
    @Produces("application/json")
    public Response resetInstance(
        @PathParam("id") final String id,
        @QueryParam("type") final String type,
        @QueryParam("action") final String action,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("resetInstance", 
            id, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(id, "id may not be empty");
            Validate.notEmpty(type, "type of operation may not be empty");
            Validate.notEmpty(action, "action cannot be empty.");
            Validate.isTrue("start".equalsIgnoreCase(action) || 
                "stop".equalsIgnoreCase(action) || 
                "reset".equalsIgnoreCase(action) ||
                "restartservice".equalsIgnoreCase(action),
                "Action must be: start | stop | reset | restartservice");
            Validate.isTrue(IndexManager.INSTANCE.equalsIgnoreCase(type) || IndexManager.VM.equalsIgnoreCase(type), "The type must be VM or Instance");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r) &&
                IaasManager.getInstance().isHealthy(r)) {
                
                String inputid = "";
                String fqdn = "";
                String cos = "";
                String path = "";
                String managedBy = "";
                if (IndexManager.INSTANCE.equalsIgnoreCase(type)) {
                    EntityResult result = IndexManager.getInstance().find(r.getSource(),
                            "inst:" + id, 1, false);
                    if (result != null && result.getTotalNum() == 1) {
                        Entity e = result.getSingle();                       
                        inputid = URLDecoder.decode(e.get(StateConstants.INSTANCE_ID), "UTF-8");
                        cos = e.get(StateConstants.CLASS_OF_SERVICE);
                        fqdn = e.get(StateConstants.HOSTNAME);
                        if (e.contains(StateConstants.MANAGEDBY)) {
                        	managedBy = e.get(StateConstants.MANAGEDBY);
                        }
                        path = "/" + URLDecoder.decode(e.get(StateConstants.ENVIRONMENT_ID), "UTF-8") + "/" +
                            URLDecoder.decode(e.get(StateConstants.APPSERVICE_ID), "UTF-8").replaceAll(":", "__") + "/" +
                            URLDecoder.decode(e.get(StateConstants.INSTANCE_ID), "UTF-8").replaceAll(":", "__");
                        r.setLabel(e.get(StateConstants.APPSERVICE_ID));
                        r.setParent(e.get(StateConstants.APPSERVICE));
                        r.setParentId(e.get(StateConstants.APPSERVICE_ID));
                    }
                } else if (IndexManager.VM.equalsIgnoreCase(type)) {
                    fqdn = id;
                    EntityResult result = IndexManager.getInstance().find(r.getSource(),
                            "vm:" + id, 1, false);
                    if (result != null && result.getResult() != null && result.getTotalNum() == 1) {                        
                        Entity e = result.getSingle();
                        inputid = e.get(StateConstants.ASSETID);
                        cos = e.get(StateConstants.CLASS_OF_SERVICE);
                        if (e.contains(StateConstants.MANAGEDBY)) {
                        	managedBy = e.get(StateConstants.MANAGEDBY);
                        }
                        r.setLabel(e.get(StateConstants.ASSETID));
                        r.setParent(e.get(StateConstants.RACKID));
                        r.setParentId(e.get(StateConstants.RACKID));
                    }
                }

                if ("restartservice".equals(action)) {
                    Validate.isTrue(IndexManager.INSTANCE.equalsIgnoreCase(type));
                    JobsManager.getInstance().restartService(r, inputid, path,
                        r.getParent(), id, cos, fqdn);
                } else {
                    JobsManager.getInstance().instanceOperation(r, inputid, 
                        r.getParent(), id, type, cos, managedBy, action);
                }
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Reset failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * Reset a VM.
     *
        * @param fqdn  The fqdn identifies the service instance to reboot (i.e. phx7b01c-4bfc.stratus.phx.ebay.com)
     * @param type  The type of operation. instance | assetvm
     * @param adminstatus Admin status to be changed
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @Path("/resetvm/{fqdn}")
    @Produces("application/json")
    public Response resetvm(
        @PathParam("fqdn") final String fqdn,
        @QueryParam("type") final String type,
        @QueryParam("adminstatus") final String adminstatus,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) 
    {
        EntityResponse r = new EntityResponse("resetvm", 
                fqdn, uriInfo, headers, request);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }
        try {
            Validate.notEmpty(fqdn, "fqdn may not be empty");
            Validate.notEmpty(type, "type of operation may not be empty");
            Validate.isTrue(IndexManager.INSTANCE.equalsIgnoreCase(type) || 
                    IndexManager.VM.equalsIgnoreCase(type), "The type must be VM or Instance");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r) &&
                IaasManager.getInstance().isHealthy(r)) {
                    
                String inputid = "";
                String cos = "";
                String runsOn = "";
                String nodeServer = "";
                if (IndexManager.INSTANCE.equalsIgnoreCase(type)) {
                    EntityResult result = IndexManager.getInstance().find(r.getSource(),
                            "inst:" + fqdn, 1, false);
                    if (result != null && result.getTotalNum() == 1) {
                        Entity e = result.getSingle();                       
                        inputid = URLDecoder.decode(e.get(StateConstants.INSTANCE_ID), "UTF-8");
                        nodeServer = e.get(StateConstants.HOSTNAME);
                        runsOn = e.get(StateConstants.IP);
                        cos = e.get(StateConstants.CLASS_OF_SERVICE);
                        r.setLabel(e.get(StateConstants.APPSERVICE_ID));
                        r.setParent(e.get(StateConstants.APPSERVICE));
                        r.setParentId(e.get(StateConstants.APPSERVICE_ID));
                    }
                } else if (IndexManager.VM.equalsIgnoreCase(type)) {
                    EntityResult result = IndexManager.getInstance().find(r.getSource(),
                            "vm:" + fqdn, 1, false);
                    if (result != null && result.getResult() != null) {                        
                        Entity e = result.getSingle();
                        inputid = e.get(StateConstants.ASSETID);
                        nodeServer = e.get(StateConstants.HOSTNAME);
                        runsOn = e.get(StateConstants.IP);
                        cos = e.get(StateConstants.CLASS_OF_SERVICE);
                        r.setLabel(e.get(StateConstants.ASSETID));
                        r.setParent(e.get(StateConstants.RACKID));
                        r.setParentId(e.get(StateConstants.RACKID));
                    }
                }

                Validate.isTrue(!(StringUtils.isBlank(nodeServer) || StringUtils.isBlank(runsOn)), "No service instance or VM found.");
                JobsManager.getInstance().resetVM(r, inputid, r.getParent(), 
                    fqdn, type, cos, "reset", adminstatus, nodeServer, runsOn);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Reset failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
    /**
     * Enable or disable this instance in LB.
     *
        * @param serviceid        The service instance id
     * @param action    The action to take: enable | disable
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @GET
    @Path("lbms/{serviceid}")
    @Produces("application/json")
    public Response lbmsInstance(
        @PathParam("serviceid") final String serviceid,
        @QueryParam("action") String action,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("lbmsInstance", serviceid, uriInfo, headers, request);
        r.setLabel(serviceid);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(serviceid, "instanceid may not be empty");
            Validate.isTrue(Validator.isServiceInstance(serviceid), "The service instance is malformed (i.e. %2FENV12345%2Fabc-app_ENV12345%2Ftarget-001__abc-app__ENV12345");
            Validate.notEmpty(action, "action may not be empty");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r)) {
                final StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                EntityResult result = stateApp.serviceInstance(serviceid.trim());
                Validate.isTrue((result.getTotalNum() == 1), String.format("Service instance '%s' doesn't exist in CMS", serviceid));
                r.setResult(result);
                r.setLabel(EntityUtil.getLabel(result, StateConstants.FQDN, false, null));
                Entity instance = result.getSingle();
                String cos = instance.get(StateConstants.CLASS_OF_SERVICE);
                r.setParent(instance.get(StateConstants.APPSERVICE));
                r.setParentId(instance.get(StateConstants.APPSERVICE_ID));
                if (StringUtils.isBlank(r.getParent())) {
                    r.setLabel(instance.get(StateConstants.APPSERVICE_ID));
                }

                JobsManager.getInstance().lbmsServiceInstance(r, serviceid, r.getParent(),
                    action, cos, instance.get(StateConstants.FQDN),
                    instance.get(StateConstants.IP), instance.get(StateConstants.ADMINSTATUS));
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Instance LB status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }
    
    
    /**
     * Force Delete the vm.
     *
     * @param fqdn      FQDN of the vm to be deleted
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @Path("forcedeletevm/{fqdn}")
    @Produces("application/json")
    public Response forcedeletevm(
        @PathParam("fqdn") final String fqdn,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("forcedeletevm", fqdn, uriInfo, headers, request);
        r.setLabel(fqdn);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(fqdn, "fqdn may not be empty");
            Validate.isTrue(Validator.isFQDN(fqdn), String.format("%s is not a valid fqdn", fqdn));
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+fqdn, 1, false);
            Validate.isTrue((result.getTotalNum() == 1),
                    String.format("VM '%s' doesn't exist in CMS", fqdn));

            Entity vm = result.getSingle();
            String assetid = vm.get(StateConstants.ASSETID);
            String rackid = vm.get(StateConstants.RACKID);
            
            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r) && 
                IaasManager.getInstance().isHealthy(r)) {
                EntityResult assetresult = StateServer.getInstance().asset(rackid, 
                        assetid, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((assetresult.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", assetid));
                JobsManager.getInstance().nukeVMJob(r, assetid, rackid, fqdn, IndexManager.VM, 
                        assetresult.getSingle().get(StateConstants.CLASS_OF_SERVICE), false, false);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Delete vm failed: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }*/
    
    
    
    /**
     * Delete the vm.
     *
     * @param rackid    The rack to which the vm belongs to
     * @param assetid   The asset to which the vm belongs to
     * @param fqdn      FQDN of the vm to be deleted
     * @param cos    The COS of the application service
     * @param page   Optional page to display output: /dashboard/instance.jsp (default)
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
    @Path("deletevm/{rackid}/{assetid}/{fqdn}")
    @Produces("application/json")
    public Response deletevm(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String assetid,
        @PathParam("fqdn") final String fqdn,
        @QueryParam("cos") String cos,
        @QueryParam("page") String page,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("deletevm", fqdn, uriInfo, headers, request);
        r.setLabel(fqdn);
        String opage = "/dashboard/instance.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.notEmpty(fqdn, "fqdn may not be empty");
            

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r) && 
                IaasManager.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().asset(rackid, 
                        assetid, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", assetid));
                JobsManager.getInstance().nukeVMJob(r, assetid, rackid, fqdn, IndexManager.VM, 
                        result.getSingle().get(StateConstants.CLASS_OF_SERVICE), true, true);
                return r.redirectJob(output, callback, opage, true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Delete vm failed: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
        return r.finish(output, callback, opage);
    }*/
    
    private void computeHealth(EntityResult result) {
        if (result == null || result.getResult() == null) {
            return;
        }

        for (Entity entity : result.getResult()) {
            StringBuilder healthMsg = new StringBuilder();
            String health = "OK";
            String adminStatus = entity.get("adminStatus");
            String lbstatus = entity.get("lbstatus");
            String pingable = entity.get(StateConstants.PINGSTATUS);
            if (StringUtils.isBlank(lbstatus) || "null".equalsIgnoreCase(lbstatus)) {
                lbstatus = "n/a";
            }
            if ("false".equals(pingable)) {
                health = "DOWN";
                healthMsg.append("The compute cannot be pinged. ");
            }

            if ("NORMAL".equals(adminStatus)) {
                healthMsg.append("The compute is healthy. ");
            } else {
                health = "DOWN";
                healthMsg.append("The compute is NOT healthy. ");
            }

            if (StringUtils.isBlank(lbstatus) || "n/a".equals(lbstatus)) {
                healthMsg.append("The load balancer is not configured for this the instance. ");
            } else if (lbstatus.indexOf("=up") >= 0) {
                healthMsg.append("The load balancer indicates the instance is serving traffic. ");
            } else if ((lbstatus.indexOf("=outOfService") >= 0) ||
                (lbstatus.indexOf("=outofservice") >= 0)) {
                if ("OK".equals(health)) {
                    health = "WARNING";
                }
                healthMsg.append("The load balancer indicates the instance is out of service. ");
            } else {
                health = "DOWN";
                healthMsg.append("The load balancer indicates the instance is NOT healthy (");
                healthMsg.append(lbstatus).append("). ");
            }
            JobUtil.checkAdvisoryLocks(entity);
            entity.set("health", health);
            entity.set("healthMsg", healthMsg.toString());
        }
    }

    public static boolean assetFind(final String source, final Entity entity, 
        final String id) {
        EntityResult sresult = IndexManager.getInstance().find(source, id, 5, false);
        if (sresult != null && sresult.getResult() != null) {
            for (Entity s : sresult.getResult()) {
                if (IndexManager.SERVER.equals(s.getType()) || 
                    IndexManager.VM.equals(s.getType())) {
                    entity.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                    entity.set(StateConstants.ASSETID, s.get(StateConstants.ASSETID));
                    return true;
                } else if (IndexManager.KVM.equals(s.getType())) {
                    entity.set(StateConstants.RACKID, s.get(StateConstants.RACKID));
                    entity.set(StateConstants.ASSETID, s.get(StateConstants.ASSETID));
                    entity.set(StateConstants.CPUCOUNT, s.get("vcpu"));
                    return true;
                }
            }
        }
        return false;
    }

    public static void assetExtensions(final String source, EntityResult result) {
        if (result == null || 
            result.getResult() == null || 
            IndexManager.getInstance() == null) {
            return;
        }

        for (Entity entity : result.getResult()) {
            final String fqdn = entity.contains(StateConstants.FQDN) ?
                entity.get(StateConstants.FQDN) : entity.get(StateConstants.HOSTNAME);
            boolean found = false;
            if (!StringUtils.isBlank(fqdn)) {
                found = assetFind(source, entity, fqdn);
            }
            if (!found && entity.contains(StateConstants.IP)) {
                found = assetFind(source, entity, entity.get(StateConstants.IP));
            }
        }
    }
}

