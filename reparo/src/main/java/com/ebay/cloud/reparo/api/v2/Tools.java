//package com.ebay.cloud.reparo.api.v2;
//
//import java.util.ArrayList;
//import java.util.HashMap;
//import java.util.LinkedList;
//import java.util.List;
//import java.util.Map;
//
//import javax.servlet.http.HttpServletRequest;
//import javax.ws.rs.Consumes;
//import javax.ws.rs.FormParam;
//import javax.ws.rs.GET;
//import javax.ws.rs.POST;
//import javax.ws.rs.Path;
//import javax.ws.rs.PathParam;
//import javax.ws.rs.Produces;
//import javax.ws.rs.QueryParam;
//import javax.ws.rs.core.Context;
//import javax.ws.rs.core.HttpHeaders;
//import javax.ws.rs.core.MediaType;
//import javax.ws.rs.core.Response;
//
//import org.apache.commons.lang3.StringUtils;
//
//import javax.ws.rs.core.UriInfo;
//
//import com.ebay.cloud.reparo.api.data.Entity;
//import com.ebay.cloud.reparo.api.data.EntityResponse;
//import com.ebay.cloud.reparo.api.data.EntityResult;
//import com.ebay.cloud.reparo.api.data.PaasStatus;
//import com.ebay.cloud.reparo.config.PaasContext;
//import com.ebay.cloud.reparo.jira.JiraClient;
//import com.ebay.cloud.reparo.jobs.tasks.NetworkControllerPortSyncTask;
//import com.ebay.cloud.reparo.stateserver.StateConstants;
//import com.ebay.cloud.reparo.stateserver.StateServer;
//import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
//import com.ebay.cloud.reparo.util.LOG;
//import com.ebay.cloud.reparo.util.NetworkUtil;
//import com.ebay.cloud.reparo.workflow.tasks.ShellTask;
//import com.ebay.cloud.reparo.workflow.tasks.TaskContext;
//import com.ebay.cloud.reparo.workflow.tasks.TaskContextImpl;
//import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
//import com.google.gson.JsonObject;
//import com.google.gson.JsonParser;
//
//import net.sf.json.JSONObject;
//
//
//@Path("/v2/tools")
//public class Tools {
//	@GET
//	@Path("quark/{action}/{uuid}")
//	@Produces("application/json")
//	public Response quark(@PathParam("action") final String action, @PathParam("uuid") final String uuid,
//			@Context HttpHeaders headers, @Context HttpServletRequest request, @Context UriInfo uriInfo) {
//
//		List<Entity> searchCMSResult = null;
//		String output = "json";
//		String quarkResult = null;
//
//		final EntityResponse r = new EntityResponse(action, uuid, uriInfo, headers, request);
//		List<Entity> entities = new ArrayList<>();
//
//		try {
//			searchCMSResult = StateServer.getInstance().getCMSManager().getClient().searchAll(String
//					.format("NodeServer[@uuid=\"%s\"].nodeServer!AssetServer.managementServer.hostName{@fqdn}", uuid));
//		} catch (Exception e) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Error happens in CMS query: " + e.getMessage());
//			return r.finish(output, null, null);
//		}
//
//		if (searchCMSResult == null || searchCMSResult.size() == 0 || searchCMSResult.get(0).get("fqdn") == null) {
//			r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
//			r.getStatus().setMessage("fqdn not found");
//			return r.finish(output, null, null);
//		}
//
//		Entity fqdnEntity = searchCMSResult.get(0);
//		try {
//
//			String uri = "http://" + fqdnEntity.get("fqdn") + ":5188/" + action + "?" + "inst_id=" + uuid;
//			quarkResult = NetworkUtil.perform(uri, NetworkUtil.TOOLS_TIMEOUT);
//			if (quarkResult == null) {
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//				r.getStatus().setMessage("Failed to query " + fqdnEntity.get("fqdn"));
//				return r.finish(output, null, null);
//			}
//
//		} catch (Exception e) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("Error happens in querying " + fqdnEntity.get("fqdn") + ": " + e.getMessage());
//			return r.finish(output, null, null);
//		}
//
//		Entity entity = new Entity("Quark", action, uuid);
//		entities.add(entity);
//		entity.set("result", quarkResult);
//		EntityResult result = new EntityResult();
//		result.setResult(entities);
//		r.setResult(result);
//
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		return r.finish(output, null, null);
//	}
//
//	@GET
//	@Path("ethportlink/{assetid}")
//	@Produces("application/json")
//	public Response restoreControllerToPortLink(@PathParam("assetid")String assetid,@Context HttpHeaders headers, @Context HttpServletRequest hReq, @Context UriInfo uriInfo){
//		EntityResponse response = new EntityResponse("restoreControllerToPortLink", assetid, uriInfo, headers, hReq);
//		try {
//			Map<String, Map<String,String>> result = new HashMap<>();
//			ctrlToPortLink(assetid, response, result);
//			Map<String, String> linkResult = result.get(assetid);
//			JSONObject jsonResult = new JSONObject();
//			for(Map.Entry<String, String> entry: linkResult.entrySet()){
//				jsonResult.put(entry.getKey(), entry.getValue());
//			}
//			Entity resResult = new Entity("", "", assetid);
//			resResult.set("linkeRes", jsonResult.toString());
//			response.setResult(new EntityResult(resResult));
//			response.setStatusMessage(PaasStatus.OK, "operation done");
//		} catch (Exception e) {
//			LOG.ERROR(this, "error restore eth-port link "+e.getMessage());
//		}
//		return response.finish("json");
//	}
//
//	@POST
//	@Path("batchethportlink")
//	@Produces("application/json")
//	@Consumes("text/plain")
//	public Response batchRestoreControllerToPortLink(String assets,@Context HttpHeaders headers, @Context HttpServletRequest hReq, @Context UriInfo uriInfo){
//		EntityResponse entityResponse = new EntityResponse("batchethportlink", null, uriInfo, headers, hReq);
//		if(StringUtils.isNotBlank(assets)){
//			String [] assetArray = assets.split("\\s+|,");
//			LOG.INFO(this, "num of assets "+assetArray.length);
//			Map<String, Map<String,String>> result = new HashMap<>();
//			for(String asset : assetArray){
//				try {
//					ctrlToPortLink(asset, entityResponse, result);
//				} catch (Exception e) {
//					LOG.ERROR(this, e, "failure to restore eth-port link for asset "+asset);
//				}
//			}
//			JSONObject jsonResult = new JSONObject();
//			for(Map.Entry<String, Map<String, String>> entry: result.entrySet()){
//				String asset = entry.getKey();
//				JSONObject macPort = new JSONObject();
//				for(Map.Entry<String, String> mEntry: entry.getValue().entrySet()){
//					macPort.put(mEntry.getKey(), mEntry.getValue());
//				}
//				jsonResult.put(asset, macPort);
//			}
//
//			Entity resResult = new Entity("", "", "");
//			resResult.set("linkeRes", jsonResult.toString());
//			entityResponse.setResult(new EntityResult(resResult));
//			entityResponse.setStatusMessage(PaasStatus.OK, "operation done");
//		}
//		return entityResponse.finish("json", null, null);
//
//	}
//
//	/*
//	@POST
//	@Path("easydashboard")
//	@Produces({MediaType.APPLICATION_JSON})
//	public Response easyDashboard(@FormParam("source_url")String sourceUrl,@FormParam("headers")String requestHeaders,@FormParam("method")String method,@FormParam("body")String body,
//			@FormParam("dest_url")String destUrl,@FormParam("index_name")String indexName,@FormParam("cron")String cron,@FormParam("op")String op,@FormParam("jsonpath")String json_path,
//			@QueryParam("output")String output,@Context HttpHeaders headers, @Context HttpServletRequest hReq, @Context UriInfo uriInfo){
//		String page = "/dashboard/tools/easydashboard.jsp";
//		EntityResponse response = new EntityResponse("easydashboard", indexName, uriInfo, headers, hReq);
//		String command_path = "/home/xiwhuang/reparoutils/active/bin/easy_dashboard";
//
//		String script = command_path;
//
//		if(StringUtils.isNotBlank(op)){
//			script += " -op "+op;
//		}else{
//			response.setStatusMessage(PaasStatus.ACCEPTED, "");
//			return response.finish(output, null, page);
//		}
//
//		if(StringUtils.isNotBlank(sourceUrl)){
//			script += " -source_url "+sourceUrl;
//		}
//
//		if(StringUtils.isNotBlank(method)){
//			script += " -method "+method;
//		}
//
//		if(StringUtils.isNotBlank(requestHeaders)){
//			script += " -headers \""+requestHeaders+"\"";
//		}
//
//		if(StringUtils.isNotBlank(body)){
//			script += " -body \""+body+"\"";
//		}
//
//		if(StringUtils.isNotBlank(destUrl)){
//			script += " -dest_url "+destUrl;
//		}
//
//		if(StringUtils.isNotBlank(indexName)){
//			script += " -index_name "+indexName;
//		}
//
//		if(StringUtils.isNotBlank(cron)){
//			script += " -cron '"+cron+"'";
//		}
//		if(StringUtils.isNotBlank(json_path)){
//			script += " -json_path "+json_path;
//		}
//
//		LOG.INFO(this, "easydashboard command "+script);
//		ShellTask shellTask = new ShellTask();
//		TaskContext taskContext = new TaskContextImpl();
//        Map<String,Object> taskForm = new HashMap<>();
//        taskForm.put("target","reparo-metrics-1093645.stratus.slc.ebay.com");
//        taskForm.put("script", "chmod 666 /home/xiwhuang/dashboard_*.log");
//        taskForm.put("username",PaasContext.getProperty("easydashboard.user", "relmgmt"));
//        taskForm.put("password",PaasContext.getProperty("easydashboard.user", "relmgmt"));
//        taskForm.put("usesudo", "true");
//        taskForm.put("includeexitcode","true");
//        try {
//        	 ((TaskContextImpl) taskContext).setTaskFormProperties(taskForm);
//        	 shellTask.validateInput(taskContext);
//             TaskExecutionResult chmodResult = shellTask.process(null,null);
//             LOG.INFO(this, "chmod result "+chmodResult.getResult());
//             taskForm.put("script",script);
//             ((TaskContextImpl) taskContext).setTaskFormProperties(taskForm);
//        	 shellTask.validateInput(taskContext);
//             TaskExecutionResult shelloutput = shellTask.process(null,null);
//             LOG.INFO(this, "response of script "+shelloutput.getResult());
//             JsonParser jsonParser = new JsonParser();
//             try {
//            	 JsonObject pJsonObject = jsonParser.parse(shelloutput.getResult()).getAsJsonObject();
//            	 if(pJsonObject.has("errorMessage")){
//            		 response.setStatusMessage(PaasStatus.OK, pJsonObject.get("errorMessage").getAsString());
//            	 }
//			} catch (Exception e) {
//				 response.setStatusMessage(PaasStatus.ERROR, "failure to "+op+" "+indexName);
//			}
//
//		} catch (Exception e) {
//			LOG.ERROR(this, e,"error");
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//
//		return response.finish(output, null, page);
//
//	}*/
//
//
//	private void ctrlToPortLink(String assetid, EntityResponse response,Map<String, Map<String,String>> result){
//		EntityResult networkControlers = StateServer.getInstance().getNetworkControllerOfAsset(assetid);
//		if(null != networkControlers && networkControlers.getTotalNum() > 0){
//			List<Entity> brokenNetworkCtrl = new ArrayList<>();
//			for(Entity netctrl : networkControlers.getResult()){
//				String ifLink = netctrl.get(StateConstants.NETWORK_CONTROLLER_IFLINK);
//				String nic = netctrl.getName();
//				if(!StringUtils.equalsIgnoreCase(ifLink, "false")){
//					EntityResult portResult = StateServer.getInstance().getNetworkPortsofAssetForNic(assetid, nic);
//					if(null == portResult || null == portResult.getResult() || portResult.getTotalNum() == 0){
//						brokenNetworkCtrl.add(netctrl);
//					}
//				}
//			}
//			EntityResult nsEntityResult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, SOURCE.DEFAULT);
//			String ns = nsEntityResult.getTotalNum() == 1 ? nsEntityResult.getFirst().getName() :  null;
//			NetworkControllerPortSyncTask task = new NetworkControllerPortSyncTask();
//			task.restoreAssetNetworkRelationship(assetid, brokenNetworkCtrl, ns, result, response.getUser());
//		}
//	}
//
//	@GET
//    @Path("testjira/{info}")
//    @Produces("application/json")
//    public Response hvlist(@PathParam("info") final String info, @Context HttpHeaders headers, @Context HttpServletRequest request,
//            @Context UriInfo uriInfo) throws Exception {
//        final EntityResponse r = new EntityResponse("testjira", "testjira", uriInfo, headers, request);
//
//
//        int days = JiraClient.getJiraClient().openDays("CLCM-5044");
//        EntityResult ii = JiraClient.getJiraClient().findOpenTickets(info);
//        LOG.INFO(this, ii.toString() + days);
//        final List<Entity> results = new LinkedList<Entity>();
//        EntityResult entityResult = new EntityResult();
//
//        entityResult.setResult(results);
//        r.setResult(entityResult);
//        r.getStatus().setStatusCode(PaasStatus.OK);
//        return r.finish("json", null, null);
//
//    }
//}
