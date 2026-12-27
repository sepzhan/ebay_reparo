package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map.Entry;
import java.util.Objects;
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

import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.payload.*;
import com.ebay.cloud.reparo.util.ProcessPayload;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.multisku.SKUManager;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONException;
import net.sf.json.JSONObject;

/**
 * CMS query
 */
@SwaggerDefinition(tags = @Tag(name = "SKU",
        description = "Hardware SKU (model) validation, SKU definition reload, and expected BIOS/BMC firmware versions per SKU and the assets matching them."))
@Api(value = "/sku", tags = "SKU")
@Path ("/sku")
public class SKU {

    /**
     * Validate SKU details of a given asset.
     *
     * @param rackid  The rackid to which the asset resides
		* @param assetid  The assetid identifies the asset metadata to retrieve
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
    @Path("validate/{rackid}/{assetid}")
    @Produces("application/json")
    public Response skuvalidate(
        @PathParam("rackid") final String rackid,
		@PathParam("assetid") final String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("skuvalidate", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
        r.setParent(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

            if (StateServer.getInstance().isHealthy(r)) {
				EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
                        StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
					String.format("Asset '%s' doesn't exist in CMS", assetid));
                Entity asset = result.getSingle();
                Assets.assetExtensions(r.getSource(), asset);
                SKUReport skureport = new SKUReport(rackid, asset);
	            String facts_url = null;
	            try {
		            String assetName = asset.getName();
		            String miniOSMac = "mac" + asset.get(StateConstants.ETHMAC).replace(":", "").toLowerCase();
		            String spc = SPCCommonService.spcEndpointByAssetId(assetName, null, "spc_fqdn");
		            LOG.INFO(this, "facts url loaded spc "+spc+" by assetid :" + assetName);
		            try {
			            if (StringUtils.isBlank(spc)) {
				            // fall over to rack level
				            EntityResult spcResult = StateServer.getInstance().getPolicyGroupByRack(rackid);
				            if (null != spcResult) {
					            for (Entity entity : spcResult.getResult()) {
						            spc = SPCCommonService.spcEndpoint(entity);
						            if(StringUtils.isNotBlank(spc)){
							            LOG.INFO(this, "facts url loaded spc "+spc+" from rack level for asset :" + assetid);
							            break;
						            }
					            }
				            }
			            }
			            // fall over to old payload
			            if(StringUtils.isBlank(spc)){
				            StorageManager storageManager = StorageFactory.createStorageManager();
				            PayloadPersistService persistService = new DefaultPayloadPersist(storageManager);
				            PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(assetName);
				            if (null != payloadRecord) {
					            String factsyaml = payloadRecord.getPayload();
					            ProcessPayload converter = new ProcessPayload(factsyaml);
					            spc = converter.getSpcEpUrl();
					            if(StringUtils.isNotBlank(spc)){
						            LOG.INFO(this, "facts url loaded spc "+spc+" from old payload for asset:"+assetName);
					            }
				            }
			            }
		            } catch (Exception ignore) {}

		            if (StringUtils.isNotBlank(spc)) {
			            if (spc.startsWith("http://") || spc.startsWith("https://")) {
				            spc = spc.replaceFirst("^(http://|https://)", "");
			            }
			            spc = spc.split(":")[0];
			            facts_url = "http://" + spc + ":8000/hooks/" + miniOSMac + ".json";
			            skureport.addStatus("facts_url", facts_url);
			            LOG.INFO(this, "sku validate facts url: " + facts_url);
		            } else {
			            skureport.addStatus("facts_url", facts_url);
			            LOG.INFO(this, "error spc: " + spc + ", error sku validate facts url: " + facts_url);
		            }
	            } catch (Exception ex) {
		            LOG.ERROR(this, "Failure processing Facts url: " + facts_url +
				            " Error: " + ex.getMessage());
	            }
                skureport.run("skuvalidateAPI_"+r.getUser());
                asset.addChild("multisku", skureport.getStatus());
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/skuvalidate.jsp");
    }
    
    
	/**
	 * Do SKU validate
	 *
	 * @param payload Form parameter: payload
	 * @param skuname Form parameter: skuname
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
    @POST
	@Path("validate")
	@Produces("application/json")
	public Response validatePayload(			
			@FormParam("payload") final String payload,
			@FormParam("skuname") final String skuname,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

    	EntityResponse r = new EntityResponse("skuvalidate", skuname, uriInfo, headers, request);
        
        try {            
            Validate.notEmpty(payload, "payload may not be empty");	       
            SKUReport skureport = new SKUReport(payload, skuname);
            skureport.run("validatePayloadAPI_"+r.getUser());    
            Entity asset = new Entity(Entity.MULTISKU_SERVICE, "SkuConfiguration", skuname);
            asset.addChild("multisku", skureport.getStatus());
            EntityResult result = new EntityResult();
            result.setResult(asset);
            r.setResult(result);
            r.getStatus().setStatusCode(PaasStatus.OK);        
        } catch (Exception e) {
            LOG.ERROR(this, e, "sku validate failure "+skuname);
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/skuvalidate.jsp");
	}
    
    /**
     * Reload SKU details to cache
     * 
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("reload")
    @Produces("application/json")
    public Response reloadsku(
    		@QueryParam("callback") String callback,
    		@Context HttpHeaders headers,
    		@Context HttpServletRequest request,
    		@Context UriInfo uriInfo) {
    	EntityResponse r = new EntityResponse("reloadsku", null, uriInfo, headers, request);
    	try {
    	    EntityResult result = SKUManager.getInstance().loadSKUInfo(true);
    	    if (result == null) {
    	        LOG.WARN(this, "Failed to reload sku details (response null)");
    	    } 
    	    r.setResult(result);
    	    r.getStatus().setStatusCode(PaasStatus.OK);
    	} catch (Exception e) {
    	    LOG.ERROR(this, e, "Sku reload failure: " + uriInfo.getPath());
    	    return r.finish(callback, e);
    	}
    	return r.finish(callback);
    }

    /**
     * Get firmware version(s) for a given SKU (both bios and bmc).
     *
     * @param skuname The SKU configuration name
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request.
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the JSON status object
     */
    @GET
    @Path("{skuname}/firmware")
    @Produces("application/json")
    public Response skuFirmware(
    		@PathParam("skuname") final String skuname,
    		@QueryParam("callback") String callback,
    		@Context HttpHeaders headers,
    		@Context HttpServletRequest request,
    		@Context UriInfo uriInfo) {
    	return skuFirmware(skuname, null, callback, headers, request, uriInfo);
    }

    /**
     * Get firmware version for a given SKU, filtered to a single type.
     *
     * @param skuname The SKU configuration name
     * @param firmwareType Firmware type to return: bios | bmc. If null, both biosVersion and bmcVersion are returned.
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request.
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the JSON status object
     */
    @GET
    @Path("{skuname}/firmware/{type}")
    @Produces("application/json")
    public Response skuFirmware(
    		@PathParam("skuname") final String skuname,
    		@PathParam("type") final String firmwareType,
    		@QueryParam("callback") String callback,
    		@Context HttpHeaders headers,
    		@Context HttpServletRequest request,
    		@Context UriInfo uriInfo) {

    	EntityResponse r = new EntityResponse("skuFirmware", skuname, uriInfo, headers, request);
    	r.setLabel(skuname);
    	try {
    		Validate.notEmpty(skuname, "skuname may not be empty");
			boolean isFirmwareTypeOptional = true;
    		String resolvedFirmwareType = resolveFirmwareType(firmwareType, isFirmwareTypeOptional);
    		boolean isFirmwareTypeMissing = Objects.isNull(resolvedFirmwareType);
    		boolean isFirmwareTypeBios = "bios".equals(resolvedFirmwareType);
    		boolean isFirmwareTypeBmc = "bmc".equals(resolvedFirmwareType);

    		EntityResult skuResult = StateServer.getInstance().getSkuConfiguration(skuname, StateServer.SOURCE.DEFAULT);
    		Entity skuConfig = (skuResult != null) ? skuResult.getSingle() : null;
    		Validate.notNull(skuConfig, String.format("Sku '%s' not found", skuname));

    		Entity firmware = new Entity(Entity.MULTISKU_SERVICE, "SkuConfiguration", skuname);
    		if (isFirmwareTypeMissing || isFirmwareTypeBios) {
    			firmware.set("biosVersion", extractFirmwareVersion(skuname, "biosVersion", skuConfig.get(StateConstants.BIOS_VERSIONS)));
    		}
    		if (isFirmwareTypeMissing || isFirmwareTypeBmc) {
    			firmware.set("bmcVersion", extractFirmwareVersion(skuname, "bmcVersion", skuConfig.get(StateConstants.BMC_VERSIONS)));
    		}

    		EntityResult result = new EntityResult();
    		result.setResult(firmware);
    		r.setResult(result);
    		r.getStatus().setStatusCode(PaasStatus.OK);
    	} catch (Exception e) {
    		LOG.ERROR(this, e, "Sku firmware query failure: " + uriInfo.getPath());
    		return r.finish(callback, e);
    	}
    	return r.finish(callback);
    }

    /** Asset fields returned by {@link #skuFirmwareAssets}, per the index field names in StateConstants. */
    private static final String[] ASSET_INFO_FIELDS = {
    		StateConstants.ASSETID,
    		StateConstants.RESERVED_RESOURCE,
    		StateConstants.SKU,
    		StateConstants.CAPACITY_STATE,
    		StateConstants.CAPACITY_SUBSTATE,
    		StateConstants.COMPUTETYPE,
    		StateConstants.HEALTHSTATUS,
    		StateConstants.ADMINSTATUS,
    		StateConstants.BIOSVERSION,
    		StateConstants.BMCVERSION
    };

    /**
     * List the assets running a given SKU with a given firmware (bios/bmc) version, as seen in the
     * asset index.
     *
     * @param skuname The SKU configuration name
     * @param type Firmware type to match: bios | bmc
     * @param version Firmware version to match (required)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request.
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the JSON status object, with one entity per matching asset
     */
    @GET
    @Path("{skuname}/firmware/{type}/{version}")
    @Produces("application/json")
    public Response skuFirmwareAssets(
    		@PathParam("skuname") final String skuname,
    		@PathParam("type") final String type,
    		@PathParam("version") final String version,
    		@QueryParam("callback") String callback,
    		@Context HttpHeaders headers,
    		@Context HttpServletRequest request,
    		@Context UriInfo uriInfo) {

    	EntityResponse r = new EntityResponse("skuFirmwareAssets", skuname, uriInfo, headers, request);
    	r.setLabel(skuname);
    	try {
    		Validate.notEmpty(skuname, "skuname may not be empty");
    		Validate.notEmpty(version, "version may not be empty");
    		Validate.isTrue(!StringUtils.containsAny(skuname, ",:"), "skuname may not contain ',' or ':'");
    		Validate.isTrue(!StringUtils.containsAny(version, ",:"), "version may not contain ',' or ':'");
			boolean isFirmwareTypeOptional = false;
    		String resolvedFirmwareType = resolveFirmwareType(type, isFirmwareTypeOptional);
    		String versionField = "bios".equals(resolvedFirmwareType) ? StateConstants.BIOSVERSION : StateConstants.BMCVERSION;

    		IndexManager indexManager = IndexManager.getInstance();
    		if (Objects.isNull(indexManager)) {
    			LOG.ERROR(this, "IndexManager is not initialized; cannot query sku firmware assets for '" + skuname + "'");
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("The search index is currently unavailable.");
    			return r.finish(callback);
    		}

    		String master = IndexManager.getMaster();
    		if (!indexManager.hasIndex(master, IndexManager.TYPEAHEAD_INDEX)) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("The search index is currently offline.");
    			return r.finish(callback);
    		}

    		boolean isFullScanRequested = true;
    		EntityResult allAssets = indexManager.find(master, "asset*", 999999, isFullScanRequested);
    		if (Objects.isNull(allAssets) || ObjectUtils.isEmpty(allAssets.getResult())) {
				LOG.ERROR(this, "Asset index query returned no data while resolving sku firmware assets for '" + skuname + "'");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("index is currently not available");
    			return r.finish(callback);
    		}

    		boolean isMatchAnyFilterClause = false;
    		EntityResult matches = allAssets.applyFilter(
    				String.format("%s:=%s,%s:=%s", StateConstants.SKU, skuname, versionField, version), isMatchAnyFilterClause);

    		r.setResult(matches.selectFields(ASSET_INFO_FIELDS));
    		r.getStatus().setStatusCode(PaasStatus.OK);
    	} catch (Exception e) {
    		LOG.ERROR(this, e, "Sku firmware asset query failure: " + uriInfo.getPath());
    		return r.finish(callback, e);
    	}
    	return r.finish(callback);
    }

    /**
     * Resolves and validates a firmware "firmwareType" value shared by skuFirmware and skuFirmwareAssets.
     *
     * @param firmwareType raw firmwareType value from the request (bios | bmc | blank)
     * @param isFirmwareTypeOptional whether a blank type is accepted (skuFirmware treats blank as
     *                     "return both"; skuFirmwareAssets requires an explicit type)
     * @return the normalized firmwareType, "bios" or "bmc"; null if firmwareType was blank and isFirmwareTypeOptional is true
     */
    private static String resolveFirmwareType(String firmwareType, boolean isFirmwareTypeOptional) {
    	if (StringUtils.isBlank(firmwareType)) {
    		Validate.isTrue(isFirmwareTypeOptional, "firmwareType must be 'bios' or 'bmc'");
    		return null;
    	}
    	boolean isBios = "bios".equalsIgnoreCase(firmwareType);
    	boolean isBmc = "bmc".equalsIgnoreCase(firmwareType);
    	Validate.isTrue(isBios || isBmc, isFirmwareTypeOptional
    			? "firmwareType must be missing, 'bios', or 'bmc'"
    			: "type must be 'bios' or 'bmc'");
    	return isBios ? "bios" : "bmc";
    }

    /**
     * Extracts the firmware version string for a SKU from its raw "biosversions"/"bmcversions" CMS
     * field. That field is a JSON blob keyed by "latestversion" and "versions" (see
     * Search.java/EntityResult.java/FactsSkuValidator#convertVersionsToJson), not a plain version
     * string. "latestversion" is ignored here because it is a stale, write-once label that
     * FactsSkuValidator never recomputes - it does not reflect the most recently discovered version.
     * "versions" is used instead: an append-only, comma-separated discovery log of every version
     * seen for the SKU.
     *
     * @param skuName name of the SKU, used only for error/not-found messages
     * @param fieldName logical field being resolved (e.g. "biosVersion"/"bmcVersion"), used to
     *                  label error/not-found messages
     * @param rawVersionsJson raw value of the CMS field (StateConstants.BIOS_VERSIONS/BMC_VERSIONS)
     * @return the "versions" value if present and non-blank; otherwise a human-readable message
     *         describing why no version is available (malformed JSON or nothing configured) - never
     *         null, so the caller can surface it directly in the API response.
     */
    private String extractFirmwareVersion(String skuName, String fieldName, String rawVersionsJson) {
    	JSONObject json;
    	try {
    		json = JSONObject.fromObject(rawVersionsJson);
    	} catch (JSONException e) {
    		String errorMsg = String.format("Failed to parse %s for SKU '%s': %s", fieldName, skuName, e.getMessage());
    		LOG.INFO(this, errorMsg);
    		return errorMsg;
    	}

		if (json.containsKey(StateConstants.VERSIONS)
				&& StringUtils.isNotBlank(json.get(StateConstants.VERSIONS).toString())) {
			return json.get(StateConstants.VERSIONS).toString();
		}

    	String label = fieldName.endsWith("Version")
    			? fieldName.substring(0, fieldName.length() - "Version".length()).toUpperCase()
    			: fieldName;
		String errorMsg = String.format("%s version not found for SKU '%s'", label, skuName);
		LOG.INFO(this, errorMsg);
    	return errorMsg;
    }
}

