package com.ebay.cloud.reparo.api;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;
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
import javax.ws.rs.core.Response.Status;

import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import java.net.URLDecoder;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.bm.management.BMManageConstants;
import com.ebay.cloud.reparo.bm.management.BMProvisionManager;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformRequest;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.ProvisionService;
import com.ebay.cloud.reparo.bm.management.ProvisionType;
import com.ebay.cloud.reparo.bm.management.ironic.IronicProvisonService;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.Vcenter;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.ras.RASManager;
import com.ebay.cloud.reparo.stackstash.StackStashManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.techrefresh.TechrefreshStatus;
import com.ebay.cloud.reparo.techrefresh.TechrefreshVMDao;
import com.ebay.cloud.reparo.util.CSVUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SherlockHealth;
import com.ebay.cloud.reparo.workflow.WorkflowManager;

import net.sf.json.JSONObject;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * CMS query
 */
@SwaggerDefinition(tags = @Tag(name = "Servers",
        description = "Server (OS-level) views and operations by IP/FQDN: admin status, patching, reimaging, hypervisor CPU usage, app distribution and rebalancing."))
@Api(value = "/servers", tags = "Servers")
@Path ("/servers")
public class Servers {

    /**
     * Retrieve the details of a given server.
     *
        * @param ipaddress  The IP address of the server to retrieve
     * @param rackid  The rack of the server (optional)
     * @param assetid  The asset of the server (optional)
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
    @Path("{ipaddress}")
    @Produces("application/json")
    public Response server(
        @PathParam("ipaddress") final String ipaddress,
        @QueryParam("rackid") String rackid,
        @QueryParam("assetid") String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        final EntityResponse r = new EntityResponse("server", ipaddress, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);

        ExecutorService executor = null;
        try {
            Validate.notEmpty(ipaddress, "ipaddress may not be empty");
            Validate.isTrue(Validator.isIPAddress(ipaddress), "The server is malformed (i.e. 10.3.2.1)");

            if (StateServer.getInstance().isHealthy(r)) {
                long start = System.currentTimeMillis();
                EntityResult result = loadServer(r.getSource(), rackid, assetid, ipaddress);
                final Entity nodeServer = result.getSingle();
                if (nodeServer.contains(StateConstants.RACKID)) {
                    r.setParent(nodeServer.get(StateConstants.RACKID));
                }
                if (nodeServer.contains(StateConstants.ASSETID)) {
                    r.setLabel(nodeServer.get(StateConstants.ASSETID));
                }
                final String fqdn = nodeServer.contains(StateConstants.FQDN) ?
                		nodeServer.get(StateConstants.FQDN) : nodeServer.get(StateConstants.HOSTNAME);
                r.setResult(result);

                executor = PaasContext.newFixedThreadPool(6, 10000);
                List<Future<Void>> futuresList = new ArrayList<Future<Void>>();

                if (StateServerUtil.isVM(nodeServer) &&
                    nodeServer.contains(StateConstants.RACKID) &&
                    nodeServer.contains(StateConstants.ASSETID)) {
                    //Vcenter extensions
                    Future<Void> vcenterFuture = executor.submit(new Callable<Void>() {
                        public Void call() throws Exception {
                            Servers.populateVMStats(nodeServer);
                            return null;
                        }
                    });
                    futuresList.add(vcenterFuture);
                }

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
                Future<Void> fqdnFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        Assets.fqdnExtensions(r.getSource(), nodeServer);
                        return null;
                    }
                });
                futuresList.add(fqdnFuture);

                Future<Void> pingFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        DiscoveryUtil.pingStatus(nodeServer);
                        return null;
                    }
                });
                futuresList.add(pingFuture);

                Future<Void> sherlockFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {
                        SherlockHealth sherlock = new SherlockHealth();
                        sherlock.sherlockHealthStatus(r.getSource(),
                            nodeServer, false,
                            PaasContext.getIntProperty("sherlock.time.duration", -120));
                        return null;
                    }
                });
                futuresList.add(sherlockFuture);
                
                
                
                Future<Void> techrefreshFuture = executor.submit(new Callable<Void>() {
                    public Void call() throws Exception {          
                    	 //get Tech refresh info
                        try{
                        	Entity sNodeServer=null; //StackStashManager.getInstance().getVDANodeServerByFqdn(fqdn);
                        	if (sNodeServer!=null){
                        		String tyear=sNodeServer.get("techrefresh_year");
                        		String tmonth=sNodeServer.get("techrefresh_month");
                        		String tbucket=sNodeServer.get("techrefresh_bucket");
                        		String tsubBucketScore=sNodeServer.get("techrefresh_bucket_score");
                        		String tsubBucket=sNodeServer.get("techrefresh_sub_bucket");
                        	
                        		if (!StringUtils.isEmpty(tyear) && !"0".equals(tyear)){
                        			nodeServer.set("techrefresh_year", tyear);
                        			nodeServer.set("techrefresh_month", tmonth);
                        			nodeServer.set("techrefresh_bucket", tbucket);
                        			nodeServer.set("techrefresh_bucket_score", tsubBucketScore);
                        			nodeServer.set("techrefresh_sub_bucket", tsubBucket);
                        			
                        			TechrefreshVMDao tdao=new TechrefreshVMDao();
                        			Entity vm=null;
                        			//for c3 one we can get more information in techrefresh vm table in reparo
                        			//c3 overlay delete
                        			if ("305".equals(tsubBucketScore)){
                        				vm=tdao.searchVM("fqdn=? and status<>? and migration_path=?", null, null,
                        						new String[]{fqdn,TechrefreshStatus.Status.Techrefreshed.toString(),
                        						TechrefreshStatus.TechrefreshVMPath.C3OverlayStandAlone.toString()}).getFirst();
                        				if (vm!=null){
                        					//get batch information
                        					String batchId=vm.get("batch_id");
                        					if (batchId!=null){
                        						Entity batch=tdao.searchBatch("batch_id=?", null, new String[]{batchId}).getFirst();
                        						nodeServer.set("techrefresh_date_scheduled",batch.get("next_step_date_scheduled"));
                        						if (TechrefreshStatus.BatchStatus.Scheduled.toString().equals(batch.get("cur_step"))){
                        							nodeServer.set("techrefresh_next_step", "shut down");
                        						}else{
                        							nodeServer.set("techrefresh_next_step", "delete");
                        						}
                        					}
                        				}	
                        			}
                        			//c3 overlay migrate
                        			else if("304".equals(tsubBucketScore)){
                        				vm=tdao.searchVM("fqdn=? and status<>? and migration_path=?", null, null, new String[]{fqdn,
                        						TechrefreshStatus.Status.Techrefreshed.toString(),
                        						TechrefreshStatus.TechrefreshVMPath.NovaColdMigrate.toString()}).getFirst();
                        				if (vm!=null && vm.get("date_scheduled")!=null){
                        					nodeServer.set("techrefresh_date_scheduled",vm.get("date_scheduled"));
                        					nodeServer.set("techrefresh_next_step", "migrate");
                        				}
                        			}
                        			
                        			
                        		}
                        	}
                        }catch (Exception e){
                        	LOG.ERROR(this, "error access stackstash");
                        }
                        return null;  
                    }
                });
                
                futuresList.add(techrefreshFuture);

                executor.shutdown();
                // Wait until all threads are finish
                executor.awaitTermination(300, TimeUnit.SECONDS);
                
                long end = System.currentTimeMillis();
                nodeServer.set("_serverLoadTimeTaken", ((end - start) / 1000) + " seconds");
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Asset query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/server.jsp", e);
        } finally {
            if (executor != null) {
                executor.shutdownNow();
            }
        }

        return r.finish(output, callback, "/dashboard/server.jsp");
    }

    EntityResult loadServer(final String source, final String rackid, 
        final String assetid, final String ipaddress) throws Exception {
        EntityResult result = StateServer.getInstance().nodeServer(ipaddress, 
                StateServer.SOURCE.DEFAULT);
        Validate.isTrue((result.getTotalNum() == 1),
            String.format("Node Server '%s' doesn't exist in CMS", ipaddress));
        final Entity nodeServer = result.getSingle();
        Assets.osExtensions(source, nodeServer);
        JobUtil.checkAdvisoryLocks(nodeServer);
        String rid = rackid;
        String aid = assetid;
        if (StringUtils.isBlank(aid) || "null".equals(aid)) {
            final String fqdn = nodeServer.contains(StateConstants.FQDN) ?
                nodeServer.get(StateConstants.FQDN) : nodeServer.get(StateConstants.HOSTNAME);
            EntityResult sresult = IndexManager.getInstance().find(source, fqdn, 5, false);
            if (sresult != null && sresult.getResult() != null) {
                for (Entity s : sresult.getResult()) {
                    if (IndexManager.SERVER.equals(s.getType()) ||
                        IndexManager.VM.equals(s.getType())) {
                        aid = s.get(StateConstants.ASSETID);
                        rid = s.get(StateConstants.RACKID);
                    }
                }
            }
        }

        if (!StringUtils.isBlank(rid) && !"null".equals(rid)) {
            nodeServer.set(StateConstants.RACKID, rid);
        }
        if (!StringUtils.isBlank(aid) && !"null".equals(aid)) {
            nodeServer.set(StateConstants.ASSETID, aid);
        }
        return result;
    }

    /**
     * Modify the admin status of an server
     *
        * @param ipaddress  The ip address to change the admin status
     * @param rackid  The rack of the server (optional)
     * @param assetid  The asset of the server (optional)
     * @param action  The action to take on the asset: SACHECK | BRCHECK | NORMAL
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
    @Path("adminstatus/{ipaddress}")
    @Produces("application/json")
    public Response adminstatusInstance(
        @PathParam("ipaddress") final String ipaddress,
        @QueryParam("rackid") String rackid,
        @QueryParam("assetid") String assetid,
        @QueryParam("action") String action,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("adminstatusServer", ipaddress, uriInfo, headers, request);
        r.setLabel(ipaddress);

        try {
            Validate.notEmpty(ipaddress, "ipaddress may not be empty");
            Validate.isTrue(Validator.isIPAddress(ipaddress), "The server is malformed (i.e. 10.3.2.1)");
            Validate.notEmpty(action, "action may not be empty");
            Validate.isTrue(StateServerUtil.isAdminstatus(action), "The action is not valid (i.e. SACHECK, BRCHECK or NORMAL)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) && 
                JobsManager.getInstance().isHealthy(r)) {
                EntityResult result = loadServer(r.getSource(), rackid, assetid, ipaddress);
                final Entity nodeServer = result.getSingle();
                Validate.isTrue(
                    nodeServer.contains(StateConstants.RACKID) &&
                    nodeServer.contains(StateConstants.ASSETID),
                    String.format("Server '%s' does not appear to match an ASSET or RACK", ipaddress));
                r.setParent(nodeServer.get(StateConstants.RACKID));
                r.setLabel(nodeServer.get(StateConstants.ASSETID));
                r.setResult(result);

                JobsManager.getInstance().adminStatus(r, 
                    nodeServer.get(StateConstants.ASSETID), 
                    nodeServer.get(StateConstants.RACKID), ipaddress, null,
                    action);
                return r.redirectJob(output, callback, "/dashboard/server.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Server admin status change failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/server.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/server.jsp");
    }
    
//    @GET
//    @Path("server/hvlist")
//    @Produces("application/json")
//    public Response hvlist(@Context HttpHeaders headers, @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//        final EntityResponse r = new EntityResponse("hvlist", "hvlist", uriInfo, headers, request);
//
//        final List<Entity> results = new LinkedList<Entity>();
//        EntityResult entityResult = new EntityResult();
//
//        EntityResult assetList = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server*",
//                999999, true);
//
//        if (assetList == null || assetList.getTotalNum() == 0) {
//            entityResult.setResult(results);
//            r.setResult(entityResult);
//            r.getStatus().setStatusCode(PaasStatus.OK);
//            return r.finish("json", null, null);
//        }
//
//        for (int i = 0; i < assetList.getTotalNum(); i++) {
//            String compute = assetList.getResult().get(i).get("computetype");
//            if (StateConstants.COMPUTETYPE_OPENSTRATUS.equalsIgnoreCase(compute)
//                    || StateConstants.COMPUTETYPE_HYPERVISOR.equalsIgnoreCase(compute)
//                    || StateConstants.COMPUTETYPE_ESX.equalsIgnoreCase(compute)) {
//                String assetid = assetList.getResult().get(i).get("assetid");
//                String ip = assetList.getResult().get(i).get("ip");
//                if (assetid != null && ip != null) {
//                    Entity e = new Entity("hv", null, null);
//                    e.setName(assetid);
//                    e.set("resourceId", ip);
//                    e.set("_isHypervisor", "true");
//                    results.add(e);
//                }
//            }
//        }
//
//        entityResult.setResult(results);
//        r.setResult(entityResult);
//        r.getStatus().setStatusCode(PaasStatus.OK);
//        return r.finish("json", null, null);
//
//    }
//
    /**
     * Patch a host
     *
     * @param fqdn  The host fqdn to patch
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
    @Path("patch/{fqdn}")
    @Produces("application/json")
    public Response patchServer(
        @PathParam("fqdn") final String fqdn,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("patchServer", fqdn, uriInfo, headers, request);
        r.setLabel(fqdn);

        try {
            Validate.notEmpty(fqdn, "fqdn may not be empty");
            Validate.isTrue(Validator.isFQDN(fqdn), "The server is malformed (i.e. 10.3.2.1)");
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (JobsManager.getInstance().isHealthy(r)) {
                JobsManager.getInstance().patchHost(r, fqdn, PaasContext.getBooleanProperty("salt.cmd.reboot.default.option", true), PaasContext.getProperty("salt.cmd.patch.default.option"));
                return r.redirectJob(output, callback, "/dashboard/server.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to trigger patching job: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/server.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/server.jsp");
    }
    
    /**
     * Retrieve the os profiles and redirect to reimage page.
     *
        * @param ipaddress  The IP address of the server to retrieve
     * @param rackid  The rack of the server (optional)
     * @param assetid  The asset of the server (optional)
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
    @Path("reimageview/{ipaddress}")
    @Produces("application/json")
    public Response reimageview(
        @PathParam("ipaddress") final String ipaddress,
        @QueryParam("rackid") String rackid,
        @QueryParam("assetid") String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("reimageview", ipaddress, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);

        try {
            List<Entity> list = new ArrayList<Entity>();
            Validate.notEmpty(ipaddress, "ipaddress may not be empty");
            Validate.isTrue(Validator.isIPAddress(ipaddress), "The server is malformed (i.e. 10.3.2.1)");
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            if (StateServer.getInstance().isHealthy(r)) {
                EntityResult assetDetails = StateServer.getInstance().asset(rackid, 
                    assetid, StateServer.SOURCE.DEFAULT);
                Validate.isTrue((assetDetails.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", assetid));
                Entity asset = assetDetails.getSingle();
                Assets.lomExtensions(asset);
                EntityResult result = StateServer.getInstance().nodeServer(ipaddress, 
                    StateServer.SOURCE.DEFAULT);
                Validate.isTrue((result.getTotalNum() == 1),
                        String.format("Node Server '%s' doesn't exist in CMS", ipaddress));
                Entity nodeServerEntity = result.getSingle();
                if ("VM".equalsIgnoreCase(nodeServerEntity.get(StateConstants.TYPE))) {
                    EntityResult nodeServerResult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
                        StateServer.SOURCE.DEFAULT);
                    Entity nodeServer= nodeServerResult.getFirst();
                    nodeServerEntity.set("asset_node_server_ip", nodeServer.get(StateConstants.IPADDRESS));
                }
                asset.addChild("phy_server", nodeServerEntity);
                EntityResult osProfiles = IaasManager.getInstance().osProfiles(false, true);
                Validate.isTrue((osProfiles != null), "No OS profiles could be retrieved from IAAS.");
                Validate.isTrue((osProfiles.getTotalNum() > 0), "No OS profiles found in IAAS.");
                for (Entity osProfileEntity : osProfiles.getResult()) {
                    list.add(osProfileEntity);
                }
                nodeServerEntity.addChildren("osprofiles", list);
                r.setResult(assetDetails);                
                r.getStatus().setStatusCode(PaasStatus.OK);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Reimage query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/server.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/reimage.jsp");
    }

    /**
     * Reimage the server.
     *
     * @param rackid  The rack of the server (optional)
     * @param assetid  The asset of the server (optional)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param fqdn Path parameter: fqdn
     * @param ipaddress Form parameter: appip
     * @param profileName Form parameter: profileName
     * @param raidoption Form parameter: raidoption
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("reimageserver/{fqdn}")
    @Produces("application/json")
    public Response reimageserver(
        @PathParam("fqdn") final String fqdn,
        @FormParam("appip") final String ipaddress,
        @FormParam("profileName") final String profileName,
        @FormParam("raidoption") final String raidoption,
        @QueryParam("rackid") String rackid,
        @QueryParam("assetid") String assetid,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("reimageserver", fqdn, uriInfo, headers, request);
        r.setLabel(assetid);
        r.setParent(rackid);
        try {
            Validate.notEmpty(profileName, "profileName may not be empty");
            String[] profileArray = profileName.split(" ");
            Validate.isTrue(profileArray.length == 2, "Profile doesnt have profile name and version.");
            Validate.notEmpty(rackid, "rackid may not be empty");
            Validate.notEmpty(assetid, "assetid may not be empty");
            Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
            Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
            String profile = profileArray[0].trim();
            String version = profileArray[1].trim();
            EntityResult result = StateServer.getInstance().asset(rackid,
                assetid, StateServer.SOURCE.DEFAULT);
            Validate.isTrue((result.getTotalNum() == 1),
                String.format("Asset '%s' doesn't exist in CMS", assetid));
            r.setResult(result);
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r) &&
                    IaasManager.getInstance().isHealthy(r)) {

                String adminStatus = "";
                boolean agentEnroll = false;
                String datacenter = "";
                String runsOn = null;
                EntityResult sresult = IndexManager.getInstance().find(r.getSource(),
                    "server:"+fqdn, 1, false);
                if (sresult != null && sresult.getResult() != null && sresult.getTotalNum() == 1) {
                    JobsManager.getInstance().reimageserver(r, assetid, rackid, fqdn,
                            fqdn, ipaddress, profile,
                            version, raidoption, adminStatus, agentEnroll, datacenter, runsOn);
                } else {
                    sresult = IndexManager.getInstance().find(r.getSource(), fqdn, 5, false);
                    if (sresult != null && sresult.getResult() != null) {
                        for (Entity s : sresult.getResult()) {
                            if (IndexManager.INSTANCE.equals(s.getType())) {
                                adminStatus = PaasContext.getProperty("ctx.reimage.adminstatus", "BRCHECK");
                                agentEnroll = true;
                                String instanceid = URLDecoder.decode(s.get(StateConstants.INSTANCE_ID), "UTF-8");
                                StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
                                EntityResult instanceResult = stateApp.serviceInstance(instanceid.trim());
                                Validate.isTrue((instanceResult.getTotalNum() == 1),
                                    String.format("Service instance '%s' doesn't exist in CMS", instanceid));
                                Entity instance = instanceResult.getSingle();
                                datacenter = instance.get(StateConstants.DATACENTER);
                                runsOn = instance.get(StateConstants.RUNS_ON);
                                break;
                            }
                        }
                    }
                    JobsManager.getInstance().reimageserver(r, assetid, rackid, fqdn,
                            fqdn, ipaddress, profile,
                            version, raidoption, adminStatus, agentEnroll, datacenter, runsOn);
                }

                return r.redirectJob(output, callback, "/dashboard/server.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Reimage query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/server.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/server.jsp");
    }
//
//    @POST
//    @Path("reimageserverworkflow/{fqdn}")
//    @Produces("application/json")
//    public Response reimageServerWorkflow(@PathParam("fqdn")String fqdn,
//    		@FormParam("osprofile")String osprofile,
//    		@FormParam("version")String version,
//    		@FormParam("formatType")String formatType,
//    		@FormParam("raidConfig")String raidConfig,
//    		@FormParam("fixnodelom")String fixnodelom,
//    		@QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo){
//    	EntityResponse r = new EntityResponse("reimageserveworkflow", fqdn, uriInfo, headers, request);
//    	r.setLabel(fqdn);
//    	String user = r.getUser();
//    	try {
//    		if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, null);
//            }
//    		if(StringUtils.isBlank(output)){
//    			output="json";
//    		}
//    		if(null == osprofile){
//    			osprofile = "";
//    		}
//    		if(null == version){
//    			version = "";
//    		}
//    		if(null == formatType){
//    			formatType = "";
//    		}
//    		if(null == raidConfig){
//    			raidConfig = "";
//    		}
//    		boolean fixNodeLom = false;
//    		if(null != fixnodelom){
//    			if("1".equals(fixnodelom) || "yes".equals(fixnodelom) || "true".equals(fixnodelom)){
//    				fixNodeLom = true;
//    			}else{
//    				fixNodeLom = false;
//    			}
//    		}
//
//			String assetId = "";
//			Boolean ironic = false;
//
//			long curTime = (new Date()).getTime() / 1000;
//			LOG.INFO(this, "Start to query if " + assetId + " ironic node at " + curTime);
//			try {
//				Entity asset = StateServer.getInstance().getAssetFromFQDN(fqdn);
//				assetId = asset.get("resourceId");
//				ironic = IronMan.getInstance().isIronicNode(assetId);
//			} catch (Exception e) {
//			}
//			curTime = (new Date()).getTime() / 1000;
//			LOG.INFO(this, "Finish query if " + assetId + " ironic node at " + curTime);
//
//			String workflowInputs = "{\"assetid\":\"" + assetId + "\",\"fqdn\":\"" + fqdn + "\",\"ironic\":\"" + ironic
//					+ "\",\"osprofile\":\"" + osprofile + "\",\"version\":\"" + version
//					+ "\",\"formatType\":\""+formatType+"\",\"raidConfig\":\"" + raidConfig + "\",\"target\":\"" + fqdn
//					+ "\",\"_target\":\"" + assetId
//					+ "\",\"fixnodelom\":"+fixNodeLom+"}";
//
////    		String workflowDefinitionKey = PaasContext.getProperty("reparo.reimage.workflow.name", "ReimageWorkflow");
//    		String workflowDefinitionKey = PaasContext.getProperty("reparo.reimage.workflow.hadoop.name.", "ReimageWorkflowHadoop");
////			r.setUser(WorkflowConstants.WORKFLOW_EXECUTION_ENGINE_ADMIN_USER);
////    		WorkflowManager.instance().scheduleWorkflow(r, PaasContext.getProperty("reparo.workflow.projectid.crp", "f50b5ad2170843059ccda745aedbb6d7"), workflowDefinitionKey, workflowInputs);
//    		WorkflowManager.instance().scheduleWorkflow(r, null, PaasContext.getProperty("reparo.workflow.projectid.hadoop", "862e462fd3734f40bd8b02fc90278474"), workflowDefinitionKey, workflowInputs);
//    		if(Validator.isReparoJob(r.getId())){
//    			r.setStatusMessage(PaasStatus.OK, "job scheduled");
//    		}else{
//    			r.setStatusMessage(PaasStatus.ERROR, "fail to schedule job");
//    		}
//    		r.setUser(user);
//			return r.finish(output, callback, null);
//
//		} catch (Exception e) {
//			return r.finish(output, callback, null, e);
//		}
//    }
//
//    @POST
//	@Path("ironic/{assetId}/provision")
//	@Produces("application/json")
//	public Response provisionIronicNode(@PathParam("assetId") final String assetId,
//			@QueryParam("flavorRef") String flavorRef, @QueryParam("imageProfile") final String imageProfile,
//			@QueryParam("name") String name, @QueryParam("userTanent") String userTanent,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//
//		EntityResponse r = new EntityResponse("ProvisionIronicNode", assetId, uriInfo, headers, request);
//		output = "json";
//		if (!r.hasPermission(request, true)) {
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		try {
//			ProvisionService provisionService = BMProvisionManager.getProvisionService(null, assetId);
//			Validate.isTrue(null != provisionService, "provision service is not ready");
//			DefaultPerfromRequest perfromRequest = new DefaultPerfromRequest(assetId, "provision ironic node");
//			perfromRequest.setAttribute(BMManageConstants.TENANT, userTanent);
//			perfromRequest.setAttribute(BMManageConstants.FLAVOR_NAME, flavorRef);
//			perfromRequest.setAttribute(BMManageConstants.IMAGE_PROFILE, IronicProvisonService.profileMapping.get(imageProfile));
//			perfromRequest.setAttribute(BMManageConstants.SERVER_NAME, name);
//			DefaultPerfromResponse perfromResponse = new DefaultPerfromResponse(assetId, ProvisionType.CREATE_SEVER);
//			provisionService.createServer(perfromRequest, perfromResponse);
//			if(perfromResponse.getStatus()){
//				r.setStatusMessage(PaasStatus.OK, perfromResponse.getDesc()+" completed");
//			}else{
//				r.setStatusMessage(PaasStatus.ERROR, perfromResponse.getDesc()+" failure");
//			}
//			EntityResult result = new EntityResult();
//			List<Entity> entities = new ArrayList<>();
//			Entity entity = new Entity("IronicNode", "IronicNodeInfo", assetId);
//			entity.set("assetid", assetId);
//			entity.set("provisionResult",perfromResponse.getResult().toString());
//			entities.add(entity);
//			result.setResult(entities);
//			r.setResult(result);
//			return r.finish(output, callback, "/dashboard/asset.jsp");
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Provision Ironic Node failed: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/asset.jsp", e);
//		}
//	}
//
//	@GET
//	@Path("serverstatus/{assetid}/{tenant}/{serverid}")
//	@Produces("application/json")
//	public Response serverStatus(@PathParam("assetid")String assetId,@PathParam("tenant") String tenant, @PathParam("serverid") String serverId,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("queryserverstatus", serverId, uriInfo, headers, request);
//		output = "json";
//		try {
//			ProvisionService provisionService = BMProvisionManager.getProvisionService(null, assetId);
//			Validate.isTrue(null != provisionService, "provision service is not ready");
//			DefaultPerfromRequest perfromRequest = new DefaultPerfromRequest(assetId, "query server status");
//			perfromRequest.setAttribute(BMManageConstants.ASSET_ID, assetId);
//			perfromRequest.setAttribute(BMManageConstants.SERVER_ID, serverId);
//			perfromRequest.setAttribute(BMManageConstants.TENANT, tenant);
//			DefaultPerfromResponse perfromResponse = new DefaultPerfromResponse(assetId, ProvisionType.SERVER_STATUS);
//			provisionService.serverStatus(perfromRequest, perfromResponse);
//			if(perfromResponse.getStatus()){
//				r.setStatusMessage(PaasStatus.OK, "operation successfully");
//			}else{
//				r.setStatusMessage(PaasStatus.ERROR, "operation failed");
//			}
//			EntityResult result = new EntityResult();
//			List<Entity> entities = new ArrayList<>();
//			Entity entity = new Entity("serverStatus", "serverStatus", assetId);
//			entity.set("assetid", assetId);
//			entity.set("provisionResult",perfromResponse.getResult().toString());
//			entities.add(entity);
//			result.setResult(entities);
//			r.setResult(result);
//
//		} catch (Exception e) {
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return r.finish(callback);
//	}
//
//    @GET
//    @Path("deletecompute/{fqdn}")
//    @Produces("application/json")
//    public Response deleteCompute(@PathParam("fqdn")String fqdn,@QueryParam("output") String output,@QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo){
//    	 EntityResponse r = new EntityResponse("deletecompute", fqdn, uriInfo, headers, request);
//    	 output = "json";
//    	 try {
//    		 Entity asset = StateServer.getInstance().getAssetFromFQDN(fqdn);
//			 String assetId = asset.get("resourceId");
//			 ProvisionService provisionService = BMProvisionManager.getProvisionService(null, assetId);
//			 PerformRequest pRequest = new DefaultPerfromRequest(assetId, "");
//			 pRequest.setAttribute(BMManageConstants.HOST_FQDN, fqdn);
//			 PerformResponse pResponse = new DefaultPerfromResponse(assetId, ProvisionType.DELETE_SERVER);
//			 provisionService.deleteServer(pRequest, pResponse);
//			 JSONObject result = pResponse.getResult();
//			 if(pResponse.getStatus()){
//				 r.setStatusMessage(PaasStatus.OK, "operation success");
//			 }else{
//				 r.setStatusMessage(PaasStatus.ERROR, "operation fail");
//			 }
//			 Entity resultEntity = new Entity("deletecompute", "", fqdn);
//			 resultEntity.set("result", result.toString());
//			 r.setResult(new EntityResult(resultEntity));
//		} catch (Exception e) {
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//			return r.finish(output, callback, null);
//		}
//    	return r.finish(callback);
//    }
//
//    @GET
//    @Path("deletecompute/{assetid}/{tenant}/{serverId}")
//    @Produces("application/json")
//    public Response deleteComputeByTenant(@PathParam("assetid")String assetId,@PathParam("tenant")String tenant,@PathParam("serverId")String serverId,@QueryParam("output") String output,@QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo){
//    	 EntityResponse r = new EntityResponse("deletecompute", assetId, uriInfo, headers, request);
//    	 output = "json";
//    	 try {
//
//			 ProvisionService provisionService = BMProvisionManager.getProvisionService(null, assetId);
//			 PerformRequest pRequest = new DefaultPerfromRequest(assetId, "");
//			 pRequest.setAttribute(BMManageConstants.SERVER_ID, serverId);
//			 pRequest.setAttribute(BMManageConstants.TENANT, tenant);
//			 PerformResponse pResponse = new DefaultPerfromResponse(assetId, ProvisionType.DELETE_SERVER);
//			 provisionService.deleteServer(pRequest, pResponse);
//			 JSONObject result = pResponse.getResult();
//			 if(pResponse.getStatus()){
//				 r.setStatusMessage(PaasStatus.OK, "operation success");
//			 }else{
//				 r.setStatusMessage(PaasStatus.ERROR, "operation fail");
//			 }
//			 Entity resultEntity = new Entity("deletecompute", "", assetId);
//			 resultEntity.set("result", result.toString());
//			 r.setResult(new EntityResult(resultEntity));
//		} catch (Exception e) {
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//			return r.finish(output, callback, null);
//		}
//    	return r.finish(callback);
//    }
//
//    @POST
//    @Path("validateC3Hypervisor")
//    @Produces("application/json")
//    public Response validateC3Hypervisor(@RequestBody()String requestArgs,
//                                         @QueryParam("output") String output,
//                                         @QueryParam("callback") String callback,
//                                         @Context HttpHeaders headers,
//                                         @Context HttpServletRequest request,
//                                         @Context UriInfo uriInfo) throws UnsupportedEncodingException {
//        EntityResponse r = new EntityResponse("validateC3Hypervisor", "", uriInfo, headers, request);
//        JSONObject requestInput = JacksonUtil.readValue(requestArgs,JSONObject.class);
//        if(requestInput==null){
//            r.setStatusMessage(PaasStatus.ERROR, "Request body is empty.");
//            return r.finish(output, callback, "/dashboard/index.jsp");
//        }else{
//            String assetId = requestInput.containsKey(StateConstants.ASSETID)?requestInput.getString(StateConstants.ASSETID):null;
//            if(StringUtils.isBlank(assetId)){
//                r.setStatusMessage(PaasStatus.ERROR, "assetId cannot be found in request body.");
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }else{
//                String redirectUrl = "/dashboard/index.jsp";
//                try {
//                    JobsManager.getInstance().validateC3HypervisorByPhantom(r,assetId);
//                } catch (Exception e) {
//                    r.setStatusMessage(PaasStatus.ERROR, "Error occurred when scheduling the job :"+e.getMessage());
//                    return r.finish(output, callback, "/dashboard/index.jsp");
//                }
//                if(StringUtils.isNotBlank(r.getId())){
//                    redirectUrl="/jobs/details/" + URLEncoder.encode(r.getId(), "UTF-8");
//                }
//                return r.finish(output, callback, redirectUrl);
//            }
//        }
//    }
//
    /**
     * Get the list of hypervisors with CPU usage
     * @param range    Percentage range of cpu usage (60-80)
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
    /*
    @GET
    @Path("hypervisorcpuusage/{range}")
    @Produces("application/json")
    public Response hypervisorcpuusage(
        @PathParam("range") String range,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("hypervisorcpuusage", null, uriInfo, headers, request);
        r.setFilter(range);
        try {
            Entity e = new Entity("cpuusage", null, null);
            if ("*".equalsIgnoreCase(range)) {
                EntityResult emptyResult = new EntityResult();
                List<Entity> entityList = new ArrayList<Entity>();
                emptyResult.setResult(entityList);
                r.setResult(emptyResult);
            } else {
                String[] limits = range.split("-");
                Validate.isTrue(limits.length == 2, "Unknown Range Value. Range should be in 60-80 format");
                float lowerlimit = (float)Integer.parseInt(limits[0])/(float)100;
                float higherlimit = (float)Integer.parseInt(limits[1])/(float)100;
                EntityResult result = RASManager.getInstance().getHotHypervisorList(String.valueOf(lowerlimit),
                        String.valueOf(higherlimit), -1);
                r.setResult(result);
            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Hypervisor cpu usage query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/hypervisorcpuusage.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/hypervisorcpuusage.jsp");
    }
*/

    /**
     * Get the app distribution with CPU usage
     * @param range    Percentage range of cpu usage (60-80)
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
    /*
    @GET
    @Path("appsonhothvdistribution/{range}")
    @Produces("application/json")
    public Response appsOnHotHVDistribution(
        @PathParam("range") String range,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("appsonhothvdistribution", null, uriInfo, headers, request);
        r.setFilter(range);
        try {
            Entity e = new Entity("cpuusage", null, null);
            if ("*".equalsIgnoreCase(range)) {
                EntityResult emptyResult = new EntityResult();
                List<Entity> entityList = new ArrayList<Entity>();
                emptyResult.setResult(entityList);
                r.setResult(emptyResult);
            } else {
                String[] limits = range.split("-");
                Validate.isTrue(limits.length == 2, "Unknown Range Value. Range should be in 60-80 format");
                float lowerlimit = (float)Integer.parseInt(limits[0])/(float)100;
                float higherlimit = (float)Integer.parseInt(limits[1])/(float)100;
                EntityResult result = RASManager.getInstance().getHotHypervisorList(String.valueOf(lowerlimit),
                        String.valueOf(higherlimit), -1);

                Map<String, AppDetails> appdetailsmap = new HashMap<String, AppDetails>();
    			for (Entity hypEntity: result.getResult()) {

    				String appName = hypEntity.get(StateConstants.APPSERVICE_ID);
    				if (appName == null) {
    					LOG.ERROR(this, "App name null for hypervisor: "+hypEntity.getName());
    					continue;
    				}
    				if (!appdetailsmap.containsKey(appName)) {
    					AppDetails appd = new AppDetails(appName, hypEntity.get(StateConstants.ARCHITECTURE));
    					appdetailsmap.put(hypEntity.get(StateConstants.APPSERVICE_ID), appd);
    				}

    				AppDetails appd = appdetailsmap.get(appName);

    				String dcString = null;
    		        if (hypEntity.contains(StateConstants.HOSTNAME)) {
    		        	dcString = hypEntity.get(StateConstants.HOSTNAME);
    		        } else if (hypEntity.contains(StateConstants.FQDN)) {
    		        	dcString = hypEntity.get(StateConstants.FQDN);
    		        } else if (hypEntity.contains(StateConstants.LABEL)) {
    		        	dcString = hypEntity.get(StateConstants.LABEL);
    		        }
    		        String datacenter = StateServerUtil.getFQDNTLA(dcString);

    				if (datacenter.equalsIgnoreCase("PHX")) {
    					appd.phxCount= appd.phxCount+1;
    				} else if (datacenter.equalsIgnoreCase("LVS")){
    					appd.lvsCount = appd.lvsCount+1;
    				} else {
    					appd.slcCount = appd.slcCount+1;
    				}
    			}

    			EntityResult finalResult = new EntityResult();
    			for (String app: appdetailsmap.keySet()) {
    				AppDetails appd = appdetailsmap.get(app);
    				Entity appEntity = new Entity("App distribution", "App", appd.appName);
    				appEntity.set(StateConstants.ARCHITECTURE, appd.arch);
    				appEntity.set("PHX", String.valueOf(appd.phxCount));
    				appEntity.set("SLC", String.valueOf(appd.slcCount));
    				appEntity.set("LVS", String.valueOf(appd.lvsCount));
    				 StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
    				 EntityResult siresult = stateApp.serviceInstances(appd.appName);
    			        if(siresult.getResult() == null) {
    			        	LOG.ERROR(this, "Could not fetch service instances of this app");
    			            continue;
    			        } else {
    			        	 Map<String, Integer> dataCenterHashMap = StateServerUtil.getDataCenterInfo(siresult);
    			        	 for(String dc: dataCenterHashMap.keySet()) {
    			        		 appd.totalCount += dataCenterHashMap.get(dc);
    			        	 }
			        		 if (appd.totalCount == 0) {
			        			 appd.totalCount =  -1;
    			        		 LOG.ERROR(this, "Could not fetch data centers for service instances of this app");
			        		 }
    			        }
    				int count = appd.phxCount + appd.lvsCount + appd.slcCount;
    				double percentage = ((double)count * 100)/(double)(appd.totalCount);
    				DecimalFormat df = new DecimalFormat("###.###");
    				appEntity.set("Total Hot VMs", String.valueOf(count));
    				appEntity.set("Total VMs of the pool", String.valueOf(appd.totalCount));
    				appEntity.set("% of Hot VMs", String.valueOf(df.format(percentage)));
    				finalResult.appendResult(appEntity);
    			}
    			r.setResult(finalResult);
    			DateFormat dateFormat = new SimpleDateFormat("yyyy/MM/dd HH:mm:ss");
    			Date date = new Date();
    			return Response.status(Status.fromStatusCode(PaasStatus.OK))
                .type("text/csv;charset=utf-8")
                .header("content-disposition", "attachment;filename=AppDistribution"+range+"("+dateFormat.format(date)+")"+".csv;charset=UTF-8")
                .entity(CSVUtil.toEntityCustom(r)).build();


            }
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Hypervisor cpu usage query failure: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/hypervisorcpuusage.jsp", e);
        }
        return r.finish(output, callback, "/dashboard/hypervisorcpuusage.jsp");
    }
*/
    /**
	 * Rebalance hypervisor
	 * @param maxjobs   		The number of hypervisors to be rebalanced
	 * @param input		  		Range (70-80) or list of comma separated hypervisors
	 * @param page   		Optional page to display output: /dashboard/phantom/index.jsp (default)
	 * @param output   		Optional output type: json | html (default)
	 * @param callback   	The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo
	 * @param filter Optional query parameter: filter
	 * @param request The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 * @throws Exception
	 */
    /*
	@POST
	@Path("/rebalance")
	@Produces("application/json")
	public Response rebalance(
	        @FormParam("input") String input,
	        @FormParam("maxjobs") String maxjobs,
			@QueryParam("page") String page,
			@QueryParam("filter") String filter,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws Exception
	{
		EntityResponse r = new EntityResponse("rebalanceHypervisors",
				"", uriInfo, headers, request);

		if (!r.hasPermission(request, true)) {
            return r.finish(output, callback, "/dashboard/index.jsp");
        }
		if (StringUtils.isBlank(maxjobs)) {
			maxjobs = PaasContext.getProperty("hypervisor.rebalancing.maxjobs", String.valueOf("20"));
		}

		if (!PaasContext.getBooleanProperty("hypervisor.rebalancing.enable", false)){
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
		String lowerLimit = null;
		String upperLimit = null;

		List<String> targets = new ArrayList<String>();
		try{
		    Validate.isTrue(StringUtils.isNotBlank(input), "Input cannot be null");
			int count = -1;
			if (StringUtils.isNotBlank(maxjobs)) {
				count = Integer.parseInt(maxjobs);
				if(count > Integer.parseInt(PaasContext.getProperty("hypervisor.rebalancing.maxjobs", String.valueOf("20")))){
					count = Integer.parseInt(PaasContext.getProperty("hypervisor.rebalancing.maxjobs", String.valueOf("20")));
				}
				Validate.isTrue(count > 0, "Specify a count greater than 0 or dont set a value to pick all of them");
			}
			double ll = 0.0;
			double ul = 0.0;

    		if (input.contains("-") && !input.contains("ebay.com")){
    			String[] tokens = input.split("-");
    			if (tokens.length!=2) {
    				LOG.ERROR(this, "Bad input");
    				return null;
    			} else {
    				lowerLimit = tokens[0];
    				upperLimit = tokens[1];
    				Validate.isTrue(StringUtils.isNotBlank(lowerLimit), "Specify lower threshold while " +
    				"chosing range to rebalance hypervisors");
    				ll = Double.parseDouble(lowerLimit) / 100;
    				Validate.isTrue((ll >= 0.0 && ll <= 1.0),"Not a valid lower limit");
    				if (StringUtils.isNotBlank(upperLimit)){
    					ul = Double.parseDouble(upperLimit) / 100;
    					Validate.isTrue((ul > ll && ul <= 1.0), "Not a valid upper limit");
    				} else {
    					LOG.INFO(this, "No upper limit specified will pick top "+(count>0?count:"all") +
    							" hypervisors above threshold: "+lowerLimit + " to rebalance.");
    				}
    			}
    		} else if (input.contains(",") || Validator.isFQDN(input)){

                for (String entry: input.split(",")){
                    Validate.isTrue(Validator.isFQDN(entry), "Not a valid FQDN");
                    targets.add(entry);
                }
                //Curtailing the list to max jobs
                if(targets.size() >  count){
                	targets = targets.subList(0, count);
                }
            } else {
    			LOG.INFO(this, "Bad input");
    		}


			if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {
			    JobsManager.getInstance().rebalanceHypervisors(r, ll, ul, count, targets);
			}

			return r.redirectJob(output, callback, "/dashboard/server.jsp", false);

		} catch (Exception e){
			LOG.INFO(this, "Failed in validating the request: "+e.getMessage());
			return r.finish(callback, e);
		}


	}
*/
    public static void serverExtensions(final String source, EntityResult servers) {
        if (servers != null && servers.getResult() != null) {
            for (Entity server : servers.getResult()) {
                Servers.serverExtensions(source, server);
            }
        }
    }
    
    
    public static void serverExtensionsWithPing(final String source, EntityResult servers) {
        if (servers != null && servers.getResult() != null) {
        	ExecutorService executorService = PaasContext.newFixedThreadPool(300, 3000);
            for (final Entity server : servers.getResult()) {
            	executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {						
						try {							
							String rackId = server.get("rackid");							
							String assetId = server.get("assetid");
							String lomIp = server.get("lomip");
							server.set("powerstatus","Unknown");
							if(StringUtils.isNotBlank(lomIp)) {
								boolean pingable = NetworkUtil.ping(lomIp, 1);
								server.set("lompingstatus", pingable+"");
								if(pingable) {									
									String response = BMC.exeCommonIPMICommand(lomIp, "power status", 10, 1);						        	
						            if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is on")){														
						            	server.set("powerstatus","On");
						            }else if(StringUtils.isNotBlank(response) && response.toLowerCase().contains("power is off")){
						            	server.set("powerstatus","Off");
						            }
								}
							}else {
								server.set("lompingstatus", "n/a");
							}
							String serverIp = server.get("ip");
							if(StringUtils.isNotBlank(serverIp)) {
								server.set("serverpingstatus", NetworkUtil.ping(serverIp, 1)+"");
							}else {
								server.set("serverpingstatus", "n/a");
							}
							
							String vpc = StateServer.getInstance().getVPC(assetId);
							if(StringUtils.isNotBlank(vpc)) {
								server.set("vpc",vpc);
							}else {
								server.set("vpc","Unknown");
							}
							
							String az = StateServerUtil.extractAvailabilityZone(rackId.trim());							
							if(StringUtils.isNotBlank(az)) {
								server.set("az",az);
							}else {
								server.set("az","Unknown");
							}
							
							String sql = "SELECT user as payload FROM reparo_orch.reparo_cmscleanup_recordjob where asset=?";    		
							List<PayloadRecord> r = DBAccess.query(PayloadRecord.class,sql,assetId);
							String user = "";
							try {								
								for(PayloadRecord en: r) {																		
									user = en.getPayload();
									break;
								}
							}catch(Exception ignore) {}
							server.set("submitter",user);
							
						} catch (Exception e) {
							LOG.ERROR(HeatMapUtil.class, e, "error load asset for "+server.get("assetid"));
						}	
						return null;
					}
				});
            }
            executorService.shutdown();
            try {
            	executorService.awaitTermination(10, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.DEBUG(HeatMapUtil.class, "Executor timed out");
            }
        }
    }

    public static void serverExtensions(final String source, Entity entity) {
        //JobUtil.checkAdvisoryLocks(entity);
        if (!entity.contains(StateConstants.ASSETID)) {
            return;
        }
        EntityResult sresult = IndexManager.getInstance().find(source,
            "asset:" + entity.get(StateConstants.ASSETID).toLowerCase(), 1, false);
        Racks.rackTicket(source, entity, entity.get(StateConstants.RACKID));
        if (sresult != null && sresult.getResult() != null) {
            for (Entity s : sresult.getResult()) {
                if (s.contains(StateConstants.TICKET)) {
                    entity.set(StateConstants.TICKET, s.get(StateConstants.TICKET));
                    entity.set(StateConstants.TICKETTYPE, s.get(StateConstants.TICKETTYPE));
                }
                if (s.contains(StateConstants.FAULTCODE)) {
                    entity.set(StateConstants.FAULTCODE, s.get(StateConstants.FAULTCODE));
                    entity.set(StateConstants.FAULT, s.get(StateConstants.FAULT));
                }
                entity.set(StateConstants.HEALTHSTATUS, s.get(StateConstants.HEALTHSTATUS));
                Racks.rackTicket(source, s, s.get(StateConstants.RACKID));
            }
        }
    }
    
    private static void populateVMStats(Entity nodeServer) {
    	Entity vm = new Entity(Entity.DIAGNOSTICS_SERVICE, "vm", 
            nodeServer.get(StateConstants.FQDN));
    	EntityResult result = StateServer.getInstance().asset(nodeServer.get(StateConstants.RACKID),
            nodeServer.get(StateConstants.ASSETID), StateServer.SOURCE.DEFAULT);
    	if (result != null) {
    		Entity asset = result.getSingle();
    		if (asset != null) {
    			Vcenter vcenter = new Vcenter(asset, nodeServer, 
                    nodeServer.get(StateConstants.FQDN));
    			vcenter.getVMDetails(vm);
    		}
    	}
    	nodeServer.addChild("vm", vm);
    }
    
    private class AppDetails {
		String appName;
		String arch;
		int phxCount;
		int lvsCount;
		int slcCount;
		int totalCount;
		public AppDetails(String appName, String architecture){
			this.appName = appName;
			this.arch = architecture;
			phxCount = 0;
			lvsCount = 0;
			slcCount = 0;
			totalCount = 0;
		}

		public String toString(){
			return appName+","+arch+","+phxCount+","+slcCount+","+lvsCount;
		}
	}
}

