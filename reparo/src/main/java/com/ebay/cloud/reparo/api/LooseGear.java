//package com.ebay.cloud.reparo.api;
//
//import com.ebay.cloud.reparo.api.data.Entity;
//import com.ebay.cloud.reparo.api.data.EntityResponse;
//import com.ebay.cloud.reparo.api.data.EntityResult;
//import com.ebay.cloud.reparo.api.data.PaasStatus;
//import com.ebay.cloud.reparo.diagnostics.FaultReport;
//import com.ebay.cloud.reparo.dns.ARecord;
//import com.ebay.cloud.reparo.dns.DnsClient;
//import com.ebay.cloud.reparo.dns.PtrRecord;
//import com.ebay.cloud.reparo.iaas.IaasManager;
//import com.ebay.cloud.reparo.network.NetworkManager;
//import com.ebay.cloud.reparo.stateserver.StateConstants;
//import com.ebay.cloud.reparo.stateserver.StateServer;
//import com.ebay.cloud.reparo.stateserver.Validator;
//import com.ebay.cloud.reparo.util.LOG;
//import org.apache.commons.lang.Validate;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.ws.rs.*;
//import javax.ws.rs.core.Context;
//import javax.ws.rs.core.HttpHeaders;
//import javax.ws.rs.core.Response;
//import javax.ws.rs.core.UriInfo;
//import java.util.ArrayList;
//import java.util.List;
//
//@Path("/loose")
//public class LooseGear {
//
//
//    /**
//     * Returns assetDetails based on tag , serial and asset id
//     *
//     * @param assetinfo  All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json switches and port information
//     */
//    @GET
//    @Path("assetRackSwitchInfo/{assetinfo}")
//    @Produces("application/json")
//    public Response assetRackSwitchBasedOnAssetInfo(
//            @PathParam("assetinfo") String assetinfo,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("assetDetails", assetinfo, uriInfo, headers, request);
//        // Only json result supported
//        output = "json";
//
//        try {
//            Validate.notEmpty(assetinfo, "The assetid may not be empty.");
//            if (StateServer.getInstance().isHealthy(r)) {
//                //Check for asset Serial
//                EntityResult result = null;
//
//                try {
//                    result = StateServer.getInstance().getAssetFromSerial(assetinfo,StateServer.SOURCE.DEFAULT);
//                }catch (Exception e) {
//                    LOG.ERROR(this, e, "Asset Not found Serial : " + assetinfo);
//                }
//
//
//                if (result == null || result.getTotalNum() > 1) {
//                  //check for tag
//                    LOG.INFO(this, "Asset FROM TAG  " + assetinfo);
//                    try {
//                        result = StateServer.getInstance().getAssetFromTag(assetinfo,StateServer.SOURCE.DEFAULT);
//                    }catch (Exception e) {
//                        LOG.ERROR(this, e, "Asset Not found tag : " + assetinfo);
//                    }
//                 }
//                if (result == null || result.getTotalNum() > 1) {
//                    LOG.INFO(this, "Asset FROM ID  " + assetinfo);
//                    //check for ID
//                    try {
//                        result = StateServer.getInstance().getAssetFromId(assetinfo,StateServer.SOURCE.DEFAULT);
//                    }catch (Exception e) {
//                        LOG.ERROR(this, e, "Asset Not found ID : " + assetinfo);
//                    }
//
//                 }
//                final Entity asset = result.getSingle();
//
//                if(asset != null) {
//
//                    LOG.INFO(this, "Asset Received  " + asset.getName());
//                    String assetid = asset.getName();
//                    String racklocation = asset.contains(StateConstants.LOCATIONCODE) ? asset.get(StateConstants.LOCATIONCODE) : "";
//
//                    EntityResult rackResults = StateServer.getInstance().getRackFromLocation(racklocation, StateServer.SOURCE.DEFAULT);
//
//                    Entity rack = rackResults.getSingle();
//                    String rackid = rack.getName();
//
//                    EntityResult assets = StateServer.getInstance().assets(rackid,
//                            false, StateServer.SOURCE.DEFAULT);
//
//                    EntityResult switchesResult = NetworkManager.getInstance().getRackSwitchDetails(rack, assets);
//                    if (switchesResult != null && switchesResult.getTotalNum() > 0) {
//                        rack.addChildren("switches", switchesResult.getResult());
//                    }
//                    EntityResult interfacesResult = NetworkManager.getInstance().getRackInterfaceDetails(assets);
//                    if (interfacesResult != null && interfacesResult.getTotalNum() > 0) {
//                        rack.addChildren("interfaces", interfacesResult.getResult());
//                    }
//
//                    rack.addChild("ASSETS", asset);
//                    r.setLabel(assetid);
//
//                    r.setResult(rackResults);
//                    r.getStatus().setStatusCode(PaasStatus.OK);
//
//
//                }
//          }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//
//    /**
//     * Returns Rack Switches details Asset, NodeDeviceIP, hostname, Bubble, BridgeGroup, Vlan, Subnet, DHCP Scope and
//     * Port details Asset, Port, Vlan, Subnet
//     *
//     * @param host     All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json switches and port information
//     */
//    @GET
//    @Path("hostinfo/{host}")
//    @Produces("application/json")
//    public Response host(
//            @PathParam("host") String host,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("hostinfo", host, uriInfo, headers, request);
//      // Only json result supported
//        output = "json";
//
//        try {
//            Validate.notEmpty(host, "The host may not be empty.");
//            if (StateServer.getInstance().isHealthy(r)) {
//
//
//                Entity resultAsset = StateServer.getInstance().getAssetFromFQDN(host);
//
//                LOG.INFO(this, "ASSET FROM FQDN  " + resultAsset.getChildrenKeys());
//
//                String assetID = resultAsset.get("resourceId");
//
//                LOG.INFO(this, "Asset FROM FQDN  " + assetID);
//
//
//                String rackid = StateServer.getInstance().getRack(assetID, StateServer.SOURCE.DEFAULT);
//
//                LOG.INFO(this, "Rack FROM Asset  " + rackid);
//
//                EntityResult result = StateServer.getInstance().rack(rackid, false,
//                        StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Rack '%s' doesn't exist in CMS", rackid));
//                final Entity rack = result.getSingle();
//                EntityResult assets = StateServer.getInstance().assets(rackid,
//                        false, StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() > 0),
//                        String.format("No Asset found for rack '%s' in CMS", rackid));
//                r.setResult(result);
//                EntityResult switchesResult = NetworkManager.getInstance().getRackSwitchDetails(rack, assets);
//                if (switchesResult != null && switchesResult.getTotalNum() > 0) {
//                    rack.addChildren("switches", switchesResult.getResult());
//                }
//                EntityResult interfacesResult = NetworkManager.getInstance().getRackInterfaceDetails(assets);
//                if (interfacesResult != null && interfacesResult.getTotalNum() > 0) {
//                    rack.addChildren("interfaces", interfacesResult.getResult());
//                }
//
//                r.setResult(result);
//                r.setLabel(rackid);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//
//
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//
//    /**
//     * Returns Rack Switches details Asset, NodeDeviceIP, hostname, Bubble, BridgeGroup, Vlan, Subnet, DHCP Scope and
//     * Port details Asset, Port, Vlan, Subnet
//     *
//     * @param assetid  All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json switches and port information
//     */
//    @GET
//    @Path("portdetails/{assetid}")
//    @Produces("application/json")
//    public Response portdetails(
//            @PathParam("assetid") String assetid,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("portdetails", assetid, uriInfo, headers, request);
//
//        // Only json result supported
//        output = "json";
//
//        try {
//            Validate.notEmpty(assetid, "The assetid may not be empty.");
//            if (StateServer.getInstance().isHealthy(r)) {
//                EntityResult result = StateServer.getInstance().getNetworkPortsofAsset(assetid);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Asset '%s' doesn't exist in CMS", assetid));
//
//                r.setResult(result);
//                r.setLabel(assetid);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//    /**
//     * Returns  Provisionable subnet for an vlan
//     *
//     * @param assetid  All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json switches and port information
//     */
//    @GET
//    @Path("assetsubnetinfo/{assetid}")
//    @Produces("application/json")
//    public Response getSubnetForAsset(
//            @PathParam("assetid") String assetid,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("getSubnetForAsset", assetid, uriInfo, headers, request);
//
//        // Only json result supported
//        output = "json";
//
//        try {
//            Validate.notEmpty(assetid, "The assetid may not be empty.");
//            if (StateServer.getInstance().isHealthy(r)) {
//                List<Entity> result = StateServer.getInstance().subnetsByAsset(assetid, StateServer.SOURCE.DEFAULT);
//                EntityResult entityResult = new EntityResult();
//                entityResult.setResult(result);
//                r.setResult(entityResult);
//                r.setLabel(assetid);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//
//    @GET
//    @Path("validate/{rackid}/{assetid}")
//    @Produces("application/json")
//    public Response networkConfigValidate(
//            @PathParam("rackid") final String rackid,
//            @PathParam("assetid") final String id,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("networkConfigValidate", id, uriInfo, headers, request);
//        r.setLabel(id);
//        r.setParent(rackid);
//
//        try {
//            Validate.notEmpty(rackid, "rackid may not be empty");
//            Validate.notEmpty(id, "assetid may not be empty");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//            Validate.isTrue(Validator.isAsset(id), "The asset is malformed (i.e. ASSET00225250)");
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                EntityResult result = StateServer.getInstance().asset(rackid, id,
//                        StateServer.SOURCE.DEFAULT);
//                r.setResult(result);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Asset '%s' doesn't exist in CMS", id));
//                Entity asset = result.getSingle();
//                result = StateServer.getInstance().rack(rackid,
//                        false, StateServer.SOURCE.DEFAULT);
//                Entity rack = result.getSingle();
//                Assets.assetExtensions(r.getSource(), asset);
//                FaultReport faultReport = new FaultReport(rack, asset,
//                        null, 0, false, false, false);
//                Entity networkConfig = faultReport.compareNetworkInfo();
//                asset.addChild("networkConfig", networkConfig);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/asset.jsp", e);
//        }
//
//        return r.finish(output, callback, null);
//    }
//
//    /**
//     * Returns  Provisionable subnet for an vlan
//     *
//     * @param vlan     All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json switches and port information
//     */
//    @GET
//    @Path("vlan/subnetinfo/{vlan}")
//    @Produces("application/json")
//    public Response getProvisionalbleSubnetFromVlan(
//            @PathParam("vlan") String vlan,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("getProvisionalbleSubnetFromVlan", vlan, uriInfo, headers, request);
//
//        // Only json result supported
//        output = "json";
//
//        try {
//            Validate.notEmpty(vlan, "The vlan may not be empty.");
//            if (StateServer.getInstance().isHealthy(r)) {
//                Entity result = StateServer.getInstance().getProvisionableSubnetfromVlan(vlan, StateServer.SOURCE.DEFAULT);
//                EntityResult entityResult = new EntityResult();
//                entityResult.setResult(result);
//                r.setResult(entityResult);
//                r.setLabel(vlan);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//    /**
//     * Returns Rack Switches details Asset, NodeDeviceIP, hostname, Bubble, BridgeGroup, Vlan, Subnet, DHCP Scope and
//     * Port details Asset, Port, Vlan, Subnet
//     *
//     * @param vlanid   All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json switches and port information
//     */
//    @GET
//    @Path("vlans/{vlanid}")
//    @Produces("application/json")
//    public Response vlan(
//            @PathParam("vlanid") String vlanid,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("vlans", vlanid, uriInfo, headers, request);
//
//        // Only json result supported
//        output = "json";
//
//        try {
//            Validate.notEmpty(vlanid, "The vlan may not be empty.");
//            if (StateServer.getInstance().isHealthy(r)) {
//                List<Entity> result = StateServer.getInstance().getAllSubnetsFromvLan(vlanid, StateServer.SOURCE.DEFAULT);
//                EntityResult entityResult = new EntityResult();
//                entityResult.setResult(result);
//
//                r.setResult(entityResult);
//                r.setLabel(vlanid);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//
//    /**
//     * Returns Rack Switches details Asset, NodeDeviceIP, hostname, Bubble, BridgeGroup, Vlan, Subnet, DHCP Scope and
//     * Interfaces details Asset, Interface, Port, Vlan, Subnet
//     *
//     * @param rackid
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return the json status object
//     * @response.representation.200.mediaType application/json
//     */
//    @GET
//    @Path("networkdetails/{rackid}")
//    @Produces("application/json")
//    public Response assets(
//            @PathParam("rackid") String rackid,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//
//        // Only json result supported
//        output = "json";
//        EntityResponse r = new EntityResponse("networkdetails", rackid, uriInfo, headers, request);
//        try {
//            Validate.notEmpty(rackid, "The rackid may not be empty.");
//            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//
//            if (StateServer.getInstance().isHealthy(r)) {
//                EntityResult result = StateServer.getInstance().rack(rackid, false,
//                        StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() == 1),
//                        String.format("Rack '%s' doesn't exist in CMS", rackid));
//                final Entity rack = result.getSingle();
//                EntityResult assets = StateServer.getInstance().assets(rackid,
//                        false, StateServer.SOURCE.DEFAULT);
//                Validate.isTrue((result.getTotalNum() > 0),
//                        String.format("No Asset found for rack '%s' in CMS", rackid));
//                r.setResult(result);
//                EntityResult switchesResult = NetworkManager.getInstance().getRackSwitchDetails(rack, assets);
//                if (switchesResult != null && switchesResult.getTotalNum() > 0) {
//                    rack.addChildren("switches", switchesResult.getResult());
//                }
//                EntityResult interfacesResult = NetworkManager.getInstance().getRackInterfaceDetails(assets);
//                if (interfacesResult != null && interfacesResult.getTotalNum() > 0) {
//                    rack.addChildren("interfaces", interfacesResult.getResult());
//                }
//
//                r.setResult(result);
//                r.setLabel(rackid);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//        //return r.finish(callback);
//    }
//
//
//   /**
//     * Returns racks and dns record info
//     *
//     * @param ip       All port related information
//     * @param output   Optional output type: json | html (default)
//     * @param callback The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @return json ip and host information
//     */
//    @GET
//    @Path("dns/{ip}/{host}")
//    @Produces("application/json")
//    public Response dnsCheck(
//            @PathParam("ip") String ip,
//            @PathParam("host") String host,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("dnsCheck", ip, uriInfo, headers, request);
//        // Only json result supported
//        output = "json";
//        List<Entity> elist = new ArrayList<Entity>();
//        try {
//            Validate.notEmpty(ip, "The IP may not be empty.");
//            Entity dnsDetails = new Entity("DNS", "dnscheck", ip);
//            PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
//
//            if (nlARec != null) {
//                if (nlARec.getFullyQualifiedName() != null) {
//                    dnsDetails.set("reverse", "yes");
//                    dnsDetails.set("PTRRecord", nlARec.getZoneName());
//                }
//
//            }else {
//                dnsDetails.set("reverse", "no");
//
//            }
//            ARecord aRecord = DnsClient.getInstance().getForwardDnsRecord(host);
//            if (aRecord != null) {
//
//                if (aRecord.getIpAddresses() != null) {
//                    dnsDetails.set("forward", "yes");
//                    dnsDetails.set("ARecord", aRecord.getZoneName());
//
//                }
//
//            } else {
//                dnsDetails.set("forward", "no");
//
//            }
//            elist.add(dnsDetails);
//            EntityResult entityResult = new EntityResult();
//            entityResult.setResult(elist);
//            r.setResult(entityResult);
//            r.setLabel(ip);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//    /**
//     * Retrieve the blessed os profiles .
//     *
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @QueryParam("output") String output,
//     * @QueryParam("callback") String callback,
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("imaging/profiles")
//    @Produces("application/json")
//    public Response getOSProfileInfo(
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("profiles", "OSProfile", uriInfo, headers, request);
//        r.setLabel("OSProfile");
//        r.setParent("OSProfile");
//        try {
//            EntityResult osProfiles = IaasManager.getInstance().osProfiles(false, true);
//            r.setResult(osProfiles);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "getOSProfileInfo query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//
//    /**
//     * Retrieve the devices information by  bubble id .
//     * @param bubbleid       All port related information
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @QueryParam("output") String output,
//     * @QueryParam("callback") String callback,
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("devices/{bubbleid}")
//    @Produces("application/json")
//    public Response getDevicesByBubble(
//            @PathParam("bubbleid") String bubbleid,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        EntityResponse r = new EntityResponse("devices", bubbleid, uriInfo, headers, request);
//         r.setParent("devices");
//        try {
//            if (StateServer.getInstance().isHealthy(r)) {
//
//                List<Entity> result = StateServer.getInstance().devicesInfoByBubble(bubbleid, StateServer.SOURCE.DEFAULT);
//                EntityResult entityResult = new EntityResult();
//                entityResult.setResult(result);
//
//                r.setResult(entityResult);
//                r.setLabel(bubbleid);
//                r.getStatus().setStatusCode(PaasStatus.OK);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "getDevicesByBubble query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, null);
//        }
//        return r.finish(output, callback, null);
//    }
//
//}
