package com.ebay.cloud.reparo.multisku;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.JsonNode;
import org.codehaus.jackson.map.ObjectMapper;

import com.ebay.cloud.cms.typsafe.entity.GenericCMSEntity;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.cms.cmsmodel.ComponentConfiguration;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.jobs.cronjobs.MAFSharkJob;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateDelete;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.sf.json.JSONObject;


public class SKUHelper {
	
	public boolean updateSku(Entity skuConfiguration, String action, String user) {
	    boolean updatedSuccessfully = true;
	    StringBuilder message = new StringBuilder();
	    Entity serverhwmodelEntity = skuConfiguration.getSingleChild("serverhwmodel");
	    String comments = user;
	    if (skuConfiguration.get(StateConstants.COMMENTS) != null) {
	    	comments = skuConfiguration.get(StateConstants.COMMENTS);
	    }
	    
	    String ticketId = null;
	    try {
			ticketId = createAutoCRTicketForSKUChange(skuConfiguration.getName(), skuConfiguration.expand(), user);
			updateAutoCRTicketForSKUChange(ticketId, user);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to create Auto CR ticket for SKU change.");
		}
	    comments = comments + " " + "SKU change CR ticket " + ticketId;
	    //update the skuconfiguration
	    if (!StateUpdate.createOrUpdateSkuConfiguration(skuConfiguration, action, user, comments)) {
	        message.append("Failed to update skuconfiguation " + skuConfiguration.getName());
	        updatedSuccessfully = false;
	    }
	    if (serverhwmodelEntity != null) {
	    	//update serverhwmodel
		    if (!StateUpdate.createOrUpdateServerhwmodel(serverhwmodelEntity, action,
		        user, comments)) {
		        message.append("Failed to update ServerHWModel - " + serverhwmodelEntity.getName());
		        updatedSuccessfully = false;
		    }
	
		    if (action.equalsIgnoreCase("create")) {
		        if (!StateUpdate.addSkuconfigAndServerHWModelRelationship(
		            skuConfiguration.getName(), serverhwmodelEntity.getName(), user, comments)) {
		            message.append(
		                "Failed to create relationship between skuconfig and serverhwmodel"
		            );
		            updatedSuccessfully = false;
		        }
		    }
	
		    //get previously selected list
		    EntityResult currentServerSkus = StateServer.getInstance().serverSku(
		        serverhwmodelEntity.getName(), StateServer.SOURCE.DEFAULT);
		    List < Entity > currentServerSkuEntities = currentServerSkus.getResult();
	
		    //remove Existing skuservers
		    if (currentServerSkuEntities != null) {
		        for (Entity oldServerSku: currentServerSkuEntities) {
		            if (!(StateDelete.removeServerhwmodelAndServerskuRelationship(
		                serverhwmodelEntity.getName(), oldServerSku.getName(), user))) {
		                message.append(
		                    "Failed to remove serverSku from serverhwmodel - " + oldServerSku);
		                updatedSuccessfully = false;
		            }
		        }
		    }
	
	
		    //update serversku list
		    List < Entity > selectedServerskulist = skuConfiguration.getChildren(
		        "serversku");
		    if (selectedServerskulist != null) {
		        for (Entity selectedServerSku: selectedServerskulist) {
		            if (!StateUpdate.addServerHWModelAndServerSkuRelationship(
		                serverhwmodelEntity.getName(), selectedServerSku.getName(),
		                user, comments)) {
		                message.append(
		                    "Failed to add the relationship between serverhwmodel and serversku - " +
		                    selectedServerSku.getName());
		                updatedSuccessfully = false;
		            }
		        }
		    }
	
		    //create new serversku and update the serverhw
		    List < Entity > newSkuList = skuConfiguration.getChildren("newskulist");
		    if (newSkuList != null) {
		        for (Entity newsku: newSkuList) {
		            if (!StateUpdate.createServerSku(newsku, "create", user, comments)) {
		                message.append("Failed to Create new serversku - " + newsku.getName());
		            } else {
		                if (!StateUpdate.addServerHWModelAndServerSkuRelationship(
		                    serverhwmodelEntity.getName(), newsku.getName(),
		                    user, comments)) {
		                    message.append(
		                        "Failed to create relationship between serverhwmodel and new serversku - " +
		                        newsku.getName());
		                    updatedSuccessfully = false;
		                }
		            }
		        }
		    }
	    }
	    
	    if (!StringUtils.isBlank(ticketId)) {
			try {
				closeAutoCRTicketForSKUChange(ticketId, user);
				LOG.DEBUG(this, "Ticket " + ticketId + " is closed.");
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to update Auto CR ticket for SKU change.");
			}
	    }
	    
		// force reload the sku cache
	    reloadSku();

	    if (message.toString() != null && message.toString().length() > 1) {
	        skuConfiguration.set("message", message.toString());
	    } else {
	        skuConfiguration.set("message", "Successfully " + action + "d " +
	            skuConfiguration.getName());
	    }
	    return updatedSuccessfully;
	}
	
	
	public boolean createUpdateSku(Entity skuConfiguration, String action, String user) {
		boolean updatedSuccessfully = true;
	    StringBuilder message = new StringBuilder();
	    Entity serverhwmodelEntity = skuConfiguration.getSingleChild("serverhwmodel");
	    String comments = user;
	    if (skuConfiguration.get(StateConstants.COMMENTS) != null) {
	    	comments = skuConfiguration.get(StateConstants.COMMENTS);
	    }
	    
	    ExecutorService executorService = PaasContext.newFixedThreadPool(1, 90000);
		final Future<String> future = executorService.submit(new Callable<String>() {
            @Override
            public String call() {
                try {
                    // Execute the logic in a new thread
                    String ticketId = createAutoCRTicketForSKUChange(skuConfiguration.getName(), skuConfiguration.expand(), user);
	    			if (!StringUtils.isBlank(ticketId) && !StringUtils.containsIgnoreCase(ticketId, "Fail")) {
	    				updateAutoCRTicketForSKUChange(ticketId, user);
	    			}
                    return ticketId; // Return the ticketId
                } catch (Exception e) {
                    return null; // Return null in case of failure
                }
            }
        });
	    
	    
	    comments = comments + " " + "SKU change CR ticket opened.";
	    //update the skuconfiguration
	    if (!StateUpdate.createOrUpdateSkuConfiguration(skuConfiguration, action, user, comments)) {
	        message.append("Failed to update skuconfiguation " + skuConfiguration.getName());
	        updatedSuccessfully = false;
	    }
	    if (serverhwmodelEntity != null) {
	    	//update serverhwmodel
		    if (!StateUpdate.createOrUpdateServerhwmodel(serverhwmodelEntity, action,
		        user, comments)) {
		        message.append("Failed to update ServerHWModel - " + serverhwmodelEntity.getName());
		        updatedSuccessfully = false;
		    }
	
		    if (action.equalsIgnoreCase("create")) {
		    	boolean success = false;
		    	for (int i = 0 ; i<3; i++) {
			        if (StateUpdate.addSkuconfigAndServerHWModelRelationship(skuConfiguration.getName(), serverhwmodelEntity.getName(), user, comments)) {
			        	success = true;
			        	break;
			        }else {
			        	try {
			        		Thread.sleep(5000);
			        	}catch(Exception ignore) {}
			        }
		    	}
		    	if(!success) {
		    		message.append(
		                "Failed to create relationship between skuconfig and serverhwmodel"
		            );
		            updatedSuccessfully = false;
		    	}
		    }
	
		    //get previously selected list
		    EntityResult currentServerSkus = StateServer.getInstance().serverSku(
		        serverhwmodelEntity.getName(), StateServer.SOURCE.DEFAULT);
		    List < Entity > currentServerSkuEntities = currentServerSkus.getResult();
	
		    //remove Existing skuservers
		    if (currentServerSkuEntities != null) {
		        for (Entity oldServerSku: currentServerSkuEntities) {
		            if (!(StateDelete.removeServerhwmodelAndServerskuRelationship(
		                serverhwmodelEntity.getName(), oldServerSku.getName(), user))) {
		                message.append(
		                    "Failed to remove serverSku from serverhwmodel - " + oldServerSku);
		                updatedSuccessfully = false;
		            }
		        }
		    }
	
	
		    //update serversku list
		    List < Entity > selectedServerskulist = skuConfiguration.getChildren(
		        "serversku");
		    if (selectedServerskulist != null) {
		        for (Entity selectedServerSku: selectedServerskulist) {
		            if (!StateUpdate.addServerHWModelAndServerSkuRelationship(
		                serverhwmodelEntity.getName(), selectedServerSku.getName(),
		                user, comments)) {
		                message.append(
		                    "Failed to add the relationship between serverhwmodel and serversku - " +
		                    selectedServerSku.getName());
		                updatedSuccessfully = false;
		            }
		        }
		    }
	
	    }
	    
	    
	    
		// force reload the sku cache
	    Thread t1 = new Thread(new Runnable() {
	        @Override
	        public void run() {
	    	    reloadSku();
	    	    String ticketId = null;
	    	    try {
	                ticketId = future.get();
	                LOG.INFO(this, "SKU change CR ticket opened " + ticketId + " for "+skuConfiguration.getName());
	            } catch (Exception ignore) {} 
	    	    finally {
	                executorService.shutdown(); // Shut down the executor
	            }
	    	    if (!StringUtils.isBlank(ticketId) && !StringUtils.containsIgnoreCase(ticketId, "Fail")) {
	    			try {
	    				closeAutoCRTicketForSKUChange(ticketId, user);
	    				LOG.DEBUG(this, "Ticket " + ticketId + " is closed.");
	    			} catch (Exception e) {
	    				LOG.ERROR(this, e, "Failed to update Auto CR ticket for SKU change.");
	    			}
	    	    }
	        }
	    });  
	    t1.start();

	    if (message.toString() != null && message.toString().length() > 1) {
	        skuConfiguration.set("message", message.toString());
	    } else {
	        skuConfiguration.set("message", "Successfully " + action + "d " +
	            skuConfiguration.getName());
	    }
	    return updatedSuccessfully;
	}
	
	
	
	public boolean deleteSku(Entity skuConfiguration, String user) {
		boolean updatedSuccessfully = true;
	    StringBuilder message = new StringBuilder();
	    String comments = user;
	    if (skuConfiguration.get(StateConstants.COMMENTS) != null) {
	    	comments = skuConfiguration.get(StateConstants.COMMENTS);
	    }
	    
	    ExecutorService executorService = PaasContext.newFixedThreadPool(1, 90000);
		final Future<String> future = executorService.submit(new Callable<String>() {
            @Override
            public String call() {
                try {
                    // Execute the logic in a new thread
                    String ticketId = createAutoCRTicketForSKUChange(skuConfiguration.getName(), skuConfiguration.expand(), user);
	    			if (!StringUtils.isBlank(ticketId) && !StringUtils.containsIgnoreCase(ticketId, "Fail")) {
	    				updateAutoCRTicketForSKUChange(ticketId, user);
	    			}
                    return ticketId; // Return the ticketId
                } catch (Exception e) {
                    return null; // Return null in case of failure
                }
            }
        });
	    
	    
	    comments = comments + " " + "SKU change CR ticket opened.";
	    //delete the skuconfiguration
	    if (!StateUpdate.deleteSkuConfiguration(skuConfiguration.getName(), user)) {
	        message.append("Failed to delete skuconfiguation " + skuConfiguration.getName());
	        updatedSuccessfully = false;
	    }
		// force reload the sku cache
	    Thread t1 = new Thread(new Runnable() {
	        @Override
	        public void run() {
	    	    reloadSku();
	    	    String ticketId = null;
	    	    try {
	                ticketId = future.get();
	                LOG.INFO(this, "SKU change CR ticket opened " + ticketId + " for delete "+skuConfiguration.getName());
	            } catch (Exception ignore) {} 
	    	    finally {
	                executorService.shutdown(); // Shut down the executor
	            }
	    	    if (!StringUtils.isBlank(ticketId) && !StringUtils.containsIgnoreCase(ticketId, "Fail")) {
	    			try {
	    				closeAutoCRTicketForSKUChange(ticketId, user);
	    				LOG.DEBUG(this, "Ticket " + ticketId + " is closed.");
	    			} catch (Exception e) {
	    				LOG.ERROR(this, e, "Failed to update Auto CR ticket for SKU change.");
	    			}
	    	    }
	        }
	    });  
	    t1.start();

	    if (message.toString() != null && message.toString().length() > 1) {
	        skuConfiguration.set("message", message.toString());
	    } else {
	        skuConfiguration.set("message", "Successfully " + "Deleted " +
	            skuConfiguration.getName());
	    }
	    return updatedSuccessfully;
	}
	
	
	
	public String createServerSku(List<Entity> serverSkuList, String user) {
	    String ticketId = null;
		
	    StringBuilder message = new StringBuilder();
	    String comments = "create server sku";
	    if (serverSkuList != null) {
	        for (Entity newsku: serverSkuList) {
	            if (!StateUpdate.createServerSku(newsku, "create", user, comments)) {
	                message.append("Failed to Create new serversku - " + newsku.getName());
	            }
	        }
	    }
	    return message.toString();
	}
	
	
	public boolean updateSkuSensor(Entity newSkuConfiguration, String action, String user) {
	    boolean updatedSuccessfully = true;
	    StringBuilder message = new StringBuilder();
	    
	    List<Entity> componets = newSkuConfiguration.getChildren("ComponentConfigurations");
        if(null != componets && componets.size() !=0){
        	for(Entity cp : componets){
        		String sku = cp.getName();
        		String type = cp.get("component");
        		String config = cp.get("configurationDetails");
        		String sql = "insert into reparo_sku_sensor_config (sku,type,config) values (?,?,?) ON DUPLICATE KEY UPDATE config=?";
        		DBAccess.update(sql, sku, type, config, config);
        	}
        }
        
        boolean found = false;
        if(null != componets && componets.size() !=0){
        	ListIterator<Entity> iter = componets.listIterator();
	        while(iter.hasNext()){
	        	Entity cp = iter.next();
	            if(StringUtils.equalsIgnoreCase("PSU", cp.get("component"))){
	            	cp.setName(newSkuConfiguration.getName()+"-"+cp.get("component"));
	            	found = true;
	            }else {
	            	iter.remove();
	            }
	        }
        }
        
        EntityResult skuconfiguration = StateServer.getInstance().getSkuConfiguration(newSkuConfiguration.getName(), StateServer.SOURCE.DEFAULT);
        if (skuconfiguration != null) {
        	Entity skuconfig = skuconfiguration.getFirst();
        	if(skuconfig!=null) {
        		String componetsString = skuconfig.get("configurations");
             	if(StringUtils.isNotBlank(componetsString)){
             		JsonParser jsonParser = new JsonParser();
             		JsonArray componetArray = jsonParser.parse(componetsString).getAsJsonArray();
             		for(int i = 0 ;i < componetArray.size();i++){
             			JsonObject componet = componetArray.get(i).getAsJsonObject();
             			Entity cpWrapperEntity = new Entity(null,null,componet.get("resourceId").getAsString());
             			String type = (null != componet.get("component")?componet.get("component").getAsString():"");
             			cpWrapperEntity.set("operations", null != componet.get("operations")?componet.get("operations").toString():"");
             			cpWrapperEntity.set("component", type);
             			cpWrapperEntity.set("configurationDetails", null != componet.get("configurationDetails")?componet.get("configurationDetails").getAsJsonObject().toString():"");
             			if(!found || !StringUtils.equalsIgnoreCase(type, "PSU")) {
             				componets.add(cpWrapperEntity);             			
             			}
             		}            		
             	}
        	}
        }
                
        if (!StateUpdate.createOrUpdateSkuConfiguration(newSkuConfiguration, "update", user, "skusensor editor")) {
	        message.append("Failed to update CMS components of " + newSkuConfiguration.getName());
	        updatedSuccessfully = false;
	    }
	    
	    if (message.toString() != null && message.toString().length() > 1) {
	        newSkuConfiguration.set("message", message.toString());
	    } else {
	        newSkuConfiguration.set("message", "Successfully " + action + "d " +
	            newSkuConfiguration.getName());
	    }
	    return updatedSuccessfully;
	}
	
	public static String createAutoCRTicketForSKUChange(String skuName, String skuCfg, String user) throws Exception {
		JSONObject values = new JSONObject();
		values.put("title", "SKU Update tracking");
		values.put("type", "Reparo");
		values.put("subtype", "SKU change");
		values.put("title", "SKU Update tracking");
		values.put("service_category", "C3 Support Request");
		values.put("site", "eBay");
		values.put("assigned_group", "C3");
		values.put("ebay_project", "Reparo");
		values.put("environment", "Production");
		Calendar c = Calendar.getInstance();
		c.add(Calendar.DATE, PaasContext.getIntProperty("trace.sla.days", 7));
		values.put("change_action_plan", "SKU change/update for " + skuName + " in CMS through Reparo. New SKU configuration is \n" + skuCfg);
		values.put("site_components", "CMS, Reparo");
		values.put("requester_login", user);
		values.put("change_verification_plan", "Check the history of SKU model in CMS.");
		values.put("change_rollback_plan", "Change the SKU back in CMS.");
		String msg = TraceAndSnowService.getService().createCRTicket(values, user);
		LOG.DEBUG(SKUHelper.class, "[Result of CR ticket] " + msg);
		LOG.DEBUG(SKUHelper.class, "[Result of create CR ticket] " + msg);
		return msg;
	}
	
	/**
	 * Set up Assignee, status value once trace ticket is created.
	 * @param ticketId
	 * @param user
	 * @return
	 * @throws Exception
	 */
	public static String updateAutoCRTicketForSKUChange(String ticketId, String user) throws Exception {
		Map<String, String> values = new HashMap<String, String>();
		values.put("assignee", "api_cloud_paas");
		values.put("changeimplementation_status", "ReadyToStart");
		values.put("modifiedBy", "reparo_cloud");
		String msg = TraceAndSnowService.getService().updateCRTicket(ticketId, values);
		LOG.DEBUG(SKUHelper.class, "[Result of update CR ticket] " + msg);
		return msg;
	}
	
	/**
	 * 
	 * @param ticketId
	 * @param user
	 * @return
	 * @throws Exception
	 */
	public static String closeAutoCRTicketForSKUChange(String ticketId, String user) throws Exception {
		Map<String, String> values = new HashMap<String, String>();
		values.put("changeimplementation_status", "Complete");
		values.put("close_code", "Completed as Planned");
		values.put("modifiedBy", "reparo_cloud");
		String msg = TraceAndSnowService.getService().updateCRTicket(ticketId, values);
		LOG.DEBUG(SKUHelper.class, "[Result of update CR ticket] " + msg);
		return msg;
	}
	
	public void reloadSku() {
	    PeersManager peersManager = PeersManager.getInstance();
	    List<String> peers = peersManager.getActivePeers();
	    if (peers != null) {
	        for (String peer: peers) {
	            try {
	                String url = "http://" + peer + ":8080/reparo/sku/reload";
	                String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
	                String result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
	                    tfToken, null,
	                    NetworkUtil.CHECK_TIMEOUT, true);
	                if (result == null) {
	                    LOG.WARN(this, "Reload sku failed (no response)");
	                    continue;
	                }

	                PaasResponse response = (PaasResponse) XStreamReader.fromJSON(PaasResponse.class,
	                    result);
	                if (response.getStatus().getStatusCode() != PaasStatus.OK) {
	                    LOG.WARN(this, "Reload sku failed on peer: " + peer +
	                        response.getStatus().getMessage());
	                    continue;
	                }

	                LOG.DEBUG(this, "Reload sku succeeded on peer: " + peer);

	            } catch (Exception e) {
	                LOG.ERROR(this, e, "Failed to reload sku cache after updating sku");
	            }
	        }
	    } else {
	        LOG.WARN(this, "get peers returned null");
	    }
	}
	
	public boolean validateSku(Entity skuconfiguration, String action) {
	    StringBuilder message = new StringBuilder();
	    if (action.equalsIgnoreCase("create")) {
	        List < Entity > skuconfig = StateServer.getInstance().isSkuUnique("SkuConfiguration", skuconfiguration.getName(),
	            StateServer.SOURCE.DEFAULT);
	        if (skuconfig != null && skuconfig.size() > 0) {
	            message.append("Duplicate name skuconfiguration - " + skuconfiguration.getName() + ",");
	        }

	        Entity serverhwmodelEntity = skuconfiguration.getSingleChild("serverhwmodel");
	        if (serverhwmodelEntity != null) {
		        List < Entity > serverhw = StateServer.getInstance().isSkuUnique("ServerHWModel", serverhwmodelEntity.getName(),
		            StateServer.SOURCE.DEFAULT);
		        if (serverhw != null && serverhw.size() > 0) {
		            message.append("Duplicate name serverhwmodel - " + serverhwmodelEntity.getName() + ",");
		        }
	        }
	    }

	    List < Entity > newServerSkuList = skuconfiguration.getChildren("newskulist");
	    if (newServerSkuList != null) {
	        for (Entity sku: newServerSkuList) {
	            List < Entity > serversku = StateServer.getInstance().isSkuUnique("ServerSku", sku.getName(), StateServer.SOURCE
	                .DEFAULT);
	            if (serversku != null && serversku.size() > 0) {
	                message.append("Duplicate name serversku - " + sku.getName() + ",");
	            }
	        }
	    }
	    
	    
	    String userInputValidation = inputValidation(skuconfiguration);
	    if (userInputValidation != null) {
	    	message.append(userInputValidation);
	    }

	    if (message.toString() != null && message.toString().length() > 1) {
	        skuconfiguration.set("message", "Validation Error - " + message.toString());
	        return false;
	    }
	    return true;
	}
	
	
	public String validateSkuconfig(Entity skuconfiguration, String action) {
	    StringBuilder message = new StringBuilder();
	    if (action.equalsIgnoreCase("create")) {
	        List < Entity > skuconfig = StateServer.getInstance().isSkuUnique("SkuConfiguration", skuconfiguration.getName(),
	            StateServer.SOURCE.DEFAULT);
	        if (skuconfig != null && skuconfig.size() > 0) {
	            message.append("Duplicate name skuconfiguration - " + skuconfiguration.getName() + ",");
	        }

	        Entity serverhwmodelEntity = skuconfiguration.getSingleChild("serverhwmodel");
	        if (serverhwmodelEntity != null) {
		        List < Entity > serverhw = StateServer.getInstance().isSkuUnique("ServerHWModel", serverhwmodelEntity.getName(),
		            StateServer.SOURCE.DEFAULT);
		        if (serverhw != null && serverhw.size() > 0) {
		            message.append("Duplicate name serverhwmodel - " + serverhwmodelEntity.getName() + ",");
		        }
	        }
	    }
	    
	    return message.toString();
	}
	
	public String validateServerSku(List<Entity> serverSkuList) {
	    StringBuilder message = new StringBuilder();
	    if (serverSkuList != null) {
	        for (Entity sku: serverSkuList) {
	            List < Entity > serversku = StateServer.getInstance().isSkuUnique("ServerSku", sku.getName(), StateServer.SOURCE
	                .DEFAULT);
	            if (serversku != null && serversku.size() > 0) {
	                message.append("Duplicate name serversku - " + sku.getName() + ",");
	            }
	        }
	    }
	    return message.toString();
	}
	
	
	public Entity buildSkuconfiguration(HttpServletRequest request) {
		
		//get skuconfiguration
		String skuConfigurationJson = request.getParameter("skuConfigruationjson");
		String skuConfigurationId = request.getParameter("skuconfiguration");
		Entity skuconfiguration = buildSkuConfigurationFromJson(skuConfigurationJson);
		if(null == skuconfiguration){
			skuconfiguration = new Entity(Entity.MULTISKU_SERVICE, "SkuConfiguration", skuConfigurationId);
		}
		
    	skuconfiguration.set(StateConstants.BIOS_VERSIONS, request.getParameter(StateConstants.BIOS_VERSIONS));
    	skuconfiguration.set(StateConstants.BMC_VERSIONS, request.getParameter(StateConstants.BMC_VERSIONS));
    	skuconfiguration.set(StateConstants.RAID_CTRL_RAIDLEVELS, request.getParameter(StateConstants.RAID_CTRL_RAIDLEVELS));
    	skuconfiguration.set(StateConstants.RAID_CTRL_VERSIONS, request.getParameter(StateConstants.RAID_CTRL_VERSIONS));
    	//get comment
		skuconfiguration.set(StateConstants.COMMENTS, request.getParameter(StateConstants.COMMENTS));
    	
    	//get serverhwmodel
    	String serverhwmodel = request.getParameter("serverhwmodel");
    	if (serverhwmodel != null) {
	    	Entity serverhwmodelEntity = new Entity(Entity.MULTISKU_SERVICE, "ServerHWModel", serverhwmodel);
	    	serverhwmodelEntity.set(StateConstants.LOGICAL_DISC_COUNT, request.getParameter(StateConstants.LOGICAL_DISC_COUNT));
	    	serverhwmodelEntity.set(StateConstants.MANUFACTURER, request.getParameter(StateConstants.MANUFACTURER));
	    	serverhwmodelEntity.set(StateConstants.META_DISC_COUNT, request.getParameter(StateConstants.META_DISC_COUNT));
	    	serverhwmodelEntity.set(StateConstants.RAID_CTRL_COUNT, request.getParameter(StateConstants.RAID_CTRL_COUNT));
	    	serverhwmodelEntity.set(StateConstants.PRODUCT_NAME, request.getParameter(StateConstants.PRODUCT_NAME));
	    	serverhwmodelEntity.set(StateConstants.PROCESSORS, request.getParameter(StateConstants.PROCESSORS));
	    	serverhwmodelEntity.set(StateConstants.RAID_CTRL_DEVICE, request.getParameter(StateConstants.RAID_CTRL_DEVICE));
	    	serverhwmodelEntity.set(StateConstants.NIC_SPEEDS, request.getParameter(StateConstants.NIC_SPEEDS));
    	
	    	skuconfiguration.addChild("serverhwmodel", serverhwmodelEntity);
    	}
    	
    	//selected serversskus
    	String[] serverSkulist = request.getParameterValues("ServerSku");
    	List<Entity> selectedServerSkuList = new ArrayList<Entity>();
    	if(serverSkulist != null && serverSkulist.length > 0) {
	    	for(String newServerSku : serverSkulist) {
	    		Entity serversku = new Entity(Entity.MULTISKU_SERVICE, "serversku", newServerSku);
	    		selectedServerSkuList.add(serversku);
	    	}
	    	skuconfiguration.addChildren("serversku", selectedServerSkuList);
    	}
    	
    	//newly added serverskus
    	List<Entity> newServerSkusAdded = new ArrayList<Entity>();
    	String newlist = request.getParameter("serverskujson").toString();
    	ObjectMapper mapper = new ObjectMapper();
    	ServerSku result = null;
    	try {
    		result = mapper.readValue(newlist, ServerSku.class);
    	} catch (Exception e) {
    		LOG.DEBUG(this, "failed to map" + e.getMessage());
    	}
    	for(Sku sku : result.getServersku()) {
    		if(sku.getSkuname() != null && sku.getSkuname().length() > 1) {
	    		Entity skuentity = new Entity(Entity.MULTISKU_SERVICE, "serversku", sku.getSkuname());
	    		skuentity.set(StateConstants.MEMORY_TOTAL, sku.getMemorytotal());
	    		skuentity.set(StateConstants.NIC_COUNT, sku.getNiccount());
	    		skuentity.set(StateConstants.PHYSICAL_PROCESSOR_COUNT, sku.getPhyprocessorcount());
	    		skuentity.set(StateConstants.PHYSICAL_DISCS_COUNT, sku.getPhysicaldiskscount());
	    		skuentity.set(StateConstants.PROCESSOR_COUNT, sku.getProcessorcount());
	    		newServerSkusAdded.add(skuentity);
	    	}
    	}
    	skuconfiguration.addChildren("newskulist", newServerSkusAdded);
    	
    	return skuconfiguration;
	}
	
	
public Entity buildSkuconfigurationLite(HttpServletRequest request) {
		
		//get skuconfiguration
		String skuConfigurationJson = request.getParameter("skuConfigruationjson");
		String skuConfigurationId = request.getParameter("skuconfiguration");
		Entity skuconfiguration = buildSkuConfigurationFromJson(skuConfigurationJson);
		if(null == skuconfiguration){
			skuconfiguration = new Entity(Entity.MULTISKU_SERVICE, "SkuConfiguration", skuConfigurationId);
		}
		
    	skuconfiguration.set(StateConstants.BIOS_VERSIONS, request.getParameter(StateConstants.BIOS_VERSIONS));
    	skuconfiguration.set(StateConstants.BMC_VERSIONS, request.getParameter(StateConstants.BMC_VERSIONS));
    	skuconfiguration.set(StateConstants.RAID_CTRL_RAIDLEVELS, request.getParameter(StateConstants.RAID_CTRL_RAIDLEVELS));
    	skuconfiguration.set(StateConstants.RAID_CTRL_VERSIONS, request.getParameter(StateConstants.RAID_CTRL_VERSIONS));
    	//get comment
		skuconfiguration.set(StateConstants.COMMENTS, request.getParameter(StateConstants.COMMENTS));
    	
    	//get serverhwmodel
    	String serverhwmodel = request.getParameter("serverhwmodel");
    	if (serverhwmodel != null) {
	    	Entity serverhwmodelEntity = new Entity(Entity.MULTISKU_SERVICE, "ServerHWModel", serverhwmodel);
	    	serverhwmodelEntity.set(StateConstants.LOGICAL_DISC_COUNT, request.getParameter(StateConstants.LOGICAL_DISC_COUNT));
	    	serverhwmodelEntity.set(StateConstants.MANUFACTURER, request.getParameter(StateConstants.MANUFACTURER));
	    	serverhwmodelEntity.set(StateConstants.META_DISC_COUNT, request.getParameter(StateConstants.META_DISC_COUNT));
	    	serverhwmodelEntity.set(StateConstants.RAID_CTRL_COUNT, request.getParameter(StateConstants.RAID_CTRL_COUNT));
	    	serverhwmodelEntity.set(StateConstants.PRODUCT_NAME, request.getParameter(StateConstants.PRODUCT_NAME));
	    	serverhwmodelEntity.set(StateConstants.PROCESSORS, request.getParameter(StateConstants.PROCESSORS));
	    	serverhwmodelEntity.set(StateConstants.RAID_CTRL_DEVICE, request.getParameter(StateConstants.RAID_CTRL_DEVICE));
	    	serverhwmodelEntity.set(StateConstants.NIC_SPEEDS, request.getParameter(StateConstants.NIC_SPEEDS));
    	
	    	skuconfiguration.addChild("serverhwmodel", serverhwmodelEntity);
    	}
    	
    	//selected serversskus
    	String[] serverSkulist = request.getParameterValues("ServerSku[]");
    	List<Entity> selectedServerSkuList = new ArrayList<Entity>();
    	if(serverSkulist != null && serverSkulist.length > 0) {
	    	for(String newServerSku : serverSkulist) {
	    		Entity serversku = new Entity(Entity.MULTISKU_SERVICE, "serversku", newServerSku);
	    		selectedServerSkuList.add(serversku);
	    	}
	    	skuconfiguration.addChildren("serversku", selectedServerSkuList);
    	}
    	
    	return skuconfiguration;
	}
	
	public List<Entity> buildServerSku(HttpServletRequest request) {
		List<Entity> newServerSkusAdded = new ArrayList<Entity>();
    	String newlist = request.getParameter("serverskujson").toString();
    	ObjectMapper mapper = new ObjectMapper();
    	ServerSku result = null;
    	try {
    		result = mapper.readValue(newlist, ServerSku.class);
    	} catch (Exception e) {
    		LOG.DEBUG(this, "failed to map" + e.getMessage());
    	}
    	for(Sku sku : result.getServersku()) {
    		if(sku.getSkuname() != null && sku.getSkuname().length() > 1) {
	    		Entity skuentity = new Entity(Entity.MULTISKU_SERVICE, "serversku", sku.getSkuname());
	    		skuentity.set(StateConstants.MEMORY_TOTAL, sku.getMemorytotal());
	    		skuentity.set(StateConstants.NIC_COUNT, sku.getNiccount());
	    		skuentity.set(StateConstants.PHYSICAL_PROCESSOR_COUNT, sku.getPhyprocessorcount());
	    		skuentity.set(StateConstants.PHYSICAL_DISCS_COUNT, sku.getPhysicaldiskscount());
	    		skuentity.set(StateConstants.PROCESSOR_COUNT, sku.getProcessorcount());
	    		newServerSkusAdded.add(skuentity);
	    	}
    	}
    	return newServerSkusAdded;
	}
	
	public Entity getSingleSkuConfiguration(String skuConfigurationId) {
        Entity skuconfig = null;
        EntityResult skuconfiguration = StateServer.getInstance()
                        .getSkuConfiguration(skuConfigurationId, StateServer.SOURCE.DEFAULT);
        if (skuconfiguration != null) {
            skuconfig = skuconfiguration.getFirst();
            List<Entity> serverhwmodelList = StateServer
                            .getInstance()
                            .skuHWModel(skuconfig.getName(),
                                            StateServer.SOURCE.DEFAULT).getResult();
            if (serverhwmodelList != null && serverhwmodelList.size() == 1) {
                Entity serverhwmodel = serverhwmodelList.get(0);
                skuconfig.addChild("serverhwmodel", serverhwmodel);
                List<Entity> serverskuList = StateServer
                                .getInstance()
                                .serverSku(serverhwmodel.getName(),
                                                StateServer.SOURCE.DEFAULT).getResult();
                if (serverskuList != null && serverskuList.size() > 0) {
                        skuconfig.addChildren("serversku", serverskuList);
                }
            }
            String componetsString = skuconfig.get("configurations");
        	if(StringUtils.isNotBlank(componetsString)){
        		JsonParser jsonParser = new JsonParser();
        		JsonArray componetArray = jsonParser.parse(componetsString).getAsJsonArray();
        		for(int i = 0 ;i < componetArray.size();i++){
        			JsonObject componet = componetArray.get(i).getAsJsonObject();
        			Entity cpWrapperEntity = new Entity(null,null,componet.get("resourceId").getAsString());
        			cpWrapperEntity.set("operations", null != componet.get("operations")?componet.get("operations").toString():"");
        			cpWrapperEntity.set("component", null != componet.get("component")?componet.get("component").getAsString():"");
        			JsonObject cpDetailsJsonObject = componet.get("configurationDetails").getAsJsonObject();
        			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
        				Entity itEntity = new Entity(null,null,elEntry.getKey());
        				itEntity.set("value", elEntry.getValue().toString());
        				cpWrapperEntity.addChild("configurationDetails", itEntity);
        			}
        			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
        			
        		}            		
        	}

        	
        	////////////////////
        	try {     
        		boolean found = false;
				if(skuconfig!=null) {
					List<Entity> eList = skuconfig.getChildren("ComponentConfigurations");
					if(eList!=null) {
						for(Entity e: eList) {
							if(StringUtils.equalsIgnoreCase(e.getName(), skuConfigurationId+"-PSU")) {
								found = true;
							}
						}
					}
				}
				if(!found) {
	            	String sql = "select * from reparo_sku_sensor_config where sku='"+skuConfigurationId+"'";    				
	        		List<SKUSensorConfig> r = DBAccess.query(SKUSensorConfig.class,sql);
	        		JsonParser jsonParser = new JsonParser();
	                if(r!=null && r.size()>0){                	
	                	for(SKUSensorConfig cp : r) {                		     		
	            			if(StringUtils.equalsIgnoreCase(cp.getType(),"PSU")) {
	            				String sku =  cp.getSku();            	        	       
	            				Entity cpWrapperEntity = new Entity(null,null,sku+"-"+cp.getType().toUpperCase());
	                			cpWrapperEntity.set("component", cp.getType());    			
	                			JsonObject cpDetailsJsonObject = jsonParser.parse(cp.getConfig()).getAsJsonObject();
	                			if(null != cpDetailsJsonObject){
	                    			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
	                    				String name = elEntry.getKey();
	                    				if(StringUtils.equalsIgnoreCase(name, "option1")) {
	                    					name = "sensorNames";
	                    				}
	                    				Entity itEntity = new Entity(null,null,name);
	                    				itEntity.set("value", elEntry.getValue().toString());
	                    				cpWrapperEntity.addChild("configurationDetails", itEntity);
	                    			}
	                			}
	                			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
	            			}
	                	}
	                }else {                    	
	        			String[] componentList = new String[] {"PSU"};
	        			for (String component: componentList) {
		        			Entity cpWrapperEntity = new Entity(null,null,skuConfigurationId+"-"+"PSU");
		        			cpWrapperEntity.set("component", component);    			
		        			JsonObject cpDetailsJsonObject = jsonParser.parse("{\"sensorNames\":[]}").getAsJsonObject();
		        			if(null != cpDetailsJsonObject){
		            			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
		            				Entity itEntity = new Entity(null,null,elEntry.getKey());
		            				itEntity.set("value", elEntry.getValue().toString());
		            				cpWrapperEntity.addChild("configurationDetails", itEntity);
		            			}
		        			}
		        			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);	        			   		
	        			}
	                }   
				}
        	}catch(Exception ignore) {}
            	
            	
        }
        return skuconfig;
	}
	
	public List < Entity > getAllSkuConfiguration() throws Exception {
	    List < Entity > entities = new ArrayList < Entity > ();
	    EntityResult skuconfigList = StateServer.getInstance().SKUConfigurations(StateServer.SOURCE.DEFAULT);
	    if (skuconfigList != null && skuconfigList.getResult() != null) {
	    	Collections.sort(skuconfigList.getResult());
	        for (Entity skuconfig: skuconfigList.getResult()) {
	            List < Entity > serverhwmodelList = StateServer.getInstance().skuHWModel(skuconfig.getName(), StateServer.SOURCE
	                .DEFAULT)
	                .getResult();
	            if (serverhwmodelList != null && serverhwmodelList.size() == 1) {
	                Entity serverhwmodel = serverhwmodelList.get(0);
	                skuconfig.addChild("serverhwmodel", serverhwmodel);
	                List < Entity > serverskuList = StateServer.getInstance().serverSku(serverhwmodel.getName(),
	                    StateServer.SOURCE.DEFAULT)
	                    .getResult();
	                if (serverskuList != null && serverskuList.size() > 0) {
	                    skuconfig.addChildren("serversku", serverskuList);
	                }
	            }
	            entities.add(skuconfig);
	        }
	    }
	    return entities;
	}

    public List < Entity > getAllSkuList() throws Exception {
    	Map<String, String> skuMap = new HashMap<String, String>();
    	try {            		                
	      	String sql = "select * from reparo_sku_sensor_config where type='PSU'";    				
	  		List<SKUSensorConfig> r = DBAccess.query(SKUSensorConfig.class,sql);	  		
			if (r != null && r.size() > 0) {
				for (SKUSensorConfig cp : r) {
					String sku = cp.getSku();
					String cfg = cp.getConfig();
					skuMap.put(sku, cfg);
				}
			}
    	}catch(Exception ignore) {}
    	JsonParser jsonParser = new JsonParser();
        EntityResult skuconfigList = StateServer.getInstance().SKUConfigurations(StateServer.SOURCE.DEFAULT);
        for(Entity sEntity : skuconfigList.getResult()){
        	String componetsString = sEntity.get("configurations");
        	String skuConfigurationId = sEntity.getName();
        	if(StringUtils.isNotBlank(componetsString)){        		
        		JsonArray componetArray = jsonParser.parse(componetsString).getAsJsonArray();
        		for(int i = 0 ;i < componetArray.size();i++){
        			JsonObject componet = componetArray.get(i).getAsJsonObject();
        			Entity cpWrapperEntity = new Entity(null,null,componet.get("resourceId").getAsString());
        			cpWrapperEntity.set("operations", null != componet.get("operations")?componet.get("operations").toString():"");
        			cpWrapperEntity.set("component", null != componet.get("component")?componet.get("component").getAsString():"");
        			JsonObject cpDetailsJsonObject = componet.get("configurationDetails").getAsJsonObject();
        			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
        				Entity itEntity = new Entity(null,null,elEntry.getKey());
        				itEntity.set("value", elEntry.getValue().toString());
        				cpWrapperEntity.addChild("configurationDetails", itEntity);
        			}
        			sEntity.addChild("ComponentConfigurations", cpWrapperEntity);
        			
        		}
        	} 
        	
        	////////////////////
		  	
			try {	
				boolean found = false;
				if(sEntity!=null) {
					List<Entity> eList = sEntity.getChildren("ComponentConfigurations");
					if(eList!=null) {
						for(Entity e: eList) {
							if(StringUtils.equalsIgnoreCase(e.getName(), skuConfigurationId+"-PSU")) {
								found = true;
							}
						}
					}
				}
				if(!found) {
					if (skuMap.size() > 0 && skuMap.containsKey(skuConfigurationId)) {											
						String cfg = skuMap.get(skuConfigurationId);
						Entity cpWrapperEntity = new Entity(null, null, skuConfigurationId+"-PSU");
						cpWrapperEntity.set("component", "PSU");
						JsonObject cpDetailsJsonObject = jsonParser.parse(cfg).getAsJsonObject();
						if (null != cpDetailsJsonObject) {
							for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
								Entity itEntity = new Entity(null, null, "sensorNames");
								itEntity.set("value", elEntry.getValue().toString());
								cpWrapperEntity.addChild("configurationDetails", itEntity);
							}
						}
						sEntity.addChild("ComponentConfigurations", cpWrapperEntity);
					
					} else {
						String[] componentList = new String[] { "PSU" };
						for (String component : componentList) {
							Entity cpWrapperEntity = new Entity(null, null, skuConfigurationId+"-PSU");
							cpWrapperEntity.set("component", component);
							JsonObject cpDetailsJsonObject = jsonParser.parse("{\"sensorNames\":[]}").getAsJsonObject();
							if (null != cpDetailsJsonObject) {
								for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
									Entity itEntity = new Entity(null, null, elEntry.getKey());
									itEntity.set("value", elEntry.getValue().toString());
									cpWrapperEntity.addChild("configurationDetails", itEntity);
								}
							}
							sEntity.addChild("ComponentConfigurations", cpWrapperEntity);
						}
					}   
				}
				
		  	}catch(Exception ignore) {}
        }
        Collections.sort(skuconfigList.getResult());
        return skuconfigList.getResult();
    }
    
    
    public static List <String> getSMCSensorCheckList() throws Exception {
    	List<String> re = new ArrayList<String>();
    	String sql = "select faults as config from reparo_smcipmitool_faults where id=1";    				
		List<SKUSensorConfig> r = DBAccess.query(SKUSensorConfig.class,sql);		
        if(r!=null && r.size()>0){
        	SKUSensorConfig s = r.get(0);
        	String c = s.getConfig();
        	if(StringUtils.isNotBlank(c)) {
        		String[] fL = c.split(";");
        		for(String f:fL) {
        			if(StringUtils.contains(f, "=")) {
        				re.add(f.trim());
        			}
        		}        		
        	}
        }
        return re;
    }
    
	public static List<Entity> getAllSkuSensorList() throws Exception {
		List<Entity> skuconfigList = new ArrayList<Entity>();
		final Map<String, Entity> skuMap = new HashMap<String, Entity>();
		String sql = "select * from reparo_sku_sensor_config order by update_date";
		List<SKUSensorConfig> r = DBAccess.query(SKUSensorConfig.class, sql);
		//final Map<String,Boolean> psuMap = new HashMap<String, Boolean>();
		if (r != null && r.size() > 0) {
			JsonParser jsonParser = new JsonParser();
			for (SKUSensorConfig cp : r) {
				String sku = cp.getSku();
				Entity skuconfig = skuMap.get(sku);
				if (skuconfig == null) {
					skuconfig = new Entity(null, null, sku);
					skuMap.put(sku, skuconfig);
				}
				Entity cpWrapperEntity = new Entity(null, null, sku);
				cpWrapperEntity.set("component", cp.getType());
				JsonObject cpDetailsJsonObject = jsonParser.parse(cp.getConfig()).getAsJsonObject();
				if (null != cpDetailsJsonObject) {
					for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
						Entity itEntity = new Entity(null, null, elEntry.getKey());
						itEntity.set("value", elEntry.getValue().toString());
//						if(StringUtils.equalsIgnoreCase(cp.getType(), "PSU") && StringUtils.length(elEntry.getValue().toString())>5) {
//							psuMap.put(sku, true);
//						}
						cpWrapperEntity.addChild("configurationDetails", itEntity);
					}
				}
				skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
			}
		}

		SKUHelper helper = new SKUHelper();
		List<Entity> availableSkus = helper.getAllSkuList();
		if (availableSkus != null && availableSkus.size() > 0) {
			JsonParser jsonParser = new JsonParser();
			ExecutorService executor = PaasContext.newFixedThreadPool(50, 3000);
			final String[] componentList = new String[] { "PSU", "TEMP", "BATTERY", "VOLT", "FAN",
					"MEMORY", "CPU", "HDD" };
			for (Entity sku : availableSkus) {
				String skuName = sku.getName();
				executor.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {
						try {
							try {	
								Entity skuconfig = new Entity(null, null, skuName);								
					        	EntityResult skuconfigurationComponents = StateServer.getInstance().getSkuConfigurationComponent(skuName, StateServer.SOURCE.DEFAULT);
					        	boolean found = false;
					        	if(null != skuconfigurationComponents && skuconfigurationComponents.getTotalNum() > 0){
					        		for(Entity cp : skuconfigurationComponents.getResult()){
					        			if (StringUtils.equalsIgnoreCase(cp.getName(), skuName + "-PSU")) {
					        				Entity cpWrapperEntity = new Entity(null,null,skuName);
						        			cpWrapperEntity.set("component", cp.get("component"));
						        			//cpWrapperEntity.set("operations", cp.get("operations"));
						        			JsonObject cpDetailsJsonObject = jsonParser.parse(cp.get("configurationDetails")).getAsJsonObject();
						        			if(null != cpDetailsJsonObject){
							        			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
							        				Entity itEntity = new Entity(null,null,elEntry.getKey());
							        				itEntity.set("value", elEntry.getValue().toString());
							        				cpWrapperEntity.addChild("configurationDetails", itEntity);
							        			}
						        			}						        			
						        			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
						        			found = true;
					        			}
					        		}
					        	}
					        	for (String component : componentList) {
					        		if(found && component.equals("PSU")) {
					        			continue;
					        		}					        							        		
									Entity cpWrapperEntity = new Entity(null, null, skuName);
									cpWrapperEntity.set("component", component);
									JsonObject cpDetailsJsonObject = jsonParser.parse("{\"option1\":[]}")
											.getAsJsonObject();
									if (null != cpDetailsJsonObject) {
										for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
											Entity itEntity = new Entity(null, null, elEntry.getKey());
											itEntity.set("value", elEntry.getValue().toString());
											cpWrapperEntity.addChild("configurationDetails", itEntity);
										}
									}
									skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
								}
					        	if(found) {
					        		skuMap.put(skuName, skuconfig);
					        	}
							} catch (Exception ignore) {}

							if (!skuMap.keySet().contains(skuName)) {
								Entity skuconfig = new Entity(null, null, skuName);								
								for (String component : componentList) {
									Entity cpWrapperEntity = new Entity(null, null, skuName);
									cpWrapperEntity.set("component", component);
									JsonObject cpDetailsJsonObject = jsonParser.parse("{\"option1\":[]}")
											.getAsJsonObject();
									if (null != cpDetailsJsonObject) {
										for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
											Entity itEntity = new Entity(null, null, elEntry.getKey());
											itEntity.set("value", elEntry.getValue().toString());
											cpWrapperEntity.addChild("configurationDetails", itEntity);
										}
									}
									skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
								}
								skuMap.put(skuName, skuconfig);
							}

						} catch (Exception e) {
							LOG.ERROR(SKUHelper.class, e, "error load sku sensor for " + skuName);
						}
						return null;
					}
				});

			}

			executor.shutdown();
			try {
				executor.awaitTermination(120, TimeUnit.SECONDS);
			} catch (Exception ex) {
				LOG.ERROR(SKUHelper.class, "Executor timed out");
				executor.shutdownNow();
			}
		}
		skuconfigList = new ArrayList<Entity>(skuMap.values());
		Collections.sort(skuconfigList);
		return skuconfigList;
	}

    
    public static Entity getSkuConfiguration(String skuConfigurationId){
    	Entity skuconfig = null;
        EntityResult skuconfiguration = StateServer.getInstance()
                        .getSkuConfiguration(skuConfigurationId, StateServer.SOURCE.DEFAULT);
        if(null != skuconfiguration && skuconfiguration.getTotalNum() == 1){
        	skuconfig = skuconfiguration.getSingle();
        	EntityResult skuconfigurationComponents = StateServer.getInstance().getSkuConfigurationComponent(skuConfigurationId, StateServer.SOURCE.DEFAULT);
        	JsonParser jsonParser = new JsonParser();
        	if(null != skuconfigurationComponents && skuconfigurationComponents.getTotalNum() > 0){
        		for(Entity cp : skuconfigurationComponents.getResult()){
        			Entity cpWrapperEntity = new Entity(null,null,cp.getName());
        			cpWrapperEntity.set("component", cp.get("component"));
        			cpWrapperEntity.set("operations", cp.get("operations"));
        			JsonObject cpDetailsJsonObject = jsonParser.parse(cp.get("configurationDetails")).getAsJsonObject();
        			if(null != cpDetailsJsonObject){
	        			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
	        				Entity itEntity = new Entity(null,null,elEntry.getKey());
	        				itEntity.set("value", elEntry.getValue().toString());
	        				cpWrapperEntity.addChild("configurationDetails", itEntity);
	        			}
        			}
        			
        			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
        		}
        	}
        	
        	////////////////////
        	try {     
        		boolean found = false;
				if(skuconfig!=null) {
					List<Entity> eList = skuconfig.getChildren("ComponentConfigurations");
					if(eList!=null) {
						for(Entity e: eList) {
							if(StringUtils.equalsIgnoreCase(e.getName(), skuConfigurationId+"-PSU")) {
								found = true;
							}
						}
					}
				}
				if(!found) {
	            	String sql = "select * from reparo_sku_sensor_config where sku='"+skuConfigurationId+"'";    				
	        		List<SKUSensorConfig> r = DBAccess.query(SKUSensorConfig.class,sql);        		
	                if(r!=null && r.size()>0){                	
	                	for(SKUSensorConfig cp : r) {                		     		
	            			if(StringUtils.equalsIgnoreCase(cp.getType(),"PSU")) {
	            				String sku =  cp.getSku();            	        	       
	            				Entity cpWrapperEntity = new Entity(null,null,sku+"-"+cp.getType().toUpperCase());
	                			cpWrapperEntity.set("component", cp.getType());    			
	                			JsonObject cpDetailsJsonObject = jsonParser.parse(cp.getConfig()).getAsJsonObject();
	                			if(null != cpDetailsJsonObject){
	                    			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){                    				
	                    				Entity itEntity = new Entity(null,null,"sensorNames");
	                    				itEntity.set("value", elEntry.getValue().toString());
	                    				cpWrapperEntity.addChild("configurationDetails", itEntity);
	                    			}
	                			}
	                			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
	            			}
	                	}
	                }else {                    	
	        			String[] componentList = new String[] {"PSU"};
	        			for (String component: componentList) {
		        			Entity cpWrapperEntity = new Entity(null,null,skuConfigurationId+"-"+"PSU");
		        			cpWrapperEntity.set("component", component);    			
		        			JsonObject cpDetailsJsonObject = jsonParser.parse("{\"sensorNames\":[]}").getAsJsonObject();
		        			if(null != cpDetailsJsonObject){
		            			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
		            				Entity itEntity = new Entity(null,null,elEntry.getKey());
		            				itEntity.set("value", elEntry.getValue().toString());
		            				cpWrapperEntity.addChild("configurationDetails", itEntity);
		            			}
		        			}
		        			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);	        			   		
	        			}
	                }  
				}
        	}catch(Exception ignore) {}
        	
        }
        
        return skuconfig;
    }
    
    public static Entity getSkuSensorConfiguration(String sku){
    	Entity skuconfig = null;    	
    	try {
	    	EntityResult skuconfiguration = StateServer.getInstance()
	                .getSkuConfiguration(sku, StateServer.SOURCE.DEFAULT);
	    	if (skuconfiguration != null) {
	    		final String[] componentList = new String[] { "TEMP", "BATTERY", "VOLT", "FAN",
						"MEMORY", "CPU", "HDD" };
	    		final String[] componentListAll = new String[] { "PSU", "TEMP", "BATTERY", "VOLT", "FAN",
						"MEMORY", "CPU", "HDD" };
	            skuconfig = skuconfiguration.getFirst();
		    	String componetsString = skuconfig.get("configurations");
		    	if(StringUtils.isNotBlank(componetsString)){
		    		JsonParser jsonParser = new JsonParser();
		    		JsonArray componetArray = jsonParser.parse(componetsString).getAsJsonArray();
		    		boolean found = false;
		    		for(int i = 0 ;i < componetArray.size();i++){
		    			JsonObject componet = componetArray.get(i).getAsJsonObject();
		    			if(componet!=null && StringUtils.equalsIgnoreCase(componet.get("component").getAsString(),"PSU")){
		    				found = true;
			    			Entity cpWrapperEntity = new Entity(null,null,sku);
			    			//cpWrapperEntity.set("operations", null != componet.get("operations")?componet.get("operations").toString():"");
			    			cpWrapperEntity.set("component", null != componet.get("component")?componet.get("component").getAsString():"");
			    			JsonObject cpDetailsJsonObject = componet.get("configurationDetails").getAsJsonObject();
			    			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
			    				Entity itEntity = new Entity(null,null,elEntry.getKey());
			    				itEntity.set("value", elEntry.getValue().toString());
			    				cpWrapperEntity.addChild("configurationDetails", itEntity);
			    			}
			    			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);		
			    			for (String component : componentList) {
				        		cpWrapperEntity = new Entity(null, null, sku);
								cpWrapperEntity.set("component", component);
								cpDetailsJsonObject = jsonParser.parse("{\"option1\":[]}")
										.getAsJsonObject();
								if (null != cpDetailsJsonObject) {
									for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
										Entity itEntity = new Entity(null, null, elEntry.getKey());
										itEntity.set("value", elEntry.getValue().toString());
										cpWrapperEntity.addChild("configurationDetails", itEntity);
									}
								}
								skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
							}
				    		return skuconfig;
		    			}
		    		}
		    		if(!found) {
		    			for (String component : componentListAll) {
		    				Entity cpWrapperEntity = new Entity(null, null, sku);
							cpWrapperEntity.set("component", component);
							JsonObject cpDetailsJsonObject = jsonParser.parse("{\"option1\":[]}")
									.getAsJsonObject();
							if (null != cpDetailsJsonObject) {
								for (Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()) {
									Entity itEntity = new Entity(null, null, elEntry.getKey());
									itEntity.set("value", elEntry.getValue().toString());
									cpWrapperEntity.addChild("configurationDetails", itEntity);
								}
							}
							skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
						}
			    		return skuconfig;
		    		}
		    		
		    	}
	    	}
    	}catch(Exception ignore) {}
    	
    	
    	String sql = "select * from reparo_sku_sensor_config where sku='"+sku+"' order by update_date";    				
		List<SKUSensorConfig> r = DBAccess.query(SKUSensorConfig.class,sql);
		
        if(r!=null && r.size()>0){
        	skuconfig = new Entity(null,null,sku);
        	JsonParser jsonParser = new JsonParser();
    		for(SKUSensorConfig cp : r){
    			Entity cpWrapperEntity = new Entity(null,null,cp.getSku());
    			cpWrapperEntity.set("component", cp.getType());    			
    			JsonObject cpDetailsJsonObject = jsonParser.parse(cp.getConfig()).getAsJsonObject();
    			if(null != cpDetailsJsonObject){
        			for(Map.Entry<String, JsonElement> elEntry : cpDetailsJsonObject.entrySet()){
        				Entity itEntity = new Entity(null,null,elEntry.getKey());
        				itEntity.set("value", elEntry.getValue().toString());
        				cpWrapperEntity.addChild("configurationDetails", itEntity);
        			}
    			}
    			
    			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
    		}
        	
        	
        }
        
        return skuconfig;
    }
    public Entity buildSkuConfigurationFromJson(String skuJson){
    	try {
    		JsonParser jsonParser = new JsonParser();
    		JsonObject skuConfiguration = jsonParser.parse(skuJson).getAsJsonObject();
    		Entity skuEntity = new Entity(Entity.CMS_SERVICE,"SkuConfiguration",skuConfiguration.get("skuConfiguration").getAsString());
    		if(skuConfiguration.getAsJsonObject("operations")!=null) {
    			skuEntity.set("operations", skuConfiguration.getAsJsonObject("operations").toString());
    		}
    		JsonArray components = skuConfiguration.getAsJsonArray("ComponentConfigurations");
    		int size = components.size();
    		for(int i = 0; i< size;i++){
    			JsonObject cpJsonObject = components.get(i).getAsJsonObject();
    			String resourceId="";
    			try {
    				resourceId = cpJsonObject.getAsJsonPrimitive("resourceId").getAsString();
    			}catch(Exception ignore) {}
    			Entity cpEntity = new Entity(null,null,resourceId);
    			cpEntity.set("component", cpJsonObject.getAsJsonPrimitive("component").getAsString());
    			cpEntity.set("operations", null != cpJsonObject.get("operations")?cpJsonObject.get("operations").toString():"");
    			JsonObject cpDetailsJsonObject= cpJsonObject.getAsJsonObject("configurationDetails");
    			cpEntity.set("configurationDetails", null != cpDetailsJsonObject ?cpDetailsJsonObject.toString():"");
    			skuEntity.addChild("ComponentConfigurations", cpEntity);
    		}
    		return skuEntity;
		} catch (Exception e) {
			LOG.ERROR(this, e,"build sku failed from skujson,probably created from yaml");
		}
    	return null;
    	
    }
    
    public String inputValidation(Entity skuconfiguration) {
	    StringBuilder message = new StringBuilder();
	    if (skuconfiguration.contains(StateConstants.BIOS_VERSIONS)) {
	        if (skuconfiguration.get(StateConstants.BIOS_VERSIONS) != null && !isJSON(skuconfiguration.get(
	            StateConstants.BIOS_VERSIONS))) {
	            message.append("biosversions is not a valid json object - " + skuconfiguration.get(StateConstants
	                    .BIOS_VERSIONS) +  ",");
	        }
	    }
	    if (skuconfiguration.contains(StateConstants.BMC_VERSIONS)) {
	        if (skuconfiguration.get(StateConstants.BMC_VERSIONS) != null && !isJSON(skuconfiguration.get(
	            StateConstants.BMC_VERSIONS))) {
	            message.append("bmcversions is not a valid json object - " + skuconfiguration.get(StateConstants.BMC_VERSIONS) +
	                ",");
	        }
	    }
	    if (skuconfiguration.contains(StateConstants.RAID_CTRL_RAIDLEVELS)) {
	        if (skuconfiguration.get(StateConstants.RAID_CTRL_RAIDLEVELS) != null && (!isList(skuconfiguration.get(
	            StateConstants.RAID_CTRL_RAIDLEVELS)) && !isJSON(skuconfiguration.get(
	            StateConstants.RAID_CTRL_RAIDLEVELS)))) {
	        	message.append("RaidCtrlRaidLevel is not a valid array or a json string- " + skuconfiguration.get(StateConstants.RAID_CTRL_RAIDLEVELS) +
	 	                ",");
	        }
	    }
	    if (skuconfiguration.contains(StateConstants.RAID_CTRL_VERSIONS)) {
	        if (skuconfiguration.get(StateConstants.RAID_CTRL_VERSIONS) != null && !isJSON(skuconfiguration.get(
	            StateConstants.RAID_CTRL_VERSIONS))) {
	            message.append("RaidCtrlVersions is not a valid json object - " + skuconfiguration.get(
	                    StateConstants.RAID_CTRL_VERSIONS) + ",");
	        }
	    }
	    
	    Entity serverhwmodelEntity = skuconfiguration.getSingleChild("serverhwmodel");
	    if (serverhwmodelEntity != null) {
		    if (serverhwmodelEntity.contains(StateConstants.LOGICAL_DISC_COUNT)) {
		        if (serverhwmodelEntity.get(StateConstants.LOGICAL_DISC_COUNT) != null && !isInteger(
		            serverhwmodelEntity.get(
		                StateConstants.LOGICAL_DISC_COUNT))) {
		            message.append("logicaldiskCount is not a valid number - " + serverhwmodelEntity.get(
		                    StateConstants.LOGICAL_DISC_COUNT) + ",");
		        }
		    }
		    if (serverhwmodelEntity.contains(StateConstants.META_DISC_COUNT)) {
		        if (serverhwmodelEntity.get(StateConstants.META_DISC_COUNT) != null && !isInteger(serverhwmodelEntity
		            .get(
		                StateConstants.META_DISC_COUNT))) {
		            message.append("metadiskcount is not a valid number - " + serverhwmodelEntity.get(StateConstants.META_DISC_COUNT) +
		                ",");
		        }
		    }
		    if (serverhwmodelEntity.contains(StateConstants.RAID_CTRL_COUNT)) {
		        if (serverhwmodelEntity.get(StateConstants.RAID_CTRL_COUNT) != null && !isInteger(serverhwmodelEntity
		            .get(
		                StateConstants.RAID_CTRL_COUNT))) {
		            message.append("raidctrlcount is not a valid number - " + serverhwmodelEntity.get(StateConstants.RAID_CTRL_COUNT) +
		                ",");
		        }
		    }
		    if (serverhwmodelEntity.contains(StateConstants.NIC_SPEEDS)) {
		        if (serverhwmodelEntity.get(StateConstants.NIC_SPEEDS) != null && !isJSON(serverhwmodelEntity.get(
		            StateConstants
		            .NIC_SPEEDS))) {
		            message.append("nicspeed is not a valid json object " + serverhwmodelEntity.get(StateConstants.NIC_SPEEDS) +
		                ",");
		        }
		    }
	    }
	    List < Entity > newSkuList = skuconfiguration.getChildren("newskulist");
	    if (newSkuList != null) {
	        for (Entity newsku: newSkuList) {
	            if (newsku.contains(StateConstants.NIC_COUNT)) {
	                if (newsku.get(StateConstants.NIC_COUNT) != null && !isInteger(newsku.get(StateConstants.NIC_COUNT))) {
	                    message.append("niccount should be a valid number for new serversku " + newsku.getName() +
	                        ",");
	                }
	            }
	            if (newsku.contains(StateConstants.PHYSICAL_PROCESSOR_COUNT)) {
	                if (newsku.get(StateConstants.PHYSICAL_PROCESSOR_COUNT) != null && !isInteger(newsku.get(
	                    StateConstants
	                    .PHYSICAL_PROCESSOR_COUNT))) {
	                    message.append("phyprocessorcount should be a valid number for new serversku " + newsku.getName() +
	                        ",");
	                }
	            }
	            if (newsku.contains(StateConstants.PHYSICAL_DISCS_COUNT)) {
	                if (newsku.get(StateConstants.PHYSICAL_DISCS_COUNT) != null && !isInteger(newsku.get(
	                    StateConstants.PHYSICAL_DISCS_COUNT))) {
	                    message.append("physicaldiskscount is not a valid number for new serversku  - " + newsku.getName() +
	                        ",");
	                }
	            }
	            if (newsku.contains(StateConstants.PROCESSOR_COUNT)) {
	                if (newsku.get(StateConstants.PROCESSOR_COUNT) != null && !isInteger(newsku.get(
	                    StateConstants.PROCESSOR_COUNT))) {
	                    message.append("processorcount is not a valid number for new serversku - " + newsku.getName() +
	                        ",");
	                }
	            }
	        }
	    }
	    if (message.toString() != null && message.toString().length() > 1) {
	        return message.toString();
	    }
	    return null;
	}
	
	public static boolean isInteger(String s) {
	    try {
	        Integer.parseInt(s);
	    } catch (NumberFormatException e) {
	        return false;
	    }
	    return true;
	}

	public static boolean isJSON(String jsonString) {
	    ObjectMapper mapper = new ObjectMapper();
	    try {
	        mapper.readValue(jsonString, JsonNode.class);
	    } catch (Exception e) {
	        return false;
	    }
	    return true;
	}

	public static boolean isList(String list) {
	    try {
	    	String strs[] = list.split(",");
	        if(null != strs && strs.length >=1)
	        	return true;
	    } catch (Exception e) {
	        return false;
	    }
	    return false;
	}
	
	public Entity buildSkuFromEntity(Entity payloadEntity, Entity serversku) {
		if (payloadEntity == null) {
			LOG.WARN(this, "payloadEntity is null, cannot build sku from it");
			return null;
		}
		
		//set skuconfiguration values
		Entity skuconfiguration = new Entity(Entity.MULTISKU_SERVICE, "SkuConfiguration", payloadEntity.getName());
		skuconfiguration.set(StateConstants.BIOS_VERSIONS, payloadEntity.get(StateConstants.BIOS_VERSIONS));
		skuconfiguration.set(StateConstants.BMC_VERSIONS, payloadEntity.get(StateConstants.BMC_VERSIONS));
		skuconfiguration.set(StateConstants.RAID_CTRL_RAIDLEVELS, payloadEntity.get(StateConstants.RAID_CTRL_RAIDLEVELS));
		skuconfiguration.set(StateConstants.RAID_CTRL_VERSIONS, payloadEntity.get(StateConstants.RAID_CTRL_VERSIONS));
		
		//set serverhwmodel values
		String serverhwmodel = "factshwmodel";
		if (payloadEntity.contains(StateConstants.HW_MODEL)) {
			serverhwmodel = payloadEntity.get(StateConstants.HW_MODEL);
		}
		Entity serverhwmodelEntity =  new Entity(Entity.MULTISKU_SERVICE, "ServerHWModel", serverhwmodel);
		serverhwmodelEntity.set(StateConstants.LOGICAL_DISC_COUNT, payloadEntity.get(StateConstants.LOGICAL_DISC_COUNT));
		serverhwmodelEntity.set(StateConstants.MANUFACTURER, payloadEntity.get(StateConstants.MANUFACTURER));
		serverhwmodelEntity.set(StateConstants.META_DISC_COUNT, payloadEntity.get(StateConstants.META_DISC_COUNT));
		serverhwmodelEntity.set(StateConstants.RAID_CTRL_COUNT, payloadEntity.get(StateConstants.RAID_CTRL_COUNT));
		serverhwmodelEntity.set(StateConstants.PRODUCT_NAME, payloadEntity.get(StateConstants.PRODUCT_NAME));
		serverhwmodelEntity.set(StateConstants.PROCESSORS, payloadEntity.get(StateConstants.PROCESSORS));
		serverhwmodelEntity.set(StateConstants.RAID_CTRL_DEVICE, payloadEntity.get(StateConstants.RAID_CTRL_DEVICE));
		serverhwmodelEntity.set(StateConstants.NIC_SPEEDS, payloadEntity.get(StateConstants.NIC_SPEEDS));
		
		skuconfiguration.addChild("serverhwmodel", serverhwmodelEntity);
		
		//set new serverskus
		if (serversku != null) {
			List<Entity> serverskus = new ArrayList<Entity>();
			serverskus.add(serversku);
			skuconfiguration.addChildren("serversku", serverskus);
		} else {
			List<Entity> newServerSkusAdded = new ArrayList<Entity>();
			Entity serverskuentity = new Entity(Entity.MULTISKU_SERVICE, "serversku", "factsserversku");
			serverskuentity.set(StateConstants.MEMORY_TOTAL, payloadEntity.get(StateConstants.MEMORY_TOTAL));
			serverskuentity.set(StateConstants.NIC_COUNT, payloadEntity.get(StateConstants.NIC_COUNT));
			serverskuentity.set(StateConstants.PHYSICAL_PROCESSOR_COUNT, payloadEntity.get(StateConstants.PHYSICAL_PROCESSOR_COUNT));
			serverskuentity.set(StateConstants.PHYSICAL_DISCS_COUNT, payloadEntity.get(StateConstants.PHYSICAL_DISCS_COUNT));
			serverskuentity.set(StateConstants.PROCESSOR_COUNT, payloadEntity.get(StateConstants.PROCESSOR_COUNT));
			newServerSkusAdded.add(serverskuentity);
			
			skuconfiguration.addChildren("newskulist", newServerSkusAdded);
			
			//Adding new sku, shouldn't delete existing serversku relationship
			EntityResult existingServerSku= StateServer.getInstance().serverSku(serverhwmodel, StateServer.SOURCE.DEFAULT);
			if (existingServerSku != null && existingServerSku.getTotalNum() > 0) {
				List<Entity> oldserversku = existingServerSku.getResult();
				skuconfiguration.addChildren("serversku", oldserversku);
			}
		}
		
		//set updated fields
		if (payloadEntity.contains("updatedFields")) {
		    skuconfiguration.set("updatedFields", payloadEntity.get("updatedFields"));
		}
		if (payloadEntity.contains("serverskumatched")) {
			skuconfiguration.set("serverskumatched", payloadEntity.get("serverskumatched"));
		}
		if (payloadEntity.contains("notindb-raidctrlraidlevels")) {
			skuconfiguration.set("notindb-raidctrlraidlevels", payloadEntity.get("notindb-raidctrlraidlevels"));
		}
		if (payloadEntity.contains("notindb-raidctrlversions")) {
			skuconfiguration.set("notindb-raidctrlversions", payloadEntity.get("notindb-raidctrlversions"));
		}
		if (payloadEntity.contains("notindb-bmcversions")) {
			skuconfiguration.set("notindb-bmcversions", payloadEntity.get("notindb-bmcversions"));
		}
		if (payloadEntity.contains("notindb-biosversions")) {
			skuconfiguration.set("notindb-biosversions", payloadEntity.get("notindb-biosversions"));
		}
		if (payloadEntity.contains("notindb-processors")) {
			skuconfiguration.set("notindb-processors", payloadEntity.get("notindb-processors"));
		}
		if (payloadEntity.contains("notindb-raidctrldevice")) {
			skuconfiguration.set("notindb-raidctrldevice", payloadEntity.get("notindb-raidctrldevice"));
		}
		if (payloadEntity.contains("notindb-nicspeeds")) {
			skuconfiguration.set("notindb-nicspeeds", payloadEntity.get("notindb-nicspeeds"));
		}
		return skuconfiguration;
	}
	
	public boolean updateServerSku(JSONObject m_json, String user) {
		boolean success = false;
		
		String ticketId = null;
		try {
			ticketId = createAutoCRTicketForSKUChange(m_json.getString(StateConstants.SERVER_SKU), m_json.toString(), user);
			updateAutoCRTicketForSKUChange(ticketId, user);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to create Auto CR ticket for SKU change.");
		}
	    
		Entity serversku = new Entity(Entity.MULTISKU_SERVICE, "serversku", m_json.getString(StateConstants.SERVER_SKU));
		serversku.set(StateConstants.PHYSICAL_DISCS_COUNT, m_json.getString(StateConstants.PHYSICAL_DISCS_COUNT));
		serversku.set(StateConstants.PHYSICAL_PROCESSOR_COUNT, m_json.getString(StateConstants.PHYSICAL_PROCESSOR_COUNT));
		serversku.set(StateConstants.NIC_COUNT, m_json.getString(StateConstants.NIC_COUNT));
		serversku.set(StateConstants.PROCESSOR_COUNT, m_json.getString(StateConstants.PROCESSOR_COUNT));
		serversku.set(StateConstants.MEMORY_TOTAL, m_json.getString(StateConstants.MEMORY_TOTAL));

		success = StateUpdate.updateServerSku(serversku, user, ticketId);
		
		if (!StringUtils.isBlank(ticketId)) {
			try {
				closeAutoCRTicketForSKUChange(ticketId, user);
				LOG.DEBUG(this, "Ticket " + ticketId + " is closed.");
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to update Auto CR ticket for SKU change.");
			}
		}
		return success;
	}

}
