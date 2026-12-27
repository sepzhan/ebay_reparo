//package com.ebay.cloud.reparo.api;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.ws.rs.FormParam;
//import javax.ws.rs.GET;
//import javax.ws.rs.POST;
//import javax.ws.rs.Path;
//import javax.ws.rs.Produces;
//import javax.ws.rs.QueryParam;
//import javax.ws.rs.core.Context;
//import javax.ws.rs.core.HttpHeaders;
//import javax.ws.rs.core.Response;
//import javax.ws.rs.core.UriInfo;
//
//import org.apache.commons.lang.Validate;
//
//import com.ebay.cloud.reparo.api.data.EntityResponse;
//import com.ebay.cloud.reparo.api.data.PaasStatus;
//import com.ebay.cloud.reparo.resourcegroup.ResourceGroupManager;
//import com.ebay.cloud.reparo.stateserver.StateServer;
//import com.ebay.cloud.reparo.util.LOG;
//
//@Path ("/resourcegroup")
//public class ResourceGroup {
//
//    /**
//     * Create a Resource Group and add baremetals/vm's to the resource group
//     *
//     * @param resourcename ResourceGroup Name is the name of the resource group
//     * @param resource HostName/IP address of baremetal or vm
//     * @param managerdl The DL of the team that manages the Resource Group
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("create")
//    @Produces("application/json")
//    public Response createResourceGroup(
//        @FormParam("resourcegroupname") final String resourcegroupname,
//        @FormParam("resource") final String resource,
//        @FormParam("managerdl") final String managerdl,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("createResourceGroup",
//            resourcegroupname, uriInfo, headers, request);
//        r.setLabel(resourcegroupname);
//        LOG.DEBUG(this, "resource:::"+resource);
//        try {
//            Validate.notEmpty(resourcegroupname, "resourcegroupname may not be empty");
//            Validate.notEmpty(managerdl, "managerdl may not be empty");
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                if (ResourceGroupManager.getInstance().createResourceGroup(resourcegroupname,
//                    resource, managerdl, r.getUser())) {
//                    r.getStatus().setMessage("Successfully create the resource group");
//                    r.getStatus().setStatusCode(PaasStatus.OK);
//                } else {
//                    r.getStatus().setMessage("Failed creating the resource group");
//                    r.getStatus().setStatusCode(PaasStatus.ERROR);
//                }
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Resource Group create query failure: " + uriInfo.getPath());
//            return r.finish(null, callback, null);
//        }
//        return r.finish(null, callback, null);
//    }
//
//
//    /**
//     * Delete a Resource Group
//     *
//     * @param resourcename ResourceGroup Name is the name of the resource group
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("delete")
//    @Produces("application/json")
//    public Response deleteResourceGroup(
//        @FormParam("resourcegroupname") String resourcegroupname,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("deleteResourceGroup",
//            resourcegroupname, uriInfo, headers, request);
//        r.setLabel(resourcegroupname);
//
//        try {
//            Validate.notEmpty(resourcegroupname, "resourcegroupname may not be empty");
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                if (ResourceGroupManager.getInstance().deleteResourceGroup(resourcegroupname, r.getUser())) {
//                    r.getStatus().setMessage("Successfully deleted the resource group");
//                    r.getStatus().setStatusCode(PaasStatus.OK);
//                } else {
//                    r.getStatus().setMessage("Failed deleting the resource group");
//                    r.getStatus().setStatusCode(PaasStatus.ERROR);
//                }
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Resource Group delete query failure: " + uriInfo.getPath());
//            return r.finish(null, callback, null);
//        }
//        return r.finish(null, callback, null);
//    }
//
//    /**
//     * Add resource to Resource Group
//     *
//     * @param resourcename ResourceGroup Name is the name of the resource group
//     * @param resource HostName/IP address of baremetal or vm
//     * @param managerdl The DL of the team that manages the Resource Group
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("add")
//    @Produces("application/json")
//    public Response addResource(
//        @FormParam("resourcegroupname") final String resourcegroupname,
//        @FormParam("resource") final String resource,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("addResource",
//            resourcegroupname, uriInfo, headers, request);
//        r.setLabel(resourcegroupname);
//        LOG.DEBUG(this, "resource:::"+resource);
//        LOG.DEBUG(this, "resourcegroupname:::"+resourcegroupname);
//        try {
//            Validate.notEmpty(resourcegroupname, "resourcegroupname may not be empty");
//            Validate.notEmpty(resource, "resources may not be empty");
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                if (ResourceGroupManager.getInstance().updateNSToRG(resource, resourcegroupname,
//                        r.getUser())) {
//                    r.getStatus().setMessage("Successfully added the resource to resource group");
//                    r.getStatus().setStatusCode(PaasStatus.OK);
//                } else {
//                    r.getStatus().setMessage("Failed adding resource to resource group");
//                    r.getStatus().setStatusCode(PaasStatus.ERROR);
//                }
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Resource Group create query failure: " + uriInfo.getPath());
//            return r.finish(null, callback, null);
//        }
//        return r.finish(null, callback, null);
//    }
//}
