package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.messaging.MessagingUtil;
import org.apache.commons.lang.Validate;
import org.apache.commons.lang.StringUtils;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ecam.EcamHealth;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.net.NoSManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

@SwaggerDefinition(tags = @Tag(name = "Chassis",
        description = "Chassis inventory for a rack, with chassis health status/summary and chassis LOM details."))
@Api(value = "/chassis", tags = "Chassis")
@Path ("/chassis")
public class Chassis {
	
    /**
     * List all chassis for a specific rack.  Include the reserved resource for each
     * asset for use in RMA tickets.
     *
        * @param rackid  The rackid identifies the rack to search for chassis (i.e. LVS:LVS01:01-400:16:05)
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

        EntityResponse r = new EntityResponse("chassis", rackid, uriInfo, headers, request);
        try {
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            if (StateServer.getInstance().isHealthy(r)) {
                long startTime = System.currentTimeMillis();
                EntityResult assets = StateServer.getInstance().assets(rackid.trim(), true, StateServer.SOURCE.DEFAULT);
                List<Entity> assetList = assets != null ? assets.getResult() : null;

                if (assetList != null) {
                    Assets.assetExtensions(r.getSource(), assets);
                    int numThreads = PaasContext.getIntProperty("rack.assets.numThreads", 36);
                    ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 180000);

                    try {
                        for (Entity asset : assetList) {
                            Runnable worker = new AssetDetailsWorker(asset);
                            executor.execute(worker);
                        }
                        executor.shutdown();
                        executor.awaitTermination(100, TimeUnit.SECONDS);
                    } finally {
                        executor.shutdownNow();
                    }
                    LOG.INFO(this, "Chassis multi-threaded processing took: " + (System.currentTimeMillis() - startTime) + "ms");
                }

                r.setResult(assets);
                r.setLabel(rackid);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/chassis.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/chassis.jsp");
    }

    /**
     * Get the health status for a specific rack from the ECAM PI System.
     *
     * @param rackId  The rackid identifies the rack to get its health status from ECAM PI System WebAPI (i.e. LVS:LVS01:01-400:16:05)
     * @param output   Optional output type: json (default) | csv.
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers.
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information.
     * @return JSON object containing the rack temperature attributes reported by ECAM.
     */
    @GET
    @Path("healthstatus/{rackid}")
    @Produces("application/json")
    public Response getHealthStatus(
            @PathParam("rackid") final String rackId,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("healthStatus", rackId, uriInfo, headers, request);
        r.setLabel(rackId);

        try {
            Validate.notEmpty(rackId, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackId), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            String locationid = Validator.getRackLocation(rackId.trim());
            Validate.isTrue(EcamHealth.isEcamSite(locationid), "Rack " + rackId + " is not on an ECAM site");

            Map<EcamHealth.ATTRIBUTE, String> attributes = EcamHealth.getRackAttributes(locationid);
            Entity healthAttributes = new Entity(Entity.ECAM_SERVICE, "Rack", rackId);
            healthAttributes.set("temperatureUnits", attributes.get(EcamHealth.ATTRIBUTE.TEMPERATURE_UNITS));
            healthAttributes.set("temperatureThreshold", attributes.get(EcamHealth.ATTRIBUTE.TEMPERATURE_THRESHOLD));
            healthAttributes.set("temperatureColdAisleBottom", attributes.get(EcamHealth.ATTRIBUTE.TEMPERATURE_COLD_AISLE_BOTTOM));
            healthAttributes.set("temperatureColdAisleMiddle", attributes.get(EcamHealth.ATTRIBUTE.TEMPERATURE_COLD_AISLE_MIDDLE));
            healthAttributes.set("temperatureColdAisleTop", attributes.get(EcamHealth.ATTRIBUTE.TEMPERATURE_COLD_AISLE_TOP));

            r.setResult(new EntityResult(healthAttributes));
            r.getStatus().setStatusCode(PaasStatus.OK);
            return r.finish(output, callback, null);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error getting ECAM health status attributes for rack: " + rackId);
            return r.finish(output, callback, null, e);
        }
    }

    /**
     * Get the environmental health summary and alert counts for a specific rack from the ECAM PI System.
     * Racks that are not on an ECAM site return OK with an empty result.
     *
     * @param rackId  The rackid identifies the rack to get its health summary from ECAM PI System WebAPI (i.e. LVS:LVS01:01-400:16:05)
     * @param output   Optional output type: json (default) | csv.
     * @param callback Optional JSONP callback for the response (optional).
     * @param headers  Raw HTTP headers.
     * @param request  The HTTP servlet request.
     * @param uriInfo  URI information.
     * @return JSON object containing the rack health summary, links and alert counts reported by ECAM.
     */
    @GET
    @Path("healthsummary/{rackid}")
    @Produces("application/json")
    public Response getHealthSummary(
            @PathParam("rackid") final String rackId,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {
        EntityResponse r = new EntityResponse("healthSummary", rackId, uriInfo, headers, request);
        r.setLabel(rackId);

        try {
            Validate.notEmpty(rackId, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackId), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            String locationid = Validator.getRackLocation(rackId.trim());
            if (!EcamHealth.isEcamSite(locationid)) {
                r.setResult(new EntityResult());
                r.getStatus().setStatusCode(PaasStatus.OK);
                return r.finish(output, callback, null);
            }

            Map<EcamHealth.ATTRIBUTE, String> attributes = EcamHealth.getRackAttributes(locationid);
            Entity healthAttributes = new Entity(Entity.ECAM_SERVICE, "Rack", rackId);
            healthAttributes.set("healthSummary", attributes.get(EcamHealth.ATTRIBUTE.HEALTH_SUMMARY));
            healthAttributes.set("healthUrl", attributes.get(EcamHealth.ATTRIBUTE.HEALTH_URL));
            healthAttributes.set("healthEventsUrl", attributes.get(EcamHealth.ATTRIBUTE.HEALTH_EVENTS_URL));
            healthAttributes.set("capacityAlertCount", attributes.get(EcamHealth.ATTRIBUTE.ALERT_STATUS_CAPACITY_ALERT_COUNT));
            healthAttributes.set("temperatureAlertCount", attributes.get(EcamHealth.ATTRIBUTE.ALERT_STATUS_TEMPERATURE_ALERT_COUNT));
            healthAttributes.set("powerAlertCount", attributes.get(EcamHealth.ATTRIBUTE.ALERT_STATUS_POWER_ALERT_COUNT));

            r.setResult(new EntityResult(healthAttributes));
            r.getStatus().setStatusCode(PaasStatus.OK);
            return r.finish(output, callback, null);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Error getting ECAM health summary for rack: " + rackId);
            return r.finish(output, callback, null, e);
        }
    }

    // Worker class for processing asset details
    private class AssetDetailsWorker implements Runnable {
        private final Entity asset;

        public AssetDetailsWorker(Entity asset) {
            this.asset = asset;
        }

        @Override
        public void run() {
            try {
                Entity reservedResource = StateServer.getInstance().reservedResourceOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
                if (reservedResource != null) {
                    asset.set(StateConstants.RESERVED_RESOURCE, reservedResource.getName());
                    asset.set(StateConstants.ACCOUNT_DL, reservedResource.get(StateConstants.ACCOUNT_DL));
                    asset.set(StateConstants.ACCOUNT_LABEL, reservedResource.get(StateConstants.ACCOUNT_LABEL));
                }
                String parentTag = asset.get(StateConstants.PARENTTAG);
                String affects = MessagingUtil.format(MessagingUtil.affectsAsset(asset.getName(), false));
                asset.set(StateConstants.CHASSIS, parentTag);
                asset.set(StateConstants.AFFECTS, affects);
            } catch (Exception e) {
                LOG.ERROR(this, e, "Error processing asset: " + asset.getName());
            }
        }
    }

    /**
     * List all asset loms associated with a specific rack.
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
    @Path("loms/{rackid}")
    @Produces("application/json")
    public Response chassisLoms(
        @PathParam("rackid") final String rackid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("chassisLoms", rackid, uriInfo, headers, request);
        try {
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult assets = StateServer.getInstance().assets(rackid.trim(),
                    true, StateServer.SOURCE.DEFAULT);
                Assets.assetExtensions(r.getSource(), assets);

                /*
                 * Asset/LOM details
                 */
                if (assets.getTotalNum() > 0) {
                    int numThreads = PaasContext.getIntProperty("rack.loms.numThreads", 36);
                    ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 180000);
                    long startTime = System.currentTimeMillis();
                    try {
                        for (Entity asset : assets.getResult()) {
                            Runnable worker = new Chassis.LOMDetails(rackid, asset);
                            executor.execute(worker);
                        }
                        executor.shutdown();
                        try {
                            executor.awaitTermination(300, TimeUnit.SECONDS);
                            LOG.INFO(this, "LOMs fetching lom details took: " + (System.currentTimeMillis() - startTime) + "ms");
                        } catch (Exception ie) {
                            LOG.DEBUG(this, "Error occured while running checking asset LOMS");
                        }
                    } finally {
                        executor.shutdownNow();
                    }
                }

                r.setResult(assets);
                r.setLabel(rackid);
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/chassisloms.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/chassisloms.jsp");
    }
    public EntityResult getLomsForRack(String rackid){
    	EntityResult assets = null;
    	try {
            Validate.notEmpty(rackid, "The rackid may not be empty.");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");

            assets = StateServer.getInstance().assets(rackid.trim(),
                true, StateServer.SOURCE.DEFAULT);

            /*
             * Asset/LOM details
             */
            if (assets.getTotalNum() > 0) {
                int numThreads = PaasContext.getIntProperty("rack.loms.numThreads", 36);
                ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 180000);
                try {
                    for (Entity asset : assets.getResult()) {
                        Runnable worker = new Chassis.LOMDetails(rackid, asset);
                        executor.execute(worker);
                    }
                    executor.shutdown();
                    try {
                        executor.awaitTermination(450, TimeUnit.SECONDS);
                    } catch (Exception ie) {
                        LOG.DEBUG(this, "Error occured while running checking asset LOMS");
                    }
                } finally {
                    executor.shutdownNow();
                }
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "getLomsForRack: " + rackid);
        }
    	return assets;
    }
    
   private class LOMDetails implements Runnable {
        private final String m_rackid;
        private final Entity m_asset;

        public LOMDetails(final String rackid, final Entity asset) {
            m_rackid = rackid;
            m_asset = asset;
        }

        @Override
        public void run() {
            try {
            	String mac = m_asset.get(StateConstants.MAC);
                BMC bmc = new BMC(m_rackid, m_asset.getName(), 
                    m_asset.get(StateConstants.MANUFACTURER),
                    mac, 
                    m_asset.get(StateConstants.ETHMAC),
                    null, 
                    m_asset.get(StateConstants.BMC_IPADDRESS),
                    null);
                m_asset.set(StateConstants.LOMIP, bmc.getLOMIP());
                boolean pingable = false;
                if(StringUtils.isNotBlank(bmc.getOSPIP())){
                	pingable = NetworkUtil.ping(bmc.getOSPIP(), 1);
                	m_asset.set(StateConstants.PINGABLE, pingable+"");
                }
                
                try {
	                if(pingable) {
	                	String response = bmc.exeCommonIPMICommand("power status", 10, 1);
	    	            if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is o")){
	    	            	m_asset.set(StateConstants.IPMIABLE, "true");
	    	            }else {
	    	            	m_asset.set(StateConstants.IPMIABLE, "false");
	    	            }
	                }
                }catch(Exception ignore) {}
                
                try{
	                if(StringUtils.isNotBlank(mac)){
	                	String vlan = null;                	
		                NoSManager netdb = NoSManager.getInstance();
		                String port = netdb.getPort(mac);
		                if(StringUtils.isNotBlank(port)){
							List<String> vlans = netdb.getAllVlanByPort(port);					
							if (vlans != null && vlans.size() >0) {
								vlan = vlans.get(0);
								if(vlan!=null && vlan.contains(":")){
									vlan = vlan.substring(0, vlan.indexOf(":"));
								}
							}
		                }
		                if(StringUtils.isBlank(vlan)){
		                	Entity vlanEntity = StateServer.getInstance().getvLanFromInterface(mac, 
		                            SOURCE.DEFAULT);
		                	if(vlanEntity!=null && StringUtils.isNotBlank(vlanEntity.getName())){
		                		vlan = vlanEntity.getName();
		                		if(vlan!=null && vlan.contains(":")){
									vlan = vlan.substring(0, vlan.indexOf(":"));
								}
		                	}
		                }
						if(StringUtils.isNotBlank(vlan)){
							m_asset.set(StateConstants.LOMVLAN, vlan);
						}
	                }
                }catch(Exception ignore){}
                
                m_asset.set(StateConstants.OSP_IP, bmc.getOSPIP());
                m_asset.set(StateConstants.LOMFQDN, bmc.getLOMFQDN());

            } catch (Exception e) {
                LOG.DEBUG(this, e, "Failure finding LOM details: " + m_asset.getName());
            }
        }
    }
}

