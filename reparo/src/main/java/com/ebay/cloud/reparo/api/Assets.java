package com.ebay.cloud.reparo.api;

import java.io.File;
import java.net.URL;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.ws.rs.Consumes;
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

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.index.*;

import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.entity.mime.MultipartEntity;
import org.apache.http.entity.mime.content.FileBody;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.auth.RateLimiterService;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ecam.EcamHealth;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.AssetHWFaultsDAO;
import com.ebay.cloud.reparo.db.mongo.data.SelMetric;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.heatmap.sel.SELCollector;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.ipmi.SPCBMCApiClient;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.cronjobs.RestrictedDataAssetSharkJob;
import com.ebay.cloud.reparo.jobs.tasks.CreateLomNodeTask;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.network.PortAutomationManager;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.payload.MongoStorageManager;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.ConsoleLogging;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.cloud.reparo.util.SherlockHealth;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * CMS query
 */
@SwaggerDefinition(tags = @Tag(name = "Assets",
        description = "Per-asset inventory, state and operations: rack asset listings, port/LOM/ping/power status, BMC tests, provisioning, SOL console, reserved resources, warranty and CMS comparisons."))
@Api(value = "/assets", tags = "Assets")
@Path ("/assets")
public class Assets {

    private static final int SEL_ELIST_TIMEOUT_SECONDS = 60;
    private static final int SDR_TYPE_TIMEOUT_SECONDS = 60;

    /**
     * List all assets services for a specific rack.
     *
		* @param rackid  The rackid identifies the rack to search for assets (i.e. LVS:LVS01:01-400:16:05)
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
    @Path("{rackid}")
    @Produces("application/json")
    public Response assets(
		@PathParam("rackid") final String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("assets", rackid, uriInfo, headers, request);
        try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            if (StateServer.getInstance().isHealthy(r)) {
				EntityResult assets = StateServer.getInstance().assets(rackid.trim(), 
                    true, StateServer.SOURCE.DEFAULT);
                Assets.assetExtensions(r.getSource(), assets);
                try {
	                if (assets != null && assets.getResult() != null) {
						for (Entity asset : assets.getResult()){
							if(StringUtils.containsIgnoreCase(asset.get(StateConstants.COMPUTETYPE),"Warm Cache") || StringUtils.containsIgnoreCase(asset.get(StateConstants.COMPUTETYPE),"Baremetal")) {
								asset.set(StateConstants.COMPUTETYPE, "N/A");
							}
							String[] states = new String[] {"WarmCache", "ColdCache", "Allocated", "Provisioned"};
							if(StringUtils.isNotBlank(asset.get(StateConstants.CAPACITY_STATE)) && !Arrays.asList(states).contains(asset.get(StateConstants.CAPACITY_STATE))) {
								asset.remove(StateConstants.CAPACITY_STATE);
							}
	    				}
	    				
	                }
                }catch(Exception ignore){}
                r.setResult(assets);
				r.setLabel(rackid);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/rackassets.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/rackassets.jsp");
    }

	/**
	 * List all assets services which status is 'Allocated' in SNow for a specific rack.
	 *
	 * @param rackid  The rackid identifies the rack to search for assets (i.e. LVS:LVS01:01-400:16:05)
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
	@Path("{rackid}/allocatedassets")
	@Produces("application/json")
	public Response allocatedassets(
			@PathParam("rackid") final String rackid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("allocatedassets", rackid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

			if (StateServer.getInstance().isHealthy(r)) {
				EntityResult assets = StateServer.getInstance().assets(rackid.trim(),
						true, StateServer.SOURCE.DEFAULT);
				Assets.assetExtensions(r.getSource(), assets);

				long startTime = System.currentTimeMillis();

				List<Entity> resultList = new ArrayList<Entity>();
				if (assets != null && assets.getResult() != null) {
					for (Entity asset : assets.getResult()){
						if (StringUtils.equalsIgnoreCase(asset.get(StateConstants.CAPACITY_STATE), "Allocated")) {
							asset.set("x_ebay_dc_asset_u_capacity_state", asset.get(StateConstants.CAPACITY_STATE));
							asset.set("x_ebay_dc_asset_u_capacity_substate", asset.get(StateConstants.CAPACITY_SUBSTATE));
							asset.set("assetId", asset.get(StateConstants.ASSETID));
							resultList.add(asset);
						}
					}
				}
				long endTime = System.currentTimeMillis();
				LOG.INFO(this, "Time taken for filtering allocated assets: " + (endTime - startTime) + " milliseconds");

				EntityResult entityResult = new EntityResult();
				entityResult.setResult(resultList);
				r.setResult(entityResult);
				r.setLabel(rackid);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
    
    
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
    @Path("saverecurringcomments")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response saveooslacomments(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("saverecurringcomments", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String comments = inputs.get("comments").asText();
            String assetid = inputs.get("assetid").asText();
            Validate.notEmpty(assetid, "assetid may not be empty");
            JSONObject userData = StateServer.getInstance().getReparoUserData(assetid);
            if (userData == null) {
                userData = new JSONObject();
            }
            userData.put("recurring_comments", comments);
            StateUpdate.setReparoUserData(assetid, userData, r.getUser(), "Set recurring_comments as " + comments);
            r.getStatus().setStatusCode(PaasStatus.OK);
            						
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "saveooslacomments: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

	/**
	 * Check port status for rack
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
	@Path("{rackid}/portstatus")
	@Produces("application/json")
	public Response rackPortStatus(@PathParam("rackid") final String rackid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("RackPortStatus", rackid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

			if (StateServer.getInstance().isHealthy(r)) {
				EntityResult assets = new EntityResult();
				List<Entity> entities = new ArrayList<>();

				try {
					Map<String, Map<String, String>> rackPortStatus = PortAutomationManager.instance()
							.getRackPortStatus(rackid);
					if (rackPortStatus != null && !rackPortStatus.isEmpty()) {
						for (String assetName : rackPortStatus.keySet()) {
							Entity asset = new Entity("Networking", "PortStatus", assetName);
							asset.set("portId", rackPortStatus.get(asset.getName()).get("portId"));
							asset.set("switchName", rackPortStatus.get(asset.getName()).get("switchName"));
							asset.set("AdminStatus", rackPortStatus.get(asset.getName()).get("AdminStatus"));
							asset.set("LinkStatus", rackPortStatus.get(asset.getName()).get("LinkStatus"));
							asset.set("details", rackPortStatus.get(asset.getName()).get("details"));
							entities.add(asset);
						}
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to get port status for rack");
				}

				assets.setResult(entities);
				r.setResult(assets);
				r.setLabel(rackid);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/rackassets.jsp", e);
		}

		return r.finish("json", callback, "/dashboard/rackassets.jsp");
	}
	
	
	/**
	 * Get lom ping status for rack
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
	@Path("{rackid}/lompingstatus")
	@Produces("application/json")
	public Response rackLomPingStatus(@PathParam("rackid") final String rackid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("RackPingStatus", rackid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			if (StateServer.getInstance().isHealthy(r)) {
				EntityResult assets = StateServer.getInstance().assets(rackid.trim(), 
	                    true, StateServer.SOURCE.DEFAULT);
				if (assets != null && assets.getResult() != null) {
					ExecutorService executor = PaasContext.newFixedThreadPool(50, 10000);
					List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
					
		            for (final Entity asset : assets.getResult()) {
		            	Future<Void> loadLom = executor.submit(new Callable<Void>() {
							public Void call() throws Exception {
								try {
									long startLomIP = System.currentTimeMillis(); // Start		
									EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
											StateServer.SOURCE.DEFAULT);
									if (result != null && result.getResult() != null) {
										Entity lom = result.getSingle();
										if (lom != null) {
											asset.set(StateConstants.LOMIP, lom.getName());
											asset.set(StateConstants.LOMPINGSTATUS, String.valueOf(NetworkUtil.ping(lom.getName())));
										}
									}
		
									// Time consumed
									asset.set("Time of loading lom ip",
											Long.valueOf(System.currentTimeMillis() - startLomIP).toString());
								} catch (Exception e) {
									LOG.WARN(Assets.class, "Failure retrieving lom information: " + asset.getName());
								}
								return null;
							}
						});
						futuresList.add(loadLom);
		            }
		            try {
						executor.shutdown();
						// Wait until all threads are finish
						executor.awaitTermination(30, TimeUnit.SECONDS);
					} catch (Exception ignore) {
						
					}finally{
						executor.shutdownNow();
					}
				}
				r.setResult(assets);
				r.setLabel(rackid);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/rackassets.jsp", e);
		}

		return r.finish("json", callback, "/dashboard/rackassets.jsp");
	}

	
	/**
	 * Check server power status on rack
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
	@Path("{rackid}/serverpowerstatus")
	@Produces("application/json")
	public Response rackServerPowerStatus(@PathParam("rackid") final String rackid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("rackServerPowerStatus", rackid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			if (StateServer.getInstance().isHealthy(r)) {
				EntityResult assets = StateServer.getInstance().assets(rackid.trim(), 
	                    true, StateServer.SOURCE.DEFAULT);
				if (assets != null && assets.getResult() != null) {
					ExecutorService executor = PaasContext.newFixedThreadPool(25, 10000);
					List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
					
		            for (final Entity asset : assets.getResult()) {
		            	Future<Void> loadPowerStatus = executor.submit(new Callable<Void>() {
							public Void call() throws Exception {
								try {
									long start = System.currentTimeMillis(); // Start
									
									String assetid = asset.getName();
									BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
											asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
						        	String response = bmc.exeCommonIPMICommand("power status", 15, 1);	
						        	LOG.INFO(this, assetid + " powerstatus check response: " + response);
						            if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is on")){														
						            	asset.set(StateConstants.POWERSTATUS, "On");										
						            }else if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is off")){
						            	asset.set(StateConstants.POWERSTATUS, "Off");										
						            }else{
						            	asset.set(StateConstants.POWERSTATUS, "Unknown");										
						            }
																// Time consumed
									asset.set("Time of getting power status",
											Long.valueOf(System.currentTimeMillis() - start).toString());
								} catch (Exception e) {
									LOG.WARN(Assets.class, "Failure retrieving power status: " + asset.getName());
								}
								return null;
							}
						});
						futuresList.add(loadPowerStatus);
		            }
		            try {
						executor.shutdown();
						// Wait until all threads are finish
						executor.awaitTermination(60, TimeUnit.SECONDS);
					} catch (Exception ignore) {
						
					}finally{
						executor.shutdownNow();
					}
				}
				r.setResult(assets);
				r.setLabel(rackid);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/rackassets.jsp", e);
		}

		return r.finish("json", callback, "/dashboard/rackassets.jsp");
	}

	@GET
	@Path("{rackid}/{assetid}/bmcmacaddress")
	@Produces("application/json")
	public Response assetBmcMacAddress(
			@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse response = new EntityResponse("assetBmcMacAddress", assetid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.notEmpty(assetid, "The assetid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed.");
			Validate.isTrue(Validator.isAsset(assetid), "The asset id is malformed.");

			EntityResult assetResult = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
			Entity asset = assetResult == null ? null : assetResult.getSingle();
			Validate.notNull(asset, "Asset not found: " + assetid);
            String lomIp = asset.get(StateConstants.LOMIP);
			Validate.notEmpty(lomIp, "The BMC/LOM IP address may not be empty.");
			BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),
					asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC),
					lomIp, null, null);
			String commandOutput = bmc.exeCommonIPMICommand("lan print |grep -i 'Mac Address'", 20, 2);
			String macAddress = commandOutput == null ? "" : commandOutput.trim();
			int separator = macAddress.indexOf(':');
			if (StringUtils.containsIgnoreCase(macAddress, "Mac Address") && separator >= 0) {
				macAddress = macAddress.substring(separator + 1).trim();
			}

			Entity assetMac = new Entity("Asset", "BmcMacAddress", assetid);
			assetMac.set("assetId", assetid);
			assetMac.set("rackId", rackid);
			assetMac.set("bmcMacAddress", Validator.isMacAddress(macAddress) ? macAddress : "");
			assetMac.set("commandOutput", commandOutput == null ? "" : commandOutput);
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(assetMac);
			result.setResult(entities);
			response.setResult(result);
			if (Validator.isMacAddress(macAddress)) {
				response.getStatus().setStatusCode(PaasStatus.OK);
			} else {
				response.getStatus().setStatusCode(PaasStatus.ERROR);
				response.setStatusMessage(PaasStatus.ERROR, "No valid BMC MAC address found in IPMI response.");
			}
		} catch (Exception e) {
			response.getStatus().setStatusCode(PaasStatus.ERROR);
			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return response.finish("json", callback, null);
	}
	
	/**
	 * Check server ping status for rack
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
	@Path("{rackid}/serverpingstatus")
	@Produces("application/json")
	public Response rackServerPingStatus(@PathParam("rackid") final String rackid, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("RackPingStatus", rackid, uriInfo, headers, request);
		try {
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			if (StateServer.getInstance().isHealthy(r)) {
				EntityResult assets = StateServer.getInstance().assets(rackid.trim(), 
	                    true, StateServer.SOURCE.DEFAULT);
				if (assets != null && assets.getResult() != null) {
					ExecutorService executor = PaasContext.newFixedThreadPool(50, 10000);
					List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
					
		            for (final Entity asset : assets.getResult()) {
		            	Future<Void> loadServer = executor.submit(new Callable<Void>() {
							public Void call() throws Exception {
								try {
									long startLomIP = System.currentTimeMillis(); // Start
									EntityResult result = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), SOURCE.DEFAULT);					                
									
									if (result != null && result.getResult() != null) {
										Entity server = result.getSingle();
										if (server != null) {
											asset.set(StateConstants.SERVERIP, server.get(StateConstants.IPADDRESS));
											asset.set(StateConstants.SERVER_PINGSTATUS, String.valueOf(NetworkUtil.ping(server.get(StateConstants.IPADDRESS))));
										}
									}
		
									// Time consumed
									asset.set("Time of loading server ip",
											Long.valueOf(System.currentTimeMillis() - startLomIP).toString());
								} catch (Exception e) {
									LOG.WARN(Assets.class, "Failure retrieving server information: " + asset.getName());
								}
								return null;
							}
						});
						futuresList.add(loadServer);
		            }
		            try {
						executor.shutdown();
						// Wait until all threads are finish
						executor.awaitTermination(30, TimeUnit.SECONDS);
					} catch (Exception ignore) {
						
					}finally{
						executor.shutdownNow();
					}
				}
				r.setResult(assets);
				r.setLabel(rackid);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish("json", callback, "/dashboard/rackassets.jsp", e);
		}

		return r.finish("json", callback, "/dashboard/rackassets.jsp");
	}
	
	
	/**
	 * Update capacity state for asset
	 *
	 * @param assetid Path parameter: assetid
	 * @param state Form parameter: state
	 * @param substate Form parameter: substate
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
	@Path("capacity/state/{assetid}")
	@Produces("application/json")
	public Response updateCapacityState(@PathParam("assetid") final String assetid,
			@FormParam("state")String state,
			@FormParam("substate")String substate,
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers,
			@Context HttpServletRequest request, 
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("updateCapacityState", assetid, uriInfo, headers, request);
		try {
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback, null);
			}
			String[] states = new String[] {"WarmCache", "ColdCache", "Allocated", "Provisioned"};
			String[] substates = new String[] {"Maintenance", "TechRefresh", "FailinPlace", "Healthy"};
			if(StringUtils.isNotBlank(state) && !Arrays.asList(states).contains(state)) {
				r.setResult(new EntityResult());
				r.setStatusMessage(PaasStatus.BADREQUEST, "invalid input. state not in: "+String.join(", ", states));
				return r.finish(output, callback, null);
			}
			
			if(StringUtils.isNotBlank(substate) && !Arrays.asList(substates).contains(substate)) {
				r.setResult(new EntityResult());
				r.setStatusMessage(PaasStatus.BADREQUEST, "invalid input. substate not in: "+String.join(", ", substates));
				return r.finish(output, callback, null);
			}
			
			if(StringUtils.equalsIgnoreCase(state, "WarmCache") || StringUtils.equalsIgnoreCase(state, "ColdCache")) {
				try {
					EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, 
		                    StateServer.SOURCE.DEFAULT);	                
	                Entity nodeServer = noderesult.getFirst();
	                if (nodeServer != null) {
						r.setResult(new EntityResult());
						r.setStatusMessage(PaasStatus.BADREQUEST, "can not set this asset to "+state+" as it has an existing nodeserver in cms");
						return r.finish(output, callback, null);
	                }
				}catch(Exception ignore) {}
			}


			String updateReason = "requester: " + r.getUser() + "; reason: Update capacity state via assets API";
			boolean result = SnowClient.getService().updateWCState(assetid, state, substate, updateReason);

			if(result) {
				r.setResult(new EntityResult());
				r.setStatusMessage(PaasStatus.OK, "update succeeded");
			}else {
				r.setResult(new EntityResult());
				r.setStatusMessage(PaasStatus.ERROR, "update failed");
			}

		} catch (Exception e) {
			LOG.ERROR(this, e, "Check Rack Port Status failure: " + uriInfo.getPath());
			r.setResult(new EntityResult());
			r.setStatusMessage(PaasStatus.ERROR, "update failed: "+e.getMessage());
		}
		return r.finish(output, callback, null);
	}
	
	
	/**
	 * Update capacity state with input
	 *
	 * @param input Form parameter: input
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Produces("application/json")
	@Path("capacity/state")
	public Response getCapacityState(
			@FormParam("input")String input,			
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers,
			@Context UriInfo uriInfo,
			@Context HttpServletRequest hReq){
		LOG.INFO(this, "capacity/state start");
		EntityResponse response = new EntityResponse("getCapacityState", null, uriInfo, headers, hReq);
		if (StringUtils.isBlank(output)) {
			output = "json";
		}
		try {
			if(StringUtils.isBlank(input)) {				
				response.setResult(new EntityResult());
				response.setStatusMessage(PaasStatus.BADREQUEST, "invalid input. which is null.");
				return response.finish(output, callback, null);
			}
			List<String> rackList = Arrays.asList(input.split(","));
			String msg = "";
			
			for(int i=0; i<rackList.size(); i++) {
				String rack = rackList.get(i);
				if(Validator.isRoomLocation(rack) || Validator.isRowLocation(rack)) {
					rack = Validator.getIdFromLocation(rack);
					rackList.set(i, rack);
				}
				if(!Validator.isRack(rack.trim()) && !Validator.isLocation(rack.trim()) && !Validator.isRackRow(rack.trim()) 
						&& !Validator.isRackRoom(rack.trim()) && !Validator.isAsset(rack.trim())) {
					msg+=(rack+" is not a valid location/rack/row/room/asset id;");
				}
			}
			if(StringUtils.isNotBlank(msg)) {
				response.setResult(new EntityResult());
				response.setStatusMessage(PaasStatus.BADREQUEST, msg);
				return response.finish(output, callback, null);
			}
			List<String> assetIdList = new ArrayList<String>();
			
			for(String rack: rackList) {
				if(StringUtils.isNotBlank(rack)) {
					rack = rack.trim();
					if (Validator.isLocation(rack)) {
						rack = Validator.getRack(rack);
					}
					List<Entity> assetList = null;
					if(Validator.isRack(rack)) {
						assetList = StateServer.getInstance().getAllAssetsWithinSameRack(rack);
					}else if(Validator.isRackRow(rack)) {
						assetList = StateServer.getInstance().getAllAssetsWithinSameRackRow(rack);
					}else if(Validator.isRackRoom(rack)) {
						assetList = StateServer.getInstance().getAllAssetsWithinSameRackRoom(rack);
					}else if(Validator.isAsset(rack)) {
						assetList = StateServer.getInstance().getAsset(rack);
					}
										
					if (assetList != null) {
						for (Entity asset : assetList) {
							String assetId = asset.get("resourceId");							
							if(Validator.isAsset(assetId)) {
								assetIdList.add(assetId);								
								
							}
						}
					}									
				}
			}
			
			
			List<Entity> assetAttrs = SnowClient.getService().queryWCStateByIds(assetIdList);
			EntityResult pageResult = new EntityResult(assetAttrs);			
			response.setResult(pageResult);
			response.setStatusMessage(PaasStatus.OK, "");
		} catch (Exception e) {
			response.setResult(new EntityResult());
			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return response.finish(output, callback, null);
	}
	
	
	/**
	 * Update port status for rack
	 *
	 * @param rackid Path parameter: rackid
	 * @param dataStr Request parameter
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param response Request parameter
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("{rackid}/portstatus")
	@Consumes("application/json")
	@Produces("application/json")
	public Response rackPortStatusDashboard(@PathParam("rackid") final String rackid, String dataStr,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context HttpServletResponse response, @Context UriInfo uriInfo) {
		JobsResponse r = new JobsResponse("RackPortStatusDashboard", rackid, uriInfo, headers, request);
		try {
			output = "json";
			String indexVersion = Long.toString(new Date().getTime());
			String url = PaasContext.getProperty("networking.rack.port.status.url",
					"http://localhost:8089/networking/port/status") + "?index_version=" + indexVersion;

			final StringEntity stEntity = new StringEntity(dataStr, "UTF-8");
			stEntity.setContentType("application/json");
			String resp = NetworkUtil.perform(url, stEntity, NetworkUtil.OpType.POST, null, null, null, null, null,
					NetworkUtil.CHECK_TIMEOUT, true);

			ObjectNode jsonResp = JacksonUtil.readValue(resp, ObjectNode.class);
			if (jsonResp != null) {
				jsonResp.put("status", "OK");
				jsonResp.put("indexVersion", indexVersion);
				jsonResp.put("dashboardBaseUrl", PaasContext.getProperty(
						"networking.rack.port.status.dashboard.base.url",
						"http://10.169.106.42:5601/app/kibana#/dashboard/be5a3f40-bc93-11e8-8f38-03c83edb5323"));
			} else {
				jsonResp = new ObjectNode(JsonNodeFactory.instance);
				jsonResp.put("status", "Failure");
				jsonResp.put("message", "failed to check rack port status");
			}
			return Response.status(javax.ws.rs.core.Response.Status.OK).entity(JacksonUtil.toJSon(jsonResp)).build();

		} catch (Exception e) {
			LOG.ERROR(this, e, "Check Rack Port Status failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/jobs.jsp", e);
		}
	}

    /**
     * Change the ReservedResource of an asset.
     *
     * @param rackid  The rackid to which the asset resides
     * @param assetid  The assetid identifies the asset to change the reserved resource for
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
    public Response assetReservedResource(
        @FormParam("rackid") String rackid,
        @FormParam("assetid") String assetid,
        @FormParam("reservedresource") String reservedresource,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo)
    {
        PaasResponse r = new PaasResponse("assetReservedResource", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);
        try {
            Validate.notEmpty(assetid, "The assetid may not be empty.");
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.notEmpty(reservedresource, "The reservedresource may not be empty.");
            if (!r.hasPermission(request, false)) {
				return r.finish(null, callback, null);
            }
            
            EntityResult result = StateServer.getInstance().asset(rackid, assetid, SOURCE.DEFAULT);
            if (result == null || result.getTotalNum() != 1) {
            	r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(null, callback, null);
            }
            Entity asset = result.getSingle();
            String currRR = asset.get(StateConstants.RESERVED_RESOURCE);
            Map<String,String> updateResult = StateUpdate.addOrUpdateReservedResource(Arrays.asList(assetid), reservedresource, r.getUser());
	        // sddz cms dual write, only for reserved resource with -ISO suffix
	        try {
		        boolean needSddzDualWrite = PaasContext.getBooleanProperty("cms.sddz.dualwrite", false)
				        && StringUtils.endsWithIgnoreCase(reservedresource, "-ISO");
		        if (needSddzDualWrite) {
			        Map<String,String> sddzUpdateResult = StateUpdate.sddzAddOrUpdateReservedResource(Arrays.asList(assetid), reservedresource, r.getUser());
			        if(sddzUpdateResult==null || !StringUtils.equalsIgnoreCase("success", sddzUpdateResult.get(assetid))) {
				        LOG.ERROR(this, "Failure in moving " + assetid + " to RR in sddz CMS" +
						        reservedresource + (sddzUpdateResult==null?"":(" : "+sddzUpdateResult.get(assetid))));
			        }
					LOG.INFO(this, "Changing to RR in sddz CMS from "+currRR+" to "+reservedresource+" "+ r.getUser());

			        LOG.INFO(this, "Asset " + assetid +
					        " was changed to RR in sddz CMS " + reservedresource +
					        " [" + r.getId() + "], the asset will reflect the change shortly.");
		        }
	        } catch (Exception e) {
		        String errMsg = "sddz Exception occured while change to RR in sddz CMS "
				        + reservedresource + " for " + assetid;
		        LOG.ERROR(this, errMsg + " " + e.getMessage());
	        }
            //if (!IaasManager.getInstance().assetReservedResource(r, assetid, reservedresource)) {
            if(updateResult==null || !StringUtils.equalsIgnoreCase("success", updateResult.get(assetid))) {
                r.getStatus().setMessage("Failure in moving " + assetid + " to " + 
                    reservedresource + (updateResult==null?"":(" : "+updateResult.get(assetid))));
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(null, callback, null);
            }
            /*
            if (r.getId() == null) {
                r.getStatus().setMessage("Failure moving asset to reserved resource, no IAAS job ID returned; please contact the reparo team " + PaasContext.getProperty("ctx.email"));
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                return r.finish(null, callback, null);
            }*/
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.changereservedresource, 
            		MessagingManager.TYPE.ASSET, assetid, "Changing reserved resource from "+currRR+" to "+reservedresource+" ", r.getUser());

            r.getStatus().setMessage("Asset " + assetid + 
                " was changed to reserved resource " + reservedresource + 
                " [" + r.getId() + "], the asset will reflect the change shortly.");
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "ReservedResource modification failure: " + uriInfo.getPath());
            return r.finish(null, callback, null, e);
        }

        return r.finish(null, callback, null);
    }
    
    /**
     * Check if the asset holds any restricted data.
     *
     * @param assetid  The asset id
     * @param rackid  The rackid on which the asset resides
     * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
	 * @param output Optional output type: json | html (default)
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
	@GET
	@Path("restricteddata/{rackid}/{assetid}")
	@Produces("application/json")
	public Response assetRestrictedData(
			@PathParam("assetid") String assetid,
			@PathParam("rackid") String rackid, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request, 
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("assetRestrictedData", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);
		try {
			Validate.notEmpty(assetid, "The assetid may not be empty.");
			Validate.notEmpty(rackid, "The rackid may not be empty.");
			if (!r.hasPermission(request, false)) {
				return r.finish(null, callback, "/dashboard/index.jsp");
			}

			String vpc = RestrictedDataAssetSharkJob.existsInDB(assetid);
			if (StringUtils.isBlank(vpc)) {
				r.setStatusMessage(PaasStatus.OK, "No restricted data found on " + assetid);
			} else {
				r.setStatusMessage(PaasStatus.ERROR, assetid + " holds restricted data. VPC: " + vpc);
			}
			Assets.loadAsset(r, rackid.trim(), assetid.trim(), true, true, false);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Restricted data verification failure: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/asset.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/asset.jsp");
	}
    
	/**
	 * Change the ReservedResource of multiple assets.
	 *
	 * @param assetids
	 *            The assetid identifies the asset to change the reserved resource
	 *            for
	 * @param reservedresource
	 *            The RR value, i.e. RR-Eval
	 * @param callback
	 *            The JSON callback method to be returned with the response object
	 *            (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Form parameter: AssetIDs
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("bulkreservedresource")
	@Produces("application/json")
	public Response assetsReservedResource(@FormParam("AssetIDs") String assetids,
			@FormParam("reservedresource") String reservedresource, @FormParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		PaasResponse r = new PaasResponse("assetsReservedResource", assetids, uriInfo, headers, request);
		r.setLabel(assetids);
		try {
			Validate.notEmpty(assetids, "The assetids may not be empty.");
			Validate.notEmpty(reservedresource, "The reservedresource may not be empty.");
			if (!r.hasPermission(request, false)) {
				return r.finish(null, callback, "/dashboard/index.jsp");
			}

			List<String> assetsList = new ArrayList<String>();
			String[] alist = assetids.split("[\\s,]+");
			for (String assetId : alist) {
				assetsList.add(assetId);
			}
			LOG.INFO(this, "-----Asset list to change RR: " + assetsList);
			Map<String,String> updateResult = StateUpdate.addOrUpdateReservedResource(assetsList, reservedresource, r.getUser());            
            if(updateResult==null || updateResult.toString().contains("failed.")) {
			//if (!IaasManager.getInstance().assetsReservedResource(r, assetsList, reservedresource)) {
				r.getStatus().setMessage("Failure in moving the list of assets to " + reservedresource + (updateResult==null?"":(" : "+updateResult.toString())));
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(null, callback, null);
			}
			LOG.INFO(this, "-----IAAS job id to change RR: " + r.getId());
			/*
			if (r.getId() == null) {
				r.getStatus().setMessage(
						"Failure moving the assets to reserved resource, no IAAS job ID returned; please contact the reparo team " + PaasContext.getProperty("ctx.email"));
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(null, callback, null);
			}*/
			for (String assetId : alist) {
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.changereservedresource, MessagingManager.TYPE.ASSET, assetId, 
						"Changing reserved resource to " + reservedresource + " ", r.getUser());
			}

			r.getStatus().setMessage("Moved assets to reserved resource " + reservedresource + " [" + r.getId() + "], the asset will reflect the change shortly.");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "ReservedResource modification failure: " + uriInfo.getPath());
			return r.finish(null, callback, null, e);
		}

		return r.finish(null, callback, null);
	}

    /**
     * Enable console logging on an asset.  
     *
     * @param rackid  The rackid to which the asset resides
		* @param assetid  The assetid identifies the asset to start logging
     * @param lomip  The lomip to enable console logging on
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
    @Path("consoleLogging/{rackid}/{assetid}")
    @Produces("application/json")
    public Response consoleLogging(
        @PathParam("rackid") final String rackid,
		@PathParam("assetid") final String assetid,
        @FormParam("lomip") String lomip,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("consoleLogging", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
        r.setParent(rackid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            Validate.notEmpty(lomip, "Asset LOMIP may not be empty");

            if (StateServer.getInstance().isHealthy(r)) {
				EntityResult result = StateServer.getInstance().asset(rackid, assetid,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
					String.format("Asset '%s' doesn't exist in CMS", assetid));
                Entity asset = result.getSingle();
                ConsoleLogging.enableConsoleLogging(r, StateServerUtil.getRackTLA(rackid), 
                    lomip, asset.get("serial"));
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset console logging failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
    
    
    /**
     * Provision a baremetal with the selected image
     *
     * @param rackid  The rackid to which the asset resides
		* @param assetid  The assetid identifies the asset on which provisiong should take place
		* @param imagename Image name of the server
     * @param output   Optional output type: json (default) | html
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
	* Form parameter: imagename
     * @param environment Form parameter: environment
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    /*
    @POST
    @Path("provision/{rackid}/{assetid}")
    @Produces("application/json")
    public Response provision(
            @PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid,
            @FormParam("imagename") final String imagename,
            @FormParam("environment") final String environment,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo
    ) {
		EntityResponse r = new EntityResponse("provision", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
        r.setParent(rackid);
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.notEmpty(imagename, "Image name cannot be empty");
            String[] profileArray = imagename.split(" ");
            Validate.isTrue(profileArray.length == 2, "Image doesnt have profile name and version.");

            Validate.notEmpty(environment, "Environment name cannot be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            if (!r.hasPermission(request, true)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r)) {
                String profile = profileArray[0].trim();
                String version = profileArray[1].trim();
				EntityResult result = StateServer.getInstance().asset(rackid, assetid,
                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
						String.format("Asset '%s' doesn't exist in CMS", assetid));
                Entity asset = result.getSingle();
                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
				JobsManager.getInstance().baremetalprovision(r, assetid, rackid, environment, profile, version,
                    asset.get(StateConstants.CLASS_OF_SERVICE), asset.get(JobConstants.ASSET_TAG), availabilityZone);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/asset.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/asset.jsp");
    }
*/
    /**
     * Check cloudNative status for fqdn
     *
     * @param fqdn Path parameter: fqdn
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @param hReq The HTTP servlet request
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
	@Produces("application/json")
	@Path("cloudNativeInPhantom/{fqdn}")
    public Response assetIscloudNativeInPhantom(@PathParam("fqdn")String fqdn,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq,
									   @QueryParam("output") String output,
									   @QueryParam("callback") String callback){
    	EntityResponse r = new EntityResponse("getCloudNativeInPhantom","",uriInfo,headers,hReq);

    	try{
    		Validate.notEmpty(fqdn);
			Entity entity = new Entity("phantom","cloudNativeInPhantom","");
			entity.set(StateConstants.CLOUD_NATIVE,Boolean.toString(CloudNativeRackManager.instance().isAssetCloudNativeInPhantom(fqdn)));
			EntityResult entityResult = new EntityResult();
			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.setStatusMessage(PaasStatus.OK,"Success to check if asset is cloud native from phantom");
		}catch(Exception e){
    		LOG.ERROR(this,e,"Query failure: "+uriInfo.getPath());
			r.setStatusMessage(PaasStatus.ERROR,"Failed to check if asset is cloud native from phantom");
		}
    	return r.finish(output,callback,null);
	}

    
    /**
     * GET asset spc status for asset
     *
     * @param rackid Path parameter: rackid
     * @param assetid Path parameter: assetid
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @param hReq The HTTP servlet request
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    @Path("assetspcstatus/{rackid}/{assetid}")
    public Response assetSpcStatus(@PathParam("rackid")String rackid,@PathParam("assetid")String assetid,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq,
    		@QueryParam("output") String output,
            @QueryParam("callback") String callback){
    	
    	EntityResponse r = new EntityResponse("getAssetSpcStatus", "", uriInfo, headers, hReq);
    	EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
    	if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
    		sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
    	}
    	if(null != sresult && sresult.getTotalNum() == 1){
    		try {
    			spcExtensions(sresult.getSingle(),true);
    			r.setResult(sresult);
    			r.setStatusMessage(PaasStatus.OK, "retrieve spc status success");
    		} catch (Exception e) {
    			r.setStatusMessage(PaasStatus.ERROR, "retrieve spc status fail");
    		}
		}else{
			r.setStatusMessage(PaasStatus.ERROR, "retrieve spc status fail");
		}
    	
    	return r.finish(output, callback, null);
    }

	@GET
	@Produces("application/json")
	@Path("bmctest/{rackid}/{assetid}")
	public Response bmcTest(@PathParam("rackid")String rackid,@PathParam("assetid")String assetid,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq,
	                        @QueryParam("output") String output,
	                        @QueryParam("callback") String callback){

		EntityResponse r = new EntityResponse("getBMCTest", "", uriInfo, headers, hReq);
		EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
		if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
			sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
		}
		if(null != sresult && sresult.getTotalNum() == 1){
			try {
				List<String> testedSpcs = new ArrayList<>();
				Entity asset = sresult.getSingle();
				EntityResult result = StateServer.getInstance().getPolicyGroupFromSubnetByAssetId(asset.getName());
				if(null != result  && result.getTotalNum() > 0){
					JSONObject ipmiSpcResult = new JSONObject();
					JSONObject redfishSpcResult = new JSONObject();
					BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER),
							asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
					LOG.INFO(this, "Asset page BMC test started: asset=[" + assetid + "], rack=[" + rackid
							+ "], lomIp=[" + bmc.getLOMIP() + "], spcCandidates=[" + result.getTotalNum() + "].");

					for(Entity entity : result.getResult()){
						String spc = SPCCommonService.bmcEndpoint(entity);
						if(StringUtils.isNotBlank(spc)){
							if(testedSpcs.contains(spc)){
								continue;
							}
							testedSpcs.add(spc);
							if (!spc.endsWith("bmc") && !spc.endsWith("bmc/")) {
								spc = spc + (spc.endsWith("/")?"":"/") + "bmc";
							}
							String resIPMI = null;
							String resRedfish = null;
							URL url = new URL(spc);
							try {
								resIPMI = String.valueOf(BMCSmartProxy.getInstance().test(spc, bmc.getLOMIP()));
								LOG.INFO(this, "Asset page BMC test result: asset=[" + assetid + "], lomIp=[" + bmc.getLOMIP()
										+ "], provider=[ipmi], spc=[" + spc + "], result=[" + resIPMI + "].");
							} catch (Exception e) {
								String msg = "CONNERROR SPC API failed.";
								LOG.ERROR(this, e, "Asset page BMC test failed: asset=[" + assetid + "], lomIp=[" + bmc.getLOMIP()
										+ "], provider=[ipmi], spc=[" + spc + "].");
								resIPMI = msg;
							}
							ipmiSpcResult.put(url.getHost(), resIPMI);
							if(null != ipmiSpcResult.keySet() && !ipmiSpcResult.keySet().isEmpty()){
								asset.set(StateConstants.IPMI_SPC_STATUS, ipmiSpcResult.toString());
							}

							// redfish bmc test
							if(SPCBMCApiClient.getInstance().isG9OrGreaterSku(bmc)) {
								String redfishEndpoint = SPCBMCApiClient.getInstance().appendRedfishProvider(spc);
								if(!StringUtils.equals(spc, redfishEndpoint)) {
									try {
										LOG.INFO(this, "Retry " + BMCOperation.BMCTEST + " with bmc_provider=redfish for asset " + bmc.getAssetId());
										resRedfish = String.valueOf(BMCSmartProxy.getInstance().test(redfishEndpoint, bmc.getLOMIP()));
										LOG.INFO(this, "Asset page BMC test result: asset=[" + assetid + "], lomIp=[" + bmc.getLOMIP()
												+ "], provider=[redfish], spc=[" + redfishEndpoint + "], result=[" + resRedfish + "].");
									} catch (Exception e) {
										String msg = "CONNERROR SPC API failed.";
										LOG.ERROR(this, e, "Asset page BMC test failed: asset=[" + assetid + "], lomIp=[" + bmc.getLOMIP()
												+ "], provider=[redfish], spc=[" + redfishEndpoint + "].");
										resRedfish = msg;
									}
									redfishSpcResult.put(url.getHost(), resRedfish);
									if(null != redfishSpcResult.keySet() && !redfishSpcResult.keySet().isEmpty()){
										asset.set(StateConstants.REDFISH_SPC_STATUS, redfishSpcResult.toString());
									}
								}
							}
							break;
						}
					}
				}else{
					LOG.WARN(this, "Asset page BMC test skipped: no SPC policy group found for asset=[" + assetid
							+ "], rack=[" + rackid + "].");
				}
				r.setResult(sresult);
				r.setStatusMessage(PaasStatus.OK, "retrieve spc status success");
			} catch (Exception e) {
				LOG.ERROR(this, e, "Asset page BMC test failed: asset=[" + assetid + "], rack=[" + rackid + "].");
				r.setStatusMessage(PaasStatus.ERROR, "retrieve spc status fail");
			}
		}else{
			LOG.WARN(this, "Asset page BMC test skipped: asset lookup did not return exactly one record for asset=["
					+ assetid + "], rack=[" + rackid + "].");
			r.setStatusMessage(PaasStatus.ERROR, "retrieve spc status fail");
		}

		return r.finish(output, callback, null);
	}
    
    /**
     * GET asset warrantydate by {assetid}
     *
     * @param assetid Path parameter: assetid
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @param hReq The HTTP servlet request
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    @Path("assetwarrantydate/{assetid}")
    public Response assetWarrantyEndDay(@PathParam("assetid")String assetid,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback){
    	
        
        EntityResponse r = new EntityResponse("getWarrantyEndDay", "", uriInfo, headers, hReq);
        String date = "Unknown";
        boolean oow = false;
        EntityResult result = new EntityResult();
        Entity entry = new Entity("WarrantyEndDay", null, null);
        //r.setStatusMessage(PaasStatus.ERROR, "this function is not supported anymore, please contact servicenow team for details");
        try {
        	String rackId = null;
        	if(Validator.isRack(assetid)) {
        		rackId = Validator.getRackLocation(assetid);
        	}else {
        		rackId = Validator.getRackLocation(StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT));
        	}
	        Date logicalTR = SnowClient.getService().getRackDeadLine(rackId, false);
	        DateFormat dateFormat = new SimpleDateFormat("MM-yyyy");
	        date = dateFormat.format(logicalTR);
	        
	        Calendar c = Calendar.getInstance();
	        c.setTime(new Date());
	        c.add(Calendar.DATE, 30);
	        
	        if(logicalTR.before(c.getTime())) {
	        	oow = true;
	        }
	        r.setStatusMessage(PaasStatus.OK, "get assetWarrantyEndDay success");
        }catch(Exception e) {
        	r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        }
        entry.set("date", date);
        entry.set("oow", Boolean.toString(oow));
        result.setMetadata(entry);
        r.setResult(result);
        
 /*       try {
        	
            date = TraceService.getService().warrantyEndDay(assetid); 
            LOG.INFO(this, "Warranty end date from trace is " + date);
            if(date != null) {
                SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss SSS ZZZZ"); 
                Date endDate = null;
                try {
                    endDate = formatter.parse(date);
                } catch (Exception e1) {
                    LOG.ERROR(this, e1, "Error happens during parse warranty end day");
                }
                if(endDate != null) {
                    Date today = new Date();
                    if(endDate.before(today)) {
                        oow = true;
                    }
                    if(date != null) {
                        date = date.substring(0, date.indexOf(' '));
                    }
                }
                r.setStatusMessage(PaasStatus.OK, "retrieve warranty end day success");
            } else {
                date = "(Empty field in trace)";
            }
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error happens during get warranty end day from trace");
            r.setStatusMessage(PaasStatus.ERROR, "retrieve warranty end day failed");
            date = "(failed to get field in trace)";
        }     
        EntityResult result = new EntityResult();
        Entity entry = new Entity("WarrantyEndDay", null, null);
        entry.set("date", date);
        entry.set("oow", Boolean.toString(oow));
        result.setMetadata(entry);
        r.setResult(result);
 */
        return r.finish(output, callback, null);
    }
    
    /**
     * Check asset is in minios by /{rackid}/{assetid}
     *
     * @param rackid Path parameter: rackid
     * @param assetid Path parameter: assetid
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param uriInfo URI information for the request
     * @param hReq The HTTP servlet request
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Produces("application/json")
    @Path("assetinminios/{rackid}/{assetid}")
    public Response assetInMiniOS(@PathParam("rackid")String rackid,@PathParam("assetid")String assetid,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback){
        
        EntityResponse r = new EntityResponse("getInMiniOS", "", uriInfo, headers, hReq);
        EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
        if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
            sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
        }
        if(null != sresult && sresult.getTotalNum() == 1){
            try {
                EntityResult result = new EntityResult();
                Entity in = new Entity("isInMiniOS", null, null);
                Entity asset = sresult.getSingle();
                BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
                        asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null);
                String ip = miniOSIP(bmc);
                in.set("isInMiniOS", Boolean.toString(bmc.inMinios(ip)));
                in.set("miniOSIP", ip == null ? "Unknown":ip);
                result.addMetadata(in);
                r.setResult(result);
                r.setStatusMessage(PaasStatus.OK, "retrieve in minios success");
            } catch (Exception e) {
                r.setStatusMessage(PaasStatus.ERROR, "retrieve in minios fail");
            }
        }else{
            r.setStatusMessage(PaasStatus.ERROR, "retrieve in minios fail");
        }
        
        return r.finish(output, callback, null);
    }

    
    
    /**
	 * Set managedby of a given asset.
	 *
	 * @param assetid
	 *            The assetid identifies the asset metadata to retrieve
	 * @param owner            
	 *            new value updated to managedby
	 * @param message            
	 *            message for the reason             
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
    @POST
    @Path("managedby")
    @Produces("application/json")
    public Response setManagedBy(        
    	@FormParam("assetid") final String assetid,
        @FormParam("owner") String owner,              
        @FormParam("message") String message,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	
    	final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
    	LOG.INFO(this, "setmanagedby: " + owner + ", user: " + r.getUser() + ", message: " + message);
    	
		r.setLabel(assetid);

		try {
			if (!r.hasPermission(request, false)) {
				return r.finish(output, callback, null);
			}
			if (RateLimiterService.instance().tryAcquireByLimiterName(RateLimiterService.LIMITER_API_MANAGEDBY)){
				Validate.notEmpty(assetid, "assetid may not be empty");
				Validate.notEmpty(owner, "owner may not be empty");			
				Validate.notEmpty(message, "message may not be empty");
				Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
				StateUpdate.setAssetServerManagedBy(assetid.toUpperCase(), owner, r.getUser(), message);
				// sddz cms
				try {
					Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(assetid, StateServer.SOURCE.DEFAULT);
					if (reservedResource != null) {
						boolean needSddzDualWrite = PaasContext.getBooleanProperty("cms.sddz.dualwrite", false)
								&& StringUtils.endsWithIgnoreCase(reservedResource.getName(), "-ISO");
						if (needSddzDualWrite) {
							StateUpdate.sddzSetAssetServerManagedBy(assetid.toUpperCase(), owner, r.getUser(), message);
							LOG.INFO(this, "sddz Asset set managedby succeeded");
						}
					}

				} catch (Exception e) {
					String errMsg = "sddz Exception occured while set managedby to " + owner + " for " + assetid;
					LOG.ERROR(this, errMsg + " " + e.getMessage());
				}
				r.getStatus().setMessage("Asset set managedby succeeded");
				r.getStatus().setStatusCode(PaasStatus.OK);
			}else {
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				r.setStatusMessage(PaasStatus.BADREQUEST, "Rate limit reached. 5 requests allowed per sec.");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset set managedby failure: " + uriInfo.getPath());
			r.getStatus().setMessage("Asset set managedby failure: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
    }

	/**
	 * Update asset BIOS/BMC version in CMS for WIRI.
	 *
	 * @param assetid Form parameter: assetid
	 * @param biosVersion Form parameter: biosVersion
	 * @param bmcVersion Form parameter: bmcVersion
	 * @param reason Form parameter: reason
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
	@POST
	@Path("assetupdatewiri")
	@Produces("application/json")
	public Response assetUpdateWiri(
			@FormParam("assetid") final String assetid,
			@FormParam("biosVersion") String biosVersion,
			@FormParam("bmcVersion") String bmcVersion,
			@FormParam("reason") String reason,
			@FormParam("output") String output,
			@FormParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
		r.setLabel(assetid);

		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.notEmpty(reason, "reason may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			if (!r.hasPermission(request, true)) {
				throw new Exception("no permission to execute");
			}

			CMSUpdate.assetUpdateWiri(assetid, biosVersion, bmcVersion, reason, r.getUser());
			r.getStatus().setMessage("Asset update wiri succeeded");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset update wiri failure: " + uriInfo.getPath());
			r.getStatus().setMessage("Asset update wiri failed: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}


	public static void validateAndSyncTickets(String assetid, String days, String callpeers) {
		Validate.notEmpty(assetid, "assetid may not be empty");
		Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
		int d = 60;
		try {
			d = Integer.parseInt(days);
		} catch (Exception ignore) {}

		TicketIndex tindex = (TicketIndex) IndexManager.getInstance().getIndex(IndexManager.getInstance().getMaster(), IndexManager.TICKETS_INDEX);
		if (tindex != null && tindex.getList() != null) {
			tindex.refreshAssetTickets(IndexManager.getInstance(), assetid, d);
		}
		if (StringUtils.equalsIgnoreCase(callpeers, "yes")) {
			PeersManager peersManager = PeersManager.getInstance();
			for (final String peer : peersManager.getActivePeers()) {
				try {
					if (PeersManager.getInstance().isLocalhost(peer)) {
						continue;
					}

					new Thread(new Runnable() {
						@Override
						public void run() {
							String urlstr = "http://" + peer + ":8080/reparo/assets/syncticket";
							String params = "assetid=" + assetid + "&days=" + days;
							StringEntity httpEntity = new StringEntity(params, "UTF-8");
							httpEntity.setContentType("application/x-www-form-urlencoded");
							try {
								String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
								NetworkUtil.perform(urlstr, httpEntity, OpType.POST, null, null, null, null,
										tfToken, null,
										NetworkUtil.TOOLS_TIMEOUT, false);
							} catch (Exception ignore) {}
						}
					}).start();
				} catch (Exception ignore) {}
			}
		}
	}

	/**
	 * sync ticket for asset
	 *
	 * @param assetid Form parameter: assetid
	 * @param days Form parameter: days
	 * @param callpeers Form parameter: callpeers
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
	@POST
	@Path("syncticket")
	@Produces("application/json")
	public Response syncTicket(
			@FormParam("assetid") final String assetid,
			@FormParam("days") final String days,
			@FormParam("callpeers") final String callpeers,
			@FormParam("output") String output,
			@FormParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);

		r.setLabel(assetid);

		try {
			validateAndSyncTickets(assetid, days, callpeers);
			r.getStatus().setMessage("sync ticket succeeded");
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset syncticket failure: " + uriInfo.getPath());
			r.getStatus().setMessage("Asset syncticket failure: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
    }



	public static void validateAndCloseActiveFaults(String assetid, String user) {
		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			
			
			try{
				SELCollector selCollector = new SELCollector();
        		selCollector.collector(assetid, null, null);
				MongoStorageManager mongoStorageManager = new MongoStorageManager();
				Entity assetSelEntity = mongoStorageManager.getFromCache(assetid, null);
				List<Entity> selEntities = new ArrayList<>(0);
				if(null != assetSelEntity){
					selEntities = Arrays.asList(assetSelEntity);
				}
				if(selEntities!=null && selEntities.size()>0){
					SelMetric e = (SelMetric)selEntities.get(0);
					String items = e.getSelItems();
					if(StringUtils.isNotBlank(items)){
						JsonParser jParser = new JsonParser();
						JsonArray selList = jParser.parse(items).getAsJsonArray();
						if(selList!=null && selList.size()>0){
							Date lastRepairTime = AssetLifeManager.getInstance().getLatestRepairedDate(assetid);
							Calendar cal = Calendar.getInstance();
							cal.add(Calendar.MONTH, -3);								
							if(lastRepairTime==null || lastRepairTime.before(cal.getTime())){
								lastRepairTime = cal.getTime();
							}
							AssetHWFaultsDAO.instance().updateAssetSelFaults(assetid, selList, lastRepairTime, false, null, true);  
						}					 
					}
				}
			} catch (Exception ignore) {}
		} catch (Exception e) {
			throw e;
		}
		AssetHWFaultsDAO.instance().closeFault(assetid, null, user, false);
	}

	/**
	 * Close active faults for asset
	 *
	 * @param assetid Form parameter: assetid
	 * @param clearSel Form parameter: clearsel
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
	@POST
	@Path("closeactivefaults")
	@Produces("application/json")
	public Response closeActiveFaults(
			@FormParam("assetid") final String assetid,
			@FormParam("clearsel") final String clearSel,
			@FormParam("output") String output,
			@FormParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);

		r.setLabel(assetid);

		try {
			validateAndCloseActiveFaults(assetid, r.getUser());
	        r.getStatus().setMessage("close active AHFDB faults succeeded");
			r.getStatus().setStatusCode(PaasStatus.OK);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "close active AHFDB faults failure: " + uriInfo.getPath());
			r.getStatus().setMessage("close active AHFDB faults failed: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
    }
    
    
    /**
	 * Set lom ip of a given asset.
	 *
	 * @param assetid The assetid identifies the asset metadata to update
	 * @param lomip Form parameter: lomip
	 * @param lomfqdn Form parameter: lomfqdn
	 * @param lommac Form parameter: lommac
	 * @param checkserial Form parameter: checkserial
	 * @param message message for the reason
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
    @Path("setlomip")
    @Produces("application/json")
    public Response setLomIp(        
    	@FormParam("assetid") final String assetid,
        @FormParam("lomip") String lomip,  
        @FormParam("lomfqdn") String lomfqdn,  
        @FormParam("lommac") String lommac,  
        @FormParam("checkserial") String checkserial,
        @FormParam("message") String message,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	
    	final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
    	LOG.INFO(this, "setlomip: " + lomip + ", user: " + r.getUser() + ", message: " + message);
    	
		r.setLabel(assetid);

		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.notEmpty(lomip, "lomip may not be empty");		
			Validate.notEmpty(lomfqdn, "lomfqdn may not be empty");			
			Validate.notEmpty(message, "message may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			
			
			String ip = StateServer.getInstance().getDnsIPFromFQDN(lomfqdn);
			Validate.isTrue(lomip.equals(ip), "there is no forward DNS entry (A record) from lom_fqdn -> lom_ip");
			List <Entity> list = StateServer.getInstance().dnsRecordOnNetworkAddressCMS(ip);
			Validate.isTrue((list!=null&&list.size()>0&&list.get(0).getName().contains(lomfqdn)), "there is no forward DNS entry (A record) from lom_fqdn -> lom_ip");
			
			
			boolean checkSerial = true;
			checkSerial = ServletUtils.parseBoolean(checkserial);
			
			LOG.INFO(this, "set lomip>>> begins for " + lomip);
			EntityResult assets = StateServer.getInstance().assetOnLom(lomip, StateServer.SOURCE.DEFAULT);
			if(assets.getTotalNum() > 0) {
				for(Entity asset : assets.getResult()) {
					String assetName = asset.getName();					
					if (StringUtils.isNotBlank(assetName) && !(assetid.equalsIgnoreCase(assetName))) {
						LOG.INFO(this, "set lomip>>> conflict with " + lomip + " on asset "+assetName);						
						r.getStatus().setMessage("Asset set lomip failure: "+lomip+" is alread used by "+assetName+". Please double check the ip or run fixlom on "+assetName+" first if need.");
						r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
						return r.finish(output, callback, null);
					}
				}
			}
			
			
			String rack = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
			EntityResult sresult = StateServer.getInstance().asset(rack, assetid, SOURCE.CMS);
			Entity asset = null;
			if(null != sresult && sresult.getTotalNum() == 1){
				asset = sresult.getSingle();                
			}else {
				LOG.INFO(this, "set lomip>>> asset not found in cms "+assetid);						
				r.getStatus().setMessage("Asset "+assetid+" not found in cms");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}
			
			if(!CMSUpdate.addAssetServer(assetid, r.getUser())) {
				LOG.INFO(this, "set lomip>>> asset server not found in cms and creation failed "+assetid);						
				r.getStatus().setMessage("AssetServer "+assetid+" not found in cms and creation failed");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(output, callback, null);
			}
			
			if(StringUtils.isBlank(lommac)) {
				lommac = asset.get(StateConstants.MAC);
			}
			

			if(checkSerial) {
				BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
	                  lommac, asset.get(StateConstants.ETHMAC), null, null, null);
				bmc.setLomIp(lomip);
				String response = bmc.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 2);
				if(StringUtils.isNotBlank(response) && StringUtils.containsIgnoreCase(response, "Product Serial") && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
					String serial = response.substring(response.indexOf(":")+1, response.length()).trim();
					String targetSerial = asset.get(StateConstants.SERIAL);
					if(StringUtils.isNotBlank(serial) && StringUtils.isNotBlank(targetSerial) && !serial.equalsIgnoreCase(targetSerial)){
						LOG.INFO(this, "set lomip>>> serial not match with target of this asset, which should be " + targetSerial);						
						r.getStatus().setMessage("serial not match with target of this asset, which should be " + targetSerial);
						r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
						return r.finish(output, callback, null);
					}
				}
			}
			
//			if(StringUtils.isNotBlank(bmc.getLOMIP()) && !StringUtils.equalsIgnoreCase(bmc.getLOMIP(), lomip)){
//				LOG.INFO(this, "set lomip>>> lomip not match with dhcp query on lom mac of this asset "+asset.get(StateConstants.MAC)+", which should be " + bmc.getLOMIP());						
//				r.getStatus().setMessage("lomip not match with dhcp query on lom mac of this asset "+asset.get(StateConstants.MAC)+", which should be " + bmc.getLOMIP());
//				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
//				return r.finish(output, callback, null);
//			}
			
			String fqdn = lomfqdn;
			
			
			
			List<Entity> entitiesList = StateServer.getInstance().searchLomip(lomip, StateServer.SOURCE.DEFAULT);
			
			if (entitiesList!=null && entitiesList.size() > 1){
				LOG.INFO(this, "set lomip>>> More than 1 nodes found with ip: "+lomip+".");						
				r.getStatus().setMessage("More than 1 lom nodes found in cms with ip: "+lomip+".");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}else if(entitiesList==null || entitiesList.size()==0) {
				StateUpdate.createNode(lomip, fqdn, assetid, r.getUser());								
			}
			
			
			entitiesList = StateServer.getInstance().searchLomip(lomip, StateServer.SOURCE.DEFAULT);
			
			if (entitiesList != null && entitiesList.size() ==1) {
				LOG.INFO(this, "set lomip>>>node lom found in CMS for ip: "+lomip);
				EntityResult oldLomResult = StateServer.getInstance().nodelomMac(assetid);
				String oldLomMac = null;
				if (oldLomResult != null && oldLomResult.getTotalNum() > 0) {
					oldLomMac = oldLomResult.getFirst().get("macAddress");
				}
				String oldLomIp = StateUpdate.createNodeLomtoAssetRelationship(lomip, assetid, null, r.getUser());				
				if(oldLomIp != null) {					
					try {
						assets = StateServer.getInstance().assetOnLom(oldLomIp, StateServer.SOURCE.DEFAULT);
						boolean removeDns = true;
						if(null != assets && assets.getTotalNum() != 0){
							for(Entity ast : assets.getResult()){
								String assetName = ast.getName();
								if(!assetName.equalsIgnoreCase(assetid)){
									removeDns = false;
									LOG.INFO(this, "set lomip>>>skip cleanup dns/dhcp for old lomIp " + oldLomIp +" as still using by "+assetName);
									break;
								}
							}
						}
						
						
						String fqdnToRemove = "";
						if(removeDns){
							LOG.INFO(this, "set lomip>>>Attempting to cleanup dns/dhcp for old lomIp " + oldLomIp +" with old mac "+oldLomMac);
							List<Entity> lomFqdns = StateServer.getInstance().fqdnOnLom(oldLomIp,StateServer.SOURCE.DEFAULT);
							//Lom not used by any asset
							if(lomFqdns!= null && lomFqdns.size() == 1){
								fqdnToRemove = lomFqdns.get(0).getName();
								LOG.INFO(this, "set lomip>>>Attempting to delete old lom fqdn from odb and dns "+fqdnToRemove);
								if(null != DnsClient.getInstance().getForwardDnsRecord(fqdnToRemove)){
									if(DnsClient.getInstance().removeDns(fqdnToRemove, oldLomIp)){
										LOG.INFO(this, "set lomip>>>Removed DNS entry for old LOM fqdn (" +fqdnToRemove+")");
									}else{
										LOG.INFO(this, "set lomip>>>Failure removing old LOM DNS entry: " + fqdnToRemove);
									}
								}
							}
						}
						
						BMC bmc = new BMC(null, assetid, null, oldLomMac, null,oldLomIp, oldLomIp, fqdnToRemove);
						bmc.setLomIp(oldLomIp);
						bmc.setLomfqdn(fqdnToRemove);
						if(StringUtils.isNotBlank(fqdnToRemove)){							
							if(StringUtils.isNotBlank(bmc.getSpcEndPoint())){
								if(!DHCPSPCIntegrationService.getInstance().deleteReservation(null, bmc, bmc.getMAC())){
									LOG.INFO(this, "set lomip>>>Failure removed old LOM DHCP entry: " + bmc.getLOMFQDN());									
								}else {
									LOG.INFO(this, "set lomip>>>Removed DHCP entry for old LOM");
								}
							}else {
								LOG.INFO(this, "set lomip>>>Skip to remove DHCP entry for old LOM as spc ep is null.");
							}
						}
						// try to reset old lom if not used any more
						if(removeDns){
							boolean isReset = Boolean.valueOf(BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCRESET));
							 if (!isReset) {
								LOG.INFO(this, "set lomip>>>Failure doing bmc reset.");
							} else {
								LOG.INFO(this, "set lomip>>>BMC reset performed.");
							}
						}
						
					}catch(Exception ignore) {}
					////////////////////
					
					
				}else{
					LOG.INFO(this, "set lomip>>>LOM IP not changed, just update FQDN");					
				}
				
				//////////////////
				
//				try {
//					DnsClient.UpdateARecStatus status = DnsClient.getInstance().updateForwardDnsRecord(fqdn, lomip);
//	
//		            if (status == DnsClient.UpdateARecStatus.SUCCESS) {	            	
//		            	LOG.INFO(this, "set lomip>>>Successfully updated DNS for: "+lomip+" with FQDN: "+fqdn);
//		            } else if (status == DnsClient.UpdateARecStatus.CNAME_EXISTS) {
//		            	LOG.INFO(this, "set lomip>>>CName record exists for: " + fqdn);	            	
//		            	CreateLomNodeTask.LomNodeCreation.findDeleteCNameRecord(fqdn);	            		
//		            	DnsClient.UpdateARecStatus retryStatus = DnsClient.getInstance().updateForwardDnsRecord(fqdn, lomip);
//		            	if (retryStatus != DnsClient.UpdateARecStatus.SUCCESS) {	
//		            		LOG.INFO(this, "set lomip>>>Failed updated DNS for: "+lomip+" with FQDN: "+fqdn);
//		            	}else {
//		            		LOG.INFO(this, "set lomip>>>Failed updated DNS for: "+lomip+" with FQDN: "+fqdn);
//		            	}
//		            } else {	            	
//		            	LOG.INFO(this, "set lomip>>>Failed updated DNS for: "+lomip+" with FQDN: "+fqdn);
//		            }
//				}catch(Exception ignore) {
//					LOG.INFO(this, "set lomip>>>Failed updated DNS for: "+lomip+" with FQDN: "+fqdn);
//				}
//				
				StateUpdate.updateNode(lomip, fqdn, assetid, r.getUser());
				CreateLomNodeTask.LomNodeCreation.updateBMCAttribute(r.getUser(), rack, assetid, lomip);
				
				
				/////////////////
				
//				BMC updatedLom = new BMC(rack, assetid, asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), lomip, lomip, fqdn);
//				Map<String, String> attributes = new HashMap<String, String>();
//				attributes.put("ip", lomip);
//				attributes.put("mac", lommac);
//				attributes.put("hostname", fqdn);
//				attributes.put("group", "ilom");
//				updatedLom.setLomfqdn(fqdn);
//				try {					
//					boolean isCreated = DHCPSPCIntegrationService.getInstance().createReservation(null, updatedLom, attributes);
//					if (!isCreated) {
//						LOG.INFO(this, "set lomip>>>Failed to create HR for: "+lomip+" with FQDN: "+fqdn);
//					}else {
//						LOG.INFO(this, "set lomip>>>Succeed to create HR for: "+lomip+" with FQDN: "+fqdn);
//					}
//					
//				} catch (Exception e) {
//					LOG.INFO(this, "set lomip>>>Failed to create HR for: "+lomip+" with FQDN: "+fqdn);
//				}
								
				LOG.INFO(this, "set lomip>>> lom entity "+lomip+" creation and link succeeded on asset "+assetid);						
				r.getStatus().setMessage("lom entity "+lomip+" creation and link succeeded on asset "+assetid);
				r.getStatus().setStatusCode(PaasStatus.OK);
				return r.finish(output, callback, null);			
				
			} else{
				LOG.INFO(this, "set lomip>>> lom entity "+lomip+" creation and link failed on asset "+assetid);						
				r.getStatus().setMessage("lom entity "+lomip+" creation and link failed on asset "+assetid);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(output, callback, null);
			}
										
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset set lomip failure: " + uriInfo.getPath());
			r.getStatus().setMessage("Asset set lomip failure: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}
		
    }

	/**
	 * Activate IPMI Serial-over-LAN (SOL)
	 *
	 * @param assetid The assetid identifies the asset metadata to update
	 * @param lomip Form parameter: lomip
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
	@Path("sol/activate")
	@Produces("application/json")
	public Response activateSol(
		@FormParam("assetid") final String assetid,
		@FormParam("lomip") String lomip,
		@FormParam("output") String output,
		@FormParam("callback") String callback,
		@Context HttpHeaders headers,
		@Context HttpServletRequest request,
		@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
		LOG.INFO(this, "activate SOL>>> assetid: " + assetid + ", lomip: " + lomip + ", user: " + r.getUser());

		r.setLabel(assetid);

		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.notEmpty(lomip, "lomip may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			String rackid = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
			Entity asset = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT).getSingle();
			if(asset == null){
				LOG.INFO(this, "activate SOL>>> asset not found in CMS: " + assetid);
				r.getStatus().setMessage("Asset " + assetid + " not found in CMS");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}

			String assetLomIP = asset.get(StateConstants.LOMIP);
			if(StringUtils.isBlank(assetLomIP)) {
				LOG.INFO(this, "activate SOL>>> asset " + assetid + " does not have LOM IP");
				r.getStatus().setMessage("Asset " + assetid + " does not have LOM IP");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}

			if(!lomip.equals(assetLomIP)) {
				LOG.INFO(this, "activate SOL>>> asset " + assetid + " has different LOM IP");
				r.getStatus().setMessage("Asset " + assetid + " has different LOM IP");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}

			LOG.INFO(this, "activate SOL>>> begins for LOM IP: " + lomip);
			BMC bmc = new BMC(assetid, rackid, asset.get(StateConstants.MAC), lomip);
			String activateResult = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCSOLACTIVATE);
			if (activateResult == null || StringUtils.containsIgnoreCase(activateResult, "fail")) {
				LOG.INFO(this, "activate SOL>>> activate SOL response for asset " + assetid + ": " + activateResult);
				r.getStatus().setMessage(activateResult != null ? activateResult : "Failed to activate SOL for LOM IP " + lomip);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(output, callback, null);
			}
			if (!StringUtils.containsIgnoreCase(activateResult, "success")) {
				LOG.INFO(this, "activate SOL>>> activate SOL response for asset " + assetid + ": " + activateResult);
				r.getStatus().setMessage(activateResult);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(output, callback, null);
			}

			LOG.INFO(this, "activate SOL>>> Successfully activated SOL for asset " + assetid);
			r.getStatus().setMessage(activateResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, callback, null);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset activate SOL failure: " + uriInfo.getPath());
			r.getStatus().setMessage("Asset activate SOL failure: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}
	}

	/**
	 * Deactivate IPMI Serial-over-LAN (SOL)
	 *
	 * @param assetid The assetid identifies the asset metadata to update
	 * @param lomip Form parameter: lomip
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
	@Path("sol/deactivate")
	@Produces("application/json")
	public Response deactivateSol(
		@FormParam("assetid") final String assetid,
		@FormParam("lomip") String lomip,
		@FormParam("output") String output,
		@FormParam("callback") String callback,
		@Context HttpHeaders headers,
		@Context HttpServletRequest request,
		@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
		LOG.INFO(this, "deactivate SOL>>> assetid: " + assetid + ", lomip: " + lomip + ", user: " + r.getUser());

		r.setLabel(assetid);

		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.notEmpty(lomip, "lomip may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			String rackid = StateServer.getInstance().getRack(assetid, StateServer.SOURCE.DEFAULT);
			Entity asset = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT).getSingle();
			if(asset == null){
				LOG.INFO(this, "deactivate SOL>>> asset not found in CMS: " + assetid);
				r.getStatus().setMessage("Asset " + assetid + " not found in CMS");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}

			String assetLomIP = asset.get(StateConstants.LOMIP);
			if(StringUtils.isBlank(assetLomIP)) {
				LOG.INFO(this, "deactivate SOL>>> asset " + assetid + " does not have LOM IP");
				r.getStatus().setMessage("Asset " + assetid + " does not have LOM IP");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}

			if(!lomip.equals(assetLomIP)) {
				LOG.INFO(this, "deactivate SOL>>> asset " + assetid + " has different LOM IP");
				r.getStatus().setMessage("Asset " + assetid + " has different LOM IP");
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				return r.finish(output, callback, null);
			}

			LOG.INFO(this, "deactivate SOL>>> begins for LOM IP: " + lomip);
			BMC bmc = new BMC(assetid, rackid, asset.get(StateConstants.MAC), lomip);
			String deactivateResult = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCSOLDEACTIVATE);
			if (deactivateResult == null || StringUtils.containsIgnoreCase(deactivateResult, "fail")) {
				LOG.INFO(this, "deactivate SOL>>> deactivate SOL response for asset " + assetid + ": " + deactivateResult);
				r.getStatus().setMessage(deactivateResult != null ? deactivateResult : "Failed to deactivate SOL for LOM IP " + lomip);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(output, callback, null);
			}
			if (!StringUtils.containsIgnoreCase(deactivateResult, "success")) {
				LOG.INFO(this, "deactivate SOL>>> deactivate SOL response for asset " + assetid + ": " + deactivateResult);
				r.getStatus().setMessage(deactivateResult);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(output, callback, null);
			}

			LOG.INFO(this, "deactivate SOL>>> Successfully deactivated SOL for asset " + assetid);
			r.getStatus().setMessage(deactivateResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, callback, null);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset deactivate SOL failure: " + uriInfo.getPath());
			r.getStatus().setMessage("Asset deactivate SOL failure: " + e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, null, e);
		}
	}

	@GET
	@Path("{assetid}/tickets")
	@Produces("application/json")
	public Response assetTickets(@PathParam("assetid") final String assetid,
			@QueryParam("output") String output, @QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
		final EntityResponse response = new EntityResponse("asset", assetid, uriInfo, headers, request);
		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			response.setResult(IndexManager.getInstance().tickets(response.getSource(), assetid, false));
			response.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception exception) {
			LOG.ERROR(this, exception, "Query failure: " + uriInfo.getPath());
			return response.finish(output, callback, null, exception);
		}
		return response.finish(output, callback, null);
	}
    @GET
    @Path("compare/cms")
    @Produces("application/json")
    public Response compareCmsEntities(@QueryParam("assetId1") String assetId1,
                                       @QueryParam("assetId2") String assetId2, @Context HttpHeaders headers,
                                       @Context HttpServletRequest request, @Context UriInfo uriInfo) {
        PaasResponse response = new PaasResponse("compareCmsEntities", assetId1, uriInfo, headers, request);
        if (!response.hasPermission(request, true)) {
            return response.finish("json", null, null);
        }
        try {
            com.ebay.cloud.reparo.cms.CMSClient client = StateServer.getInstance().getCMSManager().getClient();
            ObjectNode result = new com.ebay.cloud.reparo.cms.CMSAssetComparison(client).compare(assetId1, assetId2);
            return Response.ok(result.toString(), MediaType.APPLICATION_JSON).build();
        } catch (Exception exception) {
            LOG.ERROR(this, exception, "CMS asset comparison failed");
            ObjectNode error = JsonNodeFactory.instance.objectNode();
            error.put("error", "CMS asset comparison failed");
            error.put("message", exception.getMessage());
            return Response.status(exception instanceof IllegalArgumentException ? 400 : 502)
                    .entity(error.toString()).type(MediaType.APPLICATION_JSON).build();
        }
    }

	/**
	 * Retrieve the details of a given asset.
	 *
	 * @param rackid The rackid to which the asset resides
	 * @param assetid The assetid identifies the asset metadata to retrieve
	 * @param redirectMessage Optional query parameter: redirectMessage
	 * @param page Optional page to display output: /dashboard/asset.jsp (default)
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
	@Path("{rackid}/{assetid}")
	@Produces("application/json")
	public Response assetDetail(@PathParam("rackid") final String rackid, @PathParam("assetid") final String assetid,
			@QueryParam("redirectMessage") String redirectMessage, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);

		String opage = "/dashboard/asset.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (StateServer.getInstance().isHealthy(r)) {
				long startAPI = System.currentTimeMillis(); // Start

				Map<String, Entity> hardwares = StateServer.getInstance().hardwares(rackid, assetid);
				final Entity rack = hardwares.get("rack");
				final Entity asset = hardwares.get("asset");
				EntityResult result = new EntityResult();
				result.setResult(asset);
				r.setResult(result);
				asset.addChild("reservedResources", hardwares.get("reservedResources"));

				// Time consumed
				asset.set("Time of loading hardwares", Long.valueOf(System.currentTimeMillis() - startAPI).toString());

				if (asset != null) {
					if(rack!=null) {
						String label = rack.get("label");
						asset.set("az", label);
					}
					ExecutorService executor = PaasContext.newFixedThreadPool(20, 10000);
					List<Future<Void>> futuresList = new ArrayList<Future<Void>>();

					JobUtil.checkAdvisoryLocks(asset);
					asset.addChild("rack", rack);
					// Tickets
					EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(), assetid, false);
					if (tresult != null && tresult.getTotalNum() > 0) {
						Boolean showBreakfix = false;
						for (Entity ticket : tresult.getResult()) {
							boolean resolved = StringUtils.equalsIgnoreCase(ticket.get("resolved"), "true");
							boolean isBreakfix = StringUtils.containsIgnoreCase(ticket.get("type"), BuildTickets.TYPE_BREAKFIX);
							if (!resolved && isBreakfix) {
								showBreakfix = true;
							}
						}
						asset.set("showBreakfix", showBreakfix.toString());
						asset.addChildren("tickets", tresult.getResult());
					}
					
					try {
						String rAID = StateServer.getInstance().getRackAssetIdByRackId(rackid);
						EntityResult tr = IndexManager.getInstance().tickets(r.getSource(), rAID, false);
						if (tr != null && tr.getTotalNum() > 0) {
							asset.addChildren("racktickets", tr.getResult());
						}
					}catch(Exception ignore) {}
					
					try {
						String cAID = StateServer.getInstance().getChassisAssetIdByAsset(assetid);
						EntityResult tr = IndexManager.getInstance().tickets(r.getSource(), cAID, false);
						if (tr != null && tr.getTotalNum() > 0) {
							asset.addChildren("chassistickets", tr.getResult());
						}
					}catch(Exception ignore) {}

					// Messages
					EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), assetid);
					if (mresult != null && mresult.getTotalNum() > 0) {
						asset.addChildren("messages", mresult.getResult());
					}
					Assets.assetExtensions(r.getSource(), asset);

					/*if (StringUtils.equalsIgnoreCase(StateConstants.OPENSTRATUS_RESERVED_RESOURCE,
							asset.get(StateConstants.RESERVED_RESOURCE))) {
						Boolean isAssetCloudNative = CloudNativeRackManager.instance().isAssetCloudNativeInPhantom(asset.get(StateConstants.FQDN));
						asset.set(StateConstants.CLOUD_NATIVE, Boolean.toString(isAssetCloudNative));
					} else {
						asset.set(StateConstants.CLOUD_NATIVE, Boolean.toString(false));
					}*/

					// Lom IP without ping
					Future<Void> loadLom = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							try {
								long startLomIP = System.currentTimeMillis(); // Start

								try {
									boolean lomSet = false;
									EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
											StateServer.SOURCE.DEFAULT);
									if (result != null && result.getResult() != null) {
										Entity lom = result.getSingle();
										if (lom != null && StringUtils.isNotBlank(lom.getName())) {
											lomSet = true;
											asset.set(StateConstants.LOMIP, lom.getName());
											asset.set(StateConstants.LOMIPCMSMATCH, "true");
										}
									}
									if(!lomSet) {
										BMC lomdetails = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
												asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
										if(StringUtils.isNotBlank(lomdetails.getLOMIP())) {
											asset.set(StateConstants.LOMIP, lomdetails.getLOMIP());
											asset.set(StateConstants.LOMIPCMSMATCH, "false");
										}
									}
									
//						        	String serial_num = asset.get(StateConstants.SERIAL);
//						        	String response = lomdetails.exeCommonIPMICommandWithlatestPassword("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
//						        	boolean serialMatch = false;					        	
//						        	if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
//										String serial = response.substring(response.indexOf(":")+1, response.length()).trim();
//										if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
//							            	serialMatch = true;
//										}
//									}
//						        	if(serialMatch) {
//						        		asset.set(StateConstants.LOMIP, lomdetails.getLOMIP());
//						        		EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
//												StateServer.SOURCE.DEFAULT);
//										if (result != null && result.getResult() != null) {
//											Entity lom = result.getSingle();
//											if (lom != null) {
//												String cmsLomIp = lom.getName();
//												if(!StringUtils.equalsIgnoreCase(lomdetails.getLOMIP(), cmsLomIp)) {
//													asset.set(StateConstants.LOMIPCMSMATCH, "false");
//												}else {
//													asset.set(StateConstants.LOMIPCMSMATCH, "true");
//												}
//											}
//										}
//						        	}else {
//						        		EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
//												StateServer.SOURCE.DEFAULT);
//										if (result != null && result.getResult() != null) {
//											Entity lom = result.getSingle();
//											if (lom != null) {
//												asset.set(StateConstants.LOMIP, lom.getName());
//												asset.set(StateConstants.LOMIPCMSMATCH, "true");
//												// asset.set(StateConstants.PINGSTATUS,
//												// String.valueOf(NetworkUtil.ping(lom.getName())));
//											}
//										}
//						        	}
								}catch(Exception ignore) {}
								
																// Time consumed
								asset.set("Time of loading lom ip",
										Long.valueOf(System.currentTimeMillis() - startLomIP).toString());
							} catch (Exception e) {
								LOG.WARN(Assets.class, "Failure retrieving lom information: " + asset.getName());
							}
							return null;
						}
					});
					futuresList.add(loadLom);

					// SPC
					Future<Void> spcFuture = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startSPC = System.currentTimeMillis(); // Start

							Assets.spcExtensions(asset, false);

							// Time consumed
							asset.set("Time of loading spc extensions",
									Long.valueOf(System.currentTimeMillis() - startSPC).toString());
							return null;
						}
					});
					futuresList.add(spcFuture);

					// Node Server
					final Entity nodeServer = hardwares.get("nodeserver");
					Boolean hasVMs = null;
					if (nodeServer != null) {
						JobUtil.checkAdvisoryLocks(nodeServer);
						Assets.osExtensions(r.getSource(), nodeServer);
						asset.addChild("phy_server", nodeServer);

						// VMs
						long startVMs = System.currentTimeMillis(); // Start
						hasVMs = StateServerUtil.hasVMs(nodeServer, true) || StateServerUtil.hasVMs(asset, true);
						if (hasVMs != null) {
							nodeServer.set("hasVMs", hasVMs.toString());
						}
						// Time consumed
						asset.set("Time of checking VMs",
								Long.valueOf(System.currentTimeMillis() - startVMs).toString());

						if (!hasVMs) {
							if (asset.contains(StateConstants.SERVERTYPE) && StateConstants.SERVERTYPE_BAREMETAL
									.equals(asset.get(StateConstants.SERVERTYPE))) {
								nodeServer.set("sherlockHealthCheck", Boolean.toString(true));
							}

							// vcluster extensions
							Future<Void> vclusterFuture = executor.submit(new Callable<Void>() {
								public Void call() throws Exception {
									long startVCluster = System.currentTimeMillis(); // Start

									StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.DEFAULT);

									// Time consumed
									asset.set("Time of loading vcluster",
											Long.valueOf(System.currentTimeMillis() - startVCluster).toString());
									return null;
								}
							});
							futuresList.add(vclusterFuture);

							// fqdn extensions
							Future<Void> fqdnExtFuture = executor.submit(new Callable<Void>() {
								public Void call() throws Exception {
									long startFQDN = System.currentTimeMillis(); // Start

									Assets.fqdnExtensions(r.getSource(), nodeServer);

									// Time consumed
									asset.set("Time of loading fqdn extensions",
											Long.valueOf(System.currentTimeMillis() - startFQDN).toString());
									return null;
								}
							});
							futuresList.add(fqdnExtFuture);
						}

						// Ping
						try {
							nodeServer.set("pingtarget", DiscoveryUtil.getIP(nodeServer));
						} catch (Exception e) {
						}
					}

					// Diagnostic Extensions
					final Boolean serverHasVM = hasVMs;
					Future<Void> diagnosticExtensionsFuture = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startVMCount = System.currentTimeMillis(); // Start

							Integer vmcount = 0;
							if (serverHasVM) {
								List<Entity> virtualMachines = StateServer.getInstance()
										.virtualMachinesOnServer(nodeServer.getName(), true, StateServer.SOURCE.DEFAULT)
										.getResult();
								if (virtualMachines != null && virtualMachines.size() > 0) {
									vmcount = virtualMachines.size();
									nodeServer.set("hasVMsCount", vmcount.toString());
								}
							}

							// Time consumed
							asset.set("Time of loading vms count",
									Long.valueOf(System.currentTimeMillis() - startVMCount).toString());

							//long startDiag = System.currentTimeMillis(); // Start

							//Assets.diagnosticExtensions(rack, asset, nodeServer, vmcount, serverHasVM);

							// Time consumed
							//asset.set("Time of loading diagnostic extensions",
							//		Long.valueOf(System.currentTimeMillis() - startDiag).toString());
							return null;
						}
					});
					futuresList.add(diagnosticExtensionsFuture);

					// AZ
					Future<Void> azFuture = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startAZ = System.currentTimeMillis(); // Start

							asset.set(StateConstants.ZONE,
									StateServer.getInstance().getavailabilityZone(asset.getName()));

							// Time consumed
							asset.set("Time of loading az",
									Long.valueOf(System.currentTimeMillis() - startAZ).toString());
							return null;
						}
					});
					futuresList.add(azFuture);

					
					// AZ
					Future<Void> capacityStates = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startCapacityStates = System.currentTimeMillis(); // Start
							List<Entity> entities = SnowClient.getService().queryWCStateById(asset.getName());
							if(entities!=null && entities.size()>0) {
								String state = entities.get(0).get("x_ebay_dc_asset_u_capacity_state");
								String substate = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");
								if(StringUtils.equalsIgnoreCase(state, "null")) {
									state = "";
								}
								if(StringUtils.equalsIgnoreCase(substate, "null")) {
									substate = "";
								}
								asset.set(StateConstants.CAPACITY_STATES, state);
								asset.set(StateConstants.CAPACITY_SUBSTATES, substate);
								LOG.INFO(this, "set asset cap states for asset: " + assetid + ">>>"+state+","+substate);
							}
							// Time consumed
							asset.set("Time of loading capacityStates",
									Long.valueOf(System.currentTimeMillis() - startCapacityStates).toString());
							return null;
						}
					});
					futuresList.add(capacityStates);

					try {
						executor.shutdown();
						// Wait until all threads are finish
						executor.awaitTermination(300, TimeUnit.SECONDS);
					} catch (Exception ex) {
						executor.shutdownNow();
					}
				}

				long end = System.currentTimeMillis();
				asset.set("_assetLoadTimeTaken", ((end - startAPI) / 1000) + " seconds");
				
//				try {
//                	String az = StateServer.getInstance().getRackAZById(rackid);
//                	if (StringUtils.isNotBlank(az)) {
//                		asset.set("az", az);
//					}
//              }catch(Exception ignore) {}

				r.getStatus().setStatusCode(PaasStatus.OK);
				if(StringUtils.isNotBlank(redirectMessage)) {
                	r.getStatus().setRedirectMessage(redirectMessage);
                }
				LOG.INFO(this, "return asset cap states for asset: " + assetid + ">>>"+asset.get(StateConstants.CAPACITY_STATES)+","+asset.get(StateConstants.CAPACITY_SUBSTATES));
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}

	/**
	 * Retrieve the nodepool info of a given asset from tess.
	 *
	 * @param output
	 *            Optional output type: json
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param assetid Path parameter: assetid, the assetid identifies the asset metadata to retrieve
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("nodepool/{assetid}")
	@Produces("application/json")
	public Response nodePool(
			@PathParam("assetid") final String assetid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("assets", assetid, uriInfo, headers, request);
		try {
			Validate.notEmpty(assetid, "The assetid may not be empty.");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
			PerformResponse resp = req.perform();

			String nodePool = "N/A";
			if (resp.getStatus()) {
				JSONObject res = resp.getResult();
				JSONObject metadata = res.getJSONObject("response").getJSONObject("labels");
				nodePool = metadata.containsKey("nodepool") ? metadata.getString("nodepool") : "N/A";
			}
			List<Entity> entities = new ArrayList<>();
			Entity ent = new Entity(null, null, null);
			ent.set("nodePool", nodePool);
			entities.add(ent);

			EntityResult result = new EntityResult(entities);
			result.setTotalNum(entities.size());
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}
		return r.finish(output, callback, null);
	}
	
	
	
	/**
	 * Retrieve the details of a given asset.
	 *
	 * @param assetid
	 *            The assetid identifies the asset metadata to retrieve
	 * @param page
	 *            Optional page to display output: /dashboard/asset.jsp
	 *            (default)
	 * @param output
	 *            Optional output type: json | html (default)
	 * @param callback
	 *            The JSON callback method to be returned with the response
	 *            object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * Path parameter: assetid
	 * @param redirectMessage Optional query parameter: redirectMessage
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("asset/{assetid}")
	@Produces("application/json")
	public Response assetDetails(@PathParam("assetid") final String assetid,
			@QueryParam("redirectMessage") String redirectMessage, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {

		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		
		String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
		r.setParent(rackid);

		String opage = "/dashboard/asset.jsp";
		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
			opage = page;
		}

		try {
			Validate.notEmpty(rackid, "rackid is empty for this asset");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (StateServer.getInstance().isHealthy(r)) {
				long startAPI = System.currentTimeMillis(); // Start

				Map<String, Entity> hardwares = StateServer.getInstance().hardwares(rackid, assetid);
				final Entity rack = hardwares.get("rack");
				final Entity asset = hardwares.get("asset");
				EntityResult result = new EntityResult();
				result.setResult(asset);
				r.setResult(result);
				asset.addChild("reservedResources", hardwares.get("reservedResources"));

				// Time consumed
				asset.set("Time of loading hardwares", Long.valueOf(System.currentTimeMillis() - startAPI).toString());

				if (asset != null) {
					ExecutorService executor = PaasContext.newFixedThreadPool(20, 10000);
					List<Future<Void>> futuresList = new ArrayList<Future<Void>>();

					JobUtil.checkAdvisoryLocks(asset);
					asset.addChild("rack", rack);
					// Tickets
					EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(), assetid, false);
					if (tresult != null && tresult.getTotalNum() > 0) {
						asset.addChildren("tickets", tresult.getResult());
					}
					
					try {
						String rAID = StateServer.getInstance().getRackAssetIdByRackId(rackid);
						EntityResult tr = IndexManager.getInstance().tickets(r.getSource(), rAID, false);
						if (tr != null && tr.getTotalNum() > 0) {
							asset.addChildren("racktickets", tr.getResult());
						}
					}catch(Exception ignore) {}
					
					try {
						String cAID = StateServer.getInstance().getChassisAssetIdByAsset(assetid);
						EntityResult tr = IndexManager.getInstance().tickets(r.getSource(), cAID, false);
						if (tr != null && tr.getTotalNum() > 0) {
							asset.addChildren("chassistickets", tr.getResult());
						}
					}catch(Exception ignore) {}

					// Messages
					EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), assetid);
					if (mresult != null && mresult.getTotalNum() > 0) {
						asset.addChildren("messages", mresult.getResult());
					}
					Assets.assetExtensions(r.getSource(), asset);

					// Lom IP without ping
					Future<Void> loadLom = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							try {
								long startLomIP = System.currentTimeMillis(); // Start

								try {
									boolean lomSet = false;
									EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
											StateServer.SOURCE.DEFAULT);
									if (result != null && result.getResult() != null) {
										Entity lom = result.getSingle();
										if (lom != null && StringUtils.isNotBlank(lom.getName())) {
											lomSet = true;
											asset.set(StateConstants.LOMIP, lom.getName());
											asset.set(StateConstants.LOMIPCMSMATCH, "true");
										}
									}
									if(!lomSet) {
										BMC lomdetails = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
												asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
										if(StringUtils.isNotBlank(lomdetails.getLOMIP())) {
											asset.set(StateConstants.LOMIP, lomdetails.getLOMIP());
											asset.set(StateConstants.LOMIPCMSMATCH, "false");
										}
									}
									
//						        	
								}catch(Exception ignore) {}
								
																// Time consumed
								asset.set("Time of loading lom ip",
										Long.valueOf(System.currentTimeMillis() - startLomIP).toString());
							} catch (Exception e) {
								LOG.WARN(Assets.class, "Failure retrieving lom information: " + asset.getName());
							}
							return null;
						}
					});
					futuresList.add(loadLom);

					// SPC
					Future<Void> spcFuture = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startSPC = System.currentTimeMillis(); // Start

							Assets.spcExtensions(asset, false);

							// Time consumed
							asset.set("Time of loading spc extensions",
									Long.valueOf(System.currentTimeMillis() - startSPC).toString());
							return null;
						}
					});
					futuresList.add(spcFuture);

					// Node Server
					final Entity nodeServer = hardwares.get("nodeserver");
					Boolean hasVMs = null;
					if (nodeServer != null) {
						JobUtil.checkAdvisoryLocks(nodeServer);
						Assets.osExtensions(r.getSource(), nodeServer);
						asset.addChild("phy_server", nodeServer);

						// VMs
						long startVMs = System.currentTimeMillis(); // Start
						hasVMs = StateServerUtil.hasVMs(nodeServer, true) || StateServerUtil.hasVMs(asset, true);
						if (hasVMs != null) {
							nodeServer.set("hasVMs", hasVMs.toString());
						}
						// Time consumed
						asset.set("Time of checking VMs",
								Long.valueOf(System.currentTimeMillis() - startVMs).toString());

						if (!hasVMs) {
							if (asset.contains(StateConstants.SERVERTYPE) && StateConstants.SERVERTYPE_BAREMETAL
									.equals(asset.get(StateConstants.SERVERTYPE))) {
								nodeServer.set("sherlockHealthCheck", Boolean.toString(true));
							}

							// vcluster extensions
							Future<Void> vclusterFuture = executor.submit(new Callable<Void>() {
								public Void call() throws Exception {
									long startVCluster = System.currentTimeMillis(); // Start

									StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.DEFAULT);

									// Time consumed
									asset.set("Time of loading vcluster",
											Long.valueOf(System.currentTimeMillis() - startVCluster).toString());
									return null;
								}
							});
							futuresList.add(vclusterFuture);

							// fqdn extensions
							Future<Void> fqdnExtFuture = executor.submit(new Callable<Void>() {
								public Void call() throws Exception {
									long startFQDN = System.currentTimeMillis(); // Start

									Assets.fqdnExtensions(r.getSource(), nodeServer);

									// Time consumed
									asset.set("Time of loading fqdn extensions",
											Long.valueOf(System.currentTimeMillis() - startFQDN).toString());
									return null;
								}
							});
							futuresList.add(fqdnExtFuture);
						}

						// Ping
						try {
							nodeServer.set("pingtarget", DiscoveryUtil.getIP(nodeServer));
						} catch (Exception e) {
						}
					}

					// Diagnostic Extensions
					final Boolean serverHasVM = hasVMs;
					Future<Void> diagnosticExtensionsFuture = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startVMCount = System.currentTimeMillis(); // Start

							Integer vmcount = 0;
							if (serverHasVM) {
								List<Entity> virtualMachines = StateServer.getInstance()
										.virtualMachinesOnServer(nodeServer.getName(), true, StateServer.SOURCE.DEFAULT)
										.getResult();
								if (virtualMachines != null && virtualMachines.size() > 0) {
									vmcount = virtualMachines.size();
									nodeServer.set("hasVMsCount", vmcount.toString());
								}
							}

							// Time consumed
							asset.set("Time of loading vms count",
									Long.valueOf(System.currentTimeMillis() - startVMCount).toString());

							long startDiag = System.currentTimeMillis(); // Start

							Assets.diagnosticExtensions(rack, asset, nodeServer, vmcount, serverHasVM);

							// Time consumed
							asset.set("Time of loading diagnostic extensions",
									Long.valueOf(System.currentTimeMillis() - startDiag).toString());
							return null;
						}
					});
					futuresList.add(diagnosticExtensionsFuture);

					// AZ
					Future<Void> azFuture = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startAZ = System.currentTimeMillis(); // Start

							asset.set(StateConstants.ZONE,
									StateServer.getInstance().getavailabilityZone(asset.getName()));

							// Time consumed
							asset.set("Time of loading az",
									Long.valueOf(System.currentTimeMillis() - startAZ).toString());
							return null;
						}
					});
					futuresList.add(azFuture);

					// Rack Health Status
					Future<Void> rackHealthStatus = executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							long startRackHealthStatus = System.currentTimeMillis(); // Start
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
									asset.set("ecamHealthStatus", JacksonUtil.toJSon(healthAttributes));
								} else {
									LOG.ERROR(this, "Rack " + rackid + " is not on an ECAM site");
								}
							} catch (Exception e) {
								LOG.ERROR(this, e, "Error getting ECAM health status attributes for rack: " + rackid);
							}

							// Time consumed
							asset.set("Time of loading rack health status from ECAM",
									Long.valueOf(System.currentTimeMillis() - startRackHealthStatus).toString());
							return null;
						}
					});
					futuresList.add(rackHealthStatus);

					try {
						executor.shutdown();
						// Wait until all threads are finish
						executor.awaitTermination(300, TimeUnit.SECONDS);
					} catch (Exception ex) {
						executor.shutdownNow();
					}
				}

				long end = System.currentTimeMillis();
				asset.set("_assetLoadTimeTaken", ((end - startAPI) / 1000) + " seconds");

				r.getStatus().setStatusCode(PaasStatus.OK);
				if(StringUtils.isNotBlank(redirectMessage)) {
                	r.getStatus().setRedirectMessage(redirectMessage);
                }
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
			return r.finish(output, callback, opage, e);
		}

		return r.finish(output, callback, opage);
	}
	
//	@GET
//	@Path("{rackid}/{assetid}/new")
//	@Produces("application/json")
//	public Response assetDetailNew(@PathParam("rackid") final String rackid, @PathParam("assetid") final String assetid,
//			@QueryParam("redirectMessage") String redirectMessage, @QueryParam("page") String page,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//
//		final EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
//		r.setLabel(assetid);
//		r.setParent(rackid);
//
//		String opage = "/dashboard/asset2.jsp";
//		if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
//			opage = page;
//		}
//
//		try {
//			Validate.notEmpty(rackid, "rackid may not be empty");
//			Validate.notEmpty(assetid, "assetid may not be empty");
//			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
//
//			if (StateServer.getInstance().isHealthy(r)) {
//				long startAPI = System.currentTimeMillis(); // Start
//
//				Map<String, Entity> hardwares = StateServer.getInstance().hardwares(rackid, assetid);
//				final Entity rack = hardwares.get("rack");
//				final Entity asset = hardwares.get("asset");
//				EntityResult result = new EntityResult();
//				result.setResult(asset);
//				r.setResult(result);
//				asset.addChild("reservedResources", hardwares.get("reservedResources"));
//
//				// Time consumed
//				asset.set("Time of loading hardwares", Long.valueOf(System.currentTimeMillis() - startAPI).toString());
//
//				if (asset != null) {
//					ExecutorService executor = PaasContext.newFixedThreadPool(20, 10000);
//					List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
//
//					JobUtil.checkAdvisoryLocks(asset);
//					asset.addChild("rack", rack);
//					// Tickets
//					EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(), assetid, false);
//					if (tresult != null && tresult.getTotalNum() > 0) {
//						asset.addChildren("tickets", tresult.getResult());
//					}
//
//					// Messages
//					EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), assetid);
//					if (mresult != null && mresult.getTotalNum() > 0) {
//						asset.addChildren("messages", mresult.getResult());
//					}
//					Assets.assetExtensions(r.getSource(), asset);
//
//					/*if (StringUtils.equalsIgnoreCase(StateConstants.OPENSTRATUS_RESERVED_RESOURCE,
//							asset.get(StateConstants.RESERVED_RESOURCE))) {
//						Boolean isAssetCloudNative = CloudNativeRackManager.instance().isAssetCloudNativeInPhantom(asset.get(StateConstants.FQDN));
//						asset.set(StateConstants.CLOUD_NATIVE, Boolean.toString(isAssetCloudNative));
//					} else {
//						asset.set(StateConstants.CLOUD_NATIVE, Boolean.toString(false));
//					}*/
//
//					// Lom IP without ping
//					Future<Void> loadLom = executor.submit(new Callable<Void>() {
//						public Void call() throws Exception {
//							try {
//								long startLomIP = System.currentTimeMillis(); // Start
//
//								try {
//									boolean lomSet = false;
//									EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
//											StateServer.SOURCE.DEFAULT);
//									if (result != null && result.getResult() != null) {
//										Entity lom = result.getSingle();
//										if (lom != null && StringUtils.isNotBlank(lom.getName())) {
//											lomSet = true;
//											asset.set(StateConstants.LOMIP, lom.getName());
//											asset.set(StateConstants.LOMIPCMSMATCH, "true");
//										}
//									}
//									if(!lomSet) {
//										BMC lomdetails = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC),
//												asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
//										if(StringUtils.isNotBlank(lomdetails.getLOMIP())) {
//											asset.set(StateConstants.LOMIP, lomdetails.getLOMIP());
//											asset.set(StateConstants.LOMIPCMSMATCH, "false");
//										}
//									}
//
////						        	String serial_num = asset.get(StateConstants.SERIAL);
////						        	String response = lomdetails.exeCommonIPMICommandWithlatestPassword("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
////						        	boolean serialMatch = false;
////						        	if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
////										String serial = response.substring(response.indexOf(":")+1, response.length()).trim();
////										if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
////							            	serialMatch = true;
////										}
////									}
////						        	if(serialMatch) {
////						        		asset.set(StateConstants.LOMIP, lomdetails.getLOMIP());
////						        		EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
////												StateServer.SOURCE.DEFAULT);
////										if (result != null && result.getResult() != null) {
////											Entity lom = result.getSingle();
////											if (lom != null) {
////												String cmsLomIp = lom.getName();
////												if(!StringUtils.equalsIgnoreCase(lomdetails.getLOMIP(), cmsLomIp)) {
////													asset.set(StateConstants.LOMIPCMSMATCH, "false");
////												}else {
////													asset.set(StateConstants.LOMIPCMSMATCH, "true");
////												}
////											}
////										}
////						        	}else {
////						        		EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(),
////												StateServer.SOURCE.DEFAULT);
////										if (result != null && result.getResult() != null) {
////											Entity lom = result.getSingle();
////											if (lom != null) {
////												asset.set(StateConstants.LOMIP, lom.getName());
////												asset.set(StateConstants.LOMIPCMSMATCH, "true");
////												// asset.set(StateConstants.PINGSTATUS,
////												// String.valueOf(NetworkUtil.ping(lom.getName())));
////											}
////										}
////						        	}
//								}catch(Exception ignore) {}
//
//																// Time consumed
//								asset.set("Time of loading lom ip",
//										Long.valueOf(System.currentTimeMillis() - startLomIP).toString());
//							} catch (Exception e) {
//								LOG.WARN(Assets.class, "Failure retrieving lom information: " + asset.getName());
//							}
//							return null;
//						}
//					});
//					futuresList.add(loadLom);
//
//					// SPC
//					Future<Void> spcFuture = executor.submit(new Callable<Void>() {
//						public Void call() throws Exception {
//							long startSPC = System.currentTimeMillis(); // Start
//
//							Assets.spcExtensions(asset, false);
//
//							// Time consumed
//							asset.set("Time of loading spc extensions",
//									Long.valueOf(System.currentTimeMillis() - startSPC).toString());
//							return null;
//						}
//					});
//					futuresList.add(spcFuture);
//
//					// Node Server
//					final Entity nodeServer = hardwares.get("nodeserver");
//					Boolean hasVMs = null;
//					if (nodeServer != null) {
//						JobUtil.checkAdvisoryLocks(nodeServer);
//						Assets.osExtensions(r.getSource(), nodeServer);
//						asset.addChild("phy_server", nodeServer);
//
//						// VMs
//						long startVMs = System.currentTimeMillis(); // Start
//						hasVMs = StateServerUtil.hasVMs(nodeServer, true) || StateServerUtil.hasVMs(asset, true);
//						if (hasVMs != null) {
//							nodeServer.set("hasVMs", hasVMs.toString());
//						}
//						// Time consumed
//						asset.set("Time of checking VMs",
//								Long.valueOf(System.currentTimeMillis() - startVMs).toString());
//
//						if (!hasVMs) {
//							if (asset.contains(StateConstants.SERVERTYPE) && StateConstants.SERVERTYPE_BAREMETAL
//									.equals(asset.get(StateConstants.SERVERTYPE))) {
//								nodeServer.set("sherlockHealthCheck", Boolean.toString(true));
//							}
//
//							// vcluster extensions
//							Future<Void> vclusterFuture = executor.submit(new Callable<Void>() {
//								public Void call() throws Exception {
//									long startVCluster = System.currentTimeMillis(); // Start
//
//									StateServer.getInstance().vclusterInfo(nodeServer, StateServer.SOURCE.DEFAULT);
//
//									// Time consumed
//									asset.set("Time of loading vcluster",
//											Long.valueOf(System.currentTimeMillis() - startVCluster).toString());
//									return null;
//								}
//							});
//							futuresList.add(vclusterFuture);
//
//							// fqdn extensions
//							Future<Void> fqdnExtFuture = executor.submit(new Callable<Void>() {
//								public Void call() throws Exception {
//									long startFQDN = System.currentTimeMillis(); // Start
//
//									Assets.fqdnExtensions(r.getSource(), nodeServer);
//
//									// Time consumed
//									asset.set("Time of loading fqdn extensions",
//											Long.valueOf(System.currentTimeMillis() - startFQDN).toString());
//									return null;
//								}
//							});
//							futuresList.add(fqdnExtFuture);
//						}
//
//						// Ping
//						try {
//							nodeServer.set("pingtarget", DiscoveryUtil.getIP(nodeServer));
//						} catch (Exception e) {
//						}
//					}
//
//					// Diagnostic Extensions
//					final Boolean serverHasVM = hasVMs;
//					Future<Void> diagnosticExtensionsFuture = executor.submit(new Callable<Void>() {
//						public Void call() throws Exception {
//							long startVMCount = System.currentTimeMillis(); // Start
//
//							Integer vmcount = 0;
//							if (serverHasVM) {
//								List<Entity> virtualMachines = StateServer.getInstance()
//										.virtualMachinesOnServer(nodeServer.getName(), true, StateServer.SOURCE.DEFAULT)
//										.getResult();
//								if (virtualMachines != null && virtualMachines.size() > 0) {
//									vmcount = virtualMachines.size();
//									nodeServer.set("hasVMsCount", vmcount.toString());
//								}
//							}
//
//							// Time consumed
//							asset.set("Time of loading vms count",
//									Long.valueOf(System.currentTimeMillis() - startVMCount).toString());
//
//							long startDiag = System.currentTimeMillis(); // Start
//
//							Assets.diagnosticExtensions(rack, asset, nodeServer, vmcount, serverHasVM);
//
//							// Time consumed
//							asset.set("Time of loading diagnostic extensions",
//									Long.valueOf(System.currentTimeMillis() - startDiag).toString());
//							return null;
//						}
//					});
//					futuresList.add(diagnosticExtensionsFuture);
//
//					// AZ
//					Future<Void> azFuture = executor.submit(new Callable<Void>() {
//						public Void call() throws Exception {
//							long startAZ = System.currentTimeMillis(); // Start
//
//							asset.set(StateConstants.ZONE,
//									StateServer.getInstance().getavailabilityZone(asset.getName()));
//
//							// Time consumed
//							asset.set("Time of loading az",
//									Long.valueOf(System.currentTimeMillis() - startAZ).toString());
//							return null;
//						}
//					});
//					futuresList.add(azFuture);
//
//					try {
//						executor.shutdown();
//						// Wait until all threads are finish
//						executor.awaitTermination(300, TimeUnit.SECONDS);
//					} catch (Exception ex) {
//						executor.shutdownNow();
//					}
//				}
//
//				long end = System.currentTimeMillis();
//				asset.set("_assetLoadTimeTaken", ((end - startAPI) / 1000) + " seconds");
//
//				r.getStatus().setStatusCode(PaasStatus.OK);
//				if(StringUtils.isNotBlank(redirectMessage)) {
//                	r.getStatus().setRedirectMessage(redirectMessage);
//                }
//			}
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
//			return r.finish(output, callback, opage, e);
//		}
//
//		return r.finish(output, callback, opage);
//	}

	/**
	 * GET tenants for server on asset
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
	 * @param fqdn Path parameter: fqdn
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
	@Path("{rackid}/{assetid}/tenants/{fqdn}")
	@Produces("application/json")
	public Response assetDetailTenants(@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid, @PathParam("fqdn") final String fqdn,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("tenants", fqdn, uriInfo, headers, request);
		r.setLabel(fqdn);
		r.setParent(assetid);

		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.notEmpty(fqdn, "fqdn may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (StateServer.getInstance().isHealthy(r)) {
				List<Entity> result = loadAssetDetailsTenants(rackid.trim(), assetid.trim(), fqdn.trim());
				EntityResult entityResult = new EntityResult();
				entityResult.setResult(result);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "C3 Tenants query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}

	// Tenants
	private List<Entity> loadAssetDetailsTenants(final String rackid, String assetid, String fqdn) throws Exception {
		if (DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV, assetid)) {
			EntityResult er = NovaManager.getInstance().getTenants(StateServerUtil.getRackTLA(rackid), fqdn);
			if (er != null && er.getResult() != null) {
				return er.getResult();
			}
		}
		return null;
	}

	/**
	 * GET VM for asset with IP
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
	 * @param ip Path parameter: ip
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
	@Path("{rackid}/{assetid}/vms/{ip}")
	@Produces("application/json")
	public Response assetDetailVMs(@PathParam("rackid") final String rackid, @PathParam("assetid") final String assetid,
			@PathParam("ip") final String ip, @QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("vms", ip, uriInfo, headers, request);
		r.setLabel(ip);
		r.setParent(assetid);

		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.notEmpty(ip, "ip of node server may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (StateServer.getInstance().isHealthy(r)) {
				StringBuilder customersAffected = new StringBuilder();
				StringBuilder servicesAffected = new StringBuilder();
				List<Entity> result = loadAssetDetailsVMs(r, ip.trim());

				if (result != null && !result.isEmpty()) {
					for (Entity vmServer : result) {
						StringBuilder notify = new StringBuilder();

						if (vmServer.contains(StateConstants.ACCOUNT_LABEL)) {
							ServletUtils.appendEmail(notify, vmServer.get(StateConstants.ACCOUNT_DL));
						}
						if (vmServer.contains(StateConstants.ACCOUNT_DL)) {
							ServletUtils.appendEmail(customersAffected, vmServer.get(StateConstants.ACCOUNT_DL));
						}
						if (vmServer.contains(StateConstants.CONTACT)) {
							ServletUtils.appendEmail(notify, vmServer.get(StateConstants.USERID));
							ServletUtils.appendEmail(customersAffected, vmServer.get(StateConstants.USERID));
							ServletUtils.appendEmail(notify, vmServer.get(StateConstants.TEAMDL));
							ServletUtils.appendEmail(customersAffected, vmServer.get(StateConstants.TEAMDL));
						}

						if (vmServer.contains(StateConstants.INSTANCE_ID)) {
							servicesAffected.append(vmServer.get(StateConstants.APPSERVICE)).append(" on ");
						}
						servicesAffected.append(vmServer.get(StateConstants.FQDN)).append("<br/>");
						vmServer.set("notify", notify.toString());
					}
				}

				EntityResult entityResult = new EntityResult();
				entityResult.setResult(result);
				entityResult.setMetadata("customersAffected", customersAffected.toString());
				entityResult.setMetadata("servicesAffected", servicesAffected.toString());
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "VMs query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}

	// VMs
	private static List<Entity> loadAssetDetailsVMs(final EntityResponse r, final String serverId) {
		ExecutorService executor = PaasContext.newFixedThreadPool(20, 10000);
		List<Future<Void>> futuresList = new ArrayList<Future<Void>>();

		List<Entity> virtualMachines = StateServer.getInstance()
				.virtualMachinesOnServer(serverId, true, StateServer.SOURCE.DEFAULT).getResult();

		if (virtualMachines != null && virtualMachines.size() > 0) {
			for (final Entity vm : virtualMachines) {
				Future<Void> vmExtFuture = executor.submit(new Callable<Void>() {
					public Void call() throws Exception {
						Assets.osExtensions(r.getSource(), vm);
						Assets.fqdnExtensions(r.getSource(), vm);
						DiscoveryUtil.pingStatus(vm);
						JobUtil.checkAdvisoryLocks(vm);
						Assets.appExtensions(vm);
						return null;
					}
				});
				futuresList.add(vmExtFuture);
			}
		}

		try {
			executor.shutdown();
			// Wait until all threads are finish
			executor.awaitTermination(300, TimeUnit.SECONDS);
		} catch (Exception ex) {
			executor.shutdownNow();
		}
		return virtualMachines;
	}

	/**
	 * Get sherlock health for asset
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
	 * @param serverType Optional query parameter: serverType
	 * @param name Optional query parameter: name
	 * @param fqdn Optional query parameter: fqdn
	 * @param appServiceId Optional query parameter: appServiceId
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
	@Path("{rackid}/{assetid}/sherlockhealth")
	@Produces("application/json")
	public Response assetDetailSherlockHealth(@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid, @QueryParam("serverType") final String serverType,
			@QueryParam("name") final String name, @QueryParam("fqdn") final String fqdn,
			@QueryParam("appServiceId") final String appServiceId, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("techrefeshdate", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);

		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (StateServer.getInstance().isHealthy(r)) {
				Entity result = loadAssetDetailsSherlockHealth(r, serverType, name, fqdn, appServiceId);
				EntityResult entityResult = new EntityResult();
				entityResult.setResult(result);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Sherlock health query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}

	// SherlockHealth
	private Entity loadAssetDetailsSherlockHealth(final EntityResponse r, final String serverType, final String name,
			final String fqdn, final String appServiceId) {
		Entity entity = new Entity("Sherlock", serverType, name);
		entity.set(StateConstants.FQDN, fqdn);
		entity.set(StateConstants.APPSERVICE_ID, appServiceId);
		SherlockHealth sherlock = new SherlockHealth();
		sherlock.sherlockHealthStatus(r.getSource(), entity, false,
				PaasContext.getIntProperty("sherlock.time.duration", -120));
		return entity;
	}

	/**
	 * GET ping status for server on asset
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
	 * @param target Path parameter: target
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
	@Path("{rackid}/{assetid}/ping/{target}")
	@Produces("application/json")
	public Response assetDetailLomOrNodeServerPing(@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid, @PathParam("target") final String target,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("ping", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);

		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			if (StateServer.getInstance().isHealthy(r)) {
				Entity result = loadAssetDetailsPing(target);
				EntityResult entityResult = new EntityResult();
				entityResult.setResult(result);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Ping check query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}
	
	
	/**
	 * GET power status for asset
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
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
	@Path("{rackid}/{assetid}/powerstatus")
	@Produces("application/json")
	public Response assetPowerStatus(@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid, 
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("powerstatus", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);
		EntityResult entityResult = new EntityResult();
		Entity entity = new Entity("powerstatus", "powerstatus", assetid);
		
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			long startTime = System.currentTimeMillis();
			EntityResult sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);			
			entity.set("Time taken for querying asset attributes", Long.valueOf(System.currentTimeMillis() - startTime).toString());			
            Entity asset = sresult.getSingle();
            
            startTime = System.currentTimeMillis();
        	BMC bmc = new BMC(assetid, rackid, asset.get(StateConstants.MAC), asset.get(StateConstants.LOMIP));
        	entity.set("Time taken for querying lom ip", Long.valueOf(System.currentTimeMillis() - startTime).toString());
        	
        	startTime = System.currentTimeMillis();
			String response;
			if (StringUtils.startsWith(bmc.getLOMIP(), "100.")) {
				bmc.setSpcEndPoint(SPCCommonService.spcEndpointByAssetId(
						assetid, asset.get(StateConstants.MAC), "bmc_fqdn"));
				response = BMCSPCIntegrationService.getInstance()
						.spcPowerAPI(bmc, BMCOperation.BMCSTATUS);
			} else {
				response = bmc.exeCommonIPMICommandWithlatestPassword("power status", 15, 2);
			}
        	entity.set("Time taken for checking power status", Long.valueOf(System.currentTimeMillis() - startTime).toString());
        	
        	LOG.INFO(this, assetid + " powerstatus check response: " + response);
			if ("on".equalsIgnoreCase(response)
					|| StringUtils.containsIgnoreCase(response, "power is on")) {
				entity.set(StateConstants.POWERSTATUS, "On");
				entityResult.setResult(entity);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			} else if ("off".equalsIgnoreCase(response)
					|| StringUtils.containsIgnoreCase(response, "power is off")) {
            	entity.set(StateConstants.POWERSTATUS, "Off");
				entityResult.setResult(entity);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
            }else{
            	entity.set(StateConstants.POWERSTATUS, "Unknown");
				entityResult.setResult(entity);
				r.setResult(entityResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
            }
		
		} catch (Exception e) {
			entity.set(StateConstants.POWERSTATUS, "Unknown");
			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			LOG.ERROR(this, e, "powerstatus check query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}
		return r.finish(output, callback, null);
	}

    /**
     * GET the BMC SEL clock time for an asset using the IPMI command "sel time get".
     *
     * @param rackid Path parameter: rackid
     * @param assetid Path parameter: assetid
     * @param output Optional output type (only json is supported)
     * @param callback The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("{rackid}/{assetid}/seltime")
    @Produces("application/json")
    public Response assetSelTime(@PathParam("rackid") final String rackid,
                                 @PathParam("assetid") final String assetid, @QueryParam("output") String output,
                                 @QueryParam("callback") String callback, @Context HttpHeaders headers,
                                 @Context HttpServletRequest request, @Context UriInfo uriInfo) {

        output = "json";
        EntityResponse r = new EntityResponse("seltime", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);
        EntityResult entityResult = new EntityResult();
        Entity entity = new Entity("seltime", "seltime", assetid);

        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

            EntityResult sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
            Entity asset = sresult == null ? null : sresult.getSingle();
            Validate.notNull(asset, "asset metadata not found for " + assetid);

            String lomIp = StringUtils.defaultIfBlank(asset.get(StateConstants.LOMIP),
                    asset.get(StateConstants.BMC_IPADDRESS));
            BMC bmc = new BMC(assetid, rackid, asset.get(StateConstants.MAC), lomIp);
            Validate.notEmpty(lomIp, "lom ip could not be resolved for this asset");

            String response = bmc.exeCommonIPMICommand("sel time get", 15, 2);
            entity.set(StateConstants.LOMIP, lomIp);
            entity.set("command", "sel time get");
            if (StringUtils.isBlank(response) || StringUtils.startsWithIgnoreCase(response.trim(), "Error")
                    || StringUtils.containsIgnoreCase(response, "command not found")
                    || StringUtils.containsIgnoreCase(response, "failed to run command")
                    || StringUtils.containsIgnoreCase(response, "No such file or directory")
                    || StringUtils.containsIgnoreCase(response, "timeout:")) {
                entity.set("selTimeStatus", "Unavailable");
                entity.set("selTime", "");
                entity.set("commandOutput", StringUtils.defaultIfBlank(response, "Empty response from BMC"));
            } else {
                entity.set("selTimeStatus", "OK");
                entity.set("selTime", response.trim());
            }

            entityResult.setResult(entity);
            r.setResult(entityResult);
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "sel time query failure: " + uriInfo.getPath());
            return r.finish(output, callback, null, e);
        }

        return r.finish(output, callback, null);
    }
	
	/**
	 * GET the live SEL event log of an asset, i.e. the raw output of
	 * "ipmitool -I lanplus -H {lomip} ... sel elist last {last}".
	 *
	 * The command runs through {@link BMC#exeCommonIPMICommand(String, int, int)}, which attempts the
	 * local ipmitool binary first and fails over to the BMC API (Redfish / SPC BMC proxy).
	 *
	 * @param assetid Path parameter: assetid
	 * @param last Optional query parameter: number of most recent SEL entries (default 20, max 1000)
	 * @param timeout Optional query parameter: ipmitool timeout in seconds (default 60)
	 * @param output Optional output type: json (only json is supported)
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
	@Path("asset/{assetid}/selelist")
	@Produces("application/json")
	public Response assetSelElist(@PathParam("assetid") final String assetid, @QueryParam("last") String last,
			@QueryParam("timeout") String timeout, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("selelist", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		EntityResult entityResult = new EntityResult();
		Entity entity = new Entity("selelist", "selelist", assetid);

		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");

			int lastCount = BMC.normalizeSelElistCount(parsePositiveInt(last, BMC.SEL_ELIST_DEFAULT_COUNT));
			int cmdTimeout = parsePositiveInt(timeout, SEL_ELIST_TIMEOUT_SECONDS);

			String rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
			Validate.notEmpty(rackid, "rackid is empty for this asset");
			r.setParent(rackid);

			EntityResult sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
			Entity asset = sresult == null ? null : sresult.getSingle();
			Validate.notNull(asset, "asset metadata not found for " + assetid);

			BMC bmc = new BMC(assetid, rackid, asset.get(StateConstants.MAC), asset.get(StateConstants.LOMIP));
			String lomIp = bmc.getLOMIP();
			Validate.notEmpty(lomIp, "lom ip could not be resolved for this asset");

			long startTime = System.currentTimeMillis();
			String response = bmc.selElistLast(lastCount, cmdTimeout, 1);
			long elapsed = System.currentTimeMillis() - startTime;

			entity.set(StateConstants.ASSETID, assetid);
			entity.set(StateConstants.RACKID, rackid);
			entity.set(StateConstants.LOMIP, lomIp);
			entity.set("command", "sel elist last " + lastCount);
			entity.set("last", String.valueOf(lastCount));
			entity.set("timeTaken", String.valueOf(elapsed));

			if (StringUtils.isBlank(response)) {
				setSelElistUnavailable(entity, "Empty response from BMC");
			} else if (StringUtils.startsWithIgnoreCase(response.trim(), "Error")) {
				setSelElistUnavailable(entity, response.trim());
			} else if (StringUtils.containsIgnoreCase(response, "SEL has no entries")) {
				entity.set("selElistStatus", "OK");
				entity.set("selElist", "");
				entity.set("selElistLineCount", "0");
			} else {
				List<String> records = selElistRecords(response);
				if (records.isEmpty()) {
					// Shell level failures such as "bash: timeout: command not found" are neither blank nor
					// prefixed with "Error", so treat anything without SEL records as unavailable
					setSelElistUnavailable(entity, response.trim());
				} else {
					StringBuilder selElist = new StringBuilder();
					for (String record : records) {
						if (selElist.length() > 0) {
							selElist.append("\n");
						}
						selElist.append(record);
					}
					entity.set("selElistStatus", "OK");
					entity.set("selElist", selElist.toString());
					entity.set("selElistLineCount", String.valueOf(records.size()));
				}
			}

			LOG.INFO(this, assetid + " sel elist last " + lastCount + " on " + lomIp + " took " + elapsed + "ms");

			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "sel elist query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}

	/**
	 * ipmitool (and the Redfish equivalent) print SEL entries as pipe delimited records, so lines without
	 * a pipe are not SEL data.
	 */
	private static List<String> selElistRecords(String response) {
		List<String> records = new ArrayList<String>();
		for (String line : response.split("\\r?\\n")) {
			String trimmed = line.trim();
			if (trimmed.length() > 0 && trimmed.indexOf('|') >= 0) {
				records.add(trimmed);
			}
		}
		return records;
	}

	private static void setSelElistUnavailable(Entity entity, String error) {
		entity.set("selElistStatus", "Unavailable");
		entity.set("selElist", "");
		entity.set("selElistLineCount", "0");
		entity.set("error", error);
	}

	/**
	 * GET the raw output of "ipmitool ... sdr type {type}" for an asset.
	 * Local ipmitool is attempted first, followed by the SPC BMC API on failure.
	 *
	 * @param assetid Path parameter: assetid
	 * @param type Required query parameter: IPMI sensor type, for example Temperature, Fan, or 0x01
	 * @param timeout Optional query parameter: command timeout in seconds (default 60)
	 * @param output Optional output type: json (only json is supported)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object containing the raw SDR output
	 */
	@GET
	@Path("asset/{assetid}/sdrtype")
	@Produces("application/json")
	public Response assetSdrType(@PathParam("assetid") final String assetid, @QueryParam("type") String type,
			@QueryParam("timeout") String timeout, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) {

		output = "json";
		EntityResponse r = new EntityResponse("sdrtype", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		EntityResult entityResult = new EntityResult();
		Entity entity = new Entity("sdrtype", "sdrtype", assetid);

		try {
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			String sensorType = BMC.normalizeSdrType(type);
			int cmdTimeout = parsePositiveInt(timeout, SDR_TYPE_TIMEOUT_SECONDS);

			String rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
			Validate.notEmpty(rackid, "rackid is empty for this asset");
			r.setParent(rackid);

			EntityResult sresult = StateServer.getInstance().asset(rackid, assetid, SOURCE.CMS);
			Entity asset = sresult == null ? null : sresult.getSingle();
			Validate.notNull(asset, "asset metadata not found for " + assetid);

			BMC bmc = new BMC(assetid, rackid, asset.get(StateConstants.MAC), asset.get(StateConstants.LOMIP));
			String lomIp = bmc.getLOMIP();
			Validate.notEmpty(lomIp, "lom ip could not be resolved for this asset");

			long startTime = System.currentTimeMillis();
			String response = bmc.sdrType(sensorType, cmdTimeout, 1);
			long elapsed = System.currentTimeMillis() - startTime;

			entity.set(StateConstants.ASSETID, assetid);
			entity.set(StateConstants.RACKID, rackid);
			entity.set(StateConstants.LOMIP, lomIp);
			entity.set("command", "sdr type " + sensorType);
			entity.set("sensorType", sensorType);
			entity.set("timeTaken", String.valueOf(elapsed));

			if (StringUtils.isBlank(response)) {
				setSdrTypeUnavailable(entity, "Empty response from BMC");
			} else if (StringUtils.startsWithIgnoreCase(response.trim(), "Error")) {
				setSdrTypeUnavailable(entity, response.trim());
			} else {
				String trimmedResponse = response.trim();
				entity.set("sdrTypeStatus", "OK");
				entity.set("sdrTypeOutput", trimmedResponse);
				entity.set("sdrTypeLineCount", String.valueOf(nonEmptyLineCount(trimmedResponse)));
			}

			LOG.INFO(this, assetid + " sdr type " + sensorType + " on " + lomIp + " took " + elapsed + "ms");

			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "sdr type query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}

		return r.finish(output, callback, null);
	}

	private static void setSdrTypeUnavailable(Entity entity, String error) {
		entity.set("sdrTypeStatus", "Unavailable");
		entity.set("sdrTypeOutput", "");
		entity.set("sdrTypeLineCount", "0");
		entity.set("error", error);
	}

	private static int nonEmptyLineCount(String value) {
		int count = 0;
		for (String line : value.split("\\r?\\n")) {
			if (StringUtils.isNotBlank(line)) {
				count++;
			}
		}
		return count;
	}

	private static int parsePositiveInt(String value, int defaultValue) {
		String trimmed = StringUtils.trimToNull(value);
		if (trimmed == null) {
			return defaultValue;
		}
		try {
			int parsed = Integer.parseInt(trimmed);
			return parsed > 0 ? parsed : defaultValue;
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	/**
	 * GET minios version for asset
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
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
	@Path("{rackid}/{assetid}/miniosversion")
	@Produces("application/json")
	public Response assetMiniOsVersion(@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid, 
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("miniosversion", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);
		EntityResult entityResult = new EntityResult();
		Entity entity = new Entity("miniosversion", "miniosversion", assetid);
    	String response = "N/A";
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			
			EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
	        Entity asset = result.getSingle();            
	    	BMC bmc = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
					asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
	    	String lomIP = bmc.getOSPIP();
	        String ethip = bmc.getETHMACIP();
	
	    	boolean isInMiniOS = bmc.inMinios(true, true);
	        if(isInMiniOS) {	
				Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(assetid);
				if (saltIsOnline) {                                
	                response = SaltManager.getInstance().runNormalCommandShortJob(assetid, "lsb_release", "-dc", 5);
	            }else if(StringUtils.isNotBlank(ethip)) {
	                MiniOSIPMITool miniostool = new MiniOSIPMITool(lomIP, ethip);
	            	response = miniostool.sshMiniosExec("lsb_release", "-dc", 5, false);                      	  
	            }
	        }
			
        	entity.set(StateConstants.MINIOSVERSION, response);
			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		
		} catch (Exception e) {
			entity.set(StateConstants.POWERSTATUS, response);
			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, callback, null, e);
		}
		return r.finish(output, callback, null);
	}
	
	/**
	 * GET serialnumber for asset
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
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
	@Path("{rackid}/{assetid}/serialnumber")
	@Produces("application/json")
	public Response assetSerialNumber(@PathParam("rackid") final String rackid,
			@PathParam("assetid") final String assetid, 
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		// Only json result supported
		output = "json";
		EntityResponse r = new EntityResponse("serialnumber", assetid, uriInfo, headers, request);
		r.setLabel(assetid);
		r.setParent(rackid);
		EntityResult entityResult = new EntityResult();
		Entity entity = new Entity("serialnumber", "serialnumber", assetid);
		
		try {
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
							
			
			EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
            Entity asset = result.getSingle();            
        	BMC lomdetails = new BMC(rackid, assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
					asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);
        	String serial_num = asset.get(StateConstants.SERIAL);
			entity.set(StateConstants.CMS_SERIAL, serial_num);
        	LOG.INFO(this, "assetSerialNumber check serial start "+assetid);
        	String lomIP = asset.get(StateConstants.LOMIP);
        	if(StringUtils.isBlank(lomIP)) {
        		lomIP = asset.get(StateConstants.BMC_IPADDRESS);
        	}
        	if(StringUtils.isNotBlank(lomIP)) {
        		lomdetails.setLomIp(lomIP);
        	}
        	String response = lomdetails.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
        	LOG.INFO(this, "assetSerialNumber check serial end "+assetid+": "+response+">>>"+lomIP);
        	entity.set(StateConstants.SERIALCHECK, "Unmatch");
        	if(StringUtils.isBlank(response) || StringUtils.startsWithIgnoreCase(response, "Error:")) {
            	entity.set(StateConstants.SERIALCHECK, "Unknown");
        	}else if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
				String serial = response.substring(response.indexOf(":")+1, response.length()).trim();
				entity.set(StateConstants.IPMI_SERIAL, serial);
				if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serial_num)){
	            	entity.set(StateConstants.SERIALCHECK, "Match");
				}
			}
			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
		
		} catch (Exception e) {
			entity.set(StateConstants.SERIALCHECK, "Unknown");
			entityResult.setResult(entity);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);
			LOG.ERROR(this, e, "assetSerialNumber check query failure: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}
		return r.finish(output, callback, null);
	}

	// Ping
	private Entity loadAssetDetailsPing(String ip) {
		Entity entity = new Entity("Ping", "Ping", ip);

		try {
			if (StringUtils.isBlank(ip)) {
				entity.set(StateConstants.PINGSTATUS, String.valueOf(false));
			} else {
				// Nova servers can have multiple IPs
				if (ip.indexOf(',') > 0) {
					ip = ip.substring(0, ip.indexOf(',')).trim();
				}
				entity.set(StateConstants.PINGSTATUS, String.valueOf(NetworkUtil.ping(ip)));
			}
		} catch (Exception e) {
			entity.set(StateConstants.PINGSTATUS, String.valueOf(false));
		}

		return entity;
	}

//	@GET
//	@Path("{rackid}/{assetid}/techrefeshdate")
//	@Produces("application/json")
//	public Response assetDetailTechRefreshDate(@PathParam("rackid") final String rackid,
//			@PathParam("assetid") final String assetid, @QueryParam("page") String page,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//
//		// Only json result supported
//		output = "json";
//		EntityResponse r = new EntityResponse("techrefeshdate", assetid, uriInfo, headers, request);
//		r.setLabel(assetid);
//		r.setParent(rackid);
//
//		try {
//			Validate.notEmpty(rackid, "rackid may not be empty");
//			Validate.notEmpty(assetid, "assetid may not be empty");
//			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
//
//			if (StateServer.getInstance().isHealthy(r)) {
//				Entity result = loadAssetDetailsTechRefresh(assetid.trim());
//				EntityResult entityResult = new EntityResult();
//				entityResult.setResult(result);
//				r.setResult(entityResult);
//				r.getStatus().setStatusCode(PaasStatus.OK);
//			}
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Tech refresh date query failure: " + uriInfo.getPath());
//			return r.finish(output, callback, null, e);
//		}
//
//		return r.finish(output, callback, null);
//	}

	// TechRefresh
	/*
	private Entity loadAssetDetailsTechRefresh(String assetid) throws Exception {
		// get Tech refresh info
		try {
			Entity sasset = null; //StackStashManager.getInstance().getAssetAnalysisAssetById(assetid);
			if (sasset != null) {
				String tyear = sasset.get("techrefresh_year");
				String tmonth = sasset.get("techrefresh_month");
				String tbucket = sasset.get("techrefresh_bucket");

				if (!StringUtils.isEmpty(tyear) && !"0".equals(tyear)) {
					Entity entity = new Entity("AssetTechRefesh", "AssetTechRefeshDate", assetid);
					entity.set("techrefresh_year", tyear);
					entity.set("techrefresh_month", tmonth);
					entity.set("techrefresh_bucket", tbucket);
					return entity;
				}
			}
		} catch (Exception e) {
			LOG.ERROR(Assets.class, "error access stackstash");
		}
		return null;
	}
*/	

    public static int loadAsset(final EntityResponse r, final String rackid, 
        final String assetid, boolean loadVMs, boolean loadTickets, 
        final boolean showAvgSherlockData) 
        throws Exception {
        long start = System.currentTimeMillis();
        Map<String, Entity> hardwares = StateServer.getInstance().hardwares(rackid, assetid);
//        EntityResult result = StateServer.getInstance().rack(rackid, false, 
//            StateServer.SOURCE.DEFAULT);
//        Validate.isTrue((result.getTotalNum() == 1),
//            String.format("Rack '%s' doesn't exist in CMS", rackid));
//        final Entity rack = result.getSingle();
        final Entity rack = hardwares.get("rack");
//        result = StateServer.getInstance().asset(rackid, assetid, 
//            StateServer.SOURCE.DEFAULT);
//        Validate.isTrue((result.getTotalNum() == 1),
//            String.format("Asset '%s' doesn't exist in CMS", assetid));
        final Entity asset = hardwares.get("asset");
        EntityResult result = new EntityResult();
        result.setResult(asset);
        r.setResult(result);
        
        ExecutorService executor = PaasContext.newFixedThreadPool(20, 10000);
        List<Future<Void>> futuresList = new ArrayList<Future<Void>>();
        int vmcount  = 0;
//        final Entity asset = result.getSingle();
        if (asset != null) {
            JobUtil.checkAdvisoryLocks(asset);
            asset.addChild("rack", rack);
            if (loadTickets) {
                EntityResult tresult = IndexManager.getInstance().tickets(r.getSource(), assetid, false);
                if (tresult != null && tresult.getTotalNum() > 0) {
                    asset.addChildren("tickets", tresult.getResult());
                }
                EntityResult mresult = IndexManager.getInstance().messages(r.getSource(), assetid);
                if (mresult != null && mresult.getTotalNum() > 0) {
                    asset.addChildren("messages", mresult.getResult());
                }
            }
            Assets.assetExtensions(r.getSource(), asset);

            if (loadVMs || loadTickets) {
                Future<Void> lomFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {                  
                        Assets.lomExtensions(asset);
                        return null;  
                    }
                });
                futuresList.add(lomFuture);  
            }
            
            Future<Void> spcFuture = executor.submit(new Callable<Void>() {
                public Void call() throws Exception { 
                	
                    Assets.spcExtensions(asset,false);
                    return null;  
                }
            });
            futuresList.add(spcFuture);  
//            EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
//            final Entity nodeServer = noderesult.getFirst();
            final Entity nodeServer = hardwares.get("nodeserver");
            if (nodeServer != null) {
                JobUtil.checkAdvisoryLocks(nodeServer);
                Assets.osExtensions(r.getSource(), nodeServer);
                asset.addChild("phy_server", nodeServer);
                if (StateServerUtil.hasVMs(nodeServer) || StateServerUtil.hasVMs(asset)) {
                	List<Entity> virtualMachines = null;
                	if(!nodeServer.contains("vms")){
                		virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), StateServer.SOURCE.DEFAULT).getResult();
                	} else {
                		virtualMachines = nodeServer.getChildren("vms");
                	}
                    if (virtualMachines != null && virtualMachines.size() > 0) {
                        vmcount = virtualMachines.size();
                        if (loadVMs) {
                            nodeServer.addChildren("vms", virtualMachines);                         
                            for (final Entity vm : virtualMachines) {
                                Future<Void> vmExtFuture = executor.submit(new Callable<Void>() {
                                    public Void call() throws Exception {                  
                                        Assets.osExtensions(r.getSource(), vm);
                                        Assets.fqdnExtensions(r.getSource(), vm);
                                        DiscoveryUtil.pingStatus(vm);
                                        JobUtil.checkAdvisoryLocks(vm);
                                        Assets.appExtensions(vm);
                                        return null;  
                                    }
                                });
                                futuresList.add(vmExtFuture);  
                            }
                        }
                    }
                } else {
                    if (asset.contains(StateConstants.SERVERTYPE) && 
                        StateConstants.SERVERTYPE_BAREMETAL.equals(asset.get(StateConstants.SERVERTYPE))) {
                        Future<Void> sherlockFuture = executor.submit(new Callable<Void>() {
                            public Void call() throws Exception {                  
                                SherlockHealth sherlock = new SherlockHealth();
                                sherlock.sherlockHealthStatus(r.getSource(), 
                                    nodeServer, showAvgSherlockData, 
                                    PaasContext.getIntProperty("sherlock.time.duration", -120));
                                return null;  
                            }
                        });
                        futuresList.add(sherlockFuture);  
                    }
                }

                if (loadVMs &&
                		DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV, assetid) && 
                    PaasContext.getBooleanProperty("nova.enable", false)) {
                    nodeServer.set("hasTenants", Boolean.toString(true));

                    Future<Void> tenantsFuture = executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                	        EntityResult er = NovaManager.getInstance().getTenants(
                                StateServerUtil.getRackTLA(rackid),
                                nodeServer.get(StateConstants.FQDN));
                	        if (er != null && er.getResult() != null) {
                                nodeServer.addChildren("tenants", er.getResult());
                	        }
                            return null;
                        }
                    });
                    futuresList.add(tenantsFuture);
                }
                    
                if (!StateServerUtil.hasVMs(asset) && !StateServerUtil.hasVMs(nodeServer)) {
                    //vcluster extensions
                    Future<Void> vclusterFuture = executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                            StateServer.getInstance().vclusterInfo(nodeServer, 
                                StateServer.SOURCE.DEFAULT);
                            return null;  
                        }
                    });
                    futuresList.add(vclusterFuture);
                    
                    //fqdn extensions
                    Future<Void> fqdnExtFuture = executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {                  
                            Assets.fqdnExtensions(r.getSource(), nodeServer);
                            return null;  
                        }
                    });
                    futuresList.add(fqdnExtFuture);  
                }
                
                Future<Void> pingExtFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {                  
                        DiscoveryUtil.pingStatus(nodeServer);
                        return null;  
                    }
                });
                futuresList.add(pingExtFuture);  
            }
            
            /*Future<Void> techrefreshFuture = executor.submit(new Callable<Void>() {
                public Void call() throws Exception {                  
                	 //get Tech refresh info
                    try{
                    	Entity sasset=StackStashManager.getInstance().getAssetAnalysisAssetById( assetid);
                    	if (sasset!=null){
                    		String tyear=sasset.get("techrefresh_year");
                    		String tmonth=sasset.get("techrefresh_month");
                    		String tbucket=sasset.get("techrefresh_bucket");
                    	
                    		if (!StringUtils.isEmpty(tyear) && !"0".equals(tyear)){
                    			asset.set("techrefresh_year", tyear);
                    			asset.set("techrefresh_month", tmonth);
                    			asset.set("techrefresh_bucket", tbucket);
                    		}
                    	}
                    }catch (Exception e){
                    	LOG.ERROR(this, "error access stackstash");
                    }
                    return null;  
                }
            });
            
            futuresList.add(techrefreshFuture);*/  
           
            
            Assets.diagnosticExtensions(rack, asset, nodeServer, vmcount, null);
            
            asset.set(StateConstants.ZONE, StateServer.getInstance().getavailabilityZone(asset.getName()));
        }
        
        try {
            executor.shutdown();
            // Wait until all threads are finish
            executor.awaitTermination(300, TimeUnit.SECONDS);
        } catch (Exception ex) {
            executor.shutdownNow();
        }
        
        long end = System.currentTimeMillis();
        if(asset!=null) {
        	asset.set("_assetLoadTimeTaken", ((end - start) / 1000) + " seconds");
        }
        return vmcount;
    }

	public static void assetExtensions(final String source, EntityResult assets) {
        if (assets != null && assets.getResult() != null) {
            for (Entity asset : assets.getResult()) {
                Assets.assetExtensions(source, asset);
            }
        }
    }

    public static void assetExtensions(final String source, Entity entity) {
        EntityResult sresult = IndexManager.getInstance().find(source, "asset:" + entity.getName().toLowerCase(), 1, false);
        Racks.rackTicket(source, entity, entity.get(StateConstants.RACKID));
        if (sresult != null && sresult.getTotalNum()>0) {
            for (Entity s : sresult.getResult()) {
                if (s.contains(StateConstants.TICKET)) {
                    entity.set(StateConstants.TICKET, s.get(StateConstants.TICKET));
                    entity.set(StateConstants.TICKETTYPE, s.get(StateConstants.TICKETTYPE));
                }
                if (s.contains(StateConstants.FAULTCODE)) {
                    entity.set(StateConstants.FAULTCODE, s.get(StateConstants.FAULTCODE));
                    entity.set(StateConstants.FAULT, s.get(StateConstants.FAULT));
                }
                if (s.contains(StateConstants.SERVERTYPE)) {
                    entity.set(StateConstants.SERVERTYPE, s.get(StateConstants.SERVERTYPE));
                }
                if (s.contains(StateConstants.COMPUTETYPE)) {
                    entity.set(StateConstants.COMPUTETYPE, s.get(StateConstants.COMPUTETYPE));
                }
				if (StringUtils.isBlank(entity.get(StateConstants.CAPACITY_STATE))
						&& s.contains(StateConstants.CAPACITY_STATE)) {
                    entity.set(StateConstants.CAPACITY_STATE, s.get(StateConstants.CAPACITY_STATE));
                }
				if (StringUtils.isBlank(entity.get(StateConstants.CAPACITY_SUBSTATE))
						&& s.contains(StateConstants.CAPACITY_SUBSTATE)) {
                    entity.set(StateConstants.CAPACITY_SUBSTATE, s.get(StateConstants.CAPACITY_SUBSTATE));
                }
                Racks.rackTicket(source, s, s.get(StateConstants.RACKID));
            }
        }else {
        	try {
	        	Entity ticket = IndexManager.getInstance().ticket(source, entity.getName());
	            if (ticket != null && !StringUtils.isBlank(ticket.get(StateConstants.ID))) {                               
	                entity.set(StateConstants.TICKET, ticket.get(StateConstants.ID));
	                entity.set(StateConstants.TICKETTYPE, ticket.get(StateConstants.TICKETTYPE));            
	            }
        	}catch(Exception ignore) {}
        }
    }
   
    public static boolean fqdnExtensions(final String source, Entity entity) {
        final String fqdn = entity.contains(StateConstants.FQDN) ?
            entity.get(StateConstants.FQDN) : entity.get(StateConstants.HOSTNAME);
        EntityResult sresult = IndexManager.getInstance().find(source, fqdn, 5, false);
        if (sresult != null && sresult.getResult() != null) {
            for (Entity s : sresult.getResult()) {
                if (IndexManager.INSTANCE.equals(s.getType())) {
                    entity.set(StateConstants.APP_ODB_ID, s.get(StateConstants.ODB_ID));
                    entity.set(StateConstants.ARCHITECTURE, s.get(StateConstants.ARCHITECTURE));
                    entity.set(StateConstants.INSTANCE_ID, s.get(StateConstants.INSTANCE_ID));
                    entity.set(StateConstants.APPSERVICE, s.get(StateConstants.APPSERVICE));
                    entity.set(StateConstants.APPSERVICE_ID, s.get(StateConstants.APPSERVICE_ID));
                    entity.set(StateConstants.MANAGEDBY, s.get(StateConstants.MANAGEDBY));
                    entity.set(StateConstants.NUGGET, s.contains(StateConstants.NUGGET) ? s.get(StateConstants.NUGGET) : "");
                    return true;
                }
            }
        }
        return false;
    }

    public static void diagnosticExtensions(Entity rack, Entity asset, 
        Entity server, int vmcount, Boolean hasVMs) {
        FaultReport report = new FaultReport(rack, asset, server, vmcount, 
            false, false, false, hasVMs);
        asset.set("remediationactions", report.getPossibleRemediations(hasVMs));
        if(report.getM_domains() != null && report.getM_domains().get(asset.getName()) != null) {
        	asset.set("assetDomain", report.getM_domains().get(asset.getName()).getName());
        }
    }

    public static void lomExtensions(Entity asset) {
        try {
            EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
            if (result != null && result.getResult() != null) {
                Entity lom = result.getSingle();
                if (lom != null) {
                    asset.set(StateConstants.LOMIP, lom.getName());
                    asset.set(StateConstants.PINGSTATUS, String.valueOf(NetworkUtil.ping(lom.getName())));
                }
            }
        } catch (Exception e) {
            LOG.WARN(Assets.class, "Failure retrieving lom information: " + 
                asset.getName());
        }
    }
    
    public static boolean isInMiniOS(BMC bmc) {
        return bmc.inMinios(false, true);
    }
    
    public static String miniOSIP(BMC bmc) {
        return bmc.getETHMACIP();
    }
    
    public static void spcExtensions(Entity asset,boolean load){
    	try {
    		
    		EntityResult result = StateServer.getInstance().getPolicyGroupFromSubnetByAssetId(asset.getName());
    		List<String> testedSpcs = new ArrayList<>();
    		if(null != result  && result.getTotalNum() > 0){
    			if(load){
    				JSONObject spcResult = new JSONObject();
        			BMC bmc = new BMC(asset.get(StateConstants.RACKID), asset.getName(), asset.get(StateConstants.MANUFACTURER), 
                            asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null, null, null);
            		
        			for(Entity entity : result.getResult()){
        				String spc = SPCCommonService.bmcEndpoint(entity);
        				if(StringUtils.isNotBlank(spc)){
        					if(testedSpcs.contains(spc)){
        						continue;
        					}
        					testedSpcs.add(spc);
        					if (!spc.endsWith("bmc") && !spc.endsWith("bmc/")) {
        						spc = spc + (spc.endsWith("/")?"":"/") + "bmc";
        					}
        					JSONObject params = new JSONObject();
        					params.put("spc_endpoint", spc);
        					String bmcTestResult = SPCBMCApiClient.getInstance().performCmd(bmc, BMCOperation.BMCTEST, params);
							LOG.INFO(Assets.class, "Asset page SPC test result: asset=[" + asset.getName() + "], lomIp=["
									+ bmc.getLOMIP() + "], spc=[" + spc + "], result=[" + bmcTestResult + "].");
        					URL url = new URL(spc);
        					spcResult.put(url.getHost(),bmcTestResult);
        					
        				}
        			}
        			if(null != spcResult.keySet() && !spcResult.keySet().isEmpty()){
        				asset.set(StateConstants.SPC_STATUS, spcResult.toString());
        			}
						else{
							LOG.WARN(Assets.class, "Asset page SPC test produced no result for asset=[" + asset.getName() + "].");
						}
    			}else{
    				JSONArray spcUrls = new JSONArray();
    				for(Entity entity : result.getResult()){
        				String spc = SPCCommonService.spcEndpoint(entity);
        				if(StringUtils.isNotBlank(spc)){
        					if(testedSpcs.contains(spc)){
        						continue;
        					}
        					testedSpcs.add(spc);
        					URL url = new URL(spc);
        					spcUrls.add(url.getHost());
        				}
        			}
    				asset.set(StateConstants.SPC_STATUS_EXISTS, spcUrls.toString());
    			}
    			
			}else{
				LOG.WARN(Assets.class, "Asset page SPC test skipped: no SPC policy group found for asset=["
						+ asset.getName() + "].");
    		}
    		
		} catch (Exception e) {
			LOG.WARN(Assets.class, e, "Asset page SPC test failed for asset=[" + asset.getName() + "].");
		}
    }
    
    public static void appExtensions(Entity nodeServer) {
        try {
            if (nodeServer.contains(StateConstants.APP_ODB_ID)) {
                StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                stateApp.escalationInfo(nodeServer, 
                    nodeServer.get(StateConstants.APP_ODB_ID));
            }
        } catch (Exception e) {
            LOG.WARN(Assets.class, "Failure retrieving app escalation information: " + 
                nodeServer.getName());
        }
    }
    
    public static void osExtensions(final String source, Entity e) {
        final String fqdn = e.contains(StateConstants.FQDN) ?
            e.get(StateConstants.FQDN) : e.get(StateConstants.HOSTNAME);
            
        if (StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEPROFILE)) &&
                    StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEVERSION))) {
        	e.set(StateConstants.OSPROFILE, StateConstants.OSPROFILE_UNKNOWN);
            e.set(StateConstants.BLESSED, Boolean.toString(false));
            e.set(StateConstants.COMPLIANT, 
                IaasManager.getInstance().getCompliance("n/a"));
                    
       } else if (!StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEPROFILE)) &&
            StringUtils.isBlank(e.get(StateConstants.OSCOMPUTEVERSION))) {
    	   e.set(StateConstants.OSCOMPUTEPROFILE,
                   LoadIndex.cleanupOSProfile(e.get(StateConstants.OSCOMPUTEPROFILE)));
    	   String osprofile = LoadIndex.buildOSProfile(e);
           e.set(StateConstants.OSPROFILE, osprofile);
           //Not sure of the blessed and compliance.
           e.set(StateConstants.BLESSED, Boolean.toString(false));
           e.set(StateConstants.COMPLIANT, 
                IaasManager.getInstance().getCompliance("n/a"));
        } else {
            e.set(StateConstants.OSCOMPUTEVERSION,
                LoadIndex.cleanupOSVersion(e.get(StateConstants.OSCOMPUTEVERSION)));
            e.set(StateConstants.OSCOMPUTEPROFILE,
                LoadIndex.cleanupOSProfile(e.get(StateConstants.OSCOMPUTEPROFILE)));
            String osprofile = LoadIndex.buildOSProfile(e);
            e.set(StateConstants.OSPROFILE, osprofile);
            e.set(StateConstants.BLESSED, 
                Boolean.toString(IaasManager.getInstance().isBlessedProfile(osprofile)));
            e.set(StateConstants.COMPLIANT, 
                IaasManager.getInstance().getCompliance(osprofile));
        }

        //Tara: Did not find OSVERSION added anywhere in the index.
        DiscoveryIndex sindex = (DiscoveryIndex) IndexManager.getInstance().getIndex(source, 
            IndexManager.DISCOVERY_INDEX);
        if (fqdn != null && sindex != null && sindex.getMap() != null) {
            Entity f = sindex.getMap().get(fqdn);
            if (f != null && !"Unknown".equalsIgnoreCase(f.get(StateConstants.OSVERSION))) {
                e.set(StateConstants.OSVERSION, f.get(StateConstants.OSVERSION));
            }
        }
        if (!e.contains(StateConstants.OSVERSION)) {
            e.set(StateConstants.OSVERSION, "Unknown");
        }
    }

    /**
     * show ironic registration form for individual asset
     * @param rackid
     * @param assetid
     * @param output
     * @param callback
     * @param page
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @return
     */
    /*
    @GET
    @Path("ironicform/{rackid}/{assetid}")
    @Produces("application/json")
    public Response ironicRegistrationForm(
        @PathParam("rackid") String rackid,
        @PathParam("assetid") String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @QueryParam("page") String page,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);

        String opage = "/dashboard/asset.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
			Assets.loadAsset(r, rackid.trim(), assetid.trim(), true, true, false);
		} catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
		}
        try {
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            //validation
            EntityResult nodes = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.isTrue(nodes == null || nodes.getTotalNum() == 0 , "Server had already been provisioned on " + assetid);
            EntityResult result = r.getResult();
            //rr label
            Entity rr = StateServer.getInstance().reservedResourceOnAsset(assetid, StateServer.SOURCE.DEFAULT);
			result.setMetadata("rrLabel", rr == null ? null : rr.get("label").toLowerCase());
            //validate native vlans
            String nativeVlan = StateServer.getInstance().nativeVlanByAsset(assetid);
            Validate.notEmpty(nativeVlan, "Native VLANs not found");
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
            result.setMetadata("vlans", concatVlans);
            result.setMetadata("nativeVlan", nativeVlan);
            //validate subnets
        	    List<Entity> subnetEntities = StateServer.getInstance().subnetsByAssetNativeVlan(assetid, nativeVlan);
            Validate.notEmpty(subnetEntities, String.format("No subnets found for asset %s", assetid));
            List<String> subnets = new ArrayList<String>();
            for(Entity subnet : subnetEntities) {
            	    subnets.add(subnet.getName());
            }
            result.setMetadata("eaz", String.valueOf(StateServer.getInstance().isLegacyEazNetwork(subnets)));
            String ironicHost = StateServer.getInstance().getIronicHostBySubnets(subnets);
            String az = IronMan.getInstance().inferRegionBySubnets(rackid.substring(0, 3), subnets, ironicHost);
            if(az == null || az.length() == 0) {
                az = IronMan.getInstance().getRegionByDataCenter(StateServer.getInstance().getDataCenterByAsset(assetid));
            }
            if(StringUtils.isBlank(az)) {
            	    LOG.WARN(this, String.format("Couldn't determine C3 AZ for asset %s", assetid));
            } else {
            	    result.setMetadata("az", az);
            }
            result.setMetadata("ironicRegions", StringUtils.join(IronMan.getInstance().getRegionsByServiceType("baremetal"), ","));
            result.setMetadata("subnets", StringUtils.join(subnets.iterator(), ","));
            String bubble = StateServer.getInstance().bubbleByAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(bubble, String.format("No bubble found for asset %s", assetid));
            result.setMetadata("bubble", bubble);
            result.setMetadata("rackid", rackid);
            r.setResult(result);
            if (StateServer.getInstance().isHealthy(r)) {
            	r.getStatus().setStatusCode(PaasStatus.OK);
            	return r.finish(output, callback, "/dashboard/ironicassetform.jsp");
            } else {
            	return r.finish(output, callback, opage);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
    }
*/
    /**
     * Register asset to ironic
     *
     * @param rackid Path parameter: rackid
     * @param assetid Path parameter: assetid
     * @param subnets Form parameter: subnets
     * @param availabilityZone Form parameter: az
     * @param vrfAsset Form parameter: registerasvrf
     * @param flipVlan Form parameter: flipvlan
     * @param targetVpc Form parameter: targetvpc
     * @param ownerType Form parameter: owner_type
     * @param ownerName Form parameter: owner_name
     * @param numOfIps Form parameter: num_of_ips
     * @param spc Form parameter: spc
     * @param includeRR Form parameter: include_rr
     * @param output Form parameter: output
     * @param callback Form parameter: callback
     * @param page Optional query parameter: page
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
    @Path("register2ironic/{rackid}/{assetid}")
    @Produces("application/json")
    public Response register2Ironic(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String assetid,
        @FormParam("subnets") String subnets,
        @FormParam("az") String availabilityZone,
        @FormParam("registerasvrf") Boolean vrfAsset,
        @FormParam("flipvlan") Boolean flipVlan,
        @FormParam("targetvpc") String targetVpc,
        @FormParam("owner_type") String ownerType,
        @FormParam("owner_name") String ownerName,
        @FormParam("num_of_ips") Integer numOfIps,
        @FormParam("spc") String spc,
        @FormParam("include_rr") Boolean includeRR,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @QueryParam("page") String page,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	LOG.INFO(this, "vrfAsset: " + vrfAsset + ", includeRR: " + includeRR);
    	if(vrfAsset == null) {
    		vrfAsset = false;
    	}
    	if(flipVlan == null) {
    		flipVlan = false;
    	}
        EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);

        String opage = "/dashboard/asset.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
        	//check permission
            Validate.isTrue("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)), "Authorization failed");
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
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
            try {
    			Assets.loadAsset(r, rackid.trim(), assetid.trim(), true, true, false);
    		} catch (Exception e) {
                LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
                return r.finish(output, callback, opage, e);
    		}
            EntityResult nodes = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.isTrue(nodes == null || nodes.getTotalNum() == 0 , "Server had already been provisioned on " + assetid);
            //validate subnets
        	String nativeVlan = StateServer.getInstance().nativeVlanByAsset(assetid);
        	List<Entity> subnetEntities = StateServer.getInstance().subnetsByAssetNativeVlan(assetid, nativeVlan);
            if(!vrfAsset) {
            	Validate.notEmpty(subnetEntities, String.format("No subnets found for rack %s", rackid));
            }
            List<String> subnetList = new ArrayList<String>();
            if(subnetEntities != null && subnetEntities.size() > 0) {
                for(Entity subnet : subnetEntities) {
                	subnetList.add(subnet.getName());
                }
            }
            String ironicHost = StateServer.getInstance().getIronicHostBySubnets(subnetList);
            String az = IronMan.getInstance().inferRegionBySubnets(rackid.substring(0, 3), subnetList, ironicHost);
            if(az == null || az.length() == 0) {
                az = IronMan.getInstance().getRegionByDataCenter(StateServer.getInstance().getDataCenterByAsset(assetid));
            }
            if(az == null || az.length() == 0) {
            	    az = availabilityZone;
            }
            Validate.notEmpty(az, String.format("Couldn't determine C3 AZ for asset %s", assetid));
            String bubble = StateServer.getInstance().bubbleByAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(bubble, String.format("No bubble found for asset %s", assetid));
            JobsManager.getInstance().registerIronicAsset(r, az, rackid, bubble, assetid, subnetList, vrfAsset, flipVlan, targetVpc, ownerType, ownerName, numOfIps, spc, includeRR);
            return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
    }
*/
    /**
     * Remove asset from ironic
     *
     * @param rackid Path parameter: rackid
     * @param assetid Path parameter: assetid
     * @param output Form parameter: output
     * @param callback Form parameter: callback
     * @param page Optional query parameter: page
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
    @Path("deironic/{rackid}/{assetid}")
    @Produces("application/json")
    public Response deIronic(
        @PathParam("rackid") final String rackid,
        @PathParam("assetid") final String assetid,
        @FormParam("output") String output,
        @FormParam("callback") String callback,
        @QueryParam("page") String page,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("asset", assetid, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);

        String opage = "/dashboard/asset.jsp";
        if (!StringUtils.isBlank(page) && page.startsWith("/dashboard")) {
            opage = page;
        }

        try {
        	//check permission
            Validate.isTrue("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)), "Authorization failed");
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            try {
    			Assets.loadAsset(r, rackid.trim(), assetid.trim(), true, true, false);
    		} catch (Exception e) {
                LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
                return r.finish(output, callback, opage, e);
    		}
            EntityResult nodes = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.isTrue(nodes == null || nodes.getTotalNum() == 0 , "Server had already been provisioned on " + assetid);
            List<Entity> subnetEntities = StateServer.getInstance().subnetsByAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(subnetEntities, String.format("No subnets found for asset %s", assetid));
            List<String> subnetList = new ArrayList<String>();
            for(Entity subnet : subnetEntities) {
            	subnetList.add(subnet.getName());
            }
            String bubble = StateServer.getInstance().bubbleByAsset(assetid, StateServer.SOURCE.DEFAULT);
            Validate.notEmpty(bubble, String.format("No bubble found for asset %s", assetid));
            String az = IronMan.getInstance().guessRegion(assetid);
            Validate.notEmpty(az, String.format("Couldn't determine C3 AZ for asset %s", assetid));
            JobsManager.getInstance().deIronic(r, rackid, assetid, az);
            return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, opage, e);
        }
    }
*/
}

