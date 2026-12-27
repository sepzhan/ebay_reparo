package com.ebay.cloud.reparo.api;



import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import javax.servlet.http.HttpServletRequest;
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

import org.apache.commons.lang.Validate;
import org.apache.commons.lang.time.DurationFormatUtils;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.net.NetDbServer;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;

/**
 * CMS Editor interfaces
 */
@Path ("/cms")
public class CMS
{
    /**
     * Load the specified CMS entity.
     *
     * @param type  The resource type to load (i.e. Rack)
     * @param id  The resourceId of the resource being loaded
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
    @Path("{type}/{id}")
    @Produces("application/json")
    public Response cmsGet(
        @PathParam("type") final String type,
        @PathParam("id") final String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("cmsGet", id, uriInfo, headers, request);
        r.setParent(type);
        r.setLabel(id);
        try {
            Validate.notEmpty(type, "resource type may not be empty");
            Validate.notEmpty(id, "resource id may not be empty");
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            CMSManager cmsManager = new CMSManager();
            CMSClient cmsClient = cmsManager.getClient(); 
            Entity entity = cmsClient.get(type, id);
            if (entity == null) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Failure retrieving " + type + 
                    " resource " + id + " from CMS.");
            } else {
                r.setResult(new EntityResult(entity));
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/tools/cms.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/tools/cms.jsp");
    }

    /**
     * Update a field of the specified CMS entity.
     *
     * @param type  The resource type to load (i.e. Rack)
     * @param id  The resourceId of the resource being loaded
     * @param field  The field to update
     * @param value  The value of the field being updated
     * @param comment  The comment associated with the field update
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
    @POST
    @Path("{type}/{id}")
    @Produces("application/json")
    public Response cmsUpdate(
        @PathParam("type") final String type,
        @PathParam("id") final String id,
        @FormParam("field") String field,
        @FormParam("value") String value,
        @FormParam("comment") String comment,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("cmsUpdate", id, uriInfo, headers, request);
        r.setParent(type);
        r.setLabel(id);
        CMSManager cmsManager = new CMSManager();
        CMSClient cmsClient = null;
        try {
            Validate.notEmpty(type, "resource type may not be empty");
            Validate.notEmpty(id, "resource id may not be empty");
            Validate.notEmpty(field, "resource field may not be empty");
            Validate.notEmpty(value, "resource field value may not be empty");
            Validate.notEmpty(comment, "resource update comment may not be empty");
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if ("NodeServer".equalsIgnoreCase(type)) {
                cmsClient = cmsManager.getReparoAuth(); 
            } else {
                cmsClient = cmsManager.getOnboardAuth(); 
            }
            CMSClientContext context = new CMSClientContext();
            context.setComment(r.getUser() + "@ebay.com:reparo - " + comment);
            context.setUser(r.getUser());
            context.setAllowPartialWrite(true);

            Entity res = cmsClient.get(type, id);
            ICMSEntity entity = cmsClient.getSingleEntity(type, id, context);
            if (entity == null) {
                StateUpdate.Counters.CMSErrors.increment();
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("Failure retrieving " + type + 
                    " resource " + id + " from CMS.");
            } else {
                entity.setFieldValue(field, value);
                cmsClient.updateEntity(entity, context);
                LOG.INFO(this, "Successfully updated CMS " + 
                    type + "[@resourceId=" + id + "]." + field + " = " + value);

                StateUpdate.Counters.CMSUpdates.increment();
                r.setResult(new EntityResult(cmsClient.get(type, id)));
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            StateUpdate.Counters.CMSFailures.increment();
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            try {
                if (cmsClient != null) {
                    r.setResult(new EntityResult(cmsClient.get(type, id)));
                }
            } catch (Exception cmse) {
                //ignore
            }
            return r.finish(output, callback, "/dashboard/tools/cms.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/tools/cms.jsp");
    }

    /**
     * Diff two stateserver elements to compare ODB versus CMS
     *
     * @param type   Type of the object to diff (Rack, Asset)
     * @param id   The ID of the object to diff (i.e. ASSET0023456789)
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
    @Path("/diff/{type}/{id}")
    @Produces("application/json")
    public Response diff(
        @PathParam("type") String type,
        @PathParam("id") String id,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("diff", type, uriInfo, headers, request);
        r.setLabel(id);

        try {
            Validate.notEmpty(type, "The object type may not be empty.");
            Validate.notEmpty(id, "The object ID may not be empty.");

            long startms = System.currentTimeMillis();
            EntityResult result = new EntityResult();
            Entity e = new Entity("diff", type, id);
            result.setResult(e);
            r.setResult(result);
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();

            if ("Rack".equalsIgnoreCase(type)) {
                EntityResult oresult = StateServer.getInstance().rack(id.trim(), true,
                    StateServer.SOURCE.ODB);
                oresult.setMetadata("ODB-Query-Addl",
                    "Asset queries");
                validateResult(result, e, oresult,
                    StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                validateResult(result, e,
                    StateServer.getInstance().rack(id.trim(), true,
                    StateServer.SOURCE.CMS),
                    StateServer.SOURCE.CMS, type, id, startms, true);
            } else if ("Racks".equalsIgnoreCase(type)) {
                validateResult(result, e,
                    StateServer.getInstance().racks(StateServer.SOURCE.ODB),
                    StateServer.SOURCE.ODB, type, id, startms, false);
                startms = System.currentTimeMillis();
                validateResult(result, e,
                    StateServer.getInstance().racks(StateServer.SOURCE.CMS),
                    StateServer.SOURCE.CMS, type, id, startms, false);
            } else if ("Asset".equalsIgnoreCase(type)) {
                EntityResult oresult = StateServer.getInstance().asset(null,
                    id.trim(), StateServer.SOURCE.ODB);
                Entity oasset = oresult.getSingle();
                oasset.addChild("sku",
                    StateServer.getInstance().skuOnAsset(id.trim(),
                    StateServer.SOURCE.ODB));
                EntityResult lresult = StateServer.getInstance().lomOnAsset(oasset.getName(),
                    StateServer.SOURCE.ODB);
                if (lresult != null && lresult.getResult() != null) {
                    Entity lom = lresult.getSingle();
                    if (lom != null) {
                        oasset.set(StateConstants.LOMIP, lom.getName());
                    }
                }
                oresult.setMetadata("ODB-Query-Addl",
                    "ReservedResource, Account, SKU and LOM queries");
                validateResult(result, e, oresult,
                    StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                EntityResult cresult = StateServer.getInstance().asset(null,
                    id.trim(), StateServer.SOURCE.CMS);
                Entity casset = cresult.getSingle();
                casset.addChild("sku",
                    StateServer.getInstance().skuOnAsset(id.trim(),
                    StateServer.SOURCE.CMS));
                cresult.setMetadata("CMS-Query-Addl", "SKU query");
                validateResult(result, e, cresult,
                    StateServer.SOURCE.CMS, type, id, startms, true);
            } else if ("Assets".equalsIgnoreCase(type)) {
                validateResult(result, e,
                    StateServer.getInstance().assets(id.trim(), true, StateServer.SOURCE.ODB),
                    StateServer.SOURCE.ODB, type, id, startms, false);
                startms = System.currentTimeMillis();
                validateResult(result, e,
                    StateServer.getInstance().assets(id.trim(), true, StateServer.SOURCE.CMS),
                    StateServer.SOURCE.CMS, type, id, startms, false);
            } else if ("Chassis".equalsIgnoreCase(type)) {
                EntityResult oresult = StateServer.getInstance().assets(id.trim(),
                    true, StateServer.SOURCE.ODB);
                oresult.setMetadata("ODB-Query-Addl",
                    "Reserved Resource queries");
                if (oresult != null && oresult.getResult() != null) {
                    Assets.assetExtensions(r.getSource(), oresult);
                    for (Entity asset : oresult.getResult()) {
                        Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(asset.getName(), StateServer.SOURCE.ODB);
                        if (reservedResource != null) {
                            asset.set(StateConstants.RESERVED_RESOURCE, reservedResource.getName());
                            asset.set(StateConstants.ACCOUNT_DL, reservedResource.get(StateConstants.ACCOUNT_DL));
                            asset.set(StateConstants.ACCOUNT_LABEL, reservedResource.get(StateConstants.ACCOUNT_LABEL));
                        }
                    }
                }
                validateResult(result, e, oresult,
                    StateServer.SOURCE.ODB, type, id, startms, false);
                startms = System.currentTimeMillis();
                EntityResult cresult = StateServer.getInstance().assets(id.trim(),
                    true, StateServer.SOURCE.CMS);
                // ReservedResource pulled in on assets but verify secondary lookup
                // works as well.
                if (cresult != null && cresult.getResult() != null) {
                    Assets.assetExtensions(r.getSource(), cresult);
                    for (Entity asset : cresult.getResult()) {
                        Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(asset.getName(), StateServer.SOURCE.CMS);
                        Validate.isTrue(reservedResource != null, "CMS ReservedResource not found on asset: " + asset.getName());
                        Validate.notEmpty(reservedResource.getName(), "CMS ReservedResource not found on asset: " + asset.getName());
                        Validate.notEmpty(reservedResource.get(StateConstants.LABEL), "CMS ReservedResource not found on asset: " + asset.getName());
                    }
                }
                validateResult(result, e, cresult,
                    StateServer.SOURCE.CMS, type, id, startms, false);
            } else if ("NodeServer".equalsIgnoreCase(type)) {
                EntityResult oresult = StateServer.getInstance().nodeServer(id.trim(),
                    StateServer.SOURCE.ODB);
                Entity nodeServer = oresult.getSingle();
                StateServer.getInstance().accountInfo(nodeServer,
                    StateServer.SOURCE.ODB);
                StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.ODB);
                StateServer.getInstance().vpoolInfo(nodeServer, StateServer.SOURCE.ODB);
                oresult.setMetadata("ODB-Query-Addl",
                    "Account, Function, Escalation, VPool and VCluster queries");
                validateResult(result, e, oresult,
                    StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                EntityResult cresult = StateServer.getInstance().nodeServer(id.trim(),
                    StateServer.SOURCE.CMS);
                nodeServer = cresult.getSingle();
                StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.CMS);
                validateResult(result, e, cresult,
                    StateServer.SOURCE.CMS, type, id, startms, true);
            } else if ("AssetNodeServer".equalsIgnoreCase(type)) {
                EntityResult oresult = StateServer.getInstance().nodeServerLogicalOnAsset(id.trim(),
                    StateServer.SOURCE.ODB);
                Entity nodeServer = oresult.getSingle();
                StateServer.getInstance().accountInfo(nodeServer, StateServer.SOURCE.ODB);
                StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.ODB);
                StateServer.getInstance().vpoolInfo(nodeServer, StateServer.SOURCE.ODB);
                oresult.setMetadata("ODB-Query-Addl",
                    "Account, Function, Escalation, VPool and VCluster queries");
                validateResult(result, e, oresult,
                    StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                EntityResult cresult = StateServer.getInstance().nodeServerLogicalOnAsset(id.trim(), StateServer.SOURCE.CMS);
                nodeServer = cresult.getSingle();
                StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.CMS);
                validateResult(result, e, cresult,
                    StateServer.SOURCE.CMS, type, id, startms, true);
            } else if ("VMs".equalsIgnoreCase(type)) {
                validateResult(result, e,
                    StateServer.getInstance().virtualMachinesOnServer(id.trim(), StateServer.SOURCE.ODB),
                    StateServer.SOURCE.ODB, type, id, startms, false);
                startms = System.currentTimeMillis();
                validateResult(result, e,
                    StateServer.getInstance().virtualMachinesOnServer(id.trim(), StateServer.SOURCE.CMS),
                    StateServer.SOURCE.CMS, type, id, startms, false);
            } else if ("SKUs".equalsIgnoreCase(type)) {
                validateResult(result, e,
                    StateServer.getInstance().SKUConfigurations(StateServer.SOURCE.ODB),
                    StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                validateResult(result, e,
                    StateServer.getInstance().SKUConfigurations(StateServer.SOURCE.CMS),
                    StateServer.SOURCE.CMS, type, id, startms, true);
            } else if ("SKU".equalsIgnoreCase(type)) {
            	EntityResult odbskuconfiguration = StateServer.getInstance().getSkuConfiguration(id.trim(), StateServer.SOURCE.ODB);
            	EntityResult odbserverhwmodel = StateServer.getInstance().skuHWModel(id.trim(), StateServer.SOURCE.ODB);
            	if (odbserverhwmodel != null && odbserverhwmodel.getSingle() != null) {
            		EntityResult odbserversku = StateServer.getInstance().serverSku(odbserverhwmodel.getResult().get(0).getName(), StateServer.SOURCE.ODB);
            		Entity odbskuconfigentity = odbskuconfiguration.getSingle();
            		odbskuconfigentity.addChild("serverhwmodel", odbserverhwmodel.getSingle());
            		odbskuconfigentity.addChildren("serversku", odbserversku.getResult());
            	}
            	validateResult(result, e, odbskuconfiguration, StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                EntityResult cmsskuconfiguration = StateServer.getInstance().getSkuConfiguration(id.trim(), StateServer.SOURCE.CMS);
            	EntityResult cmsserverhwmodel = StateServer.getInstance().skuHWModel(id.trim(), StateServer.SOURCE.CMS);
            	if (odbserverhwmodel != null && odbserverhwmodel.getSingle() != null) {
            		EntityResult cmsserversku = StateServer.getInstance().serverSku(cmsserverhwmodel.getResult().get(0).getName(), StateServer.SOURCE.CMS);
	            	Entity cmsskuconfigentity = cmsskuconfiguration.getSingle();
	            	cmsskuconfigentity.addChild("serverhwmodel", cmsserverhwmodel.getSingle());
	            	cmsskuconfigentity.addChildren("serversku", cmsserversku.getResult());
            	}
            	validateResult(result, e, cmsskuconfiguration, StateServer.SOURCE.CMS, type, id, startms, true);
           } else if ("SKU2".equalsIgnoreCase(type)) {
                Entity oentity = new Entity(Entity.ODB_SERVICE, "SKU", id.trim());
                StateServer.getInstance().SKUInfo(oentity, StateServer.SOURCE.ODB);
                validateResult(result, e, new EntityResult(oentity),
                    StateServer.SOURCE.ODB, type, id, startms, true);
                startms = System.currentTimeMillis();
                Entity centity = new Entity(Entity.CMS_SERVICE, "SKU", id.trim());
                StateServer.getInstance().SKUInfo(centity, StateServer.SOURCE.CMS);
                validateResult(result, e, new EntityResult(centity),
                    StateServer.SOURCE.CMS, type, id, startms, true);
            } else if ("Switches".equalsIgnoreCase(type)) {
               	String racklocation = id.trim();
               	List<Entity> switches = StateServer.getInstance().getRackSwitchesFromRack(racklocation, StateServer.SOURCE.DEFAULT);
               	if (switches != null && switches.size() > 0) {
               		List<Entity> cmsentities = new ArrayList<Entity>();
   	            	List<Entity> netdbentities = new ArrayList<Entity>();
   	            	for (Entity swt: switches) {
   	            	  EntityResult swtResult = StateServer.getInstance().asset(racklocation, swt.getName(), StateServer.SOURCE.DEFAULT);
   	            	  Entity swtentity = swtResult.getFirst();
   	            	  cmsentities.add(CMSUpdate.getSwitchDetails(swtentity, StateServer.SOURCE.DEFAULT));
   	            	  netdbentities.add(NetDbServer.getSwitchDetails(swtentity));
   	            	}
   	            	EntityResult netdb = new EntityResult();
   	            	netdb.setMetadata("NetDb-Query", netdbentities.get(0).get("query"));
   	            	netdb.setResult(netdbentities);
   	            	validateResult(result, e,
   	            	               netdb,
   	            	               StateServer.SOURCE.NETDB, type, id, startms, true);
   	            	startms = System.currentTimeMillis();
   	            	validateResult(result, e,
   	            	               new EntityResult(cmsentities),
   	            	               StateServer.SOURCE.CMS, type, id, startms, true);
               	}
               	r.getStatus().setStatusCode(PaasStatus.OK);
               	return r.finish(output, callback, "/dashboard/netdbdiff.jsp");
            }else {
                r.getStatus().setMessage("REPARO diff not available for type: " + type);
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(output, callback, "/dashboard/diff.jsp");
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, "Object " + type + " / " + id + " not found: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/diff.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/diff.jsp");
    }

    private void validateResult(EntityResult r, Entity e, 
        EntityResult data, StateServer.SOURCE source, 
        String type, String id, long startms, boolean singleton) {

        r.setMetadata(source.toString() + "-Performance", 
            DurationFormatUtils.formatDurationHMS(System.currentTimeMillis() - startms));

        if (data != null) {
            r.addMetadata(data.getMetadata());
            if (source == StateServer.SOURCE.CMS) {
                e.addChildren("cms", data.getResult());
            } else {
                e.addChildren("odb", data.getResult());
            }
        }

        if (!type.equalsIgnoreCase("Switches") &&(data == null || (data.getTotalNum() == 0) ||
            (singleton && data.getTotalNum() != 1))) {
            r.setMetadata(source.toString() + "-Failure", type + " " + id + " not found");
        }
    }
}

