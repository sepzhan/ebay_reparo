package com.ebay.cloud.reparo.api.v2;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.Consumes;
import javax.ws.rs.DefaultValue;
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

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.RateLimiterService;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.index.BuildBreakfix;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
@SwaggerDefinition(tags = @Tag(name = "Ping",
        description = "Reachability checks (ping) against a single target or a bulk list of targets."))
@Api(value = "/v2/ping", tags = "Ping")
@Path("/v2/ping")
public class Ping {
	@GET
	@Path("{target}")
	@Produces("application/json")
	public Response asset(@PathParam("target") final String target,
			@DefaultValue("1") @QueryParam("retries") final Integer retries, @QueryParam("port") final Integer port,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Ping", target, uriInfo, headers, request);
		Boolean inWhiteList = false;
		List<String> users = PaasContext.getListProperty("reparo.ping.rate.limit.whitelist.users");
		if (users != null && !users.isEmpty()) {
			for (String user : users) {
				if (StringUtils.equalsIgnoreCase(r.getUser(), user)) {
					inWhiteList = true;
					break;
				}
			}
		}

		try {
			if (inWhiteList || RateLimiterService.instance().tryAcquireByLimiterName(RateLimiterService.LIMITER_API_PING)) {
				Entity entity = new Entity("Ping", "PingCheck", target);

				NetworkUtil.pingAndTelnet(target, null, 1, entity);

				EntityResult result = new EntityResult();
				List<Entity> entities = new ArrayList<>();
				entities.add(entity);
				result.setResult(entities);
				r.setResult(result);
				r.getStatus().setStatusCode(PaasStatus.OK);
			} else {
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				r.setStatusMessage(PaasStatus.BADREQUEST, "Rate limit");
			}
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		r.setLabel(target);
		return r.finish("json", callback, null);
	}
	
	
	@POST    
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response ping(
    		String input,	
			@QueryParam("page") String page, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Ping", "bulk", uriInfo, headers, request);
		ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
        String comments = inputs.get("targets").asText();
        if(StringUtils.isBlank(comments)){
        	r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
			r.setStatusMessage(PaasStatus.BADREQUEST, "targets is empty");
        }else{
        	String[] ips = comments.split(",");
        	
            if(ips==null || ips.length==0){
            	r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
    			r.setStatusMessage(PaasStatus.BADREQUEST, "targets is empty");
            }else if(ips.length>100){
            	r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
    			r.setStatusMessage(PaasStatus.BADREQUEST, "targets list too long, please limit to <=100 ips.");
            }else{
            	
        		if(!RateLimiterService.instance().tryAcquireByLimiterName(RateLimiterService.LIMITER_API_PING_BULK)){
        			r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
    				r.setStatusMessage(PaasStatus.BADREQUEST, "Rate limit");
        		}else{
        			List<Future<String>> futuresList = new ArrayList<Future<String>>();        			
        			ExecutorService executor = PaasContext.newBlockingThreadPool(30, 300000);
        			
        			try {
        				for(int i=0; i<ips.length; i++){
        					final String ip = ips[i];
        					Future<String> future = executor.submit(new Callable<String>() {
        						
	        	                public String call() throws Exception {
	        	                    Process proc = null;
	        	                    try {
	        	                        proc = java.lang.Runtime.getRuntime().exec("ping -c 1 " + ip);
	        	                        int returnVal = proc.waitFor();
	        	                        return ip+">>"+new Boolean(returnVal==0);
	        	                    } catch (Exception e) {
	        	                        LOG.DEBUG(NetworkUtil.class, "Failed ping -c 1 " + 
	        	                            ip + " Proc error: " + 
	        	                            (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
	        	                    } finally {
	        	                        try {
	        	                            if (proc != null) {
	        	                                proc.destroy();
	        	                            }
	        	                        } catch (Exception pe) {
	        	                            //ignore
	        	                        }
	        	                    }
	        	                    return ip+">>"+new Boolean(false);
	        	                }
	        	            });
        					futuresList.add(future);
        				}
        				executor.shutdown();
        				List<Entity> entities = new ArrayList<>();
        				for (Future<String> future : futuresList) {
        					try {
        						String result = future.get(120, TimeUnit.SECONDS);
        						String[] re =result.split(">>");        						
        						Entity e = new Entity("Ping", "PingCheck", re[0]);
    							e.set("result", re[1]);
        						entities.add(e);
        					} catch (Exception ignore) {}
        				}
        				
        				EntityResult result = new EntityResult();
        				result.setResult(entities);
        				r.setResult(result);
        				r.getStatus().setStatusCode(PaasStatus.OK);
        	            
        	        } catch (Exception e) {
        	        	LOG.ERROR(NetworkUtil.class, "Bulk ping api failed:"+ips+e.getMessage());
        	        	r.getStatus().setStatusCode(PaasStatus.ERROR);
        				r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        	        } finally {
        	        	for (Future<String> future : futuresList) {
	        	            if (future != null && !future.isDone()) {
	        	                future.cancel(true);
	        	            }
        	        	}
        	            executor.shutdownNow();
        	        }
        		}
            }
        }
        		
		return r.finish("json", callback, null);
	}
	
	
	
	@POST    
	@Path("bulk")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response pingBulk(
    		String input,	
			@QueryParam("page") String page, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("Ping", "bulk", uriInfo, headers, request);
		ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
        String comments = inputs.get("targets").asText();        
        int retry = 1;
        try {
        	String count = inputs.get("retries").asText();
        	retry = Integer.parseInt(count);
        }catch(Exception ignore) {}
        if(retry<=0) {
        	retry = 1;
        }
        
        if(StringUtils.isBlank(comments)){
        	r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
			r.setStatusMessage(PaasStatus.BADREQUEST, "targets is empty");
        }else{
        	String[] ips = comments.split(",");
        	
            if(ips==null || ips.length==0){
            	r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
    			r.setStatusMessage(PaasStatus.BADREQUEST, "targets is empty");
            }else{            
        		if(!RateLimiterService.instance().tryAcquireByLimiterName(RateLimiterService.LIMITER_API_PING_BULK)){
        			r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
    				r.setStatusMessage(PaasStatus.BADREQUEST, "Rate limit");
        		}else{
        			List<Future<String>> futuresList = new ArrayList<Future<String>>();        			
        			ExecutorService executor = PaasContext.newFixedThreadPool(100, 300000);
        			
        			try {
        				for(int i=0; i<ips.length; i++){
        					final String ip = ips[i];
        					final int retryCount = retry;
        					Future<String> future = executor.submit(new Callable<String>() {
        						
	        	                public String call() throws Exception {
	        	                    Process proc = null;
	        	                    try {
	        	                    	if(!Validator.isIPAddress(ip)) {
	        	                    		return ip+">>"+new Boolean(false); 
	        	                    	}	        	     	        	                    	
	        	                    	for(int j=0; j<retryCount; j++) {
		        	                        proc = java.lang.Runtime.getRuntime().exec("ping -c 1 -W 8 " + ip);
		        	                        boolean returnVal = proc.waitFor(5, TimeUnit.SECONDS);
		        	                        try {
		        	                            if (proc != null) {
		        	                                proc.destroy();
		        	                            }
		        	                        } catch (Exception ignore) {}
		        	                        if(returnVal) {
		        	                        	return ip+">>"+new Boolean(true);
		        	                        }
	        	                    	}	        	                    	
	        	                    } catch (Exception e) {
	        	                        LOG.DEBUG(NetworkUtil.class, "Failed ping -c 1 " + 
	        	                            ip + " Proc error: " + 
	        	                            (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
	        	                    } finally {
	        	                        try {
	        	                            if (proc != null) {
	        	                                proc.destroy();
	        	                            }
	        	                        } catch (Exception pe) {
	        	                            //ignore
	        	                        }
	        	                    }
	        	                    return ip+">>"+new Boolean(false);
	        	                }
	        	            });
        					futuresList.add(future);
        				}
        				executor.shutdown();
        				List<Entity> entities = new ArrayList<>();
        				for (Future<String> future : futuresList) {
        					try {
        						String result = future.get(10, TimeUnit.SECONDS);
        						String[] re =result.split(">>");        						
        						Entity e = new Entity("Ping", "PingCheck", re[0]);
    							e.set("result", re[1]);
        						entities.add(e);
        					} catch (Exception ignore) {}
        				}
        				
        				EntityResult result = new EntityResult();
        				result.setResult(entities);
        				r.setResult(result);
        				r.getStatus().setStatusCode(PaasStatus.OK);
        	            
        	        } catch (Exception e) {
        	        	LOG.ERROR(NetworkUtil.class, "Bulk ping api failed:"+ips+e.getMessage());
        	        	r.getStatus().setStatusCode(PaasStatus.ERROR);
        				r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
        	        } finally {
        	        	for (Future<String> future : futuresList) {
	        	            if (future != null && !future.isDone()) {
	        	                future.cancel(true);
	        	            }
        	        	}
        	            executor.shutdownNow();
        	        }
        		}
            }
        }
        		
		return r.finish("json", callback, null);
	}

}
