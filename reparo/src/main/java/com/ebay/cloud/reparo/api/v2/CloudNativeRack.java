package com.ebay.cloud.reparo.api.v2;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.sql.Date;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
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
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.Racks;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager;
import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeAssetDAO;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeAssetDo;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeRackDAO;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeRackDo;
import com.ebay.cloud.reparo.index.ESIndexManager;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.nova.phantom.AggregateData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

@Path("/v2/cloudnative")
public class CloudNativeRack {
//	/**
//	 * List Hypervisors with Specified Aggregate
//	 *
//	 * @author xingczhang
//	 * @return
//	 */
//	@GET
//	@Path("/hypervisor/{aggregate}")
//	@Produces("application/json")
//	public Response getHypervisorsByAggregate(@PathParam("aggregate") final String aggregate,
//			@QueryParam("page") String page, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("CloudNative", aggregate, uriInfo, headers, request);
//
//		try {
//			List<AggregateData> aggregateDataList = PhantomManager.getInstance().getHypervisorsByAggregate(aggregate);
//			List<Entity> entities = AggregateData.toEntities(aggregateDataList);
//			EntityResult result = new EntityResult();
//			result.setResult(entities);
//			r.setResult(result);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//
//		r.setLabel(aggregate);
//		return r.finish("json", callback, null);
//	}

//	/**
//	 * Add Aggregate to Hypervisors, or Remove Hypervisors from Aggregate
//	 *
//	 * @author xingczhang
//	 * @return
//	 */
//	@POST
//	@Path("/hypervisor/{aggregate}")
//	@Consumes(MediaType.APPLICATION_JSON)
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response updateHypervisorAggregate(@PathParam("aggregate") final String aggregate, String payload,
//			@QueryParam("page") String page, @QueryParam("output") String output,
//			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
//			@Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("CloudNative", aggregate, uriInfo, headers, request);
//
//		try {
//			if (!r.hasPermission(request, true)) {
//				throw new Exception("403 Forbidden, not admin user: " + r.getUser());
//			}
//
//			if (!StringUtils.equalsIgnoreCase(aggregate, StateConstants.CLOUD_NATIVE_AGGREGATE)) {
//				throw new Exception("403 Forbidden, aggregate not supported(cloud-native): " + aggregate);
//			}
//
//			Entity entity = new Entity("UpdateHypervisorAggregate", "UpdateHypervisorAggregate", aggregate);
//
//			JSONObject payloadInJson = JSONObject.fromObject(payload);
//
//			List<String> hypervisors = PhantomManager.getInstance().updateHypervisorAggregate(aggregate,
//					JSONArray.toList(payloadInJson.getJSONArray("hypervisors"), String.class),
//					payloadInJson.getString("action"));
//
//			entity.set("hypervisors", JacksonUtil.toJSon(hypervisors));
//
//			EntityResult result = new EntityResult();
//			List<Entity> entities = new ArrayList<>();
//			entities.add(entity);
//			result.setResult(entities);
//			r.setResult(result);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//
//		r.setLabel(aggregate);
//		return r.finish("json", callback, null);
//	}

	/**
	 * Register/Unregister one rack to/from Cloud
	 * Native(CLOUDNATIVE/UNCLOUDNATIVE)
	 *
	 * @author xingczhang
	 * @return
	 */
	@POST
	@Path("/rack/{rackId}/{cloudNative}")
	@Produces(MediaType.APPLICATION_JSON)
	public Response updateRackCloudNative(@PathParam("rackId") String rackId,
			@PathParam("cloudNative") final CloudNativeTagType cloudNative, @QueryParam("page") String page,
			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
			@Context HttpServletRequest request, @Context UriInfo uriInfo) throws UnsupportedEncodingException {
		EntityResponse r = new EntityResponse("CloudNative", rackId, uriInfo, headers, request);
		String message = "";
		try {
			if (!StateServer.getInstance().isHealthy(r)) {
				return r.finish("json", callback, null);
			}

			if (!r.hasPermission(request, true)) {
				throw new Exception("403 Forbidden, not admin user: " + r.getUser());
			}

			rackId = rackId.trim().replaceAll(" +", " ").toUpperCase();
			while (rackId.endsWith(".") || rackId.endsWith(",")) {
				rackId = rackId.substring(0, rackId.length() - 1);
			}

			if (Validator.isLocation(rackId.toUpperCase())) {
				rackId = Validator.getRack(rackId.toUpperCase());
				if (rackId != null) {
					rackId = rackId.toUpperCase();
				}
			}
			if (!Validator.isRack(rackId)) {
				throw new IllegalArgumentException("Not valid rack id or location: " + rackId);
			}

			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();

			if (cloudNative == CloudNativeTagType.PREDEFINEDCLOUDNATIVE) {
				if (StateServer.getInstance().isHealthy(r)) {
					EntityResult entityResult = StateServer.getInstance().rack(rackId.trim(), true,
							StateServer.SOURCE.DEFAULT);
					Entity rack = entityResult.getSingle();
					if (rack == null) {
						throw new IllegalArgumentException("Rack not found in CMS: " + rackId);
					}
					JobUtil.checkAdvisoryLocks(rack);
					Racks.rackExtensions(r.getSource(), rack);
					entities.add(rack);
				}
			}

			Entity e = CloudNativeRackManager.instance().updateRackCloudNative(r, rackId, cloudNative);
			entities.add(e);

			switch (cloudNative) {
			case UNCLOUDNATIVE:
				message = "Successfully deregistered rack from cloud native";
				break;
			case CLOUDNATIVE:
				message = "Successfully registered rack to cloud native";
				break;
			case PREDEFINEDCLOUDNATIVE:
				message = "Successfully predefine rack as cloud native";
				break;
			case UNPREDEFINEDCLOUDNATIVE:
				message = "Successfully remove rack from predefined cloud native";
				break;
			default:
				break;
			}
			message += ": " + rackId;

			result.setResult(entities);
			r.setResult(result);
			r.setStatusMessage(PaasStatus.OK, message);

			try {
				if (MessagingManager.isAvailable()) {
					MessagingManager.getInstance().send(MessagingManager.CATEGORY.cloudnative,
							MessagingManager.TYPE.RACK, rackId,
							String.format("Action on Rack[ %s ]: %s", rackId, message), r.getUser());
				}
			} catch (Exception e2) {
			}

		} catch (Exception e) {
			message = "Failed to update rack due to: " + e.getMessage();
			LOG.ERROR(this, e, message);

			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, message);
		}
		r.setLabel(rackId);
		if (StringUtils.equalsIgnoreCase("json", output)) {
			return r.finish("json", callback, null);
		}

		if (StringUtils.isBlank(page)) {
			page = "/racks/" + rackId + "?redirectMessage=" + URLEncoder.encode(message, "UTF-8");
		} else {
			page += "?redirectMessage=" + URLEncoder.encode(message, "UTF-8");
		}
		return r.redirectSeeOther(page);
	}

//	/**
//	 * Check whether one rack is cloud native
//	 *
//	 */
//	@GET
//	@Path("/rack/{rackId}")
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response isRackCloudNative(@PathParam("rackId") final String rackId, @QueryParam("page") String page,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("CloudNative", rackId, uriInfo, headers, request);
//
//		try {
//			if (!StateServer.getInstance().isHealthy(r)) {
//				return r.finish("json", callback, null);
//			}
//
//			Entity e = new Entity("CloudNativeRack", "isRackCloudNative", rackId);
//			Boolean isRackCloudNative = CloudNativeRackManager.instance().isRackCloudNative(rackId);
//			e.set(StateConstants.CLOUD_NATIVE, Boolean.toString(isRackCloudNative));
//
//			EntityResult result = new EntityResult();
//			List<Entity> entities = new ArrayList<>();
//			entities.add(e);
//			result.setResult(entities);
//			r.setResult(result);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//		} catch (Exception e) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//
//		r.setLabel(rackId);
//		return r.finish("json", callback, null);
//	}
//
//	/**
//	 * Check whether one asset is cloud native
//	 *
//	 */
//	@GET
//	@Path("/asset/{assetId}")
//	@Produces(MediaType.APPLICATION_JSON)
//	public Response isAssetCloudNative(@PathParam("assetId") final String assetId, @QueryParam("page") String page,
//			@QueryParam("output") String output, @QueryParam("callback") String callback, @Context HttpHeaders headers,
//			@Context HttpServletRequest request, @Context UriInfo uriInfo) {
//		EntityResponse r = new EntityResponse("CloudNative", assetId, uriInfo, headers, request);
//
//		try {
//			if (!StateServer.getInstance().isHealthy(r)) {
//				return r.finish("json", callback, null);
//			}
//
//			Entity e = new Entity("CloudNativeAsset", "isAssetCloudNative", assetId);
//			Boolean isAssetCloudNative = CloudNativeRackManager.instance().isAssetCloudNative(assetId);
//			e.set(StateConstants.CLOUD_NATIVE, Boolean.toString(isAssetCloudNative));
//
//			EntityResult result = new EntityResult();
//			List<Entity> entities = new ArrayList<>();
//			entities.add(e);
//			result.setResult(entities);
//			r.setResult(result);
//			r.getStatus().setStatusCode(PaasStatus.OK);
//
//		} catch (Exception e) {
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
//		}
//
//		r.setLabel(assetId);
//		return r.finish("json", callback, null);
//	}

	/**
	 * Register/Unregister one rack to/from Cloud
	 * Native(CLOUDNATIVE/UNCLOUDNATIVE)
	 *
	 * @author xingczhang
	 * @return
	 */
	@POST
	@Path("/asset/{rackId}/{assetId}/{cloudNative}")
	@Produces(MediaType.APPLICATION_JSON)
	public Response updateAssetCloudNative(@PathParam("rackId") final String rackId,
			@PathParam("assetId") final String assetId, @PathParam("cloudNative") final CloudNativeTagType cloudNative,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) throws UnsupportedEncodingException {
		EntityResponse r = new EntityResponse("CloudNative", assetId, uriInfo, headers, request);
		String message = null;
		try {
			if (!StateServer.getInstance().isHealthy(r)) {
				return r.finish("json", callback, null);
			}

			if (!r.hasPermission(request, true)) {
				throw new Exception("403 Forbidden, not admin user: " + r.getUser());
			}

			Entity e = CloudNativeRackManager.instance().updateAssetCloudNative(r, rackId, assetId, cloudNative);

			EntityResult result = new EntityResult();
			List<Entity> entities = new ArrayList<>();
			entities.add(e);
			result.setResult(entities);
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			switch (cloudNative) {
			case UNCLOUDNATIVE:
				message = "Successfully deregistered asset from cloud native";
				break;
			case FORCEUNCLOUDNATIVE:
				message = "Successfully deregistered asset from cloud native, and marked as FORCEUNCLOUDNATIVE";
				break;
			case CLOUDNATIVE:
				message = "Successfully registered asset to cloud native";
				break;
			default:
				break;
			}
		} catch (Exception e) {
			message = "Failed to update asset due to: " + e.getMessage();
			LOG.ERROR(this, e, message);

			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, message);
		}
		r.setLabel(assetId);
		if (StringUtils.equalsIgnoreCase("json", output)) {
			return r.finish("json", callback, null);
		}
		return r.redirectSeeOther(PaasContext.getProperty("reparo.uri") + "/reparo/assets/" + rackId + "/" + assetId
				+ "?redirectMessage=" + URLEncoder.encode(message, "UTF-8"));
	}

	@GET
	@Path("/rack/resourcedistribution/{resourceName}")
	@Produces(MediaType.APPLICATION_JSON)
	public Response getRackResourceDistribution(@PathParam("resourceName") String resourceName,
			@QueryParam("filter") String filter, @QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("CloudRacks", "CloudRacks", uriInfo, headers, request);

		try {
			if (!StateServer.getInstance().isHealthy(r)) {
				return r.finish("json", callback, null);
			}

			EntityResult result = new EntityResult();
			List<Entity> entities = CloudNativeRackManager.instance().getRackResourceDistribution(resourceName)
					.toEntities(StringUtils.equalsIgnoreCase(filter, "onlyTopResource"));
			result.setResult(entities);

			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		return r.finish("json", callback, null);
	}

	@POST
	@Path("/rack/resourcedistribution/expire")
	@Produces(MediaType.APPLICATION_JSON)
	public Response expireCachedRackResourceDistribution(@QueryParam("filter") String filter,
			@QueryParam("page") String page, @QueryParam("output") String output,
			@QueryParam("callback") String callback, @Context HttpHeaders headers, @Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("CloudRacks", "CloudRacks", uriInfo, headers, request);

		try {
			if (!AuthManager.getInstance().isSU(r.getUser())) {
				throw new Exception("403 Forbidden, not super user: " + r.getUser());
			}

			CloudNativeRackManager.expireCachedRackResourceDistribution();
			r.getStatus().setStatusCode(PaasStatus.OK);

		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}

		return r.finish("json", callback, null);
	}
}
