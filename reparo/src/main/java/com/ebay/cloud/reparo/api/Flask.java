package com.ebay.cloud.reparo.api;

import java.util.Arrays;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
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

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.codehaus.jettison.json.JSONArray;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessAccountService;
import com.ebay.cloud.reparo.bm.management.tess.TessCreateMaintenanceObjectRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest.ADB_ENV;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbStatusRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMaintenanceObjectRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetSecretRequest;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonObject;

import net.sf.json.JSONObject;

/**
 * Flask APIs
 */
@Path ("/flask")
public class Flask {

    /**
     * Execute a flask script against the node or assets.
     *
     * @param targets The rack or assets to execute against.
     * @param type  The command type: local | remote
     * @param command  The script command to execute
     * @param args  The script command arguments (optional)
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param useSalt Form parameter: useSalt
     * @param pxe Form parameter: forcepxe
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("script")
    @Produces("application/json")
    public Response flaskScript(
        @FormParam("targets") final String targets,
        @FormParam("type") final String type,
        @FormParam("command") final String command,
        @FormParam("args") final String args,
        @FormParam("useSalt") Boolean useSalt,
        @FormParam("forcepxe") final String pxe,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("flaskScript", command, uriInfo, headers, request);

        try {
            boolean forcePxe = false;
            Validate.notEmpty(targets, "targets may not be empty");
            Validate.notEmpty(type, "command type may not be empty");
            Validate.notEmpty(command, "script command may not be empty");
            Validate.isTrue("local".equals(type) || "remote".equals(type) || "git".equals(type) || "wget".equals(type),
                "Command type must be local or remote.");

            if(pxe != null && "true".equals(pxe)) {
                forcePxe = true;
            }
            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            for (String target : targets.split("[\\s,]+")) {
                Validate.isTrue(Validator.isRack(target) || Validator.isAsset(target), "The target is not a rack or asset: " + target);
            }

            if(useSalt==null){
                useSalt=false;
            }

            if (StateServer.getInstance().isHealthy(r) &&
                JobsManager.getInstance().isHealthy(r)) {
                JobsManager.getInstance().flaskScript(r, targets, type, command, args, forcePxe, useSalt);
                return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Flask execution failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/index.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/index.jsp");
    }
    
    
    /**
     * Execute cms cleanup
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
    @Path("cmscleanupexecute")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response cmsCleanupExecution(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("cmsCleanupExecute", 
                null, uriInfo, headers, request);
        try {
        	ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String type = inputs.get("type").asText();
            //String entity = inputs.get("entity").asText();
            String nodes = inputs.get("inputs").asText();
            String userid = inputs.get("userid").asText();
            //String resourceId = inputs.get("resourceId").asText();
            
            List<String> acl = CMSCleanupDao.getCleanupAcl();
            if(!acl.contains(userid)) {
            	throw(new Exception("no privilege to execute"));
            }
            
            Validate.notEmpty(userid, "user id may not be empty");
            //Validate.notEmpty(entity, "entity may not be empty");
            Validate.notEmpty(type, "action type may not be empty");
            String message = "RESPONSE: \n";
            if(StringUtils.equalsIgnoreCase(type, "Add")) {
            	Validate.notEmpty(nodes, "ip list may not be empty");
                for(String node : nodes.split("[\\r\\n,]+")){
                	try {
                		node = node.trim();
    	            	String ip = null;
    	            	if (Validator.isAsset(node)) {
    	            		EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(node, StateServer.SOURCE.DEFAULT);
    	            		Entity nodeServer = noderesult.getFirst();
    	            		if (nodeServer != null) {
    	            			ip = nodeServer.get(StateConstants.IPADDRESS);
    	            		}
    	            	} else if(Validator.isIPAddress(node)) {
    	            		ip = node;
    	            	}else {
    	            		ip = StateServer.getInstance().getDnsIPFromFQDN(node);
    	            	}
    	            	
    	            	if(StringUtils.isNotBlank(ip) && Validator.isIPAddress(ip)) {
    	            		try {
    	            			int updated = DBAccess.update("insert into reparo_cmscleanup_ip_add (ip_address,user_id) values ('"+ip+"','"+userid+"') ON DUPLICATE KEY UPDATE create_date=now()");
    	            			if(updated>0) {
    	            				message += (node+" inserted successfully.\n");
    	            			}else {
    	            				message += (node+" insertion failed.\n");
    	            			}
    	            		} catch (Exception e) {
    	            			LOG.ERROR(IPMIStatusAccess.class, "insert reparo_cmscleanup_ip_add error, "+e.getMessage());
    	            			message += (node + " insertion failed with error "+e.getMessage()+"\n");
    	            		}
    	            	}else {
    	            		message += (node+" insertion failed. no IP available.\n");
    	            	}
                	}catch(Exception e) {
                		message += (node + " insertion failed with error "+e.getMessage()+"\n");
                	}
                	
                }
            }else {
            	List<String> addedIPList = CMSCleanupDao.getAddedIPByUser(userid);
				if(addedIPList!=null && addedIPList.size()>0) {
					for(String ip: addedIPList) {
						message += (ip+"\n");
					}
				}else {
					message = "none";
				}
            }


           
            
            r.getStatus().setPureMessage(message);

//          CMSClientContext context = new CMSClientContext();
//			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
//			context.setUser(r.getUser());
//			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
//			
//            if(StringUtils.equalsIgnoreCase(type, "Get")) {
//    			String result = cmsClient.getEntity(entity, resourceId, context);
//				r.getStatus().setMessage(result);
//            }else if(StringUtils.equalsIgnoreCase(type, "Delete")) {
//    			String result = cmsClient.deleteAndBackupEntity(entity, resourceId, context);
//				r.getStatus().setMessage(result);
//            }else if(StringUtils.equalsIgnoreCase(type, "Restore")) {
//    			String result = cmsClient.restoreEntity(entity, resourceId, context);
//				r.getStatus().setMessage(result);
//            }else {
//            	throw(new Exception("action type is not valid"));
//            }
			r.getStatus().setStatusCode(PaasStatus.OK);	
			
        } catch (Exception e) {
            LOG.ERROR(this, e, "cms cleanup execution failed: " + uriInfo.getPath());
            return r.finish(callback, e);
        }

        return r.finish(callback);
    }
    
    
    
    
    /**
     * Execute tess api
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
    @Path("tessapiexecute")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response tessAPIExecution(
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("tessAPIExecution", 
                null, uriInfo, headers, request);
        try {
        	ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String type = inputs.get("type").asText();
            String payload = inputs.get("payload").asText();
            Validate.notEmpty(payload, "payload may not be empty");
            Validate.notEmpty(type, "command type may not be empty");

            if (!r.hasPermission(request, false)) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if(StringUtils.equalsIgnoreCase(type, "TessGetPod")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String assetid = o.getString("assetid");
            	if(!Validator.isAsset(assetid)) {
            		throw(new Exception("assetid is not valid"));
            	}
	            TessGetPodRequest req = new TessGetPodRequest(assetid);
	            GetPodPerfromResponse resp = (GetPodPerfromResponse)req.perform();
				JsonObject res = resp.getGsonResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetMetadata")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String assetid = o.getString("assetid");
            	if(!Validator.isAsset(assetid)) {
            		throw(new Exception("assetid is not valid"));
            	}
            	TessGetMetadataRequest req = new TessGetMetadataRequest(assetid);
				PerformResponse resp = req.perform();
				JSONObject res = resp.getResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetScheduledMaintenance")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String az = o.getString("az");
            	if(StringUtils.isBlank(az)) {
            		az = null;
            	}
            	String objName = o.getString("id");
            	if(StringUtils.isBlank(objName)) {
            		objName = null;
            	}
            	TessGetMaintenanceObjectRequest req = new TessGetMaintenanceObjectRequest(az, objName);
				PerformResponse resp = req.perform();
				JSONObject res = resp.getResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetAdbList")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String env = o.getString("env");
            	Validate.notEmpty(env, "env may not be empty");
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");
            	ADB_ENV adbEnv = TessGetAdbListRequest.ADB_ENV.valueOf(env);
            	TessGetAdbListRequest req = new TessGetAdbListRequest(adbEnv, namespace);
				PerformResponse resp = req.perform();
				JSONObject res = resp.getResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetAdbStatus")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String env = o.getString("env");
            	Validate.notEmpty(env, "env may not be empty");
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");
            	ADB_ENV adbEnv = TessGetAdbListRequest.ADB_ENV.valueOf(env);
            	String id = o.getString("id");
            	Validate.notEmpty(id, "id may not be empty");
            	TessGetAdbStatusRequest req = new TessGetAdbStatusRequest(adbEnv, namespace, id);
				PerformResponse resp = req.perform();
				JSONObject res = resp.getResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetSecret")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");            	
            	String id = o.getString("secretid");
            	Validate.notEmpty(id, "secret id may not be empty");
            	TessGetSecretRequest req = new TessGetSecretRequest(namespace, id);
				PerformResponse resp = req.perform();
				JSONObject res = resp.getResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetAccount")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");
            	String account = TessAccountService.getAccountByNamespace(namespace);
            	r.setFilter(account);
            	//r.getStatus().setMessage(account);
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetGroup")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String account = o.getString("account");
            	Validate.notEmpty(account, "account may not be empty");
            	String group = TessAccountService.getGroupByAccount(account);
            	r.setFilter(group);
            	//r.getStatus().setMessage(group);
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetPDB")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");
            	String clusterId = o.getString("clusterid");
            	Validate.notEmpty(clusterId, "clusterid may not be empty");
            	String pdb = TessAccountService.getPDBByClusterAndNamespace(clusterId, namespace);
            	r.setFilter(pdb);
            	//r.getStatus().setMessage(pdb);
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetHealthMonitor")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");
            	String clusterId = o.getString("clusterid");
            	Validate.notEmpty(clusterId, "clusterid may not be empty");
            	String monitor = TessAccountService.getHealthMonitorsByClusterAndNamespace(clusterId, namespace);
            	r.setFilter(monitor);
            	//r.getStatus().setMessage(monitor);
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetPodsByClusterNs")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String namespace = o.getString("namespace");
            	Validate.notEmpty(namespace, "namespace may not be empty");
            	String clusterId = o.getString("clusterid");
            	Validate.notEmpty(clusterId, "clusterid may not be empty");
                com.google.gson.JsonArray pods = TessAccountService.getPodsByClusterAndNamespace(clusterId, namespace);
            	r.setFilter(pods.toString());
            	//r.getStatus().setMessage(pods.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessGetMembers")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String group = o.getString("group");
            	Validate.notEmpty(group, "group may not be empty");
            	String[] members = TessAccountService.getMembersByGroup(group);
            	JSONArray mJSONArray = new JSONArray(Arrays.asList(members));
            	r.setFilter(mJSONArray.toString());
            	//r.getStatus().setMessage(mJSONArray.toString());
            }else if(StringUtils.equalsIgnoreCase(type, "TessSetScheduledMaintenance")) {
            	org.codehaus.jettison.json.JSONObject o = new org.codehaus.jettison.json.JSONObject(payload);
            	String az = o.getString("az");
            	Validate.notEmpty(az, "az may not be empty");
            	String pl = o.getString("payload");
            	Validate.notEmpty(pl, "payload may not be empty");
            	TessCreateMaintenanceObjectRequest req = new TessCreateMaintenanceObjectRequest(az, pl);
    			PerformResponse resp = req.perform();
				JSONObject res = resp.getResult();
				r.setFilter(res.toString());
				//r.getStatus().setMessage(res.toString());
            }else {
            	throw(new Exception("function type is not valid"));
            }
            

            		
			r.getStatus().setStatusCode(PaasStatus.OK);	
			
        } catch (Exception e) {
            LOG.ERROR(this, e, "tess api execution failed: " + uriInfo.getPath());
            return r.finish(callback, e);
        }

        return r.finish(callback);
    }

//    /**
//     * Execute a burn-in test against the node or assets.
//     *
//     * @param target The rack or assets to execute against.
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("burnin")
//    @Produces("application/json")
//    public Response burnin(
//            @QueryParam("target") final String target,
//            @QueryParam("dryRun") final boolean dryRun,
//            @QueryParam("type") final String type,
//            @QueryParam("coverage") int coverage,
//            @QueryParam("duration") int duration,
//            @QueryParam("useWhitelist") boolean useWhitelist,
//            @QueryParam("forceRun") boolean forceRun,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//
//        PaasResponse r = new PaasResponse("burnin", target, uriInfo, headers, request);
//
//        try {
//            Validate.notNull(target, "target may not be empty");
//            if(coverage < 1 || coverage > 99) {
//                coverage = PaasContext.getIntProperty("job.burnin.coverage.default", 33);
//            }
//
//            if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            if (!dryRun) {
//                Validate.isTrue(Validator.isAsset(target), "The target is not an asset: " + target);
//            }
//
//            if (StateServer.getInstance().isHealthy(r) &&
//                    JobsManager.getInstance().isHealthy(r)) {
//                JobsManager.getInstance().burnin(r, target, dryRun, type, coverage, duration, useWhitelist, forceRun, false);
//                return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Burnin execution failed: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/index.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/index.jsp");
//    }
    
    /**
     * Execute a burn-in test against the node or assets.
     *
     * @param target The rack or assets to execute against.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request
     * @param uriInfo
     * @param assetid Path parameter: assetid
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @GET
    @Path("burnintest/{assetid}")
    @Produces("application/json")
    public Response burninTest(
            @PathParam("assetid") final String assetid,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("burnin", assetid, uriInfo, headers, request);

        try {
            Validate.notNull(assetid, "target may not be empty");

            if (!(r.hasPermission(request, false) && r.hasPermissionBurnin(request))) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {
                String type = PaasContext.getProperty("reparo.lcm.repaired_check.burnin.type", "remote");
                
                Integer coverage = (Integer)DomainConfigManager.getInstance().findDomainConfigValue(assetid, DomainConfigConstants.BURNIN_DISK_HEALTHYASSET_COVERAGE);
                if(coverage == null) {
                    coverage = PaasContext.getIntProperty("job.burnin.coverage.default", 60);
                }
                
                Integer duration = (Integer)DomainConfigManager.getInstance().findDomainConfigValue(assetid, DomainConfigConstants.BURNIN_DISK_HEALTHYASSET_DURATION);
                if(duration == null) {
                    duration = PaasContext.getIntProperty("job.burnin.delay", 86400);
                }
                
                LOG.INFO(this, "Schedule burn in job with duration " + duration + " coverage " + coverage);
                JobsManager.getInstance().burnin(r, assetid, false, type, coverage, duration, false, true, true);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Burnin execution failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/index.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/index.jsp");
    }
    
    
    /**
     * Execute a hwvalidation test against the node or assets.
     *
     * @param target The rack or assets to execute against.
     * @param output   Optional output type: json | html (default)
     * @param callback   The JSON callback method to be returned with the response object (optional)
     * @param headers
     * @param request
     * @param uriInfo
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */    
        
//    @GET
//    @Path("hwvalidation/{assetid}")
//    @Produces("application/json")
//    public Response hwvalidation(
//    		@PathParam("assetid") final String assetid,
//            @QueryParam("type") final String type,
//            @QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) {
//
//        PaasResponse r = new PaasResponse("hwvalidation", assetid, uriInfo, headers,request);
//
//        try {
//            Validate.notNull(assetid, "target may not be empty");
//
//            if (!r.hasPermission(request, false)) {
//                return r.finish(output, callback, "/dashboard/index.jsp");
//            }
//
//            if (StateServer.getInstance().isHealthy(r) &&
//                    JobsManager.getInstance().isHealthy(r)) {
//                JobsManager.getInstance().hwvalidation(r, assetid, type, false, false, true, false, "false", null, null);
//                return r.redirectJob(output, callback, "/dashboard/index.jsp", false);
//            }
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "hw validation execution failed: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/index.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/index.jsp");
//    }
    
    /**
     * Execute hwvalidation for end user by asset
     *
     * @param assetid Path parameter: assetid
     * @param type Optional query parameter: type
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
    @Path("hwvalidationforenduser/{assetid}")
    @Produces("application/json")
    public Response hwvalidationforenduser(
            @PathParam("assetid") final String assetid,           
            @QueryParam("type") final String type,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("hwvalidation", assetid, uriInfo, headers,request);

        try {
            Validate.notNull(assetid, "target may not be empty");
            
            if (!(r.hasPermission(request, false))) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {
                LOG.INFO(this, "Schedule hw validation test for asset " + assetid + " for end user");
                JobsManager.getInstance().hwvalidation(r, assetid, type, true, false, true, false, "false", null, null);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "hw validation execution failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/index.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/index.jsp");
    }
    
    /**
     * Execute hwvalidationextended by asset
     *
     * @param assetid Path parameter: assetid
     * @param type Optional query parameter: type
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
    @Path("hwvalidationextended/{assetid}")
    @Produces("application/json")
    public Response hwvalidationextended(
            @PathParam("assetid") final String assetid,           
            @QueryParam("type") final String type,
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("hwvalidation", assetid, uriInfo, headers,request);

        try {
            Validate.notNull(assetid, "target may not be empty");
            
            if (!(r.hasPermission(request, false) && r.hasPermissionBurnin(request))) {
                return r.finish(output, callback, "/dashboard/index.jsp");
            }

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {
                LOG.INFO(this, "Schedule hw validation test extended for asset " + assetid + " for end user");
                JobsManager.getInstance().hwvalidation(r, assetid, type, true, false, true, true, "false", null, null);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", false);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "hw validation extended execution failed: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/index.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/index.jsp");
    }
    
    /**
     * Check hwdiagnostics for asset
     *
     * @param assetid Path parameter: assetid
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
    @Path("hwdiagnostics/{assetid}")
    @Produces("application/json")
    public Response hwdiagnostics(
            @PathParam("assetid") final String assetid,           
            @QueryParam("output") String output,
            @QueryParam("callback") String callback,
            @Context HttpHeaders headers,
            @Context HttpServletRequest request,
            @Context UriInfo uriInfo) {

        PaasResponse r = new PaasResponse("hwdiagnostics", assetid, uriInfo, headers,request);

        try {
            Validate.notNull(assetid, "target may not be empty");

            if (StateServer.getInstance().isHealthy(r) &&
                    JobsManager.getInstance().isHealthy(r)) {
                LOG.INFO(this, "Perform hardware diagnostics on asset " + assetid);
                JobsManager.getInstance().hardwareDiagnostics(r, assetid, true);
                return r.redirectJob(output, callback, "/dashboard/asset.jsp", true);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to trigger hardware diagnostics job: " + uriInfo.getPath());
            return r.finish(output, callback, "/dashboard/index.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/index.jsp");
    }
}

