package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cmscleanup.CMSCleanupDao;
import com.ebay.cloud.reparo.cmscleanup.UserDays;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.dns.PtrRecord;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.MiniOSIPMITool;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.lbms.LbmsRest;
import com.ebay.cloud.reparo.payload.DBStorageManager;
import com.ebay.cloud.reparo.proctor.ProctorManager;
import com.ebay.cloud.reparo.salt.SaltManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;

@Path ("/cmscleanup")
public class CMSCleanup {
	
	
	@lombok.Generated
    /**
     * Execute action for cleanup 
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
    @Path("action")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response doCleanupAction(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {

    	 EntityResponse r = new EntityResponse("doCleanupAction", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);
    	 
    	 /*if (!StringUtils.containsIgnoreCase("jingzhang1,svenumbaka,knikolov,_REPARO_ADMIN",r.getUser())) {
    		 r.getStatus().setMessage("Action execution failure: " + r.getUser()+" has no access.");
             return r.finish(callback);
         }*/

        try {
        	boolean result = false;
        	String message = "";
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String ip = inputs.get("ip").asText();
            String fqdn = inputs.get("fqdn").asText();
            String action = inputs.get("action").asText();
            if(StringUtils.equalsIgnoreCase(action, "poweroff") || StringUtils.equalsIgnoreCase(action, "wipeOs")) {
            	result = false;
            	Entity lom = StateServer.getInstance().getLomFromNodeServer(ip);
            	if(lom!=null) {
	    			String lomip = lom.get("resourceId");
	    			String assetId = lom.get("assetid");
	    			String serial0 = lom.get("serial");
	            	if(StringUtils.isNotBlank(lomip)) {
	            		if(NetworkUtil.ping(lomip, 1)){
	        				String command = "fru print 0 |grep -m 1 \"Product Serial\"";
	        				String response = BMC.exeCommonIPMICommand(lomip, command, 15, 1);
	        				int end = response.indexOf("\n")>-1?response.indexOf("\n"):response.length();        				
	            			if(StringUtils.isNotBlank(response) && response.indexOf(":")>0 && response.indexOf(":")<end-1){
	            				String serial = response.substring(response.indexOf(":")+1, end).trim();
	            				if(StringUtils.isNotBlank(serial0) && serial.equalsIgnoreCase(serial0)){
	            					 if(StringUtils.equalsIgnoreCase(action, "poweroff")){
		            					String localIpmiResp = BMC.exeCommonIPMICommand(lomip, "chassis bootdev pxe", 15, 1);
		    	        				if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("device to pxe")){
		    	        	            	localIpmiResp = BMC.exeCommonIPMICommand(lomip, "chassis power reset", 15, 1);
		    	        	            	if(localIpmiResp!=null && localIpmiResp.toLowerCase().contains("control: reset")){
		    	        	            		result = true;
		    	        	            	}else {
		    	        	            		message = "turn off failed ("+localIpmiResp+")";
		    	        	            	}
		    	        	            }else {
		    	        	            	message = "turn off failed ("+localIpmiResp+")";
		    	        	            }
	            					 }else if(StringUtils.equalsIgnoreCase(action, "wipeOs")){
	            						 
	            						 
	            						 /////////////////////////
	            						 
	            						 if(StringUtils.isNotBlank(assetId)) {
											try {
												EntityResult resultA = StateServer.getInstance().asset(null, assetId,
														StateServer.SOURCE.DEFAULT);
												if (resultA != null && resultA.getSingle() != null) {
													Entity entity = resultA.getSingle();
													String rackId = entity.contains(StateConstants.RACKID)
															? entity.get(StateConstants.RACKID)
															: StateServer.getInstance().getRack(assetId, SOURCE.CMS);
													String manufacturer = entity.contains(StateConstants.MANUFACTURER)
															? entity.get(StateConstants.MANUFACTURER)
															: "";
													String mac = entity.contains(StateConstants.MAC)
															? entity.get(StateConstants.MAC)
															: "";
													String ethmac = entity.contains(StateConstants.ETHMAC)
															? entity.get(StateConstants.ETHMAC)
															: "";

													BMC bmc = new BMC(rackId, assetId, manufacturer, mac, ethmac, null,
															lomip, null);
													String ethip = bmc.getETHMACIP();
													if (bmc.inMinios(true, ethip)) {
														Boolean saltIsOnline = SaltManager.getInstance()
																.miniosIsOnline(assetId);
														LOG.INFO(CMSCleanup.class, "wipeos salt check>>>"+saltIsOnline);
														if (StringUtils.isNotBlank(ethip) || saltIsOnline) {
															String cmd = "scrub.sh";
															String args = "-o full-format -s "+serial0;
															String resp = null;
															int retry = 0;
															while (retry < 2) {
																if (saltIsOnline) {
																	resp = SaltManager.getInstance()
																			.runLocalShortJob(assetId, cmd, args, 30);
																	LOG.INFO(CMSCleanup.class, "wipeos salt resp>>>"+resp);
																	if(StringUtils.containsIgnoreCase(resp, "No bootable disks found") || StringUtils.containsIgnoreCase(resp, "Starting scrub/reconfig operation") || StringUtils.containsIgnoreCase(resp, "finished at")) {
																		result = true;
																		break;
																	}
																}
																MiniOSIPMITool miniostool = new MiniOSIPMITool(lomip,
																		ethip);
																String resp2 = miniostool.sshMiniosExec(command, args, 10,
																		false);
																if(StringUtils.containsIgnoreCase(resp2, "No bootable disks found") || StringUtils.containsIgnoreCase(resp2, "Starting scrub/reconfig operation") || StringUtils.containsIgnoreCase(resp2, "finished at")) {
																	result = true;
																	break;
																}
																retry++;
																Thread.sleep(3000);
															}
															if(!result) {
																message = "execution failed: "+resp;
															}else {
																try {
																	DBAccess.update("insert into reparo_cmscleanup_os_wipe_log (ip,count) values ('"+lomip+"',1)");
																} catch (Exception e) {
																	LOG.ERROR(CMSCleanup.class, "insert reparo_cmscleanup_os_wipe_log error, "+e.getMessage());
																}
															}
														}else {
															message = "both salt and ssh are not available";
														}
														
													}else {
														String powerStatus = BMC.exeCommonIPMICommand(lomip, "power status", 15, 2);
											            
											            if(StringUtils.containsIgnoreCase(powerStatus, "power is o")){
															String localIpmiResp = BMC.exeCommonIPMICommand(lomip, "chassis bootdev pxe", 15, 2);
							    	        				if(StringUtils.containsIgnoreCase(localIpmiResp,"device to pxe")){
							    	        					if(StringUtils.containsIgnoreCase(response, "power is on")){
							    	        						localIpmiResp = BMC.exeCommonIPMICommand(lomip, "chassis power reset", 15, 2);
							    	        						if(StringUtils.containsIgnoreCase(localIpmiResp, "control: reset")){
								    	        	            		message = "asset is not in minios, pxeboot triggerd, please wait one hour to retry";
								    	        	            	}else {
								    	        	            		message = "asset is not in minios and pxeboot failed ("+localIpmiResp+")";
								    	        	            	}
							    	        					}else {
							    	        						localIpmiResp = BMC.exeCommonIPMICommand(lomip, "power on", 15, 2);
							    	        						if(StringUtils.containsIgnoreCase(localIpmiResp, "control: up")){
								    	        	            		message = "asset is not in minios, pxeboot triggerd, please wait one hour to retry";
								    	        	            	}else {
								    	        	            		message = "asset is not in minios and pxeboot failed ("+localIpmiResp+")";
								    	        	            	}
							    	        					}
							    	        	            	
							    	        	            }else {
							    	        	            	message = "asset is not in minios and pxeboot failed ("+localIpmiResp+")";
							    	        	            }
											            }else {
											            	message = "not able to wipe os as asset lom is not working ("+response+")";
											            }
													}

												}else {
													message = "asset not found";
												}
											} catch (Exception xe) {
												message = "error: "+xe.getMessage();
											}
	            						 
	            						 }else {
	            							 message = "asset not found";
	            						 }
	            						 
	            						 
	            						 /////////////////////////
	            						 
	            						 
	            						 
	            					 }else {
	            						 message = action+" not supported";
	            					 }
	            				}else {
	            					message = "#serial "+serial+" not match with cms value "+ serial0;
	            				}
	            			}else {
	            				message = "#serial not found";
	            			}
		            	}else {
		            		message = "lomip("+lomip+") not pingable";
		            	}
	            	}else {
	            		message = "lomip not found";
	            	}
            	}else {
            		message = "lom not found";
            	}
            	//result = true;
            }else if(StringUtils.equalsIgnoreCase(action, "deleteLb")) {
            	LbmsRest client = new LbmsRest(null, null, AuthManager.getInstance().getAuthToken(), null);
            	result = client.removeLBEntriesByIP(ip);
            	//result = true;
            }else if(StringUtils.equalsIgnoreCase(action, "deleteDns")) {
            	result = DnsClient.getInstance().removeDns(fqdn, ip);
            	if(result) {
            		result = result & DnsClient.getInstance().removeDnsPtr(fqdn, ip);
            	}
            	try {
	            	EntityResult rNet = StateServer.getInstance().networkAddressExtends(ip, StateServer.SOURCE.DEFAULT);
	            	if(rNet!=null && rNet.getResult()!=null && rNet.getResult().size()>0) {
	            		r.setFilter("");
	            	}else {
	            		r.setFilter("networkaddress_no_exist");
	            	}
            	}catch(Exception ignore) {}
            	//result = true;
            }else if(StringUtils.equalsIgnoreCase(action, "deleteCompute")) {
            	CMSClientContext context = new CMSClientContext();
    			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
    			context.setUser(r.getUser());
    			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
    			String re = cmsClient.deleteAndBackupEntity("Compute", ip, null, context);
				result = StringUtils.containsIgnoreCase(re, "Succeeded");
				if(!result) {
					message = re;
				}
            }else if(StringUtils.equalsIgnoreCase(action, "deleteNodeServer")) {
            	CMSClientContext context = new CMSClientContext();
    			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
    			context.setUser(r.getUser());
    			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
    			String re = cmsClient.deleteAndBackupEntity("NodeServer", ip, null, context);
				result = StringUtils.containsIgnoreCase(re, "Succeeded");
				if(!result) {
					message = re;
				}
            }else if(StringUtils.equalsIgnoreCase(action, "deleteOsProfileInstance")) {
            	CMSClientContext context = new CMSClientContext();
    			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
    			context.setUser(r.getUser());
    			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
    			String re = cmsClient.deleteAndBackupEntity("OsProfileInstance", ip, null, context);
				result = StringUtils.containsIgnoreCase(re, "Succeeded");
				if(!result) {
					message = re;
				}
            }else if(StringUtils.equalsIgnoreCase(action, "deleteNetworkAddress")) {
            	CMSClientContext context = new CMSClientContext();
    			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
    			context.setUser(r.getUser());
    			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
    			String re = cmsClient.deleteAndBackupEntity("NetworkAddress", ip, null, context);
				result = StringUtils.containsIgnoreCase(re, "Succeeded");
				if(!result) {
					message = re;
				}
            }else if(StringUtils.equalsIgnoreCase(action, "porton")) {
            	String mac = CMSCleanupDao.getPortOffMacByIp(ip);
            	if(StringUtils.isNotBlank(mac)) {
	            	message = NetworkUtil.performPortOperation(mac, "setup", "CHG-12345");
	    			if(StringUtils.equalsIgnoreCase(message, "success")){
	    				DBAccess.update("update reparo_cmscleanup_port_shutdown_log set count=-1 where ip='"+ip+"'");
	    				result = true;
	    			}
            	}else {
            		message = "no eth mac found for ip "+ip;
            	}
            	
            }else if(StringUtils.equalsIgnoreCase(action, "restoreAll")) {
            	CMSClientContext context = new CMSClientContext();
    			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
    			context.setUser(r.getUser());
    			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
    			String re = cmsClient.restoreEntity("NetworkAddress", ip, context);
    			String re0 = cmsClient.restoreEntity("OsProfileInstance", ip, context);
    			String re1 = cmsClient.restoreEntity("NodeServer", ip, context);
    			String re2 = cmsClient.restoreEntity("Compute", ip, context);
    			if(StringUtils.containsIgnoreCase(re, "Succeeded") || StringUtils.containsIgnoreCase(re, "Not able to find")) {
    				if(StringUtils.containsIgnoreCase(re0, "Succeeded") || StringUtils.containsIgnoreCase(re0, "Not able to find")) {
	    				if(StringUtils.containsIgnoreCase(re1, "Succeeded") || StringUtils.containsIgnoreCase(re1, "Not able to find")) {
	    					if(StringUtils.containsIgnoreCase(re2, "Succeeded") || StringUtils.containsIgnoreCase(re2, "Not able to find")) {
	    	    				result = true;
	    	    			}
	        			}
    				}
    			}
    			if(!result) {
    				if(!StringUtils.containsIgnoreCase(re, "Succeeded")){
    					message = re+";";
    				}
    				if(!StringUtils.containsIgnoreCase(re0, "Succeeded")){
    					message += (re0+";");
    				}
    				if(!StringUtils.containsIgnoreCase(re1, "Succeeded")){
    					message += (re1+";");
    				}
    				if(!StringUtils.containsIgnoreCase(re2, "Succeeded")){
    					message += (re2+";");
    				}
					
				}

            }else if(StringUtils.equalsIgnoreCase(action, "deleteAll")) {
            	String cleaned = "";
            	LbmsRest client = new LbmsRest(null, null, AuthManager.getInstance().getAuthToken(), null);
            	result = client.removeLBEntriesByIP(ip);
            	if(!result) {
					message = "[remove LB failed]";
				}else {
					cleaned+="lb,";
	            	CMSClientContext context = new CMSClientContext();
	    			context.setComment(r.getUser() + "@ebay.com:reparo - cms cleanup utility");
	    			context.setUser(r.getUser());
	    			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getCleanupAuth();
	    			String re = cmsClient.deleteAndBackupEntity("Compute", ip, null, context);
					result = StringUtils.containsIgnoreCase(re, "Succeeded");
					if(!result) {
						message = "[remove Compute failed: "+re+"]";
					}else {
						cleaned+="compute,";
		    			re = cmsClient.deleteAndBackupEntity("NodeServer", ip, null, context);
						result = StringUtils.containsIgnoreCase(re, "Succeeded");
						if(!result) {
							message = "[remove NodeServer failed: "+re+"]";
						}else {
							cleaned+="nodeserver,";
			    			re = cmsClient.deleteAndBackupEntity("OsProfileInstance", ip, null, context);
			    			result = StringUtils.containsIgnoreCase(re, "Succeeded");
							if(!result) {
								message = "[remove OsProfileInstance failed: "+re+"]";
							}else {
								cleaned+="osprofileinstance,";
								if(StringUtils.containsIgnoreCase(fqdn, ".")) {
									result = DnsClient.getInstance().removeDns(fqdn, ip);
									result = result & DnsClient.getInstance().removeDnsPtr(fqdn, ip);
									
								}else {
									result = true;
								}
				            	if(!result) {
									message = "[remove DNS failed]";
								}else {
									cleaned+="dns,";
					    			re = cmsClient.deleteAndBackupEntity("NetworkAddress", ip, null, context);
									result = StringUtils.containsIgnoreCase(re, "Succeeded");
									if(!result) {
										message = "[remove NetworkAddress failed: "+re+"]";
									}else {
										cleaned+="networkaddress,";
									}
								}
							}
						}
					}
            	
				}
            	r.setFilter(cleaned);
            }
            
            if(result){
            	r.getStatus().setStatusCode(PaasStatus.OK);
            }else {
            	r.getStatus().setMessage("execute action:" + action + " failed on "+ip+" "+message);
            }
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "doCleanupAction failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }
	
	/**
	 * View my objects.
	 *
	 * @param user The owner of CMS objects
	 * @param type The type of CMS objects
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("myobjects")
	@Produces("application/json")
	public Response myObjects(
			@FormParam("user") final String user,
			@FormParam("type") String type,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("myObjects", type, uriInfo, headers, request);
		//String user = r.getUser();
		r.setFilter(user);

		try {
			Entity efilter = CMSCleanupDao.getFiltersByType(type);
			String fields = efilter.get("fields");
//			List<Entity> myList = (List<Entity>)CacheManager.getInstance().get("cms.cleanuplist."+user);
//			if(myList==null) {
//				myList = ProctorManager.getInstance().getEsObjects(type, user);
//				if(myList!=null && myList.size()>0) {
//		  			CacheManager.getInstance().set("cms.cleanuplist."+user, myList, 1*3600);
//		  		}
//			}
			List<Entity> myList = new ArrayList<Entity>();
			try {
				List<String> addedIPList = CMSCleanupDao.getAddedIPByUser(user);
				if(myList!=null && addedIPList!=null && addedIPList.size()>0) {
					for(String ippair: addedIPList) {
						String ip = ippair.substring(0, ippair.indexOf("@"));
						String date = ippair.substring(ippair.indexOf("@")+1);
						Entity ipObj = new Entity(Entity.ES_SERVICE, "asset", ip);
						ipObj.set("IP", ip);
						ipObj.set("date", date);
						myList.add(ipObj);
					}
				}
			}catch(Exception ignore) {}


			if(null != myList && !myList.isEmpty()){
				HashSet<String> set = new HashSet<String>();
				List<Entity> dupList = new ArrayList<Entity>();
				for (Entity entity : myList) {
					String ip = entity.get("IP");
					if(!set.add(ip)) {
						dupList.add(entity);
					}
				}
				myList.removeAll(dupList);
			}

			int limit = 1000;
			if (PaasContext.isStaging() || PaasContext.isDev()){
				Collections.shuffle(myList);
				limit = 10;
			}
			if(myList!=null && myList.size()>limit) {
				myList = myList.subList(0, limit);
			}
//			List<Entity> myList = new ArrayList<Entity>();
//			Entity e1 = new Entity("test", "test", "test");
//			e1.set("IP", "10.10.65.21");
//			Entity e2 = new Entity("test", "test", "test");
//			e2.set("IP", "10.186.129.95");
//			Entity e3 = new Entity("test", "test", "test");
//			e3.set("IP", "10.10.65.20");
//			myList.add(e1);
//			myList.add(e2);
//			myList.add(e3);
			//////////////

			final HashMap<String, Integer> unpingableCountMap = CMSCleanupDao.getPingCheckDateMap();
			final HashMap<String, Integer> osWipeCountMap = CMSCleanupDao.getOsWipeCountMap();
			final HashMap<String, Integer> portOffCountMap = CMSCleanupDao.getPortOffCountMap();
			ExecutorService executor = PaasContext.newFixedThreadPool(300, 30000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();

			if(null != myList && !myList.isEmpty()){
				for(final Entity entity : myList){
					futures.add(executor.submit(new Callable<Void>() {
		                public Void call() throws Exception {
		                	String ip = entity.get("IP");
		                	EntityResult rNet = StateServer.getInstance().networkAddressExtends(ip, StateServer.SOURCE.DEFAULT);
		                	EntityResult rNode = StateServer.getInstance().nodeServerExtends(ip, StateServer.SOURCE.DEFAULT);
		                	EntityResult rComp = StateServer.getInstance().computeExtends(ip, StateServer.SOURCE.DEFAULT);
		                	EntityResult rOsp = StateServer.getInstance().osProfileExtends(ip, StateServer.SOURCE.DEFAULT);
		                	if(rNet!=null && rNet.getResult()!=null && rNet.getResult().size()>0) {
		                		Entity e = rNet.getResult().get(0);
	                    		String lb = e.get("networkAddress!LBMember");
	                    		//String dns = e.get("fqdn!DNSRecord");
//	                    		if(StringUtils.isBlank(dns)) {
//	                    			dns = e.get("type");
//	                    		}
//	                    		String node = e.get("adminstatus");
//	                    		String compute = e.get("computeType");
//	                    		String fqdn = e.get("fqdn");
//	                    		String healthstate = e.get("healthState");
	                    		entity.set("lb_exist", StringUtils.isNotBlank(lb)?"exist":"none");
//	                    		entity.set("dns_exist", StringUtils.isNotBlank(dns)?"exist":"none");
//	                    		entity.set("node_exist", StringUtils.isNotBlank(node)?"exist":"none");
//	                    		entity.set("compute_exist", StringUtils.isNotBlank(compute)?"exist":"none");
//	                    		entity.set("asset_exist", StringUtils.isNotBlank(healthstate)?"exist":"none");
//	                    		entity.set("fqdn", fqdn);
	                    		entity.set("ip_exist", "exist");
		                	}else {
		                		entity.set("ip_exist", "none");
	                    		entity.set("lb_exist", "none");


		                	}

		                	if(rNode!=null && rNode.getResult()!=null && rNode.getResult().size()>0) {
		                		Entity e = rNode.getResult().get(0);
	                    		String dns = e.get("fqdn!DNSRecord");
	                    		String fqdn = e.get("fqdn");
//	                    		if(StringUtils.isBlank(dns)) {
//	                    			dns = e.get("type");
//	                    		}
	                    		if(StringUtils.isBlank(dns)) {
	                    			PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
	                                if (nlARec != null) {
	                                    if (nlARec.getFullyQualifiedName() != null) {
	                                    	fqdn = nlARec.getFullyQualifiedName();
	                                    	dns = "exist";
	                                    }
	                                }
	                    		}
	                    		String node = e.get("adminstatus");

	                    		String healthstate = e.get("healthState");
	                    		entity.set("dns_exist", StringUtils.isNotBlank(dns)?"exist":"none");
	                    		entity.set("node_exist", StringUtils.isNotBlank(node)?"exist":"none");
	                    		entity.set("asset_exist", StringUtils.isNotBlank(healthstate)?"exist":"none");
	                    		entity.set("fqdn", fqdn);
		                	}else {
		                		String fqdn = null;
		                		String dns = null;
		                		PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
                                if (nlARec != null) {
                                    if (nlARec.getFullyQualifiedName() != null) {
                                    	fqdn = nlARec.getFullyQualifiedName();
                                    	dns = "exist";
                                    }
                                }
	                    		entity.set("dns_exist", StringUtils.isNotBlank(dns)?"exist":"none");
		                		entity.set("node_exist", "none");
		                		entity.set("asset_exist", "none");
	                    		entity.set("fqdn", StringUtils.isNotBlank(fqdn)?fqdn:"none");

		                	}

		                	if(rComp!=null && rComp.getResult()!=null && rComp.getResult().size()>0) {
		                		Entity e = rComp.getResult().get(0);
	                    		String compute = e.get("computeType");
	                    		entity.set("compute_exist", StringUtils.isNotBlank(compute)?"exist":"none");
	                    		entity.set("compute_type", compute);
		                	}else {
		                		entity.set("compute_exist", "none");
		                		entity.set("compute_type", "n/a");
		                	}

		                	if(rOsp!=null && rOsp.getResult()!=null && rOsp.getResult().size()>0) {
	                    		entity.set("osp_exist", "exist");
		                	}else {
		                		entity.set("osp_exist", "none");
		                	}
		                	int maxCount = 169;
		                	try {
		                		int days = CMSCleanupDao.getThreshold(user);
		                		if (days >= 0) {
		                			maxCount = days*24 + 1;
		                		}
		                	}catch(Exception ignore) {}
		                	boolean pingableInThreeDays = (!unpingableCountMap.containsKey(ip)) || unpingableCountMap.get(ip)<maxCount;
		                	if(pingableInThreeDays) {
		                		entity.set("ping", "true");
		                	}else {
		                		entity.set("ping", NetworkUtil.pingUsingBash(ip)+"");
		                	}

		                	boolean isOsWiped = (osWipeCountMap.containsKey(ip) && osWipeCountMap.get(ip)>0);
		                	entity.set("oswiped", isOsWiped+"");

		                	boolean isPortOff = (portOffCountMap.containsKey(ip) && portOffCountMap.get(ip) > 0);
							entity.set("portoff", isPortOff + "");

							return null;
		                }
					}));
				}

				executor.shutdown();
	            try {
	            	int timeout = 120;
	            	if (PaasContext.isStaging() || PaasContext.isDev()){
	            		timeout = 300;
	            	}
	          	  	executor.awaitTermination(timeout, TimeUnit.SECONDS);
	            } catch (Exception e) {
	            	LOG.ERROR(DBStorageManager.class, e, "parse searchSEL timeout");
	            }
			}

			////////////////


			if (myList.size() > 0) {
				LOG.INFO(this, "Found " + myList.size() + " " + type + " objects for user " + user);
			} else {
				LOG.INFO(this, "No " + type + " objects found for user " + user);
			}
			Entity ent = new Entity("metrics", null, null);
			ent.set("fields", fields);
			ent.set("total", String.valueOf(myList.size()));
			EntityResult result = new EntityResult();
			result.setResult(myList);
			result.setMetadata(ent);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to query objects of type: " + type + " for user: "+ user + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/cmscleanup/myobjects.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/cmscleanup/myobjects.jsp");
	}
	
	/**
	 * View my objects.
	 *
	 * @param src The source of objects
	 * @param user The owner of CMS objects
	 * @param type The type of CMS objects
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @param source Optional query parameter: src
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("getobjects")
	@Produces("application/json")
	public Response getObjects(
			@QueryParam("src") final String source,
			@QueryParam("user") final String user,
			@QueryParam("type") String type,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getObjects", type, uriInfo, headers, request);
		//String user = r.getUser();
		r.setFilter(user);
		if (StringUtils.isBlank(type)) {
			type = "Asset";
		}	
		try {
			List<Entity> myList = new ArrayList<Entity>();
			Entity efilter = CMSCleanupDao.getFiltersByType(type);
			String fields = efilter.get("fields");
			if (StringUtils.equalsIgnoreCase(source, "tools")) {
//				myList = (List<Entity>) CacheManager.getInstance().get("cms.cleanuplist." + user);
//				if (myList == null) {
//					myList = ProctorManager.getInstance().getEsObjects(type, user);
//					if (myList != null && myList.size() > 0) {
//						CacheManager.getInstance().set("cms.cleanuplist." + user, myList, 1 * 3600);
//					}
//				}
			} else if (StringUtils.equalsIgnoreCase(source, "userdefined")) {
				List<String> addedIPList = CMSCleanupDao.getAddedIPByUser(user);
				if (addedIPList != null && addedIPList.size() > 0) {
					for (String ippair : addedIPList) {
						String ip = ippair.substring(0, ippair.indexOf("@"));
						String date = ippair.substring(ippair.indexOf("@")+1);
						Entity ipObj = new Entity(Entity.ES_SERVICE, "asset", ip);
						ipObj.set("IP", ip);
						ipObj.set("date", date);
						myList.add(ipObj);
					}
				}
			}

			if (null != myList && !myList.isEmpty()) {
				HashSet<String> set = new HashSet<String>();
				List<Entity> dupList = new ArrayList<Entity>();
				for (Entity entity : myList) {
					String ip = entity.get("IP");
					if (!set.add(ip)) {
						dupList.add(entity);
					}
				}
				myList.removeAll(dupList);
			}

			int limit = 1500;
			if (PaasContext.isStaging() || PaasContext.isDev()) {
				Collections.shuffle(myList);
				limit = 10;
			}
			if (myList != null && myList.size() > limit) {
				myList = new ArrayList<>(myList.subList(0, limit));
			}

			final HashMap<String, Integer> unpingableCountMap = CMSCleanupDao.getPingCheckDateMap();
			final HashMap<String, Integer> osWipeCountMap = CMSCleanupDao.getOsWipeCountMap();
			final HashMap<String, Integer> portOffCountMap = CMSCleanupDao.getPortOffCountMap();
			final HashMap<String, String> latestJobMap = CMSCleanupDao.getJobMap();
			ExecutorService executor = PaasContext.newFixedThreadPool(300, 30000);
			List<Future<Void>> futures = new ArrayList<Future<Void>>();

			if (null != myList && !myList.isEmpty()) {
				for (final Entity entity : myList) {
					futures.add(executor.submit(new Callable<Void>() {
						public Void call() throws Exception {
							String ip = entity.get("IP");
							EntityResult rNet = StateServer.getInstance().networkAddressExtends(ip,
									StateServer.SOURCE.DEFAULT);
							EntityResult rNode = StateServer.getInstance().nodeServerExtends(ip,
									StateServer.SOURCE.DEFAULT);
							EntityResult rComp = StateServer.getInstance().computeExtends(ip,
									StateServer.SOURCE.DEFAULT);
							EntityResult rOsp = StateServer.getInstance().osProfileExtends(ip,
									StateServer.SOURCE.DEFAULT);
							if (rNet != null && rNet.getResult() != null && rNet.getResult().size() > 0) {
								Entity e = rNet.getResult().get(0);
								String lb = e.get("networkAddress!LBMember");
								entity.set("lb_exist", StringUtils.isNotBlank(lb) ? "exist" : "none");
								entity.set("ip_exist", "exist");
							} else {
								entity.set("ip_exist", "none");
								entity.set("lb_exist", "none");
							}

							if (rNode != null && rNode.getResult() != null && rNode.getResult().size() > 0) {
								Entity e = rNode.getResult().get(0);
								String dns = e.get("fqdn!DNSRecord");
								String fqdn = e.get("fqdn");
								String healthstate = e.get("healthState");
								String assetid = "n/a";
								String rackid = "n/a";
								if (StringUtils.isNotBlank(healthstate)) {
									EntityResult res = IndexManager.getInstance()
											.find(IndexManager.getInstance().getMaster(), "server:" + fqdn, 1, false);
									if (res.getTotalNum() == 1) {
										Entity nodeserver = res.getSingle();
										assetid = nodeserver.get(StateConstants.ASSETID);
									}
								}
//								if (StringUtils.isBlank(dns)) {
//									dns = e.get("type");
//								}
								if (StringUtils.isBlank(dns)) {
									PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
									if (nlARec != null) {
										if (nlARec.getFullyQualifiedName() != null) {
											fqdn = nlARec.getFullyQualifiedName();
											dns = "exist";
										}
									}
								}
								String node = e.get("adminstatus");

								entity.set("dns_exist", StringUtils.isNotBlank(dns) ? "exist" : "none");
								entity.set("node_exist", StringUtils.isNotBlank(node) ? "exist" : "none");
								entity.set("asset_exist", StringUtils.isNotBlank(healthstate) ? "exist" : "none");
								entity.set("fqdn", StringUtils.isNotBlank(fqdn) ? fqdn : "n/a");
								entity.set("assetid", assetid);
								if(Validator.isAsset(assetid)) {
									rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
									if(StringUtils.isBlank(rackid)) {
										rackid = "n/a";
									}
								}
								entity.set("rackid", rackid);
							} else {
								String fqdn = null;
								String dns = null;
								PtrRecord nlARec = DnsClient.getInstance().getReverseDnsRecord(ip);
								if (nlARec != null) {
									if (nlARec.getFullyQualifiedName() != null) {
										fqdn = nlARec.getFullyQualifiedName();
										dns = "exist";
									}
								}
								entity.set("dns_exist", StringUtils.isNotBlank(dns) ? "exist" : "none");
								entity.set("node_exist", "none");
								entity.set("asset_exist", "none");
								entity.set("fqdn", StringUtils.isNotBlank(fqdn) ? fqdn : "n/a");
								String assetid = "n/a";
								String rackid = "n/a";
								if (StringUtils.isNotBlank(fqdn)) {
									EntityResult res = IndexManager.getInstance()
											.find(IndexManager.getInstance().getMaster(), "server:" + fqdn, 1, false);
									if (res.getTotalNum() == 1) {
										Entity nodeserver = res.getSingle();
										assetid = nodeserver.get(StateConstants.ASSETID);
									}
								}
								entity.set("assetid", assetid);
								if(Validator.isAsset(assetid)) {
									rackid = StateServer.getInstance().getRack(assetid, SOURCE.CMS);
									if(StringUtils.isBlank(rackid)) {
										rackid = "n/a";
									}
								}
								entity.set("rackid", rackid);
							}

							if (rComp != null && rComp.getResult() != null && rComp.getResult().size() > 0) {
								Entity e = rComp.getResult().get(0);
								String compute = e.get("computeType");
								entity.set("compute_exist", StringUtils.isNotBlank(compute) ? "exist" : "none");
								entity.set("compute_type", compute);
							} else {
								entity.set("compute_exist", "none");
								entity.set("compute_type", "n/a");
							}

							if (rOsp != null && rOsp.getResult() != null && rOsp.getResult().size() > 0) {
								entity.set("osp_exist", "exist");
							} else {
								entity.set("osp_exist", "none");
							}
							int maxCount = 169;
							try {
								int days = CMSCleanupDao.getThreshold(user);
								if (days >= 0) {
									maxCount = days * 24 + 1;
								}
							} catch (Exception ignore) {
							}
							boolean pingableInThreeDays = (!unpingableCountMap.containsKey(ip))
									|| unpingableCountMap.get(ip) < maxCount;
							if (pingableInThreeDays) {
								entity.set("ping", "true");
							} else {
								entity.set("ping", NetworkUtil.pingUsingBash(ip) + "");
							}

							boolean isOsWiped = (osWipeCountMap.containsKey(ip) && osWipeCountMap.get(ip) > 0);							
							entity.set("oswiped", isOsWiped + "");
							
							boolean isPortOff = (portOffCountMap.containsKey(ip) && portOffCountMap.get(ip) > 0);
							entity.set("portoff", isPortOff + "");
							
							if (latestJobMap.containsKey(ip)) {
								String jobid = latestJobMap.get(ip);
								if (StringUtils.isNotBlank(jobid)) {
									entity.set("latest_job", jobid);
								} else {
									entity.set("latest_job", "n/a");
								}
							} else {
								entity.set("latest_job", "n/a");
							}
							return null;
						}
					}));
				}

				executor.shutdown();
				try {
					int timeout = 120;
					if (PaasContext.isStaging() || PaasContext.isDev()) {
						timeout = 300;
					}
					executor.awaitTermination(timeout, TimeUnit.SECONDS);
				} catch (Exception e) {
					LOG.ERROR(DBStorageManager.class, e, "parse searchSEL timeout");
				}
			}
						
			if (myList.size() > 0) {
				LOG.INFO(this, "Found " + myList.size() + " objects for user " + user);
			} else {
				LOG.INFO(this, "No objects found for user " + user);
			}
			Entity ent = new Entity("metrics", null, null);
			ent.set("fields", fields);
			ent.set("total", String.valueOf(myList.size()));
			ent.set("src", source);
			EntityResult result = new EntityResult();
			result.setResult(myList);
			result.setMetadata(ent);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to query objects of user: " + user + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/cleanup/myobjects.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/cleanup/myobjects.jsp");
	}

	/**
	 * Delete cleanup record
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
	@Path("deleteCleanupRecord")
	@Produces("application/json")
	public Response deleteRecordByIpAndUser(
			String input,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("deleteRecord", null, uriInfo, headers, request);
		String user = r.getUser();
		r.getStatus().setStatusCode(PaasStatus.ERROR);

		try {
			ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
			String ips = inputs.get("ips").asText();
			Validate.notEmpty(ips, "ips may not be empty");

			for (String ip : ips.split("[\\s,]+")) {
				ip = ip.trim();
				if (StringUtils.isNotBlank(ip)) {
					CMSCleanupDao.deleteRecordByIpAndUser(ip, user);
					LOG.INFO(this, "Record deleted successfully for IP: " + ip);
				}
			}
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Records processed successfully.");

		} catch (Exception e) {
			LOG.ERROR(this, e, "deleteRecord: " + uriInfo.getPath());
			return r.finish(callback, e);
		}
		return r.finish(callback);
	}
	
	/**
	 * View my objects from CMS.
	 *
	 * @param user The owner of CMS objects
	 * @param cquery The CMS query to fetch objects to be deleted
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("myobjectsfromcms")
	@Produces("application/json")
	public Response myObjectsFromCMS(
			@FormParam("user") String user,
			@FormParam("cquery") String cquery,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("myObjectsFromCMS", cquery, uriInfo, headers, request);
		r.setFilter(user);

		try {
			if (!(cquery.contains("{") && cquery.contains("}"))) {
				cquery = cquery + "{@resourceId}";
			}
			String fields = cquery.substring(cquery.indexOf("{")+1, cquery.length()-1);
			fields = fields.replaceAll("@", "");
			List<Entity> myList = StateServer.getInstance().getObjects(cquery);

			if (myList.size() > 0) {
				r.setStatusMessage(PaasStatus.OK, "Found " + myList.size() + " objects from the given CMS query");
			} else {
				r.setStatusMessage(PaasStatus.ERROR, "No objects found from the given CMS query");
			}
			Entity ent = new Entity("metrics", null, null);
			ent.set("fields", fields);
			ent.set("total", String.valueOf(myList.size()));
			EntityResult result = new EntityResult();
			result.setResult(myList);
			result.setMetadata(ent);
			r.setResult(result);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to query objects from CMS query: " + cquery + " for user: "+ user + ". " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/cmscleanup/myobjectsfromcms.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/cmscleanup/myobjectsfromcms.jsp");
	}
	
//	/**
//     * Submit cleanup workflow
//     *
//     * @param ip  The IP of VM/BM whose records are to be deleted
//     * @param output   Optional output type: json (default) | html
//     * @param callback   The JSON callback method to be returned with the response object (optional)
//     * @param headers
//     * @param request
//     * @param uriInfo
//     * @response.representation.200.mediaType application/json
//     * @return the json status object
//     */
//    @GET
//    @Path("triggerjob")
//    @Produces("application/json")
//    public Response triggerJob(
//    		@QueryParam("ip") final String ip,
//    		@QueryParam("user") final String user,
//    		@QueryParam("output") String output,
//            @QueryParam("callback") String callback,
//            @Context HttpHeaders headers,
//            @Context HttpServletRequest request,
//            @Context UriInfo uriInfo
//    ) {
//        EntityResponse r = new EntityResponse("triggerJob", ip, uriInfo, headers, request);
//        r.setLabel(ip);
//        try {
//            Validate.notEmpty(ip, "IP may not be empty");
//            EntityResult rNode = StateServer.getInstance().nodeServerExtends(ip, StateServer.SOURCE.DEFAULT);
//            String assetid = null;
//            if (rNode != null && rNode.getResult() != null && rNode.getResult().size() > 0) {
//				Entity e = rNode.getResult().get(0);
//				String fqdn = e.get("fqdn");
//				String healthstate = e.get("healthState");
//				if (StringUtils.isNotBlank(healthstate)) {
//					EntityResult res = IndexManager.getInstance()
//							.find(IndexManager.getInstance().getMaster(), "server:" + fqdn, 1, false);
//					if (res.getTotalNum() == 1) {
//						Entity nodeserver = res.getSingle();
//						assetid = nodeserver.get(StateConstants.ASSETID);
//					}
//				}
//            }
//            //start the workflow only if its a BM, skip for VMs
//            if (StringUtils.isNotBlank(assetid)) {
//            	if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {
//            		//-----check status in DB if any inprogress if old record exists)
//            		boolean oldRecExists = false;
//            		String prevStatus = null;
//            		if (CMSCleanupDao.ipRecordExists(ip)) {
//            			oldRecExists = true;
//                		prevStatus = CMSCleanupDao.getPreviousStatus(ip);
//                	}
//            		if (!StringUtils.equalsIgnoreCase(prevStatus, "completed")) {
//            			JobsManager.getInstance().dataCleanup(r, ip, assetid, prevStatus);
//            			String jobid = r.getId();
//            			//-----add status inprogress and jobid to DB table
//            			if (oldRecExists) {
//            				CMSCleanupDao.updateJobStatus(ip, jobid, "inprogress");
//            			} else {
//            				CMSCleanupDao.recordJob(ip, assetid, jobid, "inprogress", user);
//            			}
//            			return r.redirectJob(output, callback, "/dashboard/cleanup/index.jsp", true);
//            		} else {
//            			LOG.INFO(this, "Skipping as this already has a completed job: " + ip);
//            		}
//                }
//            } else {
//            	LOG.INFO(this, "Skipping job as this is not a BM IP: " + ip);
//            }
//
//        } catch (Exception e) {
//            LOG.ERROR(this, e, "Query failure: " + uriInfo.getPath());
//            return r.finish(output, callback, "/dashboard/cleanup/index.jsp", e);
//        }
//
//        return r.finish(output, callback, "/dashboard/cleanup/index.jsp");
//    }
    
	/**
	 * Do bulk cleanup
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
	@Path("bulkcleanup")
	@Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response triggerCleanupJobInBulk(
			String input, 
			@QueryParam("output") String output,
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("bulkcleanup", null, uriInfo, headers, request);
		String user = r.getUser();
		r.getStatus().setStatusCode(PaasStatus.ERROR);

		try {
			ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
			String ips = inputs.get("ips").asText();
			String wipeOS = "true";
			try {
				if(StringUtils.equalsIgnoreCase(inputs.get("skipwipeos").asText(),"true")){
					wipeOS = "false";
				}
			}catch(Exception ignore) {}
			Validate.notEmpty(ips, "ips may not be empty");
			List<Entity> joblist = new ArrayList<Entity>();
			for (String ip : ips.split("[\\s,]+")) {
				ip = ip.trim();
				
				//ignoring checkbox from header row
				if (StringUtils.equalsIgnoreCase(ip, "on")) {
					continue;
				}

				EntityResult rNode = StateServer.getInstance().nodeServerExtends(ip, StateServer.SOURCE.DEFAULT);
				String assetid = null;
				if (rNode != null && rNode.getResult() != null && rNode.getResult().size() > 0) {
					Entity e = rNode.getResult().get(0);
					//String fqdn = e.get("fqdn");
					String healthstate = e.get("healthState");
					if (StringUtils.isNotBlank(healthstate)) {
						EntityResult res = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
								"server:" + ip, 1, false);
						if (res.getTotalNum() == 1) {
							Entity nodeserver = res.getSingle();
							assetid = nodeserver.get(StateConstants.ASSETID);
						}
					}
				}
				Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", ip);
				// start the workflow only if its a BM, skip for VMs
				if (StringUtils.isNotBlank(assetid)) {
					if (StateServer.getInstance().isHealthy(r) && JobsManager.getInstance().isHealthy(r)) {
						// -----check status in DB if any inprogress if record exists)
						boolean oldRecExists = false;
						String prevStatus = null;
						if (CMSCleanupDao.ipRecordExists(ip)) {
							oldRecExists = true;
							prevStatus = CMSCleanupDao.getPreviousStatus(ip);
						}
                        JobsManager.getInstance().dataCleanup(r, ip, assetid, prevStatus, wipeOS);
                        String jobid = r.getId();
                        String fullJobid = PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid;
                        //String url = fullJobid.replace("|", "%7C");
                        jobentity.set("jobid", "<a href=\""+fullJobid+"\">"+fullJobid+"</a>");
                        joblist.add(jobentity);
                        // -----add status inprogress and jobid to DB table
                        if (oldRecExists) {
                            CMSCleanupDao.updateJobStatus(ip, jobid, "inprogress");
                        } else {
                            CMSCleanupDao.recordJob(ip, assetid, jobid, "inprogress", user);
                        }
					}
				} else {
					jobentity.set("jobid", "Skipping as this is not a BM IP");
					joblist.add(jobentity);
					LOG.INFO(this, "Skipping as this is not a BM IP: " + ip);
				}
			}

			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "bulkcleanup: " + uriInfo.getPath());
			return r.finish(callback, e);
		}
		return r.finish(callback);
	}
	
}

