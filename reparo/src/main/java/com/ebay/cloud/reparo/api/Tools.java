package com.ebay.cloud.reparo.api;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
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

import org.apache.commons.lang.Validate;
import org.apache.commons.lang3.StringUtils;
import org.yaml.snakeyaml.util.UriEncoder;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.LoginUtil;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessPowerOffRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetCordonRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessSetMaintenanceWindowRequest;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSClient;
import com.ebay.cloud.reparo.cms.CMSUpdate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.data.MongoAssetOperationCandidateDao;
import com.ebay.cloud.reparo.domainconfig.DomainConfig;
import com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN;
import com.ebay.cloud.reparo.domainconfig.DomainConfigEditable;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.domainconfig.DomainConfigOption;
import com.ebay.cloud.reparo.domainconfig.DomainConfigOption.DomainConfigOptionType;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.action.EventAction;
import com.ebay.cloud.reparo.heatmap.action.TicketAction;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.Collector;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.base.MetricsStorage;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipeline;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerPipelineSupport;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sel.SelManager;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCache;
import com.ebay.cloud.reparo.heatmap.sensor.SensorCollector;
import com.ebay.cloud.reparo.heatmap.sensor.SensorManager;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.ChassisLevelCheckHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertActionHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertAnalyzeHandler;
import com.ebay.cloud.reparo.heatmap.sensor.pipeline.SensorAlertPipeline;
import com.ebay.cloud.reparo.heatmap.util.HeatMapUtil;
import com.ebay.cloud.reparo.index.BuildTickets;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.IPMIStatusAccess;
import com.ebay.cloud.reparo.ipmi.LOMStatus;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lcm.LifeCycleManager;
import com.ebay.cloud.reparo.lifemanagement.AssetLifeManager;
import com.ebay.cloud.reparo.lifemanagement.L1AutoTicketAssigneeAccess;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail;
import com.ebay.cloud.reparo.multisku.FactsEnum;
import com.ebay.cloud.reparo.multisku.SKUHelper;
import com.ebay.cloud.reparo.multisku.SKUReport;
import com.ebay.cloud.reparo.multisku.SKUUtil;
import com.ebay.cloud.reparo.multisku.validators.FactsSkuValidator;
import com.ebay.cloud.reparo.netforce.NetForceManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.DefaultPayloadPersist;
import com.ebay.cloud.reparo.payload.PayloadPersistService;
import com.ebay.cloud.reparo.payload.PayloadRecord;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowTools;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.snow.validation.TicketPriority;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.DuplicateBMCFqdnAudit;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NodeLomHealthUtil;
import com.ebay.cloud.reparo.util.ServletUtils;
import com.ebay.cloud.reparo.util.SkuDataMigration;
import com.ebay.cloud.reparo.util.SpcDataMigration;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import edu.emory.mathcs.backport.java.util.Collections;
import io.swagger.annotations.Api;
import io.swagger.annotations.SwaggerDefinition;
import io.swagger.annotations.Tag;
import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path("/tools")
@SwaggerDefinition(tags = @Tag(name = "Tools",
        description = "Admin tooling: SKU and SKU-sensor editors, config/property editors, payload validation, bulk job execution, breakfix/site-service ticket creation, bulk asset marking and SPC lookups."))
@Api(value = "/tools", tags = "Tools")
public class Tools {

	/**
	 * SkuEditor shows list of all SKUs supported with details
	 * 
	 * @param filter Optional filter parameter: verbose for detailed configuration
	 * @param message Optional message to display
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("skueditor")
	@Produces("application/json")
	public Response skueditor(@QueryParam("filter") String filter, @QueryParam("message") String message, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("skueditor", null, uriInfo,
				headers, request);
		try {
			SKUHelper helper = new SKUHelper();
			List<Entity> entities;
			if(StringUtils.equalsIgnoreCase(filter, "verbose")) {
				entities = helper.getAllSkuConfiguration();
			} else {
				entities = helper.getAllSkuList();
			}
			EntityResult skulist = new EntityResult();
			skulist.setResult(entities);
			r.setResult(skulist);
			r.setLabel("skueditor");
			r.getStatus().setStatusCode(PaasStatus.OK);
			if(StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/skueditor.jsp");
	}
	
	/**
	 * Get configuration for a specific SKU by name
	 *
	 * @param skuname The name of the SKU to retrieve configuration for
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
    @Path("skueditor/{skuname}")
    @Produces("application/json")
    public Response skuconfig(@PathParam("skuname") String skuname,
                    @QueryParam("output") String output,
                    @QueryParam("callback") String callback,
                    @Context HttpHeaders headers, @Context HttpServletRequest request,
                    @Context UriInfo uriInfo) {
            EntityResponse r = new EntityResponse("validatefirmware", null, uriInfo, headers, request);
            try {
                    SKUHelper helper = new SKUHelper();
                    Entity skuconfig = helper.getSingleSkuConfiguration(skuname);

                    EntityResult skulist = new EntityResult();
                    skulist.setResult(skuconfig);

                    r.setResult(skulist);
                    r.setLabel("skueditor");
                    r.getStatus().setStatusCode(PaasStatus.OK);

            } catch (Exception e) {
                    LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
                    return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
            }
            return r.finish(output, callback, "/dashboard/tools/skueditor.jsp");
    }
	
	
	/**
	 * SKU sensor editor shows list of all SKU sensors with details
	 *
	 * @param filter Optional filter parameter
	 * @param message Optional message to display
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("skusensoreditor")
	@Produces("application/json")
	public Response skusensoreditor(@QueryParam("filter") String filter, @QueryParam("message") String message, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("skusensoreditor", null, uriInfo,
				headers, request);
		try {
			List<Entity> entities;
			entities = SKUHelper.getAllSkuSensorList();
			EntityResult skulist = new EntityResult();
			skulist.setResult(entities);
			r.setResult(skulist);
			r.setLabel("skueditor");
			r.getStatus().setStatusCode(PaasStatus.OK);
			if(StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/skusensoreditor.jsp");
	}
	
	/**
	 * Payload validator for validating SKU configurations
	 *
	 * @param filter Optional filter parameter: verbose for detailed configuration
	 * @param message Optional message to display
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("payloadvalidator")
	@Produces("application/json")
	public Response payloadvalidator(@QueryParam("filter") String filter, @QueryParam("message") String message, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("payloadeditor", null, uriInfo,
				headers, request);
		try {
			SKUHelper helper = new SKUHelper();
			List<Entity> entities;
			if(StringUtils.equalsIgnoreCase(filter, "verbose")) {
				entities = helper.getAllSkuConfiguration();
			} else {
				entities = helper.getAllSkuList();
			}
			EntityResult skulist = new EntityResult();
			skulist.setResult(entities);
			r.setResult(skulist);
			r.setLabel("skuvalidator");
			r.getStatus().setStatusCode(PaasStatus.OK);
			if(StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU skuvalidator failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/payloadvalidator.jsp");
	}
	
	
	/**
	 * Configuration editor for system properties
	 *
	 * @param filter Optional filter parameter
	 * @param message Optional message to display
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("configeditor")
	@Produces("application/json")
	public Response configeditor(@QueryParam("filter") String filter, @QueryParam("message") String message, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("configeditor", null, uriInfo,
				headers, request);
		try {
			List<Entity> entities = new ArrayList<Entity>();
			try {
				String sql = "select name as targets from reparo_properties";
				List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
				if(list!=null && list.size()>0){
					for(PSUBlackList ls: list){
						String v = ls.getTargets();
						if(StringUtils.isNotBlank(v)) {
							Entity entity = new Entity(null,null,v);
							entities.add(entity);
						}
					}
				}
			} catch (Exception ignore) {}
			
			EntityResult configlist = new EntityResult();
			configlist.setResult(entities);
			r.setResult(configlist);
			r.setLabel("configeditor");
			r.getStatus().setStatusCode(PaasStatus.OK);
			if(StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "load configs failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/configeditor.jsp");
	}

	
	/**
	 * Load a specific property by name
	 *
	 * @param name The name of the property to load
	 * @param filter Optional filter parameter
	 * @param message Optional message to display
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Path("loadproperty/{name}")
	@Produces("application/json")
	public Response loadproperty(@PathParam("name")String name, @QueryParam("filter") String filter, @QueryParam("message") String message, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("configeditor", null, uriInfo,
				headers, request);
		try {
			List<Entity> entities = new ArrayList<Entity>();
			try {
				String sql = "select value as targets from reparo_properties where name='"+name+"'";
				List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
				if(list!=null && list.size()>0){
					for(PSUBlackList ls: list){
						String v = ls.getTargets();
						if(StringUtils.isNotBlank(v)) {
							Entity entity = new Entity(null,null,v);
							entities.add(entity);
						}
					}
				}
			} catch (Exception ignore) {}
			
			EntityResult configlist = new EntityResult();
			configlist.setResult(entities);
			r.setResult(configlist);
			r.setLabel("configload");
			r.getStatus().setStatusCode(PaasStatus.OK);
			if(StringUtils.isNotBlank(message)) {
				r.getStatus().setMessage(message);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "load configs failed: " + uriInfo.getPath());
			return r.finish(output, callback, null, e);
		}			
		return r.finish(output, callback, null);
	}
	
	
	
    /**
     * Update a property value
     *
     * @param input JSON input containing name and value of the property to update
     * @param output Optional output type: json | html (default)
     * @param callback The JSON callback method to be returned with the response
     *                 object (optional)
     * @param headers Raw HTTP headers for the request. Typically include:
     *                - Content-Type: application/json
     *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
     * @param request The HTTP servlet request
     * @param uriInfo URI information for the request
     * @response.representation.200.mediaType application/json
     * @return the json status object
     */
    @POST
    @Path("updateproperty")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
    public Response updateproperty(        
        String input,
        @QueryParam("output") String output,
        @QueryParam("callback") String callback,
        @Context HttpHeaders headers,
        @Context HttpServletRequest request,
        @Context UriInfo uriInfo) {
    	 EntityResponse r = new EntityResponse("updateproperty", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);
        try {        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String name = inputs.get("name").asText();            
            String value = inputs.get("value").asText();
            
            try {
    			int result = DBAccess.updateNewDB("update reparo_properties set value='"+value+"' where name='"+name+"'");
    			if(result>0){
                	r.getStatus().setStatusCode(PaasStatus.OK);
                }
    		} catch (Exception e) {
    			LOG.ERROR(this, "updatePropertyByName "+name+" error, "+e.getMessage());    			
    		}            						
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "updateproperty failure: " + e.getMessage());
            return r.finish(callback, e);
        }
        return r.finish(callback);
    }

	private EntityResult parseSKUList(Entity yamlEntity, String skuname, String action) {
		int c = 0;
		int raidLogicDiskCount = 0;
		long raidTotalLogicalDiskSize = 0;
		for(String key: yamlEntity.getKeys()) {
			if(StringUtils.startsWith(key, "disks::") && StringUtils.endsWith(key, "::model")) {
				c++;
			}
			if(StringUtils.startsWith(key, "disks::sd") && StringUtils.containsIgnoreCase(key, "::size_bytes")) {
				try {
					long rr = Long.parseLong(yamlEntity.get(key).trim())/1024;
					raidTotalLogicalDiskSize += rr;
					raidLogicDiskCount ++;
				}catch(Exception ignore) {}
			}
		}
		String LogicalDiskCount = c+"";
		String sku = yamlEntity.get("sku");
		String manufacturer = yamlEntity.get("manufacturer");
		String metadisk_count = yamlEntity.get("metadisk_count");
		String raidctrl_count = yamlEntity.get("raidctrl_count");
		String productname = yamlEntity.get("productname");
		String processors_models = yamlEntity.get("processors::models");
		if(StringUtils.isNotBlank(processors_models)) {
			processors_models = StringUtils.substringBefore(processors_models, ",");
			processors_models = StringUtils.substringAfter(processors_models, "[");
		}
		StringUtils.replace(processors_models, "\"", "");
		String raidctrldevice = yamlEntity.get("raidctrl1_device");

		Entity raidattributes = SKUUtil.mapraidctr(yamlEntity);
		raidctrldevice = SKUUtil.getRaidCtrlDeviceNew(raidattributes, yamlEntity);

		String nic_count = yamlEntity.get("nic_count");
		String nic1_speed = yamlEntity.get("nic1_speed");
		String nic2_speed = yamlEntity.get("nic2_speed");
		String memory_dimm_total = yamlEntity.get("memory_dimm_total");
		if(StringUtils.isBlank(memory_dimm_total) || StringUtils.equalsIgnoreCase(memory_dimm_total, "null")) {
			memory_dimm_total = yamlEntity.get("memory::system::total");
			if(StringUtils.isBlank(memory_dimm_total) || StringUtils.equalsIgnoreCase(memory_dimm_total, "null")) {
				memory_dimm_total = yamlEntity.get("memorysize");
			}
		}
		memory_dimm_total = StringUtils.substringBefore(memory_dimm_total, " ");
		memory_dimm_total = StringUtils.substringBefore(memory_dimm_total, ".");

		String physicalprocessorcount = yamlEntity.get("physicalprocessorcount");
		String disks_count = yamlEntity.get("disks_count");
		String processorcount = yamlEntity.get("processorcount");
		String bmc_version = yamlEntity.get("bmc_version");
		String bios_version = yamlEntity.get("bios_version");
		String raidctrlraidlevel = yamlEntity.get("raidctrl1_ld1_raidlevel");
		String raidctrl1_version = yamlEntity.get("raidctrl1_version");
		String nvidia_3d_controller = yamlEntity.get("nvidia_3d_controller");
		String nvidia_3d_count = yamlEntity.get("nvidia_3d_count");
		String nvidia_3d_type = yamlEntity.get("nvidia_3d_type");

		if (skuname == null || skuname.isEmpty()) {
			skuname = productname;
		}

		Entity skuconfig = new Entity(null,null,skuname+"-SKU-CFG");
		Entity cpWrapperEntity = new Entity(null,null,skuname+"-SKU-CFG-BIOS");
		cpWrapperEntity.set("component", "BIOS");
		cpWrapperEntity.set("operations", "");
		Entity itEntity = new Entity(null,null,"firmwareVersion");
		itEntity.set("value", "{\"accept\": \""+bios_version+"\",\"default\": \""+bios_version+"\"}");
		cpWrapperEntity.addChild("configurationDetails", itEntity);
		skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);

		cpWrapperEntity = new Entity(null,null,skuname+"-SKU-CFG-BMC");
		cpWrapperEntity.set("component", "BMC");
		cpWrapperEntity.set("operations", "");
		itEntity = new Entity(null,null,"firmwareVersion");
		itEntity.set("value", "{\"accept\": \""+bmc_version+"\",\"default\": \""+bmc_version+"\"}");
		cpWrapperEntity.addChild("configurationDetails", itEntity);
		skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);

		if(raidctrl_count!=null && Integer.parseInt(raidctrl_count)>0) {
			cpWrapperEntity = new Entity(null,null,skuname+"-SKU-CFG-RAID");
			cpWrapperEntity.set("component", "RAID");
			cpWrapperEntity.set("operations", "");
			itEntity = new Entity(null,null,"firmwareVersion");
			itEntity.set("value", "{\"accept\": \""+raidctrl1_version+"\",\"default\": \""+raidctrl1_version+"\"}");
			cpWrapperEntity.addChild("configurationDetails", itEntity);
			if(StringUtils.equalsIgnoreCase(raidctrlraidlevel, "raid0")) {
				itEntity = new Entity(null,null,"raidLevel");
				itEntity.set("value", "{\"accept\": \""+raidctrlraidlevel+"\",\"details\": { \"raid0\" : { \"totalLogicDiskSize\": \""+raidTotalLogicalDiskSize+"\", \"logicalDiskCount\": "+raidLogicDiskCount+"}}}");
				cpWrapperEntity.addChild("configurationDetails", itEntity);
			}
			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
		}

		if(StringUtils.isNotBlank(nvidia_3d_controller)) {
			cpWrapperEntity = new Entity(null,null,skuname+"-SKU-CFG-GPU");
			cpWrapperEntity.set("component", "GPU");
			cpWrapperEntity.set("operations", "");
			itEntity = new Entity(null,null,"details");
			itEntity.set("value", "{\"nvidia_3d_controller\": \""+nvidia_3d_controller+"\",\"nvidia_3d_count\": \""+nvidia_3d_count+"\",\"nvidia_3d_type\": \""+nvidia_3d_type+"\"}");
			cpWrapperEntity.addChild("configurationDetails", itEntity);
			skuconfig.addChild("ComponentConfigurations", cpWrapperEntity);
		}

		skuconfig.set("resourceId", skuname+"-SKU-CFG");
		skuconfig.set("operations", "{}");

		skuconfig.set("bmcversions", "{\"latestversion\": \""+bmc_version+"\",\"versions\": \""+bmc_version+"\"}");
		skuconfig.set("biosversions", "{\"latestversion\": \""+bios_version+"\",\"versions\": \""+bios_version+"\"}");

		skuconfig.set("action", "update");
		skuconfig.set("operations", "{}");
		skuconfig.set("operations", "{}");

		Entity serverhwmodel = new Entity(null,null,skuname+"-SKU");
		serverhwmodel.set("logicaldiskCount", LogicalDiskCount);
		serverhwmodel.set("raidctrlcount", raidctrl_count);
		serverhwmodel.set("nicspeeds", "{\"nic1\": \""+nic1_speed+"\",\"nic2\": \""+nic2_speed+"\"}");
		serverhwmodel.set("productname", productname);
		serverhwmodel.set("metadiskcount", metadisk_count);
		serverhwmodel.set("processors", processors_models);
		if(StringUtils.isNotBlank(raidctrldevice)) {
			serverhwmodel.set("raidctrldevice", raidctrldevice);
			skuconfig.set("raidctrlraidlevels", raidctrlraidlevel);
			skuconfig.set("raidctrlversions", "{\"latestversion\": \""+raidctrl1_version+"\",\"versions\": \""+raidctrl1_version+"\"}");
		}
		serverhwmodel.set("manufacturer", manufacturer);
		skuconfig.addChild("serverhwmodel", serverhwmodel);

		Entity serverSku = new Entity(null, "ServerSku", sku);
		serverSku.set("niccount", nic_count);
		serverSku.set("memorytotal", memory_dimm_total+" GB");

		serverSku.set("processorcount", processorcount);
		serverSku.set("phyprocessorcount", physicalprocessorcount);
		serverSku.set("physicaldiskscount", disks_count);

		List<Entity> serverskuList = new ArrayList<Entity>();
		List<Entity> serverskuListExist = StateServer
				.getInstance().getServerSkuByAttribute(memory_dimm_total,nic_count,physicalprocessorcount,disks_count,processorcount);
		if (serverskuListExist!=null && serverskuListExist.size()>0) {
			skuconfig.addChildren("serversku", serverskuListExist);
		} else {
			serverskuList.add(serverSku);
			skuconfig.addChildren("serversku", serverskuList);
		}
		EntityResult availableSkus = StateServer.getInstance()
				.listServerSku(StateServer.SOURCE.DEFAULT);
		skuconfig.addChildren("skulist", availableSkus.getResult());
		List<Entity> skuConfigurationList = StateServer.getInstance().listSkuConfiguration();
		skuconfig.addChildren("skuconfiglist", skuConfigurationList);
		skuconfig.set("action", action);
		EntityResult skulist = new EntityResult();
		skulist.setResult(skuconfig);
		return skulist;
	}

	/**
	 * Opens the skuconfiguration page in editable mode
	 * 
	 * @param skuname Optional name of the SkuConfiguration that needs to open in edit mode
	 * @param skufacts Optional facts yaml for the asset. When provided it is used
	 *                 directly instead of loading the latest payload from the
	 *                 reparo db
	 * @param action Action can be either Update/Create
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Path("editsku/")
	@Produces("application/json")
	public Response editsku(@FormParam("skuname") String skuname,
			@FormParam("skufacts") String skufacts,
			@FormParam("action") String action,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("editsku", null, uriInfo, headers, request);
		try {
			if(StringUtils.isNotBlank(skufacts)) {
				EntityResult yamlEntityResult = ConverterUtils.convertJson(skufacts, null);
				if(yamlEntityResult != null && yamlEntityResult.getTotalNum() == 1) {
					EntityResult skulist = parseSKUList(yamlEntityResult.getSingle(), null, action);
					r.setResult(skulist);
					r.setLabel("editsku");
					r.getStatus().setStatusCode(PaasStatus.OK);
				}else {
					LOG.ERROR(this, "no SKU found for provided SKU facts: " + skufacts);
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("no SKU found for provided SKU facts: " + skufacts);
				}
			} else if (Validator.isAsset(skuname)) {
				StorageManager storageManager = StorageFactory.createStorageManager();
				PayloadPersistService persistService  = new DefaultPayloadPersist(storageManager);
				PayloadRecord payloadRecord = persistService.loadAssetLatestPayload(skuname);
				Calendar calendar = Calendar.getInstance();
				calendar.add(Calendar.DAY_OF_YEAR, -PaasContext.getIntProperty("payload.latest.days", 3));
				if(null != payloadRecord){
					Date createDate = new Date(payloadRecord.getCreateTime().getTime());
					if(createDate.after(calendar.getTime())){
						String factsyaml = payloadRecord.getPayload();
						LOG.INFO(SKUReport.class, "import sku: fresh payload found in reparo db>>" + skuname);
						EntityResult yamlEntityResult = ConverterUtils.convertYaml(factsyaml, null);
						if(yamlEntityResult != null && yamlEntityResult.getTotalNum() == 1) {
							EntityResult skulist = parseSKUList(yamlEntityResult.getSingle(), skuname, action);
							r.setResult(skulist);
							r.setLabel("editsku");
							r.getStatus().setStatusCode(PaasStatus.OK);
						}else {
							LOG.ERROR(this, "no SKU found for given asset ID: " + skuname);
							r.getStatus().setStatusCode(PaasStatus.ERROR);
							r.getStatus().setMessage("no SKU found for given asset ID: " + skuname);
						}
					} else {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage(skuname + " no fresh payload submitted from foreman in last 3 days");
					}
				} else {
					LOG.ERROR(this, "no SKU found for given asset ID: " + skuname);
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("no SKU found for given asset ID: " + skuname);
				}
			} else if (StringUtils.isNotBlank(skuname)) {
				EntityResult availableSkus = StateServer.getInstance()
						.listServerSku(StateServer.SOURCE.DEFAULT);
				List<Entity> skuConfigurationList = StateServer.getInstance().listSkuConfiguration();
				SKUHelper helper = new SKUHelper();
				Entity skuconfig = helper.getSkuConfiguration(skuname);
				if (skuconfig != null) {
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
					skuconfig.set("action", action);
					skuconfig.addChildren("skulist", availableSkus.getResult());
					skuconfig.addChildren("skuconfiglist", skuConfigurationList);
					EntityResult skulist = new EntityResult();
					skulist.setResult(skuconfig);
					r.setResult(skulist);
					r.setLabel("editsku");
					r.getStatus().setStatusCode(PaasStatus.OK);
				}else {
					LOG.ERROR(this, skuname + " not found in CMS");
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage(skuname + " not found in CMS");
				}
			} else {
				LOG.ERROR(this, "no valid SKU facts provided or not found for given asset ID");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("no valid SKU facts provided or not found for given asset ID");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Error: "+e.getMessage());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/tools/updatesku_new.jsp");
	}
	
	/**
	 * Get the list of all SKU configurations.
	 * <p>
	 * Route: {@code GET /tools/getskulist}
	 * <p>
	 * Returns SKU configuration entities from CMS/StateServer.
	 *
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@GET
	@Path("getskulist")
	@Produces("application/json")
	public Response editsku(						
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("getskulist", null, uriInfo, headers, request);
		try {			
			List<Entity> skuConfigurationList = StateServer.getInstance().listSkuConfiguration();
			EntityResult skulist = new EntityResult();
			skulist.setResult(skuConfigurationList);
			r.setResult(skulist);
			r.setLabel("getskulist");
			r.getStatus().setStatusCode(PaasStatus.OK);					
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Error: "+e.getMessage());
			LOG.ERROR(this, e, "getskulist failed: " + uriInfo.getPath());
			return r.finish(callback, e);
		}
		return r.finish(callback);
	}
	
	
	/**
	 * Open the SKU sensor configuration editor in editable mode.
	 * <p>
	 * Route: {@code GET /tools/editskusensor/{skuname}/action/{action}}
	 * <p>
	 * Loads the sensor configuration if it exists; otherwise constructs a default
	 * skeleton with a fixed component list.
	 *
	 * @param skuname Name of the SKU sensor configuration to edit
	 * @param action Action label (typically {@code update} or {@code create})
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/HTML response
	 */
	@GET
	@Path("editskusensor/{skuname}/action/{action}")
	@Produces("application/json")
	public Response editskusensor(@PathParam("skuname") String skuname,
			@PathParam("action") String action,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("editsku", null, uriInfo, headers, request);
		try {
			EntityResult availableSkus = StateServer.getInstance()
					.listServerSku(StateServer.SOURCE.DEFAULT);
			SKUHelper helper = new SKUHelper();
			Entity skuconfig = helper.getSkuSensorConfiguration(skuname);
			if (skuconfig == null) {				
				JsonParser jsonParser = new JsonParser();
				skuconfig = new Entity(null,null,skuname);
    			String[] componentList = new String[] {"PSU","TEMP","BATTERY","VOLT","FAN","MEMORY","CPU","HDD"};
    			for (String component: componentList) {
        			Entity cpWrapperEntity = new Entity(null,null,skuname);
        			cpWrapperEntity.set("component", component);    		        			
        			JsonObject cpDetailsJsonObject = jsonParser.parse("{\"option1\":[]}").getAsJsonObject();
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
			skuconfig.set("action", action);
			skuconfig.addChildren("skulist", availableSkus.getResult());
			EntityResult skulist = new EntityResult();
			skulist.setResult(skuconfig);
			r.setResult(skulist);
			r.setLabel("editsku");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/updateskusensor.jsp");
	}

	/**
	 * Create or update a SKU configuration from the editor UI submission.
	 * <p>
	 * Route: {@code POST /tools/updatesku/}
	 * <p>
	 * Reads form parameters from {@link HttpServletRequest} (see
	 * {@link SKUHelper#buildSkuconfiguration(HttpServletRequest)}), validates, and
	 * performs create/update.
	 * <p>
	 * On success this endpoint redirects to {@code /tools/skueditor?message=...}.
	 * 
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return a redirect or JSON/HTML response on validation failures
	 */
	@POST
	@Path("updatesku/")
	@Produces("application/json")
	public Response updatesku(@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("updatesku", null, uriInfo,
				headers, request);
		try {
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback,
						"/dashboard/tools/skueditor.jsp");
			}

			String action = request.getParameter("skuaction");
			Validate.notEmpty(action, "action may not be empty");
			SKUHelper helper = new SKUHelper();
			Entity skuConfiguration = helper.buildSkuconfiguration(request);

			if (!helper.validateSku(skuConfiguration, action)) {
				EntityResult availableSkus = StateServer.getInstance()
						.listServerSku(StateServer.SOURCE.DEFAULT);
				skuConfiguration.addChildren("skulist",
						availableSkus.getResult());
				skuConfiguration.set("action", action);
				EntityResult skulist = new EntityResult();
				skulist.setResult(skuConfiguration);
				r.setResult(skulist);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(skuConfiguration.get("message"));
				return r.finish(output, callback,
						"/dashboard/tools/updatesku_new.jsp");
			}

			if (!helper.updateSku(skuConfiguration, action, r.getUser())) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
			r.getStatus().setMessage(skuConfiguration.get("message"));
			String message = skuConfiguration.get("message");
			return r.redirectSeeOther("/tools/skueditor?message="+UriEncoder.encode(message));
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
	}
	
	
	/**
	 * Create or update a SKU configuration via a lightweight API.
	 * <p>
	 * Route: {@code POST /tools/createupdatesku/}
	 * <p>
	 * Expects SKU configuration parameters in the form body.
	 * Uses {@link SKUHelper#buildSkuconfigurationLite(HttpServletRequest)}.
	 *
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request containing SKU configuration parameters
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
	@Path("createupdatesku/")
	@Produces("application/json")
	public Response createupdatesku(
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("createupdatesku", null, uriInfo,
				headers, request);
		try {
			if (!r.hasPermission(request, true)) {
				return r.finish(callback);
			}
			
			String action = request.getParameter("skuaction");
			Validate.notEmpty(action, "action may not be empty");
			SKUHelper helper = new SKUHelper();
			Entity skuConfiguration = helper.buildSkuconfigurationLite(request);
			
			String message = helper.validateSkuconfig(skuConfiguration, action);
			if (StringUtils.isNotBlank(message)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(message);
				return r.finish(callback);
			}
			
			if (!helper.createUpdateSku(skuConfiguration, action, r.getUser())) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
			r.getStatus().setMessage(skuConfiguration.get("message"));
			return r.finish(callback);
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(callback, e);
		}
	}
	
	
	/**
	 * Create a new server SKU.
	 * <p>
	 * Route: {@code POST /tools/createserversku/}
	 * <p>
	 * Expects server SKU parameters in the form body.
	 *
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request containing server SKU parameters
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
	@Path("createserversku/")
	@Produces("application/json")
	public Response createserversku(
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("createserversku", null, uriInfo,
				headers, request);
		try {
			if (!r.hasPermission(request, true)) {
				return r.finish(callback);
			}

			SKUHelper helper = new SKUHelper();
			List<Entity> serverSkuList = helper.buildServerSku(request);
			String message = helper.validateServerSku(serverSkuList);
			if (StringUtils.isNotBlank(message)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(message);
				return r.finish(callback);
			}
			message = helper.createServerSku(serverSkuList, r.getUser());
			if (StringUtils.isNotBlank(message)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				r.getStatus().setStatusCode(PaasStatus.OK);
				message = "update success";
			}
			r.getStatus().setMessage(message);
			return r.finish(callback);
		} catch (Exception e) {
			LOG.ERROR(this, e, "createserversku failed: " + uriInfo.getPath());
			return r.finish(callback, e);
		}
	}
	
	
	
	/**
	 * Delete a SKU configuration by ID.
	 * <p>
	 * Route: {@code POST /tools/deletesku/{skuid}}
	 * <p>
	 * Deletion may be rejected when the SKU is still referenced by assets.
	 *
	 * @param skuid The ID of the SKU to delete
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
	@Path("deletesku/{skuid}")
	@Produces("application/json")
	public Response deletesku(
			@PathParam("skuid")String skuid,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("deletesku", null, uriInfo,
				headers, request);
		try {
			if (!r.hasPermission(request, true)) {
				return r.finish(callback);
			}
			if(StateServer.getInstance().isSkuInUse(skuid)) {
				r.getStatus().setMessage("deletion failed. "+skuid+" is still in use by other assets.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				return r.finish(callback);
			}
			SKUHelper helper = new SKUHelper();
			Entity skuConfiguration = helper.buildSkuconfigurationLite(request);			
			skuConfiguration.setName(skuid);
			if (!helper.deleteSku(skuConfiguration, r.getUser())) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
			r.getStatus().setMessage(skuConfiguration.get("message"));
			return r.finish(callback);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "delete sku failed: " + uriInfo.getPath());
			r.getStatus().setMessage("deletion failed. "+e.getMessage());
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(callback, e);
		}
	}
	
	
	/**
	 * Update a SKU sensor configuration from the editor UI submission.
	 * <p>
	 * Route: {@code POST /tools/updateskusensor/}
	 * <p>
	 * Reads form parameters from {@link HttpServletRequest} and persists the
	 * configuration. On success redirects to
	 * {@code /tools/skusensoreditor?message=...}.
	 *
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request containing SKU sensor parameters
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return a redirect or JSON/HTML response
	 */
	@POST
	@Path("updateskusensor/")
	@Produces("application/json")
	public Response updateskusensor(@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("updatesku", null, uriInfo,
				headers, request);
		try {
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback,
						"/dashboard/tools/skusensoreditor.jsp");
			}

			String action = request.getParameter("skuaction");
			Validate.notEmpty(action, "action may not be empty");
			SKUHelper helper = new SKUHelper();
			Entity skuConfiguration = helper.buildSkuconfiguration(request);

			if (!helper.updateSkuSensor(skuConfiguration, action, r.getUser())) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
			r.getStatus().setMessage(skuConfiguration.get("message"));
			String message = skuConfiguration.get("message");
			return r.redirectSeeOther("/tools/skusensoreditor?message="+UriEncoder.encode(message));
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
	}

	/**
	 * Create (or update) a SKU from a facts.yaml payload.
	 * <p>
	 * Route: {@code POST /tools/createsku}
	 * <p>
	 * The payload is expected as a form field named {@code payload}.
	 * 
	 * @param payload The facts.yaml payload to create SKU from
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/yamlsku.jsp} on success)
	 */
	@POST
	@Path("createsku")
	@Produces("application/json")
	public Response createskufromfacts(
			@FormParam("payload") final String payload,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		Entity skuConfiguration;
		LOG.DEBUG(this, "Reached create sku from facts");
		EntityResponse r = new EntityResponse("createskufromfacts", null,
				uriInfo, headers, request);
		try {
			Validate.isTrue(StringUtils.isNotBlank(payload),
					"Payload maynot be empty");
			SKUUtil util = new SKUUtil();
			// build payload entity
			Entity payloadEntity = util.buildSkuFromFacts(payload);
			Validate.isTrue(
					(payloadEntity != null),
					String.format("Failed to generate sku from the given payload, please provide a valid payload"));

			SKUHelper helper = new SKUHelper();
			Entity updateskuEntity = new Entity("updateskuattr", "updatesku",
					"payloadattr");
			// validate the sku for new or update the existing sku
			FactsSkuValidator valid = new FactsSkuValidator();
			boolean updatesku = valid.validatefactssku(payloadEntity,
					updateskuEntity);
			Entity serversku = valid.validateServerSku(payloadEntity,
					updateskuEntity);
			String action = "create";
			if (updatesku) {
				action = "update";
				skuConfiguration = helper.buildSkuFromEntity(updateskuEntity,
						serversku);
			} else {
				skuConfiguration = helper.buildSkuFromEntity(payloadEntity,
						serversku);
			}

			EntityResult availableSkus = StateServer.getInstance()
					.listServerSku(StateServer.SOURCE.DEFAULT);
			skuConfiguration.addChildren("skulist", availableSkus.getResult());
			String skupayload = URLEncoder.encode(payload, "UTF-8");
			skuConfiguration.set("payload", skupayload);
			skuConfiguration.set("action", action);
			EntityResult skulist = new EntityResult();
			skulist.setResult(skuConfiguration);
			r.setResult(skulist);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, callback, "/dashboard/tools/yamlsku.jsp");

		} catch (Exception e) {
			LOG.ERROR(this, e,
					"Creation of sku from facts failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
	}

	/**
	 * Create a SKU from facts.yaml without checking existing SKUs.
	 * <p>
	 * Route: {@code POST /tools/payloadsku}
	 * <p>
	 * The {@code payload} is URL-decoded before processing.
	 *
	 * @param payload The facts.yaml payload to create SKU from
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/yamlsku.jsp} on success)
	 */
	@POST
	@Path("payloadsku")
	@Produces("application/json")
	public Response payloadsku(@FormParam("payload") String payload,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		Entity skuConfiguration;
		LOG.DEBUG(this, "Reached payload sku from facts");
		EntityResponse r = new EntityResponse("payloadsku", null, uriInfo,
				headers, request);
		try {
			payload = URLDecoder.decode(payload, "UTF-8");
			Validate.isTrue(StringUtils.isNotBlank(payload),
					"Payload maynot be empty");
			SKUUtil util = new SKUUtil();
			// build payload entity
			Entity payloadEntity = util.buildSkuFromFacts(payload);
			Validate.isTrue(
					(payloadEntity != null),
					String.format("Failed to generate sku from the given payload, please provide a valid payload"));

			SKUHelper helper = new SKUHelper();
			Entity updateskuEntity = new Entity("updateskuattr", "updatesku",
					"payloadattr");
			// validate the sku for new or update the existing sku
			FactsSkuValidator valid = new FactsSkuValidator();
			Entity serversku = valid.validateServerSku(payloadEntity,
					updateskuEntity);
			String action = "create";
			skuConfiguration = helper.buildSkuFromEntity(payloadEntity,
					serversku);

			EntityResult availableSkus = StateServer.getInstance()
					.listServerSku(StateServer.SOURCE.DEFAULT);
			skuConfiguration.addChildren("skulist", availableSkus.getResult());
			skuConfiguration.set("action", action);
			EntityResult skulist = new EntityResult();
			skulist.setResult(skuConfiguration);
			r.setResult(skulist);
			r.getStatus().setStatusCode(PaasStatus.OK);
			return r.finish(output, callback, "/dashboard/tools/yamlsku.jsp");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Creation of payload sku from facts failed: "
					+ uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
	}

	/**
	 * Get the list of all server SKUs.
	 * <p>
	 * Route: {@code GET /tools/serversku}
	 *
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/editserversku.jsp} on success)
	 */
	@GET
	@Path("serversku")
	@Produces("application/json")
	public Response serversku(@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("serversku", null, uriInfo,
				headers, request);
		try {
			EntityResult serverSkuList = StateServer.getInstance()
					.listServerSku(StateServer.SOURCE.DEFAULT);
			r.setResult(serverSkuList);
			r.setLabel("serverskulist");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/editserversku.jsp");
	}
	
	
	/**
	 * Get a list of unpingable LOMs (Lights-Out Management interfaces).
	 * <p>
	 * Route: {@code GET /tools/unpingableloms}
	 * <p>
	 * When {@code recheck=true}, this endpoint performs parallel checks and may
	 * update the latest LOM status rows in the database.
	 *
	 * @param type Optional filter by type
	 * @param date Optional filter by date
	 * @param recheck Whether to recheck the unpingable LOMs
	 * @param rechecktype Type of recheck to perform (exist, ping, match, or All)
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/lomunping.jsp})
	 */
	@GET
	@Path("unpingableloms")
	@Produces("application/json")
	public Response unpingableloms(
			@QueryParam("type") String type,
			@QueryParam("date") String date,
			@QueryParam("recheck") String recheck,
			@QueryParam("rechecktype") String rechecktype,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("unpingableloms", null, uriInfo,
				headers, request);
		try {		
			if(StringUtils.equalsIgnoreCase(recheck, "true")) {
				/*
				HashMap<String, String> assetStatusMap = new HashMap<String, String>();
				HashMap<String, String> assetTypeMap = new HashMap<String, String>();
				try{
					assetStatusMap = (HashMap)CacheManager.getInstance().get("assetStatusMap");
					assetTypeMap = (HashMap)CacheManager.getInstance().get("assetTypeMap");				
				}catch(Exception ignore){}

				if(assetStatusMap==null || assetTypeMap==null || assetStatusMap.size()==0 || assetTypeMap.size()==0){
					assetStatusMap = new HashMap<String, String>();
					assetTypeMap = new HashMap<String, String>();
					try {
						EntityResult result = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"),
							      "asset*", 999999, true);
						if(result!=null && result.getTotalNum()>0) {
					      for(Entity en : result.getResult()) {
					      	if(StringUtils.isNotBlank(en.get("assetid"))){
					      		try {
					      			assetTypeMap.put(en.get("assetid"), en.get("computetype"));
						      		assetStatusMap.put(en.get("assetid"), en.get("healthstatus"));
					      		}catch(Exception ignore) {}
					      	}
					      }
						}
					}catch(Exception ignore) {}												
				}*/
				List<LOMStatus> lomStatusList = IPMIStatusAccess.getLatestUnpingableLomStatus(type);
				if(lomStatusList!=null) {
					ExecutorService executor = PaasContext.newFixedThreadPool(100,90000);
					final List<String> updateList = Collections.synchronizedList(new ArrayList<String>());
					
					for(LOMStatus lomStatus: lomStatusList){
						String assetid = lomStatus.getAssetid();
						String lomip = lomStatus.getLomip();
						int alertType = lomStatus.getError_type();
						String aType = "unknown";
						if(alertType==1){
							aType = "exist";
						}else if(alertType==2){
							aType = "ping";
						}else if(alertType==4){
							aType = "match";
						}
						if(StringUtils.equalsIgnoreCase(aType, rechecktype) || StringUtils.equalsIgnoreCase(rechecktype, "All")) {							
							try {
								executor.submit( new RecheckLOM(assetid, lomip, aType, updateList));
							} catch (Exception ignore) {}							
						}
					}
					
					executor.shutdown();
					executor.awaitTermination(5, TimeUnit.MINUTES);
					
					LOG.INFO(this, "recheck unpingable loms insert number is >>>"+updateList.size());
					if(updateList.size()>0){
						try {
							int successCount = 0;
							List<String> chunk = new ArrayList<String>();
							for (int i = 0; i < updateList.size(); i++) {
								chunk.add(updateList.get(i));
								if ((i != 0 && i % 100 == 0) || (i % 100 != 0 && i == updateList.size() - 1)) {
									for (int j = 0; j < chunk.size(); j++) {
										int rowsUpdated = DBAccess.updateNewDB(chunk.get(j));
										if (rowsUpdated > 0) {
											successCount++;
										} else {
											throw new Exception("recheck unpingable loms error>>>no rows updated for sql index " + (i - chunk.size() + 1 + j));
										}
									}
									chunk.clear();
								}
							}
							if (successCount != updateList.size()) {
								LOG.ERROR(this, "recheck unpingable loms error>>>rows updated " + successCount + "/" + updateList.size());
							}
						} catch (Exception e) {
							LOG.ERROR(this, "recheck unpingable loms error>>>"+e.getMessage());
						}
					}
					
				}
				
//				IMetricManager lomMetricManager = new LomMetricManager();
//				Collector lomCollector = new LomCollector();
//				lomMetricManager.setCollector(lomCollector);
//				BaseOperationalCache lomCache = new LomCache();
//				lomCollector.setCache(lomCache);
//				lomMetricManager.setStorage(new MetricsStorage(MetricType.LOM_METRIC));												
//				List<BMCFade> assetBMCs = HeatMapUtil.loadAssetsBMC(targets);
//				((LomCollector)lomCollector).internalParallelCheck(assetBMCs);
			}
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "unpingableloms failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/lomunping.jsp");
	}

	/**
	 * Update a server SKU configuration.
	 * <p>
	 * Route: {@code POST /tools/updateserversku}
	 * <p>
	 * Expects a form field named {@code serversku} containing a JSON string.
	 *
	 * @param jsonsku JSON representation of the server SKU to update
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/editserversku.jsp})
	 */
	@POST
	@Path("updateserversku")
	@Produces("application/json")
	public Response updateserversku(@FormParam("serversku") String jsonsku,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		LOG.DEBUG(this, "Reached update server sku");
		EntityResponse r = new EntityResponse("updateserversku", null, uriInfo,
				headers, request);
		try {
			Validate.notEmpty(jsonsku, "Serversku object cannot be null");
			SKUHelper helper = new SKUHelper();
			JSONObject m_json = null;
			if (!StringUtils.isBlank(jsonsku)) {
				m_json = EntityUtil.getJSON(jsonsku);
			}
			boolean success = helper.updateServerSku(m_json, r.getUser());
			EntityResult serverSkuList = StateServer.getInstance()
					.listServerSku(StateServer.SOURCE.DEFAULT);
			r.setResult(serverSkuList);
			if (success) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage(
						"Successfully updated ServerSku : "
								+ m_json.getString(StateConstants.SERVER_SKU));
			} else {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(
						"Failed to update ServerSku : "
								+ m_json.getString(StateConstants.SERVER_SKU));
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/editserversku.jsp");
	}
	
	
	
	

	/**
	 * Run a selected VM job in bulk.
	 * <p>
	 * Route: {@code POST /tools/executevmjobinbulk}
	 * <p>
	 * Supported jobs include: {@code flipadminstatus}, {@code migrateVM},
	 * {@code rebootvm}, {@code resetvm}, {@code novastartvm}, {@code novashutdownvm},
	 * {@code novadeletevm}, {@code migratev3vm}.
	 * Permission requirements vary by job.
	 *
	 * @param vmFQDNs The input VM FQDNs separated with comma
	 * @param reason The reason for executing the job
	 * @param job The job selected by user
	 * @param adminstatus The admin status to set
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/executevmjobinbulk.jsp})
	 */
	@POST
	@Path("executevmjobinbulk")
	@Produces("application/json")
	public Response executeVMJobInBulk(@FormParam("vmFQDNs") String vmFQDNs,
			@FormParam("reason") String reason,
			@FormParam("job") String job,
			@FormParam("adminstatus") final String adminstatus,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("executeVMJobInBulk", job,
				uriInfo, headers, request);
		boolean dryrun=PaasContext.getBooleanProperty("tools.vm.migratevm.dryrun",true);
		try {
			Validate.notEmpty(vmFQDNs, "VM FQDNs may not be empty");
			Validate.notEmpty(job, "Job may not be empty");

			String[] vmIdentifiers = vmFQDNs.split("[\\s,]+");
			List<String> updatedFQDNs = new ArrayList<>();
			for (String identifier : vmIdentifiers) {
				identifier = identifier.trim();
				if (identifier.matches("^((25[0-5]|2[0-4][0-9]|[0-1]?[0-9]{1,2})\\.){3}(25[0-5]|2[0-4][0-9]|[0-1]?[0-9]{1,2})$")) {
					EntityResult result = IndexManager.getInstance().find(
							IndexManager.getInstance().getMaster(),
							"vm:" + identifier,
							1,
							false
					);
					Entity vmIndex = result != null ? result.getSingle() : null;
					if (vmIndex != null) {
						String fqdn = vmIndex.get(StateConstants.HOSTNAME);
						if (StringUtils.isNotBlank(fqdn)) {
							updatedFQDNs.add(fqdn);
							continue;
						}
					}
					EntityResult nsResult = StateServer.getInstance().nodeServer(identifier, SOURCE.CMS);
					Entity ns = nsResult != null ? nsResult.getSingle() : null;
					if (ns != null) {
						String fqdn = ns.get(StateConstants.FQDN);
						if (StringUtils.isNotBlank(fqdn)) {
							updatedFQDNs.add(fqdn);
						} else {
							updatedFQDNs.add(identifier);
						}
					} else {
						updatedFQDNs.add(identifier);
					}
				} else {
					updatedFQDNs.add(identifier);
				}
			}
			vmFQDNs = String.join(",", updatedFQDNs);


			if (StringUtils.equals(job, "rebootvm") || StringUtils.equals(job, "resetvm")
					|| StringUtils.equals(job, "novastartvm") || StringUtils.equals(job, "novashutdownvm")
					|| StringUtils.equals(job, "migratev3vm")) {
				if (!r.hasPermission(request, false)) {
					return r.finish(output, callback,
							"/dashboard/tools/executevmjobinbulk.jsp");
				}
			} else {
				if (!r.hasPermission(request, true)) {
					return r.finish(output, callback,
							"/dashboard/tools/executevmjobinbulk.jsp");
				}
			}

			List<Entity> joblist = new ArrayList<Entity>();
			if (!((StringUtils.equals(job, "flipadminstatus"))
					|| (StringUtils.equals(job, "migrateVM"))
					|| (StringUtils.equals(job, "rebootvm"))
					|| (StringUtils.equals(job, "resetvm"))
					|| (StringUtils.equals(job, "novastartvm"))
					|| (StringUtils.equals(job, "novashutdownvm"))
					|| (StringUtils.equals(job, "novadeletevm"))
					|| (StringUtils.equals(job, "migratev3vm")))) {
				r.getStatus().setMessage("The selected job service is not provided by Reparo.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				if (StringUtils.equals(job, "migratev3vm")) {
					HashMap<String, ArrayList<String>> v3map = new HashMap<String, ArrayList<String>>();
					for (String id : vmFQDNs.split("[\\s,]+")) {
						id = id.trim();
						if (!Validator.isFQDN(id)) {
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "vm", id);
							jobentity.set("jobid", "Cannot find " + id);
							joblist.add(jobentity);
							continue;
						}
						EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "inst:"+id, 1, false);
			            Entity instance = result.getSingle();
			            if (instance != null) {
			            	String appService = instance.get(StateConstants.APPSERVICE);
			            	String ip = instance.get(StateConstants.IP);
			            	if(v3map.containsKey(appService)) {
								ArrayList<String> iplist = v3map.get(appService);
								iplist.add(ip);
								v3map.put(appService, iplist);
							} else {
								ArrayList<String> iplist = new ArrayList<String>();
								iplist.add(ip);
								v3map.put(appService, iplist);
							}
			            }
					}
					LOG.INFO(this, v3map.toString());
					PaasResponse p = null;
					for (Entry<String, ArrayList<String>> entry : v3map.entrySet()) {
						Thread.sleep(2000);
					    ArrayList<String> iplist = entry.getValue();
					    String targetIps = StringUtils.substring(iplist.toString(), 1, iplist.toString().length()-1);
					    LOG.INFO(this, "Submitting V3VMMigrationJob for target(s): " + targetIps);
					    p = new PaasResponse("migratev3vm", targetIps, uriInfo, headers, request);
						//JobsManager.getInstance().v3vmMigrate(p, false, targetIps);
						String jobid = p.getId();
						Entity jobentity = new Entity(Entity.JOB_SERVICE, "vm", targetIps);
						jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
						joblist.add(jobentity);
					}
				} else {
					for (String id : vmFQDNs.split("[\\s,]+")) {
						Thread.sleep(2000);
						id = id.trim();
						if (!Validator.isFQDN(id)) {
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "vm",
									id);
							jobentity.set("jobid", "Cannot find " + id);
							joblist.add(jobentity);
							continue;
						}

						if (StringUtils.equals(job, "flipadminstatus")) {
							String cos = "";
							String ip = "";
							String rackid = "";
							String assetid = "";
							PaasResponse p = new PaasResponse("flipadminstatus", id, uriInfo, headers, request);
							EntityResult result = IndexManager.getInstance().find(r.getSource(), "vm:" + id, 1, false);
							if (result != null && result.getResult() != null) {
								Entity e = result.getSingle();
								rackid = e.get(StateConstants.RACKID);
								ip = e.get(StateConstants.IP);
								cos = e.get(StateConstants.CLASS_OF_SERVICE);
								assetid = e.get(StateConstants.ASSETID);
							}
							JobsManager.getInstance().adminStatus(p, assetid, rackid, ip, cos, adminstatus);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "vm", id);
							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						} else if (StringUtils.equals(job, "migrateVM")) {
							// get HV of VM from VM index, then get all VMs on HV using Phantom api, get [ip, az, region, uuid] of the VM from phantom response
							EntityResult result = IndexManager.getInstance().find(r.getSource(), "vm:" + id, 1, false);
							String vmip = null;
							String az = null;
							String uuid = null;
							String region = null;
							if (result != null && result.getResult() != null) {
								Entity e = result.getSingle();
								String hvfqdn = e.get(StateConstants.SERVERHOSTNAME);
								PaasResponse temp = new PaasResponse("C3vms", hvfqdn, null, null, null);
								List<Entity> vms = PhantomManager.getInstance().vmsOnC3Hypervisor(temp, hvfqdn);
								if (vms != null && vms.size() > 0) {
									for (Entity ve : vms) {
										if (StringUtils.equals(id, ve.get("fqdn"))) {
											vmip = ve.get("ips");
											uuid = ve.get("uuid");
											az = ve.get("az");
											region = ve.get("region");
										}
									}
								}
							}
							PaasResponse p = new PaasResponse("Jobid", null,
									uriInfo, headers, request);
							//JobsManager.getInstance().novaMigrateVM(p,dryrun, id, vmip, uuid, az, region,null,null, null,null, null, null);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id);
							jobentity.set("jobid",
									PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						} else if (StringUtils.equals(job, "rebootvm")) {
							String cos = "";
							String nodeServer = "";
							String runsOn = "";
							String adminStatus = "";
							String assetid = "";
							PaasResponse p = new PaasResponse("rebootvm", id, uriInfo, headers, request);
							EntityResult result = IndexManager.getInstance().find(r.getSource(), "vm:" + id, 1, false);
		                    if (result != null && result.getResult() != null) {
		                        Entity e = result.getSingle();
		                        nodeServer = e.get(StateConstants.HOSTNAME);
		                        runsOn = e.get(StateConstants.IP);
		                        cos = e.get(StateConstants.CLASS_OF_SERVICE);
		                        adminStatus = e.get(StateConstants.ADMINSTATUS);
		                        assetid = e.get(StateConstants.ASSETID);
		                    }
		                    String rackid = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
		                    JobsManager.getInstance().rebootVM(p, assetid, rackid, id, IndexManager.VM, cos, "reboot", adminStatus, nodeServer, runsOn);

							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "vm", id);
							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						} else if (StringUtils.equals(job, "resetvm")) {
							PaasResponse p = new PaasResponse("resetvm", id, uriInfo, headers, request);
							String cos = "";
							String managedBy = "";
							String rackid = "";
							String assetid = "";
							EntityResult result = IndexManager.getInstance().find(r.getSource(),
		                            "vm:" + id, 1, false);
		                    if (result != null && result.getResult() != null && result.getTotalNum() == 1) {
		                        Entity e = result.getSingle();
		                        assetid = e.get(StateConstants.ASSETID);
		                        rackid = e.get(StateConstants.RACKID);
		                        cos = e.get(StateConstants.CLASS_OF_SERVICE);
		                        if (e.contains(StateConstants.MANAGEDBY)) {
		                        	managedBy = e.get(StateConstants.MANAGEDBY);
		                        }
		                        r.setLabel(e.get(StateConstants.ASSETID));
		                        r.setParent(e.get(StateConstants.RACKID));
		                        r.setParentId(e.get(StateConstants.RACKID));
		                    }
							JobsManager.getInstance().instanceOperation(p, assetid, rackid, id, IndexManager.VM,
									cos, managedBy, "reset");
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "vm", id);
							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}
						else if (StringUtils.equals(job, "novastartvm")) {
							// get HV of VM from VM index, then get all VMs on HV using Phantom api, get [ip, az, region, uuid] of the VM from phantom response
							EntityResult result = IndexManager.getInstance().find(r.getSource(), "vm:" + id, 1, false);
							String vmip = null;
							String az = null;
							String uuid = null;
							String region = null;
							if (result != null && result.getResult() != null) {
								Entity e = result.getSingle();
								String hvfqdn = e.get(StateConstants.SERVERHOSTNAME);
								PaasResponse temp = new PaasResponse("C3vms", hvfqdn, null, null, null);
								List<Entity> vms = PhantomManager.getInstance().vmsOnC3Hypervisor(temp, hvfqdn);
								if (vms != null && vms.size() > 0) {
									for (Entity ve : vms) {
										if (StringUtils.equals(id, ve.get("fqdn"))) {
											vmip = ve.get("ips");
											uuid = ve.get("uuid");
											az = ve.get("az");
											region = ve.get("region");
										}
									}
								}
							}
							PaasResponse p = new PaasResponse("Jobid", null,
									uriInfo, headers, request);
							//JobsManager.getInstance().novaInstanceOperation(p,NovaVMActionTask.NOVAVMAction.START.getName(),id, vmip, uuid, az, region, null,
							//		null, null, null, null, null);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id);
							jobentity.set("jobid",
									PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}
						else if (StringUtils.equals(job, "novashutdownvm")) {
							// get HV of VM from VM index, then get all VMs on HV using Phantom api, get [ip, az, region, uuid] of the VM from phantom response
							EntityResult result = IndexManager.getInstance().find(r.getSource(), "vm:" + id, 1, false);
							String vmip = null;
							String az = null;
							String uuid = null;
							String region = null;
							if (result != null && result.getResult() != null) {
								Entity e = result.getSingle();
								String hvfqdn = e.get(StateConstants.SERVERHOSTNAME);
								PaasResponse temp = new PaasResponse("C3vms", hvfqdn, null, null, null);
								List<Entity> vms = PhantomManager.getInstance().vmsOnC3Hypervisor(temp, hvfqdn);
								if (vms != null && vms.size() > 0) {
									for (Entity ve : vms) {
										if (StringUtils.equals(id, ve.get("fqdn"))) {
											vmip = ve.get("ips");
											uuid = ve.get("uuid");
											az = ve.get("az");
											region = ve.get("region");
										}
									}
								}
							}
							PaasResponse p = new PaasResponse("Jobid", null,
									uriInfo, headers, request);
							//JobsManager.getInstance().novaInstanceOperation(p,NovaVMActionTask.NOVAVMAction.SHUTOFF.getName(),id, vmip, uuid, az, region, null,
							//		null, null, null, null, null);

							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id);
							jobentity.set("jobid",
									PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}
						else if (StringUtils.equals(job, "novadeletevm")) {
							// get HV of VM from VM index, then get all VMs on HV using Phantom api, get [ip, az, region, uuid] of the VM from phantom response
							EntityResult result = IndexManager.getInstance().find(r.getSource(), "vm:" + id, 1, false);
							String vmip = null;
							String az = null;
							String uuid = null;
							String region = null;
							if (result != null && result.getResult() != null) {
								Entity e = result.getSingle();
								String hvfqdn = e.get(StateConstants.SERVERHOSTNAME);
								PaasResponse temp = new PaasResponse("C3vms", hvfqdn, null, null, null);
								List<Entity> vms = PhantomManager.getInstance().vmsOnC3Hypervisor(temp, hvfqdn);
								if (vms != null && vms.size() > 0) {
									for (Entity ve : vms) {
										if (StringUtils.equals(id, ve.get("fqdn"))) {
											vmip = ve.get("ips");
											uuid = ve.get("uuid");
											az = ve.get("az");
											region = ve.get("region");
										}
									}
								}
							}
							PaasResponse p = new PaasResponse("Jobid", null,
									uriInfo, headers, request);
							//JobsManager.getInstance().novaInstanceOperation(p,NovaVMActionTask.NOVAVMAction.DELETE.getName(),id, vmip, uuid, az, region, null,
							//		null, null, null, null, null);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id);
							jobentity.set("jobid",
									PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}
					}
				}
			}
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(joblist);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not kick off " + job
					+ "on the vm entered: " + uriInfo.getPath());
			return r.finish(output, callback,
					"/dashboard/tools/executevmjobinbulk.jsp", e);
		}

		return r.finish(output, callback,
				"/dashboard/tools/executevmjobinbulk.jsp");
	}
	
	/**
	 * Bulk create breakfix or live-breakfix tickets.
	 * <p>
	 * Route: {@code POST /tools/createbreakfix}
	 * <p>
	 * This operation may have side effects (e.g., updating LCM state and/or
	 * health status) when tickets are successfully created.
	 * 
	 * @param AssetIDs The input Asset IDs separated with comma
	 * @param reason The reason for creating the tickets
	 * @param type The ticket type (BREAKFIX or LIVEBREAKFIX)
	 * @param subtype The ticket subtype selected by user
	 * @param l1subtype The L1 ticket subtype
	 * @param l1assignee The L1 ticket assignee
	 * @param l2assignee The L2 ticket assignee
	 * @param l1ticketalso Whether to create L1 ticket as well
	 * @param category The ticket category
	 * @param priority The ticket priority
	 * @param contact The contact information
	 * @param ignorevmcheck Whether to ignore VM check
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/createbreakfix.jsp})
	 */
	@POST
	@Path("createbreakfix")
	@Produces("application/json")
	public Response createBreakfix(@FormParam("AssetIDs") String AssetIDs,
			@FormParam("reason") String reason,
			@FormParam("type") String type,
			@FormParam("subtype") String subtype,
			@FormParam("l1subtype") String l1subtype,
			@FormParam("l1assignee") String l1assignee,
			@FormParam("l2assignee") String l2assignee,
			@FormParam("l1ticketalso") String l1ticketalso,
			@FormParam("category") String category,
			@FormParam("priority") String priority,
			@FormParam("contact") String contact,
			@FormParam("ignorevmcheck") String ignorevmcheck,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("createBreakfix", "BreakFix", uriInfo, headers, request);
		try {
			Validate.notEmpty(AssetIDs, "AssetIDs may not be empty");
			Validate.notEmpty(subtype, "Ticket Subtype may not be empty");
			if (StringUtils.isBlank(type)||(!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)&&!BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type))){
				type = BuildTickets.TYPE_BREAKFIX;
			}
			
			//if (!r.hasPermission(request, false)) {
			//	return r.finish(output, callback, "/dashboard/tools/executejobinbulk.jsp");
			//}

			
			List<Entity> ticketlist = new ArrayList<Entity>();
			if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && !((StringUtils.equals(subtype, "Provision"))
					|| (StringUtils.equals(subtype, "PostProvision")) || (StringUtils.equals(subtype, "WarmCache")) || (StringUtils.equals(subtype, "Performance"))
					|| (StringUtils.equals(subtype, "Validation")))) {
				r.getStatus().setMessage("The selected ticket subtype is not supported by Trace.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type) && !((StringUtils.equals(subtype, "DiskHotfix"))
					|| StringUtils.equals(subtype, "PSUHotfix") || StringUtils.equals(subtype, "FanHotfix") || StringUtils.equals(subtype, "PreserveData")
					|| StringUtils.equals(subtype, "LOMHotfix"))) {
				r.getStatus().setMessage("The selected ticket subtype is not supported by Trace.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			} else {
				boolean hasFailure = false;
				boolean needSetToExtendedBurnin = false;
				for (String id : AssetIDs.split("[\\s,]+")) {
					id = id.trim();
					Validate.isTrue(Validator.isAsset(id), "This is not a valid asset: " + id);
					EntityResponse s = new EntityResponse("asset", id, null, null, null);
					String rackid = null;
					Entity a = null;
					int vmcount = -1;
					for(int i=0;i<3;i++){
						try{
							rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
							vmcount = Assets.loadAsset(s, rackid.trim(), id.trim(), false, false, false);
							a = s.getResult().getSingle();
						}catch(Exception e){}
						if(rackid!=null && a!=null){
							break;
						}
					}
					EntityResult result = s.getResult();
					Entity asset = result.getSingle();
					Entity ticketentity = new Entity(Entity.TRACE_SERVICE, "asset", id);
					if (asset == null) {
						ticketentity.set("ticketid", "Asset not found.");
						ticketlist.add(ticketentity);
						continue;
					}
					String assettag = asset.get(StateConstants.TAG);
					String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
					String rresource = asset.get(StateConstants.RESERVED_RESOURCE);
					String ip = null;
					String fqdn = null;
					String app = null;
					String adminstatus = null;
					boolean fileTicket = true;
					if (asset.hasSingleChild("phy_server")) {
						if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)) {
							subtype = "PostProvision";
						}
						
						Entity nodeServer = asset.getSingleChild("phy_server");
						fqdn = nodeServer.get("fqdn");
						ip = nodeServer.get("ipaddress");
						adminstatus = nodeServer.get(StateConstants.ADMINSTATUS);
						if (DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,asset.getName())) {
							app = "Hadoop";
						} else if (DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI, asset.getName())) {
							app = "Cassini";
						} else if ("RR-Voyager".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE))
								|| StateConstants.COMPUTETYPE_VOYAGER.equals(nodeServer.get(StateConstants.COMPUTETYPE))) {
							app = "Search";
						} else if ("RR-Global-Prod".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE))
								&& !(DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX, id))
								&& (nodeServer.contains(StateConstants.APPSERVICE))
								&& (PaasContext.getProperty("genesys.apps").indexOf(nodeServer.get(StateConstants.APPSERVICE)) >= 0)) {
							app = "Genesys";
						} else {
							app = "Other";
						}
					}else {
						if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)) {
							subtype = "WarmCache";
						}
					}

					IndexManager indexManager = IndexManager.getInstance();
					EntityResult tresult = indexManager.tickets(indexManager.getMaster(), id, true);
					if (tresult != null && tresult.getTotalNum() > 0) {
						for (Entity ticket : tresult.getResult()) {
							if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))) {
								if(!StringUtils.containsIgnoreCase(ticket.get(StateConstants.ID), "SASRV")){
									ticketentity.set("ticketid", "Breakfix ticket " + (StringUtils.isNotBlank(ticket.get(StateConstants.SNOW_WFINC_SCTASKID))?ticket.get(StateConstants.SNOW_WFINC_SCTASKID):ticket.get(StateConstants.ID))
												+ " is already opened.");
									ticketlist.add(ticketentity);
									fileTicket = false;
								}
							}
						}
					}else if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && "NORMAL".equalsIgnoreCase(adminstatus) && !"true".equalsIgnoreCase(ignorevmcheck)){
						ticketentity.set("ticketid", "Not allowed to create cold breakfix ticket on this asset as adminstatus is NORMAL");
						ticketlist.add(ticketentity);
						fileTicket = false;
					}else if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && vmcount>0 && !"true".equalsIgnoreCase(ignorevmcheck)){
						ticketentity.set("ticketid", "Not allowed to create cold breakfix ticket on this asset as has VMs need migrate first");
						ticketlist.add(ticketentity);
						fileTicket = false;
					}
					
					try {	                    
            			if(StringUtils.endsWith(rackid, "00:00")) {            				
            				ticketentity.set("ticketid", "Not allowed to create ticket as rack is in storage location "+rackid);
    						ticketlist.add(ticketentity);
            				fileTicket = false;
            			}
                    }catch(Exception ignore) {}
					
	                try {	     
	                	List<Entity> entities = SnowClient.getService().queryWCStateById(id);
						if(entities!=null && entities.size()>0) {						
							String substate = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");						
							if(StringUtils.equalsIgnoreCase(substate, "FailinPlace")) {
								r.getStatus().setMessage("Not allowed to create ticket as capacity substate is FailinPlace");
		                        r.getStatus().setStatusCode(PaasStatus.ERROR);
		                        return r.finish(null, callback, null);
							}						
						}        			
	                }catch(Exception ignore) {}

					// building ticket description content
					StringBuilder des = new StringBuilder();
					des.append(" Rack:").append(rackid).append("\n").append("Asset:").append(id).append("\n");
					if (!StringUtils.isBlank(cos)) {
						des.append("COS: ").append(cos).append("\n");
					}
					if (!StringUtils.isBlank(rresource)) {
						des.append("Resource: ").append(rresource).append("\n");
					}
					if (!StringUtils.isBlank(ip)) {
						des.append("IP: ").append(ip).append("\n");
					}
					if (!StringUtils.isBlank(fqdn)) {
						des.append("Server: ").append(fqdn).append("\n");
					}
					if (!StringUtils.isBlank(app)) {
						des.append("Application: ").append(app).append("\n");
					}
					if (!StringUtils.isBlank(assettag)) {
						des.append("Tag: ").append(assettag).append("\n");
					}
					des.append("Reason entered by user: ").append(reason).append("\n");
					String description = des.toString();

					if (fileTicket) {
						String tid = null;
						TraceAndSnowService traceService = TraceAndSnowService.getService();
						
						description = description + "\n" + SnowTools.addExtraInfoForSASRVTikcet(id, rackid);
						if (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)){
							if (StringUtils.isBlank(contact)){
								contact = r.getUser();
							}
							description += "\nPlease contact "+contact+" if you have any questions about this live breakfix.";
						}else{
							contact = null;
						}
						TicketPriority ticketPriority = null;
						try {
							ticketPriority = priority==null ? TicketPriority.STANDARD : TicketPriority.valueOf(priority.toUpperCase());
						} catch (Exception e) {
							LOG.ERROR(this, e, "Priority transform failed.");
							ticketPriority = TicketPriority.STANDARD;
						}
						
						if(StringUtils.equalsIgnoreCase(subtype, "Performance")){
							subtype = "Validation";
							category = "Other: Underperforming";
							needSetToExtendedBurnin = true;
						}
						if(StringUtils.equalsIgnoreCase(l2assignee, "-1")) {
							l2assignee = "";
						}else if(StringUtils.equalsIgnoreCase(l2assignee, "-2")) {
							l2assignee = L1AutoTicketAssigneeAccess.getAvailableAssignee(StateServerUtil.getDataCenter(rackid), "L2");
						}else if(StringUtils.containsIgnoreCase(l2assignee, "(OOO)")){
							l2assignee = l2assignee.replace("(OOO)", "");
						}
						tid = traceService.createBreakfix(rackid, id, assettag,
								ip, cos, rresource, reason, description,
								type, subtype, category, app, null, r.getUser(), contact, l2assignee, null, ticketPriority);
						
						String scId = null;
						if(SnowClient.isSnowTicket(tid)) {
							Thread.sleep(5000);
							scId = TraceAndSnowService.getService().getScTaskTicketNumber(tid);
							if(StringUtils.isBlank(scId)){
								Thread.sleep(5000);
								scId = TraceAndSnowService.getService().getScTaskTicketNumber(tid);								
							}
						}
						
						
						
						String l1tid = null;
						if (StringUtils.isNotBlank(tid) && !StringUtils.startsWithIgnoreCase(tid, "Failure creating ticket")) {
							if(StringUtils.equalsIgnoreCase(l1ticketalso, "true")) {
								try {
			                    	String tt = "IH4WS - "+asset.get(StateConstants.MANUFACTURER)+" - "+asset.getName()+ " - "+asset.get(StateConstants.LOCATIONCODE)+" U"+asset.get(StateConstants.RACKUNITNO)+" - AT# "+asset.get(StateConstants.TAG)+" - SN# "+asset.get(StateConstants.SERIAL);
			                        String desc = "Issue:\n" + 
			                        		reason+"\n" + 
			                        		"___\n" + 
			                        		"\n" + 
			                        		"Server info:\n" + 
			                        		"\n" + 
			                        		"Location: "+asset.get(StateConstants.LOCATIONCODE)+" U:"+asset.get(StateConstants.RACKUNITNO)+"\n" + 
			                        		"Asset Tag: "+asset.get(StateConstants.TAG)+"\n" + 
			                        		"Parent Tag: "+asset.get(StateConstants.PARENTTAG)+"\n" + 
			                        		"Serial: "+asset.get(StateConstants.SERIAL)+"\n" + 
			                        		"FQDN: "+asset.get(StateConstants.FQDN)+"\n" + 
			                        		"BMC IP: "+asset.get(StateConstants.BMC_IPADDRESS)+"\n" + 
			                        		"BMC MAC: "+asset.get(StateConstants.MAC)+"\n" + 
			                        		"Prod IP: "+asset.get(StateConstants.IPADDRESS)+"\n" + 
			                        		"Prod MAC: "+asset.get(StateConstants.ETHMAC)+"\n" + 
			                        		"Model: "+asset.get(StateConstants.MANUFACTURER)+" "+asset.get(StateConstants.MODEL)+" "+asset.get(StateConstants.SUBTYPE)+"\n" + 
			                        		"RR-Label: "+asset.get(StateConstants.RESERVED_RESOURCE)+"\n" + 
			                        		"SKU: "+asset.get(StateConstants.SKU)+"\n" + 
			                        		"Address:\n" + 
			                        		"XX\n" + 
			                        		"\n" + 
			                        		"Created by: "+r.getUser()+"\n" + 
			                        		"___\n" + 
			                        		"L1 ACTIONS:\n" + 
			                        		"-WORK PERFORMED: \n" + 
			                        		"-AT MiniOS Y/N?: \n" + 
			                        		" \n" + 
			                        		"IPs & MACs (required if MB replaced or server indicated unreachable):\n" + 
			                        		"-BMC IP: \n" + 
			                        		"-BMC MAC: \n" + 
			                        		"-MiniOS IP: \n" + 
			                        		"-MiniOS MAC: \n" + 			                        		
			                        		"";
			                        if(StringUtils.equalsIgnoreCase(l1assignee, "-1")) {
    									l1assignee = L1AutoTicketAssigneeAccess.getBestMatchAssignee(id, rackid, StateServerUtil.getDataCenter(rackid), "L1");
    								}
			                        if(StringUtils.isBlank(l1assignee)) {
			                        	l1assignee = "julmer";
                					}
			            			
			                        for(int i=0;i<24;i++) {
				                        l1tid = SnowClient.getService().createL1Request(tid, l1subtype, category, tt, desc, asset.get(StateConstants.TAG), 3, r.getUser(), l1assignee);
	                    				if(SnowClient.isSnowTicket(l1tid)) {
	                    					LOG.INFO(this, "bulk tool >>> l1 ticket created successfully "+l1tid );
	                						try {
		                    					tid = TraceAndSnowService.getService().updateL2PendingOnStatus(tid, "L1", "created from reparo bulk tool: "+reason, category, "set pending on to L1 ticket "+l1tid);
		                						if(SnowClient.isSnowTicket(tid)) {
		                        					LOG.INFO(this, "bulk tool >>> set pending on to L1 successfully on "+ tid);
		                    					}
	                						}catch(Exception ignore) {}
	                						break;
	                    				}
	                    				Thread.sleep(5000);
			                        }
		                    	}catch(Exception ignore) {}
							}
						}
						
						if (StringUtils.isBlank(tid) || StringUtils.startsWithIgnoreCase(tid, "Failure creating ticket")) {
							if(StringUtils.isBlank(tid)) {
								ticketentity.set("ticketid", "Failure creating breakfix ticket, service API failed.");
							}else {
								ticketentity.set("ticketid", tid);
							}
							ticketlist.add(ticketentity);
							hasFailure = true;							
						} else if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)){
							try {
								LifeCycleManager.getInstance().saveState(id, LCMState.InRepair, "reparo_admin");
								AssetLifeManager.getInstance().addLifeStatus(id, "bulkCreateBreakfix", LifeStatusDetail.Operation.FUNCTION, LCMState.InRepair, true, "marked to InRepair by bulk opening breakfix tool");
							} catch (Exception e) {
								LOG.ERROR(this, String.format("%s lcm status written failed %s",id, LCMState.InRepair));
							}
							try {
								StateUpdate.setHealthstatus(id,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), r.getUser(), "request by user "+r.getUser()+" in bulk create breakfix ticket tool");
							} catch (Exception ignore) {}
							ticketentity.set("ticketid", tid+(StringUtils.isBlank(l1tid)?"":("("+l1tid+")")));
							ticketentity.set("ticketnumber", scId+(StringUtils.isBlank(l1tid)?"":("("+l1tid+")")));
							ticketlist.add(ticketentity);
						}else if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)){
							try {
								LifeCycleManager.getInstance().saveState(id, LCMState.DownGraded, "reparo_admin");
								AssetLifeManager.getInstance().addLifeStatus(id, "bulkCreateBreakfix", LifeStatusDetail.Operation.FUNCTION, LCMState.DownGraded, true, "marked to Downgraded by bulk opening livebreakfix tool");
							} catch (Exception e) {
								LOG.ERROR(this, String.format("%s lcm status written failed %s",id, LCMState.DownGraded));
							}
							//StateUpdate.setHealthstatus(id,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), r.getUser(), "request by user "+r.getUser()+" in bulk create livebreakfix ticket tool");
							ticketentity.set("ticketid", tid+(StringUtils.isBlank(l1tid)?"":("("+l1tid+")")));
							ticketentity.set("ticketnumber", scId+(StringUtils.isBlank(l1tid)?"":("("+l1tid+")")));
							ticketlist.add(ticketentity);
						}
						
					}
				}

//				if(needSetToExtendedBurnin){
//					try{
//						Thread.sleep(20000);
//						for(Entity ticket: ticketlist){
//							String tid = ticket.get("ticketid");
//							if(StringUtils.isNotBlank(tid)){
//								try{
//									TraceAndSnowService.getService().updateTicket(tid, "Performance Validation", "set pending on to 'Performance Validation' as user reported performance issue when ticket creation.");
//								}catch(Exception ignore){}
//							}
//						}
//					}catch(Exception ignore){}
//				}
				
				if(hasFailure) {
					r.getStatus().setMessage("There's failure response from SNOW");
					r.getStatus().setStatusCode(PaasStatus.ERROR);
				}else {
					r.getStatus().setStatusCode(PaasStatus.OK);
				}
				
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(ticketlist);
				r.setResult(entityresult);
				
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not create breakfix tickets on the assets entered: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/createbreakfix.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/tools/createbreakfix.jsp");
	}


	/**
	 * Create site service tickets for multiple assets.
	 * <p>
	 * Route: {@code POST /tools/createsiteserviceticket}
	 * <p>
	 * ServiceNow ticket creation may be asynchronous; the returned ticket id may
	 * be a placeholder until ServiceNow finishes processing.
	 *
	 * @param assetIDs The input Asset IDs separated with comma
	 * @param title The title of the ticket
	 * @param description The description of the ticket
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response
	 */
	@POST
	@Path("createsiteserviceticket")
	@Produces("application/json")
	public Response createSiteServiceTickets(
			@FormParam("assetIDs") String assetIDs,
			@FormParam("title") String title,
			@FormParam("description") String description,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("createSiteServiceTickets", null, uriInfo, headers, request);
		r.getStatus().setStatusCode(PaasStatus.ERROR);

		try {

			Validate.notEmpty(assetIDs, "assetIDs may not be empty");
			Validate.notEmpty(title, "title may not be empty");
			Validate.notEmpty(description, "description may not be empty");

			List<Entity> ticketList = new ArrayList<>();
			for (String assetId : assetIDs.split("[\\s,]+")) {
				assetId = assetId.trim();
				EntityResult assets = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
						"asset:" + assetId.toLowerCase(), 1, false);
				String rackID = "";
				String assetIp = "";
				String assetTag = "";
				if (assets != null && assets.getResult() != null && !assets.getResult().isEmpty()) {
					rackID = assets.getResult().get(0).get("rackid");
					assetIp = assets.getResult().get(0).get("nodeserverip");
					assetTag = assets.getResult().get(0).get("tag");
				}
				String RackIdWithDash = rackID != null ? Validator.getRackLocation(rackID) : rackID;
				title = "[From Reparo] " + "(" + r.getUser() + ") " + "RACK:" + rackID + " " + assetId + " " + assetIp + " " + title;
				String ticketId = TraceAndSnowService.getService()
						                  .createSiteServicesRequest(title, description, RackIdWithDash, assetTag);

				Entity ticketEntity = new Entity(Entity.TRACE_SERVICE, "asset", assetId);
				ticketEntity.set("ticketId", ticketId != null ? ticketId : "creation failed");
				if (ticketId == null) {
					String message = "Failure creating Sites ticket, please contact the reparo team " + PaasContext.getProperty("ctx.email");
					r.getStatus().setMessage(message);
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					return r.finish(output, callback, null);
				}
				ticketList.add(ticketEntity);
			}
			r.getStatus().setMessage("Submitted successfully. Warning! ServiceNow is still creating this ticket. View Ticket ID later in Tickets section below.");
			EntityResult entityResult = new EntityResult();
			entityResult.setResult(ticketList);
			r.setResult(entityResult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "createSiteServiceTickets: " + uriInfo.getPath());
			r.getStatus().setMessage(e.getMessage());
			return r.finish(output, callback, null, e);
		}
		return r.finish(output, callback, null);
	}


//	@POST
//	@Path("createbreakfixwithstatus")
//	@Produces("application/json")
//	public Response createBreakfixWithStatus(@FormParam("AssetIDs") String AssetIDs,
//			@FormParam("reason") String reason,
//			@FormParam("type") String type,
//			@FormParam("subtype") String subtype,
//			@FormParam("category") String category,
//			@FormParam("priority") String priority,
//			@FormParam("pendingon") String pendingOnStatus,
//			@FormParam("servicestatus") String servicestatus,
//			@FormParam("assignee") String assignee,
//			@FormParam("message") String message,
//			@FormParam("contact") String contact,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers, @Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		String output = "json";
//		EntityResponse r = new EntityResponse("createBreakfix", "BreakFix", uriInfo, headers, request);
//		try {
//
//			Validate.notEmpty(AssetIDs, "AssetIDs may not be empty");
//			Validate.notEmpty(subtype, "Ticket Subtype may not be empty");
//			if(StringUtils.isBlank(category)) {
//            	category = "Unknown";
//            }
//			if (StringUtils.isBlank(type)||(!BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)&&!BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type))){
//				type = BuildTickets.TYPE_BREAKFIX;
//			}
//			if (!r.hasPermission(request, false)) {
//				return r.finish(output, callback, "/dashboard/tools/executejobinbulk.jsp");
//			}
//
//			List<Entity> ticketlist = new ArrayList<Entity>();
//			if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && !((StringUtils.equals(subtype, "Provision"))
//					|| (StringUtils.equals(subtype, "PostProvision")) || (StringUtils.equals(subtype, "WarmCache"))
//					|| (StringUtils.equals(subtype, "Validation")))) {
//				r.getStatus().setMessage("The selected ticket subtype is not supported by Trace.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//			} else if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type) && !((StringUtils.equals(subtype, "DiskHotfix"))
//					|| StringUtils.equals(subtype, "PSUHotfix") || StringUtils.equals(subtype, "FanHotfix") || StringUtils.equals(subtype, "PreserveData")
//					|| StringUtils.equals(subtype, "LOMHotfix"))) {
//				r.getStatus().setMessage("The selected ticket subtype is not supported by Trace.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//			} else {
//				for (String id : AssetIDs.split("[\\s,]+")) {
//					id = id.trim();
//					Validate.isTrue(Validator.isAsset(id), "This is not a valid asset: " + id);
//					String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
//					EntityResponse s = new EntityResponse("asset", id, null, null, null);
//					int vmcount = Assets.loadAsset(s, rackid.trim(), id.trim(), false, false, false);
//					EntityResult result = s.getResult();
//					Entity asset = result.getSingle();
//					Entity ticketentity = new Entity(Entity.TRACE_SERVICE, "asset", id);
//					if (asset == null) {
//						ticketentity.set("ticketid", "Asset not found.");
//						ticketlist.add(ticketentity);
//						continue;
//					}
//					String assettag = asset.get(StateConstants.TAG);
//					String cos = asset.get(StateConstants.CLASS_OF_SERVICE);
//					String rresource = asset.get(StateConstants.RESERVED_RESOURCE);
//					String ip = null;
//					String fqdn = null;
//					String app = null;
//					String adminstatus = null;
//					boolean fileTicket = true;
//					if (asset.hasSingleChild("phy_server")) {
//						Entity nodeServer = asset.getSingleChild("phy_server");
//						fqdn = nodeServer.get("fqdn");
//						ip = nodeServer.get("ipaddress");
//						adminstatus = nodeServer.get(StateConstants.ADMINSTATUS);
//						if (DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,asset.getName())) {
//							app = "Hadoop";
//						} else if (DomainConfigManager.getInstance().isDomain(DOMAIN.CASSINI, asset.getName())) {
//							app = "Cassini";
//						} else if ("RR-Voyager".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE))
//								|| StateConstants.COMPUTETYPE_VOYAGER.equals(nodeServer.get(StateConstants.COMPUTETYPE))) {
//							app = "Search";
//						} else if ("RR-Global-Prod".equalsIgnoreCase(asset.get(StateConstants.RESERVED_RESOURCE))
//								&& !(DomainConfigManager.getInstance().isDomain(DOMAIN.STRATUSESX, id))
//								&& (nodeServer.contains(StateConstants.APPSERVICE))
//								&& (PaasContext.getProperty("genesys.apps").indexOf(nodeServer.get(StateConstants.APPSERVICE)) >= 0)) {
//							app = "Genesys";
//						} else {
//							app = "Other";
//						}
//					}
//
//					IndexManager indexManager = IndexManager.getInstance();
//					EntityResult tresult = indexManager.tickets(indexManager.getMaster(), id, true);
//					if (tresult != null && tresult.getTotalNum() > 0) {
//						for (Entity ticket : tresult.getResult()) {
//							if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE)) || BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TICKETTYPE)) || BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(ticket.get(StateConstants.TYPE))) {
//								if(!StringUtils.containsIgnoreCase(ticket.get(StateConstants.ID), "SASRV")){
//									ticketentity.set("ticketid", "Breakfix ticket " + ticket.get(StateConstants.ID)
//												+ " is already opened.");
//									ticketlist.add(ticketentity);
//									fileTicket = false;
//								}
//							}
//						}
//					}else if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && "NORMAL".equalsIgnoreCase(adminstatus)){
//						ticketentity.set("ticketid", "Not allowed to create cold breakfix ticket on this asset as adminstatus is NORMAL");
//						ticketlist.add(ticketentity);
//						fileTicket = false;
//					}else if (BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type) && vmcount>0){
//						ticketentity.set("ticketid", "Not allowed to create cold breakfix ticket on this asset as has VMs need migrate first");
//						ticketlist.add(ticketentity);
//						fileTicket = false;
//					}
//
//					try {
//            			if(StringUtils.endsWith(rackid, "00:00")) {
//            				ticketentity.set("ticketid", "Not allowed to create ticket as rack is in storage location "+rackid);
//    						ticketlist.add(ticketentity);
//            				fileTicket = false;
//            			}
//                    }catch(Exception ignore) {}
//
//
//					// building ticket description content
//					StringBuilder des = new StringBuilder();
//					des.append(" Rack:").append(rackid).append("\n").append("Asset:").append(id).append("\n");
//					if (!StringUtils.isBlank(cos)) {
//						des.append("COS: ").append(cos).append("\n");
//					}
//					if (!StringUtils.isBlank(rresource)) {
//						des.append("Resource: ").append(rresource).append("\n");
//					}
//					if (!StringUtils.isBlank(ip)) {
//						des.append("IP: ").append(ip).append("\n");
//					}
//					if (!StringUtils.isBlank(fqdn)) {
//						des.append("Server: ").append(fqdn).append("\n");
//					}
//					if (!StringUtils.isBlank(app)) {
//						des.append("Application: ").append(app).append("\n");
//					}
//					if (!StringUtils.isBlank(assettag)) {
//						des.append("Tag: ").append(assettag).append("\n");
//					}
//					des.append("Reason entered by user: ").append(reason).append("\n");
//					String description = des.toString();
//
//					if (fileTicket) {
//						String tid = null;
//						TraceAndSnowService traceService = TraceAndSnowService.getService();
//
//						description = description + "\n" + SASRVTools.addExtraInfoForSASRVTikcet(id, rackid);
//						if (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)){
//							if (StringUtils.isBlank(contact)){
//								contact = r.getUser();
//							}
//							description += "\nPlease contact "+contact+" if you have any questions about this live breakfix.";
//						}else{
//							contact = null;
//						}
//						TicketPriority ticketPriority = null;
//						try {
//							ticketPriority = priority==null ? TicketPriority.STANDARD : TicketPriority.valueOf(priority.toUpperCase());
//						} catch (Exception e) {
//							LOG.ERROR(this, e, "Priority transform failed.");
//							ticketPriority = TicketPriority.STANDARD;
//						}
//						if(StringUtils.equalsIgnoreCase(subtype, "Performance")){
//							subtype = "Validation";
//							category = "Underperforming";
//						}
//						tid = traceService.createBreakfix(rackid, id, assettag,
//								ip, cos, rresource, reason, description,
//								type, subtype, category, app, null, r.getUser(), contact, null, null, ticketPriority);
//						if (StringUtils.isBlank(tid) || StringUtils.startsWithIgnoreCase(tid, "Failure creating ticket")) {
//							if(StringUtils.isBlank(tid)) {
//								ticketentity.set("ticketid", "Failure creating breakfix ticket, service API failed.");
//							}else {
//								ticketentity.set("ticketid", tid);
//							}
//
//						} else if(BuildTickets.TYPE_BREAKFIX.equalsIgnoreCase(type)){
//							try {
//								LifeCycleManager.getInstance().saveState(id, LCMState.InRepair, "reparo_admin");
//								AssetLifeManager.getInstance().addLifeStatus(id, "bulkCreateBreakfix", LifeStatusDetail.Operation.FUNCTION, LCMState.InRepair, true, "marked to InRepair by bulk opening breakfix tool");
//							} catch (Exception e) {
//								LOG.ERROR(this, String.format("%s lcm status written failed %s",id, LCMState.InRepair));
//							}
//							try {
//								StateUpdate.setHealthstatus(id,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), r.getUser(), "request by user "+r.getUser()+" in bulk create breakfix ticket tool");
//							} catch (Exception ignore) {}
//							ticketentity.set("ticketid", tid);
//						}else if(BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(type)){
//							try {
//								LifeCycleManager.getInstance().saveState(id, LCMState.DownGraded, "reparo_admin");
//								AssetLifeManager.getInstance().addLifeStatus(id, "bulkCreateBreakfix", LifeStatusDetail.Operation.FUNCTION, LCMState.DownGraded, true, "marked to Downgraded by bulk opening livebreakfix tool");
//							} catch (Exception e) {
//								LOG.ERROR(this, String.format("%s lcm status written failed %s",id, LCMState.DownGraded));
//							}
//							//StateUpdate.setHealthstatus(id,StateServerUtil.HEALTHSTATUS.Maintenance.toString(), r.getUser(), "request by user "+r.getUser()+" in bulk create livebreakfix ticket tool");
//							ticketentity.set("ticketid", tid);
//						}
//						if(StringUtils.isNotBlank(tid) && !StringUtils.startsWithIgnoreCase(id, "Failure creating ticket")){
//							boolean updateSuccess = false;
//							for(int i=0;i<10;i++){
//								String status = traceService.getGenericTicketStatus(tid);
//								if(StringUtils.isNotBlank(status)){
//									String t = traceService.updateTicket(tid, pendingOnStatus, servicestatus, assignee, message);
//									if(StringUtils.isBlank(t)){
//										ticketentity.set("ticketid", tid+" Failure updating status.");
//									}else{
//										updateSuccess = true;
//									}
//									break;
//								}
//								Thread.sleep(1000);
//							}
//							if(!updateSuccess){
//								ticketentity.set("ticketid", tid+" Failure updating status.");
//							}
//						}
//						ticketlist.add(ticketentity);
//					}
//				}
//
//				EntityResult entityresult = new EntityResult();
//				entityresult.setResult(ticketlist);
//				r.setResult(entityresult);
//				r.getStatus().setStatusCode(PaasStatus.OK);
//			}
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Could not create breakfix tickets on the assets entered: " + uriInfo.getPath());
//			return r.finish(output, callback, "/dashboard/tools/createbreakfix.jsp", e);
//		}
//
//		return r.finish(output, callback, "/dashboard/tools/createbreakfix.jsp");
//	}

	/**
	 * Run selected asset/rack jobs in bulk.
	 * <p>
	 * Route: {@code POST /tools/executejobinbulk}
	 * <p>
	 * This endpoint supports many job types and enforces different permission
	 * levels depending on the selected job.
	 * 
	 * @param AssetIDs The input Asset IDs separated with comma
	 * @param reason The reason for executing the job
	 * @param type The type of operation
	 * @param job The job selected by user
	 * @param offboard Whether to offboard the asset
	 * @param ticketid The ticket ID associated with the job
	 * @param healthstatus The health status to set
	 * @param adminstatus The admin status to set
	 * @param capstate The capacity state to set
	 * @param capsubstate The capacity substate to set
	 * @param assetstatus The asset status to set
	 * @param owner The owner to set
	 * @param reservedresource The reserved resource to set
	 * @param psuticket Whether to create PSU ticket
	 * @param window The maintenance window duration
	 * @param harvestcomponent The harvest component
	 * @param days Number of days to look back
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (typically renders {@code /dashboard/tools/executejobinbulk.jsp})
	 */
	@POST
	@Path("executejobinbulk")
	@Produces("application/json")
	public Response executeJobInBulk(@FormParam("AssetIDs") String AssetIDs,
			@FormParam("reason") String reason, 
			@FormParam("type") String type, 
			@FormParam("job") String job,
			@FormParam("offboard") final String offboard,
			@FormParam("ticketid") final String ticketid,
			@FormParam("healthstatus") final String healthstatus,
			@FormParam("adminstatus") final String adminstatus,
			@FormParam("capstate") String capstate,
			@FormParam("capsubstate") String capsubstate,
			@FormParam("assetstatus") final String assetstatus,
			@FormParam("owner") final String owner,
			@FormParam("reservedresource") final String reservedresource,
			@FormParam("psuticket") final String psuticket,
			@FormParam("window") final String window,
			@FormParam("harvestcomponent") final String harvestcomponent,
		    @FormParam("days") final String days,
			@FormParam("fwupgrademode") final String fwupgrademode,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("executeJobInBulk", job, uriInfo,
				headers, request);
		final String capacityUpdateReason = "requester: "
				+ StringUtils.defaultIfBlank(r.getUser(), "Tools.executeJobInBulk")
				+ "; reason: " + StringUtils.defaultString(reason);
		String targetUrl = "/dashboard/tools/executejobinbulk.jsp";
		if(StringUtils.equalsIgnoreCase(type, "lomstatus")) {
			targetUrl = "/dashboard/tools/lomstatus.jsp";
		}
		if(StringUtils.equalsIgnoreCase(job, "fixassetnochangevendor") || StringUtils.equalsIgnoreCase(job, "checkresultvendor")) {
			targetUrl = "/dashboard/tools/vendorvalidation.jsp";
			output = "jsp";
		}
		try {
			Validate.notEmpty(AssetIDs, "AssetIDs may not be empty");
			Validate.notEmpty(job, "Job may not be empty");

			//is CORE
			if(StringUtils.equalsIgnoreCase(job,"flipstatushv")||
					StringUtils.equalsIgnoreCase(job,"reboothv")||
					StringUtils.equalsIgnoreCase(job,"updateharvest")||
					StringUtils.equalsIgnoreCase(job,"sethealth")||
					StringUtils.equalsIgnoreCase(job,"psuvalidate")||
					StringUtils.equalsIgnoreCase(job,"powerreading")||
					StringUtils.equalsIgnoreCase(job,"syncticket")
			){
				if (!r.hasPermission(request, false)) {
					return r.finish(output, callback,
							targetUrl);
				}
			}else if(StringUtils.equalsIgnoreCase(job,"setmanagedby")||
					StringUtils.equalsIgnoreCase(job,"setreservedresource")||
					StringUtils.equalsIgnoreCase(job,"setsubstate")||
					StringUtils.equalsIgnoreCase(job,"setcapstate")||
					StringUtils.equalsIgnoreCase(job,"setcapacitystates")||
					StringUtils.equalsIgnoreCase(job,"deregisterironic")||
					StringUtils.equalsIgnoreCase(job,"disablec3hv")||
					StringUtils.equalsIgnoreCase(job,"registerasset")||
					StringUtils.equalsIgnoreCase(job,"pxeboot") ||
					StringUtils.equalsIgnoreCase(job,"enablec3hv")||
					StringUtils.equalsIgnoreCase(job,"fwoobupgradejob")||
					StringUtils.equalsIgnoreCase(job,"firmwareupgrade")||
					StringUtils.equalsIgnoreCase(job,"fixnodelomrecursive")||
					StringUtils.equalsIgnoreCase(job,"offboardc3hypervisor")||
					StringUtils.equalsIgnoreCase(job,"unbootstrap")||
					StringUtils.equalsIgnoreCase(job,"powercycle")||
					StringUtils.equalsIgnoreCase(job,"poweroff") ||					
					StringUtils.equalsIgnoreCase(job,"hwvalidate") ||
					StringUtils.equalsIgnoreCase(job,"hwvalidateext") ||
					StringUtils.equalsIgnoreCase(job,"fixasset") ||
					StringUtils.equalsIgnoreCase(job,"fixassetnochange") ||									
					StringUtils.equalsIgnoreCase(job,"healthyasset") ||
					StringUtils.equalsIgnoreCase(job,"tessexitmaintenance") ||
					StringUtils.equalsIgnoreCase(job,"tesssetmaintenance") ||
					StringUtils.equalsIgnoreCase(job,"tesspoweroff") ||
					StringUtils.equalsIgnoreCase(job,"tessuncordon") ||
					StringUtils.equalsIgnoreCase(job,"tesscordon") ||
					StringUtils.equalsIgnoreCase(job,"canceljob") ||
					StringUtils.equalsIgnoreCase(job,"poweron") ||
					StringUtils.equalsIgnoreCase(job,"closeactivefaults")){
				if (!r.hasPermission(request, true)) {
					return r.finish(output, callback,
							targetUrl);
				}
			}else if(StringUtils.equalsIgnoreCase(job,"markhealthy")||
					StringUtils.equalsIgnoreCase(job,"resetesx") /*||
					StringUtils.equalsIgnoreCase(job,"faultyesxmigrate")*/){
				if (!r.hasPermission(request, false, false)) {
					return r.finish(output, callback,
							targetUrl);
				}
			}else if(StringUtils.equalsIgnoreCase(job,"synccapstates")){
				if (!StringUtils.containsIgnoreCase("knikolov", r.getUser()) && !r.hasPermission(request, true, true)) {
					return r.finish(output, callback,
							targetUrl);
				}
				
			}else if(StringUtils.equalsIgnoreCase(job,"fixassetnochangevendor") || StringUtils.equalsIgnoreCase(job,"checkresultvendor")){				
				String sessionAuthorization = (String)request.getAttribute(LoginUtil.AUTH_ISHWDIAG);
				AuthManager.HWDiagnoserAuthorization authorization = Boolean.parseBoolean(sessionAuthorization)
						? AuthManager.HWDiagnoserAuthorization.AUTHORIZED
						: AuthManager.getInstance().getHWDiagnoserAuthorization(r.getUser());
				if (authorization == AuthManager.HWDiagnoserAuthorization.UNAVAILABLE) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Unable to verify HWDiagnoser role: shared cache lookup failed; please retry");
					return r.finish(output, callback,
							targetUrl);
				}
				if (authorization == AuthManager.HWDiagnoserAuthorization.DENIED) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Permission denied: vendor validation requires HWDiagnoser role");
					return r.finish(output, callback,
							targetUrl);
				}
			}
			
			

			List<Entity> joblist = new ArrayList<Entity>();
			if (!((StringUtils.equals(job, "registerasset"))
					|| (StringUtils.equals(job, "updateharvest"))
					|| (StringUtils.equals(job, "deregisterironic"))
					|| (StringUtils.equals(job, "fwoobupgradejob"))
					|| (StringUtils.equals(job, "firmwareupgrade"))
					|| (StringUtils.equals(job, "fixnodelomrecursive"))
					|| (StringUtils.equals(job, "flipstatushv"))
					|| (StringUtils.equals(job, "poweroff"))
					|| (StringUtils.equals(job, "poweron"))
					|| (StringUtils.equals(job, "powercycle"))
					|| (StringUtils.equals(job, "pxeboot"))
					|| (StringUtils.equals(job, "fixasset"))
					|| (StringUtils.equals(job, "fixassetnochange"))
					|| (StringUtils.equals(job, "fixassetnochangevendor"))
					|| (StringUtils.equals(job, "checkresultvendor"))					
					|| (StringUtils.equals(job, "healthyasset"))
					|| (StringUtils.equals(job, "powerreading"))
					|| (StringUtils.equals(job, "reboothv"))
					|| (StringUtils.equals(job, "resetesx"))
					//|| (StringUtils.equals(job, "faultyesxmigrate"))
					|| (StringUtils.equals(job, "markhealthy"))
					|| (StringUtils.equals(job, "offboardc3hypervisor"))
					|| (StringUtils.equals(job, "deletecompute"))
					|| (StringUtils.equals(job, "hwvalidate"))
					|| (StringUtils.equals(job, "hwvalidateext"))
					|| (StringUtils.equals(job, "disablec3hv"))
					|| (StringUtils.equals(job, "sethealth"))
					|| (StringUtils.equals(job, "setsubstate"))
					|| (StringUtils.equals(job, "setcapstate"))
					|| (StringUtils.equals(job, "setcapacitystates"))
					|| (StringUtils.equals(job, "synccapstates"))
					|| (StringUtils.equals(job, "setmanagedby"))
					|| (StringUtils.equals(job, "setreservedresource"))
					|| (StringUtils.equals(job, "psuvalidate"))
					|| (StringUtils.equals(job, "createcomputetest"))
					|| (StringUtils.equals(job, "unbootstrap"))
					|| (StringUtils.equals(job, "tessexitmaintenance"))
					|| (StringUtils.equals(job, "tesssetmaintenance"))
					|| (StringUtils.equals(job, "tesspoweroff"))
					|| (StringUtils.equals(job, "tessuncordon"))
					|| (StringUtils.equals(job, "tesscordon"))
					|| (StringUtils.equals(job, "canceljob"))
					|| (StringUtils.equals(job, "enablec3hv"))
					|| (StringUtils.equals(job, "syncticket"))
					|| (StringUtils.equals(job, "closeactivefaults")))) {
				r.getStatus().setMessage(
						"The selected job service is not provided by Reparo.");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
			}else if(StringUtils.equalsIgnoreCase(job,"powerreading")){
				List<String> assetList = new ArrayList<>();
				for(String assetId : AssetIDs.split("[\\s,]+")){
					Entity jobentity = new Entity(Entity.JOB_SERVICE,
							"asset", assetId);
					if(!Validator.isAsset(assetId)){
						jobentity.set("jobid", "Cannot find " + assetId);
						joblist.add(jobentity);
						continue;
					}else{
						if(!MongoAssetOperationCandidateDao.getInstance().isPowerReadingCandidate(assetId)){
							assetList.add(assetId);
						}
						jobentity.set("jobid", "Asset is ready for next power reading sharkjob " + assetId);
						joblist.add(jobentity);
					}
				}
				MongoAssetOperationCandidateDao.getInstance().addToPowerReadingSharkAssetList(assetList);
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(joblist);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}else if(StringUtils.equalsIgnoreCase(job,"updateharvest")){
				boolean updated = false;
				for(String assetInfo : AssetIDs.split("[\\r\\n,]+")){
					String[] info = assetInfo.split(";");
					String assetId = info[0];
					String component = "";
					if(info.length>1) {
						component = info[1];
					}
					Entity jobentity = new Entity(Entity.JOB_SERVICE,
							"asset", assetId);
					if(!Validator.isAsset(assetId)){
						jobentity.set("jobid", "Cannot find " + assetId);
						joblist.add(jobentity);
						continue;
					}else{
						try{		
							if(StringUtils.equalsIgnoreCase(component, "n/a") || StringUtils.equalsIgnoreCase(component, "null")) {
								component="clear";
							}
							if(!StringUtils.equalsIgnoreCase(component, "clear")) {
								if(StringUtils.isNotBlank(component)) {
									component = harvestcomponent+"("+component+")";
								}else {
									component = harvestcomponent;
								}
							}
							String statusChange = "";
							String healthStatus = StateServer.getInstance().getAssetHealthState(assetId);
							if(!StringUtils.equalsIgnoreCase(healthStatus, "seedetail") && StringUtils.isNotBlank(component) && !StringUtils.equalsIgnoreCase(component, "clear") && !StringUtils.equalsIgnoreCase(component, "n/a") && !StringUtils.startsWithIgnoreCase(component, "PSU")) {
				    			StateUpdate.setHealthstatus(assetId,StateServerUtil.HEALTHSTATUS.SeeDetail.toString(), r.getUser(), "set by "+r.getUser()+" in bulk update harvest tool");
				    			statusChange = " healthStatus changed to seedetail";
							}else if(StringUtils.equalsIgnoreCase(healthStatus, "seedetail") && StringUtils.equalsIgnoreCase(component, "clear")) {
				    			StateUpdate.setHealthstatus(assetId,StateServerUtil.HEALTHSTATUS.Healthy.toString(), r.getUser(), "set by "+r.getUser()+" in bulk update harvest tool");
				    			statusChange = " healthStatus changed to healthy";
			                }
							JSONObject userData = StateServer.getInstance().getReparoUserData(assetId);
			                if (userData == null) {
			                    userData = new JSONObject();
			                }
			                JSONObject pendingHarvest = new JSONObject();
			                if(StringUtils.equalsIgnoreCase(component, "clear")) {
				                pendingHarvest.put("harvest_open", false);
			                }else {
				                pendingHarvest.put("harvest_open", true);
				                pendingHarvest.put("harvest_part", component);
			                }
			                
			                pendingHarvest.put("time", System.currentTimeMillis());
			                userData.put("pending_harvest", pendingHarvest);
			                StateUpdate.setReparoUserData(assetId, userData, r.getUser(), "update pending harvest status in userdata");	
			                
							jobentity.set("jobid", "Done. Set pending harvest value to '"+component+"'."+statusChange);
							updated = true;
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set pending harvest value to '"+component+"'. "+e.getMessage());
						}						
						joblist.add(jobentity);
					}
				}
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(joblist);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);
				if(updated) {
					CacheManager.getInstance().delete("assetUserDataMap");
				}
			}else if (StringUtils.equals(job, "psuvalidate")) {
				try{							
					final List<String> assetids = new ArrayList<>();
					final List<String> lomissues = new ArrayList<>();
					Map<String, String> resultMap = new HashMap<String, String>();
					for(String assetId : AssetIDs.split("[\\s,]+")){
						try {
							if(Validator.isRack(assetId) || Validator.isLocation(assetId)) {
								if (Validator.isLocation(assetId)) {
									assetId = Validator.getRack(assetId);
								}
								List<Entity> list = StateServer.getInstance().getAllAssetsWithinSameRack(assetId);
								if(list!=null) {
									for (Entity at: list) {
										assetids.add(at.get("resourceId"));
									}
								}
							}else if(Validator.isAsset(assetId)){
								assetids.add(assetId);
							}
						}catch(Exception ignore) {}
					}
					
					
					try {
						List<String> typeNameList = Arrays.asList("lom");
			        	List<String> subTypesNameList = Arrays.asList("Ping","Login");
			        	StorageManager faultyStorageManager = StorageFactory.createStorageManager();
						Map<String, EventAlert> eMap = faultyStorageManager.getFaultEvents(assetids, typeNameList, subTypesNameList, null,null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
						if (null != eMap && !eMap.isEmpty()){
							for (String assetid : assetids) {
			    				if(eMap.containsKey(assetid)){
			    					assetids.remove(assetid);
			    					lomissues.add(assetid);
			    				}
							}
						}								
					}catch(Exception ignore) {}
					
					
					
					if(assetids.size()>0) {
						IMetricManager sensorMetricManager = new SensorManager();
						Collector sensorCollector = new SensorCollector();
						sensorCollector.setCollectorTargets(assetids);
						sensorCollector.initCollector();
						BaseOperationalCache sensorCache = new SensorCache(assetids);
						sensorCollector.setCache(sensorCache);
						sensorMetricManager.setCollector(sensorCollector);
						sensorMetricManager.setStorage(new MetricsStorage(MetricType.SENSOR_METRIC,true));
						sensorMetricManager.appendMetrics();
						AlertHandlerPipeline pipeline = new SensorAlertPipeline();
						sensorMetricManager.setAlertHandlerPipeline(pipeline);
						pipeline.addAlertHandler(new ChassisLevelCheckHandler());
						pipeline.addAlertHandler(new SensorAlertAnalyzeHandler());
						pipeline.addAlertHandler(new SensorAlertActionHandler());
						AlertHandlerPipelineSupport pipelineSupport = new AlertHandlerPipelineSupport(pipeline);
						Thread thread = pipelineSupport.invoke(assetids);
						thread.join();
						StorageManager storageManager = StorageFactory.createStorageManager();
						Map<String, EventAlert> eMap = storageManager.getFaultEvents(assetids, Arrays.asList("sensor"), Arrays.asList("PSU"), null, null, null, FAULTY_ALERTS_QUERY_TYPE.LATEST);
						if(null != eMap && !eMap.isEmpty()){
							for(String assetid: assetids) {
								if(!eMap.keySet().contains(assetid)) {
									resultMap.put(assetid, "result::no alert;;");
								}
							}
							if(StringUtils.equalsIgnoreCase(psuticket, "1")) {
								TicketAction action = new TicketAction("sensor", "PSU");
								action.processEvent(eMap, false, true);
							}
						}else {
							for(String assetid: assetids) {
								resultMap.put(assetid, "result::no alert;;");
							}
						}
						
						try {
							if (null != eMap && !eMap.isEmpty()){
								for(String assetid: eMap.keySet()) {
									boolean found = false;
									try {
										EventAlert eAlert = eMap.get(assetid);
										List<FaultyAlert> fAlertList = eAlert.getFaultyAlerts();
										if(fAlertList!=null) {
											for (FaultyAlert fAlert: fAlertList) {
												if(StringUtils.equalsIgnoreCase(fAlert.getFaultySubType(), "PSU")){
													String message = fAlert.getFaultyMessage();
													if(message.indexOf("[")>0 && message.indexOf("]")>message.indexOf("[")) {
														message = message.substring(message.indexOf("["), message.indexOf("]")+1);
													}
													String date = fAlert.getCreateTime();
													resultMap.put(assetid, "alertmsg::"+message+" @"+date+";;");
													found = true;
													break;
												}
											}
										}
									}catch(Exception ignore) {}
									if(!found) {
										resultMap.put(assetid, "result::no alert;;");
									}
								}
							}								
						}catch(Exception ignore) {}
						
						
						try {
							final List<EventAction> eventActions = storageManager.getFaultyAlertsActions(null, Arrays.asList("sensor"), Arrays.asList("PSU"), null,null,false);
							JsonParser jsonParser = new JsonParser();
							for(EventAction eAction : eventActions){
								String detail = eAction.getDetail();
								JsonObject jsonDetail = jsonParser.parse(detail).getAsJsonObject();										
								String tAssetids = jsonDetail.get("target").getAsString();
								Set<String> doneTicket = new HashSet<String>();
								for(String asset: assetids) {
									if(StringUtils.containsIgnoreCase(tAssetids, asset)) {
										String ticketId = jsonDetail.get("ticket").getAsString();										
										String tNumber = TraceAndSnowService.getService().getScTaskTicketNumber(ticketId);
										
										if(!doneTicket.contains(ticketId)) {
											String title = TraceAndSnowService.getService().getScTaskTitle(ticketId);
											try {
												if(!StringUtils.containsIgnoreCase(title, "for PWR maintenance")) {
													title = (title.substring(0, title.indexOf("["))+"for PWR maintenance"+title.substring(title.indexOf("[")));
												}
											}catch(Exception ignmore) {}
											String id = SnowClient.getService().updateTicket(ticketId, SnowClient.UpdateType.SCTASK, "\"short_description\":\""+title+"\",\"priority\":\"2\"");
											doneTicket.add(ticketId);
										}
										
										if(StringUtils.isNotBlank(tNumber)) {
											ticketId = tNumber;
										}
										String value = resultMap.get(asset);
										if(StringUtils.isBlank(value)) {
											value = "";
										}
										resultMap.put(asset, value+"ticket::"+tNumber+";;");
									}
								}
							}
						}catch(Exception ignore) {}
					}
					final List<String> fields = Arrays.asList(StateConstants.HEALTHSTATUS, StateConstants.COMPUTETYPE, StateConstants.RACKID,StateConstants.SKU,StateConstants.LOMIP,StateConstants.DATACENTER,StateConstants.OWNER,
							StateConstants.MANUFACTURER,StateConstants.HW_MODEL,StateConstants.RESERVED_RESOURCE,StateConstants.TICKET);	
					final List<String> blackListedAssetList = new ArrayList<>();
					try {
						String date = new SimpleDateFormat("MM/dd/yyyy").format(new Date());
						String sql = "select * from reparo_psu_blacklist where enabled=1 and type<>'99' and start_date<=? and end_date>=? ";    		
						List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql,date,date);
				    	for (PSUBlackList tr : list){
				    		try{
								String targets = tr.getTargets();
								if(StringUtils.isNotBlank(targets)) {
									for(String targetId : targets.split("[\\s,]+")){
										try {
											if(Validator.isRack(targetId) || Validator.isLocation(targetId)) {
												if (Validator.isLocation(targetId)) {
													targetId = Validator.getRack(targetId);
												}
												List<Entity> list2 = StateServer.getInstance().getAllAssetsWithinSameRack(targetId);
												if(list2!=null) {
													for (Entity at: list2) {
														blackListedAssetList.add(at.get("resourceId"));
													}
												}
											}else if(Validator.isAsset(targetId)){
												blackListedAssetList.add(targetId);
											}
										}catch(Exception ignore) {}
									}
								}
				    		}catch(Exception ignore){}
						}
					}catch(Exception ignore) {}
					for(String asid: resultMap.keySet()) {
						String sku = "";
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "psuvalidate", asid);
						EntityResult indexedResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+asid.toLowerCase(), 1, false);
						if(null != indexedResult && indexedResult.getTotalNum() ==1){
							//resultMap.put(asid, resultMap.get(asid)+" >>>"+indexedResult.getSingle().get(StateConstants.HEALTHSTATUS));
							for(String attr : fields){
								if(StringUtils.equalsIgnoreCase(attr, StateConstants.SKU)) {
									sku = indexedResult.getSingle().get(attr);
								}
								if(StringUtils.equalsIgnoreCase(attr, StateConstants.DATACENTER)){
									jobentity.set(attr, StateServerUtil.getRackTLA(indexedResult.getSingle().get(StateConstants.RACKID)).toUpperCase());
								}if(StringUtils.equalsIgnoreCase(attr, StateConstants.TICKET)){
									jobentity.set("BreakfixTicket", indexedResult.getSingle().get(attr));
								}else{
									jobentity.set(attr, indexedResult.getSingle().get(attr));
								}
							}
						}
						try {
							Entity tags = StateServer.getInstance().getAssetAndParentTags(asid, SOURCE.DEFAULT);
							if(tags!=null) {
								String assetTag = tags.get("assetTag");
			            		String serial = tags.get("serial");
			            		String parentTag = tags.get("parentTag");
			            		String parentSerial = tags.get("parentSerial");
			            		String subType = tags.get("subType");
			            		jobentity.set("AssetTag", assetTag);
			            		jobentity.set("AssetSN#", serial);
			            		jobentity.set("ParentTag", parentTag);
			            		jobentity.set("ParentSN#", parentSerial);
			            		jobentity.set("ParentModel", subType);
							}
						}catch(Exception ignore) {}
						jobentity.set("Blacklisted", blackListedAssetList.contains(asid)+"");
						jobentity.set("BMCStatus", lomissues.contains(asid)+"");
						jobentity.set("PSUAlerted", !resultMap.get(asid).contains("no alert")+"");
						if(resultMap.get(asid).contains("no alert")) {
							jobentity.set("AlertDate", "n/a");
							try {
								StringBuffer tBuffer = new StringBuffer();
								List<String> typeList = new ArrayList<String>();
								typeList.add(SENSOR.PSU.getName());
								List<String> assetList2 = new ArrayList<String>();
						        assetList2.add("'"+asid+"'");
								
								ArrayList<String> optionList = new ArrayList<String>();
								try {								
									Entity skuconfig = SKUHelper.getSkuSensorConfiguration(sku);
									List<Entity> componEntities = skuconfig
											.getChildren("ComponentConfigurations");
									if (null != componEntities && componEntities.size() != 0) {
										for (Entity comp : componEntities) {
											if (StringUtils.equalsIgnoreCase(comp.get("component"),
													"PSU")) {
												List<Entity> cpDetails = comp
														.getChildren("configurationDetails");
												if (null != cpDetails && cpDetails.size() != 0) {
													for (Entity it : cpDetails) {
														String option = it.get("value");
														if (StringUtils.isNotBlank(option)) {
															optionList.add(option);
														}
													}
												}
											}
										}
									}
								} catch (Exception ignore) {}	
								
								SelManager selManager  = new SelManager();
								List<Entity> selEntities = selManager.searchSDR("", typeList, assetList2);
								for (Entity sel: selEntities) {
									try {
										JsonParser jParser = new JsonParser();
										JsonArray selItems = jParser.parse(sel.get("selItems")).getAsJsonArray();
										Iterator<JsonElement> itemIterator = selItems.iterator();
										while(itemIterator.hasNext()) {
											JsonObject selObj =itemIterator.next().getAsJsonObject();
											String name = selObj.get("name").getAsString();
											String nameA = null;
											try {															
												if(StringUtils.isNotBlank(name)) {
													int s = name.indexOf("(");
													int e = name.indexOf(")");
													if(s>0 && e>s) {
														nameA = name.substring(s+1, e);
													}
												}
												if(StringUtils.isBlank(nameA)) {
													nameA = name;
												}
											}catch(Exception ignore){}
											if(!StringUtils.containsIgnoreCase(optionList.toString(), nameA)) {
												continue;
											}
											String status = selObj.get("status").getAsString();
											String value = selObj.get("value").getAsString();										
											String checkTime = selObj.get("checkTime").getAsString();
											tBuffer.append(name).append(" | ").append(status).append(" | ").append(value).append(" | ").append(checkTime).append("\n");
										}
									}catch(Exception ignore) {}
								}
								jobentity.set("CheckedCurrentStatus", tBuffer.toString());
							}catch(Exception ignore) {}
							
						}
						
						
						LOG.INFO(this, "psu validate result>>>"+asid+">>>"+resultMap.get(asid));
						if(resultMap.get(asid)!=null) {
							String[] pList = resultMap.get(asid).split(";;");
							for(String p: pList) {
								String[] vList = p.split("::");
								if(vList!=null && vList.length==2 && StringUtils.isNotBlank(vList[0]) && StringUtils.isNotBlank(vList[1])) {
									if(StringUtils.equalsIgnoreCase(vList[0], "alertmsg")) {
										String date = vList[1].substring(vList[1].indexOf("@")+1);
										String msg = vList[1].substring(0, vList[1].indexOf("@"));										
										jobentity.set("AlertDate", date);
										jobentity.set("CheckedCurrentStatus", msg);
										jobentity.set("PSUAlerted", "true");
									}
									if(StringUtils.equalsIgnoreCase(vList[0], "ticket")) {										
										jobentity.set("PSUTicket", vList[1]);
									}
								}
							}
						}
						joblist.add(jobentity);
					}
					
					r.getStatus().setStatusCode(PaasStatus.OK);						
					
				}catch(Exception e){
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					LOG.ERROR(this, "psu validate result>>>error>>>"+e.getMessage());
					r.getStatus().setMessage("psu validate result>>>error>>>"+e.getMessage());
				}
				
				
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(joblist);
				r.setResult(entityresult);

			}else if (StringUtils.equals(job, "syncticket")) {
				List<Entity> resultList = new ArrayList<>();
				for (String assetId : AssetIDs.split("[\\s,]+")) {
					Entity resultEntity = new Entity("asset", "syncticket",assetId);
					try {
						Assets.validateAndSyncTickets(assetId, days, "yes");
						resultEntity.set("status", "success");
						resultEntity.set("result", "success");
					} catch (Exception e) {
						resultEntity.set("status", "failure");
						resultEntity.set("result", "failure, " + e.getMessage());
						LOG.ERROR(this, e, "Asset sync ticket for asset: "+ assetId +" failure: " + uriInfo.getPath());
					}
					resultList.add(resultEntity);
				}

				EntityResult entityResult = new EntityResult();
				entityResult.setResult(resultList);
				r.setResult(entityResult);

				r.getStatus().setMessage("All tickets synchronized successfully.");
				r.getStatus().setStatusCode(PaasStatus.OK);

				for (Entity resultEntity : resultList) {
					if ("failure".equals(resultEntity.get("status"))) {
						r.getStatus().setMessage("Some assets failed to synchronize tickets.");
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						break;
					}
				}
			}else if (StringUtils.equals(job, "synccapstates")) {
				final List<String> assetids = new ArrayList<>();
				List<Entity> resultList = new ArrayList<>();
				Collections.synchronizedList(resultList);
				for(String assetId : AssetIDs.split("[\\s,]+")){
					try {
						if(Validator.isRack(assetId) || Validator.isLocation(assetId)) {
							if (Validator.isLocation(assetId)) {
								assetId = Validator.getRack(assetId);
							}
							List<Entity> list = StateServer.getInstance().getAllAssetsWithinSameRack(assetId);
							if(list!=null) {
								for (Entity at: list) {
									assetids.add(at.get("resourceId"));
								}
							}
						}else if(Validator.isAsset(assetId)){
							assetids.add(assetId);
						}
					}catch(Exception ignore) {}
				}
				ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
				if(assetids.size()>300) {
					r.getStatus().setMessage("assets number cann't exceed 300");
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					return r.finish(output, callback,
							targetUrl);
				}
				for (String assetid : assetids) {						
					if (StringUtils.isBlank(assetid)) {
						continue;
					}
					EntityResult sresult = IndexManager.getInstance().find(PaasContext.getProperty("indexer.master", "eBay"), "asset:" + assetid.toLowerCase(), 1, false);	            
		            if (sresult == null || sresult.getResult() == null || sresult.getResult().size()==0) {
		            	String msg = "skip sync snow state for " + assetid +" as not in index";
		            	LOG.INFO(HeatMapUtil.class, msg);
		            	Entity resultEntity = new Entity(
								Entity.SNOW_SERVICE, "asset", assetid);
						resultEntity.set("jobid", msg);
						resultList.add(resultEntity);
		            	continue;
		            }
		            final Entity en = sresult.getResult().get(0);
					String finalReason = capacityUpdateReason;
					executorService.submit(new Callable<Void>() {
						@Override
						public Void call() throws Exception {	
							String msg = null;
							try {
								String subs = "";
								if (StringUtils.equalsIgnoreCase(en.get("healthstatus"), "seedetail")) {
									subs = "TechRefresh";
								}else if(StringUtils.equalsIgnoreCase(en.get("healthstatus"), "maintenance")) {
									subs = "Maintenance";
								}else if(StringUtils.equalsIgnoreCase(en.get("healthstatus"), "healthy")) {
									subs = "Healthy";
								}								
								String sta = "Provisioned";								
								if( StringUtils.equalsIgnoreCase(en.get("computetype"), "Warm Cache")) {
									sta = "WarmCache";
								}
													
								try {									
									String lomip = en.get(StateConstants.LOMIP);
									String mfg = en.get(StateConstants.MANUFACTURER);
									String mac = en.get(StateConstants.MAC);
									String ethmac = en.get(StateConstants.ETHMAC);
									String rackid = en.get(StateConstants.RACKID);
									BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, null, null);
									String response = bmc.exeCommonIPMICommand("power status", 15, 2);						            //
						            if(StringUtils.containsIgnoreCase(response, "power is off")){
						            	sta = "ColdCache";
						            }
								}catch(Exception ignore) {}
								List<Entity> entities = SnowClient.getService().queryWCStateById(assetid);
								if(entities!=null && entities.size()>0) {
									String state0 = entities.get(0).get("x_ebay_dc_asset_u_capacity_state");
									if(StringUtils.equalsIgnoreCase(state0, "null")) {
										state0 = "";
									}
									String substate0 = entities.get(0).get("x_ebay_dc_asset_u_capacity_substate");
									if(StringUtils.equalsIgnoreCase(substate0, "null")) {
										substate0 = "";
									}
									if(StringUtils.equalsIgnoreCase(state0, sta)||StringUtils.equalsIgnoreCase(state0, "Provisioned")||(StringUtils.equalsIgnoreCase(state0, "Allocated") && StringUtils.equalsIgnoreCase(sta, "WarmCache"))) {
										msg = "skip sync cap states for " + assetid;
										LOG.INFO(HeatMapUtil.class, msg);											
									}else {
										boolean result = SnowClient.getService().updateWCState(assetid, sta, StringUtils.isBlank(substate0)?subs:null, finalReason);
										if(result) {
											msg = "success sync cap states for " + assetid;
											LOG.INFO(HeatMapUtil.class, msg);												
										}else {
											msg = "fail sync cap states for " + assetid;
											LOG.INFO(HeatMapUtil.class, msg);												
										}
									}
										
								}else {
									boolean result = SnowClient.getService().updateWCState(assetid, sta, subs, finalReason);
									if(result) {
										msg = "success sync cap states for " + assetid;
										LOG.INFO(HeatMapUtil.class, msg);											
									}else {
										msg = "fail sync cap states for " + assetid;
										LOG.INFO(HeatMapUtil.class, msg);											
									}
								}
								
								
							} catch (Exception e) {
								LOG.ERROR(HeatMapUtil.class, e, "error sync cap state for " + assetid);
								msg = "error sync cap state for " + assetid +": "+e.getMessage();																		
							}
							Entity resultEntity = new Entity(
									Entity.SNOW_SERVICE, "asset", assetid);
							resultEntity.set("jobid", msg);
							resultList.add(resultEntity);
							return null;
						}
					});
					
				}
				String rMsg = "All assets executed successfully.";
				executorService.shutdown();
	            try {
	            	executorService.awaitTermination(10, TimeUnit.MINUTES);
	            } catch (Exception ex) {
	            	LOG.ERROR(Tools.class, "some assets sync capacity states executor timed out");
	            	rMsg = "some assets sync capacity states executor timed out";
	            }
	            
	            EntityResult entityResult = new EntityResult();
				entityResult.setResult(resultList);
				r.setResult(entityResult);

				r.getStatus().setMessage(rMsg);
				if(StringUtils.containsIgnoreCase(rMsg, "timed out")) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
				}else {
					r.getStatus().setStatusCode(PaasStatus.OK);
				}
					
			}else if (StringUtils.equals(job, "closeactivefaults")) {
				long startTime = System.currentTimeMillis();
				List<Entity> resultList = new ArrayList<>();
				for (String assetId : AssetIDs.split("[\\s,]+")) {
					Entity resultEntity = new Entity("asset", "closeactivefaults", assetId);
					try {
						Assets.validateAndCloseActiveFaults(assetId, r.getUser());
						resultEntity.set("status", "success");
						resultEntity.set("result", "success");
					} catch (Exception e) {
						resultEntity.set("status", "failure");
						resultEntity.set("result", "failure, " + e.getMessage());
						LOG.ERROR(this, e, "Asset close active AHFDB faults for asset: "+ assetId +" failure: " + uriInfo.getPath());
					}
					resultList.add(resultEntity);
				}

				long endTime = System.currentTimeMillis();
				LOG.INFO(this, "Execution time for validateAndprocessSelFaults with " + AssetIDs.length() + " assets: " + (endTime - startTime) + " ms");

				EntityResult entityResult = new EntityResult();
				entityResult.setResult(resultList);
				r.setResult(entityResult);

				r.getStatus().setMessage("All close active AHFDB faults succeeded.");
				r.getStatus().setStatusCode(PaasStatus.OK);

				for (Entity resultEntity : resultList) {
					if ("failure".equals(resultEntity.get("status"))) {
						r.getStatus().setMessage("Some assets failed to close active AHFDB faults.");
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						break;
					}
				}
			}else if (StringUtils.equals(job, "fwoobupgradejob")) {
				StringBuilder assetTargets = new StringBuilder();
				Set<String> uniqueAssetIds = new LinkedHashSet<String>();
				String firstRackId = null;
				String firstCos = null;
				for (String id : AssetIDs.split("[\\s,]+")) {
					id = StringUtils.upperCase(id.trim());
					if (StringUtils.isBlank(id)) {
						continue;
					}
					Validate.isTrue(Validator.isAsset(id), "This is not a valid asset: " + id);
					if (!uniqueAssetIds.add(id)) {
						continue;
					}
					String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
					Validate.isTrue((StringUtils.isNotBlank(rackid)),
							String.format("Asset '%s' linked to multiple or no racks", id));
					EntityResult result = StateServer.getInstance().asset(rackid, id,
							StateServer.SOURCE.DEFAULT);
					Validate.isTrue((result.getTotalNum() == 1),
							String.format("Asset '%s' doesn't exist in CMS", id));
					Entity asset = result.getSingle();
					if (StringUtils.isBlank(firstRackId)) {
						firstRackId = rackid;
						firstCos = asset.get(StateConstants.CLASS_OF_SERVICE);
					}
					if (assetTargets.length() > 0) {
						assetTargets.append(',');
					}
					assetTargets.append(id);
				}
				Validate.isTrue(assetTargets.length() > 0, "AssetIDs may not be empty");
				String assets = assetTargets.toString();
				EntityResponse p = new EntityResponse("fwoobupgradejob", assets, uriInfo, headers, request);
				if (StringUtils.equalsIgnoreCase(fwupgrademode, "serial")) {
					JobsManager.getInstance().FWOOBUpgradeJob(p, assets, firstRackId, firstCos);
				} else {
					JobsManager.getInstance().FWOOBUpgradeBatchJob(p, assets, firstRackId, firstCos);
				}
				String jobid = p.getId();
				Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", assets);
				jobentity.set("jobid", StringUtils.isNotBlank(jobid)
						? PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid
						: "FWOOBUpgradeJob was not scheduled, unable to acquire lock");
				joblist.add(jobentity);
				EntityResult entityresult = new EntityResult();
				entityresult.setResult(joblist);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			} else {
				for (String id : AssetIDs.split("[\\s,]+")) {
					id = id.trim();
					if (!((StringUtils.equals(job, "offboardc3hypervisor")) ||
							(StringUtils.equals(job, "reboothv")))) {
						Validate.isTrue(Validator.isAsset(id),
								"This is not a valid asset: " + id);
					} else {
						if (Validator.isFQDN(id)) {
							EntityResult result = IndexManager.getInstance()
									.find(IndexManager.getInstance()
											.getMaster(), "server:" + id, 1,
											false);
							if (result.getTotalNum() == 1) {
								Entity nodeserver = result.getSingle();
								id = nodeserver.get(StateConstants.ASSETID);
							}
						}
					}

					String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
					Validate.isTrue((StringUtils.isNotBlank(rackid)),
	                        String.format("Asset '%s' linked to multiple or no racks", id));
					if (StringUtils.equals(job, "tessexitmaintenance")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{
							TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(id, 0);
							PerformResponse resp = setMWRequest.perform();
							if (resp.getStatus()) {
								jobentity.set("jobid", "Removed tess-proactive-maintenance annotation");								
							} else {
								jobentity.set("jobid", "Failed to remove tess-proactive-maintenance annotation, response: " + resp.getResult());																																
							}
							
						}catch(Exception e){
							jobentity.set("jobid", "Failed to remove tess-proactive-maintenance annotation, "+e.getMessage());																
						}						
						joblist.add(jobentity);
						Thread.sleep(1000);
					}else if (StringUtils.equals(job, "tesssetmaintenance")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{
							int duration = Integer.parseInt(window);
							TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(id, duration);							
							PerformResponse resp = setMWRequest.perform();
							if (resp.getStatus()) {
								jobentity.set("jobid", "Set tess-proactive-maintenance annotation with duration="+duration+" minutes");								
							} else {
								jobentity.set("jobid", "Failed to set tess-proactive-maintenance annotation, response: " + resp.getResult());																																
							}
							
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set tess-proactive-maintenance annotation, "+e.getMessage());																
						}						
						joblist.add(jobentity);
						Thread.sleep(1000);
					} else if (StringUtils.equals(job, "tesspoweroff")) {
						Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
						EntityResult assetResult = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
						Validate.isTrue((assetResult.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
						String reservedResource = assetResult.getSingle().get(StateConstants.RESERVED_RESOURCE);
						if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
							jobentity.set("jobid", "Tess power off is not allowed for ISO reserved resource asset: "
									+ reservedResource + ". Operation was not submitted.");
							joblist.add(jobentity);
							continue;
						}
						try{
							TessGetMetadataRequest req = new TessGetMetadataRequest(id);
							PerformResponse resp = req.perform();
							JSONObject res = resp.getResult();
							JSONObject annotations = res.getJSONObject("response").getJSONObject("annotations");
							String count = null;
							String cstatus = null;
							boolean status = false;
							boolean hasDelta = false;
							if (annotations.containsKey("compute.tess.io/shutdown-count")) {
								count = annotations.getString("compute.tess.io/shutdown-count");
							}
							if (annotations.containsKey("compute.tess.io/shutdown-count-status")) {
								cstatus = annotations.getString("compute.tess.io/shutdown-count-status");
							}
							if (StringUtils.isBlank(count) && StringUtils.isBlank(cstatus)) {
								count = "1";
								status = true;
							} else if (StringUtils.isNotBlank(count)) {
								int icount = Integer.parseInt(count);
								if (StringUtils.isNotBlank(cstatus)) {
									int istatus = Integer.parseInt(cstatus);
									if (icount == istatus) {
										int finalCount = icount + 1;
										count = String.valueOf(finalCount);
									} else {
										hasDelta = true;
									}
								} else {
									count = "1";
									status = true;
								}
							}
							LOG.INFO(this, "-----asset: " + id + ", count: " + count + ", status: " + status + ", hasDelta: " + hasDelta);
							if (hasDelta) {
								jobentity.set("jobid", "Failed to submit tess power off api, delta found between shutdown count and count status");
							} else {
								TessPowerOffRequest poweroffRequest = new TessPowerOffRequest(id, count, status);
								PerformResponse presp = poweroffRequest.perform(3, 10);
								if (presp.getStatus()) {
									jobentity.set("jobid", "Submitted tess power off api, it can take upto 5m for the server to go down.");								
								} else {
									jobentity.set("jobid", "Failed to submit tess power off api, response: " + presp.getResult());																																
								}
							}						
						}catch(Exception e){
							jobentity.set("jobid", "Failed to submit tess power off api, "+e.getMessage());																
						}						
						joblist.add(jobentity);
						Thread.sleep(1000);
					} else if (StringUtils.equals(job, "tessuncordon")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{
							TessSetCordonRequest req = new TessSetCordonRequest(id, null);
							PerformResponse resp = req.perform();
							if (resp.getStatus()) {
								jobentity.set("jobid", "Succeed uncordon the node");								
							} else {
								jobentity.set("jobid", "Failed to uncordon the node, response: " + resp.getResult());																																
							}
							
						}catch(Exception e){
							jobentity.set("jobid", "Failed to uncordon the node, "+e.getMessage());																
						}						
						joblist.add(jobentity);
						Thread.sleep(1000);
					} else if (StringUtils.equals(job, "tesscordon")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{
							TessSetCordonRequest req = new TessSetCordonRequest(id, reason);
							PerformResponse resp = req.perform();
							if (resp.getStatus()) {
								jobentity.set("jobid", "Succeed cordon the node");
							} else {
								jobentity.set("jobid", "Failed to cordon the node, response: " + resp.getResult());
							}

						}catch(Exception e){
							jobentity.set("jobid", "Failed to cordon the node, "+e.getMessage());
						}
						joblist.add(jobentity);
						Thread.sleep(1000);
					} else if (StringUtils.equals(job, "sethealth")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{
							if(reason!=null && reason.toLowerCase().startsWith("dct:")){
								reason = "{\"errorCode\":99999,\"exceptionDesc\":\""+reason.substring(4)+"\",\"faultCode\":\"HARDWARE\",\"owner\":\"dct\"}";
							}
							StateUpdate.setHealth(id, reason, r.getUser(), "health automation change");
							jobentity.set("jobid", "Done. Set health value to "+reason);
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set health value to "+reason+". "+e.getMessage());
						}						
						joblist.add(jobentity);
					} else if (StringUtils.equals(job, "setsubstate")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{							
							String[] substates = new String[] {"Maintenance", "TechRefresh", "FailinPlace", "Healthy"};
							if(StringUtils.isNotBlank(reason) && !Arrays.asList(substates).contains(reason)) {																							
								jobentity.set("jobid", "Failed to set capacity substate. Invalid input. substate not in: "+String.join(", ", substates));
							}else {
								boolean result = SnowClient.getService().updateWCState(id, null, reason, capacityUpdateReason);
								if(result) {
									jobentity.set("jobid", "Done. Set capacity substate value to "+reason);
								}else {
									jobentity.set("jobid", "Failed to set capacity substate value to "+reason+".");
								}
							}							
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set capacity substate value to "+reason+". "+e.getMessage());
						}						
						joblist.add(jobentity);
					} else if (StringUtils.equals(job, "setcapacitystates")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{							
							String[] states = new String[] {"WarmCache", "ColdCache", "Allocated", "Provisioned", "No Change"};
							String[] substates = new String[] {"Maintenance", "TechRefresh", "FailinPlace", "Healthy", "No Change"};							
							if(StringUtils.isNotBlank(capstate) && !Arrays.asList(states).contains(capstate)) {																							
								jobentity.set("jobid", "Failed to set capacity state. Invalid input. state not in: "+String.join(", ", states));
							}else if(StringUtils.isNotBlank(capsubstate) && !Arrays.asList(substates).contains(capsubstate)) {																							
								jobentity.set("jobid", "Failed to set capacity substate. Invalid input. substate not in: "+String.join(", ", substates));
							}else {
								if(StringUtils.isBlank(capstate) || StringUtils.equalsIgnoreCase(capstate, "No Change")) {
									capstate = null;
								}
								if(StringUtils.isBlank(capsubstate) || StringUtils.equalsIgnoreCase(capsubstate, "No Change")) {
									capsubstate = null;
								}
								boolean result = SnowClient.getService().updateWCState(id, (StringUtils.isNotBlank(capstate)?capstate:null), (StringUtils.isNotBlank(capsubstate)?capsubstate:null), capacityUpdateReason);
								if(result) {
									jobentity.set("jobid", "Successfully updated capacity state/substate.");
								}else {
									jobentity.set("jobid", "Failed to update capacity state/substate.");
								}
							}							
						}catch(Exception e){
							jobentity.set("jobid", "Failed to update capacity state/substate. "+e.getMessage());
						}						
						joblist.add(jobentity);
					} else if (StringUtils.equals(job, "setcapstate")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{							
							String[] states = new String[] {"WarmCache", "ColdCache", "Allocated", "Provisioned"};							
							if(StringUtils.isNotBlank(reason) && !Arrays.asList(states).contains(reason)) {																							
								jobentity.set("jobid", "Failed to set capacity state. Invalid input. state not in: "+String.join(", ", states));
							}else {
								boolean skip = false;
								if(StringUtils.equalsIgnoreCase(reason, "WarmCache")) {
									try {
										EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
							            Entity asset = result.getSingle();            
							        	BMC bmc = new BMC(rackid, id, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
												asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.BMC_IPADDRESS), null);						        	
							        	String lomIP = asset.get(StateConstants.LOMIP);
							        	if(StringUtils.isBlank(lomIP)) {
							        		lomIP = asset.get(StateConstants.BMC_IPADDRESS);
							        	}
							        	if(StringUtils.isNotBlank(lomIP)) {
							        		bmc.setLomIp(lomIP);
							        	}
							        	String response = bmc.exeCommonIPMICommand("power status", 15, 1);						            
							            if(StringUtils.containsIgnoreCase(response, "power is off")){
							            	jobentity.set("jobid", "Skipped to set capacity state value to "+reason+". Asset is powered off");
							            	skip = true;
							            }						            
							        	LOG.INFO(this, "power status check for "+id+": "+response);
									}catch(Exception ignore) {}
								}
								if(!skip) {
									boolean result = SnowClient.getService().updateWCState(id, reason, null, capacityUpdateReason);
									if(result) {
										jobentity.set("jobid", "Done. Set capacity state value to "+reason);
									}else {
										jobentity.set("jobid", "Failed to set capacity state value to "+reason+".");
									}
								}
							}							
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set capacity state value to "+reason+". "+e.getMessage());
						}						
						joblist.add(jobentity);
					} else if (StringUtils.equals(job, "setmanagedby")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{							
							StateUpdate.setAssetServerManagedBy(id.toUpperCase(), owner, r.getUser(), reason);
							jobentity.set("jobid", "Done. Set managedby value to "+owner);
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set managedby value to "+owner+". "+e.getMessage());
						}						
						joblist.add(jobentity);
					} else if (StringUtils.equals(job, "setreservedresource")) {
						Entity jobentity = new Entity(
								Entity.JOB_SERVICE, "asset", id);
						try{
							StateUpdate.addOrUpdateReservedResource(Arrays.asList(id), reservedresource, r.getUser());
							jobentity.set("jobid", "Done. Set RR value to "+reservedresource);
						}catch(Exception e){
							jobentity.set("jobid", "Failed to set RR value to "+reservedresource+". "+e.getMessage());
						}
						joblist.add(jobentity);
					} else if (StringUtils.equals(job, "registerasset")) {
						PaasResponse p = new PaasResponse("Jobid", null,
								uriInfo, headers, request);
						JobsManager
								.getInstance()
								.registerAsset(
										p,
										rackid,
										id,
										null,
										PaasContext
												.getProperty("ResourceCapability.Production.description"),
										null, false,false,false);
						String jobid = p.getId();
						Entity jobentity = new Entity(Entity.JOB_SERVICE,
								"asset", id);
						jobentity.set("jobid",
								PaasContext.getProperty("reparo.uri")
										+ "/reparo/jobs/details/" + jobid);
						joblist.add(jobentity);

					}else if (StringUtils.equals(job, "unbootstrap")) {
						EntityResult assetResult = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
						Validate.isTrue((assetResult.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
						String reservedResource = assetResult.getSingle().get(StateConstants.RESERVED_RESOURCE);
						if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid", "Unbootstrap is not allowed for ISO reserved resource asset: "
									+ reservedResource + ". Job was not scheduled.");
							joblist.add(jobentity);
							continue;
						}
						PaasResponse p = new PaasResponse("Jobid", null,
								uriInfo, headers, request);						
						JobsManager
								.getInstance()
								.unbootstrap(p, rackid, id, false, 
										null, false, reason);										
						String jobid = p.getId();
						Entity jobentity = new Entity(Entity.JOB_SERVICE,
								"asset", id);
						jobentity.set("jobid",
								PaasContext.getProperty("reparo.uri")
										+ "/reparo/jobs/details/" + jobid);
						joblist.add(jobentity);

					}else if (StringUtils.equals(job, "createcomputetest")) {
						PaasResponse p = new PaasResponse("Jobid", null,
								uriInfo, headers, request);
						JobsManager
								.getInstance()
								.provisiontest(r, rackid, id, null);
						String jobid = p.getId();
						Entity jobentity = new Entity(Entity.JOB_SERVICE,
								"asset", id);
						jobentity.set("jobid",
								PaasContext.getProperty("reparo.uri")
										+ "/reparo/jobs/details/" + jobid);
						joblist.add(jobentity);

					}else if (StringUtils.equals(job, "deletecompute")) {
						EntityResponse p = new EntityResponse("deletecompute", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
							p.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
							Entity asset = result.getSingle();
							Assets.assetExtensions(r.getSource(), asset);
							Entity nodeServer = null;
							String fqdn = "";
							String ip = "";
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id, StateServer.SOURCE.DEFAULT);
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								nodeServer = noderesult.getFirst();
								fqdn = nodeServer.get("fqdn");
								ip = nodeServer.get("ipaddress");
							}
							JobsManager.getInstance().deletecompute(p, id, rackid, ip, 
									fqdn, asset.get(StateConstants.COMPUTETYPE),
									asset.get(StateConstants.MODEL), false, false, 
									null, null, null, reason, false, true, null);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "deregisterironic")) {
						EntityResponse p = new EntityResponse("deregisterironic", id, uriInfo, headers, request);
						String az = IronMan.getInstance().guessRegion(id);
						Validate.notEmpty(az, String.format("Couldn't determine C3 AZ for asset %s", id));
						//JobsManager.getInstance().deIronic(p, rackid, id, az);
						String jobid = p.getId();
						Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
						jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
						joblist.add(jobentity);

					} else if (StringUtils.equals(job, "hwvalidate")) {
						EntityResponse p = new EntityResponse("hwvalidate", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							JobsManager.getInstance().hwvalidation(p, id, PaasContext.getProperty("reparo.hwvalidation.type", "INTEGRATION"), true, false, true, false, "false", null, null);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "hwvalidateext")) {
						EntityResponse p = new EntityResponse("hwvalidate", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							JobsManager.getInstance().hwvalidation(p, id, PaasContext.getProperty("reparo.hwvalidation.type", "INTEGRATION"), true, false, true, true, "false", null, null);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "pxeboot")) {
						EntityResponse p = new EntityResponse("pxeboot", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id, 
			                    StateServer.SOURCE.DEFAULT);
			                Validate.isTrue((result.getTotalNum() == 1),
			                        String.format("Asset '%s' doesn't exist in CMS", id));
			                Entity asset = result.getSingle();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);
							if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
								jobentity.set("jobid", "PXE boot is not allowed for ISO reserved resource asset: "
										+ reservedResource + ". Job was not scheduled.");
							} else {
								JobsManager.getInstance().pxeboot(p, id, rackid, asset.get(StateConstants.SERIAL),
										asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
										asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.CLASS_OF_SERVICE), false);
								String jobid = p.getId();
								jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							}
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "fixasset") || StringUtils.equals(job, "firmwareupgrade") || StringUtils.equals(job, "fixassetnochange") || StringUtils.equals(job, "fixassetnochangevendor")) {
						EntityResponse p = new EntityResponse("fixasset", id, uriInfo, headers, request);
						String vendorValidationInitialPendingOn = null;
						String vendorValidationTicketId = null;
						if(StringUtils.equals(job, "fixasset") && !StringUtils.equalsIgnoreCase("_hadoop_robot", p.getUser())) {
							p.setUser("_REPARO_ADMIN");
						}
						if(StringUtils.equals(job, "fixassetnochangevendor")) {
							boolean needskip = true;
							boolean breakfixBlocked = false;
							String pending_status = null;
							String ticketType = null;
							String ticketId = null;
							try {
								List<Entity> tickets = LifeCycleManager.getInstance().getTicketsFromTraceOrSnow(id);
			        			if (tickets!=null && tickets.size()>0){
			        				for (final Entity ticket : tickets) {
			        					if(ticket!=null) {
				        					ticketType = StringUtils.isNotBlank(ticket.get(StateConstants.TICKETTYPE))
				        							? ticket.get(StateConstants.TICKETTYPE)
				        							: ticket.get(StateConstants.TYPE);
											ticketId = ticket.get(StateConstants.ID);
			        						if (BuildTickets.TYPE_LIVEBREAKFIX.equalsIgnoreCase(ticketType)) {
			        							needskip = true;
			        							breakfixBlocked = true;
			        							break;
			        						}
											pending_status = StringUtils.trim(ticket.get("pending_on"));
											if ("vendor".equalsIgnoreCase(pending_status)
													|| StringUtils.startsWithIgnoreCase(pending_status, "L1")) {
												needskip = false;
												vendorValidationInitialPendingOn = pending_status;
												vendorValidationTicketId = ticketId;
												break;
											}
			        					}
			        				}
			        			}
							}catch(Exception ignore) {}

							if(needskip) {
								Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
								if (breakfixBlocked) {
									jobentity.set("result", "asset has live breakfix ticket, block job execution"
											+ (ticketId != null ? (": " + ticketId) : ""));
								} else {
									jobentity.set("result","asset does not have a ticket pending on VENDOR or L1"+(pending_status!=null?(": "+pending_status):""));
								}
								joblist.add(jobentity);
								continue;
							}
							try {
								JobStatusDetails runningJob = JobUtil.getRunningJob(id);
								if (runningJob != null && runningJob.getId() != null
										&& StringUtils.containsIgnoreCase(runningJob.getId().getName(), "RegisterAssetJob")) {
									Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
									jobentity.set("result", "Reparo currently running an RAJ job, please wait 10 minutes");
									joblist.add(jobentity);
									continue;
								}
							} catch (Exception ignore) {}
						}
						if (StateServer.getInstance().isHealthy(p)) {
							
							EntityResult result = StateServer.getInstance().asset(rackid, id, 
			                    StateServer.SOURCE.DEFAULT);
			                Validate.isTrue((result.getTotalNum() == 1),
			                    String.format("Asset '%s' doesn't exist in CMS", id));
			                Entity asset = result.getSingle();
			                
			                EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
			                Validate.isTrue((rackResult.getTotalNum() == 1),
			                        String.format("Rack '%s' doesn't exist in CMS", rackid));
			                
			                // Entity rack = rackResult.getSingle();
			                Assets.assetExtensions(r.getSource(), asset);                
			                String assetTag = asset.get("tag");
			                String fqdn = null;
			                String ipaddress = null;
			                String serverType = null;
			                String adminStatus = null;
			                String computeType = null;
			                boolean hasCapacity = false;
			                boolean hasVMs = false;
			                
			                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
			                    StateServer.SOURCE.DEFAULT);
			                Entity nodeServer = noderesult.getFirst();
			                if (nodeServer != null) {
			                    fqdn = nodeServer.get(StateConstants.FQDN);
			                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
			                    serverType = nodeServer.get(StateConstants.TYPE);
			                    adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
			                    if(StringUtils.isBlank(fqdn)){
			                    	fqdn = ipaddress;
			                    }
			                    Assets.fqdnExtensions(r.getSource(), nodeServer);
			                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
			                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
			                                StateServer.SOURCE.DEFAULT).getResult();
			                        if (virtualMachines != null && virtualMachines.size() <= 4) {
			                            hasCapacity = true;
			                        }
			                        if (virtualMachines != null && virtualMachines.size() > 0) {
			                        	hasVMs = true;
			                        }
			                    }
			                    computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
			                }
			                if (StringUtils.isBlank(computeType)) {
			                    computeType = asset.get(StateConstants.COMPUTETYPE);
			                }
			                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
			                
			                LCMState markStatus = null;			                
			                if (StringUtils.equals(job, "fixassetnochangevendor")){             		
			                	markStatus = LCMState.Repaired;
			                }
			                
			                JobsManager.getInstance().fixAsset(p, id, rackid, fqdn, 
			                        asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC), 
			                        asset.get(StateConstants.MANUFACTURER), 
			                        asset.get(StateConstants.ETHMAC),
			                        asset.get(StateConstants.BMC_IPADDRESS), 
			                        asset.get(StateConstants.CLASS_OF_SERVICE), 
			                        assetTag, ipaddress, 
			                        asset.get(StateConstants.RESERVED_RESOURCE),
			                        asset.get(StateConstants.ACCOUNT_LABEL),
			                        asset.get(StateConstants.ACCOUNT_ODB_ID),
			                        availabilityZone, hasVMs, hasCapacity, serverType, adminStatus,
			                        asset.get(StateConstants.SKU), computeType,
										asset.get(StateConstants.MODEL), markStatus, null, null, null, null, null, (StringUtils.containsIgnoreCase(job, "fixassetnochange")?"false":null), (StringUtils.equals(job, "firmwareupgrade")?"true":null), null, null,
										vendorValidationInitialPendingOn, vendorValidationTicketId);
							
							
							
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);							
							if (p.getStatus().getStatusCode() != PaasStatus.OK) {
								jobentity.set("result", p.getStatus().getMessage());
							} else if(StringUtils.equals(job, "fixassetnochangevendor")) {
								if(StringUtils.containsIgnoreCase(jobid, "|")) {
									jobentity.set("result","validation job kicked off successfully");
								}else {
									jobentity.set("result","validation job kicked off failed");
								}								
							}else {
								jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							}
							joblist.add(jobentity);
						}

					}else if(StringUtils.equals(job, "checkresultvendor")) {
						String res = "not found";
						String jid = null;
						try {
							JobsResult result = JobsManager.getInstance().jobs(id.trim(),
									SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 1, null,
									null, "FixAssetJob", null, true);
							if(result!=null && result.getTotalNum()==1) {
								JobStatus jobStatus = result.getResult().get(0);
								String msg = jobStatus.getStatusMessage();
								jid = jobStatus.getJobId().getId();
								if(StringUtils.isBlank(msg) || msg.equals("null")) {
									msg = "Executing";
								}
								res = "["+StringUtils.substringBefore(jobStatus.getCreated().toString(),".").replace("T", " ")+"] " + msg;								
							}
						}catch(Exception e) {
							res = e.getMessage();
						}
						Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);	
						jobentity.set("result", res);
						jobentity.set("jobid", jid);
						joblist.add(jobentity);
					
					}else if (StringUtils.equals(job, "healthyasset")) {
						EntityResponse p = new EntityResponse("healthyasset", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							
							EntityResult result = StateServer.getInstance().asset(rackid, id, 
			                    StateServer.SOURCE.DEFAULT);
			                Validate.isTrue((result.getTotalNum() == 1),
			                    String.format("Asset '%s' doesn't exist in CMS", id));
			                Entity asset = result.getSingle();
			                
			                EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
			                Validate.isTrue((rackResult.getTotalNum() == 1),
			                        String.format("Rack '%s' doesn't exist in CMS", id));
			                
			                // Entity rack = rackResult.getSingle();
			                Assets.assetExtensions(r.getSource(), asset);                
			                String assetTag = asset.get("tag");
			                String fqdn = null;
			                String ipaddress = null;
			                String serverType = null;
			                String adminStatus = null;
			                String computeType = null;
			                boolean hasCapacity = false;
			                boolean hasVMs = false;
			                
			                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(), 
			                    StateServer.SOURCE.DEFAULT);
			                Entity nodeServer = noderesult.getFirst();
			                if (nodeServer != null) {
			                    fqdn = nodeServer.get(StateConstants.FQDN);
			                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
			                    serverType = nodeServer.get(StateConstants.TYPE);
			                    adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
			                    if(StringUtils.isBlank(fqdn)){
			                    	fqdn = ipaddress;
			                    }
			                    Assets.fqdnExtensions(r.getSource(), nodeServer);
			                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
			                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(), 
			                                StateServer.SOURCE.DEFAULT).getResult();
			                        if (virtualMachines != null && virtualMachines.size() <= 4) {
			                            hasCapacity = true;
			                        }
			                        if (virtualMachines != null && virtualMachines.size() > 0) {
			                        	hasVMs = true;
			                        }
			                    }
			                    computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
			                }
			                if (StringUtils.isBlank(computeType)) {
			                    computeType = asset.get(StateConstants.COMPUTETYPE);
			                }
			                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
			                
			                JobsManager.getInstance().healthyasset(p, id, rackid, fqdn, 
			                        asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC), 
			                        asset.get(StateConstants.MANUFACTURER), 
			                        asset.get(StateConstants.ETHMAC),
			                        asset.get(StateConstants.BMC_IPADDRESS), 
			                        asset.get(StateConstants.CLASS_OF_SERVICE), 
			                        assetTag, ipaddress, 
			                        asset.get(StateConstants.RESERVED_RESOURCE),
			                        asset.get(StateConstants.ACCOUNT_LABEL),
			                        asset.get(StateConstants.ACCOUNT_ODB_ID),
			                        availabilityZone, hasCapacity, serverType, 
			                        asset.get(StateConstants.SKU), adminStatus, computeType,
			                        asset.get(StateConstants.MODEL), LCMState.Repaired);

							
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "flipstatushv")) {
						EntityResponse p = new EntityResponse("flipstatushv", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id,
									StateServer.SOURCE.DEFAULT);
							p.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS",
											id));
							Entity asset = result.getSingle();
							Entity nodeServer = null;
							String fqdn = "";
							String ip = "";
							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id,
									StateServer.SOURCE.DEFAULT);
							if (noderesult != null && noderesult.getTotalNum() == 1) {
								nodeServer = noderesult.getFirst();
								fqdn = nodeServer.get("fqdn");
								ip = nodeServer.get("ipaddress");
							}
							JobsManager.getInstance().changeStatus(p, id,
									rackid, fqdn,
									asset.get(StateConstants.CLASS_OF_SERVICE),
									ip, healthstatus, adminstatus, assetstatus, false,
									"Manual user change via Reparo bulk tool: " + reason);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid",PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}
						
					} else if (StringUtils.equals(job, "powercycle")) {
						EntityResponse p = new EntityResponse("powercycle", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)
								&& JobsManager.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
							r.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
							Entity asset = result.getSingle();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);
							if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
								jobentity.set("jobid", "Powercycle is not allowed for ISO reserved resource asset: "
										+ reservedResource + ". Job was not scheduled.");
							} else {
								EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
										StateServer.SOURCE.DEFAULT);
								String fqdn = "";
								String ipaddress = "";
								Entity nodeServer = noderesult.getFirst();
								if (nodeServer != null) {
									fqdn = nodeServer.get("fqdn");
									ipaddress = nodeServer.get("ipaddress");
									Validate.isTrue(!StringUtils.isBlank(fqdn), String.format(
											"Node Server for asset '%s' doesn't have a FQDN", id));
								}
								BMC bmc = new BMC(rackid, id,
										asset.get(StateConstants.MANUFACTURER),
										asset.get(StateConstants.MAC),
										asset.get(StateConstants.ETHMAC), null,
										asset.get(StateConstants.BMC_IPADDRESS), null);
								JobsManager.getInstance().powercycleAsset(p, id,
										rackid, asset.get(StateConstants.MAC),
										asset.get(StateConstants.MANUFACTURER),
										bmc.getLOMIP(), asset.get(StateConstants.CLASS_OF_SERVICE),
										fqdn, ipaddress, null, false, false);

								String jobid = p.getId();
								jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							}
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "poweroff")) {
						EntityResponse p = new EntityResponse("poweroff", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)
								&& JobsManager.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
							r.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
							Entity asset = result.getSingle();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);
							if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
								jobentity.set("jobid", "Poweroff is not allowed for ISO reserved resource asset: "
										+ reservedResource + ". Job was not scheduled.");
							} else {
								BMC bmc = new BMC(rackid, id,
										asset.get(StateConstants.MANUFACTURER),
										asset.get(StateConstants.MAC),
										asset.get(StateConstants.ETHMAC), null,
										asset.get(StateConstants.BMC_IPADDRESS), null);
								JobsManager.getInstance().poweroffAsset(p, id,
										rackid, asset.get(StateConstants.MAC),
										asset.get(StateConstants.MANUFACTURER),
										bmc.getLOMIP(),
										asset.get(StateConstants.CLASS_OF_SERVICE), false, false);

								String jobid = p.getId();
								jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							}
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "poweron")) {
						EntityResponse p = new EntityResponse("poweron", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)
								&& JobsManager.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
							r.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
							Entity asset = result.getSingle();
							BMC bmc = new BMC(rackid, id,
									asset.get(StateConstants.MANUFACTURER),
									asset.get(StateConstants.MAC),
									asset.get(StateConstants.ETHMAC), null,
									asset.get(StateConstants.BMC_IPADDRESS), null);
							JobsManager.getInstance().poweronAsset(p, id,
									rackid, asset.get(StateConstants.MAC),
									asset.get(StateConstants.MANUFACTURER),
									bmc.getLOMIP(),
									asset.get(StateConstants.CLASS_OF_SERVICE));

							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "reboothv")) {
						PaasResponse p = new PaasResponse("reboothv", id, uriInfo, headers, request);
						Entity nodeServer = null;
						String fqdn = "";
						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id,
								StateServer.SOURCE.DEFAULT);
						if (noderesult != null && noderesult.getTotalNum() == 1) {
							nodeServer = noderesult.getFirst();
							fqdn = nodeServer.get("fqdn");
						}
						
						EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
						Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
						r.setResult(result);
						Entity asset = result.getSingle();
						String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);
						if (StringUtils.endsWithIgnoreCase(reservedResource, "-ISO")) {
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "hypervisor", fqdn);
							jobentity.set("jobid", "Reboot server is not allowed for ISO reserved resource asset: "
									+ reservedResource + ". Job was not scheduled.");
							joblist.add(jobentity);
							continue;
						}
						
						BMC bmc = new BMC(rackid, id,
				                asset.get(StateConstants.MANUFACTURER), 
				                asset.get(StateConstants.MAC),
				                asset.get(StateConstants.ETHMAC),
				                null,
				                asset.get(StateConstants.BMC_IPADDRESS),
				                null);
				        JobsManager.getInstance().rebootAsset(p, id, rackid, 
				        		nodeServer.getName(), fqdn, StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer),
				                asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER), 
				                bmc.getLOMIP(), asset.get(StateConstants.CLASS_OF_SERVICE), null, false, false);
				        
				        String jobid = p.getId();
						Entity jobentity = new Entity(Entity.JOB_SERVICE, "hypervisor", fqdn);
						jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
						joblist.add(jobentity);

					} else if (StringUtils.equals(job, "fixnodelomrecursive")) {

						PaasResponse p = new PaasResponse("Jobid", null,
								uriInfo, headers, request);

						String rack = StateServer.getInstance().rackOnAsset(id);

						EntityResult result = StateServer.getInstance().asset(
								rack, id, StateServer.SOURCE.DEFAULT);
						Validate.isTrue((result.getTotalNum() == 1), String
								.format("Asset '%s' doesn't exist in CMS", id));
						r.setResult(result);
						Entity asset = result.getSingle();

						if (asset != null) {
							String mfg = asset.get(StateConstants.MANUFACTURER);
							String mac = asset.get(StateConstants.MAC);
							String ethmac = asset.get(StateConstants.ETHMAC);
							BMC lomDetails = new BMC(rackid, id, mfg, mac,
									ethmac, null, null, null);
							String dhcpIp = lomDetails.getLOMIP();

							Validate.notEmpty(dhcpIp,
									"DHCP IP not found for mac: " + mac);
							JobsManager.getInstance().fixFaultyLomRecursive(p,
									id, rackid, id, dhcpIp,
									asset.get(StateConstants.CLASS_OF_SERVICE),
									mfg, mac, ethmac);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id);
							jobentity.set("jobid",
									PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}

					} else if (StringUtils.equals(job, "markhealthy")) {
						EntityResponse p = new EntityResponse("markhealthy",
								id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p)) {
							EntityResult result = StateServer.getInstance()
									.asset(rackid, id,
											StateServer.SOURCE.DEFAULT);
							p.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1), String
									.format("Asset '%s' doesn't exist in CMS",
											id));
							Entity asset = result.getSingle();
							JobsManager.getInstance().changeStatus(p, id,
									rackid, null,
									asset.get(StateConstants.CLASS_OF_SERVICE),
									null, "Healthy", "", "", false,
									"Manual user change. " + reason);
							String jobid = p.getId();
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id);
							jobentity.set("jobid",
									PaasContext.getProperty("reparo.uri")
											+ "/reparo/jobs/details/" + jobid);
							joblist.add(jobentity);
						}
					} else if (StringUtils.equals(job, "canceljob")) {						
						if(Validator.isAsset(id)) {						
							JobsResult runningJobs = JobsManager.getInstance().jobs(id,
									SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 5, r.getUser(),
									null, null, null, null);	
							for (JobStatus jobStatus : runningJobs.getResult()) {
								String status = jobStatus.getExecutionStatus().toString();
								String jobid = jobStatus.getJobId().getId();
								if (("SUBMITTED".equalsIgnoreCase(status) || "SCHEDULED".equalsIgnoreCase(status) ||
							         "EXECUTING".equalsIgnoreCase(status) || "PAUSED".equalsIgnoreCase(status) || 
							         "RUNNING".equalsIgnoreCase(status)) && StringUtils.isNotBlank(jobid)) {
									JobsResponse r2 = new JobsResponse("jobCancel", jobid, uriInfo, headers, request);								
									JobsManager.getInstance().cancel(r2);										
									Entity jobentity = new Entity(Entity.JOB_SERVICE,
											"asset", id);
									jobentity.set("jobid",
											PaasContext.getProperty("reparo.uri")
													+ "/reparo/jobs/details/" + jobid);
									joblist.add(jobentity);																	
								}
							}
						}							
						
					} else if (StringUtils.equals(job, "offboardc3hypervisor")
							//|| StringUtils.equals(job, "faultyesxmigrate")
							|| StringUtils.equals(job, "disablec3hv")
							|| StringUtils.equals(job, "enablec3hv")) {
						EntityResponse p = new EntityResponse("offboardc3hypervisor", id, uriInfo, headers, request);
						if (StateServer.getInstance().isHealthy(p) && Validator.isAsset(id)) {
							EntityResult result = StateServer.getInstance().asset(rackid, id,
									StateServer.SOURCE.DEFAULT);
							p.setResult(result);
							Validate.isTrue((result.getTotalNum() == 1),
									String.format("Asset '%s' doesn't exist in CMS", id));
							Entity asset = result.getSingle();
							if (asset != null) {
								EntityResult noderesult = StateServer.getInstance()
										.nodeServerLogicalOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
								if (noderesult.getTotalNum() == 1) {
									Entity nodeServer = noderesult.getFirst();
									String fqdn = nodeServer.get("fqdn");
									String ipaddress = nodeServer.get("ipaddress");
									String serverType = nodeServer.get("type");
									boolean jobKicked = false;
									String message = "Cannot instantiate job. Only OpenStratus servers can be offboarded.";
									
									if (false /*StringUtils.equals(job, "faultyesxmigrate")*/) {
//										if ("Maintenance".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))
//												|| StringUtils.equalsIgnoreCase(r.getUser(), "_REPARO_ADMIN")
//												|| "Seedetail".equalsIgnoreCase(asset.get(StateConstants.HEALTHSTATUS))) {
//											String reservedresource = asset.get(StateConstants.RESERVED_RESOURCE);
//											JobsManager.getInstance().faultyesxmigrate(p, id, rackid,
//													asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
//													serverType, true, true, reservedresource, false,
//													asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC),
//													asset.get(StateConstants.MANUFACTURER),
//													asset.get(StateConstants.BMC_IPADDRESS),
//													nodeServer.get(StateConstants.COMPUTETYPE), true, false);
//											jobKicked = true;
//										} else {
//											message = "Asset has to be in Maintenance or Seedetail to run Migration job";
//										}
									} else {
										if (DomainConfigManager.getInstance().isDomain(DOMAIN.C3HV, id)) {
											if (StringUtils.equals(job, "offboardc3hypervisor")) {
												/*
												JobsManager.getInstance().offboardC3Hypervisor(p, id, rackid,
														asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
														serverType, null);
												jobKicked = true;*/
											} else if (StringUtils.equals(job, "disablec3hv")) {
												Validate.notEmpty(offboard, "The offboard option may not be empty");
												String status = null;
												String offboardCode = null;
												if (StringUtils.equals(offboard, "offboard allowed")) {
													offboardCode = PaasContext.getProperty("phantom.offboard.true");
												} else {
													offboardCode = PaasContext.getProperty("phantom.offboard.false");
													Validate.notEmpty(ticketid, "CR ticket may not be empty");
												}
												if (!StringUtils.isBlank(ticketid)) {
													Validate.isTrue(Validator.isChangeRequest(ticketid),
															"The ticket entered is not a valid Change Request ticket");
													status = TraceAndSnowService.getService().getCHGTicketStatus(ticketid);
													if (!(StringUtils.equals(status, "Approved/Scheduled")
															|| StringUtils.equals(status, "ReadyToStart")
															|| StringUtils.equals(status, "InProgress")
															|| StringUtils.containsIgnoreCase(status, "Schedule")
															|| StringUtils.containsIgnoreCase(status, "Implement"))) {
														r.getStatus().setStatusCode(PaasStatus.ERROR);
														r.getStatus().setMessage(
																"The ticket entered is not in APPROVED state. Hence Disable HV action is not allowed.");
														return r.finish(output, callback, targetUrl);
													}
												}
												/*
												JobsManager.getInstance().disableC3Hypervisor(p, id, rackid,
														asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
														serverType, reason, ticketid, offboardCode, true);*/
												jobKicked = true;
											} else if (StringUtils.equals(job, "enablec3hv")) {
												/*
												JobsManager.getInstance().enableC3Hypervisor(p, id, rackid,
														asset.get(StateConstants.CLASS_OF_SERVICE), id, fqdn, ipaddress,
														serverType, reason);
												jobKicked = true;*/
											}
										}
									}

									if (jobKicked) {
										String jobid = p.getId();
										Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
										jobentity.set("jobid", PaasContext.getProperty("reparo.uri")
												+ "/reparo/jobs/details/" + jobid);
										joblist.add(jobentity);
									} else {
										Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
										jobentity.set("jobid", message);
										joblist.add(jobentity);
									}
								} else {
									Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
									jobentity.set("jobid",
											"Cannot instantiate job. Node server cannot be found for " + id);
									joblist.add(jobentity);
								}
							}
						}
						if (!Validator.isAsset(id)) {
							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
							jobentity.set("jobid", "Cannot find " + id);
							joblist.add(jobentity);
						}
					}
				}

				EntityResult entityresult = new EntityResult();
				entityresult.setResult(joblist);
				r.setResult(entityresult);
				r.getStatus().setStatusCode(PaasStatus.OK);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not kick off " + job
					+ "on the assets entered: " + uriInfo.getPath());
			return r.finish(output, callback,
					targetUrl, e);
		}

		return r.finish(output, callback,
				targetUrl);
	}
	
	
	
//	@POST
//	@Path("executejobinbulk2")
//	@Produces(MediaType.APPLICATION_JSON)
//	@Consumes(MediaType.APPLICATION_JSON)
//	public Response executeJobInBulk2(String input,
//			@QueryParam("output") String output,
//			@QueryParam("callback") String callback,
//			@Context HttpHeaders headers,
//			@Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//
//		ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
//        String job = null;
//        if(inputs.has("job")) {
//        	job = inputs.get("job").asText();
//        }
//        String type = null;
//        if(inputs.has("type")) {
//        	type = inputs.get("type").asText();
//        }
//        String window = null;
//        if(inputs.has("window")) {
//        	window = inputs.get("window").asText();
//        }
//        String owner = null;
//        if(inputs.has("owner")) {
//        	owner = inputs.get("owner").asText();
//        }
//        String reservedresource = null;
//        if(inputs.has("reservedresource")) {
//        	reservedresource = inputs.get("reservedresource").asText();
//        }
//        String reason = null;
//        if(inputs.has("reason")) {
//        	reason = inputs.get("reason").asText();
//        }
//        String healthstatus = null;
//        if(inputs.has("healthstatus")) {
//        	healthstatus = inputs.get("healthstatus").asText();
//        }
//        String adminstatus = null;
//        if(inputs.has("adminstatus")) {
//        	adminstatus = inputs.get("adminstatus").asText();
//        }
//        String assetstatus = null;
//        if(inputs.has("assetstatus")) {
//        	assetstatus = inputs.get("assetstatus").asText();
//        }
//        String AssetIDs = null;
//        if(inputs.has("AssetIDs")) {
//        	AssetIDs = inputs.get("AssetIDs").asText();
//        }
//
//		EntityResponse r = new EntityResponse("executeJobInBulk", job, uriInfo,
//				headers, request);
//		String targetUrl = "/dashboard/tools/executejobinbulk.jsp";
//		if(StringUtils.equalsIgnoreCase(type, "lomstatus")) {
//			targetUrl = "/dashboard/tools/lomstatus.jsp";
//		}
//		try {
//			Validate.notEmpty(AssetIDs, "AssetIDs may not be empty");
//			Validate.notEmpty(job, "Job may not be empty");
//
//			//is CORE
//			if(StringUtils.equalsIgnoreCase(job,"flipstatushv")||
//					StringUtils.equalsIgnoreCase(job,"reboothv")||
//					StringUtils.equalsIgnoreCase(job,"updateharvest")||
//					StringUtils.equalsIgnoreCase(job,"sethealth")||
//					StringUtils.equalsIgnoreCase(job,"setmanagedby")||
//					StringUtils.equalsIgnoreCase(job,"setreservedresource")||
//					StringUtils.equalsIgnoreCase(job,"powerreading")){
//				if (!r.hasPermission(request, false)) {
//					return r.finish(output, callback,
//							targetUrl);
//				}
//			}else if(StringUtils.equalsIgnoreCase(job,"deregisterironic")||
//					StringUtils.equalsIgnoreCase(job,"disablec3hv")||
//					StringUtils.equalsIgnoreCase(job,"pxeboot") ||
//					StringUtils.equalsIgnoreCase(job,"enablec3hv")||
//					StringUtils.equalsIgnoreCase(job,"firmwareupgrade")||
//					StringUtils.equalsIgnoreCase(job,"fixnodelomrecursive")||
//					StringUtils.equalsIgnoreCase(job,"offboardc3hypervisor")||
//					StringUtils.equalsIgnoreCase(job,"unbootstrap")||
//					StringUtils.equalsIgnoreCase(job,"powercycle")||
//					StringUtils.equalsIgnoreCase(job,"poweroff") ||
//					StringUtils.equalsIgnoreCase(job,"hwvalidate") ||
//					StringUtils.equalsIgnoreCase(job,"hwvalidateext") ||
//					StringUtils.equalsIgnoreCase(job,"fixasset") ||
//					StringUtils.equalsIgnoreCase(job,"healthyasset") ||
//					StringUtils.equalsIgnoreCase(job,"tessexitmaintenance") ||
//					StringUtils.equalsIgnoreCase(job,"tesssetmaintenance") ||
//					StringUtils.equalsIgnoreCase(job,"tessuncordon") ||
//					StringUtils.equalsIgnoreCase(job,"tesscordon") ||
//					StringUtils.equalsIgnoreCase(job,"canceljob") ||
//					StringUtils.equalsIgnoreCase(job,"poweron")){
//				if (!r.hasPermission(request, true)) {
//					return r.finish(output, callback,
//							targetUrl);
//				}
//			}else if(StringUtils.equalsIgnoreCase(job,"markhealthy")||
//					StringUtils.equalsIgnoreCase(job,"resetesx") /*||
//					StringUtils.equalsIgnoreCase(job,"faultyesxmigrate")*/){
//				if (!r.hasPermission(request, false, false)) {
//					return r.finish(output, callback,
//							targetUrl);
//				}
//			}
//
//			List<Entity> joblist = new ArrayList<Entity>();
//			if (!((StringUtils.equals(job, "registerasset"))
//					|| (StringUtils.equals(job, "updateharvest"))
//					|| (StringUtils.equals(job, "deregisterironic"))
//					|| (StringUtils.equals(job, "firmwareupgrade"))
//					|| (StringUtils.equals(job, "fixnodelomrecursive"))
//					|| (StringUtils.equals(job, "flipstatushv"))
//					|| (StringUtils.equals(job, "poweroff"))
//					|| (StringUtils.equals(job, "poweron"))
//					|| (StringUtils.equals(job, "powercycle"))
//					|| (StringUtils.equals(job, "pxeboot"))
//					|| (StringUtils.equals(job, "fixasset"))
//					|| (StringUtils.equals(job, "healthyasset"))
//					|| (StringUtils.equals(job, "powerreading"))
//					|| (StringUtils.equals(job, "reboothv"))
//					|| (StringUtils.equals(job, "resetesx"))
//					//|| (StringUtils.equals(job, "faultyesxmigrate"))
//					|| (StringUtils.equals(job, "markhealthy"))
//					|| (StringUtils.equals(job, "offboardc3hypervisor"))
//					|| (StringUtils.equals(job, "deletecompute"))
//					|| (StringUtils.equals(job, "hwvalidate"))
//					|| (StringUtils.equals(job, "hwvalidateext"))
//					|| (StringUtils.equals(job, "disablec3hv"))
//					|| (StringUtils.equals(job, "sethealth"))
//					|| (StringUtils.equals(job, "setmanagedby"))
//					|| (StringUtils.equals(job, "setreservedresource"))
//					|| (StringUtils.equals(job, "createcomputetest"))
//					|| (StringUtils.equals(job, "unbootstrap"))
//					|| (StringUtils.equals(job, "tessexitmaintenance"))
//					|| (StringUtils.equals(job, "tesssetmaintenance"))
//					|| (StringUtils.equals(job, "tessuncordon"))
//					|| (StringUtils.equals(job, "tesscordon"))
//					|| (StringUtils.equals(job, "canceljob"))
//					|| (StringUtils.equals(job, "enablec3hv")))) {
//				r.getStatus().setMessage(
//						"The selected job service is not provided by Reparo.");
//				r.getStatus().setStatusCode(PaasStatus.ERROR);
//			}else if(StringUtils.equalsIgnoreCase(job,"powerreading")){
//				List<String> assetList = new ArrayList<>();
//				for(String assetId : AssetIDs.split("[\\s,]+")){
//					Entity jobentity = new Entity(Entity.JOB_SERVICE,
//							"asset", assetId);
//					if(!Validator.isAsset(assetId)){
//						jobentity.set("jobid", "Cannot find " + assetId);
//						joblist.add(jobentity);
//						continue;
//					}else{
//						if(!MongoAssetOperationCandidateDao.getInstance().isPowerReadingCandidate(assetId)){
//							assetList.add(assetId);
//						}
//						jobentity.set("jobid", "Asset is ready for next power reading sharkjob " + assetId);
//						joblist.add(jobentity);
//					}
//				}
//				MongoAssetOperationCandidateDao.getInstance().addToPowerReadingSharkAssetList(assetList);
//				EntityResult entityresult = new EntityResult();
//				entityresult.setResult(joblist);
//				r.setResult(entityresult);
//				r.getStatus().setStatusCode(PaasStatus.OK);
//			}else {
//				for (String id : AssetIDs.split("[\\s,]+")) {
//					id = id.trim();
//					if (!((StringUtils.equals(job, "offboardc3hypervisor")) ||
//							(StringUtils.equals(job, "reboothv")))) {
//						Validate.isTrue(Validator.isAsset(id),
//								"This is not a valid asset: " + id);
//					} else {
//						if (Validator.isFQDN(id)) {
//							EntityResult result = IndexManager.getInstance()
//									.find(IndexManager.getInstance()
//											.getMaster(), "server:" + id, 1,
//											false);
//							if (result.getTotalNum() == 1) {
//								Entity nodeserver = result.getSingle();
//								id = nodeserver.get(StateConstants.ASSETID);
//							}
//						}
//					}
//
//					String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
//					if (StringUtils.equals(job, "tessexitmaintenance")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(id, 0);
//							PerformResponse resp = setMWRequest.perform();
//							if (resp.getStatus()) {
//								jobentity.set("jobid", "Removed tess-proactive-maintenance annotation");
//							} else {
//								jobentity.set("jobid", "Failed to remove tess-proactive-maintenance annotation, response: " + resp.getResult());
//							}
//
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to remove tess-proactive-maintenance annotation, "+e.getMessage());
//						}
//						joblist.add(jobentity);
//						Thread.sleep(1000);
//					}else if (StringUtils.equals(job, "tesssetmaintenance")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							int duration = Integer.parseInt(window);
//							TessSetMaintenanceWindowRequest setMWRequest = new TessSetMaintenanceWindowRequest(id, duration*60);
//							PerformResponse resp = setMWRequest.perform();
//							if (resp.getStatus()) {
//								jobentity.set("jobid", "Set tess-proactive-maintenance annotation with duration="+duration+" hours");
//							} else {
//								jobentity.set("jobid", "Failed to set tess-proactive-maintenance annotation, response: " + resp.getResult());
//							}
//
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to set tess-proactive-maintenance annotation, "+e.getMessage());
//						}
//						joblist.add(jobentity);
//						Thread.sleep(1000);
//					} else if (StringUtils.equals(job, "tessuncordon")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							TessSetCordonRequest req = new TessSetCordonRequest(id, null);
//							PerformResponse resp = req.perform();
//							if (resp.getStatus()) {
//								jobentity.set("jobid", "Succeed uncordon the node");
//							} else {
//								jobentity.set("jobid", "Failed to uncordon the node, response: " + resp.getResult());
//							}
//
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to uncordon the node, "+e.getMessage());
//						}
//						joblist.add(jobentity);
//						Thread.sleep(1000);
//					} else if (StringUtils.equals(job, "tesscordon")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							TessSetCordonRequest req = new TessSetCordonRequest(id, reason);
//							PerformResponse resp = req.perform();
//							if (resp.getStatus()) {
//								jobentity.set("jobid", "Succeed cordon the node");
//							} else {
//								jobentity.set("jobid", "Failed to cordon the node, response: " + resp.getResult());
//							}
//
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to cordon the node, "+e.getMessage());
//						}
//						joblist.add(jobentity);
//						Thread.sleep(1000);
//					} else if (StringUtils.equals(job, "sethealth")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							if(reason!=null && reason.toLowerCase().startsWith("dct:")){
//								reason = "{\"errorCode\":99999,\"exceptionDesc\":\""+reason.substring(4)+"\",\"faultCode\":\"HARDWARE\",\"owner\":\"dct\"}";
//							}
//							StateUpdate.setHealth(id, reason, r.getUser(), "health automation change");
//							jobentity.set("jobid", "Done. Set health value to "+reason);
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to set health value to "+reason+". "+e.getMessage());
//						}
//						joblist.add(jobentity);
//					} else if (StringUtils.equals(job, "setmanagedby")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							StateUpdate.setAssetServerManagedBy(id.toUpperCase(), owner, r.getUser(), reason);
//							jobentity.set("jobid", "Done. Set managedby value to "+owner);
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to set managedby value to "+owner+". "+e.getMessage());
//						}
//						joblist.add(jobentity);
//					} else if (StringUtils.equals(job, "setreservedresource")) {
//						Entity jobentity = new Entity(
//								Entity.JOB_SERVICE, "asset", id);
//						try{
//							StateUpdate.addOrUpdateReservedResource(Arrays.asList(id), reservedresource, r.getUser());
//							jobentity.set("jobid", "Done. Set RR value to "+owner);
//						}catch(Exception e){
//							jobentity.set("jobid", "Failed to set RR value to "+owner+". "+e.getMessage());
//						}
//						joblist.add(jobentity);
//					} else if (StringUtils.equals(job, "registerasset")) {
//						PaasResponse p = new PaasResponse("Jobid", null,
//								uriInfo, headers, request);
//						JobsManager
//								.getInstance()
//								.registerAsset(
//										p,
//										rackid,
//										id,
//										null,
//										PaasContext
//												.getProperty("ResourceCapability.Production.description"),
//										null, false,false,false);
//						String jobid = p.getId();
//						Entity jobentity = new Entity(Entity.JOB_SERVICE,
//								"asset", id);
//						jobentity.set("jobid",
//								PaasContext.getProperty("reparo.uri")
//										+ "/reparo/jobs/details/" + jobid);
//						joblist.add(jobentity);
//
//					}else if (StringUtils.equals(job, "unbootstrap")) {
//						PaasResponse p = new PaasResponse("Jobid", null,
//								uriInfo, headers, request);
//						JobsManager
//								.getInstance()
//								.unbootstrap(p, rackid, id, false,
//										null, false, reason);
//						String jobid = p.getId();
//						Entity jobentity = new Entity(Entity.JOB_SERVICE,
//								"asset", id);
//						jobentity.set("jobid",
//								PaasContext.getProperty("reparo.uri")
//										+ "/reparo/jobs/details/" + jobid);
//						joblist.add(jobentity);
//
//					}else if (StringUtils.equals(job, "createcomputetest")) {
//						PaasResponse p = new PaasResponse("Jobid", null,
//								uriInfo, headers, request);
//						JobsManager
//								.getInstance()
//								.provisiontest(r, rackid, id, null);
//						String jobid = p.getId();
//						Entity jobentity = new Entity(Entity.JOB_SERVICE,
//								"asset", id);
//						jobentity.set("jobid",
//								PaasContext.getProperty("reparo.uri")
//										+ "/reparo/jobs/details/" + jobid);
//						joblist.add(jobentity);
//
//					}else if (StringUtils.equals(job, "deletecompute")) {
//						EntityResponse p = new EntityResponse("deletecompute", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
//							p.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
//							Entity asset = result.getSingle();
//							Assets.assetExtensions(r.getSource(), asset);
//							Entity nodeServer = null;
//							String fqdn = "";
//							String ip = "";
//							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id, StateServer.SOURCE.DEFAULT);
//							if (noderesult != null && noderesult.getTotalNum() == 1) {
//								nodeServer = noderesult.getFirst();
//								fqdn = nodeServer.get("fqdn");
//								ip = nodeServer.get("ipaddress");
//							}
//							JobsManager.getInstance().deletecompute(p, id, rackid, ip,
//									fqdn, asset.get(StateConstants.COMPUTETYPE),
//									asset.get(StateConstants.MODEL), false, false,
//									null, null, null, reason, false, true, null);
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "deregisterironic")) {
//						EntityResponse p = new EntityResponse("deregisterironic", id, uriInfo, headers, request);
//						String az = IronMan.getInstance().guessRegion(id);
//						Validate.notEmpty(az, String.format("Couldn't determine C3 AZ for asset %s", id));
//						JobsManager.getInstance().deIronic(p, rackid, id, az);
//						String jobid = p.getId();
//						Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//						jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//						joblist.add(jobentity);
//
//					} else if (StringUtils.equals(job, "hwvalidate")) {
//						EntityResponse p = new EntityResponse("hwvalidate", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//							JobsManager.getInstance().hwvalidation(p, id, PaasContext.getProperty("reparo.hwvalidation.type", "INTEGRATION"), true, false, true, false, "false", null, null);
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "hwvalidateext")) {
//						EntityResponse p = new EntityResponse("hwvalidate", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//							JobsManager.getInstance().hwvalidation(p, id, PaasContext.getProperty("reparo.hwvalidation.type", "INTEGRATION"), true, false, true, true, "false", null, null);
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "pxeboot")) {
//						EntityResponse p = new EntityResponse("pxeboot", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance().asset(rackid, id,
//			                    StateServer.SOURCE.DEFAULT);
//			                Validate.isTrue((result.getTotalNum() == 1),
//			                        String.format("Asset '%s' doesn't exist in CMS", id));
//			                Entity asset = result.getSingle();
//			                JobsManager.getInstance().pxeboot(p, id, rackid, asset.get(StateConstants.SERIAL),
//			                    asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
//			                    asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.CLASS_OF_SERVICE), false);
//
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "fixasset") || StringUtils.equals(job, "firmwareupgrade")) {
//						EntityResponse p = new EntityResponse("fixasset", id, uriInfo, headers, request);
//						if(StringUtils.equals(job, "fixasset")) {
//							p.setUser("_REPARO_ADMIN");
//						}
//						if (StateServer.getInstance().isHealthy(p)) {
//
//							EntityResult result = StateServer.getInstance().asset(rackid, id,
//			                    StateServer.SOURCE.DEFAULT);
//			                Validate.isTrue((result.getTotalNum() == 1),
//			                    String.format("Asset '%s' doesn't exist in CMS", id));
//			                Entity asset = result.getSingle();
//
//			                EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
//			                Validate.isTrue((rackResult.getTotalNum() == 1),
//			                        String.format("Rack '%s' doesn't exist in CMS", id));
//
//			                // Entity rack = rackResult.getSingle();
//			                Assets.assetExtensions(r.getSource(), asset);
//			                String assetTag = asset.get("tag");
//			                String fqdn = null;
//			                String ipaddress = null;
//			                String serverType = null;
//			                String adminStatus = null;
//			                String computeType = null;
//			                boolean hasCapacity = false;
//			                boolean hasVMs = false;
//
//			                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
//			                    StateServer.SOURCE.DEFAULT);
//			                Entity nodeServer = noderesult.getFirst();
//			                if (nodeServer != null) {
//			                    fqdn = nodeServer.get(StateConstants.FQDN);
//			                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
//			                    serverType = nodeServer.get(StateConstants.TYPE);
//			                    adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
//			                    if(StringUtils.isBlank(fqdn)){
//			                    	fqdn = ipaddress;
//			                    }
//			                    Assets.fqdnExtensions(r.getSource(), nodeServer);
//			                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
//			                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(),
//			                                StateServer.SOURCE.DEFAULT).getResult();
//			                        if (virtualMachines != null && virtualMachines.size() <= 4) {
//			                            hasCapacity = true;
//			                        }
//			                        if (virtualMachines != null && virtualMachines.size() > 0) {
//			                        	hasVMs = true;
//			                        }
//			                    }
//			                    computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
//			                }
//			                if (StringUtils.isBlank(computeType)) {
//			                    computeType = asset.get(StateConstants.COMPUTETYPE);
//			                }
//			                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
//
//			                JobsManager.getInstance().fixAsset(p, id, rackid, fqdn,
//			                        asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC),
//			                        asset.get(StateConstants.MANUFACTURER),
//			                        asset.get(StateConstants.ETHMAC),
//			                        asset.get(StateConstants.BMC_IPADDRESS),
//			                        asset.get(StateConstants.CLASS_OF_SERVICE),
//			                        assetTag, ipaddress,
//			                        asset.get(StateConstants.RESERVED_RESOURCE),
//			                        asset.get(StateConstants.ACCOUNT_LABEL),
//			                        asset.get(StateConstants.ACCOUNT_ODB_ID),
//			                        availabilityZone, hasVMs, hasCapacity, serverType, adminStatus,
//			                        asset.get(StateConstants.SKU), computeType,
//			                        asset.get(StateConstants.MODEL), null, null, null, null, null, null, null, (StringUtils.equals(job, "firmwareupgrade")?"true":null), null, null);
//
//
//
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					}else if (StringUtils.equals(job, "healthyasset")) {
//						EntityResponse p = new EntityResponse("healthyasset", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//
//							EntityResult result = StateServer.getInstance().asset(rackid, id,
//			                    StateServer.SOURCE.DEFAULT);
//			                Validate.isTrue((result.getTotalNum() == 1),
//			                    String.format("Asset '%s' doesn't exist in CMS", id));
//			                Entity asset = result.getSingle();
//
//			                EntityResult rackResult = StateServer.getInstance().rack(rackid, false, SOURCE.DEFAULT);
//			                Validate.isTrue((rackResult.getTotalNum() == 1),
//			                        String.format("Rack '%s' doesn't exist in CMS", id));
//
//			                // Entity rack = rackResult.getSingle();
//			                Assets.assetExtensions(r.getSource(), asset);
//			                String assetTag = asset.get("tag");
//			                String fqdn = null;
//			                String ipaddress = null;
//			                String serverType = null;
//			                String adminStatus = null;
//			                String computeType = null;
//			                boolean hasCapacity = false;
//			                boolean hasVMs = false;
//
//			                EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
//			                    StateServer.SOURCE.DEFAULT);
//			                Entity nodeServer = noderesult.getFirst();
//			                if (nodeServer != null) {
//			                    fqdn = nodeServer.get(StateConstants.FQDN);
//			                    ipaddress = nodeServer.get(StateConstants.IPADDRESS);
//			                    serverType = nodeServer.get(StateConstants.TYPE);
//			                    adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
//			                    if(StringUtils.isBlank(fqdn)){
//			                    	fqdn = ipaddress;
//			                    }
//			                    Assets.fqdnExtensions(r.getSource(), nodeServer);
//			                    if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer)) {
//			                        List<Entity> virtualMachines = StateServer.getInstance().virtualMachinesOnServer(nodeServer.getName(),
//			                                StateServer.SOURCE.DEFAULT).getResult();
//			                        if (virtualMachines != null && virtualMachines.size() <= 4) {
//			                            hasCapacity = true;
//			                        }
//			                        if (virtualMachines != null && virtualMachines.size() > 0) {
//			                        	hasVMs = true;
//			                        }
//			                    }
//			                    computeType =  nodeServer.get(StateConstants.COMPUTETYPE);
//			                }
//			                if (StringUtils.isBlank(computeType)) {
//			                    computeType = asset.get(StateConstants.COMPUTETYPE);
//			                }
//			                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
//
//			                JobsManager.getInstance().healthyasset(p, id, rackid, fqdn,
//			                        asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC),
//			                        asset.get(StateConstants.MANUFACTURER),
//			                        asset.get(StateConstants.ETHMAC),
//			                        asset.get(StateConstants.BMC_IPADDRESS),
//			                        asset.get(StateConstants.CLASS_OF_SERVICE),
//			                        assetTag, ipaddress,
//			                        asset.get(StateConstants.RESERVED_RESOURCE),
//			                        asset.get(StateConstants.ACCOUNT_LABEL),
//			                        asset.get(StateConstants.ACCOUNT_ODB_ID),
//			                        availabilityZone, hasCapacity, serverType,
//			                        asset.get(StateConstants.SKU), adminStatus, computeType,
//			                        asset.get(StateConstants.MODEL), LCMState.Repaired);
//
//
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "flipstatushv")) {
//						EntityResponse p = new EntityResponse("flipstatushv", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance().asset(rackid, id,
//									StateServer.SOURCE.DEFAULT);
//							p.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS",
//											id));
//							Entity asset = result.getSingle();
//							Entity nodeServer = null;
//							String fqdn = "";
//							String ip = "";
//							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id,
//									StateServer.SOURCE.DEFAULT);
//							if (noderesult != null && noderesult.getTotalNum() == 1) {
//								nodeServer = noderesult.getFirst();
//								fqdn = nodeServer.get("fqdn");
//								ip = nodeServer.get("ipaddress");
//							}
//							JobsManager.getInstance().changeStatus(p, id,
//									rackid, fqdn,
//									asset.get(StateConstants.CLASS_OF_SERVICE),
//									ip, healthstatus, adminstatus, assetstatus, false,
//									"Manual user change via Reparo bulk tool: " + reason);
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid",PaasContext.getProperty("reparo.uri")
//											+ "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "powercycle")) {
//						EntityResponse p = new EntityResponse("powercycle", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)
//								&& JobsManager.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
//							r.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
//							Entity asset = result.getSingle();
//							EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(asset.getName(),
//											StateServer.SOURCE.DEFAULT);
//							String fqdn = "";
//							String ipaddress = "";
//							Entity nodeServer = noderesult.getFirst();
//							if (nodeServer != null) {
//								fqdn = nodeServer.get("fqdn");
//								ipaddress = nodeServer.get("ipaddress");
//								Validate.isTrue(!StringUtils.isBlank(fqdn), String.format(
//												"Node Server for asset '%s' doesn't have a FQDN", id));
//							}
//							BMC bmc = new BMC(rackid, id,
//									asset.get(StateConstants.MANUFACTURER),
//									asset.get(StateConstants.MAC),
//									asset.get(StateConstants.ETHMAC), null,
//									asset.get(StateConstants.BMC_IPADDRESS), null);
//							JobsManager.getInstance().powercycleAsset(p, id,
//									rackid, asset.get(StateConstants.MAC),
//									asset.get(StateConstants.MANUFACTURER),
//									bmc.getLOMIP(), asset.get(StateConstants.CLASS_OF_SERVICE),
//									fqdn, ipaddress, null, false, false);
//
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "poweroff")) {
//						EntityResponse p = new EntityResponse("poweroff", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)
//								&& JobsManager.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
//							r.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
//							Entity asset = result.getSingle();
//							BMC bmc = new BMC(rackid, id,
//									asset.get(StateConstants.MANUFACTURER),
//									asset.get(StateConstants.MAC),
//									asset.get(StateConstants.ETHMAC), null,
//									asset.get(StateConstants.BMC_IPADDRESS), null);
//							JobsManager.getInstance().poweroffAsset(p, id,
//									rackid, asset.get(StateConstants.MAC),
//									asset.get(StateConstants.MANUFACTURER),
//									bmc.getLOMIP(),
//									asset.get(StateConstants.CLASS_OF_SERVICE), false, false);
//
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "poweron")) {
//						EntityResponse p = new EntityResponse("poweron", id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)
//								&& JobsManager.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
//							r.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
//							Entity asset = result.getSingle();
//							BMC bmc = new BMC(rackid, id,
//									asset.get(StateConstants.MANUFACTURER),
//									asset.get(StateConstants.MAC),
//									asset.get(StateConstants.ETHMAC), null,
//									asset.get(StateConstants.BMC_IPADDRESS), null);
//							JobsManager.getInstance().poweronAsset(p, id,
//									rackid, asset.get(StateConstants.MAC),
//									asset.get(StateConstants.MANUFACTURER),
//									bmc.getLOMIP(),
//									asset.get(StateConstants.CLASS_OF_SERVICE));
//
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE, "asset", id);
//							jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "reboothv")) {
//						PaasResponse p = new PaasResponse("reboothv", id, uriInfo, headers, request);
//						Entity nodeServer = null;
//						String fqdn = "";
//						EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id,
//								StateServer.SOURCE.DEFAULT);
//						if (noderesult != null && noderesult.getTotalNum() == 1) {
//							nodeServer = noderesult.getFirst();
//							fqdn = nodeServer.get("fqdn");
//						}
//
//						EntityResult result = StateServer.getInstance().asset(rackid, id, StateServer.SOURCE.DEFAULT);
//						Validate.isTrue((result.getTotalNum() == 1), String.format("Asset '%s' doesn't exist in CMS", id));
//						r.setResult(result);
//						Entity asset = result.getSingle();
//
//						BMC bmc = new BMC(rackid, id,
//				                asset.get(StateConstants.MANUFACTURER),
//				                asset.get(StateConstants.MAC),
//				                asset.get(StateConstants.ETHMAC),
//				                null,
//				                asset.get(StateConstants.BMC_IPADDRESS),
//				                null);
//				        JobsManager.getInstance().rebootAsset(p, id, rackid,
//				        		nodeServer.getName(), fqdn, StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(nodeServer),
//				                asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER),
//				                bmc.getLOMIP(), asset.get(StateConstants.CLASS_OF_SERVICE), null, false, false);
//
//				        String jobid = p.getId();
//						Entity jobentity = new Entity(Entity.JOB_SERVICE, "hypervisor", fqdn);
//						jobentity.set("jobid", PaasContext.getProperty("reparo.uri") + "/reparo/jobs/details/" + jobid);
//						joblist.add(jobentity);
//
//					} else if (StringUtils.equals(job, "fixnodelomrecursive")) {
//
//						PaasResponse p = new PaasResponse("Jobid", null,
//								uriInfo, headers, request);
//
//						String rack = StateServer.getInstance().rackOnAsset(id);
//
//						EntityResult result = StateServer.getInstance().asset(
//								rack, id, StateServer.SOURCE.DEFAULT);
//						Validate.isTrue((result.getTotalNum() == 1), String
//								.format("Asset '%s' doesn't exist in CMS", id));
//						r.setResult(result);
//						Entity asset = result.getSingle();
//
//						if (asset != null) {
//							String mfg = asset.get(StateConstants.MANUFACTURER);
//							String mac = asset.get(StateConstants.MAC);
//							String ethmac = asset.get(StateConstants.ETHMAC);
//							BMC lomDetails = new BMC(rackid, id, mfg, mac,
//									ethmac, null, null, null);
//							String dhcpIp = lomDetails.getLOMIP();
//
//							Validate.notEmpty(dhcpIp,
//									"DHCP IP not found for mac: " + mac);
//							JobsManager.getInstance().fixFaultyLomRecursive(p,
//									id, rackid, id, dhcpIp,
//									asset.get(StateConstants.CLASS_OF_SERVICE),
//									mfg, mac, ethmac);
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE,
//									"asset", id);
//							jobentity.set("jobid",
//									PaasContext.getProperty("reparo.uri")
//											+ "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//
//					} else if (StringUtils.equals(job, "resetesx")) {
//						EntityResponse p = new EntityResponse("resetesx", id,
//								uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)
//								&& JobsManager.getInstance().isHealthy(p)) {
//
//							EntityResult result = StateServer.getInstance()
//									.asset(rackid, id,
//											StateServer.SOURCE.DEFAULT);
//							p.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String
//									.format("Asset '%s' doesn't exist in CMS",
//											id));
//							Entity asset = result.getSingle();
//							boolean jobKicked = false;
//							EntityResult nodeserver = StateServer.getInstance()
//									.nodeServerLogicalOnAsset(id,
//											SOURCE.DEFAULT);
//							if (nodeserver != null
//									&& nodeserver.getTotalNum() == 1) {
//								String computeip = nodeserver.getSingle().get(
//										"ipaddress");
//								JobsManager
//										.getInstance()
//										.resetesx(
//												p,
//												id,
//												rackid,
//												computeip,
//												asset.get(StateConstants.SERIAL),
//												asset.get(StateConstants.MAC),
//												asset.get(StateConstants.MANUFACTURER),
//												asset.get(StateConstants.BMC_IPADDRESS),
//												asset.get(StateConstants.CLASS_OF_SERVICE));
//								jobKicked = true;
//							}
//							if (jobKicked) {
//								String jobid = p.getId();
//								Entity jobentity = new Entity(
//										Entity.JOB_SERVICE, "asset", id);
//								jobentity.set("jobid",
//										PaasContext.getProperty("reparo.uri")
//												+ "/reparo/jobs/details/"
//												+ jobid);
//								joblist.add(jobentity);
//							} else {
//								Entity jobentity = new Entity(
//										Entity.JOB_SERVICE, "asset", id);
//								jobentity
//										.set("jobid",
//												"No nodeserver found, could not instantiate job.");
//								joblist.add(jobentity);
//							}
//						}
//					} else if (StringUtils.equals(job, "markhealthy")) {
//						EntityResponse p = new EntityResponse("markhealthy",
//								id, uriInfo, headers, request);
//						if (StateServer.getInstance().isHealthy(p)) {
//							EntityResult result = StateServer.getInstance()
//									.asset(rackid, id,
//											StateServer.SOURCE.DEFAULT);
//							p.setResult(result);
//							Validate.isTrue((result.getTotalNum() == 1), String
//									.format("Asset '%s' doesn't exist in CMS",
//											id));
//							Entity asset = result.getSingle();
//							JobsManager.getInstance().changeStatus(p, id,
//									rackid, null,
//									asset.get(StateConstants.CLASS_OF_SERVICE),
//									null, "Healthy", "", "", false,
//									"Manual user change. " + reason);
//							String jobid = p.getId();
//							Entity jobentity = new Entity(Entity.JOB_SERVICE,
//									"asset", id);
//							jobentity.set("jobid",
//									PaasContext.getProperty("reparo.uri")
//											+ "/reparo/jobs/details/" + jobid);
//							joblist.add(jobentity);
//						}
//					} else if (StringUtils.equals(job, "canceljob")) {
//						if(Validator.isAsset(id)) {
//							JobsResult runningJobs = JobsManager.getInstance().jobs(id,
//									SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 5, r.getUser(),
//									null, null, null, null);
//							for (JobStatus jobStatus : runningJobs.getResult()) {
//								String status = jobStatus.getExecutionStatus().toString();
//								String jobid = jobStatus.getJobId().getId();
//								if (("SUBMITTED".equalsIgnoreCase(status) || "SCHEDULED".equalsIgnoreCase(status) ||
//							         "EXECUTING".equalsIgnoreCase(status) || "PAUSED".equalsIgnoreCase(status) ||
//							         "RUNNING".equalsIgnoreCase(status)) && StringUtils.isNotBlank(jobid)) {
//									JobsResponse r2 = new JobsResponse("jobCancel", jobid, uriInfo, headers, request);
//									JobsManager.getInstance().cancel(r2);
//									Entity jobentity = new Entity(Entity.JOB_SERVICE,
//											"asset", id);
//									jobentity.set("jobid",
//											PaasContext.getProperty("reparo.uri")
//													+ "/reparo/jobs/details/" + jobid);
//									joblist.add(jobentity);
//								}
//							}
//						}
//
//					}
//				}
//
//				EntityResult entityresult = new EntityResult();
//				entityresult.setResult(joblist);
//				r.setResult(entityresult);
//				r.getStatus().setStatusCode(PaasStatus.OK);
//			}
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "Could not kick off " + job
//					+ "on the assets entered: " + uriInfo.getPath());
//			return r.finish(output, callback,
//					targetUrl, e);
//		}
//
//		return r.finish(output, callback,
//				targetUrl);
//	}
//
	
	/**
	 * Mark assets as allocated in ServiceNow warm-cache state.
	 * <p>
	 * Route: {@code POST /tools/markallocated}
	 * <p>
	 * Consumes JSON body:
	 * {@code {"assetIDs":"ASSET123,ASSET456"}}
	 * <p>
	 * Note: despite the presence of an {@code output} query parameter, this
	 * endpoint returns JSON/JSONP only.
	 *
	 * @param input JSON input containing {@code assetIDs}
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
    @Path("markallocated")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response markAllocated(
			String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {
		
		 EntityResponse r = new EntityResponse("bulkfajtest", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String assetIDs = inputs.get("assetIDs").asText();
			final String requester = StringUtils.defaultIfBlank(r.getUser(), "Tools.markAllocated");
			final String updateReason = "requester: " + requester + "; reason: Bulk mark assets as Allocated";
            
            Validate.notEmpty(assetIDs, "assetid may not be empty");
            List<Entity> joblist = new ArrayList<Entity>();
            Collections.synchronizedList(joblist);
            final Map allocatedMap = CacheManager.getInstance().getMap("snow.allocatedmap")==null?new HashMap():CacheManager.getInstance().getMap("snow.allocatedmap");            
            Collections.synchronizedMap(allocatedMap);
            
            ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
            for (final String id : assetIDs.split("[\\s,]+")) {
            	executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {								
						try {
							String id2 = id.trim().toUpperCase();				
							boolean result = SnowClient.getService().updateWCState(id2, "Allocated", null, updateReason);
							if(result) {
								allocatedMap.put(id2, Boolean.TRUE);
								/*
								try {
									String assetid = id2;
									String rack = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
									EntityResult result1 = StateServer.getInstance().asset(rack, assetid, StateServer.SOURCE.DEFAULT);
									Entity asset = result1.getSingle();
									BMC ebmc = new BMC(rack, assetid, asset.get(StateConstants.MANUFACTURER),
											asset.get(StateConstants.MAC), asset.get(StateConstants.ETHMAC), null,
											asset.get(StateConstants.BMC_IPADDRESS), null);
									String lomIP = ebmc.getOSPIP();
									if (StringUtils.isNotBlank(lomIP)) {
										ebmc.exeCommonIPMICommand("power on", 5, 1);
									}
								}catch(Exception ignore) {}
								*/
							}
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id2);
							jobentity.set("jobid", result?"mark allocated succeeded":"mark allocated failed");								
							joblist.add(jobentity);
						} catch (Exception e) {
							LOG.ERROR(HeatMapUtil.class, e, "error mark allocated for " + id);
						}
						return null;
					}
				});
			}
            executorService.shutdown();
            try {
            	executorService.awaitTermination(3, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.ERROR(Tools.class, "mark allocated executor timed out");
            }
            CacheManager.getInstance().set("snow.allocatedmap", allocatedMap, 3600*24);
			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);					
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "markAllocated: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
        
	}
	
	
	
	/**
	 * Mark assets as warm cache in ServiceNow warm-cache state.
	 * <p>
	 * Route: {@code POST /tools/markwarmcache}
	 * <p>
	 * Consumes JSON body:
	 * {@code {"assetIDs":"ASSET123,ASSET456"}}
	 * <p>
	 * Note: despite the presence of an {@code output} query parameter, this
	 * endpoint returns JSON/JSONP only.
	 *
	 * @param input JSON input containing {@code assetIDs}
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
    @Path("markwarmcache")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response markWarmCache(
			String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {
		
		 EntityResponse r = new EntityResponse("bulkfajtest", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String assetIDs = inputs.get("assetIDs").asText();
			final String requester = StringUtils.defaultIfBlank(r.getUser(), "Tools.markWarmCache");
			final String updateReason = "requester: " + requester + "; reason: Bulk mark assets as WarmCache";
            
            Validate.notEmpty(assetIDs, "assetid may not be empty");
            List<Entity> joblist = new ArrayList<Entity>();
            Collections.synchronizedList(joblist);
            final Map allocatedMap = CacheManager.getInstance().getMap("snow.allocatedmap")==null?new HashMap():CacheManager.getInstance().getMap("snow.allocatedmap");            
            Collections.synchronizedMap(allocatedMap);
            
            ExecutorService executorService = PaasContext.newFixedThreadPool(100, 3000);
            for (final String id : assetIDs.split("[\\s,]+")) {
            	executorService.submit(new Callable<Void>() {
					@Override
					public Void call() throws Exception {								
						try {
							String id2 = id.trim().toUpperCase();	
							try {
								EntityResult noderesult = StateServer.getInstance().nodeServerLogicalOnAsset(id2, 
					                    StateServer.SOURCE.DEFAULT);	                
				                Entity nodeServer = noderesult.getFirst();
				                if (nodeServer != null) {
				                	Entity jobentity = new Entity(Entity.JOB_SERVICE,
											"asset", id2);
									jobentity.set("jobid", "mark warmcache failed as it has an existing nodeserver in cms");								
									joblist.add(jobentity);
									return null;
				                }
							}catch(Exception ignore) {}
						
							boolean result = SnowClient.getService().updateWCState(id2, "WarmCache", null, updateReason);
							if(result) {
								allocatedMap.remove(id2);
							}
							Entity jobentity = new Entity(Entity.JOB_SERVICE,
									"asset", id2);
							jobentity.set("jobid", result?"mark warmcache succeeded":"mark warmcache failed");								
							joblist.add(jobentity);
						} catch (Exception e) {
							LOG.ERROR(HeatMapUtil.class, e, "error mark warmcache for " + id);
						}
						return null;
					}
				});
			}
            executorService.shutdown();
            try {
            	executorService.awaitTermination(3, TimeUnit.MINUTES);
            } catch (Exception ex) {
            	LOG.ERROR(Tools.class, "mark warmcache executor timed out");
            }
            CacheManager.getInstance().set("snow.allocatedmap", allocatedMap, 3600*24);
			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);					
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "markAllocated: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
        
	}
	
	
	/**
	 * Execute Fix Asset Job in bulk (test helper).
	 * <p>
	 * Route: {@code POST /tools/bulkfajtest}
	 * <p>
	 * Consumes JSON body:
	 * {@code {"assetIDs":"ASSET123,ASSET456"}}
	 *
	 * @param input JSON input containing {@code assetIDs}
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
    @Path("bulkfajtest")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response executeFAJTestJobInBulk(
			String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {

		
		 EntityResponse r = new EntityResponse("bulkfajtest", 
                 null, uriInfo, headers, request); 
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {
        	
            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String assetIDs = inputs.get("assetIDs").asText();
            
            Validate.notEmpty(assetIDs, "rackid may not be empty");
            List<Entity> joblist = new ArrayList<Entity>();
            for (String id : assetIDs.split("[\\s,]+")) {
				id = id.trim();
				String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
				
				EntityResult result = StateServer.getInstance().asset(rackid, id, 
	                    StateServer.SOURCE.DEFAULT);
                r.setResult(result);
                Validate.isTrue((result.getTotalNum() == 1),
                    String.format("Asset '%s' doesn't exist in CMS", id));
                Entity asset = result.getSingle();
                
                Assets.assetExtensions(r.getSource(), asset);                
                String assetTag = asset.get("tag");                
                String ipaddress = null;
                String serverType = null;
                String adminStatus = null;
                String computeType = null;
                boolean hasCapacity = false;
                boolean hasVMs = false;
                if (StringUtils.isBlank(computeType)) {
                    computeType = asset.get(StateConstants.COMPUTETYPE);
                }
                String availabilityZone = StateServerUtil.extractAvailabilityZone(rackid.trim());
	            String ns = null;
				String jobid = null;
	            try {
		            ns = StateServer.getInstance().getNodeServer(id, StateServer.SOURCE.DEFAULT);
	            } catch (Exception ignore) {}
	            if (StringUtils.isNotBlank(ns)) {
		            jobid = "Failed- Asset is provisioned";
	            } else {
		            JobsManager.getInstance().fixAsset(r, id, rackid, null,
				            asset.get(StateConstants.SERIAL), asset.get(StateConstants.MAC),
				            asset.get(StateConstants.MANUFACTURER),
				            asset.get(StateConstants.ETHMAC),
				            asset.get(StateConstants.BMC_IPADDRESS),
				            asset.get(StateConstants.CLASS_OF_SERVICE),
				            assetTag, ipaddress,
				            asset.get(StateConstants.RESERVED_RESOURCE),
				            asset.get(StateConstants.ACCOUNT_LABEL),
				            asset.get(StateConstants.ACCOUNT_ODB_ID),
				            availabilityZone, hasVMs, hasCapacity, serverType, adminStatus,
				            asset.get(StateConstants.SKU), computeType,
				            asset.get(StateConstants.MODEL), null, null, null, null, null, null, null, null, null, null);


				    jobid = r.getId();
	            }

				Entity jobentity = new Entity(Entity.JOB_SERVICE,
						"asset", id);
					if (StringUtils.isBlank(jobid)) {
						jobentity.set("result", r.getStatus().getMessage());
					} else {
						jobentity.set("jobid",
								PaasContext.getProperty("reparo.uri")
										+ "/reparo/jobs/details/" + jobid);
					}
				
					try {
						if (StringUtils.isNotBlank(jobid)) {
							String sql = String.format("insert into reparo_asset_job_latest (asset_id, job_name, job_id, job_status) values ('%s','%s','%s','%s') ON DUPLICATE KEY UPDATE job_id='%s', job_status='%s', create_time=now()", id, "FixAssetJob",jobid,"SUBMITTED",jobid,"SUBMITTED");
							DBAccess.updateNewDB2(sql);
						}
					}catch(Exception ignore) {}
				
				joblist.add(jobentity);

			}

			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);					
            
        } catch (Exception e) {
            LOG.ERROR(this, e, "bulkfajtest: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);
        
	}
	
	
	/**
	 * Execute provision-test job in bulk.
	 * <p>
	 * Route: {@code POST /tools/bulkprovisiontest}
	 * <p>
	 * Consumes JSON body:
	 * {@code {"assetIDs":"ASSET123,ASSET456"}}
	 *
	 * @param input JSON input containing {@code assetIDs}
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
    @Path("bulkprovisiontest")
    @Consumes(MediaType.APPLICATION_JSON)
	@Produces(MediaType.APPLICATION_JSON)
	public Response executeProvisionTestJobInBulk(
			String input,
	        @QueryParam("output") String output,
	        @QueryParam("callback") String callback,
	        @Context HttpHeaders headers,
	        @Context HttpServletRequest request,
	        @Context UriInfo uriInfo) {


		 EntityResponse r = new EntityResponse("bulkprovisiontest",
                 null, uriInfo, headers, request);
    	 r.getStatus().setStatusCode(PaasStatus.ERROR);

        try {

            ObjectNode inputs = JacksonUtil.readValue(input, ObjectNode.class);
            String assetIDs = inputs.get("assetIDs").asText();

            Validate.notEmpty(assetIDs, "rackid may not be empty");
            List<Entity> joblist = new ArrayList<Entity>();
            for (String id : assetIDs.split("[\\s,]+")) {
				id = id.trim();
				if (Validator.isFQDN(id)) {
					EntityResult result = IndexManager.getInstance()
							.find(IndexManager.getInstance()
									.getMaster(), "server:" + id, 1,
									false);
					if (result.getTotalNum() == 1) {
						Entity nodeserver = result.getSingle();
						id = nodeserver.get(StateConstants.ASSETID);
					}
				}

				String rackid = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
				EntityResponse p = new EntityResponse("Jobid", null,
						uriInfo, headers, request);
				JobsManager
						.getInstance()
						.provisiontest(p, rackid, id, null);
				String jobid = p.getId();
				Entity jobentity = new Entity(Entity.JOB_SERVICE,
						"asset", id);
				jobentity.set("jobid",
						PaasContext.getProperty("reparo.uri")
								+ "/reparo/jobs/details/" + jobid);
				joblist.add(jobentity);

			}

			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

        } catch (Exception e) {
            LOG.ERROR(this, e, "bulkprovisiontest: " + uriInfo.getPath());
            return r.finish(callback, e);
        }
        return r.finish(callback);

	}


	/**
	 * Mark racks as Tech Refresh.
	 * <p>
	 * Route: {@code POST /tools/marktechrefresh}
	 *
	 * @param RackIDs The input Rack IDs separated with comma
	 * @param reason The reason provided by user
	 * @param byUser The user who requested the tech refresh
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/marktechrefresh.jsp})
	 */
	@POST
	@Path("marktechrefresh")
	@Produces("application/json")
	public Response markTechRefresh(@FormParam("RackIDs") String RackIDs,
			@FormParam("reason") final String reason,
			@FormParam("byuser") final String byUser,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("markTechRefresh", reason,
				uriInfo, headers, request);
		try {
			Validate.notEmpty(RackIDs, "RackIDs may not be empty");
			Validate.notEmpty(reason, "Reason may not be empty");
			Validate.notEmpty(byUser, "Requested By may not be empty");

			/*Validate.isTrue(Validator.isChangeRequest(ticketid),
					"The ticket entered is not a valid Change Request ticket");
			String status = TraceAndSnowService.getService().getCHGTicketStatus(ticketid);
			if (!(StringUtils.equals(status, "Approved/Scheduled")
					|| StringUtils.equals(status, "ReadyToStart") || StringUtils
						.equals(status, "InProgress") || StringUtils
						.containsIgnoreCase(status, "Schedule") || StringUtils
						.containsIgnoreCase(status, "Implement"))) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus()
						.setMessage(
								"The ticket entered is not in APPROVED state. Hence Disable HV action is not allowed.");
				return r.finish(output, callback,
						"/dashboard/tools/marktechrefresh.jsp");
			}*/
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback,
						"/dashboard/tools/marktechrefresh.jsp");
			}
			List<Entity> joblist = new ArrayList<Entity>();

			for (String id : RackIDs.split("[\\s,]+")) {
				id = id.trim();
				Validate.isTrue(Validator.isRack(id),
						"This is not a valid rack: " + id);
				PaasResponse p = new PaasResponse("Jobid", null, uriInfo,
						headers, request);
				JobsManager.getInstance().markTechRefresh(p, id, reason + ", Contact: " + byUser,
						null,null,true,false);
				String jobid = p.getId();
				Entity jobentity = new Entity(Entity.JOB_SERVICE, "rack", id);
				jobentity.set("jobid", PaasContext.getProperty("reparo.uri")
						+ "/reparo/jobs/details/" + jobid);
				joblist.add(jobentity);
			}
			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e,
					"Could not mark all the racks in TechRefresh state.");
			return r.finish(output, callback,
					"/dashboard/tools/marktechrefresh.jsp", e);
		}

		return r.finish(output, callback,
				"/dashboard/tools/marktechrefresh.jsp");
	}

	/**
	 * Mark Tech Refresh racks as healthy.
	 * <p>
	 * Route: {@code POST /tools/markhealthy}
	 *
	 * @param RackIDs The input Rack IDs separated with comma
	 * @param reason The reason provided by user
	 * @param byUser The user who requested the health status change
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/markhealthy.jsp})
	 */
	@POST
	@Path("markhealthy")
	@Produces("application/json")
	public Response markHealthy(@FormParam("RackIDs") String RackIDs,
			@FormParam("reason") final String reason,
			@FormParam("byuser") final String byUser,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("markHealthy", reason,
				uriInfo, headers, request);
		try {
			Validate.notEmpty(RackIDs, "RackIDs may not be empty");
			Validate.notEmpty(reason, "Reason may not be empty");
			Validate.notEmpty(byUser, "Requested By may not be empty");

			/*Validate.isTrue(Validator.isChangeRequest(ticketid),
					"The ticket entered is not a valid Change Request ticket");
			String status = TraceAndSnowService.getService().getCHGTicketStatus(ticketid);
			if (!(StringUtils.equals(status, "Approved/Scheduled") || StringUtils.equals(status, "ReadyToStart")
					|| StringUtils.equals(status, "InProgress")|| StringUtils
					.containsIgnoreCase(status, "Schedule") || StringUtils
					.containsIgnoreCase(status, "Implement"))) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("The ticket entered is not in APPROVED state. Hence Enable HV action is not allowed.");
				return r.finish(output, callback, "/dashboard/tools/markhealthy.jsp");
			}*/
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback, "/dashboard/tools/markhealthy.jsp");
			}
			List<Entity> joblist = new ArrayList<Entity>();

			for (String id : RackIDs.split("[\\s,]+")) {
				id = id.trim();
				Validate.isTrue(Validator.isRack(id), "This is not a valid rack: " + id);
				PaasResponse p = new PaasResponse("Jobid", null, uriInfo, headers, request);
				JobsManager.getInstance().markTechRefreshToHealthy(p, id, reason + ", Contact: " + byUser, null, null);
				String jobid = p.getId();
				Entity jobentity = new Entity(Entity.JOB_SERVICE, "rack", id);
				jobentity.set("jobid", PaasContext.getProperty("reparo.uri")
						+ "/reparo/jobs/details/" + jobid);
				joblist.add(jobentity);
			}
			EntityResult entityresult = new EntityResult();
			entityresult.setResult(joblist);
			r.setResult(entityresult);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not mark all the racks in Healthy state.");
			return r.finish(output, callback, "/dashboard/tools/markhealthy.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/tools/markhealthy.jsp");
	}
	
	/**
	 * Update SKU (and optionally memory) for a set of assets or racks.
	 * <p>
	 * Route: {@code POST /tools/updateracksku}
	 * <p>
	 * The {@code ids} parameter may contain either rack ids, or asset ids
	 * (when the string begins with {@code ASSET}).
	 * <p>
	 * This operation performs CMS updates.
	 *
	 * @param inputIds The input Rack IDs or Asset IDs separated with comma
	 * @param sku The skuname provided by user
	 * @param memory The memory value provided by user
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/updateracksku.jsp})
	 */
	@POST
	@Path("updateracksku")
	@Produces("application/json")
	public Response updateRackSku(@FormParam("ids") String inputIds, @FormParam("sku") final String sku,
			@FormParam("memory") String memory, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("updateSku", sku, uriInfo, headers, request);
		try {
			Validate.notEmpty(inputIds, "Input may not be empty");
			Validate.notEmpty(sku, "SKU may not be empty");

			String user = r.getUser();
			if (!r.hasPermission(request, true)) {
				return r.finish(output, callback, "/dashboard/tools/updateracksku.jsp");
			}

			Entity skuconfigEntity = new Entity("skuconfig", null, sku);
			StateServer.getInstance().SKUInfo(skuconfigEntity, StateServer.SOURCE.DEFAULT);
			String hwModel = skuconfigEntity.get(StateConstants.HW_MODEL);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			EntityResult result = new EntityResult();
			Entity details = new Entity(Entity.CMS_SERVICE, "SKU update", "SKU update");
			result.setResult(details);
			r.setResult(result);
			
			if (inputIds.startsWith("ASSET")) {
				for (String id : inputIds.split("[\\s,]+")) {
					id = id.trim();
					Validate.isTrue(Validator.isAsset(id), "This is not a valid asset: " + id);
					String rack = StateServer.getInstance().getRack(id, SOURCE.DEFAULT);
					EntityResult res = StateServer.getInstance().asset(rack, id, StateServer.SOURCE.DEFAULT);
					Entity asset = res.getSingle();
					String serial = asset.get(StateConstants.SERIAL);
					// update sku (delete existing one, add new one)
					StateUpdate.addOrUpdateConfigurationRelationship(serial, hwModel, sku, id, user);
					// update memory
					if (StringUtils.isNotBlank(memory)) {
						if (!StringUtils.containsIgnoreCase(memory, "GiB")) {
							memory = memory + " GiB";
						}
						ICMSEntity srvEntity = CMSUpdate.getAssetServer(id);
						srvEntity.setFieldValue(StateConstants.MEMORY, memory);
						CMSClientContext context = CMSUpdate.buildContext(user, "Updating asset server memory due to memory upgrade");
						cmsClient.updateEntity(srvEntity, context);
					}
				}
			} else {
				for (String id : inputIds.split("[\\s,]+")) {
					id = id.trim();
					Validate.isTrue(Validator.isRack(id), "This is not a valid rack: " + id);
					EntityResult assets = StateServer.getInstance().assets(id, true, StateServer.SOURCE.DEFAULT);
					if (assets != null && assets.getResult() != null) {
						for (Entity asset : assets.getResult()) {
							String assetid = asset.getName();
							String serial = asset.get(StateConstants.SERIAL);
							// update sku (delete existing one, add new one)
							StateUpdate.addOrUpdateConfigurationRelationship(serial, hwModel, sku, assetid, user);
							// update memory
							if (StringUtils.isNotBlank(memory)) {
								if (!StringUtils.containsIgnoreCase(memory, "GiB")) {
									memory = memory + " GiB";
								}
								ICMSEntity srvEntity = CMSUpdate.getAssetServer(assetid);
								srvEntity.setFieldValue(StateConstants.MEMORY, memory);
								CMSClientContext context = CMSUpdate.buildContext(user, "Updating asset server memory due to memory upgrade");
								cmsClient.updateEntity(srvEntity, context);
							}
						}
					}
				}
			}

			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Updated SKU successfully.");

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not update SKU for given input.");
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure updating SKU for given input");
			return r.finish(output, callback, "/dashboard/tools/updateracksku.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/updateracksku.jsp");
	}

	/**
	 * Get configuration options and current values for a domain.
	 * <p>
	 * Route: {@code POST /tools/getConfig}
	 * <p>
	 * Returns a JSON array encoded in {@code EntityResult.metadata.content}.
	 *
	 * @param domain The domain to get configuration for
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response
	 */
	@POST
	@Path("getConfig")
	@Produces("application/json")
	public Response getConfig(
			@FormParam("domain") final String domain,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("getConfig", domain,
				uriInfo, headers, request);
		try {
			Validate.notEmpty(domain, "domain may not be empty");

			DomainConfig config = DomainConfigManager.getInstance().getDomainConfig(domain);
			if(config == null) {
				r.setStatusMessage(PaasStatus.ERROR, "Invalid domain name");
				return r.finish(output, callback, "/dashboard/index.jsp");
			}
			
			JSONArray array = new JSONArray();
			List<DomainConfigOption> options = new ArrayList<DomainConfigOption>(DomainConfigManager.getInstance().getDomainConfigOptions());
			Collections.sort(options, new Comparator<DomainConfigOption>(){

				@Override
				public int compare(DomainConfigOption o1, DomainConfigOption o2) {
					return o1.getName().compareTo(o2.getName());
				}
				
			});
			for(DomainConfigOption option : options) {
				String key = option.getName();
				String value = config.getString(key);
				if(value == null) {
					value = option.getDefaultValue();
				}
				if(value == null) {
					value = "";
				}
				JSONObject obj = new JSONObject();
				obj.put("name", key);
				obj.put("type", option.getType().name());
				obj.put("value", value);
				obj.put("description", option.getDescription());
				if(DomainConfigOptionType.Enum == option.getType()) {
					String [] values = option.getValues();
					if(values != null) {
						obj.put("values", StringUtils.join(values, ","));
					}
				}
				else if(DomainConfigOptionType.Boolean == option.getType()) {
					obj.put("values", "true,false");
				}
				array.add(obj);
			}
			
			EntityResult result = new EntityResult();
			result.setMetadata("content", array.toString());
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not get config.");
			return r.finish(output, callback, "/dashboard/index.jsp", e);
		}

		return r.finish(output, callback, "/dashboard/index.jsp");
	}
	
	/**
	 * Save configuration values for a domain.
	 * <p>
	 * Route: {@code POST /tools/saveConfig}
	 * <p>
	 * Reads request parameters (excluding {@code domain}) and persists changes.
	 *
	 * @param domain The domain to save configuration for
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request containing configuration parameters
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/domain_config_editor.jsp})
	 */
	@POST
	@Path("saveConfig")
	@Produces("application/json")
	public Response saveConfig(
			@FormParam("domain") final String domain,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {

		EntityResponse r = new EntityResponse("saveConfig", domain,
				uriInfo, headers, request);

		try {
			Validate.notEmpty(domain, "domain may not be empty");

			DomainConfig config = DomainConfigManager.getInstance().getDomainConfig(domain);
			if(config == null) {
				r.setStatusMessage(PaasStatus.ERROR, "Invalid domain name");
				return r.finish(output, callback, "/dashboard/tools/domain_config_editor.jsp");
			}

			DomainConfigEditable edit = config.edit();
			for(Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
				String key = entry.getKey();
				String [] values = entry.getValue();
				if(!"domain".equals(key)) {
					if(values.length > 0) {
						String value = values[0];
						if(!StringUtils.isBlank(value)) {
							edit.setValue(key, value);
						}
					}
				}
			}
			edit.persist();

			r.setStatusMessage(PaasStatus.OK, "Domain Config Saved");
		} catch (Exception e) {
			LOG.ERROR(this, e, "Could not save config.");
			return r.finish(output, callback, "/dashboard/tools/domain_config_editor.jsp");
		}

		return r.finish(output, callback, "/dashboard/tools/domain_config_editor.jsp");
	}
	
	/**
	 * Perform a mass query on multiple targets.
	 * <p>
	 * Route: {@code POST /tools/massquery}
	 * <p>
	 * Supports mixed inputs (assets, racks, FQDNs, and certain ticket ids) and
	 * can optionally ping LOM and node interfaces.
	 *
	 * @param targets The targets to query (comma-separated list of assets, FQDNs, or racks)
	 * @param lompingcheck Whether to check if LOM is pingable
	 * @param nodepingcheck Whether to check if node is pingable
	 * @param output Optional output type: json | html (default)
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request The HTTP servlet request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/massqueryresult.jsp})
	 */
	@POST
	@Path("massquery")
	@Produces("application/json")
	public Response massquery(
			@FormParam("targets") String targets,
			@FormParam("lompingcheck") boolean lompingcheck,
			@FormParam("nodepingcheck") boolean nodepingcheck,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("massquery", null, uriInfo, headers, request);
		try {
			List<Entity> result = Collections.synchronizedList(new ArrayList<Entity>());
			Set<String> contained = new HashSet<String>();
			if (targets!=null && !targets.isEmpty()) {
				for (String tar : targets.split("[\\s,]+")) {
					String id = tar.trim();
					if (tar.isEmpty()) {
						continue;
					}
					Entity serverEntity = null;
					Entity ticketResult = null;
					if (id.toUpperCase().startsWith("SASRV")|| SnowClient.isSnowSCTicket(id) || id.toUpperCase().startsWith("ILCM")) { // if input value is SASRV ticket
						ticketResult = IndexManager.getInstance().ticket(IndexManager.getInstance().getMaster(), id);
						if (ticketResult==null) {
							LOG.WARN(this, "Ticket[id: " + id + "] missing from index.");
							continue;
						}
						if (!ticketResult.contains("assetid")) {
							LOG.WARN(this, "Ticket[id: " + id + "] information missing from index.");
							continue;
						}
						String assetid = ticketResult.get("assetid");
						if (contained.contains(assetid)) {
							continue;
						}
						contained.add(assetid);
					} else if (Validator.isFQDN(id)) { // if input value is fqdn
						EntityResult indexRecord = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+id.toLowerCase(), 1, false);
						if (indexRecord==null) {
							LOG.WARN(this, "Server[fqdn: " + id + "] missing from index.");
							continue;
						}
						serverEntity = indexRecord.getSingle();
						if (serverEntity==null) {
							LOG.WARN(this, "Server[fqdn: " + id + "] missing from index.");
							continue;
						}
						if (!serverEntity.contains("assetid")) {
							LOG.WARN(this, "Server[id: " + id + "] information missing from index.");
							continue;
						}
						String assetid = serverEntity.get("assetid");
						if (contained.contains(assetid)) {
							continue;
						}
						contained.add(assetid);
					} else if (Validator.isRack(id)) { // if input value is rackid
						EntityResult assets = StateServer.getInstance().assets(id.trim(), 
			                    true, StateServer.SOURCE.DEFAULT);
						if (assets != null && assets.getResult() != null) {
				            for (final Entity asset : assets.getResult()) {
				            	String assetid = asset.getName();
								if (contained.contains(assetid)) {
									continue;
								}
								contained.add(assetid);
				            }
						}
					}else { // if is asset, serial number
						if (id.toUpperCase().startsWith("ASSET") && contained.contains(id)) {
							continue;
						}
						contained.add(id);
					}
				}
				
				if (!contained.isEmpty()) {
					ExecutorService executor = PaasContext.newFixedThreadPool(12,90000);
					for (String assetIdentity : contained) {
						try {
							executor.submit( new GetAssetStatus(assetIdentity, lompingcheck, nodepingcheck, result));
						} catch (Exception e) {
						}	
					}
					executor.shutdown();
					executor.awaitTermination(5, TimeUnit.MINUTES);
				}
			}
			EntityResult entityResult = new EntityResult();
			List<Entity> result2 = new ArrayList<Entity>();
			for(Entity en : result) {
				result2.add(en);
			}
			entityResult.setResult(result2);
			r.setResult(entityResult);
			r.setLabel("massquery");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Mass query failed.");
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/massqueryresult.jsp");
	}
	
	
	public static class RecheckLOM implements Runnable {
		private final String assetid;
		private final String lomip;
		private final String type;
		private final List<String> updateList;

		public RecheckLOM(String assetid, String lomip, String type, List<String> updateList) {
			this.assetid = assetid;
			this.lomip = lomip;
			this.type = type;
			this.updateList = updateList;
		}

		@Override
		public void run() {
			try {
				if (StringUtils.isBlank(assetid) || StringUtils.isBlank(lomip)) {
					return;
				}
				if(StringUtils.equalsIgnoreCase(type, "ping")) {
					
					String lomIP = null;
					Entity asset = null;
					EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetid.toLowerCase(), 1, false);
					if(assetresult.getTotalNum()>0){
						asset = assetresult.getFirst();						
					}
					if(asset==null) {
						String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	        	        EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
	        	        asset = result.getFirst();
					}
					lomIP = asset.get(StateConstants.LOMIP);
					if(StringUtils.isBlank(lomIP)) {
						lomIP = asset.get(StateConstants.BMC_IPADDRESS);
					}
					
					if(Validator.isIPAddress(lomIP) && !StringUtils.equalsIgnoreCase(lomIP, lomip)) {
						boolean pingable = NetworkUtil.ping(lomIP, 2);
						if(pingable) {
							BMC bmc = new BMC(asset.get(StateConstants.RACKID), assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
									asset.get(StateConstants.ETHMAC), null, lomIP, null);
							bmc.setLomIp(lomIP);
							String response = bmc.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
				        	if(StringUtils.isNotBlank(response) && !StringUtils.startsWithIgnoreCase(response, "Error:") && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
				        		String serial = response.substring(response.indexOf(":")+1, response.length()).trim();
				        		String serialNumber =  asset.get(StateConstants.SERIAL);
				        		LOG.INFO(this, "lomrecheck>>>serial from lom for asset " +assetid + " is " +serial + ", to comare with cms>>>"+serialNumber);
					        	if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serialNumber)){
					        		updateList.add("update reparo_lom_status_history set status=0, error_type=0, lomip='"+lomIP+"' where assetid='"+assetid+"' order by date desc limit 1");
								}
				        	}
						}
					}else {					
						boolean pingable = NetworkUtil.ping(lomip, 2);
						if(pingable) {
							updateList.add("update reparo_lom_status_history set status=0, error_type=0 where assetid='"+assetid+"' and lomip='"+lomip+"' order by date desc limit 1");
						}
					}
				}else if(StringUtils.equalsIgnoreCase(type, "exist")) {
					String lomIP = null;
					Entity asset = null;
					EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetid.toLowerCase(), 1, false);
					if(assetresult.getTotalNum()>0){
						asset = assetresult.getFirst();						
					}
					if(asset==null) {
						String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	        	        EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
	        	        asset = result.getFirst();
					}
					
					BMC bmc = new BMC(asset.get(StateConstants.RACKID), assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
							asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.LOMIP), null);
					if(StringUtils.isNotBlank(bmc.getLOMIP())) {
						lomIP = bmc.getLOMIP();
					}else {
						EntityResult result = StateServer.getInstance().lomOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
						if (result != null && result.getResult() != null) {
							Entity lom = result.getSingle();
							if (lom != null && StringUtils.isNotBlank(lom.getName())) {
								lomIP = lom.getName();
							}
						}
					}	
					if(Validator.isIPAddress(lomIP)) {	
						boolean pingable = NetworkUtil.ping(lomIP, 2);
						if(pingable) {
							String response = bmc.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
				        	if(StringUtils.isNotBlank(response) && !StringUtils.startsWithIgnoreCase(response, "Error:") && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
				        		String serial = response.substring(response.indexOf(":")+1, response.length()).trim();
				        		String serialNumber =  asset.get(StateConstants.SERIAL);
				        		LOG.INFO(this, "lomrecheck>>>serial from lom for asset " +assetid + " is " +serial + ", to comare with cms>>>"+serialNumber);
					        	if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serialNumber)){
					        		updateList.add("update reparo_lom_status_history set status=0, error_type=0, lomip='"+lomIP+"' where assetid='"+assetid+"' order by date desc limit 1");
								}else {
									updateList.add("update reparo_lom_status_history set status=1, error_type=4, lomip='"+lomIP+"' where assetid='"+assetid+"' order by date desc limit 1");
								}
				        	}
						}else {
							updateList.add("update reparo_lom_status_history set status=1, error_type=2, lomip='"+lomIP+"' where assetid='"+assetid+"' order by date desc limit 1");
						}
			        	
					}
				
				}else if(StringUtils.equalsIgnoreCase(type, "match")) {
					Entity asset = null;
					String serialNumber = null;
					EntityResult assetresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetid.toLowerCase(), 1, false);
					if(assetresult.getTotalNum()>0){
						asset = assetresult.getFirst();
						
					}
					if(asset==null) {
						String rackid = StateServer.getInstance().getRack(assetid,SOURCE.CMS);
	        	        EntityResult result = StateServer.getInstance().asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
	        	        asset = result.getFirst();
					}
					serialNumber =  asset.get(StateConstants.SERIAL);
					String serial = null;
					BMC bmc = new BMC(asset.get(StateConstants.RACKID), assetid, asset.get(StateConstants.MANUFACTURER),asset.get(StateConstants.MAC), 
							asset.get(StateConstants.ETHMAC), null, asset.get(StateConstants.LOMIP), null);
					String response = bmc.exeCommonIPMICommand("fru print 0 |grep -m 1 \"Product Serial\"", 15, 1);
		        	if(StringUtils.isNotBlank(response) && !StringUtils.startsWithIgnoreCase(response, "Error:") && response.indexOf(":")>0 && response.indexOf(":")<response.length()-1){
		        		serial = response.substring(response.indexOf(":")+1, response.length()).trim();
		        	}
		        	LOG.INFO(this, "lomrecheck>>>serial from lom for asset " +assetid + " is " +serial + ", to comare with cms>>>"+serialNumber);
		        	if(StringUtils.isNotBlank(serial) && serial.equalsIgnoreCase(serialNumber)){
		        		updateList.add("update reparo_lom_status_history set status=0, error_type=0 where assetid='"+assetid+"' and lomip='"+lomip+"' order by date desc limit 1");
					}
				
				}
				
			} catch (Exception e) {
				LOG.ERROR(this, "lomrecheck>>>error from lom for asset " +assetid + " is " +e.getMessage());
			}
		}

	}
	
	public static class GetAssetStatus implements Runnable {
		private final String assetid;
		private Entity ticketResult=null;
		private Entity serverEntity=null;
		private final boolean lompingcheck;
		private final boolean nodepingcheck;
		private final List<Entity> result;

		public GetAssetStatus(String assetid, boolean lompingcheck, boolean nodepingcheck, List<Entity> result) {
			this.assetid = assetid;
			this.lompingcheck = lompingcheck;
			this.nodepingcheck = nodepingcheck;
			this.result = result;
		}

		@Override
		public void run() {
			try {
				if (StringUtils.isBlank(assetid) || !assetid.toUpperCase().startsWith("ASSET")) {
					return;
				}
				EntityResult indexRecord = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+assetid.toLowerCase(), 1, false);
				if (indexRecord==null) {
					return;
				}
				Entity indexEntity = null;
				try {
					indexEntity = indexRecord.getSingle();
				} catch (Exception e) {
					LOG.ERROR(this, e, "Index record duplication.");
					return;
				}
				if (indexEntity==null) {
					return;
				}
					
				EntityResult entityResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+assetid.toLowerCase(), 1, false);
				serverEntity = entityResult.getSingle();
				ticketResult = IndexManager.getInstance().ticket(IndexManager.getInstance().getMaster(), assetid);
				String rackid = indexEntity.get("rackid");
				EntityResult lomResult = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
				String lomIp = null;
				if (lomResult != null && lomResult.getResult() != null) {
					Entity lom = lomResult.getSingle();
					if (lom != null) {
						lomIp = lom.getName();
					}
				} else {
					LOG.ERROR(this, "CMS record missing from CMS for Lom " + assetid + ".");
				}
				Entity entity = new Entity(Entity.INDEX_SERVICE, "asset", assetid);
				entity.set(StateConstants.ASSETID, assetid);
				entity.set(StateConstants.RACKID, rackid);
				entity.set(StateConstants.SKU, indexEntity.get("sku"));
				entity.set(StateConstants.SERIAL, indexEntity.get("serial"));
				entity.set(StateConstants.HOSTNAME, (serverEntity!=null && serverEntity.contains("hostname")) ? serverEntity.get("hostname") : "");
				entity.set(StateConstants.STATE, indexEntity.get("state"));
				entity.set(StateConstants.COMPUTETYPE, indexEntity.get("computetype"));
				entity.set(StateConstants.LOMIP, lomIp);
				if(lompingcheck) {
					entity.set("lomip_pingable", String.valueOf(NetworkUtil.ping(lomIp)));
				}else{
					entity.set("lomip_pingable", "N/A");
				}
				entity.set(StateConstants.IP, (serverEntity!=null && serverEntity.contains("ip")) ? serverEntity.get("ip") : "");
				entity.set(StateConstants.TICKET, (ticketResult!=null) ? (StringUtils.isBlank(ticketResult.get(StateConstants.SNOW_WFINC_SCTASKID))?ticketResult.get(StateConstants.ID):ticketResult.get(StateConstants.SNOW_WFINC_SCTASKID)) : "");
				if(nodepingcheck) {
					if (serverEntity!=null) {
						DiscoveryUtil.pingStatus(serverEntity);
					}
					entity.set("nodeserver_pingable", (serverEntity!=null && serverEntity.contains(StateConstants.PINGSTATUS)) ? serverEntity.get(StateConstants.PINGSTATUS) : "");
				}else{
					entity.set("nodeserver_pingable", "N/A");
				}
				String adminStatus = null;
				String assetStatus = null;
				String healthStatus = null;
				try {
					healthStatus = StateServer.getInstance().getAssetHealthState(assetid);
				}catch(Exception ignore) {}
				try {
					Entity nodeServer = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
			                StateServer.SOURCE.DEFAULT).getFirst();
					adminStatus = nodeServer.get(StateConstants.ADMINSTATUS);
					assetStatus = nodeServer.get(StateConstants.ASSETSTATUS);
				}catch(Exception ignore) {}
				if(StringUtils.isNotBlank(healthStatus)) {
					entity.set("asset_healthstatus", healthStatus);
				}else {
					entity.set("asset_healthstatus", indexEntity.get("healthstatus"));
				}
				if(StringUtils.isNotBlank(assetStatus)) {
					entity.set("assetstatus", assetStatus);
				}else {
					entity.set("assetstatus", (serverEntity!=null && serverEntity.contains("assetstatus")) ? serverEntity.get("assetstatus") : "");
				}
				if(StringUtils.isNotBlank(adminStatus)) {
					entity.set("adminstatus", adminStatus);
				}else {
					entity.set("adminstatus", (serverEntity!=null && serverEntity.contains("adminstatus")) ? serverEntity.get("adminstatus") : "");
				}
				result.add(entity);
				

			} catch (Exception e) {
				e.printStackTrace();
			}
		}

	}
	
//	@POST
//	@Path("updateAssetPolicyGroup/{assetid}/{subnet}")
//	@Produces("application/json")
//	public Response updateAssetPolicyGroup(@PathParam("assetid")String assetid,@PathParam("subnet")String subnet,
//			@Context HttpHeaders headers,@Context HttpServletRequest hReq,@Context UriInfo uriInfo,@QueryParam("output") String output,
//			@QueryParam("callback") String callback){
//
//
//		EntityResponse r = new EntityResponse("updateAssetPolicyGroup", null, uriInfo, headers, hReq);
//
//		if (!r.hasPermission(hReq, true)) {
//			return r.finish(output, callback,
//					null);
//		}
//		Validate.isTrue(StringUtils.isNotBlank(assetid), "assetid should not be null");
//
//		try {
//
//			String statusMsg = CMSUpdate.removeAssetsAllSubnetPolicyGroup(assetid, subnet,r.getUser());
//			r.setLabel("updateAssetPolicyGroup");
//			r.getStatus().setStatusCode(PaasStatus.OK);
//			r.getStatus().setMessage(statusMsg);
//		} catch (Exception e) {
//			LOG.ERROR(this, e, "updateAssetPolicyGroup failed");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//		}
//
//		return r.finish(output, callback, null);
//	}
//
//	@POST
//	@Produces("application/json")
//	@Path("migrateskudata")
//	public Response migrateSkuData(@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq,@QueryParam("callback")String callback,@QueryParam("output")String output){
//		EntityResponse response = new EntityResponse("migrateSkuData", null, uriInfo, headers, hReq);
//
//		try {
//			if(!response.hasPermission(hReq, true)){
//				response.setStatusMessage(PaasStatus.ERROR, "not authorized to migrate sku data");
//				return response.finish(output, callback, null);
//			}
//			if(SkuDataMigration.migrationData()){
//				response.setStatusMessage(PaasStatus.OK, "data migration successfully");
//			}else{
//				response.setStatusMessage(PaasStatus.ERROR, "data migration failed");
//			}
//
//		} catch (Exception e) {
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish(output, callback, null);
//	}
//
//	@POST
//	@Consumes({MediaType.TEXT_PLAIN})
//	@Produces("application/json")
//	@Path("spcbatchlink/{spc}/{action}")
//	public Response spcbatchlinktospc(
//			String subnets,
//			@PathParam("spc")String spc,
//			@PathParam("action")String action,
//			@QueryParam("callback")String callback,@QueryParam("output")String output,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("spcbatchlink", null, uriInfo, headers, hReq);
//
//		try {
//			if(!response.hasPermission(hReq, true)){
//				response.setStatusMessage(PaasStatus.ERROR, "not authorized to batch link spc");
//				return response.finish(output, callback, null);
//			}
//			Validate.isTrue(StringUtils.isNotBlank(action), "action should not be empty");
//			String result = SpcDataMigration.batchLinkSubnetToSPC(subnets,spc,action);
//			response.setStatusMessage(PaasStatus.OK, result);
//
//
//		} catch (Exception e) {
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish(output, callback, null);
//	}
//
//	@POST
//	@Produces("application/json")
//	@Path("cleanupassetserver/{assetid}")
//	public Response cleanupAssetServer(
//			@PathParam("assetid")String assetid,
//			@QueryParam("callback")String callback,@QueryParam("output")String output,@Context HttpHeaders headers,@Context UriInfo uriInfo,@Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("spcbatchlink", null, uriInfo, headers, hReq);
//
//		if(StringUtils.isBlank(output)){
//			output = "json";
//		}
//		try {
//			if(!response.hasPermission(hReq, true)){
//				response.setStatusMessage(PaasStatus.ERROR, "not authorized to remove assetServer ");
//				return response.finish(output, callback, null);
//			}
//			CMSUpdate.cleanupDanglingAssetServer(assetid, response.getUser());
//			response.setStatusMessage(PaasStatus.OK, "cleaned up");
//
//		} catch (Exception e) {
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish(output, callback, null);
//	}
//
//	@GET
//	@Produces("application/json")
//	@Path("nodelomhealth")
//	public Response nodelomHealthResult(@QueryParam("callback") String callback, @QueryParam("output") String output,
//			@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq) {
//		EntityResponse response = new EntityResponse("nodelomhealth", null, uriInfo, headers, hReq);
//		if (StringUtils.isBlank(output)) {
//			output = "json";
//		}
//		try {
//			response.setResult(NodeLomHealthUtil.lomHealthResult());
//			response.setStatusMessage(PaasStatus.OK, "loaded nodelom health result");
//		} catch (Exception e) {
//			response.setResult(new EntityResult());
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish(output, callback, null);
//	}
//
//
//	@Deprecated
//	@POST
//	@Produces("application/json")
//	@Path("onboardtonetforce/{bridgeGroup}/{az}")
//	public Response onboardnetforce(@QueryParam("callback") String callback, @QueryParam("output") String output,
//			@PathParam("bridgeGroup")String bridgeGroup,@PathParam("az")String az,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("updateassetbmcipaddress", null, uriInfo, headers, hReq);
//		if (StringUtils.isBlank(output)) {
//			output = "json";
//		}
//		try {
//			NetForceManager.ONBOARD_STATUS status = NetForceManager.getInstance().onboardTORSBridgeGroupToNetforce(bridgeGroup, az);
//			LOG.INFO(Tools.class, "onboard response "+status);
//			response.setStatusMessage(PaasStatus.OK, status.toString());
//
//		} catch (Exception e) {
//			LOG.ERROR(Tools.class, "update assetserver bmc ip address error,"+e.getMessage());
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish(output, callback, null);
//	}
//
	/**
	 * Get all Security Policy Configurations (SPCs)
	 *
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Produces("application/json")
	@Path("getspcs")
	public Response getSPCs(@QueryParam("callback") String callback,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("getspcs", null, uriInfo, headers, hReq);
		EntityResult spcs = StateServer.getInstance().spcEndpoints();
		if(null != spcs && spcs.getTotalNum() > 0){
			response.setResult(spcs);
		}
		response.setStatusMessage(PaasStatus.OK, "load spc successfully");
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
	}
	
	/**
	 * Get all Security Policy Configurations (SPCs) in lite format
	 *
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Produces("application/json")
	@Path("getspcslite")
	public Response getSPCsLite(@QueryParam("callback") String callback,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
		EntityResponse response = new EntityResponse("getspcs", null, uriInfo, headers, hReq);
		EntityResult spcs = StateServer.getInstance().getLiteSpcEndpoints();
		if(null != spcs && spcs.getTotalNum() > 0){
			response.setResult(spcs);
		}else {
			spcs = StateServer.getInstance().getLiteSpcEndpoints();
			if(null != spcs && spcs.getTotalNum() > 0){
				response.setResult(spcs);
			}
		}
		response.setStatusMessage(PaasStatus.OK, "load spc successfully");
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
	}
	
	/**
	 * Get a specific Security Policy Configuration (SPC) by ID
	 *
	 * @param spc The SPC ID to retrieve
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Produces("application/json")
	@Path("getspc/{spc}")
	public Response getSPC(
			@PathParam("spc")String spc,
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers, 
			@Context UriInfo uriInfo, 
			@Context HttpServletRequest hReq)
	{
		EntityResponse response = new EntityResponse("getspc", null, uriInfo, headers, hReq);
		EntityResult spcs = StateServer.getInstance().spcEndpoints();
		EntityResult r = new EntityResult();
		List<Entity> result = new ArrayList<>();
		if(null != spcs && spcs.getTotalNum() > 0){
			for (Entity entity :  spcs.getResult()) {
				if (StringUtils.equalsIgnoreCase(entity.getName(), spc)) {
					result.add(entity);
					r.setResult(result);
					response.setResult(r);
					response.setStatusMessage(PaasStatus.OK, "load spc successfully");
					return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
				}
			}
		}
		response.setResult(r);
		response.setStatusMessage(PaasStatus.NOTFOUND, "spc not found");
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
	}
	
	
	/**
	 * Get a specific Security Policy Configuration (SPC) by ID in lite format
	 *
	 * @param spc The SPC ID to retrieve
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@GET
	@Produces("application/json")
	@Path("getspclite/{spc}")
	public Response getSPCLite(
			@PathParam("spc")String spc,
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers, 
			@Context UriInfo uriInfo, 
			@Context HttpServletRequest hReq)
	{
		EntityResponse response = new EntityResponse("getspc", null, uriInfo, headers, hReq);
		Entity spcEntity = StateServer.getInstance().getPolicyGroupById(spc);
		EntityResult r = new EntityResult();
		List<Entity> result = new ArrayList<>();
		if(null != spcEntity ){		
			result.add(spcEntity);
			r.setResult(result);
			response.setResult(r);
			response.setStatusMessage(PaasStatus.OK, "load spc successfully");
			return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");	
		}
		response.setResult(r);
		response.setStatusMessage(PaasStatus.NOTFOUND, "spc not found");
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
	}
	
	
	/**
	 * Delete a Security Policy Configuration (SPC) by ID
	 *
	 * @param spc The SPC ID to delete
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the json status object
	 */
	@POST
	@Produces("application/json")
	@Path("deletespc/{spc}")
	public Response deleteSPC(
			@PathParam("spc")String spc,
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers, 
			@Context UriInfo uriInfo, 
			@Context HttpServletRequest hReq)
	{
		EntityResponse response = new EntityResponse("deletespc", null, uriInfo, headers, hReq);

		try {
	        CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();     
	        CMSClientContext context = CMSUpdate.buildContext(response.getUser(), "Deleting SPC");
	        StringBuilder queryStr = new StringBuilder();
	        queryStr.append("PolicyGroup[@resourceId=\"");
	        queryStr.append(spc).append("\"]{*}");
	        ICMSEntity spcEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
	
			if (spcEntity!=null) {
				cmsClient.deleteEntity(spcEntity, context);
				response.setStatusMessage(PaasStatus.OK, "spc deleted successfully");
				try {
					Map<String, Entity> cResult = (Map<String, Entity>)CacheManager.getInstance().getMap("spc.list");
					if(cResult!=null && cResult.size()>0) {
						cResult.remove(spc);
						CacheManager.getInstance().set("spc.list", cResult, 3600);
					}
				}catch(Exception ignore) {}
				return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
			}else {
				response.setStatusMessage(PaasStatus.NOTFOUND, "spc not found");
				return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
			}
			
		}catch(Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
	}
	
	/**
	 * Update or add a Security Policy Configuration (SPC).
	 * <p>
	 * Route: {@code POST /tools/updateoraddspc/{action}}
	 * <p>
	 * Note: this endpoint forces {@code output=json} and returns JSON/JSONP only.
	 *
	 * @param action The action to perform (add or update)
	 * @param spc The SPC ID to update
	 * @param content The content of the SPC
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return the JSON/JSONP response
	 */
	@POST
	@Produces("application/json")
	@Path("updateoraddspc/{action}")
	public Response updateOrAddSPC(
			@PathParam("action")String action,
			@FormParam("spc")String spc,
			@FormParam("content")String content,
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers, 
			@Context UriInfo uriInfo, 
			@Context HttpServletRequest hReq)
	{
		EntityResponse response = new EntityResponse("updateoraddspc", null, uriInfo, headers, hReq);
		try {
			CMSUpdate.addOrUpdatePolicyGroup(spc,content, action, response.getUser());			
			response.setStatusMessage(PaasStatus.OK, "success to update/create spc");
		} catch (Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, "faild to "+ action +" spc " + e.getMessage());
		}
		output = "json";
		return response.finish(output, callback, null);
		
		
	}
	
	/**
	 * Create a new Security Policy Configuration (SPC).
	 * <p>
	 * Route: {@code POST /tools/newspc}
	 *
	 * @param content The content of the new SPC
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/spceditor.jsp})
	 */
	@POST
	@Produces("application/json")
	@Path("newspc")
	public Response newSPC(
			@FormParam("content")String content,
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers,
			@Context UriInfo uriInfo,
			@Context HttpServletRequest hReq)
	{
		EntityResponse response = new EntityResponse("updateassetbmcipaddress", null, uriInfo, headers, hReq);
		try {
			if(StringUtils.isNotBlank(content)){
				CMSUpdate.addOrUpdatePolicyGroup(null,content, "add", response.getUser());
				response.setStatusMessage(PaasStatus.OK, "success to create spc");
			}
		} catch (Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, "faild to create spc ," + e.getMessage());
		}
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");

	}

	
	/**
	 * Create a new Security Policy Configuration (SPC) with a specific id.
	 * <p>
	 * Route: {@code POST /tools/newspc/{spc}}
	 *
	 * @param spc The ID for the new SPC
	 * @param content The content of the new SPC
	 * @param callback The JSON callback method to be returned with the response
	 *                 object (optional)
	 * @param output Optional output type: json | html (default)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param uriInfo URI information for the request
	 * @param hReq The HTTP servlet request
	 * @response.representation.200.mediaType application/json
	 * @return JSON/HTML response (renders {@code /dashboard/tools/spceditor.jsp})
	 */
	@POST
	@Produces("application/json")
	@Path("newspc/{spc}")
	public Response newSPCWithId(
			@PathParam("spc")String spc,
			@FormParam("content")String content,
			@QueryParam("callback") String callback,
			@QueryParam("output") String output,
			@Context HttpHeaders headers, 
			@Context UriInfo uriInfo, 
			@Context HttpServletRequest hReq)
	{
		EntityResponse response = new EntityResponse("newSPCWithId", null, uriInfo, headers, hReq);
		try {
			if(StringUtils.isNotBlank(content)){
				CMSUpdate.addOrUpdatePolicyGroup(spc,content, "add", response.getUser());
				response.setStatusMessage(PaasStatus.OK, "success to create spc");
			}
		} catch (Exception e) {
			response.setStatusMessage(PaasStatus.ERROR, "faild to create spc ," + e.getMessage());
		}
		return response.finish(output, callback, "/dashboard/tools/spceditor.jsp");
		
	}
	
//	@GET
//	@Produces("application/json")
//	@Path("bmccollision")
//	public Response bmccollision(@QueryParam("callback") String callback,@QueryParam("output") String output,@Context HttpHeaders headers, @Context UriInfo uriInfo, @Context HttpServletRequest hReq){
//		EntityResponse response = new EntityResponse("bmccollision", null, uriInfo, headers, hReq);
//		try {
//			String result = DuplicateBMCFqdnAudit.getInstance().retrieveBMCFqdnCollection();
//			response.setStatusMessage(PaasStatus.OK, result);
//		} catch (Exception e) {
//			response.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//		return response.finish("json", null, null);
//	}
}

