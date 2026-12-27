package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.Consumes;
import javax.ws.rs.FormParam;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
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
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.AutoBSRRegisterRequest;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.RegisterAssetRequest;
import com.ebay.cloud.reparo.api.data.RegisterAssetResponse;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackProfile;
import com.ebay.cloud.reparo.jobs.cronjobs.AssetMetricSharkJob;
import com.ebay.cloud.reparo.jobs.cronjobs.RackBootstrapMetricSharkJob;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.snow.validation.TraceBootstrapResponse;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.marketplace.services.AckValue;

import net.sf.json.JSONException;
import net.sf.json.JSONObject;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

/**
 * Registration APIs
 */
@SwaggerDefinition(tags = @Tag(name = "Bootstrap",
        description = "Register and bootstrap new racks and assets (including ILOM/BMC setup) into CMS and Reparo, or unbootstrap them."))
@Api(value = "/bootstrap", tags = "Bootstrap")
@Path ("/bootstrap")
public class Bootstrap {

//	/**
//     * Register an asset (called by MINIOS after PXE boot).
//     *
//     * @param assetPayload   The register asset payload
//     * @param serial  The asset serial number
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//	@PUT
//	@Path("asset/{serial}")
//	@Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
//	@Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
//	public Response registerAsset(
//	    RegisterAssetRequest assetPayload,
//        @PathParam("serial") final String serial,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//		LOG.INFO(this, "Asset registration comes: " + serial);
//		RegisterAssetResponse response = new RegisterAssetResponse();
//	    EntityResponse r = new EntityResponse("registerAsset", serial, uriInfo, headers, request);
//	    r.setLabel(serial);
//	    r.setId(null);
//
//        if ("anonymous".equalsIgnoreCase(r.getUser())) {
//            r.setUser(PaasContext.getProperty("minios.auto.user", "minios_auto_user"));
//        }
//
//
//	    try {
//	        if (StringUtils.isEmpty(serial)) {
//	            return response.ResponseInIaasFormat(null, "Serial is null", r);
//	        }
//	        if (assetPayload == null) {
//	            return response.ResponseInIaasFormat(null, "RegisterAssetRequest is null", r);
//	        }
//
//	        if (StringUtils.isEmpty(assetPayload.getAssetInfo())) {
//	            return response.ResponseInIaasFormat(null, "AssetInfo is null", r);
//	        }
//
//	        EntityResult result = null;
//	        if (StateServer.getInstance().isHealthy(r)) {
//	        	try {
//	        		result = StateServer.getInstance().getUnDisposedAssetFromSerial(serial, StateServer.SOURCE.DEFAULT);
//	        	} catch (Exception e) {
//	        		return response.ResponseInIaasFormat(null, "No Asset found in DB with serial " + serial, r);
//	        	}
//
//	            if (result == null || result.getTotalNum() > 1) {
//	                return response.ResponseInIaasFormat(null, "No Asset found in DB with serial " + serial, r);
//	            }
//	            Entity asset = result.getSingle();
//	            String assetid = asset.getName();
//	            String racklocation = asset.contains(StateConstants.LOCATIONCODE) ? asset.get(StateConstants.LOCATIONCODE) : "";
//
//	            EntityResult rackresult = StateServer.getInstance().getRackFromLocation(racklocation, StateServer.SOURCE.DEFAULT);
//	            if (rackresult == null || rackresult.getTotalNum() > 1) {
//	                return response.ResponseInIaasFormat(null, "Rack Not found in DB - " + racklocation, r);
//	            }
//	            Entity rack = rackresult.getSingle();
//	            String rackid = rack.getName();
//
//	            //Tara: Commenting this block to enbale auto-bootstrap on pxe for any gear. Jun 9, 2015
//	            //Setting a configurable parameter to switch when needed. Jun 30, 2015
//	            if(!PaasContext.getBooleanProperty("loosegear.autobootstrap.enable", true)){
//	            	if ((!PaasContext.isPaypal()) && (!Validator.isStratusRack(rack.get(StateConstants.OWNER)))) {
//	 	               return response.ResponseInIaasFormat(null, "Not a Stratus Rack", r);
//	 	            }
//	            }
//
//
//	            //disbale this automation for tech refreshed assets
//	            if (!isAutoRegisterAllowed(rack)){
//	            	return response.ResponseInIaasFormat(null, "It is a tech refreshed or decom rack", r);
//	            }
//
//
//                /*
//                ** Possible optimization (tsambar):  IAAS compares the payload to the asset
//                ** quickly to see if there is a need to register the asset or if this was just
//                ** another PXE boot.  If nothing changed, it returns SUCCESS here without
//                ** forking a job.  Depending on load we might want to do the same.
//                ** Things that would require registerAsset job: no faultdomain,
//                ** max/reserved/used capacity not set, memory different?, no BMC value etc.
//                **
//                ** The existing PXE reset job clears fault domain and capacity for to force
//                ** the job...
//                */
//
//	            JobsManager.getInstance().registerAsset(r, rackid, assetid,
//                    null, null, assetPayload.getAssetInfo(), false,false,false);
//                if (r.getStatus().getStatusCode() != PaasStatus.OK) {
//	               return response.ResponseInIaasFormat(null,
//                        "Failed scheduling register asset: " + r.getStatus().getMessage(), r);
//                }
//
//	            if (StringUtils.isEmpty(r.getId())) {
//	               return response.ResponseInIaasFormat(null, "Failed to schedule register asset job", r);
//	            }
//	        }
//	    } catch (Exception e) {
//	        LOG.ERROR(this, e, "Asset registration failed: " + uriInfo.getPath());
//	        return response.ResponseInIaasFormat(null, "Error performing register asset - " + e.getMessage(), r);
//	    }
//
//	    return response.ResponseInIaasFormat(r.getId(), null, r);
//	}
//
	/**
     * Register an asset (called from spc).
     *
     * @param assetPayload   The register asset payload
     * @param serial  The asset serial number
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	@PUT
	@Path("asset_json/{serial}")
	@Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
	@Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
	public Response registerAsset_json(
	    String assetPayload, 
        @PathParam("serial") final String serial, 
        @Context HttpHeaders headers, 
        @Context HttpServletRequest request, 
        @Context UriInfo uriInfo) {
		RegisterAssetResponse response = new RegisterAssetResponse();
	    EntityResponse r = new EntityResponse("registerAsset", serial, uriInfo, headers, request);
	    r.setLabel(serial);
	    r.setId(null);
	    if ("anonymous".equalsIgnoreCase(r.getUser())) {
            r.setUser(PaasContext.getProperty("minios.auto.user", "minios_auto_user"));
        }
	    try {
	    	LOG.INFO(this, "Asset registration comes: " + serial);
	    	if (assetPayload == null) {
	            return response.ResponseInIaasFormat(null, "RegisterAssetRequest is null", r);
	    	}
		    JSONObject fact = retrieveFact(assetPayload);
		    if(null == fact){
		    	return response.ResponseInIaasFormat(null, "not valid payload ", r);
		    }
        	assetPayload = ConverterUtils.convertYamlStringFromJson(fact);
        	EntityResult result = null;
	        if (StateServer.getInstance().isHealthy(r)) {
	        	try {
	        		result = StateServer.getInstance().getUnDisposedAssetFromSerial(serial, StateServer.SOURCE.DEFAULT);
	        	} catch (Exception e) {
	        		return response.ResponseInIaasFormat(null, "No Asset found in DB with serial " + serial, r);
	        	}
	        	
	            if (result == null || result.getTotalNum() > 1) {
	                return response.ResponseInIaasFormat(null, "No Asset found in DB with serial " + serial, r);
	            }
	            Entity asset = result.getSingle();
	            String assetid = asset.getName();
	            String racklocation = asset.contains(StateConstants.LOCATIONCODE) ? asset.get(StateConstants.LOCATIONCODE) : "";

	            EntityResult rackresult = StateServer.getInstance().getRackFromLocation(racklocation, StateServer.SOURCE.DEFAULT);
	            if (rackresult == null || rackresult.getTotalNum() > 1) {
	                return response.ResponseInIaasFormat(null, "Rack Not found in DB - " + racklocation, r);
	            }
	            Entity rack = rackresult.getSingle();
	            String rackid = rack.getName();
	            
	            //Tara: Commenting this block to enbale auto-bootstrap on pxe for any gear. Jun 9, 2015
	            //Setting a configurable parameter to switch when needed. Jun 30, 2015
	            if(!PaasContext.getBooleanProperty("loosegear.autobootstrap.enable", true)){
	            	if ((!PaasContext.isPaypal()) && (!Validator.isStratusRack(rack.get(StateConstants.OWNER)))) {
	 	               return response.ResponseInIaasFormat(null, "Not a Stratus Rack", r);
	 	            }
	            }
	            
	            //disbale this automation for tech refreshed assets
	            if (!isAutoRegisterAllowed(rack)){
	            	return response.ResponseInIaasFormat(null, "It is a tech refreshed or decom rack", r);
	            }
	            
	            JobsManager.getInstance().registerAsset(r, rackid, assetid, 
                    null, null, assetPayload, false,true,false);
                if (r.getStatus().getStatusCode() != PaasStatus.OK) {
	               return response.ResponseInIaasFormat(null, 
                        "Failed scheduling register asset: " + r.getStatus().getMessage(), r);
                }

	            if (StringUtils.isEmpty(r.getId())) {
	               return response.ResponseInIaasFormat(null, "Failed to schedule register asset job", r);
	            }
	        }
	        
	    } catch (Exception e) {
	        LOG.ERROR(this, e, "Asset registration failed: " + uriInfo.getPath());
	        return response.ResponseInIaasFormat(null, "Error performing register asset - " + e.getMessage(), r);
	    }
	    return response.ResponseInIaasFormat(r.getId(), null, r);
	}
	
	
	
//	/**
//     * Register an asset (called from spc).
//     *
//     * @param assetPayload   The register asset payload
//     * @param serial  The asset serial number
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//	@PUT
//	@Path("update_asset_json/{serial}")
//	@Consumes({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
//	@Produces({MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML})
//	public Response updateAsset_json(
//	    String assetPayload,
//        @PathParam("serial") final String serial,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//		RegisterAssetResponse response = new RegisterAssetResponse();
//	    EntityResponse r = new EntityResponse("updateAsset", serial, uriInfo, headers, request);
//	    r.setLabel(serial);
//	    r.setId(null);
//	    if ("anonymous".equalsIgnoreCase(r.getUser())) {
//            r.setUser(PaasContext.getProperty("minios.auto.user", "minios_auto_user"));
//        }
//	    try {
//	    	if (assetPayload == null) {
//	            return response.ResponseInIaasFormat(null, "UpdateAssetRequest is null", r);
//	    	}
//		    JSONObject fact = retrieveFact(assetPayload);
//		    if(null == fact){
//		    	return response.ResponseInIaasFormat(null, "not valid payload ", r);
//		    }
//        	assetPayload = ConverterUtils.convertYamlStringFromJson(fact);
//        	EntityResult result = null;
//	        if (StateServer.getInstance().isHealthy(r)) {
//	        	try {
//	        		result = StateServer.getInstance().getUnDisposedAssetFromSerial(serial, StateServer.SOURCE.DEFAULT);
//	        	} catch (Exception e) {
//	        		return response.ResponseInIaasFormat(null, "No Asset found in DB with serial " + serial, r);
//	        	}
//
//	            if (result == null || result.getTotalNum() > 1) {
//	                return response.ResponseInIaasFormat(null, "No Asset found in DB with serial " + serial, r);
//	            }
//	            Entity asset = result.getSingle();
//	            String assetid = asset.getName();
//	            String racklocation = asset.contains(StateConstants.LOCATIONCODE) ? asset.get(StateConstants.LOCATIONCODE) : "";
//
//	            EntityResult rackresult = StateServer.getInstance().getRackFromLocation(racklocation, StateServer.SOURCE.DEFAULT);
//	            if (rackresult == null || rackresult.getTotalNum() > 1) {
//	                return response.ResponseInIaasFormat(null, "Rack Not found in DB - " + racklocation, r);
//	            }
//	            Entity rack = rackresult.getSingle();
//	            String rackid = rack.getName();
//
//	            //Tara: Commenting this block to enbale auto-bootstrap on pxe for any gear. Jun 9, 2015
//	            //Setting a configurable parameter to switch when needed. Jun 30, 2015
//	            if(!PaasContext.getBooleanProperty("loosegear.autobootstrap.enable", true)){
//	            	if ((!PaasContext.isPaypal()) && (!Validator.isStratusRack(rack.get(StateConstants.OWNER)))) {
//	 	               return response.ResponseInIaasFormat(null, "Not a Stratus Rack", r);
//	 	            }
//	            }
//
//	            //disbale this automation for tech refreshed assets
//	            if (!isAutoRegisterAllowed(rack)){
//	            	return response.ResponseInIaasFormat(null, "It is a tech refreshed or decom rack", r);
//	            }
//
//	            JobsManager.getInstance().updateAsset(r, rackid, assetid,
//                    null, null, assetPayload, false,true,false);
//                if (r.getStatus().getStatusCode() != PaasStatus.OK) {
//	               return response.ResponseInIaasFormat(null,
//                        "Failed scheduling update asset: " + r.getStatus().getMessage(), r);
//                }
//
//	            if (StringUtils.isEmpty(r.getId())) {
//	               return response.ResponseInIaasFormat(null, "Failed to schedule update asset job", r);
//	            }
//	        }
//
//	    } catch (Exception e) {
//	        LOG.ERROR(this, e, "Asset update failed: " + uriInfo.getPath());
//	        return response.ResponseInIaasFormat(null, "Error performing update asset - " + e.getMessage(), r);
//	    }
//	    return response.ResponseInIaasFormat(r.getId(), null, r);
//	}
	
	/**
	 * 
	 * @param payload
	 * @return
	 */
	public static JSONObject retrieveFact(String payload){
		try {
			JSONObject payloadJsonObject;
			payloadJsonObject = JSONObject.fromObject(payload);
			JSONObject fact = null;
                        // the complex conditions here is to be compatible with 
                        // various cases caused by foreman version changes
			if(payloadJsonObject.containsKey("facts_hash")){
				fact = payloadJsonObject.getJSONObject("facts_hash");
			}else if(payloadJsonObject.containsKey("discovered_host")){
				JSONObject discoveredJsonObject = payloadJsonObject.getJSONObject("discovered_host");
				 if(discoveredJsonObject.containsKey("facts_hash")){
					 fact = discoveredJsonObject.getJSONObject("facts_hash");
				 }else if(discoveredJsonObject.containsKey("host")){
					 fact = discoveredJsonObject.getJSONObject("host").getJSONObject("facts_hash");
				 }
			}
			if(fact==null) {
				LOG.ERROR(Bootstrap.class, "not valid payload");
			}
        	return fact;
		} catch (JSONException e) {
			LOG.ERROR(Bootstrap.class, "not valid payload");
		}
		return null;
	}

    private boolean isAutoRegisterAllowed(Entity rack) {
		if (rack!=null){
			if (StateServerUtil.LIFECYCLESTATUS.decom.toString().equalsIgnoreCase(rack.get("lifeCycleState")) 
			&& StateServerUtil.HEALTHSTATUS.SeeDetail.toString().equalsIgnoreCase(rack.get(StateConstants.ADMINSTATUS))){
				return false;
			}else{
				return true;
			}
		}
		return true;
	}


	/**
     * Register an asset via UI
     *
     * @param rackid The rack the asset belongs to.
     * @param assetid  The asset to bootstrap
     * @param reservedResource   Reserved resource to associate the rack with.
     * @param resourceCapability   Resource capability to associate the rack with: Production | QA | Staging | Sandbox | Secure
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param movetoironic Form parameter: movetoironic
     * @param runBurnin Form parameter: runBurnin
     * @param runHWValidation Form parameter: runHWValidation
     * @param runFWUpgrade Form parameter: runFWUpgrade
     * @param runpxe Form parameter: runpxe
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("registerasset/{rackid}/{assetid}")
    @Produces("application/json")
    public Response registerAsset(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String assetid,
        @FormParam("reservedResource") String reservedResource,
        @FormParam("resourceCapability") String resourceCapability,
        @FormParam("movetoironic") String movetoironic,
        @FormParam("runBurnin") String runBurnin,
        @FormParam("runHWValidation") String runHWValidation,
        @FormParam("runFWUpgrade") String runFWUpgrade,
        @FormParam("runpxe") String runpxe,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("registerAsset", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            String reserved = null;
            if (!StringUtils.isBlank(reservedResource) && !reservedResource.equals("-1")) {
                reserved = reservedResource;
            }

            String capability = null;
            if (!StringUtils.isBlank(reservedResource) && !reservedResource.equals("-1")) {
                capability = PaasContext.getProperty("ResourceCapability." + 
                    resourceCapability + ".description");
            }

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(rackid, false,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", rackid));
                Entity rack = result.getSingle();
                // EVAL racks allowed not to be stratus racks
                Validate.isTrue(PaasContext.isPaypal() || Validator.isStratusRack(rack.get(StateConstants.OWNER)) ||
                    r.hasPermission(request, true),
                    "Rack has to be stratus managed or you must be an administrator to perform register operations");
                JobsManager.getInstance().registerAsset(r, rackid, assetid, 
                    reserved, capability, null, ServletUtils.parseBoolean(movetoironic), null, ServletUtils.parseBoolean(runBurnin),ServletUtils.parseBoolean(runHWValidation),ServletUtils.parseBoolean(runFWUpgrade),false,ServletUtils.parseBoolean(runpxe));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset bootstrap failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
  
    /**
     * Unbootstrap target: If target is rack, sets rack life cycle state to sunset and unregisters 
     * all assets by calling unregister asset api. Removes cache, reserved resource capacity and finally 
     * validates if rack is decommed and sets the rack life cycle state to decom. If target is asset, 
     * it does everything mentioned before except rack level activities
     *
     * @param id  The target to be unbootstrapped
     * @param openticket  Should a DECOM Trace ticket be opened on success: true | false (default false)
     * @param reason  The reason the target is being unbootstrapped.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param disposition Form parameter: disposition
     * @param scrub Form parameter: scrub
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("unbootstrap/{id}")
    @Produces("application/json")
    public Response unbootstrap(
        @PathParam("id") String id,
        @FormParam("openticket") String openticket,
        @FormParam("disposition") String disposition,
        @FormParam("scrub") String scrub,
        @FormParam("reason") String reason,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	EntityResponse r = new EntityResponse("unbootstrap", id, uriInfo, headers, request);
        r.setLabel(id);
        
        try {
            Validate.notEmpty(id, "id may not be empty. It should be either rack or asset id");
            Validate.notEmpty(reason, "unbootstrap reason may not be empty");
            Validate.isTrue((Validator.isRack(id) || Validator.isAsset(id)) , 
                    "The rack/asset is malformed (i.e. LVS:LVS01:01-400:16:05 | ASSET00225250)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            EntityResult result = null;
            String rackid = null;
            String assetid = null;
            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {
                if (Validator.isRack(id)) {
                    rackid = id;
                    result = StateServer.getInstance().rack(id.trim(), true,
                            StateServer.SOURCE.DEFAULT);
                    Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", id));
                    Entity rack = result.getSingle();
                    Racks.rackExtensions(r.getSource(), rack); 
                } else {
                    //retrieve the rack id from index
                    
                    EntityResult assetResult = StateServer.getInstance().asset(rackid, id, 
                            StateServer.SOURCE.DEFAULT);
                    r.setResult(assetResult);
                    Entity assetEntity = assetResult.getSingle();
                    String locationcode = assetEntity.get(StateConstants.LOCATIONCODE);
                    rackid = Validator.getRack(locationcode);
                    assetid = id;
                    
                    //once we get rack id, populate asset attributes
                    result = StateServer.getInstance().asset(rackid, id, 
                            StateServer.SOURCE.DEFAULT);
                    r.setResult(result);
                    Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Asset '%s' doesn't exist in CMS", id));
                    Entity asset = result.getSingle();
                    Assets.assetExtensions(r.getSource(), asset);
                }
                r.setResult(result);
                JobsManager.getInstance().unbootstrap(r, rackid, assetid, 
                    ServletUtils.parseBoolean(openticket), disposition, ServletUtils.parseBoolean(scrub), reason);
                return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Unbootstrap target failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/rack.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/rack.jsp");
    }
    
    /**
     * Bootstrap rack - validates rack profile, runs rack report. Assets tries to register if not already registered and
     * finally validates the whole rack if it is completely bootstrapped.
     *
     * @param id   target to bootstrap rack - racklocation or rack mo name
     * @param ticketid  (optional)Bootstrap SRSV ticket that needs to be close if all assets are bootstrapped
     * @param profile   (optional)rack profile for validation purpose
     * @param reservedResource   Reserved resource to associate the rack with.
     * @param resourceCapability   Resource capability to associate the rack with: Production | QA | Staging | Sandbox | Secure
    * @param bootstrapPassCriteria   Percentage of assets that must pass to bootstrap rack.
     * @param createCompute Test create compute on an asset. True/False
     * @param validateRack Run rack validation. True/False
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
    @Path("rack/{id}")
    @Produces("application/json")
    public Response bootstrap(
        @PathParam("id") String id,
        @FormParam("ticketid") String ticketid,
        @FormParam("profile") String profile,
        @FormParam("reservedResource") String reservedResource,
        @FormParam("resourceCapability") String resourceCapability,
        @FormParam("bootstrapPassCriteria") String bootstrapPassCriteria,
        @FormParam("createCompute") String createCompute,
        @FormParam("validateRack") String validateRack,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("bootstrap", id, uriInfo, headers, request);
        if(StringUtils.isBlank(reservedResource) || StringUtils.isBlank(profile) || StringUtils.isBlank(ticketid)){
        	LOG.DEBUG(this, "Input missing. Rack id: "+id+" profile: "+profile+" reserved resource: "+reservedResource+" ticketid: "+ticketid);
        }
        try {
            Validate.notEmpty(id, "id may not be empty. It should be a rack id");
            id = Validator.isRack(id) ? id : Validator.getRack(id);
            r.setLabel(id);
            Validate.isTrue((Validator.isRack(id)) ,
                "The rack/asset is malformed (i.e. LVS:LVS01:01-400:16:05 )");
            Validate.notEmpty(reservedResource,
                "Reserved Resource may not be empty. Please provide a valid Reserved Resource");
            Validate.isTrue(!(reservedResource.equals("-1")),
        		"Please select Reserved Resource from the list");
            Validate.notEmpty(profile, "Rack profile cannot be empty");
	        Validate.isTrue(ValidateRackProfile.isValidStratusProfile(profile), "Not a valid rack profile");

            String capability = null;
            if (StringUtils.isNotBlank(resourceCapability)) {
            	 capability = PaasContext.getProperty("ResourceCapability." +
            			 resourceCapability + ".description");
            	 Validate.notEmpty(capability,
            			 "Resource Capability does not map to a valid model value: " + resourceCapability);
        	}

            LOG.DEBUG(this, "All validations passed going for permissions. ");
            if (!r.hasPermission(request, true)) {
            	LOG.DEBUG(this, "Failed validating permissions.");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            LOG.DEBUG(this, "Succesfully validated permissions.");

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(id.trim(),
                    false, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", id));
                Entity rack = result.getSingle();
                Racks.rackExtensions(r.getSource(), rack);
                r.setResult(result);
                boolean compute = true;
                if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) {
                	compute = ServletUtils.parseBoolean(createCompute);
                }
                JobsManager.getInstance().bootstrap(r, id, ticketid, profile,
                    reservedResource, capability, bootstrapPassCriteria, !compute, ServletUtils.parseBoolean(validateRack),false, false);
                return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Bootstrap rack failure: " + uriInfo.getPath());
            LOG.ERROR(this, "Error during bootstrap rack: "+e.getMessage());
            return r.finish(output, callback, "/dashboard/rack.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/rack.jsp");
    }



    /**
     * Quick bootstrap rack by id.
     *
     * @param id Path parameter: id
     * @param reservedResource Path parameter: rr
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
    @Path("rack/{id}/{rr}")
    @Produces("application/json")
    public Response quickbootstrap(
        @PathParam("id") String id,
        @PathParam("rr") String reservedResource,
        @QueryParam("output") String output,
		@QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("bootstrap", id, uriInfo, headers, request);
        try {
            Validate.notEmpty(id, "id may not be empty. It should be a rack id");
            id = Validator.isRack(id) ? id : Validator.getRack(id);
            r.setLabel(id);
            Validate.isTrue((Validator.isRack(id)) ,
                "The rack/asset is malformed (i.e. LVS:LVS01:01-400:16:05 )");
            Validate.notEmpty(reservedResource,
                "Reserved Resource may not be empty. Please provide a valid Reserved Resource");
            if (!r.hasPermission(request, true)) {
            	LOG.DEBUG(this, "Failed validating permissions.");
                return r.finish(output, callback, "/dashboard/index.jsp");
            }
            LOG.DEBUG(this, "Succesfully validated permissions.");

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(id.trim(),
                    false, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", id));
                Entity rack = result.getSingle();
                Racks.rackExtensions(r.getSource(), rack);
                r.setResult(result);
                JobsManager.getInstance().bootstrap(r, id, null, null, reservedResource, null, null, true, false, true, false);
                return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "quickbootstrap rack failure: " + uriInfo.getPath());
            LOG.ERROR(this, "Error during quickbootstrap rack: "+e.getMessage());
            return r.finish(output, callback, "/dashboard/rack.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/rack.jsp");
    }

	/**
     * Kick off a fix Lom job for the asset specified to match the ip and fqdn 
     * to DHCP and DNS respectively. Called to fixup assets that have LOM IP 
     * conflicts or were not registered correctly to begin with.
	 * 
	 * @param rackid The rack the asset belongs to.
     * @param assetid  The asset to fix ilom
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
	@Path("ilom/{rackid}/{assetid}")
	@Produces("application/json")
	public Response fixNodeLom(
			@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo){

		EntityResponse r = new EntityResponse("faultyNodeLom",
				assetid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (!r.hasPermission(request, false)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {

				EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
						StateServer.SOURCE.DEFAULT);
				Validate.isTrue((result.getTotalNum() == 1),
						String.format("Asset '%s' doesn't exist in CMS", assetid));
				
				Entity asset = result.getSingle();

				if (asset != null) {
					String mfg = asset.get(StateConstants.MANUFACTURER);
					String mac = asset.get(StateConstants.MAC);
					String ethmac = asset.get(StateConstants.ETHMAC);
					BMC lomdetails = new BMC(rackid, assetid, mfg, mac, ethmac, null, asset.get(StateConstants.BMC_IPADDRESS), null);
					r.setResult(result);
                    JobsManager.getInstance().fixFaultyLom(r, assetid, 
                        rackid, assetid, lomdetails.getLOMIP(), 
                        asset.get(StateConstants.CLASS_OF_SERVICE), 
                        mfg,mac,ethmac);

				} 
				return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/asset.jsp");
	}
	
	/**
     * Kick off a fix Lom job for the asset specified to match the ip and fqdn 
     * to DHCP and DNS respectively. Called to fixup assets that have LOM IP 
     * conflicts or were not registered correctly to begin with.
	 * 
	 * @param rackid The rack the asset belongs to.
     * @param assetid  The asset to fix ilom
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
	@Path("ilomrecursive/{rackid}/{assetid}")
	@Produces("application/json")
	public Response fixNodeLomRecursive(
			@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo){

		EntityResponse r = new EntityResponse("faultyNodeLom",
				assetid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (!r.hasPermission(request, false)) {
				return r.finish(output, callback, "/dashboard/index.jsp");
			}

			if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {
				
				String rack = StateServer.getInstance().rackOnAsset(assetid);
				
				EntityResult result = StateServer.getInstance().asset(rack, assetid, 
						StateServer.SOURCE.DEFAULT);
				Validate.isTrue((result.getTotalNum() == 1),
						String.format("Asset '%s' doesn't exist in CMS", assetid));
				r.setResult(result);
				Entity asset = result.getSingle();

				if (asset != null) {
					String mfg = asset.get(StateConstants.MANUFACTURER);
					String mac = asset.get(StateConstants.MAC);
					String ethmac = asset.get(StateConstants.ETHMAC);
					BMC lomDetails = new BMC(rackid, assetid, mfg, mac,ethmac,null,null,null);
					String dhcpIp = lomDetails.getLOMIP();

					Validate.notEmpty(dhcpIp, "DHCP IP not found for mac: "+mac);
                    JobsManager.getInstance().fixFaultyLomRecursive(r, assetid, 
                        rackid, assetid, dhcpIp, 
                        asset.get(StateConstants.CLASS_OF_SERVICE), 
                        mfg,mac,ethmac);

				} 
				return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/asset.jsp");
	}

//    /**
//     * Auto-Bootstrap rack - called from trace
//     *
//     * @param autobsrReq   Auto registration request
//     * @param location   Rack location
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("tracebootstrap/rack/{location}")
//    @Consumes({ MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML })
//    @Produces({ MediaType.APPLICATION_JSON, MediaType.APPLICATION_XML })
//    public TraceBootstrapResponse tracebootstrap(
//        AutoBSRRegisterRequest autobsrReq,
//        @PathParam("location") String location,
//        @QueryParam("output") String output,
//		@QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//	    	TraceBootstrapResponse  traceResponse = new TraceBootstrapResponse();
//	    	traceResponse.setAck(AckValue.SUCCESS);
//	        EntityResponse r = new EntityResponse("tracebootstrap", location, uriInfo, headers, request);
//
//	        if ("anonymous".equalsIgnoreCase(r.getUser())) {
//	            r.setUser(PaasContext.getProperty("trace.auto.user", "trace_auto_user"));
//	        }
//
//	       try{
//		        if (autobsrReq == null || !autobsrReq.isValid()) {
//		        	traceResponse.setErrorMessage("Request malformed or null");
//		        	return traceResponse;
//		        }
//		        String ticketid = autobsrReq.getTicketid();
//		        String profile = autobsrReq.getProfile();
//		        String reservedResource = autobsrReq.getReservedResource();
//		        String resourceCapability = autobsrReq.getResourceCapability();
//		        String bootstrapPassCriteria = autobsrReq.getBootstrapPassCriteria();
//
//		        r.setLabel(location);
//		        location = Validator.isRack(location) ? location : Validator.getRack(location);
//
//		        Validate.notEmpty(profile, "Rack profile cannot be empty");
//		        Validate.isTrue(ValidateRackProfile.isValidStratusProfile(profile), "Not a valid rack profile");
//		        Validate.isTrue(PaasContext.getListProperty("ReservedResources.available").contains(reservedResource),"Not a valid reserved resource");
//
//		        String capability = null;
//		        if (StringUtils.isNotBlank(resourceCapability)) {
//		        	 capability = PaasContext.getProperty("ResourceCapability." +
//		        			 resourceCapability + ".description");
//		        	 Validate.notEmpty(capability,
//		        			 "Resource Capability does not map to a valid model value: " + resourceCapability);
//		    	}
//		        if (StateServer.getInstance().isHealthy(r) &&
//		            JobsManager.getInstance().isHealthy(r)) {
//		            EntityResult result = StateServer.getInstance().rack(location.trim(),
//		                false, StateServer.SOURCE.DEFAULT);
//		            Validate.isTrue((result.getTotalNum() == 1),
//		                String.format("Rack '%s' doesn't exist in CMS", location));
//		            Entity rack = result.getSingle();
//		            Racks.rackExtensions(r.getSource(), rack);
//		            r.setResult(result);
//		            JobsManager.getInstance().bootstrap(r, location, ticketid, profile,
//		                reservedResource, capability, bootstrapPassCriteria, false, false, false, false);
//		            if(StringUtils.containsIgnoreCase(r.getId(), "job")){
//		            	traceResponse.setJobId(r.getId());
//		            } else {
//		            	traceResponse.setJobId("None");
//		            	traceResponse.setErrorMessage(r.getStatus().getErrorMessage());
//		            	EmailClient.getInstance().sendHTML("Auto bootstrap failed: "+location, "Trace response generated: "+traceResponse, "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
//		            }
//
//		        }
//	    } catch (Exception e) {
//	        LOG.ERROR(this, e, "Trace Bootstrap rack failure: " + e.getMessage());
//	        traceResponse.setJobId("None");
//	        traceResponse.setErrorMessage("Bootstrap rack failure: "+e.getMessage());
//	        EmailClient.getInstance().sendHTML("Auto bootstrap failed: "+location, "Trace response generated: "+traceResponse+" Exception: "+e.getMessage(), "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
//	    }
//	    return traceResponse;
//
//    }
    
    
//    /**
//     * Validate Payload with SKU Model
//     *
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @POST
//    @Path("payloadvalidate")
//    @Produces("application/json")
//    public Response payloadvalidate(
//        @FormParam("payload") final String payload,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//        LOG.DEBUG(this, "Reached payload validate");
//        EntityResponse r = new EntityResponse("payloadvalidate", null, uriInfo, headers, request);
//        try {
//            Validate.isTrue(StringUtils.isNotBlank(payload) , "Payload is empty");
//            SKUReport skureport = new SKUReport(payload);
//            skureport.run("payloadvalidateAPI_"+r.getUser());
//            r.getStatus().setStatusCode(PaasStatus.OK);
//            r.setResult(new EntityResult(skureport.getStatus()));
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Payload validation failed: " + uriInfo.getPath());
//            return r.finish("json", null, null, e);
//        }
//        return r.finish("json", null, null);
//    }

}

