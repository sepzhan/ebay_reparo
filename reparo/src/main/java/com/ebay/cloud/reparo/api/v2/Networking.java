package com.ebay.cloud.reparo.api.v2;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.Consumes;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringEscapeUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.http.HttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import org.springframework.http.MediaType;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.messaging.kafka.KafkaProducerInitializer;
import com.ebay.cloud.reparo.messaging.kafka.KafkaRheosProducerManager;
import com.ebay.cloud.reparo.messaging.kafka.KafkaTapperAlertConsumer;
import com.ebay.cloud.reparo.network.PortAutomationManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.CustomHttpClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
import net.sf.json.JSONObject;
@SwaggerDefinition(tags = @Tag(name = "Networking",
        description = "Switch-port status and port bounce, Salt minion status and Redfish (BMC) status for a target."))
@Api(value = "/v2/networking", tags = "Networking")
@Path("/v2/networking")
public class Networking {
//	@GET
//	@Path("echo/{message}")
//	// @Produces("application/json")
//	@Produces("text/plain")
//	public Response echo(@PathParam("message") final String message) {
//		String respMessage = StringEscapeUtils.escapeHtml(message);
//		return Response.status(Status.OK).entity(respMessage).build();
//	}

//	@POST
//	@Path("tapper/alert")
//	@Consumes("application/json")
//	@Produces("application/json")
//	public Response send(final String alert) {
//		String res = KafkaTapperAlertConsumer.processTapperAlert(alert);
//		// ObjectNode resp = new ObjectNode(JsonNodeFactory.instance);
//		// resp.put("acknowledged", true);
//		// resp.put("jobId", jobId);
//		return Response.status(Status.OK).entity(res).build();
//	}

	@GET
	@Path("port/status/{target}")
	@Produces("application/json")
	public Response portStatusAPI(
			@PathParam("target") final String target/*
													 * mac address or host name
													 */, @QueryParam("includeVlan") final Boolean includeVlan,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("CheckPortStatus", target, uriInfo, headers, request);
		try {
			/*
			Entity entity = new Entity("Networking", "PostStatus", target);
			ObjectNode res = PortAutomationManager.instance().getPortStatus(target);
			if(includeVlan != null && includeVlan) {
				res.put("vlans", PortAutomationManager.instance().getVlans(target));
			}
			entity.set("status", res.toString());
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			*/
			
			Entity entity = new Entity("Networking", "PostStatus", target);
			String response = "{\"mac\":\""+target+"\",\"switch\":\"not found in cms\",\"port\":\"not found in cms\"}";
			CustomHttpClient client = null;
			String switchId = null;
			String portId = null;
	    	try{
	    		String switchLable = StateServer.getInstance().getPortLabelByMac(target, 
		                StateServer.SOURCE.DEFAULT);	
				if(StringUtils.isNotBlank(switchLable) && switchLable.contains(":")) {
					switchId = switchLable.split(":")[0].trim();
					portId = switchLable.split(":")[1].trim();							
					response = "{\"mac\":\""+target+"\",\"switch\":\""+switchId+"\",\"port\":\""+portId+"\"}";
					try {
				    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);			    	
				    	HttpGet nRequest = new HttpGet("https://api.nla.vip.ebay.com/v3/devices/"+URLEncoder.encode(switchId, "UTF-8")+"/interfaces/"+URLEncoder.encode(portId, "UTF-8"));			        			       
				        nRequest.addHeader("content-type", "application/json; charset=UTF-8");
				        nRequest.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
				        nRequest.addHeader("X-API-KEY", "8991b922-e2c4-4c50-a863-10efb9191d97");				        
				        HttpResponse resp = client.execute(nRequest); 
				        String content = EntityUtils.toString(resp.getEntity());
				        JsonObject o = new JsonParser().parse(content).getAsJsonObject();
				        if(!o.has("interfaces")) {
				        	response = "{\"mac\":\""+target+"\",\"switch\":\""+switchId+"\",\"port\":\""+portId+"\",\"state\":\"not found by network devices api\"}";				        	
				        }else {
				        	JsonArray array = o.get("interfaces").getAsJsonArray();
					        boolean found = false;
					        if(array!=null && array.size()>0) {
					        	for(int i=0;i<array.size();i++) {
					        		JsonObject p = array.get(i).getAsJsonObject();
					        		if (StringUtils.equalsIgnoreCase(p.get("name").getAsString(), portId)) {
					        			p.addProperty("mac", target);
					        			p.addProperty("switch", switchId);
					        			p.addProperty("port", portId);
						        		response = p.toString();
						        		found = true;
						        		break;
						        	}
					        	}
					        }	
					        if(!found) {
					        	response = "{\"mac\":\""+target+"\",\"switch\":\""+switchId+"\",\"port\":\""+portId+"\",\"state\":\"not found by network devices api\"}";
					        }
				        }
					}catch(Exception e) {
						response = "{\"mac\":\""+target+"\",\"switch\":\""+switchId+"\",\"port\":\""+portId+"\",\"state\":\"exception occurred: "+e.getMessage()+"\"}";
					}
				}
		        
	    	}catch(Exception ignore){
	    		
	    	}finally {
	    		if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
	    	}
			
			entity.set("status", response);			
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, "Get port status failed for "+target+" : "+e.getMessage());
		}
		return r.finish("json", callback, null);
	}
	
	
	
	@GET
	@Path("salt/status/{target}")
	@Produces("application/json")
	public Response saltStatusAPI(
			@PathParam("target") String target, @QueryParam("includeVlan") final Boolean includeVlan,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("CheckPortStatus", target, uriInfo, headers, request);
		try {
			
			boolean needPingCheck = true;
			if(Validator.isAsset(target.toUpperCase())) {
				target = SaltManager.getInstance().buildMinosUrl(target);
				needPingCheck = false;
			}
			Entity entity = new Entity("Networking", "SaltStatus", target);			
			String response = "{\"target\":\""+target+"\",\"salt ping\":\"offline\",\"uname -a\":\"no response\"}";
			try{
	    		//Boolean saltIsOnline = SaltManager.getInstance().miniosIsOnline(target);
	    		SaltManager salt = SaltManager.getInstance();
				if (!needPingCheck || NetworkUtil.ping(target, 2)) {					
					PaasResponse p = new PaasResponse("saltStatus", target, null, null, null);
					HashMap<String, String> smap = SaltManager.getInstance().checkSaltStatus(p, target);
					if (StringUtils.equalsIgnoreCase("online", smap.get(target))) {						
		       		 	String jobId = salt.getJobId(target, "uname -a");
		       		 	if(StringUtils.isNotBlank(jobId)){
							JSONObject jobResult = SaltManager.getInstance().getJobResult(target, jobId, 10);
							String resp = SaltManager.getInstance().extractJobResult(jobResult.toString());
							response = "{\"target\":\""+target+"\",\"salt ping\":\"online\",\"uname -a\":\""+resp+"\"}";
						}else {
		                	response = "{\"target\":\""+target+"\",\"salt ping\":\"online\",\"uname -a\":\"no response\"}";
		                }
					}else if (StringUtils.containsIgnoreCase(target, ".stratus.")) {	
						target = StringUtils.replace(target, ".stratus", "");
						p = new PaasResponse("saltStatus", target, null, null, null);
						smap = SaltManager.getInstance().checkSaltStatus(p, target);
						if (StringUtils.equalsIgnoreCase("online", smap.get(target))) {						
			       		 	String jobId = salt.getJobId(target, "uname -a");
			       		 	if(StringUtils.isNotBlank(jobId)){
								JSONObject jobResult = SaltManager.getInstance().getJobResult(target, jobId, 10);
								String resp = SaltManager.getInstance().extractJobResult(jobResult.toString());
								response = "{\"target\":\""+target+"\",\"salt ping\":\"online\",\"uname -a\":\""+resp+"\"}";
							}else {
			                	response = "{\"target\":\""+target+"\",\"salt ping\":\"online\",\"uname -a\":\"no response\"}";
			                }
						}
					}
				}	    		
	    	}catch(Exception ignore){
	    		
	    	}finally {
	    		
	    	}
			
			entity.set("status", response);			
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, "Get salt status failed for "+target+" : "+e.getMessage());
		}
		return r.finish("json", callback, null);
	}
	
	
	@GET
	@Path("port/bounce/{target}")
	@Produces("application/json")
	public Response portBounceAPI(
			@PathParam("target") final String target,
			@QueryParam("includeVlan") final Boolean includeVlan,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("PortBounce", target, uriInfo, headers, request);
		try {
			Entity entity = new Entity("Networking", "PortBounce", target);
			String response = null;
			CustomHttpClient client = null;
	    	try{
	    		String switchLable = StateServer.getInstance().getPortLabelByMac(target, 
		                StateServer.SOURCE.DEFAULT);	
				if(StringUtils.isNotBlank(switchLable) && switchLable.contains(":")) {
					String switchId = switchLable.split(":")[0].trim();
					String portId = switchLable.split(":")[1].trim();
					final String body="{\"device\":\""+switchId+"\", \"port\":\""+portId+"\"}";
			    	client = NetworkUtil.getHttpClient(NetworkUtil.DATA_TIMEOUT, false);			    	
			        HttpPost nRequest = new HttpPost("https://api.nla.vip.ebay.com/v3/bmc");
			        StringEntity params =new StringEntity(body);			        
			        nRequest.addHeader("content-type", "application/json; charset=UTF-8");
			        nRequest.addHeader("Accept", MediaType.APPLICATION_JSON.toString());
			        nRequest.addHeader("X-API-KEY", "8991b922-e2c4-4c50-a863-10efb9191d97");	
			        nRequest.setEntity(params);
			        HttpResponse resp = client.execute(nRequest); 
			        String content = EntityUtils.toString(resp.getEntity());
			        JsonObject o = new JsonParser().parse(content).getAsJsonObject();
			    	response = o.get("response").getAsString();			        
				}else {
					throw new Exception("switch and port label not found in cms for "+target);
				}
		        
	    	}finally {
	    		if (client != null) {
					try {
						client.cleanup();
					} catch (Exception ioe) {}
				}
	    	}
			
			entity.set("status", response);
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, "Bounce port failed for "+target+" : "+e.getMessage());
		}
		return r.finish("json", callback, null);
	}
	
	
	@GET
	@Path("redfish/status/{target}")
	@Produces("application/json")
	public Response redfishStatusAPI(
			@PathParam("target") final String target/*
													 * mac address or host name
													 */, @QueryParam("includeVlan") final Boolean includeVlan,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		final EntityResponse r = new EntityResponse("CheckPortStatus", target, uriInfo, headers, request);
		try {
			Entity entity = new Entity("Networking", "RedfishStatus", target);
			String allStatus = BMC.exeCommonRedfishCommand(target, "Systems -1", 15, 1);
			String cmd1 = "power status";
			String cmd2 = "fru print 0 |grep -m 1 \"Product Serial\"";
			String cmd3 = "lan print |grep -i 'Mac Address'";
			String cmd4 = "sel time get";
			String cmd5 = "sel elist |tail -3";
			String res1 = BMC.exeCommonIPMICommandWithRedfish(target, cmd1, 15, 1);
			String res2 = BMC.exeCommonIPMICommandWithRedfish(target, cmd2, 15, 1);
			String res3 = BMC.exeCommonIPMICommandWithRedfish(target, cmd3, 15, 1);
			String res4 = BMC.exeCommonIPMICommandWithRedfish(target, cmd4, 15, 1);
			String res5 = BMC.exeCommonIPMICommandWithRedfish(target, cmd5, 15, 1);
			
			String res = cmd1+" >>> <pre>"+res1+"</pre><br>"
			+cmd2+" >>> <pre>"+res2+"</pre><br>"
			+cmd3+" >>> <pre>"+res3+"</pre><br>"
			+cmd4+" >>> <pre>"+res4+"</pre><br>"
			+cmd5+" >>> <pre>"+res5+"</pre><br>"
			+"Systems -1 >>> <pre>"+allStatus+"</pre>";
			entity.set("status", res);
			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(entity);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}
}
