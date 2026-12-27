package com.ebay.cloud.reparo.api;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.*;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.claw.CLAWManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.data.MongoReparoLogfileDao;
import com.ebay.cloud.reparo.db.mongo.data.ReparoLogfile;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.LoadReparoOverrides;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMC.CONSOLEOPEATION;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;

/**
 * General UI Utilities
 */
@SwaggerDefinition(tags = @Tag(name = "Utilities",
        description = "Operational utilities: OS profiles, Reparo overrides upload/deploy, SOL activation logs, and MiniOS console logs (by asset, by job id, or by stored log key)."))
@Api(value = "/utilities", tags = "Utilities")
@Path ("/utilities")
public class Utilities {

    /**
     * Retrieve all OS Profiles from IAAS
     *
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
    @Path("/osprofiles")
    @Produces("application/json")
    public Response osprofiles(
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

        EntityResponse r = new EntityResponse("osprofiles", null, uriInfo, headers, request);
        r.setLabel("OSProfiles");

        try {
            EntityResult result = IaasManager.getInstance().osProfiles(false, true);
            Validate.isTrue((result != null), "No OS profiles could be retrieved from IAAS.");
            r.setResult(result);
            Validate.isTrue((result.getTotalNum() > 0), "No OS profiles found in IAAS.");
            r.getStatus().setStatusCode(PaasStatus.OK);
        } catch (Exception e) {
            LOG.ERROR(this, "No OS profiles found in IAAS: " + e.getMessage());
            return r.finish(output, callback, "/dashboard/osprofiles.jsp", e);
        }

        return r.finish(output, callback, "/dashboard/osprofiles.jsp");
    }
*/    
//
//    /**
//     * Retrieve all V3 nuggets from CLAW
//     *
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("/v3nuggets")
//    @Produces("application/json")
//    public Response v3nuggets(
//        @QueryParam("output") String output,
//        @QueryParam("callback") String callback,
//        @Context HttpHeaders headers,
//        @Context HttpServletRequest request,
//        @Context UriInfo uriInfo) {
//
//        EntityResponse r = new EntityResponse("v3nuggets", null, uriInfo, headers, request);
//        r.setLabel("V3Nuggets");
//
//        try {
//            EntityResult result = CLAWManager.getInstance().v3nuggets();
//            Validate.isTrue((result != null), "No nuggets could be retrieved from CLAW.");
//            r.setResult(result);
//            Validate.isTrue((result.getTotalNum() > 0), "No nuggets found in CLAW.");
//            r.getStatus().setStatusCode(PaasStatus.OK);
//        } catch (Exception e) {
//            LOG.ERROR(this, "No nuggets found in CLAW: " + e.getMessage());
//            return r.finish(output, callback, "/dashboard/v3nuggets.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/v3nuggets.jsp");
//    }
//
    /**
     * Upload reparo.overrides and deploy to all peers
     *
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
	@Path("uploadanddeployreparooverrides")
	@Produces("application/json")
	public Response uploadanddeployreparooverrides(
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		LOG.INFO(this, "reached post call of upload reparo overrides");
		EntityResponse r = new EntityResponse("uploadreparooverrides", null,
				uriInfo, headers, request);
		LoadReparoOverrides overrides = new LoadReparoOverrides();
		boolean uploadSucceed=false;
		boolean deploySucceed=false;
		if(overrides.fileupload(request)) {
			uploadSucceed=true;
			//deploy to all peers in the same call
			if (overrides.deployOverrides(request)){
				deploySucceed=true;
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		}
		return r.redirect("/../console/index.jsp?uploadOverrideSucceed="+uploadSucceed+"&deployOverrideSucceed="+deploySucceed, false);
	}
//
//	 /**
//     * Upload reparo.overrides to the first peer
//     *
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//	@POST
//	@Path("uploadreparooverrides")
//	@Produces("application/json")
//	public Response uploadreparooverrides(
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("uploadreparooverrides", null,
//				uriInfo, headers, request);
//		LoadReparoOverrides overrides = new LoadReparoOverrides();
//		if(overrides.fileupload(request)) {
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		}
//		return r.finish(callback);
//	}
	
	 /**
     * Upload reparo.overrides and deploy to all peers
     * 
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
	@Path("deployreparooverrides")
	@Produces("application/json")
	public Response deployreparooverrides(
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("deployreparooverrides", null,
				uriInfo, headers, request);
		LoadReparoOverrides overrides = new LoadReparoOverrides();
		boolean deploySucceed=false;
			if (overrides.deployOverrides(request)){
				deploySucceed=true;
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		return r.redirect("/../console/index.jsp?deployOverrideSucceed="+deploySucceed, false);
	}
	
//	/**
//     * Sol deactivate for given ip and this host
//     *
//     * @param output   Optional output type: json | html (default)
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//	@GET
//	@Path("soldeactivate/{rackid}/{assetid}/{ipaddress}/{action}")
//	@Produces("application/json")
//	public Response soldeactivation(
//			@PathParam("rackid") final String rackid,
//	        @PathParam("assetid") final String assetid,
//			@PathParam("ipaddress") String ipaddress,
//			@PathParam("action") final String action,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("soldeactivation", assetid,
//				uriInfo, headers, request);
//		r.setLabel(assetid);
//        r.setParent(rackid);
//
//		try{
//			Validate.notEmpty(rackid, "rackid may not be empty");
//			Validate.notEmpty(assetid, "assetid may not be empty");
//			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
//			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
//			Validate.notEmpty(action, "action should not be empty when process minios console log");
//
//			EntityResult result = StateServer.getInstance().asset(rackid, assetid,
//					StateServer.SOURCE.DEFAULT);
//			Entity asset = result.getSingle();
//			String mfg = asset.get(StateConstants.MANUFACTURER);
//			String mac = asset.get(StateConstants.MAC);
//			String ethmac = asset.get(StateConstants.ETHMAC);
//			boolean validAction = false;
//			for(CONSOLEOPEATION value : CONSOLEOPEATION.values()){
//				if(StringUtils.equalsIgnoreCase(action, value.toString())){
//					validAction = true;
//					break;
//				}
//			}
//			Validate.isTrue(validAction, "not permission action");
//			BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, ipaddress, ipaddress, null);
//			try{
//				if (StringUtils.isBlank(ipaddress)) {
//					ipaddress = bmc.ospLookupIP(mac);
//				}
//				if(bmc.solDeActivate(ipaddress, assetid,action)){
//					LOG.INFO(this, "Deactiving sol succesful for ip: "+ipaddress);
//					r.getStatus().setStatusCode(PaasStatus.OK);
//				} else {
//					LOG.INFO(this, "Failed deactiving sol for ip: "+ipaddress);
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//					r.getStatus().setMessage("Failed deactiving sol");
//				}
//			}catch(Exception e){
//				LOG.INFO(this, "Failed deactivating sol and deleting log for ip: " + ipaddress +
//						" on this host: " + PaasContext.getFQDN());
//			}
//		}catch(Exception e){
//			LOG.ERROR(this, "Failed deactivating sol for ip: "+ipaddress+" "+e.getMessage());
//		}
//
//
//		return r.finish(callback);
//	}
	
	
	/**
	 * Get solactivate log for asset and close it
	 *
	 * @param rackid Path parameter: rackid
	 * @param assetid Path parameter: assetid
	 * @param logfile Path parameter: logfile
	 * @param close Path parameter: close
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
	@Path("getsolactivatelog/{rackid}/{assetid}/{logfile}/{close}")
	@Produces("application/json")
	public Response getsolactivationlog(
			@PathParam("rackid") final String rackid,
	        @PathParam("assetid") final String assetid,
			@PathParam("logfile") final String logfile,
			@PathParam("close") final String close,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("getsolactivatelog", assetid,
				uriInfo, headers, request);
		r.setLabel(assetid);
        r.setParent(rackid);
        String log = null;
		try{
			Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");
			Validate.isTrue(Validator.isRack(rackid), "The rack is malformed (i.e. LVS:LVS01:01-400:16:05)");
			Validate.isTrue(Validator.isAsset(assetid), "The asset is malformed (i.e. ASSET00225250)");
			boolean closeFile = false;;
			if("close".equalsIgnoreCase(close)){
				closeFile = true;
			}
	            
			EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
					StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();
			BMC bmc = new BMC(rackid, assetid,
					asset.get(StateConstants.MANUFACTURER),
					asset.get(StateConstants.MAC),
					asset.get(StateConstants.ETHMAC), null,
					asset.get(StateConstants.BMC_IPADDRESS), null);
			try{
				log = bmc.getSolActivateLog(assetid, logfile, closeFile);
				
			}catch(Exception e){
				LOG.INFO(this, "Failed get sol log for asset: " + assetid + 
						" on this host: " + PaasContext.getFQDN());
			}
		}catch(Exception e){
			LOG.INFO(this, "Failed get sol log for asset: " + assetid + 
					" on this host: " + PaasContext.getFQDN());
		}
		if(StringUtils.isNotBlank(log)){
			r.setStatusMessage(PaasStatus.OK, log);
		} else {
			LOG.INFO(this, "Failed get sol log for asset: "+assetid);
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to get sol log");
		}
		
		
		return r.finish(callback);
	}

	/**
	 * Get console history log by jobId
	 *
	 * @param jobId Path parameter: jobId
	 * @param component Optional query parameter: ALL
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
	@Path("consolehistorylog/{jobId}")
	@Produces("application/json")
	public Response getMiniosConsoleHistoryLog(
			@PathParam("jobId")String jobId,
			@DefaultValue("ALL") @QueryParam("component") String component,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo){

		EntityResponse r = new EntityResponse("consolelog", jobId,
				uriInfo, headers, request);
		Validate.notEmpty(jobId, "jobId should not be empty");
		try {
			JobStatus job = JobsManager.getInstance().details(jobId.trim(), SchedulerManager.StatusDetailLevel.ALL, 0, 0);
			JsonNode jobResult = JacksonUtil.readValue(job.getResult(), JsonNode.class);
			String fullLog = jobResult.get(JobConstants.SCRIPT_RECORD) == null ? null : jobResult.get(JobConstants.SCRIPT_RECORD).asText();
			if (!"ALL".equalsIgnoreCase(component)) {
				java.util.List<String[]> tagPairs = new java.util.ArrayList<>();
				String comp = component.toUpperCase();
				if ("RAID".equals(comp)) {
					tagPairs.add(new String[]{"[START_RAID_AUTOFIX]", "[END_RAID_AUTOFIX]"});
				} else if ("GPU".equals(comp)) {
					tagPairs.add(new String[]{"[START_GPU_HEALTHCHECK]", "[END_GPU_HEALTHCHECK]"});
				} else if ("NIC".equals(comp)) {
					tagPairs.add(new String[]{"[START_NIC_TEST]", "[END_NIC_TEST]"});
				} else if ("CPU".equals(comp)) {
					tagPairs.add(new String[]{"[START_CPU_LINPACK_TEST]", "[END_CPU_LINPACK_TEST]"});
				} else if ("MEMORY".equals(comp)) {
					tagPairs.add(new String[]{"[START_MEMORY_TEST]", "[END_MEMORY_TEST]"});
					tagPairs.add(new String[]{"[START_MEMORY_STRESS_TEST]", "[END_MEMORY_STRESS_TEST]"});
				} else if ("DISK".equals(comp)) {
					tagPairs.add(new String[]{"[START_DISK_HEALTHCHECK]", "[END_DISK_HEALTHCHECK]"});
					tagPairs.add(new String[]{"[START_DISK_RW_TEST]", "[END_DISK_RW_TEST]"});
				} else if ("NVME".equals(comp)) {
					tagPairs.add(new String[]{"[START_NVME_TEST]", "[END_NVME_TEST]"});
				}

				if ((!tagPairs.isEmpty()) && fullLog != null) {
					StringBuilder extracted = new StringBuilder();
					for (String[] tagPair : tagPairs) {
						String startTag = tagPair[0];
						String endTag = tagPair[1];
						int startIndex = fullLog.indexOf(startTag) + startTag.length();;
						int endIndex = fullLog.indexOf(endTag);;
						if (startIndex >= 0 && endIndex >= 0 && endIndex >= startIndex) {
							extracted.append(fullLog, startIndex, endIndex).append('\n');
						}
					}
					if (extracted.length() > 0) {
						r.setStatusMessage(PaasStatus.OK, extracted.toString());
						return r.finish(output, callback, "/dashboard/consolelog.jsp");
					}
				}
			}
			else{
				if(StringUtils.isNotBlank(fullLog)) {
					r.setStatusMessage(PaasStatus.OK, fullLog);
					return r.finish(output, callback,"/dashboard/consolelog.jsp");
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		r.setStatusMessage(PaasStatus.ERROR, "console log not found");
		return r.finish(output, callback,"/dashboard/consolelog.jsp");

	}


	/**
	 * Get console log for asset
	 *
	 * @param asset Path parameter: asset
	 * @param type Optional query parameter: pxe-boot
	 * @param component Optional query parameter: ALL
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
	@Path("consolelog/{asset}")
	@Produces("application/json")
	public Response getMiniosConsoleLog(
			@PathParam("asset")String asset,
			@DefaultValue("pxe-boot") @QueryParam("type") String type,
			@DefaultValue("ALL") @QueryParam("component") String component,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo){
		
		EntityResponse r = new EntityResponse("consolelog", asset,
				uriInfo, headers, request);
		Validate.notEmpty(asset, "asset should not be empty");
		try {
//			JSONObject userData = StateServer.getInstance().getReparoUserData(asset);
//			if(null != userData){
//				JSONObject pxeConsoleLog = userData.getJSONObject("latest_pxebootlog");
//				if(null != pxeConsoleLog){
//					if(pxeConsoleLog.containsKey("result")){
//						String consoleLog = pxeConsoleLog.getString("details");
//						r.setStatusMessage(PaasStatus.OK, consoleLog);
//						return r.finish(output, callback,"/dashboard/consolelog.jsp");
//					}
//				}
//			}
			
			ReparoLogfile log = MongoReparoLogfileDao.getInstance().readLatestLogByAssetIdAndType(asset, type);
			if (!"ALL".equalsIgnoreCase(component)) {
			    java.util.List<String[]> tagPairs = new java.util.ArrayList<>();
			    String comp = component.toUpperCase();
			    if ("RAID".equals(comp)) {
			        tagPairs.add(new String[]{"[START_RAID_AUTOFIX]", "[END_RAID_AUTOFIX]"});
			    } else if ("GPU".equals(comp)) {
			        tagPairs.add(new String[]{"[START_GPU_HEALTHCHECK]", "[END_GPU_HEALTHCHECK]"});
			    } else if ("NIC".equals(comp)) {
			        tagPairs.add(new String[]{"[START_NIC_TEST]", "[END_NIC_TEST]"});
			    } else if ("CPU".equals(comp)) {
			        tagPairs.add(new String[]{"[START_CPU_LINPACK_TEST]", "[END_CPU_LINPACK_TEST]"});
			    } else if ("MEMORY".equals(comp)) {
			        tagPairs.add(new String[]{"[START_MEMORY_TEST]", "[END_MEMORY_TEST]"});
			        tagPairs.add(new String[]{"[START_MEMORY_STRESS_TEST]", "[END_MEMORY_STRESS_TEST]"});
			    } else if ("DISK".equals(comp)) {
			        tagPairs.add(new String[]{"[START_DISK_HEALTHCHECK]", "[END_DISK_HEALTHCHECK]"});
			        tagPairs.add(new String[]{"[START_DISK_RW_TEST]", "[END_DISK_RW_TEST]"});
			    } else if ("NVME".equals(comp)) {
			        tagPairs.add(new String[]{"[START_NVME_TEST]", "[END_NVME_TEST]"});
			    }

			    if (!tagPairs.isEmpty() && log != null) {
			        String fullLog = log.getDetail();
			        if (fullLog != null) {
			            StringBuilder extracted = new StringBuilder();
			            for (String[] tagPair : tagPairs) {
			                String startTag = tagPair[0];
			                String endTag = tagPair[1];
			                int startIndex = fullLog.indexOf(startTag) + startTag.length();;
			                int endIndex = fullLog.indexOf(endTag);;
			                if (startIndex >= 0 && endIndex >= 0 && endIndex >= startIndex) {
			                    extracted.append(fullLog, startIndex, endIndex).append('\n');
			                }
			            }
			            if (extracted.length() > 0) {
			                r.setStatusMessage(PaasStatus.OK, extracted.toString());
			                return r.finish(output, callback, "/dashboard/consolelog.jsp");
			            }
			        }
			    }
			}

			if(log!=null) {
				String consoleLog = log.getDetail();
				if(StringUtils.isNotBlank(consoleLog)) {
					r.setStatusMessage(PaasStatus.OK, consoleLog);
					return r.finish(output, callback,"/dashboard/consolelog.jsp");
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		r.setStatusMessage(PaasStatus.ERROR, "console log not found");
		return r.finish(output, callback,"/dashboard/consolelog.jsp");
		
	}
	
	
	/**
	 * Get consolelog by key
	 *
	 * @param key Path parameter: key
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
	@Path("consolelogbykey/{key}")
	@Produces("application/json")
	public Response getReparoLogByKey(
			@PathParam("key")String key,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo){
		
		EntityResponse r = new EntityResponse("consolelog", key,
				uriInfo, headers, request);
		Validate.notEmpty(key, "key should not be empty");
		try {
			ReparoLogfile rlf = MongoReparoLogfileDao.getInstance().readByOid(key);
			if (rlf!=null){
				String consoleLog = rlf.getDetail();
				r.setStatusMessage(PaasStatus.OK, consoleLog);
				return r.finish(output, callback,"/dashboard/consolelog.jsp");
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		r.setStatusMessage(PaasStatus.ERROR, "console log not found by id "+key );
		return r.finish(output, callback,"/dashboard/consolelog.jsp");
		
	}
}

