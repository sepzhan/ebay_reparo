package com.ebay.cloud.reparo.api;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.Consumes;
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
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.codehaus.jettison.json.JSONObject;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType;
import com.ebay.cloud.reparo.cloudnative.RackResourceDistribution;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ecam.EcamHealth;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.helpers.RackValidationReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jira.JiraClient;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.network.NetworkManager;
import com.ebay.cloud.reparo.onboarding.OnboardingExcuseLabel;
import com.ebay.cloud.reparo.onboarding.OnboardingRackDetail;
import com.ebay.cloud.reparo.onboarding.OnboardingRackDetailAccess;
import com.ebay.cloud.reparo.onboarding.OnboardingRackDetailMgmt;
import com.ebay.cloud.reparo.onboarding.OnboardingRackDetailTraffic;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.RackAZMapUtil;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;


/**
 * CMS query
 */
@SwaggerDefinition(tags = @Tag(name = "Racks",
        description = "Rack lifecycle: onboarding, validation (including MAF), PXE boot, switch/network/port details, fault-domain fixes, Ironic registration, OOSLA comments and rack reports."))
@Api(value = "/racks", tags = "Racks")
@Path ("/racks")
public class Racks {

    /**
     * List all stratus owned racks.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * 
     * @param filter Optional query parameter: filter
     * @param fields Optional query parameter: fields (e.g: 'fields=rackid,reservedResource,locationid,availabilityzone')
     * @param limit Optional query parameter: 999999
     * @param version Optional query parameter: version
     * @param redirectMessage Optional query parameter: redirectMessage
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")    
    public Response racks(
    		@QueryParam("filter") String filter,
            @QueryParam("fields") String fields,
    		@DefaultValue("999999") @QueryParam("limit") Integer limit,
            @QueryParam("output") String output,
		    @QueryParam("version") String version,
            @QueryParam("callback") String callback,
            @QueryParam("redirectMessage") String redirectMessage,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo)
    {   if (version == null) version = "1";
        EntityResponse r = new EntityResponse("racks", 
                null, uriInfo, headers, request);
        try {
            EntityResult racks = null;
            if (PaasContext.getBooleanProperty("api.racks.useIndex", true) &&
                IndexManager.getInstance().hasIndex(r.getSource(), 
                IndexManager.TYPEAHEAD_INDEX)) {
                racks = IndexManager.getInstance().find(r.getSource(), "rack:", limit, true);
            }
//            } else {
//                if (StateServer.getInstance().isHealthy(r)) {
//                    racks = StateServer.getInstance().racks(StateServer.SOURCE.DEFAULT);
//                    if (racks != null && racks.getResult() != null) {
//                        for (Entity rack : racks.getResult()) {
//                            Racks.rackExtensions(r.getSource(), rack);
//                        }
//                    }
//                }
//            }

			RackResourceDistribution rackRRDistribution = CloudNativeRackManager.instance()
					.getRackResourceDistribution(StateConstants.RESERVED_RESOURCE);
			RackResourceDistribution rackSkuDistribution;
			if (version.equals("2")) {
				rackSkuDistribution = CloudNativeRackManager.instance()
						.getRackResourceDistribution(StateConstants.COMPLETED_SKU);
			} else {
				rackSkuDistribution = CloudNativeRackManager.instance()
						.getRackResourceDistribution(StateConstants.SKU);
			}

			Map<String, Entity> predefinedRackMap = new HashMap<>();
			Map<String, Integer> valueCountMap = new HashMap<String, Integer>();
			if (racks != null && racks.getResult() != null) {
				Map<String, CloudNativeTagType> rackCloudNativeStatusMap = CloudNativeRackManager.instance()
						.getRackCloudNativeStatus();
				List<String> predefinedRacks = new ArrayList<>();
				for (String rackId : rackCloudNativeStatusMap.keySet()) {
					if (CloudNativeTagType.PREDEFINEDCLOUDNATIVE == rackCloudNativeStatusMap.get(rackId)) {
						predefinedRacks.add(rackId);
					}
				}
				List<String> indexedPredefinedRackId = new ArrayList<>();
				Set<String> indexedRackKeys = new HashSet<>();
				for (Entity rack : racks.getResult()) {
					indexedRackKeys.add(normalizeRackIdForCompare(rack.getName()));
					CloudNativeTagType cloudNativeTagType = rackCloudNativeStatusMap.containsKey(rack.getName())
							? rackCloudNativeStatusMap.get(rack.getName()) : CloudNativeTagType.UNCLOUDNATIVE;

					if (cloudNativeTagType == CloudNativeTagType.PREDEFINEDCLOUDNATIVE) {
						indexedPredefinedRackId.add(rack.getName());
						predefinedRackMap.put(rack.getName(), rack);
					}
				}

				List<String> notIndexedPredefinedRacks = new ArrayList<>();
				for (String rackId : predefinedRacks) {
					if (!indexedRackKeys.contains(normalizeRackIdForCompare(rackId))) {
						notIndexedPredefinedRacks.add(rackId);
					}
				}
				if (!notIndexedPredefinedRacks.isEmpty()) {
					for (String rackId : notIndexedPredefinedRacks) {
						EntityResult entityResult = StateServer.getInstance().rack(rackId.trim(), true,
								StateServer.SOURCE.DEFAULT);
						Entity rack = entityResult.getSingle();
						if (rack == null) {
							rack = new Entity("CMS", "Rack", rackId);
						}
						JobUtil.checkAdvisoryLocks(rack);
						Racks.rackExtensions(r.getSource(), rack);

						String normalizedRackId = normalizeRackIdForCompare(rack.getName());
						if (!indexedRackKeys.contains(normalizedRackId)) {
							racks.appendResult(rack);
							indexedRackKeys.add(normalizedRackId);
						}
						predefinedRackMap.put(rack.getName(), rack);
					}
				}

				Map<String, String> rackAZMap;
				try {
					rackAZMap = RackAZMapUtil.getOrLoadRackAZMap();
					if (rackAZMap == null) {
						rackAZMap = new HashMap<>();
					}
				} catch (Exception e) {
					rackAZMap = new HashMap<>();
				}

				Map<String, String> rackAZMap2 = new HashMap<String, String>();
				Map<String, List<Entity>> rackAssetsMap = IndexManager.getInstance().getMap(r.getSource(), IndexManager.ASSET, StateConstants.RACKID);
				Map<String, List<Entity>> rackSwitchesMap = IndexManager.getInstance().getMap(r.getSource(), IndexManager.SWITCH, StateConstants.RACKID);

				for (Entity rack : racks.getResult()) {
					if (version.equals("2")) {
						// Add transformation logic for _name to locationid
						String locationId = Validator.getRackLocation(rack.getName());
						rack.set("locationid", locationId);
						// old Rack Index get owner is null, add owner before new Rack Index updated
						if (rack.get(StateConstants.OWNER) == null){
							rack.set(StateConstants.OWNER, "Collecting");
						}
					}

					CloudNativeTagType cloudNativeTagType = rackCloudNativeStatusMap.containsKey(rack.getName())
							? rackCloudNativeStatusMap.get(rack.getName()) : CloudNativeTagType.UNCLOUDNATIVE;

					rack.set(StateConstants.CLOUD_NATIVE,
							Boolean.toString(CloudNativeTagType.CLOUDNATIVE == cloudNativeTagType));

					rack.set(StateConstants.CLOUD_NATIVE_STATUS, cloudNativeTagType.name());

					rack.set(StateConstants.CLOUD_RACK, Boolean.toString(rackRRDistribution
							.isResourceType(rack.getName(), StateConstants.OPENSTRATUS_RESERVED_RESOURCE)));

					rack.set(StateConstants.RESERVED_RESOURCE,
							rackRRDistribution.getRackResoureceMap().get(rack.getName()));

					rack.set(StateConstants.SKU, rackSkuDistribution.getRackResoureceMap().get(rack.getName()));

					// old Rack Index get az is null, add az before new Rack Index updated
					if (rack.get(StateConstants.AVAILABLITYZONE) == null || StringUtils.endsWithIgnoreCase(rack.get(StateConstants.AVAILABLITYZONE), "AZNone")){
						rack.set(StateConstants.AVAILABLITYZONE, rackAZMap.get(rack.getName()));
					}

					rackAZMap2.put(rack.getName(), rackAZMap.get(rack.getName()));

					if (cloudNativeTagType == CloudNativeTagType.PREDEFINEDCLOUDNATIVE) {
						indexedPredefinedRackId.add(rack.getName());
					}


					int healthyNumber = 0;
					int probationNumber = 0;
					int seeDetailNumber = 0;
					List<Entity> assets = rackAssetsMap.get(rack.getName());
					if (assets != null) {
						for (Entity asset : assets) {
							if (asset.get(StateConstants.HEALTHSTATUS) != null &&
									    StateConstants.HEALTHY.equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) {
								healthyNumber++;
							} else if (asset.get(StateConstants.HEALTHSTATUS) != null &&
									           StateConstants.PROBATION.equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) {
								probationNumber++;
							} else if (asset.get(StateConstants.HEALTHSTATUS) != null &&
									           StateConstants.SEEDETAIL.equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) {
								seeDetailNumber++;
							} else if (asset.get(StateConstants.CAPACITY_SUBSTATE) != null &&
							           StateConstants.TECHREFRESH.equalsIgnoreCase(asset.get(StateConstants.CAPACITY_SUBSTATE))) {
								seeDetailNumber++;
							}
						}
					}
					List<String> switchLabels = new ArrayList<>();
					List<Entity> switches = rackSwitchesMap != null ? rackSwitchesMap.get(rack.getName()) : null;
					if (switches != null) {
						for (Entity sw : switches) {
							String label = sw.getName();
							if (StringUtils.isNotBlank(label)) {
								switchLabels.add(label);
							}
						}
					}
					rack.set("switchDevices", StringUtils.join(switchLabels, ","));
                    int usedAssets = parseInt(rack.get("used"));
                    int totalAssets = parseInt(rack.get("servers"));
                    rack.set("usedPercentage", formatUsedPercentage(usedAssets, totalAssets));
					rack.set("healthyNumber", Integer.toString(healthyNumber));
					rack.set("probationNumber", Integer.toString(probationNumber));
					rack.set("seeDetailNumber", Integer.toString(seeDetailNumber));
				}
				
				try {
					for(String value: rackAZMap2.values()) {
						if(StringUtils.isBlank(value)) {
							continue;
						}
						if(valueCountMap.containsKey(value)) {
							int count = valueCountMap.get(value);
							valueCountMap.put(value, count+1);
						}else {						
							valueCountMap.put(value, 1);
						}
					}
				}catch(Exception ignore) {}
			}
			if (racks != null ) {
				if (StringUtils.isNotBlank(filter)) {
					racks.setMetadata("filter", filter);
					racks = racks.applyFilter(filter, false);
	
					List<String> rackIds = new ArrayList<>();
					Set<String> rackKeys = new HashSet<>();
					for (Entity rack : racks.getResult()) {
						rackIds.add(rack.getName());
						rackKeys.add(normalizeRackIdForCompare(rack.getName()));
					}

					// Add back predefined racks if have been filtered out
					List<String> filteredOutPredefinedRacks = new ArrayList<>();
					for (String rackId : predefinedRackMap.keySet()) {
						if (!rackKeys.contains(normalizeRackIdForCompare(rackId))) {
							filteredOutPredefinedRacks.add(rackId);
						}
					}
					if(!filteredOutPredefinedRacks.isEmpty()) {
						for(String rackId : filteredOutPredefinedRacks) {
							Entity rack = predefinedRackMap.get(rackId);
							if(rack != null) {
								rack.setService("CMS");
								racks.appendResult(rack);
							}
						}
					}
	
					RackResourceDistribution rackRRs = RackResourceDistribution
							.buildRackResourceDistribution(StateConstants.RESERVED_RESOURCE, rackRRDistribution, rackIds);
					racks.setMetadata("topRRs", JacksonUtil.toJSon(rackRRs.getTopResources()));
	
					RackResourceDistribution rackSkus = RackResourceDistribution
							.buildRackResourceDistribution(StateConstants.SKU, rackSkuDistribution, rackIds);
					racks.setMetadata("topSkus", JacksonUtil.toJSon(rackSkus.getTopResources()));
					//racks.setMetadata("topAZs", JacksonUtil.toJSon(valueCountMap));
				} else {
					racks.setMetadata("topRRs", JacksonUtil.toJSon(rackRRDistribution.getTopResources()));
					racks.setMetadata("topSkus", JacksonUtil.toJSon(rackSkuDistribution.getTopResources()));
					racks.setMetadata("topAZs", JacksonUtil.toJSon(valueCountMap));
				}
				
				EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), "Predefined Cloud Native Rack");
				if (mresult != null && mresult.getTotalNum() > 0) {
					racks.appendResult(mresult.getResult());
				}
			}
			if(StringUtils.isNotBlank(fields)) {
				racks = selectFields(racks, fields);
			}
			r.setResult(racks);
			r.getStatus().setStatusCode(PaasStatus.OK);
			if(StringUtils.isNotBlank(redirectMessage)) {
            	r.getStatus().setRedirectMessage(redirectMessage);
            }
        }
        catch (Exception e)
        {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/racks.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/racks.jsp");
    }

    private EntityResult selectFields(EntityResult result, String fields) {
        if (result == null || result.getResult() == null || StringUtils.isBlank(fields)) {
            return result;
        }

        String[] wanted = StringUtils.split(fields, ',');
        List<Entity> trimmedList = new ArrayList<Entity>();
        for (Entity e : result.getResult()) {
            Entity trimmed = new Entity(e.getService(), e.getType(), e.getName());
            for (String field : wanted) {
                String key = field.trim();
                if (StringUtils.isBlank(key)
                    || "_name".equals(key) || "_type".equals(key) || "_service".equals(key)) {
                    continue;
                }
                trimmed.set(key, e.get(key));
            }
            trimmedList.add(trimmed);
        }

        EntityResult trimmedResult = new EntityResult(trimmedList);
        trimmedResult.setIndexTime(result.getIndexTime());
        trimmedResult.setTotalScanned(result.getTotalScanned());
        trimmedResult.setMetadata(result.getMetadata());
        return trimmedResult;
    }

    private static int parseInt(String value) {
        if (StringUtils.isBlank(value)) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String normalizeRackIdForCompare(String rackId) {
        if (rackId == null) {
            return null;
        }
        return rackId.trim().toUpperCase();
    }

    private static String formatUsedPercentage(int used, int total) {
        if (total <= 0 || used <= 0) {
            return "0.00%";
        }
        return String.format("%.2f%%", ((((float) used) / (float) total) * 100));
    }

    /**
     * Validate Rack: Validates rack status
     * @param rackid  The rack to be validate
     * @param taskid  The Trace task to post the status back to.
     * @param rackProfile  The rack profile being validated against.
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
    @Path("validate/{rackid}")
    @Produces("application/json")
    public Response validateRack(
        @PathParam("rackid") String rackid,
        @FormParam("taskid") String taskid,
        @FormParam("rackProfile") String rackProfile,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("validateRack", rackid, uriInfo, headers, request);
        r.setLabel(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().rack(rackid.trim(), true,
                        StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", rackid));
                Entity rack = result.getSingle();
                Racks.rackExtensions(r.getSource(), rack);
                r.setResult(result);
                JobsManager.getInstance().validateRack(r, rackid, taskid, rackProfile,false, false, false);
                return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Rack validation failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/rack.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/rack.jsp");
    }

    /**
     * PXEBoot all the assets inside a rack
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param rackid Path parameter: rackid
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("pxeboot/{rackid}")
    @Produces("application/json")
    public Response pxeboot(
            @PathParam("rackid") String rackid,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("pxeboot", 
                null, uriInfo, headers, request);
        Validate.notEmpty(rackid, "rackid may not be empty");
        Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
        if (!r.hasPermission(request, false)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
        try {
            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(rackid.trim(), true,
                        StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", rackid));
                r.setResult(result);
                JobsManager.getInstance().pxeRack(r, rackid);
                return r.redirectJob(output, callback, "/dashboard/racks.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/racks.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/racks.jsp");
    }

    @lombok.Generated
    /**
     * Save oosla comments
     *
     * @param input Request parameter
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
    @Path("saveooslacomments")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response saveooslacomments(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("onboardingracks",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String comments = inputs.get("comments").asText();
            String rackid = inputs.get("rackid").asText();

            Validate.notEmpty(rackid, "rackid may not be empty");

            boolean result = OnboardingRackDetailAccess.updateCommentsByRackId(rackid, comments);
            if(result){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "saveooslacomments: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
    
    @lombok.Generated
    /**
     * Update oosla excuse
     *
     * @param input Request parameter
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
    @Path("saveooslaexcuse")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response saveooslaexcuse(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("onboardingracks",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            int excuse = inputs.get("excuse").asInt();
            String type = inputs.get("type").asText();
            String rackid = inputs.get("rackid").asText();

            Validate.notEmpty(rackid, "rackid may not be empty");

            boolean result = OnboardingRackDetailAccess.updateExcuseByRackId(rackid, type, excuse);
            if(result){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "saveooslaexcuse failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
    
    
    @lombok.Generated
    /**
     * Save oosla excuse label
     *
     * @param input Request parameter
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
    @Path("saveooslaexcuselabel")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response saveooslaexcuselabel(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("onboardingracks",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String label = inputs.get("label").asText();
            String type = inputs.get("type").asText();
            String rackid = inputs.get("rackid").asText();

            Validate.notEmpty(rackid, "rackid may not be empty");

            boolean result = OnboardingRackDetailAccess.updateLabelByRackId(rackid, type, label);
            if(result){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "saveooslaexcuse failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
    
    
    @lombok.Generated
    /**
     * Save oosla label
     *
     * @param input Request parameter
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
    @Path("saveooslalabel")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response saveooslalabel(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("onboardingracks",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String label = inputs.get("label").asText();

            Validate.notEmpty(label, "label may not be empty");

            boolean result = OnboardingRackDetailAccess.insertOoslaLabel(label);
            if(result){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "saveooslalabel failure: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
    
    @lombok.Generated
    /**
     * Get onboarding racks
     *
     * @param rackid Optional query parameter: rackid
     * @param start Optional query parameter: start
     * @param end Optional query parameter: end
     * @param report Optional query parameter: report
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param request The HTTP servlet request
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("onboardingracks")
    @Produces("application/json")
    public Response onboardingracks(
    		@QueryParam("rackid") String rackid,
    		@QueryParam("start") String start,
    		@QueryParam("end") String end,
    		@QueryParam("report") String report,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("onboardingracks", 
                null, uriInfo, headers, request);        
        try {   
        	String label = "";
        	if (StringUtils.isBlank(start)){
    			start = "2017-05-01";;
    		}
    		if (StringUtils.isBlank(end)){
    			SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
    			end = sdf.format(new Date());
    		}
        	if(rackid!=null){
        		//OnboardingUtils.refreshRackDetails(rackid,null,null);
        		start=null;
        		end=null;
        	}
        	List<OnboardingRackDetail> list = OnboardingRackDetailAccess.getOnboardingRackDetails(rackid, start, end, "true".equalsIgnoreCase(report));
        	HashMap<String, OnboardingRackDetailMgmt> mgmtMap = OnboardingRackDetailAccess.getOnboardingRackDetailsMgmt(null);
        	HashMap<String, OnboardingRackDetailTraffic> trafficMap = OnboardingRackDetailAccess.getOnboardingRackDetailsTraffic(null);
        	try{
	        	List<OnboardingExcuseLabel> list2 = OnboardingRackDetailAccess.getAllExcuseLabels();
	        	for (OnboardingExcuseLabel la :list2){
	        		label+=(la.getLabel()+";");
	        	}
        	}catch(Exception ignore){}
        	
        	SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        	EntityResult result = new EntityResult();
        	DecimalFormat form = new DecimalFormat("0.0");
        	for (OnboardingRackDetail d : list){
        		try{
					Entity e = new Entity("onboarding_rack_detail", null, null);
					String rackId = d.getRack_id();
					OnboardingRackDetailMgmt mgmtDetail = mgmtMap.get(rackId);
					OnboardingRackDetailTraffic trafficDetail = trafficMap.get(rackId);					
					e.set("rack_id", d.getRack_id());
					e.set("rqsvr_id", d.getRqsvr_id());
					e.set("rqsvr_open_time", d.getRqsvr_open_time());
					e.set("rqsvr_lastupdate_time", d.getRqsvr_lastupdate_time());
					e.set("rqsvr_duration", d.getRqsvr_duration()<0?"n/a":form.format(d.getRqsvr_duration()));
					e.set("rqsvr_status", d.getRqsvr_status());
					e.set("oosla_reason", d.getOosla_reason());
					if(StringUtils.isNotBlank(d.getRqsvr_open_time()) && !"Resolved".equalsIgnoreCase(d.getRqsvr_status()) && !"Complete".equalsIgnoreCase(d.getRqsvr_status()) && !"Closed".equalsIgnoreCase(d.getRqsvr_status())){					
						Date lastdate = new Date();
						Date firstdate = sdf.parse(d.getRqsvr_open_time());
						long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
						e.set("rqsvr_duration", diff+"");
					}
	
					e.set("lgsrv_id", d.getLgsrv_id());
					e.set("lgsrv_open_time", d.getLgsrv_open_time());
					e.set("lgsrv_lastupdate_time", d.getLgsrv_lastupdate_time());
					e.set("lgsrv_duration", d.getLgsrv_duration()<0?"n/a":form.format(d.getLgsrv_duration()));
					e.set("lgsrv_status", d.getLgsrv_status());
					if(StringUtils.isNotBlank(d.getLgsrv_open_time()) && !"Resolved".equalsIgnoreCase(d.getLgsrv_status()) && !"Complete".equalsIgnoreCase(d.getLgsrv_status()) && !"Closed".equalsIgnoreCase(d.getLgsrv_status())){					
						Date lastdate = new Date();
						Date firstdate = sdf.parse(d.getLgsrv_open_time());
						long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
						e.set("lgsrv_duration", diff+"");
					}
					
	
					e.set("site_receive_id", d.getSite_receive_id());
					e.set("site_receive_open_time", d.getSite_receive_open_time());
					e.set("site_receive_lastupdate_time", d.getSite_receive_lastupdate_time());
					e.set("site_receive_duration", d.getSite_receive_duration()<0?"n/a":form.format(d.getSite_receive_duration()));
					e.set("site_receive_status", d.getSite_receive_status());
					if(StringUtils.isNotBlank(d.getSite_receive_open_time()) && !"Resolved".equalsIgnoreCase(d.getSite_receive_status()) && !"Complete".equalsIgnoreCase(d.getSite_receive_status()) && !"Closed".equalsIgnoreCase(d.getSite_receive_status())){					
						Date lastdate = new Date();
						Date firstdate = sdf.parse(d.getSite_receive_open_time());
						long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
						e.set("site_receive_duration", diff+"");
					}
					
					if("Resolved".equalsIgnoreCase(d.getSite_receive_status()) || "Complete".equalsIgnoreCase(d.getSite_receive_status()) || "Closed".equalsIgnoreCase(d.getSite_receive_status()) || "Resolved".equalsIgnoreCase(d.getLgsrv_status()) || "Closed".equalsIgnoreCase(d.getLgsrv_status())){
						String arriveDate = d.getSite_receive_lastupdate_time();
						if(arriveDate==null){
							arriveDate = d.getLgsrv_lastupdate_time();						
						};
						if(trafficDetail!=null && mgmtDetail!=null){
							String preLastUpdate = trafficDetail.getNetwork_traffic_pre_lastupdate_time();
							if(preLastUpdate!=null && arriveDate.compareTo(preLastUpdate)<0){
								e.set("preconfig_delay", "true");					
							}else{
								preLastUpdate = trafficDetail.getSite_traffic_precabling_lastupdate_time();
								if(preLastUpdate!=null && arriveDate.compareTo(preLastUpdate)<0){
									e.set("preconfig_delay", "true");					
								}else{
									preLastUpdate = mgmtDetail.getSite_mgmt_precabling_lastupdate_time();
									if(preLastUpdate!=null && arriveDate.compareTo(preLastUpdate)<0){
										e.set("preconfig_delay", "true");					
									}else{
										preLastUpdate = mgmtDetail.getNetwork_mgmt_pre_lastupdate_time();
										if(preLastUpdate!=null && arriveDate.compareTo(preLastUpdate)<0){
											e.set("preconfig_delay", "true");					
										}
									}
								}
							}
						}
					}
					
					
					
					e.set("site_planvsinstall_id", d.getSite_planvsinstall_id());
					e.set("site_planvsinstall_open_time", d.getSite_planvsinstall_open_time());
					e.set("site_planvsinstall_lastupdate_time", d.getSite_planvsinstall_lastupdate_time());
					e.set("site_planvsinstall_status", d.getSite_planvsinstall_status());
					e.set("site_planvsinstall_duration", d.getSite_planvsinstall_duration()<0?"n/a":form.format(d.getSite_planvsinstall_duration()));
					if(StringUtils.isNotBlank(d.getSite_planvsinstall_open_time()) && !"Resolved".equalsIgnoreCase(d.getSite_planvsinstall_status()) && !"Complete".equalsIgnoreCase(d.getSite_planvsinstall_status()) && !"Closed".equalsIgnoreCase(d.getSite_planvsinstall_status())){					
						Date lastdate = new Date();
						Date firstdate = sdf.parse(d.getSite_planvsinstall_open_time());
						long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
					    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
						e.set("site_planvsinstall_duration", diff+"");
					}
					
					
					e.set("sasrv_start_time", d.getSasrv_start_time());
					e.set("sasrv_id_list", d.getSasrv_id_list());
					e.set("sasrv_status_list", d.getSasrv_status_list());
					e.set("sasrv_lastupdate_time", d.getSasrv_lastupdate_time());
					e.set("sasrv_duration", d.getSasrv_duration()<0?"n/a":form.format(d.getSasrv_duration()));
					
					
					
					e.set("validaterack_job_count", d.getValidaterack_job_count()+"");
					e.set("validaterack_job_success_rate", d.getValidaterack_job_success_rate()<0?"n/a":form.format(d.getValidaterack_job_success_rate()));
					e.set("validaterack_job_first_start_time", d.getValidaterack_job_first_start_time());
					e.set("validaterack_job_last_start_time", d.getValidaterack_job_last_start_time());
					e.set("validaterack_job_duration", d.getValidaterack_job_duration()<0?"n/a":form.format(d.getValidaterack_job_duration()));
					
					e.set("bootstrap_job_count", d.getBootstrap_job_count()+"");
					e.set("bootstrap_job_success_rate", d.getBootstrap_job_success_rate()<0?"n/a":form.format(d.getBootstrap_job_success_rate()));
					e.set("bootstrap_job_first_start_time", d.getBootstrap_job_first_start_time());
					e.set("bootstrap_job_last_start_time", d.getBootstrap_job_last_start_time());
					e.set("bootstrap_job_duration", d.getBootstrap_job_duration()<0?"n/a":form.format(d.getBootstrap_job_duration()));
					
					e.set("rr_label", d.getRr_label());
					e.set("data_center", d.getData_center());
					e.set("overall_status", d.getOverall_status());
					if(!"completed".equalsIgnoreCase(d.getOverall_status()) && !"cancelled".equalsIgnoreCase(d.getOverall_status())){
						e.set("inprogress", "true");
					}else{
						e.set("inprogress", "false");
					}
					e.set("alert_stage", d.getAlert_stage());
					e.set("preconfig_duration_after_receive", d.getPreconfig_duration_after_receive()<0?"n/a":form.format(d.getPreconfig_duration_after_receive()));
					e.set("precabling_duration_after_receive", d.getPrecabling_duration_after_receive()<0?"n/a":form.format(d.getPrecabling_duration_after_receive()));
					e.set("smi_duration_after_receive", d.getScanmoveinstall_duration_after_receive()<0?"n/a":form.format(d.getScanmoveinstall_duration_after_receive()));
					e.set("pvi_duration_after_receive", d.getPlanvsinstall_duration_after_receive()<0?"n/a":form.format(d.getPlanvsinstall_duration_after_receive()));
					e.set("configtor_duration_after_receive", d.getConfigtor_duration_after_receive()<0?"n/a":form.format(d.getConfigtor_duration_after_receive()));
					e.set("validaterack_duration_after_receive", d.getValidaterack_duration_after_receive()<0?"n/a":form.format(d.getValidaterack_duration_after_receive()));
					e.set("bootstrap_duration_after_receive", d.getBootstrap_duration_after_receive()<0?"n/a":form.format(d.getBootstrap_duration_after_receive()));
					e.set("onboarding_duration_after_receive", d.getOnboarding_duration_after_receive()<0?"n/a":form.format(d.getOnboarding_duration_after_receive()));
					e.set("precfg_oosla", d.getPreconfig_duration_after_receive()>0?"true":"false");					
					e.set("precab_oosla", d.getPrecabling_duration_after_receive()>0?"true":"false");
					e.set("smi_oosla", d.getScanmoveinstall_duration_after_receive()>4?"true":"false");
					e.set("pvsi_oosla", d.getPlanvsinstall_duration_after_receive()>1?"true":"false");
					e.set("configtor_oosla", d.getConfigtor_duration_after_receive()>1?"true":"false");
					e.set("validaterack_oosla", d.getValidaterack_duration_after_receive()>1?"true":"false");
					e.set("bootstrap_oosla", d.getBootstrap_duration_after_receive()>1?"true":"false");
					
					if(d.getPreconfig_duration_after_receive()<=0 && d.getExcuse_precfg_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "precfg", 0);
					}
					if(d.getPrecabling_duration_after_receive()<=0 && d.getExcuse_precab_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "precab", 0);
					}
					if(d.getScanmoveinstall_duration_after_receive()<=4 && d.getExcuse_smi_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "smi", 0);
					}
					if(d.getPlanvsinstall_duration_after_receive()<=1 && d.getExcuse_pvsi_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "pvsi", 0);
					}
					if(d.getConfigtor_duration_after_receive()<=1 && d.getExcuse_configtor_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "configtor", 0);
					}
					if(d.getValidaterack_duration_after_receive()<=1 && d.getExcuse_validaterack_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "validaterack", 0);
					}
					if(d.getBootstrap_duration_after_receive()<=1 && d.getExcuse_bootstrap_oosla()==1){
						OnboardingRackDetailAccess.updateExcuseByRackId(rackid, "bootstrap", 0);
					}
					
					
					String message = d.getLast_message();				
					if(message!=null && !"null".equalsIgnoreCase(message)){
						e.set("last_message", message.replaceAll("\"", "'").replaceAll("(\r\n|\n)", "<br/>"));
					}
					
					
					e.set("oosla", d.getOosla_status()==null?"false":d.getOosla_status());					
					if(mgmtDetail!=null){
						e.set("swpfa_mgmt_id", mgmtDetail.getSwpfa_mgmt_id());
						e.set("swpfa_mgmt_open_time", mgmtDetail.getSwpfa_mgmt_open_time());
						e.set("swpfa_mgmt_lastupdate_time", mgmtDetail.getSwpfa_mgmt_lastupdate_time());
						e.set("swpfa_mgmt_duration", mgmtDetail.getSwpfa_mgmt_duration()<0?"n/a":form.format(mgmtDetail.getSwpfa_mgmt_duration()));
						e.set("swpfa_mgmt_status", mgmtDetail.getSwpfa_mgmt_status());
						if(StringUtils.isNotBlank(mgmtDetail.getSwpfa_mgmt_open_time()) && !"Resolved".equalsIgnoreCase(mgmtDetail.getSwpfa_mgmt_status()) && !"Complete".equalsIgnoreCase(mgmtDetail.getSwpfa_mgmt_status()) && !"Closed".equalsIgnoreCase(mgmtDetail.getSwpfa_mgmt_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(mgmtDetail.getSwpfa_mgmt_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("swpfa_mgmt_duration", diff+"");
						}
						
						
						e.set("site_mgmt_precabling_id", mgmtDetail.getSite_mgmt_precabling_id());
						e.set("site_mgmt_precabling_open_time", mgmtDetail.getSite_mgmt_precabling_open_time());
						e.set("site_mgmt_precabling_lastupdate_time", mgmtDetail.getSite_mgmt_precabling_lastupdate_time());
						e.set("site_mgmt_precabling_status", mgmtDetail.getSite_mgmt_precabling_status());
						e.set("site_mgmt_precabling_duration", mgmtDetail.getSite_mgmt_precabling_duration()<0?"n/a":form.format(mgmtDetail.getSite_mgmt_precabling_duration()));
						if(StringUtils.isNotBlank(mgmtDetail.getSite_mgmt_precabling_open_time()) && !"Resolved".equalsIgnoreCase(mgmtDetail.getSite_mgmt_precabling_status()) && !"Complete".equalsIgnoreCase(mgmtDetail.getSite_mgmt_precabling_status()) && !"Closed".equalsIgnoreCase(mgmtDetail.getSite_mgmt_precabling_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(mgmtDetail.getSite_mgmt_precabling_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("site_mgmt_precabling_duration", diff+"");
						}
						
						
						e.set("network_mgmt_pre_id", mgmtDetail.getNetwork_mgmt_pre_id());
						e.set("network_mgmt_pre_open_time", mgmtDetail.getNetwork_mgmt_pre_open_time());
						e.set("network_mgmt_pre_lastupdate_time", mgmtDetail.getNetwork_mgmt_pre_lastupdate_time());
						e.set("network_mgmt_pre_duration", mgmtDetail.getNetwork_mgmt_pre_duration()<0?"n/a":form.format(mgmtDetail.getNetwork_mgmt_pre_duration()));
						e.set("network_mgmt_pre_status", mgmtDetail.getNetwork_mgmt_pre_status());
						if(StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_pre_open_time()) && !"Resolved".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status()) && !"Complete".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status()) && !"Closed".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_pre_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(mgmtDetail.getNetwork_mgmt_pre_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("network_mgmt_pre_duration", diff+"");
						}
						
						
						e.set("site_mgmt_scanmoveinstall_id", mgmtDetail.getSite_mgmt_scanmoveinstall_id());
						e.set("site_mgmt_scanmoveinstall_open_time", mgmtDetail.getSite_mgmt_scanmoveinstall_open_time());
						e.set("site_mgmt_scanmoveinstall_lastupdate_time", mgmtDetail.getSite_mgmt_scanmoveinstall_lastupdate_time());
						e.set("site_mgmt_scanmoveinstall_status", mgmtDetail.getSite_mgmt_scanmoveinstall_status());
						e.set("site_mgmt_scanmoveinstall_duration", mgmtDetail.getSite_mgmt_scanmoveinstall_duration()<0?"n/a":form.format(mgmtDetail.getSite_mgmt_scanmoveinstall_duration()));
						if(StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_post_open_time()) && !"Resolved".equalsIgnoreCase(mgmtDetail.getSite_mgmt_scanmoveinstall_status()) && !"Complete".equalsIgnoreCase(mgmtDetail.getSite_mgmt_scanmoveinstall_status()) && !"Closed".equalsIgnoreCase(mgmtDetail.getSite_mgmt_scanmoveinstall_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(mgmtDetail.getNetwork_mgmt_post_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("site_mgmt_scanmoveinstall_duration", diff+"");
						}
		
						e.set("network_mgmt_post_id", mgmtDetail.getNetwork_mgmt_post_id());
						e.set("network_mgmt_post_open_time", mgmtDetail.getNetwork_mgmt_post_open_time());
						e.set("network_mgmt_post_lastupdate_time", mgmtDetail.getNetwork_mgmt_post_lastupdate_time());
						e.set("network_mgmt_post_duration", mgmtDetail.getNetwork_mgmt_post_duration()<0?"n/a":form.format(mgmtDetail.getNetwork_mgmt_post_duration()));
						e.set("network_mgmt_post_status", mgmtDetail.getNetwork_mgmt_post_status());
						if(StringUtils.isNotBlank(mgmtDetail.getNetwork_mgmt_post_open_time()) && !"Resolved".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_post_status()) && !"Complete".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_post_status()) && !"Closed".equalsIgnoreCase(mgmtDetail.getNetwork_mgmt_post_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(mgmtDetail.getNetwork_mgmt_post_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("network_mgmt_post_duration", diff+"");
						}
						
						e.set("configtor_mgmt_job_count", mgmtDetail.getConfigtor_mgmt_job_count()+"");
						e.set("configtor_mgmt_job_success_rate", mgmtDetail.getConfigtor_mgmt_job_success_rate()<0?"n/a":form.format(mgmtDetail.getConfigtor_mgmt_job_success_rate()));
						e.set("configtor_mgmt_job_first_start_time", mgmtDetail.getConfigtor_mgmt_job_first_start_time());
						e.set("configtor_mgmt_job_last_start_time", mgmtDetail.getConfigtor_mgmt_job_last_start_time());
						e.set("configtor_mgmt_job_duration", mgmtDetail.getConfigtor_mgmt_job_duration()<0?"n/a":form.format(mgmtDetail.getConfigtor_mgmt_job_duration()));
						
					}
					
					if(trafficDetail!=null){
						e.set("swpfa_traffic_id", trafficDetail.getSwpfa_traffic_id());
						e.set("swpfa_traffic_open_time", trafficDetail.getSwpfa_traffic_open_time());
						e.set("swpfa_traffic_lastupdate_time", trafficDetail.getSwpfa_traffic_lastupdate_time());
						e.set("swpfa_traffic_duration", trafficDetail.getSwpfa_traffic_duration()<0?"n/a":form.format(trafficDetail.getSwpfa_traffic_duration()));
						e.set("swpfa_traffic_status", trafficDetail.getSwpfa_traffic_status());
						if(StringUtils.isNotBlank(trafficDetail.getSwpfa_traffic_open_time()) && !"Resolved".equalsIgnoreCase(trafficDetail.getSwpfa_traffic_status()) && !"Complete".equalsIgnoreCase(trafficDetail.getSwpfa_traffic_status()) && !"Closed".equalsIgnoreCase(trafficDetail.getSwpfa_traffic_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(trafficDetail.getSwpfa_traffic_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("swpfa_traffic_duration", diff+"");
						}
						
						e.set("site_traffic_precabling_id", trafficDetail.getSite_traffic_precabling_id());
						e.set("site_traffic_precabling_open_time", trafficDetail.getSite_traffic_precabling_open_time());
						e.set("site_traffic_precabling_lastupdate_time", trafficDetail.getSite_traffic_precabling_lastupdate_time());
						e.set("site_traffic_precabling_status", trafficDetail.getSite_traffic_precabling_status());
						e.set("site_traffic_precabling_duration", trafficDetail.getSite_traffic_precabling_duration()<0?"n/a":form.format(trafficDetail.getSite_traffic_precabling_duration()));
						if(StringUtils.isNotBlank(trafficDetail.getSite_traffic_precabling_open_time()) && !"Resolved".equalsIgnoreCase(trafficDetail.getSite_traffic_precabling_status()) && !"Complete".equalsIgnoreCase(trafficDetail.getSite_traffic_precabling_status()) && !"Closed".equalsIgnoreCase(trafficDetail.getSite_traffic_precabling_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(trafficDetail.getSite_traffic_precabling_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("site_traffic_precabling_duration", diff+"");
						}
		
						e.set("network_traffic_pre_id", trafficDetail.getNetwork_traffic_pre_id());
						e.set("network_traffic_pre_open_time", trafficDetail.getNetwork_traffic_pre_open_time());
						e.set("network_traffic_pre_lastupdate_time", trafficDetail.getNetwork_traffic_pre_lastupdate_time());
						e.set("network_traffic_pre_duration", trafficDetail.getNetwork_traffic_pre_duration()<0?"n/a":form.format(trafficDetail.getNetwork_traffic_pre_duration()));
						e.set("network_traffic_pre_status", trafficDetail.getNetwork_traffic_pre_status());
						if(StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_pre_open_time()) && !"Resolved".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status()) && !"Complete".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status()) && !"Closed".equalsIgnoreCase(trafficDetail.getNetwork_traffic_pre_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(trafficDetail.getNetwork_traffic_pre_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("network_traffic_pre_duration", diff+"");
						}
						
						e.set("site_traffic_scanmoveinstall_id", trafficDetail.getSite_traffic_scanmoveinstall_id());
						e.set("site_traffic_scanmoveinstall_open_time", trafficDetail.getSite_traffic_scanmoveinstall_open_time());
						e.set("site_traffic_scanmoveinstall_lastupdate_time", trafficDetail.getSite_traffic_scanmoveinstall_lastupdate_time());
						e.set("site_traffic_scanmoveinstall_status", trafficDetail.getSite_traffic_scanmoveinstall_status());
						e.set("site_traffic_scanmoveinstall_duration", trafficDetail.getSite_traffic_scanmoveinstall_duration()<0?"n/a":form.format(trafficDetail.getSite_traffic_scanmoveinstall_duration()));
						if(StringUtils.isNotBlank(trafficDetail.getSite_traffic_scanmoveinstall_open_time()) && !"Resolved".equalsIgnoreCase(trafficDetail.getSite_traffic_scanmoveinstall_status()) && !"Complete".equalsIgnoreCase(trafficDetail.getSite_traffic_scanmoveinstall_status()) && !"Closed".equalsIgnoreCase(trafficDetail.getSite_traffic_scanmoveinstall_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(trafficDetail.getSite_traffic_scanmoveinstall_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("site_traffic_scanmoveinstall_duration", diff+"");
						}
		
						e.set("network_traffic_post_id", trafficDetail.getNetwork_traffic_post_id());
						e.set("network_traffic_post_open_time", trafficDetail.getNetwork_traffic_post_open_time());
						e.set("network_traffic_post_lastupdate_time", trafficDetail.getNetwork_traffic_post_lastupdate_time());
						e.set("network_traffic_post_duration", trafficDetail.getNetwork_traffic_post_duration()<0?"n/a":form.format(trafficDetail.getNetwork_traffic_post_duration()));
						e.set("network_traffic_post_status", trafficDetail.getNetwork_traffic_post_status());
						if(StringUtils.isNotBlank(trafficDetail.getNetwork_traffic_post_open_time()) && !"Resolved".equalsIgnoreCase(trafficDetail.getNetwork_traffic_post_status()) && !"Complete".equalsIgnoreCase(trafficDetail.getNetwork_traffic_post_status()) && !"Closed".equalsIgnoreCase(trafficDetail.getNetwork_traffic_post_status())){					
							Date lastdate = new Date();
							Date firstdate = sdf.parse(trafficDetail.getNetwork_traffic_post_open_time());
							long diffInMillies = Math.abs(lastdate.getTime() - firstdate.getTime());
						    long diff = TimeUnit.DAYS.convert(diffInMillies, TimeUnit.MILLISECONDS);
							e.set("network_traffic_post_duration", diff+"");
						}
						
						e.set("configtor_traffic_job_count", trafficDetail.getConfigtor_traffic_job_count()+"");
						e.set("configtor_traffic_job_success_rate", trafficDetail.getConfigtor_traffic_job_success_rate()<0?"n/a":form.format(trafficDetail.getConfigtor_traffic_job_success_rate()));
						e.set("configtor_traffic_job_first_start_time", trafficDetail.getConfigtor_traffic_job_first_start_time());
						e.set("configtor_traffic_job_last_start_time", trafficDetail.getConfigtor_traffic_job_last_start_time());
						e.set("configtor_traffic_job_duration", trafficDetail.getConfigtor_traffic_job_duration()<0?"n/a":form.format(trafficDetail.getConfigtor_traffic_job_duration()));
						
						
						
					}
					
					if(StringUtils.isNotBlank(d.getOosla_ticket())&&!"null".equalsIgnoreCase(d.getOosla_ticket())&&d.getOosla_ticket().indexOf("del")>-1){
						e.set("ticket_id",d.getOosla_ticket().substring(d.getOosla_ticket().indexOf(">")+1,d.getOosla_ticket().lastIndexOf("<")));
					}else{
						e.set("ticket_id",d.getOosla_ticket());
					}
					e.set("rack_arrive_time", d.getRack_arrive_time());
					e.set("ticket_id_status",d.getOosla_ticket());
					if( "true".equalsIgnoreCase(PaasContext.getProperty("eo.auto.jiraticketing", "true")) && (StringUtils.isBlank(d.getOosla_ticket())||"null".equalsIgnoreCase(d.getOosla_ticket()))){
						if(StringUtils.isNotBlank(d.getRack_arrive_time()) && !"n/a".equalsIgnoreCase(d.getRack_arrive_time())){
							if(!"Completed".equalsIgnoreCase(d.getOverall_status()) && !"Cancelled".equalsIgnoreCase(d.getOverall_status())){									
								Date arrive = sdf.parse(d.getRack_arrive_time());
								if(new Date().getTime()>(arrive.getTime()+5*24*3600*1000L)){
									JiraClient jclient = JiraClient.getJiraClient();    	
									EntityResult tickets = jclient.findTicketsWithKeywordAndLabel(JiraClient.TYPES.CLCM, rackId, "EO-OOSLA");
									if(null == tickets || null == tickets.getResult() || tickets.getTotalNum() == 0){												
											String ticketId = jclient.createRackOnboardingOOSLATicket(JiraClient.TYPES.CLCM, rackId);
											e.set("ticket_id",ticketId);
											e.set("ticket_id_status",ticketId);
									}else{						
							        	List<Entity>  tList = tickets.getResult();
							        	for(Entity t : tList){
							        		String ticketId = t.get("jira_id");
							        		e.set("ticket_id",ticketId);
							        		String status = t.get("status");
							        		if("Closed".equalsIgnoreCase(status)||"Resolved".equalsIgnoreCase(status)){
							        			ticketId = "<del>"+ticketId+"</del>";
							        		}
							        		e.set("ticket_id_status",ticketId);
							        	}
									}											
								}																
							}
						}
					}
					e.set("oosla_excuse",d.getOosla_excuse()+"");
					e.set("excuse_precfg_oosla",d.getExcuse_precfg_oosla()+"");
					e.set("excuse_precab_oosla",d.getExcuse_precab_oosla()+"");
					e.set("excuse_smi_oosla",d.getExcuse_smi_oosla()+"");
					e.set("excuse_pvsi_oosla",d.getExcuse_pvsi_oosla()+"");
					e.set("excuse_configtor_oosla",d.getExcuse_configtor_oosla()+"");
					e.set("excuse_validaterack_oosla",d.getExcuse_validaterack_oosla()+"");
					e.set("excuse_bootstrap_oosla",d.getExcuse_bootstrap_oosla()+"");
					
					e.set("excuse_precfg_label",d.getExcuse_precfg_label());
					e.set("excuse_precab_label",d.getExcuse_precab_label());
					e.set("excuse_smi_label",d.getExcuse_smi_label());
					e.set("excuse_pvsi_label",d.getExcuse_pvsi_label());
					e.set("excuse_configtor_label",d.getExcuse_configtor_label());
					e.set("excuse_validaterack_label",d.getExcuse_validaterack_label());
					e.set("excuse_bootstrap_label",d.getExcuse_bootstrap_label());
					
					result.appendResult(e);	
					
        		}catch(Exception ignore){}
			}
			r.setResult(result);
			if(StringUtils.isBlank(label)){
				label = "Delayed Delivery;Faulty hardware;Incomplete Bootstrap;Infrastructure (Change or Non Complete);Location Change;Resources;";
			}
			r.setLabel(label);
			if("true".equalsIgnoreCase(report)){
				r.setFilter(start+"$$"+end);
			}else{
				r.setFilter(start+"##"+end);
			}
			r.getStatus().setStatusCode(PaasStatus.OK);			
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/onboardingracks.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/onboardingracks.jsp");
    }

    
    
    @lombok.Generated
    /**
     * Refresh lom status
     *
     * @param region Optional query parameter: region
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param request The HTTP servlet request
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("lomstatusrefresh")
    @Produces("application/json")
    public Response lomstatusrefresh(
    		@QueryParam("region") String region,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpServletRequest request,
            @Context HttpHeaders headers,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("lomstatusrefresh",
        		region, uriInfo, headers, request);
        try {
        	List<LOMStatus> lomStatusList = (List<LOMStatus>)CacheManager.getInstance().get("ipmi.lomhistroy");
        	HashMap<String, ArrayList<LOMStatus>> lomStatusDateMap = new HashMap<String, ArrayList<LOMStatus>>();

        	if(lomStatusList==null || lomStatusList.size()==0) {
        		lomStatusList = IPMIStatusAccess.getLomStatus();

        		if(lomStatusList!=null && lomStatusList.size()>0) {

        			EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
        	  		      "asset*", 999999, true);

        	  		final HashMap<String, String> assetRegionMap = new HashMap<String, String>();
        	  		final HashMap<String, String> assetRackMap = new HashMap<String, String>();
        	  		try {
        	  			if(result!=null && result.getTotalNum()>0) {
        	  		      for(Entity en : result.getResult()) {
        	  		      	if(StringUtils.isNotBlank(en.get("assetid"))){
        	  		      		try {
        	  		          		assetRegionMap.put(en.get("assetid"), StateServerUtil
        	  		      					.getRegion(en.get("rackid")));
        	  		          		assetRackMap.put(en.get("assetid"), en.get("rackid"));
        	  		      		}catch(Exception ignore) {}
        	  		      	}
        	  		      }
        	  			}
        	  		}catch(Exception ignore) {}

        	  		final HashMap<String, String> rackSwitchMap = new HashMap<String, String>();
        	  		result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
        	  		      "switch*", 999999, true);
        	  		try {
        	  			if(result!=null && result.getTotalNum()>0) {
        	  		      for(Entity en : result.getResult()) {
        	  		      	if(StringUtils.isNotBlank(en.get("rackid")) && StringUtils.isNotBlank(en.get("ip"))){
        	  		      		try {
        	  		      			rackSwitchMap.put(en.get("rackid")+"_"+en.get("ip").substring(0, en.get("ip").indexOf(".", en.get("ip").indexOf(".")+1)), en.get("name"));
        	  		      		}catch(Exception ignore) {}
        	  		      	}
        	  		      }
        	  			}
        	  		}catch(Exception ignore) {}
        	  		for(LOMStatus lomStatus: lomStatusList) {
        	  			String assetid = lomStatus.getAssetid();
        	  			String lomip = lomStatus.getLomip();
        	  			lomStatus.setRegion(assetRegionMap.get(assetid));
        	  			lomStatus.setRackid(assetRackMap.get(assetid));
        				String switchKey = null;
        				if(assetid!=null && StringUtils.isNotBlank(lomip) && StringUtils.isNotBlank(assetRackMap.get(assetid))) {
        					try {
        						switchKey = assetRackMap.get(assetid)+"_"+lomip.substring(0, lomip.indexOf(".", lomip.indexOf(".")+1));
        					}catch(Exception ignore) {}
        				}
        				String switchLabel =  null;
        				if(StringUtils.isNotBlank(switchKey)) {
        					switchLabel = rackSwitchMap.get(switchKey);
        				}
        				lomStatus.setSwitchLabel(switchLabel);
        				String date = lomStatus.getDate();
        				ArrayList<LOMStatus> lomByDateList = lomStatusDateMap.get(date);
        				if(lomByDateList==null){
        					lomByDateList = new ArrayList<LOMStatus>();
        					lomByDateList.add(lomStatus);
        					lomStatusDateMap.put(date, lomByDateList);
        				}else{
        					lomByDateList.add(lomStatus);
        				}
        	  		}
        	  		List<String> dateList = new ArrayList<String>();

        	  		dateList = Arrays.asList(lomStatusDateMap.keySet().toArray(new String[0]));
        	  		Collections.sort(dateList);

        	  		String latestDate = null;
        	  		if(dateList!=null && dateList.size()>0){
        	  			latestDate = dateList.get(dateList.size()-1);
        	  		}

        	  		if(StringUtils.isNotBlank(latestDate)){
        	  			for(LOMStatus lomStatus: lomStatusList) {
        	  				if(StringUtils.equalsIgnoreCase(lomStatus.getDate(), latestDate)){
        	  					lomStatus.setLatest(true);
        	  				}
        	  			}
        	  		}

        	  		if(lomStatusList!=null && lomStatusList.size()>0) {
        	  			CacheManager.getInstance().set("ipmi.lomhistroy", lomStatusList, 3*3600);
        	  		}
        		}

        	}


        	if(lomStatusList!=null && lomStatusList.size()>0) {
        		ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
    			List<Future<Boolean>> futures = new ArrayList<>();

        		for(final LOMStatus lomStatus: lomStatusList) {
          			String switchLabel = lomStatus.getSwitchLabel();
          			boolean isLatest = lomStatus.isLatest();
          			if(StringUtils.equalsIgnoreCase(switchLabel, region) && isLatest) {

          				Future<Boolean> future = executorService.submit(new Callable<Boolean>() {
        					@Override
        					public Boolean call() throws Exception {
        						String lomIp = lomStatus.getLomip();
        						try {
        			            	if(StringUtils.isNotBlank(lomIp)) {
                						boolean pingable = NetworkUtil.ping(lomIp, 1);
                						if(pingable) {
                							if(lomStatus.getError_type()==1 || lomStatus.getError_type()==2) {
                								lomStatus.setError_type(0);
                								lomStatus.setStatus(0);
                							}
            								return true;

                						}else {
                							if(lomStatus.getError_type()>2 || lomStatus.getError_type()<=1) {
                								lomStatus.setError_type(2);
                								lomStatus.setStatus(1);
                							}
            								return false;

                						}
        			            	}
        						} catch (Exception e) {
        							LOG.ERROR(HeatMapUtil.class, e, "lomstatusrefresh for "+lomIp);
        						}
        						return false;
        					}
        				});
          				futures.add(future);
          			}
        		}
        		executorService.shutdown();

        		List<Entity> results = new ArrayList<Entity>();
                try {
                	int total = 0;
                	int totalpingable = 0;
                	int totalunpingable = 0;
        			for(Future<Boolean> nbOfEntities : futures){
        				try {
        					boolean pingable = nbOfEntities.get(10, TimeUnit.SECONDS);
        					if(pingable) {
        						totalpingable++;
        					}else {
        						totalunpingable++;
        					}
        					total++;
        				} catch (Exception e) {
        					LOG.ERROR(this, e,"parallel loading from in memory cache error");
        				}
        			}
            		Entity e = new Entity("lomstatusrefresh", null, null);
            		e.set("total", total+"");
            		e.set("totalpingable", totalpingable+"");
            		e.set("totalunpingable", totalunpingable+"");
            		results.add(e);
        			EntityResult entityResult = new EntityResult(results);
            		r.setResult(entityResult);
            		r.getStatus().setStatusCode(PaasStatus.OK);
            		return r.finish(callback);
                } catch (Exception ex) {
                	LOG.DEBUG(HeatMapUtil.class, "Executor timed out");
                }
        	}



        } catch (Exception e) {
        	r.getStatus().setStatusCode(PaasStatus.ERROR);
            LOG.ERROR(this, e, "lomstatusrefresh failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        r.getStatus().setStatusCode(PaasStatus.ERROR);
        return r.finish(callback);
    }
    
    
    
//    /**
//     * Validate Rack: Validates rack status
//     * @param rackid  The rack to be validated - rack id or rack location
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @lombok.Generated
//    @POST
//    @Path("traceValidate/{rackLocation}")
//    @Consumes({MediaType.APPLICATION_XML, MediaType.APPLICATION_JSON})
//    @Produces("application/json")
//    public LomCheckResponse traceValidate(@PathParam("rackLocation") String rackLocation,
//        LomCheckRequest lcRequest,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        LomCheckResponse lcResponse = new LomCheckResponse();
//        lcResponse.setAck(AckValue.SUCCESS);
//
//        try {
//            String rackid = Validator.isRack(rackLocation) ? rackLocation : Validator.getRack(rackLocation);
//            String taskId = lcRequest.getTaskId();
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.notEmpty(taskId,"taskId may not be empty");
//            Validate.isTrue((!StringUtils.isBlank(lcRequest.getRackProfile())) && ValidateRackProfile.isValidStratusProfile(lcRequest.getRackProfile()),
//    		"Not a valid rack profile.");
//            EntityResponse r = new EntityResponse("validateRack", rackid, uriInfo, headers, request);
//
//	        if ("anonymous".equalsIgnoreCase(r.getUser())) {
//	            r.setUser(PaasContext.getProperty("trace.auto.user", "trace_auto_user"));
//	            LOG.INFO(this, "Trace valiate request for rack: " + rackid);
//	        }
//
//            r.setLabel(rackid);
//            if (StateServer.getInstance().isHealthy(r) &&
//                    JobsManager.getInstance().isHealthy(r)) {
//
//                EntityResult result = StateServer.getInstance().rack(rackid.trim(), true,
//                        StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Rack '%s' doesn't exist in CMS", rackid));
//                Entity rack = result.getSingle();
//                Racks.rackExtensions(IndexManager.getInstance().getMaster(), rack);
//                r.setResult(result);
//                JobsManager.getInstance().validateRack(r, rackid, taskId, lcRequest.getRackProfile(),true, false, false);
//                lcResponse.setJobId(r.getId());
//                if ("anonymous".equalsIgnoreCase(r.getUser())) {
//                	EmailClient.getInstance().sendHTML("Trace Validate Request Success: "+rackLocation,
//                    		"Trace validate has been kicked off for rack: " +rackLocation+ " Request: "
//                    		+lcRequest.toString()+" Job id: "+r.getId(), "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
//    	        }
//                return lcResponse;
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Rack validation failure: " + e.getMessage()+" Request: "+lcRequest.toString());
//            lcResponse.setAck(AckValue.FAILURE);
//            lcResponse.setErrorMessage("FATAL: " + "Rack validation failure: " + e.getMessage());
//            EmailClient.getInstance().sendHTML("Trace Validate Request Failed: "+rackLocation,
//            		"Trace validate has failed kicking off the job for rack: " +rackLocation+ " Request: "
//            		+lcRequest.toString()+" Message: "+e.getMessage(), "DL-eBay-Cloud-Remediation@corp.ebay.com", null, null);
//
//        }
//        return lcResponse;
//    }

    /**
     * List all racks with bootstrap tickets.
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @lombok.Generated
    /**
     * Get bootstrap tickets
     *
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
    @Path("bootstrap")
    @Produces("application/json")
    public Response bootstrapRacks(
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("bootstrapRacks", 
                null, uriInfo, headers, request);
        try {
            EntityResult tickets = IndexManager.getInstance().tickets(r.getSource());
            if (tickets != null && tickets.getResult() != null) {
                List<Entity> filtered = new ArrayList<Entity>();
                for (Entity ticket : tickets.getResult()) {
                    if ("Bootstrap Request".equals(ticket.get(StateConstants.TYPE)) &&
                        ticket.contains(StateConstants.RACKID) &&
                        !"true".equals(ticket.get("resolved"))) {
                        filtered.add(ticket);
                    }
                }
                tickets.setResult(filtered);
                r.setResult(tickets);
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        }
        catch (Exception e)
        {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/bootstraprack.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/bootstraprack.jsp");
    }
    
//	/**
//	 * List all onboarding racks.
//	 * @param	startDate	after the date of rack onboarding
//	 * @param	endDate		before the date of rack onboarding
//	 * @param output	Optional output type: json | html (default)
//	 * @param callback	The JSON callback method to be returned with the response object (optional)
//	 * @param headers
//	 * @param uriInfo
//	 * @response.representation.200.mediaType application/json
//	 * @return the json status object
//	 */
//    @lombok.Generated
//	@GET
//	@Path("onboarding")
//	@Produces("application/json")
//	public Response onboardingRacks(
//			@QueryParam("startDate") Date startDate,
//			@QueryParam("endDate") Date endDate,
//			@DefaultValue("false") @QueryParam("currentDate") boolean isCurrentDate,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			 @Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("bootstrapRacks", null, uriInfo, headers, request);
//		try {
//			Date current = null;
//			if (isCurrentDate) {
//				current = new Date();
//			}
//			EntityResult tickets = IndexManager.getInstance().tickets(r.getSource());
//			if (tickets != null && tickets.getResult() != null) {
//				List<Entity> filtered = new ArrayList<Entity>();
//				for (Entity ticket : tickets.getResult()) {
//					if ("Bootstrap Request".equals(ticket.get(StateConstants.TYPE)) && ticket.contains(StateConstants.RACKID)) {
//						Date date = null;
//						if (isCurrentDate) {
//							String dateString = ticket.get("date");
//							SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
//							try {
//								date = formatter.parse(dateString);
//							} catch (Exception e) {
//								continue;
//							}
//							if (date==null) {
//								continue;
//							}
//							if (date.compareTo(current)==0) {
//								filtered.add(ticket);
//							}
//							continue;
//						}
//						if (startDate!=null) {
//							String dateString = ticket.get("date");
//							SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
//							try {
//								date = formatter.parse(dateString);
//							} catch (Exception e) {
//								continue;
//							}
//							if (date==null) {
//								continue;
//							}
//							if (date.before(startDate))
//								continue;
//						}
//						if (endDate!=null) {
//							if (date==null) {
//								String dateString = ticket.get("date");
//								SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
//								try {
//									date = formatter.parse(dateString);
//								} catch (Exception e) {
//									continue;
//								}
//								if (date==null) {
//									continue;
//								}
//								if (date.after(endDate))
//									continue;
//							}
//							if (date.after(date))
//								continue;
//						}
//						filtered.add(ticket);
//					}
//				}
//				tickets.setResult(filtered);
//				r.setResult(tickets);
//			}
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/bootstraprack.jsp", e);
//		}
//		return r.finish(output, callback, "/dashboard/bootstraprack.jsp");
//	}

    /**
     * Retrieve the details of a given rack.
     *
     * @param rackid  The rackid to retrieve
     * @param page   Optional page to display output: /dashboard/rack.jsp (default)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param redirectMessage Optional query parameter: redirectMessage
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("{rackid}")
    @Produces("application/json")
    public Response rack(
            @PathParam("rackid") final String rackid,
            @QueryParam("page") String page,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @QueryParam("redirectMessage") String redirectMessage,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("rack", rackid, uriInfo, headers, request);
        r.setLabel(rackid);

        String opage = "/dashboard/rack.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(rackid.trim(), true,
                        StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", rackid));
                Entity rack = result.getSingle();
                
                try {
                	EntityResult spcResult = StateServer.getInstance().getPolicyGroupByRack(rackid);
                	if (null != spcResult) {
						for (Entity entity : spcResult.getResult()) {
							String spc = SPCCommonService.spcEndpoint(entity);
							if(StringUtils.isNotBlank(spc)){
								rack.set("spc", spc);
								break;
							}
							
						}
					}
                }catch(Exception ignore) {}
                
                try {
                	String az = StateServer.getInstance().getRackAZById(rackid);
                	if (StringUtils.isNotBlank(az)) {
                		rack.set("az", az);
					}
                }catch(Exception ignore) {}
                
                try {
                	String bdate = StateServer.getInstance().bootStrapDateByRack(rackid);
                	if (StringUtils.isNotBlank(bdate)) {
                		rack.set("bootstrapdate", bdate);
					}
                }catch(Exception ignore) {}
                
                JobUtil.checkAdvisoryLocks(rack);
                Racks.rackExtensions(r.getSource(), rack);
                EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(), 
                    rackid, false);
                if (tresult != null && tresult.getTotalNum() > 0) {
                    rack.addChildren("tickets", tresult.getResult());
                }
                EntityResult mresult = IndexManager.getInstance().messages(r.getSource(),
                    rackid);
                if (mresult != null && mresult.getTotalNum() > 0) {
                    rack.addChildren("messages", mresult.getResult());
                }
                try {
                	List<Entity> rackSwitches = new ArrayList<Entity>();                 	
                	Set<String> switches = StateServer.getInstance().getSwitchesByRackid(rackid.trim(), StateServer.SOURCE.DEFAULT);
        			for (String swt: switches) {
        				rackSwitches.add(new Entity(swt,swt,swt));
        			}
                	rack.addChildren("switchlabels", rackSwitches);
                	
                }catch(Exception ignore) {}
                
                /*//get Tech refresh info
                try{
                	Entity srack=StackStashManager.getInstance().getAssetAnalysisRackById(rackid);
                	if (srack!=null){
                		String tyear=srack.get("techrefresh_year");
                		String tmonth=srack.get("techrefresh_month");
                		String tbucket=srack.get("techrefresh_bucket");
                	
                		if (!StringUtils.isEmpty(tyear) && !"0".equals(tyear)){
                			rack.set("techrefresh_year", tyear);
                			rack.set("techrefresh_month", tmonth);
                			rack.set("techrefresh_bucket", tbucket);
                		}
                	}
                }catch (Exception e){
                	LOG.ERROR(this, "error access stackstash");
                }*/

                try {
                    String locationid = Validator.getRackLocation(rackid);
                    if (EcamHealth.isEcamSite(locationid)) {
                        Map<EcamHealth.ATTRIBUTE, String> attributes = EcamHealth.getRackAttributes(locationid);
                        ObjectNode healthAttributes = new ObjectNode(JsonNodeFactory.instance);
                        healthAttributes.put("healthSummary", attributes.get(EcamHealth.ATTRIBUTE.HEALTH_SUMMARY));
                        healthAttributes.put("healthUrl", attributes.get(EcamHealth.ATTRIBUTE.HEALTH_URL));
                        healthAttributes.put("healthEventsUrl", attributes.get(EcamHealth.ATTRIBUTE.HEALTH_EVENTS_URL));
                        healthAttributes.put("capacityAlertCount", attributes.get(EcamHealth.ATTRIBUTE.ALERT_STATUS_CAPACITY_ALERT_COUNT));
                        healthAttributes.put("temperatureAlertCount", attributes.get(EcamHealth.ATTRIBUTE.ALERT_STATUS_TEMPERATURE_ALERT_COUNT));
                        healthAttributes.put("powerAlertCount", attributes.get(EcamHealth.ATTRIBUTE.ALERT_STATUS_POWER_ALERT_COUNT));
                        rack.set("ecamHealthStatus", JacksonUtil.toJSon(healthAttributes));
                    } else {
                        LOG.ERROR(this, "Rack " + rackid + " is not on an ECAM site");
                    }
                } catch (Exception e) {
                    LOG.ERROR(this, e, "Error getting ECAM health status attributes for rack: " + rackid);
                }

                r.setResult(result);
                r.getStatus().setStatusCode(PaasStatus.OK);
                if(StringUtils.isNotBlank(redirectMessage)) {
                	r.getStatus().setRedirectMessage(redirectMessage);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Rack query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }

        return r.finish(output, callback, opage);
    }
    
        
//    /**
//     * Bulk retrieve all the tor switches of a given rack list.
//     *
//     * @param rackids  The rackid list separated with comma
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//	@POST
//	@Path("switches")
//	@Produces("application/json")
//	public Response getSwitches(
//			@FormParam("rackids") String rackids,
//			@FormParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("getRackSwitches", "switches", uriInfo, headers, request);
//		r.setLabel("switches");
//		try {
//			Validate.notEmpty(rackids, "The rackids may not be empty.");
//			if (!r.hasPermission(request, false)) {
//				return r.finish(null, callback, "/dashboard/index.jsp");
//			}
//			String[] rackidList = rackids.split(",");
//			EntityResult result = new EntityResult();
//			for (String rackid : rackidList) {
//				Entity e = new Entity(rackid, rackid, rackid);
//				e.set("rackid", rackid);
//				try {
//					Set<String> switches = StateServer.getInstance().getSwitchesByRackid(rackid.trim(),
//							StateServer.SOURCE.DEFAULT);
//					e.set("switches", switches.toString());
//				} catch (Exception ignore) {}
//
//				result.appendResult(e);
//			}
//			r.setResult(result);
//			r.getStatus().setMessage("get switches succeeded");
//			r.getStatus().setStatusCode(PaasStatus.OK);
//
//		} catch (Exception e) {
//			r.getStatus().setMessage("get switches failed");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			return r.finish(null, callback, null, e);
//		}
//
//		return r.finish(null, callback, null);
//	}

    /**
     * Change the rack status as directed.
     *
     * @param rackid  The rackid to which the asset resides
     * @param rackstatus  Change the rackstatus of the rack: ServingTraffic, Maintenance
     * @param reason  The reason for the state change.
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
    @Path("status/{rackid}")
    @Produces("application/json")
    public Response rackStatus(
            @PathParam("rackid") final String rackid,
            @FormParam("rackstatus") String rackstatus,
            @FormParam("reason") String reason,
            @FormParam("output") String output,
            @FormParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("rackStatus", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.notEmpty(reason, "Change reason may not be empty");
            Validate.isTrue(StateServerUtil.isRackstatus(rackstatus),
                    "The rackstatus is not a valid value: " +
                    StringUtils.join(StateServerUtil.RACKSTATUS.values(), ", "));

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {

                EntityResult result = StateServer.getInstance().rack(rackid.trim(), 
                        true, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", rackid));
                Entity rack = result.getSingle();
                Racks.rackExtensions(r.getSource(), rack);
                r.setResult(result);

                JobsManager.getInstance().rackStatus(r, rackid, 
                        rackstatus, reason);
                return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/rack.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/rack.jsp");
    }

    /**
     * Change the ReservedResource of a rack.  *
     * @param rackid  The rackid to which the asset resides
     * @param reservedresource  The RR value, i.e. RR-Eval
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
    @Path("reservedresource")
    @Produces("application/json")
    public Response rackReservedResource(
            @FormParam("rackid") String rackid,
            @FormParam("reservedresource") String reservedresource,
            @FormParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("rackReservedResource", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        try {
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.notEmpty(reservedresource, "The reservedresource may not be empty.");
            if (!r.hasPermission(request, false)) {
                return r.finish(null, callback, null);
            }
            
            final List<String> assetsList = new ArrayList<>();						
			try {
				List<Entity> list = StateServer.getInstance().getAllAssetsWithinSameRack(rackid);
				if(list!=null) {
					for (Entity at: list) {
						assetsList.add(at.get("resourceId"));
					}
				}
			}catch(Exception ignore) {}
			
            LOG.INFO(this, "-----rack asset list to change RR: " + assetsList);
			Map<String,String> updateResult = StateUpdate.addOrUpdateReservedResource(assetsList, reservedresource, r.getUser());            
            if(updateResult==null || updateResult.toString().contains("failed.")) {
				r.getStatus().setMessage("Failure in moving "+rackid+" to " + reservedresource + (updateResult==null?"":(" : "+updateResult.toString())));
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(null, callback, null);
			}
            
            
            /*
            if (StateServer.getInstance().isHealthy(r) &&  
                    IaasManager.getInstance().isHealthy(r)) {

                if (!IaasManager.getInstance().rackReservedResource(r, rackid, reservedresource)) {
                    r.getStatus().setMessage("Failure in moving " + rackid + " to " + 
                            reservedresource + " : " + r.getStatus().getMessage());
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    return r.finish(null, callback, null);
                }
            }


            if (r.getId() == null) {
                r.getStatus().setMessage("Failure moving rack to reserved resource, no IAAS job ID returned; please contact the reparo team " + PaasContext.getProperty("ctx.email"));
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(null, callback, null);
            }*/ 
            
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.changereservedresource, 
            		MessagingManager.TYPE.RACK, rackid, "Changing reserved resource to "+reservedresource+" ", r.getUser());

            r.getStatus().setMessage("Rack " + rackid + 
                    " was changed to reserved resource " + reservedresource + 
                    " [" + r.getId() + "].");
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "ReservedResource modification failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }

        return r.finish(null, callback, null);
    }
    /**
     * Change the managedby of a rack.  *
     * @param rackid  The rackid to which the asset resides
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param switches Form parameter: switches
     * @param reason Form parameter: reason
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("switchsync")
    @Produces("application/json")
    public Response rackSwitchesSync(
            @FormParam("rackid") String rackid,
            @FormParam("switches") String switches,
            @FormParam("reason") String reason,
            @FormParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("rackSwitchesSync", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        try {        	
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.notEmpty(switches, "The switches may not be empty.");
            if (!r.hasPermission(request, false)) {
                return r.finish(null, callback, null);
            }
			String Url = PaasContext.getProperty("nos.sync.url",
					"https://api.nla.vip.ebay.com/v1/nos/syncDevice?device=");
			String[] swtList = switches.split(",");
			String allResults = "";
			boolean allSuccess = true;
			for (String s : swtList) {
				boolean result = false;
				//NSE-8386 add validation for switch name
				if(StringUtils.containsIgnoreCase(s, ";")||StringUtils.containsIgnoreCase(s, "|")||StringUtils.containsIgnoreCase(s, "&")||StringUtils.containsIgnoreCase(s, "<")||StringUtils.containsIgnoreCase(s, ">")||StringUtils.containsIgnoreCase(s, "$")) {
	    			result = false;
	    			String msg = "invalid switch name: "+s;
	    			allResults += (s+" sync "+(result==true?"succeeded":"failed")+"["+msg+"]; ");
	    			continue;
	    		}
				String msg = null;
				String resp = null;
				Boolean locked = (Boolean)(CacheManager.getInstance().get("nos.lock_"+s));
	    		if(locked==null || !locked) {    			
	    			CacheManager.getInstance().set("nos.lock_"+s, Boolean.TRUE, 3600);
	    		}else {
	    			result = false;
	    			msg = "last sync is too recent, please retry after an hour.";
	    			allResults += (s+" sync "+(result==true?"succeeded":"failed")+"["+msg+"]; ");
	    			continue;
	    		}
				try {
					/*
					String cmd = "curl "+(PaasContext.isDev()?"--proxy 127.0.0.1:8118":"")+" -k -X POST \""+Url+s+"\"";					
					resp = IPMITool.execIgnoreDir(cmd, 120);
					LOG.INFO(BMC.class, "switch sync>>> resp is "+resp);					
					JSONObject o = new JSONObject(resp);
					result = Boolean.parseBoolean(o.getString("success"));
					if(!result) {
						allSuccess = false;
					}
					msg = o.getString("message");
					*/
					
					//NSE-8386 use HttpURLConnection to replace curl call
					URL url = new URL(Url+s);
			        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
			        conn.setRequestMethod("POST");
			        conn.setDoOutput(true);
			        conn.setConnectTimeout(120*1000);
			        conn.setReadTimeout(120*1000);
			        BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream()));
			        String inputLine;
			        StringBuilder response = new StringBuilder();
			        while ((inputLine = in.readLine()) != null) {
			            response.append(inputLine);
			        }
			        in.close();
			        resp = response.toString();
			        LOG.INFO(BMC.class, "switch sync>>> resp is "+resp);	
			        JSONObject o = new JSONObject(resp);
			        result = Boolean.parseBoolean(o.getString("success"));
			        if(!result) {
						allSuccess = false;
					}
					msg = o.getString("message");									
					
				}catch(Exception e) {
					allSuccess = false;
					msg = StringUtils.isNotBlank(resp)?resp:e.getMessage();
				}
				
				allResults += (s+" sync "+(result==true?"succeeded":"failed")+"["+msg+"]; ");
			}            
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.bootstrap, 
            		MessagingManager.TYPE.RACK, rackid, "Syncing switches from NoS "+switches+" ", r.getUser());

            r.getStatus().setMessage(allResults);
            if(allSuccess) {
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "managedBy modification failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }

        return r.finish(null, callback, null);
    }
    
    
    
    
    /**
     * Change the managedby of a rack.  *
     * @param rackid  The rackid to which the asset resides
        * @param managedBy  The managedby value, i.e. stratusrack
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Form parameter: managedby
     * @param reason Form parameter: reason
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("managedby")
    @Produces("application/json")
    public Response rackManagedBy(
            @FormParam("rackid") String rackid,
            @FormParam("managedby") String managedBy,
            @FormParam("reason") String reason,
            @FormParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("rackManagedBy", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        try {
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.notEmpty(managedBy, "The managedBy may not be empty.");
            if (!r.hasPermission(request, false)) {
                return r.finish(null, callback, null);
            }
            if(StringUtils.isBlank(reason)) {
            	reason = "Changing managedBy to "+managedBy+" by user "+ r.getUser();
            }
            StateUpdate.setRackManagedBy(rackid.toUpperCase(), managedBy, r.getUser(), reason);
            
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.bootstrap, 
            		MessagingManager.TYPE.RACK, rackid, "Changing managedBy to "+managedBy+" ", r.getUser());

            r.getStatus().setMessage("Rack " + rackid + 
                    " was changed to managedBy " + managedBy + 
                    " [" + r.getId() + "].");
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "managedBy modification failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }

        return r.finish(null, callback, null);
    }
    
    
    
    
    /**
     * Delete compute all the assets inside a rack
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @lombok.Generated
    /**
     * Delete computes by rack
     *
     * @param rackid Path parameter: rackid
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param request The HTTP servlet request
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("deletecomputes/{rackid}")
    @Produces("application/json")
    public Response deletecomputes(
        @PathParam("rackid") String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpServletRequest request,
        @Context HttpHeaders headers,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("deletecomputes",
            null, uriInfo, headers, request);
        Validate.notEmpty(rackid, "rackid may not be empty");
        Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
        if (!r.hasPermission(request, true)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
        try {
            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(rackid.trim(), true,
                        StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", rackid));
                Validate.isTrue(PaasContext.getProperty("stateserver.racks.blacklist").contains(rackid) || !Validator.isStratusRack(result.getSingle().get(StateConstants.OWNER)),
                "Rack has to be 'non-stratus' owned or QATE rack to perform delete computes operations");
                r.setResult(result);
                JobsManager.getInstance().rackDeleteComputes(r, rackid);
                return r.redirectJob(output, callback, "/dashboard/racks.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/racks.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/racks.jsp");
    }
    
    /**
     * MAF-Validate rack health proactively to keep it ready for future maintenances
     *
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo
     * @param rackid Path parameter: rackid
     * @param request The HTTP servlet request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("mafvalidate/{rackid}")
    @Produces("application/json")
    public Response mafValidate(
        @PathParam("rackid") String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpServletRequest request,
        @Context HttpHeaders headers,
        @Context UriInfo uriInfo)
    {
        EntityResponse r = new EntityResponse("mafValidate", null, uriInfo, headers, request);
        Validate.notEmpty(rackid, "rackid may not be empty");
        Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
        if (!r.hasPermission(request, true)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
        try {
            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult result = StateServer.getInstance().rack(rackid.trim(), true, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1), String.format("Rack '%s' doesn't exist in CMS", rackid));
                r.setResult(result);
                JobsManager.getInstance().mafValidateRack(r, rackid);
                return r.redirectJob(output, callback, "/dashboard/racks.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/racks.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/racks.jsp");
    }

    /**
     * Returns Rack Switches details Asset, NodeDeviceIP, hostname, Bubble, BridgeGroup, Vlan, Subnet, DHCP Scope and 
     * Interfaces details Asset, Interface, Port, Vlan, Subnet
     * 
    * @param rackid
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
    * Path parameter: rackid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("networkdetails/{rackid}")
    @Produces("application/json")
    public Response assets(
        @PathParam("rackid") String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("networkdetails", rackid, uriInfo, headers, request);
        try {
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            
            if (StateServer.getInstance().isHealthy(r)) {
            	long startTime = System.currentTimeMillis();
            	EntityResult result = StateServer.getInstance().rack(rackid, false, 
                        StateServer.SOURCE.DEFAULT);
            	LOG.INFO(this,"Network Details Fetching rack details took: " + (System.currentTimeMillis() - startTime) + "ms");
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Rack '%s' doesn't exist in CMS", rackid));
                final Entity rack = result.getSingle();
                EntityResult assets = StateServer.getInstance().assets(rackid,
                        false, StateServer.SOURCE.DEFAULT);
            	LOG.INFO(this,"Network Details Fetching assets took: " + (System.currentTimeMillis() - startTime) + "ms");
                Validate.isTrue((result.getTotalNum() > 0 ),
                        String.format("No Asset found for rack '%s' in CMS", rackid));
                r.setResult(result);
                EntityResult switchesResult = NetworkManager.getInstance().getRackSwitchDetails(rack, assets);
            	LOG.INFO(this,"Network Details Fetching switches took: " + (System.currentTimeMillis() - startTime) + "ms");
                if (switchesResult != null && switchesResult.getTotalNum() > 0) {
                	rack.addChildren("switches", switchesResult.getResult());
                }
                EntityResult interfacesResult = NetworkManager.getInstance().getRackInterfaceDetails(assets);
            	LOG.INFO(this,"Network Details Fetching interfaces took: " + (System.currentTimeMillis() - startTime) + "ms");
                if (interfacesResult != null && interfacesResult.getTotalNum() > 0) {
                	rack.addChildren("interfaces", interfacesResult.getResult());
                }
               
                r.setResult(result);
                r.setLabel(rackid);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Network Details Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/networkdetails", e);
        }
        return r.finish(output, callback, "/dashboard/networkdetails.jsp");
    }
    
//    /**
//     * NetDBSync makes tools Device Sync and Vlan sync calls.
//     *
//     * @param rackid The rackid on which netdb sync has to be performed
//     * @param output Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @lombok.Generated
//    @GET
//    @Path("netdbsync/{rackid}")
//    @Produces("application/json")
//    public Response netdbsync(
//        @PathParam("rackid") String rackid,
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("netdbsync", rackid, uriInfo, headers, request);
//        try {
//            Validate.notEmpty(rackid, "The rackid may not be empty.");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//
//            if (StateServer.getInstance().isHealthy(r)) {
//            	EntityResult result = StateServer.getInstance().rack(rackid, false,
//                        StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Rack '%s' doesn't exist in CMS", rackid));
//                Validate.isTrue((result.getTotalNum() > 0 ),
//                        String.format("No Asset found for rack '%s' in CMS", rackid));
//                r.setResult(result);
//
//                JobsManager.getInstance().netdbsync(r, rackid);
//                return r.redirectJob(output, callback, "/dashboard/racks.jsp", true);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/networkdetails", e);
//        }
//        return r.finish(output, callback, "/dashboard/racks.jsp");
//    }

	/**
	 * Fix fault domain by rack
	 *
	 * @param rackid Path parameter: rackid
	 * @param output Form parameter: output
	 * @param dryrun Form parameter: dryrun
	 * @param callback Form parameter: callback
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("fixfaultdomain/{rackid}")
	@Produces("application/json")
	public Response fixFaultDomain(@PathParam("rackid") String rackid, @FormParam("output") String output,
			 @FormParam("dryrun") String dryrun,
			@FormParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("rackStatus", rackid, uriInfo, headers, request);
		r.setLabel(rackid);
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			boolean dryRun = true;
			 if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) {
             	dryRun = ServletUtils.parseBoolean(dryrun);
             }
			if (!r.hasPermission(request, false)) {
				return r.finish(null, callback, "/dashboard/index.jsp");
			}

			if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {
				JobsManager.getInstance().fixFaultDomain(r, rackid, dryRun);
				return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Fix Fault Domain Job Failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/rack.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/rack.jsp");
	}
    
    public static void rackExtensions(final String source, Entity entity) {
        EntityResult sresult = IndexManager.getInstance().find(source,
            "rack:" + entity.getName().toLowerCase(), 1, false);
        if (sresult != null && sresult.getResult() != null) {
            for (Entity s : sresult.getResult()) {
                if (s.contains(StateConstants.TICKET)) {
                    entity.set(StateConstants.TICKET, s.get(StateConstants.TICKET));
                    entity.set(StateConstants.TICKETTYPE, s.get(StateConstants.TICKETTYPE));
                }
            }
        }
		entity.set(StateConstants.CLOUD_NATIVE,
				Boolean.toString(CloudNativeRackManager.instance().isRackCloudNative(entity.getName())));
		entity.set(StateConstants.CLOUD_RACK,
				Boolean.toString(CloudNativeRackManager.instance().isCloudRack(entity.getName())));
    }

    public static void rackTicket(final String source, Entity entity, String rackid) {
        Entity ticket = IndexManager.getInstance().ticket(source, rackid);
        if (ticket != null && !StringUtils.isBlank(ticket.get(StateConstants.ID))) {
            entity.set(StateConstants.RACKTICKET, ticket.get(StateConstants.ID));
        }
    }
    
    /**
     * Generate rack validation report 
     *
     * @param manufacturer  The manufacturer of the asset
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
    @Path("rackValidationReport")
    @Produces("application/json")
	public Response rackValidationReport(
			@QueryParam("manufacturer") String manufacturer,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("rackValidationReport", null,
				uriInfo, headers, request);
		try {
			Entity report = null;
			RackValidationReport rackreport = new RackValidationReport(r.getSource(),
                manufacturer);
			rackreport.buildReport();
			report = rackreport.getReport();
			r.setResult(new EntityResult(report));
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Rack report failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/rackreport.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/rackreport.jsp");
	}
    
    /**
     * Returns Rack Switches details Asset, NodeDeviceIP, hostname, Bubble, BridgeGroup, Vlan, Subnet, DHCP Scope and 
     * Port details Asset, Port, Vlan, Subnet
     * 
     * @param rackid All port related information 
     * @param output Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param request
     * @param uriInfo
     * @return json switches and port information
     */
    @lombok.Generated
    /**
     * Get port details by rack
     *
     * @param rackid Path parameter: rackid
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
    @Path("portdetails/{rackid}")
    @Produces("application/json")    
    public Response portdetails(
        @PathParam("rackid") String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	EntityResponse r = new EntityResponse("portdetails", rackid, uriInfo, headers, request);
    	try {
    		Validate.notEmpty(rackid, "The rackid may not be empty.");
    		Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
    		if (StateServer.getInstance().isHealthy(r)) {
    			long startTime = System.currentTimeMillis();
    			EntityResult result = StateServer.getInstance().rack(rackid, false,
    				StateServer.SOURCE.DEFAULT);
    			LOG.INFO(this,"Port Details Fetching rack details took: " + (System.currentTimeMillis() - startTime) + "ms");
    			Validate.isTrue((result.getTotalNum() == 1),
    				String.format("Rack '%s' doesn't exist in CMS", rackid));
    			final Entity rack = result.getSingle();
    			EntityResult assets = StateServer.getInstance().assets(rackid,
    				false, StateServer.SOURCE.DEFAULT);
    			LOG.INFO(this,"Port Details Fetching asset details took: " + (System.currentTimeMillis() - startTime) + "ms");
    			Validate.isTrue((assets.getTotalNum() > 0),
    				String.format("No Asset found for rack '%s' in CMS", rackid));
    			List < Entity > switches = StateServer.getInstance().getRackSwitchesFromRack(rackid,
    				StateServer.SOURCE.DEFAULT);
    			LOG.INFO(this,"Port Details getRackSwitchesFromRack took: " + (System.currentTimeMillis() - startTime) + "ms");
    			Validate.isTrue((switches.size() > 0),
    				String.format("No switches found for rack '%s' in CMS", rackid));
    			r.setResult(result);
    			EntityResult switchesResult = NetworkManager.getInstance().getRackSwitchDetails(rack, assets);
    			LOG.INFO(this,"Port Details getRackSwitchDetails took: " + (System.currentTimeMillis() - startTime) + "ms");
    			if (switchesResult != null && switchesResult.getTotalNum() > 0) {
    				rack.addChildren("switches", switchesResult.getResult());
    			}
    			EntityResult portResult = NetworkManager.getInstance().buildSwitchPortDetails(switches);
    			LOG.INFO(this,"Port Details buildSwitchPortDetails took: " + (System.currentTimeMillis() - startTime) + "ms");
    			if (portResult != null && portResult.getTotalNum() > 0) {
    				rack.addChildren("ports", portResult.getResult());
    			}
    			r.setResult(result);
    			r.setLabel(rackid);
    			r.getStatus().setStatusCode(PaasStatus.OK);
    		}
    	} catch (Exception e) {
    		LOG.ERROR(this, e, "Port Details Query failure: " + uriInfo.getPath());
    		return r.finish(output, callback, "/dashboard/portdetails.jsp", e);
    	}
    	return r.finish(output, callback, "/dashboard/portdetails.jsp");
    }

//    @lombok.Generated
//	@GET
//	@Path("test/{host}/{op}")
//	@Produces("application/json")
//	public Response testCMS(
//			@PathParam("host") String host,
//			@PathParam("op") String op,
//			@Context HttpHeaders headers,
//	        @Context HttpServletRequest request,
//	        @Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("portdetails", "test", uriInfo,
//				headers, request);
//		try {
//			IaasManager.getInstance().asycnAction(r, host, op);
//		} catch (Exception e) {
//			LOG.INFO(this, "Testing iaas job response" + e.getMessage());
//		}
//		return null;
//	} //TODO: remove this after testing is done from preprod.
//

    /**
     * Show parameters to register the rack to Ironic.
     *
     * @param rackid The rackid on which netdb sync has to be performed
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    //@lombok.Generated
    /**
     * Get ironic form by rack
     *
     * @param rackid Path parameter: rackid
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
    /*
    @GET
    @Path("ironicform/{rackid}")
    @Produces("application/json")
    public Response ironicRegistrationForm(
        @PathParam("rackid") String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("rack", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        if (!StateServer.getInstance().isHealthy(r)) {
        	 return r.finish(output, callback, "/dashboard/rack.jsp");
        }
        EntityResult rackResult = null;
        try {
        	//get rack
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (e.g. LVS:LVS01:01-400:16:05)");
            rackResult = StateServer.getInstance().rack(rackid, true, StateServer.SOURCE.DEFAULT);
            Validate.isTrue((rackResult.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", rackid));
            Entity rack = rackResult.getSingle();
            JobUtil.checkAdvisoryLocks(rack);
            Racks.rackExtensions(r.getSource(), rack);
            EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(),
                rackid, false);
            if (tresult != null && tresult.getTotalNum() > 0) {
                rack.addChildren("tickets", tresult.getResult());
            }
            EntityResult mresult = IndexManager.getInstance().messages(r.getSource(),
                rackid);
            if (mresult != null && mresult.getTotalNum() > 0) {
                rack.addChildren("messages", mresult.getResult());
            }
            List<Entity> nodeServers = StateServer.getInstance().nodeServerByRack(rackid, "stratus", StateServer.SOURCE.DEFAULT);
            Validate.isTrue(nodeServers == null, "Stratus servers found in rack " + rackid);
            //rr label
            rackResult.setMetadata("rrLabel", rack.get(StateConstants.RESERVED_RESOURCE));
            //validate native vlans
            Set<String> nativeVlans = StateServer.getInstance().nativeVlansByRack(rackid);
            Validate.notEmpty(nativeVlans, "Native VLANs not found");
            Validate.isTrue(nativeVlans.size() == 1, "Found multiple native vlans: " + StringUtils.join(nativeVlans, ','));
            String nativeVlan = nativeVlans.iterator().next();
            List<Entity> vlanEntities = StateServer.getInstance().vlansByRack(rackid);
            //check vlans
            List<String> vlans = new ArrayList<String>();
            for(Entity vlan : vlanEntities) {
            	vlans.add(vlan.get("vlanNumber"));
            }
            Collections.sort(vlans);
            String concatVlans = StringUtils.join(vlans, ',');
            if(vlans.size() > 0) {
            	Validate.isTrue(vlans.contains(nativeVlan),
            			String.format("Invalid native vlan: %s, valid vlans are: %s", nativeVlan, concatVlans));
            }
            rackResult.setMetadata("vlans", concatVlans);
            rackResult.setMetadata("nativeVlan", nativeVlan);
            //validate subnets
            List<Entity> subnetEntities = StateServer.getInstance().subnetsByNativeVlan(rackid, nativeVlan);
            Validate.notEmpty(subnetEntities, String.format("No subnets found for rack %s", rackid));
            List<String> subnets = new ArrayList<String>();
            for(Entity subnet : subnetEntities) {
            	subnets.add(subnet.getName());
            }
            rackResult.setMetadata("eaz", String.valueOf(StateServer.getInstance().isLegacyEazNetwork(subnets)));
            String bubble = StateServer.getInstance().bubbleByRack(rackid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(bubble, String.format("No bubble found for rack %s", rackid));
            String ironicHost = StateServer.getInstance().getIronicHostBySubnets(subnets);
            String az = IronMan.getInstance().inferRegionBySubnets(rackid.substring(0, 3), subnets, ironicHost);
            if(az == null || az.length() == 0) {
            	    az = IronMan.getInstance().getRegionByDataCenter(StateServer.getInstance().getDataCenterByRack(rackid));
            }
            if(StringUtils.isBlank(az)) {
            	LOG.INFO(this, String.format("Couldn't determine C3 AZ by rack %s", rackid));
            } else {
                rackResult.setMetadata("az", az);
            }
        	rackResult.setMetadata("ironicRegions", StringUtils.join(IronMan.getInstance().getRegionsByServiceType("baremetal"), ","));
            rackResult.setMetadata("subnets", StringUtils.join(subnets.iterator(), ","));
            rackResult.setMetadata("bubble", bubble);
            r.setResult(rackResult);
            r.getStatus().setStatusCode(PaasStatus.OK);
            return r.finish(output, callback, "/dashboard/ironicrackform.jsp");
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            EntityResult result = rackResult == null ? new EntityResult() : rackResult;
            r.setResult(result);
            r.getStatus().setMessage(StringUtils.isBlank(e.getMessage()) ? e.toString() : e.getMessage());
            return r.finish(output, callback, "/dashboard/rack.jsp");
        }
    }
*/
    //@lombok.Generated
    /**
     * Register rack to ironic
     *
     * @param rackid Path parameter: rackid
     * @param bubbleId Form parameter: bubbleid
     * @param subnets Form parameter: subnets
     * @param availabilityZone Form parameter: az
     * @param vrfRack Form parameter: registerasvrf
     * @param flipVlan Form parameter: flipvlan
     * @param targetVpc Form parameter: targetvpc
     * @param ownerType Form parameter: owner_type
     * @param ownerName Form parameter: owner_name
     * @param spc Form parameter: spc
     * @param includeRR Form parameter: include_rr
     * @param output Form parameter: output
     * @param callback Form parameter: callback
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @POST
    @Path("register2ironic/{rackid}")
    @Produces("application/json")
    public Response register2Ironic(
        @PathParam("rackid") final String rackid,
        @FormParam("bubbleid") String bubbleId,
        @FormParam("subnets") String subnets,
        @FormParam("az") String availabilityZone,
        @FormParam("registerasvrf") Boolean vrfRack,
        @FormParam("flipvlan") Boolean flipVlan,
        @FormParam("targetvpc") String targetVpc,
        @FormParam("owner_type") String ownerType,
        @FormParam("owner_name") String ownerName,
        @FormParam("spc") String spc,
        @FormParam("include_rr") Boolean includeRR,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	LOG.INFO(this, "vrfRack: " + vrfRack + ", includeRR: " + includeRR);
    	if(vrfRack == null) {
    		vrfRack = false;
    	}
    	if(flipVlan == null) {
    		flipVlan = false;
    	}
        EntityResponse r = new EntityResponse("rack", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        if (!StateServer.getInstance().isHealthy(r)) {
        	 return r.finish(output, callback, "/dashboard/rack.jsp");
        }
        EntityResult rackResult = null;

        try {
        	//check permission
            Validate.isTrue("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)), "Authorization failed");
        	//get rack
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (e.g. LVS:LVS01:01-400:16:05)");
            if(StringUtils.isBlank(ownerType) && StringUtils.isNotBlank(ownerName)) {
            	throw new IllegalArgumentException("Owner type not specified");
            }
            if(StringUtils.isNotBlank(ownerType) && StringUtils.isBlank(ownerName)) {
            	throw new IllegalArgumentException("Owner name not specified");
            }
            if(StringUtils.isNotBlank(ownerType) && StringUtils.isNotBlank(ownerName)) {
            	Validate.notNull(
            			IronMan.getInstance().getTenantByName(ownerName),
            			"Owner name not found: " + ownerName);
            }
            rackResult = StateServer.getInstance().rack(rackid, true, StateServer.SOURCE.DEFAULT);
            Validate.isTrue((rackResult.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", rackid));
            Entity rack = rackResult.getSingle();
            JobUtil.checkAdvisoryLocks(rack);
            Racks.rackExtensions(r.getSource(), rack);
            EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(),
                rackid, false);
            if (tresult != null && tresult.getTotalNum() > 0) {
                rack.addChildren("tickets", tresult.getResult());
            }
            EntityResult mresult = IndexManager.getInstance().messages(r.getSource(),
                rackid);
            if (mresult != null && mresult.getTotalNum() > 0) {
                rack.addChildren("messages", mresult.getResult());
            }
            //validation
            List<Entity> nodeServers = StateServer.getInstance().nodeServerByRack(rackid, "stratus", StateServer.SOURCE.DEFAULT);
            Validate.isTrue(nodeServers == null, "Stratus servers found in rack " + rackid);

            String nativeVlan = StateServer.getInstance().nativeVlansByRack(rackid).iterator().next();
            List<Entity> subnetEntities = StateServer.getInstance().subnetsByNativeVlan(rackid, nativeVlan);
            if(!vrfRack) {
            	Validate.notEmpty(subnetEntities, String.format("No subnets found for rack %s", rackid));
            }
            List<String> subnetList = new ArrayList<String>();
            if(subnetEntities != null && subnetEntities.size() > 0) {
                for(Entity subnet : subnetEntities) {
                	subnetList.add(subnet.getName());
                }
            }
            String bubble = StateServer.getInstance().bubbleByRack(rackid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(bubble, String.format("No bubble found for rack %s", rackid));
            String ironicHost = StateServer.getInstance().getIronicHostBySubnets(subnetList);
            String az = IronMan.getInstance().inferRegionBySubnets(rackid.substring(0, 3), subnetList, ironicHost);
            if(az == null || az.length() == 0) {
            	    az = IronMan.getInstance().getRegionByDataCenter(StateServer.getInstance().getDataCenterByRack(rackid));
            }
            if(az == null || az.length() == 0) {
        	    		az = availabilityZone;
            }
            Validate.notEmpty(az, String.format("Couldn't determine C3 AZ for rack %s", rackid));
            JobsManager.getInstance().registerIronicRack(r, az, rackid, bubble, subnetList, vrfRack, flipVlan, targetVpc, ownerType, ownerName, spc, includeRR);
            return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            EntityResult result = rackResult == null ? new EntityResult() : rackResult;
            r.setResult(result);
            r.getStatus().setMessage(StringUtils.isBlank(e.getMessage()) ? e.toString() : e.getMessage());
            return r.finish(output, callback, "/dashboard/rack.jsp");
        }
    }
*/
    //@lombok.Generated
    /**
     * Unregister rack for ironic
     *
     * @param rackid Path parameter: rackid
     * @param output Form parameter: output
     * @param callback Form parameter: callback
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @POST
    @Path("deironic/{rackid}")
    @Produces("application/json")
    public Response deIronic(
        @PathParam("rackid") final String rackid,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("rack", rackid, uriInfo, headers, request);
        r.setLabel(rackid);
        if (!StateServer.getInstance().isHealthy(r)) {
        	 return r.finish(output, callback, "/dashboard/rack.jsp");
        }
        EntityResult rackResult = null;

        try {
        	//check permission
            Validate.isTrue("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)), "Authorization failed");
        	//get rack
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (e.g. LVS:LVS01:01-400:16:05)");
            rackResult = StateServer.getInstance().rack(rackid, true, StateServer.SOURCE.DEFAULT);
            Validate.isTrue((rackResult.getTotalNum() == 1),
                    String.format("Rack '%s' doesn't exist in CMS", rackid));
            Entity rack = rackResult.getSingle();
            JobUtil.checkAdvisoryLocks(rack);
            Racks.rackExtensions(r.getSource(), rack);
            EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(),
                rackid, false);
            if (tresult != null && tresult.getTotalNum() > 0) {
                rack.addChildren("tickets", tresult.getResult());
            }
            EntityResult mresult = IndexManager.getInstance().messages(r.getSource(),
                rackid);
            if (mresult != null && mresult.getTotalNum() > 0) {
                rack.addChildren("messages", mresult.getResult());
            }
            //validation
            List<Entity> nodeServers = StateServer.getInstance().nodeServerByRack(rackid, "c3", StateServer.SOURCE.DEFAULT);
            Validate.isTrue(nodeServers == null, "C3 servers found in rack " + rackid);
            List<Entity> subnetEntities = StateServer.getInstance().subnetsByRack(rackid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(subnetEntities, String.format("No subnets found for rack %s", rackid));
            List<String> subnetList = new ArrayList<String>();
            for(Entity subnet : subnetEntities) {
            	subnetList.add(subnet.getName());
            }
            String bubble = StateServer.getInstance().bubbleByRack(rackid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(bubble, String.format("No bubble found for rack %s", rackid));
            	EntityResult assets = StateServer.getInstance().assets(rackid, true, StateServer.SOURCE.DEFAULT);
            	if(assets == null || assets.getTotalNum() == 0) {
            		throw new IllegalArgumentException("Empty rack " + rackid);
            	}
            	String az = IronMan.getInstance().guessRegion(assets.getFirst().getName());
            Validate.notEmpty(az, String.format("Couldn't determine C3 AZ for rack %s", rackid));
            JobsManager.getInstance().deIronic(r, rackid, az);
            return r.redirectJob(output, callback, "/dashboard/rack.jsp", false);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            EntityResult result = rackResult == null ? new EntityResult() : rackResult;
            r.setResult(result);
            r.getStatus().setMessage(StringUtils.isBlank(e.getMessage()) ? e.toString() : e.getMessage());
            return r.finish(output, callback, "/dashboard/rack.jsp");
        }
    }
*/
}

