package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.DELETE;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.PUT;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import com.ebay.cloud.reparo.stateserver.StateConstants;

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.SPCCommonService;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.BmcStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.Boot;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.ChassisStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.FruStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.Identify;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.LanStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.PowerCycle;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.ResetType;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.SelStatusQuery;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.SelType;
import com.ebay.cloud.reparo.spc.bmc.BMCSmartProxy.SensorStatusQuery;
import com.ebay.cloud.reparo.spc.dhcp.DHCPSmartProxy;
import com.ebay.cloud.reparo.spc.model.SPCInfo;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONObject;

@Path("/smartProxyApi")
public class SmartProxyApi {

	/**
	 * Handles GET /smartProxyApi/smartProxyConsole/{assetid}
	 *
	 * @param target Path parameter: assetid
	 * @param redirectMessage Optional query parameter: redirectMessage
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("smartProxyConsole/{assetid}")
	public Response smartProxyConsole(
			@PathParam("assetid") String target,@QueryParam("redirectMessage") String redirectMessage,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo
	){
		final EntityResponse r = new EntityResponse("asset", target, uriInfo, headers, request);
		r.setLabel(target);

		if(Validator.isAsset(target)){
			Entity targetAsset = new Entity("","","");
			targetAsset.set(StateConstants.ASSETID,target);
			EntityResult result = new EntityResult();
			result.setResult(targetAsset);
			String opage = "/smartProxyConsole/index.jsp";
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.setResult(result);
			return r.finish(output, callback, opage);
		}else{
			r.getStatus().setMessage("Target should be a fqdn.");
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
	}
	
	
	/**
	 * Handles GET /smartProxyApi/smartProxyConsole2/{assetid}
	 *
	 * @param target Path parameter: assetid
	 * @param redirectMessage Optional query parameter: redirectMessage
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @return the HTTP response
	 */
	@GET
	@Path("smartProxyConsole2/{assetid}")
	public Response smartProxyConsole2(
			@PathParam("assetid") String target,@QueryParam("redirectMessage") String redirectMessage,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo
	){
		final EntityResponse r = new EntityResponse("asset", target, uriInfo, headers, request);
		r.setLabel(target);

		if(Validator.isAsset(target)){
			Entity targetAsset = new Entity("","","");
			targetAsset.set(StateConstants.ASSETID,target);
			EntityResult result = new EntityResult();
			result.setResult(targetAsset);
			String opage = "/smartProxyConsole/index2.jsp";
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.setResult(result);
			return r.finish(output, callback, opage);
		}else{
			r.getStatus().setMessage("Target should be a fqdn.");
			return r.finish(output, callback, "/dashboard/index.jsp");
		}
	}

//
//	/****
//	 * delete ipxe file through SPC
//	 * @param target
//	 * @param request
//	 * @param headers
//	 * @param uriInfo
//	 * @return
//	 */
//	@DELETE
//	@Path("tftp/ipxe/{target}")
//	@Produces("application/json")
//	public Response deleteIPXE(@PathParam("target")String target,@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@Context final UriInfo uriInfo){
//		EntityResponse delResponse = new EntityResponse("deleteIpxe", target, uriInfo, headers, request);
//		String assetId = "";
//		if(Validator.isAsset(target)){
//			assetId = target;
//		}else if (Validator.isFQDN(target)){
//			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+target, 1, false);
//			if(null != result && result.getTotalNum() == 1){
//				Entity serverEntity = result.getSingle();
//				assetId = serverEntity.get(StateConstants.ASSETID);
//			}
//		}
//		if(StringUtils.isBlank(assetId)){
//			delResponse.setStatusMessage(PaasStatus.ERROR, String.format("target %s not found", target));
//		}else{
//			String spcEndpoint = SPCCommonService.spcEndpointByAssetId(assetId, null, "tftp_fqdn");
//			EntityResult assetResult = StateServer.getInstance().asset(null, assetId, SOURCE.CMS);
//			String macAddr = "";
//			String lomIp = "";
//			if(null != assetResult && assetResult.getTotalNum() == 1){
//				Entity asset = assetResult.getSingle();
//				macAddr = asset.get(StateConstants.ETHMAC);
//				lomIp = asset.get(StateConstants.LOMIP);
//			}
//			try {
//				Validate.isTrue(StringUtils.isNotBlank(spcEndpoint), "spc not found");
//				Validate.isTrue(StringUtils.isNotBlank(macAddr), "mac addr not found");
//				Validate.isTrue(StringUtils.isNotBlank(lomIp),"lom ip not found");
//				String deleteResult = BMCSmartProxy.getInstance().deleteIPXE(spcEndpoint, macAddr, lomIp);
//				delResponse.setStatusMessage(PaasStatus.OK, deleteResult);
//			} catch (Exception e) {
//				LOG.ERROR(this, e,"failure to delete ipxe for "+target);
//				delResponse.setStatusMessage(PaasStatus.ERROR, String.format("failure to delete ipxe for %s,%s", target,e.getMessage()));
//			}
//		}
//		return delResponse.finish("json", null, null);
//
//	}
//
//
//	/**
//	 *
//	 * @param addr	could be Asset LomIp or AssetId
//	 * @param action
//	 * @param output
//	 * @param request
//	 * @param headers
//	 * @param callback
//	 * @param uriInfo
//	 * @return
//	 */
//	@GET
//	@Path("bmc")
//	@Produces("application/json")
//	public Response bmc(
//			@QueryParam("address") String addr,
//			@QueryParam("action") String action,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("spc", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		if (addr==null || addr.isEmpty() || action==null || action.isEmpty()) {
//			String msg = "param missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		BMC bmc = null;
//		String errMsg = null;
//		try {
//			bmc = this.buildBmc(addr);
//		} catch (Exception e1) {
//			errMsg = e1.getMessage();
//		}
//		if (bmc==null) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(errMsg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		BMCOperation operation = null;
//		try {
//			operation = BMCOperation.valueOf(action.toUpperCase().trim());
//		} catch (Exception e) {
//			String msg = "Enum transform failed.";
//			LOG.ERROR(this, e, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String returnVal = BMCSPCIntegrationService.getInstance().bmcApi(bmc, operation);
//		res.put("result", returnVal);
//		res.put("action", action);
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@PUT
//	@Path("boot")
//	@Produces("application/json")
//	public Response boot(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		JSONObject res = new JSONObject();
//		JSONObject json = JSONObject.fromObject(spcInfo.getContent());
//		String action = json.getString("action");
//		Boot enumtype = Boot.valueOf(action.toUpperCase().trim());
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		if (enumtype == null) {
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, "Action " + action + " invalid.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Action " + action + " invalid.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		if (!json.containsKey("spc_endpoint")) {
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, "param spc_endpoint missing.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("param spc_endpoint missing.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("ip")) {
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, "param ip missing.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("param ip missing.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String spcep = json.getString("spc_endpoint");
//		String ip = json.getString("ip");
//		try {
//			boolean success = BMCSmartProxy.getInstance().boot(spcep, ip, enumtype, false);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@PUT
//	@Path("reset")
//	@Produces("application/json")
//	public Response reset(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("bmcReset", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		JSONObject json = JSONObject.fromObject(spcInfo.getContent());
//		String action = json.getString("action");
//		ResetType enumtype = ResetType.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Param invalid.";
//			res.put("result", msg);
//			LOG.ERROR(this, "Action " + action + " invalid.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		if (!json.containsKey("spc_endpoint")) {
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, "param spc_endpoint missing.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("param spc_endpoint missing.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("ip")) {
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, "param ip missing.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("param ip missing.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String spcep = json.getString("spc_endpoint");
//		String ip = json.getString("ip");
//		try {
//			boolean success = BMCSmartProxy.getInstance().reset(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@PUT
//	@Path("powercycle")
//	@Produces("application/json")
//	public Response powercycle(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		JSONObject json = JSONObject.fromObject(spcInfo.getContent());
//		String action = json.getString("action");
//		PowerCycle enumtype = PowerCycle.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, "Action " + action + " invalid.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Action " + action + " invalid.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		if (!json.containsKey("spc_endpoint")) {
//			String msg = "param spc_endpoint missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("ip")) {
//			String msg = "param ip missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String spcep = json.getString("spc_endpoint");
//		String ip = json.getString("ip");
//		try {
//			boolean success = BMCSmartProxy.getInstance().powercycle(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@PUT
//	@Path("identify")
//	@Produces("application/json")
//	public Response identify(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		JSONObject json = JSONObject.fromObject(spcInfo.getContent());
//		String action = json.getString("action");
//		Identify enumtype = Identify.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		if (!json.containsKey("spc_endpoint")) {
//			String msg = "param spc_endpoint missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("ip")) {
//			String msg = "param ip missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String spcep = json.getString("spc_endpoint");
//		String ip = json.getString("ip");
//		try {
//			boolean success = BMCSmartProxy.getInstance().identify(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@PUT
//	@Path("sel")
//	@Produces("application/json")
//	public Response sel(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		JSONObject json = JSONObject.fromObject(spcInfo.getContent());
//		String action = json.getString("action");
//		SelType enumtype = SelType.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		if (!json.containsKey("spc_endpoint")) {
//			String msg = "param spc_endpoint missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("ip")) {
//			String msg = "param ip missing.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String spcep = json.getString("spc_endpoint");
//		String ip = json.getString("ip");
//		try {
//			boolean success = BMCSmartProxy.getInstance().sel(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("chassisStatus/{action}/{ip}")
//	@Produces("application/json")
//	public Response chassisStatus(
//			@PathParam("action") final String action,
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		ChassisStatusQuery enumtype = ChassisStatusQuery.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		try {
//			String success = BMCSmartProxy.getInstance().chassisStatus(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			String msg = "BMC API invoke failed for " + ip + ". " + e.getMessage();
//			LOG.ERROR(this, msg);
//			res.put("result", msg);
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("bmc/{ip}/test")
//	@Produces("application/json")
//	public Response bmcTest(
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		if (spcep==null || spcep.isEmpty() || ip==null || ip.isEmpty()) {
//			String msg = "Action BMC test invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", "bmc_test");
//		try {
//			String success = String.valueOf(BMCSmartProxy.getInstance().test(spcep, ip));
//			res.put("result", success);
//		} catch (Exception e) {
//			String msg = "BMC API invoke failed for " + ip + ". " + e.getMessage();
//			LOG.ERROR(this, msg);
//			res.put("result", msg);
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("identifyStatus/{ip}")
//	@Produces("application/json")
//	public Response identifyStatus(
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		res.put("action", "identifyStatus");
//		try {
//			String success = BMCSmartProxy.getInstance().identifyStatus(spcep, ip);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("lanStatus/{action}/{ip}")
//	@Produces("application/json")
//	public Response lanStatus(
//			@PathParam("action") final String action,
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		LanStatusQuery enumtype = LanStatusQuery.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		try {
//			String success = BMCSmartProxy.getInstance().lanStatus(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("fruStatus/{action}/{ip}")
//	@Produces("application/json")
//	public Response fruStatus(
//			@PathParam("action") final String action,
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		FruStatusQuery enumtype = FruStatusQuery.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		try {
//			String success = BMCSmartProxy.getInstance().fruStatus(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("bmcStatus/{action}/{ip}")
//	@Produces("application/json")
//	public Response bmcStatus(
//			@PathParam("action") final String action,
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		BmcStatusQuery enumtype = BmcStatusQuery.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		try {
//			String success = BMCSmartProxy.getInstance().bmcStatus(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("sensorStatus/{action}/{ip}")
//	@Produces("application/json")
//	public Response sensorStatus(
//			@PathParam("action") final String action,
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		SensorStatusQuery enumtype = SensorStatusQuery.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			String msg = "Action " + action + " invalid.";
//			res.put("result", "Param invalid.");
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		try {
//			String success = BMCSmartProxy.getInstance().sensorStatus(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@GET
//	@Path("selStatus/{action}/{ip}")
//	@Produces("application/json")
//	public Response selStatus(
//			@PathParam("action") final String action,
//			@PathParam("ip") final String ip,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("boot", null, uriInfo, headers, request);
//		JSONObject res = new JSONObject();
//		SelStatusQuery enumtype = SelStatusQuery.valueOf(action.toUpperCase().trim());
//		if (enumtype == null) {
//			res.put("result", "Param invalid.");
//			String msg = "Action " + action + " invalid.";
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		res.put("action", enumtype.toString());
//		try {
//			String success = BMCSmartProxy.getInstance().selStatus(spcep, ip, enumtype);
//			res.put("result", success);
//		} catch (Exception e) {
//			LOG.ERROR(this, "BMC API invoke failed for " + ip + ". " + e.getMessage());
//			res.put("result", "BMC API for " + ip + " is failed.");
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	@POST
//	@Path("dhcp/create")
//	@Produces("application/json")
//	public Response createDHCP(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		JSONObject res = new JSONObject();
//		EntityResponse r = new EntityResponse("DHCP create", null, uriInfo, headers, request);
//		JSONObject json = null;
//		try {
//			json = JSONObject.fromObject(spcInfo.getContent());
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Failed to transform input parameters to be json.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Parameters are invalid.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (json==null) {
//			LOG.ERROR(this, "Failed to transform input parameters to be json.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Parameters are invalid.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("mac") || !json.containsKey("ip") || !json.containsKey("hostname")) {
//			LOG.ERROR(this, "Information missing.");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Information missing.");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		StringBuilder sb = new StringBuilder();
//		Set<String> params = new HashSet<String>();
//		params.add("hostname");
//		params.add("ip");
//		params.add("mac");
//		params.add("subnet");
//		params.add("group");
//		params.add("domain-name");
//		params.add("domain-name-servers");
//		params.add("ntp-servers");
//		params.add("routers");
//		params.add("subnet-mask");
//		params.add("broadcast-address");
//		@SuppressWarnings("unchecked")
//		Iterator<String> it = json.keys();
//		Map<String, String> attributes = new HashMap<String, String>();
//		while (it.hasNext()) {
//			String key = it.next();
//			if (params.contains(key)) {
//				String val = json.getString(key);
//				attributes.put(key, val);
//				res.put(key, val);
//			}
//		}
//		String subnet = null;
//		if (json.containsKey("subnet") && !StringUtils.isBlank(json.getString("subnet"))) {
//			subnet = json.getString("subnet");
//		}
//		res.put("action", "create dhcp host record");
//		boolean success = false;
//		if (json.containsKey("spc_endpoint")) { // if there is SPC end point passing in
//			if (!StringUtils.isBlank(subnet)) {
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				r.getStatus().setMessage("Subnet informaiton missing.");
//				return r.finish(output, callback, "/dashboard/index.jsp");
//			}
//			String spcep = json.getString("spc_endpoint");
//			success = DHCPSmartProxy.getInstance().createReservation(spcep, subnet, attributes);
//		} else { // if there is not SPC end point passing in
//			BMC bmc = null;
//			String errMsg = null;
//			if (bmc==null) {
//				String ip = attributes.get("ip");
//				try {
//					bmc = this.buildBmc(ip);
//				} catch (Exception e) {
//					errMsg = e.getMessage();
//				}
//			}
//			if (bmc==null) {
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				r.getStatus().setMessage(errMsg);
//				return r.finish(output, callback, "/dashboard/index.jsp");
//			}
//			try {
//				success = DHCPSPCIntegrationService.getInstance().createReservation(subnet, bmc, attributes);
//			} catch (Exception e) {
//				LOG.ERROR(this, e, "DHCP API invoke failed for " + sb.toString() + ". ");
//				res.put("result", "DHCP API for " + sb.toString() + " is failed.");
//			}
//		}
//		res.put("result", success);
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	/**
//	 *
//	 * @param spcInfo		only accept lomIp for DHCP delete
//	 * @param output
//	 * @param request
//	 * @param headers
//	 * @param callback
//	 * @param uriInfo
//	 * @return
//	 */
//	@DELETE
//	@Path("dhcp/delete")
//	@Produces("application/json")
//	public Response deleteDHCP(
//			final SPCInfo spcInfo,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		JSONObject res = new JSONObject();
//		JSONObject json = JSONObject.fromObject(spcInfo.getContent());
//		EntityResponse r = new EntityResponse("deleteDHCP", null, uriInfo, headers, request);
//		if (!json.containsKey("address")) {
//			String msg = "Invalid parameter";
//			res.put("result", msg);
//			LOG.ERROR(this, msg);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage(msg);
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		String addr = json.getString("address");
//		res.put("address", addr);
//		String subnet = null;
//		if (json.containsKey("subnet")) {
//			subnet = json.getString("subnet");
//			res.put("subnet", subnet);
//		}
//		res.put("action", "delete dhcp reservation");
//		String spcep = null;
//		if (!Validator.isIPAddress(addr)) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Invalid parameter");
//			return r.finish(output, callback, "/dashboard/index.jsp");
//		}
//		if (!json.containsKey("spc_endpoint")) {
//			BMC bmc = null;
//			String errMsg = null;
//			try {
//				bmc = this.buildBmc(addr);
//			} catch (Exception e1) {
//				errMsg = e1.getMessage();
//			}
//			if (bmc==null) {
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				r.getStatus().setMessage(errMsg);
//				return r.finish(output, callback, "/dashboard/index.jsp");
//			}
//			try {
//				boolean success = DHCPSPCIntegrationService.getInstance().deleteReservation(subnet, bmc, addr);
//				res.put("result", success);
//			} catch (Exception e) {
//				LOG.ERROR(this, e, "DHCP API invoke failed for " + addr + ". ");
//				res.put("result", "DHCP API for " + addr + " is failed.");
//			}
//		} else { // if contains spc endpoint
//			spcep = json.getString("spc_endpoint");
//			try {
//				if (StringUtils.isBlank(subnet)) {
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//					r.getStatus().setMessage("subnet missing.");
//					return r.finish(output, callback, "/dashboard/index.jsp");
//				}
//				boolean success = DHCPSmartProxy.getInstance().deleteReservation(spcep, subnet, addr);
//				res.put("result", success);
//			} catch (Exception e) {
//				LOG.ERROR(this, e, "DHCP API invoke failed for " + addr + ". ");
//				res.put("result", "DHCP API for " + addr + " is failed.");
//			}
//		}
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	/**
//	 *
//	 * @param addr	Could be AssetId, LomIp, iLom mac address or LOM fqdn
//	 * @param spcep
//	 * @param output
//	 * @param request
//	 * @param headers
//	 * @param callback
//	 * @param uriInfo
//	 * @return
//	 */
//	@GET
//	@Path("dhcp/exist/{addr}")
//	@Produces("application/json")
//	public Response existsDHCP(
//			@PathParam("addr") final String addr,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		JSONObject res = new JSONObject();
//		EntityResponse r = new EntityResponse("DHCP Exists", null, uriInfo, headers, request);
//		res.put("action", "exists dhcp host record");
//		boolean exist = false;
//		BMC bmc = null;
//		Entity asset = null;
//		String assetId = null;
//		try {
//			if (StringUtils.isBlank(addr)) {
//				LOG.ERROR(this, "address is null.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//			} else if (addr.contains(":")) { // MAC address
//				asset = StateServer.getInstance().getAssetByLomMac(addr);
//			} else if (Validator.isFQDN(addr)) { // FQDN
//				asset = StateServer.getInstance().getAssetFromLomFQDN(addr);
//			} else if (Validator.isAsset(addr)) { // Asset Id
//				assetId = addr;
//				EntityResult entityResult = StateServer.getInstance().asset(null, addr, SOURCE.DEFAULT);
//				if (entityResult==null) {
//					LOG.ERROR(this, "Cannot find Asset for " + addr + " in CMS.");
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//				} else {
//					asset = entityResult.getSingle();
//				}
//			}
//			if (!Validator.isIPAddress(addr)) {
//				if (asset == null || !asset.contains("resourceId")) {
//					LOG.ERROR(this, "CMS query failed.");
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//				} else {
//					assetId = asset.get("resourceId");
//					if (assetId == null || assetId.isEmpty()) {
//						LOG.ERROR(this, "CMS query failed.");
//						r.getStatus().setStatusCode(PaasStatus.ERROR);
//					}
//					if (Validator.isAsset(addr) && (!asset.contains("mac") || StringUtils.isBlank(asset.get("mac")))) {
//						LOG.ERROR(this, "Asset Doesn't contain required field[mac].");
//						r.getStatus().setStatusCode(PaasStatus.ERROR);
//					}
//				}
//			}
//			if (!r.getStatus().getStatus().equals(PaasStatus.ERROR)) {
//				if (spcep == null || spcep.isEmpty()) { // if no SPC end-point is passing in
//					LOG.DEBUG(this, "End point is not passing in");
//					try {
//						bmc = this.buildBmc(Validator.isIPAddress(addr) ? addr : assetId);
//					} catch (Exception e) {
//						LOG.ERROR(this, e, "BMC building failed.");
//					}
//					if (bmc != null) {
//						String searchVal = Validator.isAsset(addr) ? asset.get("mac") : addr;
//						try {
//							/** perform search */
//							exist = DHCPSPCIntegrationService.getInstance().exist(bmc, searchVal.toLowerCase());
//							r.getStatus().setStatusCode(PaasStatus.OK);
//						} catch (Exception e) {
//							r.getStatus().setStatusCode(PaasStatus.ERROR);
//							LOG.ERROR(this, e, "DHCP API invoke failed for " + addr + ". ");
//						}
//					} else {
//						r.getStatus().setStatusCode(PaasStatus.ERROR);
//						LOG.ERROR(this, "BMC Object build failed.");
//					}
//				} else { // if SPC endpoint is passing in
//					LOG.DEBUG(this, "End point is passing in");
//					String searchVal = Validator.isAsset(addr) ? asset.get("mac") : addr;
//					try {
//						/** perform search API of SPC */
//						String msg = DHCPSmartProxy.getInstance().search(spcep, searchVal.toLowerCase());
//						if (!StringUtils.isBlank(msg) && (msg.contains("mac") && msg.contains("ip") && msg.contains("hostname"))) {
//							exist = true;
//						}
//						r.getStatus().setStatusCode(PaasStatus.OK);
//					} catch (Exception e) {
//						r.getStatus().setStatusCode(PaasStatus.ERROR);
//						LOG.ERROR(this, e, "DHCP API invoke failed for " + addr + ". ");
//					}
//				}
//			}
//		} catch (Exception e) {
//			res.put("result", e.getMessage());
//		}
//		if(exist){
//			res.put("result", exist);
//		}
//		LOG.DEBUG(this, "Result is " + res.toString() + ".");
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
//	/**
//	 *
//	 * @param addr	Could be AssetId, LomIp, iLom mac address or LOM fqdn
//	 * @param spcep
//	 * @param output
//	 * @param request
//	 * @param headers
//	 * @param callback
//	 * @param uriInfo
//	 * @return
//	 */
//	@GET
//	@Path("dhcp/search/{addr}")
//	@Produces("application/json")
//	public Response searchDHCP(
//			@PathParam("addr") final String addr,
//			@QueryParam("spc_endpoint") String spcep,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		JSONObject res = new JSONObject();
//		EntityResponse r = new EntityResponse("DHCP Search", null, uriInfo, headers, request);
//		res.put("action", "search dhcp host record");
//		BMC bmc = null;
//		String errMsg = null;
//		Entity asset = null;
//		String assetId = null;
//		if (StringUtils.isBlank(addr)) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			errMsg = "Param is invalid.";
//			LOG.ERROR(this, errMsg);
//		} else if (addr.contains(":")) { // MAC address
//			try {
//				asset = StateServer.getInstance().getAssetByLomMac(addr);
//			} catch (Exception e) {
//				errMsg = e.getMessage();
//			}
//		} else if (Validator.isFQDN(addr)) { // FQDN
//			asset = StateServer.getInstance().getAssetFromLomFQDN(addr);
//		} else if (Validator.isAsset(addr)) { // Asset Id
//			assetId = addr;
//			EntityResult entityResult = StateServer.getInstance().asset(null, addr, SOURCE.DEFAULT);
//			if (entityResult==null) {
//				errMsg = "Provided AssetId " + addr + " is not valid.";
//				LOG.ERROR(this, "Cannot find Asset for " + addr + " in CMS.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//			} else {
//				asset = entityResult.getSingle();
//			}
//		}
//		if (!Validator.isIPAddress(addr)) {
//			if (asset == null || !asset.contains("resourceId")) {
//				LOG.ERROR(this, "CMS query failed.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				errMsg = "Provided " + (Validator.isAsset(addr) ? "AssetId" :  (Validator.isFQDN(addr) ? "FQDN" : "MAC") + " " + addr + " is not valid.");
//			} else {
//				assetId = asset.get("resourceId");
//				if (assetId == null || assetId.isEmpty()) {
//					LOG.ERROR(this, "CMS query failed.");
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//					errMsg = "Provided " + (Validator.isAsset(addr) ? "AssetId" :  (Validator.isFQDN(addr) ? "FQDN" : "MAC") + " " + addr + " is not valid.");
//				}
//				if (Validator.isAsset(addr) && (!asset.contains("mac") || StringUtils.isBlank(asset.get("mac")))) {
//					LOG.ERROR(this, "Asset Doesn't contain required field[mac].");
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//					errMsg = "Provided AssetId " + addr + " is not valid.";
//				}
//			}
//		}
//		if (StringUtils.isBlank(errMsg)) {
//			if (spcep == null || spcep.isEmpty()) { // if no SPC end-point is passing in
//				LOG.DEBUG(this, "End point is not passing in");
//				try {
//					bmc = this.buildBmc(Validator.isIPAddress(addr) ? addr : assetId);
//				} catch (Exception e) {
//					LOG.ERROR(this, e, "BMC building failed.");
//					errMsg = "Provided LOM IP " + addr + " is not valid.";
//				}
//				if (bmc != null) {
//					String searchVal = Validator.isAsset(addr) ? asset.get("mac") : addr;
//					try {
//						/** perform search */
//						String msg = DHCPSPCIntegrationService.getInstance().search(bmc, searchVal.toLowerCase());
//						res.put("result", msg);
//						r.getStatus().setStatusCode(PaasStatus.OK);
//					} catch (Exception e) {
//						r.getStatus().setStatusCode(PaasStatus.ERROR);
//						LOG.ERROR(this, e, "DHCP API invoke failed for " + addr + ". ");
//						res.put("result", "DHCP search for " + addr + " is failed.");
//					}
//				} else {
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//					errMsg = "Provided " + (Validator.isIPAddress(addr) ? "LOM IP" : (Validator.isFQDN(addr) ? "FQDN" : (Validator.isAsset(addr) ? "AssetId" : "MAC"))) + " " + addr + " is not valid.";
//					LOG.ERROR(this, "BMC Object build failed.");
//					res.put("result", errMsg);
//				}
//			} else { // if SPC endpoint is passing in
//				LOG.DEBUG(this, "End point is passing in");
//				String searchVal = Validator.isAsset(addr) ? asset.get("mac") : addr;
//				try {
//					/** perform search API of SPC */
//					String msg = DHCPSmartProxy.getInstance().search(spcep, searchVal.toLowerCase());
//					res.put("result", msg);
//					r.getStatus().setStatusCode(PaasStatus.OK);
//				} catch (Exception e) {
//					r.getStatus().setStatusCode(PaasStatus.ERROR);
//					LOG.ERROR(this, e, "DHCP API invoke failed for " + addr + ". ");
//					res.put("result", "DHCP search for " + addr + " is failed.");
//				}
//			}
//		}
//		if (errMsg != null && !errMsg.isEmpty()) {
//			res.put("result", errMsg);
//		}
//		LOG.DEBUG(this, "Result is " + res.toString() + ".");
//		r.getStatus().setMessage(res.toString());
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
	
	/**
	 * Handles GET /smartProxyApi/dhcp/search/lomip/{rackId}/{mac}
	 *
	 * @param mac Path parameter: mac
	 * @param rackId Path parameter: rackId
	 * @param output Optional output type: json | html (default)
	 * @param request The HTTP servlet request
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("dhcp/search/lomip/{rackId}/{mac}")
	@Produces("application/json")
	public Response lomIp(
			@PathParam("mac") final String mac,
			@PathParam("rackId") final String rackId,
			@QueryParam("output") String output,
			@Context HttpServletRequest request, 
			@Context HttpHeaders headers, 
			@QueryParam("callback") String callback,
			@Context final UriInfo uriInfo) {
		JSONObject res = new JSONObject();
		EntityResponse r = new EntityResponse("LomIp", null, uriInfo, headers, request);
		res.put("action", "search dhcp host record");
		BMC bmc = null;
		String errMsg = null;
		Entity asset = null;
		String assetId = null;
		if (StringUtils.isBlank(mac) || StringUtils.isBlank(rackId)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			errMsg = "Param is invalid.";
			LOG.ERROR(this, errMsg);
		} else if (mac.contains(":")) { // MAC address
			try {
				asset = StateServer.getInstance().getAssetByLomMac(mac);
				if (asset==null) {
					LOG.DEBUG(this, mac + " is not ilom mac address will try mac address.");
					asset = StateServer.getInstance().getAssetByMac(mac);
				}
				if (asset==null) {
					errMsg = "Cannot find Asset by " + mac + " in CMS.";
				} else {
					assetId = asset.getName();
					LOG.DEBUG(this, "Asset ID is " + assetId + ".");
				}
			} catch (Exception e) {
				errMsg = e.getMessage();
			}
			
		}
		if (StringUtils.isBlank(errMsg)) {
			try {
				bmc = this.buildBmc(assetId);
			} catch (Exception e) {
				LOG.ERROR(this, e, "BMC building failed.");
				errMsg = "Provided LOM IP " + mac + " is not valid.";
			}
			if (bmc != null) {
				String msg = null;
				try {
					msg = DHCPSPCIntegrationService.getInstance().search(bmc, mac.toLowerCase());
				} catch (Exception e) {
					msg = e.getMessage();
					LOG.ERROR(this, "Failed to serach dhcp record for " + mac.toLowerCase() + ".");
				}
				try {
					/** perform search */
					if (!isFound(msg)) {
						JSONObject cgiResult = DHCPSPCIntegrationService.getInstance().findIpByDhcpCgi(bmc,rackId, mac);
						if(null != cgiResult && cgiResult.containsKey("ip")){
							res.put("result", cgiResult);
						}else{
							res.put("result", msg);
						}
					}else{
						res.put("result", msg);
					}
					r.getStatus().setStatusCode(PaasStatus.OK);
				} catch (Exception e) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					LOG.ERROR(this, e, "DHCP API invoke failed for " + mac + ". ");
					res.put("result", "DHCP search for " + mac + " is failed.");
				}
			} else {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				errMsg = "Provided MAC " + mac + " is not valid.";
				LOG.ERROR(this, "BMC Object build failed.");
				res.put("result", errMsg);
			}
		}
		if (errMsg != null && !errMsg.isEmpty()) {
			res.put("result", errMsg);
		}
		List<Entity> entities = new ArrayList<>();
		Entity ent = new Entity(null, null, null);
		ent.set("action", "search dhcp host record");
		ent.set("result", String.valueOf(res.get("result")));
		entities.add(ent);
		EntityResult result = new EntityResult(entities);
		r.setResult(result);
		LOG.DEBUG(this, "Result is " + res.toString() + ".");
		return r.finish(output, callback, "/dashboard/index.jsp");
	}
	
//	@SuppressWarnings("unchecked")
//	@GET
//	@Path("dhcp/search/fuzzy/{macs}")
//	@Produces("application/json")
//	public Response lomIp(
//			@PathParam("macs") final String macs,
//			@QueryParam("output") String output,
//			@Context HttpServletRequest request,
//			@Context HttpHeaders headers,
//			@QueryParam("callback") String callback,
//			@Context final UriInfo uriInfo) {
//		String errMsg = null;
//		final JSONObject res = new JSONObject();
//		EntityResponse r = new EntityResponse("LomIp", null, uriInfo, headers, request);
//		res.put("action", "search dhcp host record");
//		if (StringUtils.isBlank(macs)) {
//			errMsg = "Param is invalid.";
//		}
//		if (StringUtils.isBlank(errMsg)) {
//			Map<String, JSONObject> response = DHCPSPCIntegrationService.getInstance().fuzzySearch(Arrays.asList(macs.split(",")));
//			if (response==null || response.isEmpty()) {
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				r.getStatus().setMessage("Cannot find any records through the SPC API in all regions.");
//			} else {
//				r.getStatus().setStatusCode(PaasStatus.OK);
//				Iterator<String> iterator = response.keySet().iterator();
//				while (iterator.hasNext()) {
//					String key = iterator.next();
//					res.put(key, response.get(key));
//				}
//				r.getStatus().setMessage(res.toString());
//			}
//		} else { // if errMsg is not null
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			errMsg = "Provided MAC " + macs + " is not valid.";
//			LOG.ERROR(this, "BMC Object build failed.");
//			res.put("result", errMsg);
//		}
//		return r.finish(output, callback, "/dashboard/index.jsp");
//	}
//
	private boolean isFound(String msg) {
		if (StringUtils.isBlank(msg)) {
			return false;
		}
		try {
			JSONObject json = JSONObject.fromObject(msg);
			if (json.containsKey("mac") && json.containsKey("ip")) {
				return true;
			}
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to transform " + msg + " to Json Object.");
		}
		return false;
	}
	
	/**
	 * 
	 * @param addr	could be assetId or lomIp
	 * @return
	 * @throws Exception
	 */
	private BMC buildBmc(String addr) throws Exception {
		if (StringUtils.isBlank(addr)) {
			throw new Exception("Input parameter is null.");
		}
		EntityResult entityResult = null;
		if (Validator.isAsset(addr)) {
			entityResult = StateServer.getInstance().asset(null, addr, StateServer.SOURCE.DEFAULT);
		} else {
			entityResult = StateServer.getInstance().assetOnLom(addr, StateServer.SOURCE.DEFAULT);
		}
		if (entityResult==null) {
			throw new Exception("Cannot find Asset on Lom " + addr + ".");
		}
		Entity asset = null;
		try {
			asset = entityResult.getSingle();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to get single result from CMS.");
			throw new Exception("Failed to get single Asset on Lom " + addr + ".\n" + e.getMessage());
		}
		if (asset==null || !asset.contains("resourceId")) {
			LOG.ERROR(this, "Asset by lomIp " + addr + " is missing in CMS.");
			throw new Exception("Cannot find Asset on Lom " + addr + ".");
		}
		String assetId = asset.get("resourceId");
		EntityResult indexRecord = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetId.toLowerCase(), 1, false);
		String manufacturer = null;
		String rackId = null;
		String mac = null;
		String ethmac = null;
		if (indexRecord==null) {
			LOG.ERROR(this, "Asset " + assetId + " missing in index try to search from CMS.");
			manufacturer = asset.get("manufacturer");
			rackId = StateServer.getInstance().getRack(assetId, StateServer.SOURCE.DEFAULT);
			mac = asset.get("ilomMacAddress");
			ethmac = asset.get("macAddress");
			LOG.DEBUG(this, "[CMS] manufacturer: " + manufacturer + " | rackId: " + rackId + " | mac: " + mac + " | ethmac: " + ethmac);
		} else {
			Entity assetIndex = null;
			try {
				assetIndex = indexRecord.getSingle();
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to get single result from Index.");
			}
			if (assetIndex==null) {
				LOG.ERROR(this, "Asset " + assetId + " missing in index try to search from CMS.");
				manufacturer = asset.get("manufacturer");
				rackId = StateServer.getInstance().getRack(assetId, StateServer.SOURCE.DEFAULT);
				mac = asset.get("ilomMacAddress")==null?asset.get("mac"):asset.get("ilomMacAddress");
				ethmac = asset.get("macAddress")==null?asset.get("ethmac"):asset.get("macAddress");
				LOG.DEBUG(this, "[CMS] manufacturer: " + manufacturer + " | rackId: " + rackId + " | mac: " + mac + " | ethmac: " + ethmac);
			} else {
				if (!assetIndex.contains("rackid") || !assetIndex.contains("manufacturer") || !assetIndex.contains("mac") || !assetIndex.contains("ethmac")) {
					LOG.ERROR(this, "Information missing of Asset from index.");
					StringBuilder sb = new StringBuilder();
					sb.append(!assetIndex.contains("rackid")?"rackid":"");
					sb.append(!assetIndex.contains("manufacturer")?"manufacturer":"");
					sb.append(!assetIndex.contains("mac")?"mac":"");
					sb.append(!assetIndex.contains("ethmac")?"ethmac":"");
					throw new Exception("Information[" + sb.toString() + "] missing of Asset " + addr + " from index");
				}
				manufacturer = assetIndex.get("manufacturer")==null ? asset.get("manufacturer") : assetIndex.get("manufacturer");
				rackId = assetIndex.get("rackid")==null ? StateServer.getInstance().getRack(assetId, StateServer.SOURCE.DEFAULT) : assetIndex.get("rackid");
				mac = assetIndex.get("mac")==null ? asset.get("ilomMacAddress") : assetIndex.get("mac");
				ethmac = assetIndex.get("ethmac")==null ? asset.get("macAddress") : assetIndex.get("ethmac");
				LOG.DEBUG(this, "[Index/CMS] manufacturer: " + manufacturer + " | rackId: " + rackId + " | mac: " + mac + " | ethmac: " + ethmac);
			}
		}
		BMC bmc = new BMC(rackId, assetId, manufacturer, mac,ethmac,null,null,null);
		return bmc;
	}

}
