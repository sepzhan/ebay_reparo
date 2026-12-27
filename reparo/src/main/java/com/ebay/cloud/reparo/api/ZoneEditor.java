package com.ebay.cloud.reparo.api;

import java.util.ArrayList;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.GET;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.PathParam;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;
import org.apache.commons.lang.Validate;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cms.CMSVrf;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationPolicy;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationPolicy.TypeEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.zoneeditor.ZoneEditorHelper;

@Path ("/zoneeditor")
public class ZoneEditor {

	/**
	 * List of all the availability zones and Segmentation zone under it
	 * 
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
	@GET
	@Path("/overview")
	@Produces("application/json")
	public Response zoneeditor(
			@QueryParam("output") String output, 
			@QueryParam("callback") String callback, 
			@Context HttpHeaders headers, 
			@Context HttpServletRequest request, 
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("zoneeditor", null, uriInfo, headers, request);
		try {
			ZoneEditorHelper helper = new ZoneEditorHelper();
			EntityResult zoneResult = helper.allAvailabilityZone(r.getUser());
			r.setResult(zoneResult);
			r.setLabel("avialabilityzone");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "SKU editor failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
	}

	/**
	 * Adding new availability zone
	 *
	 * @param availabilityzone Unique availability zone name to be added
	 * @param availabilityregion New zone to region it belongs to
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
	@Path("availabilityzone/{availabilityzone}/{availabilityregion}")
	@Produces("application/json")
	public Response availabilityzone(
			@PathParam("availabilityzone") String availabilityzone,
			@PathParam("availabilityregion") String availabilityregion,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		LOG.DEBUG(this, "Reached creating new availability zone");
		EntityResponse r = new EntityResponse("availabilityzone", null, uriInfo, headers, request);
		try {
			Validate.notEmpty(availabilityzone, "Avaialability Zone name cannot be empty");
			Validate.notEmpty(availabilityregion, "Region cannot be empty");
			boolean isUnique = CMSVrf.isEntityUnique(availabilityzone, "AvailabilityZone", r.getUser());
			boolean azcreated = false;
			String message = null;
			if (isUnique) {
				azcreated = CMSVrf.createAvailabilityZone(availabilityzone, availabilityregion);
				if (!azcreated) {
					message = "Failed to add new Availability Zone - " + availabilityzone;
				}
			} else {
				message = "Availability Zone name already existis in CMS -  " + availabilityzone;
			}
			ZoneEditorHelper helper = new ZoneEditorHelper();
			EntityResult zoneResult = helper.allAvailabilityZone(r.getUser());
			r.setResult(zoneResult);
			if (!azcreated) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(message);
			} else {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Successfully created Availability Zone " + availabilityzone);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to create new availability zone " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
		}
		return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
	}

	/**
	 * UI to see segmentation zone details by segmentation zone name
	 *
	 * @param segzone Id of the segmentationz zone we would like to see more details
	 * @param action It can be either view or edit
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
	@Path("segmentationzone/{segzone}/action/{action}")
	@Produces("application/json")
	public Response editsegmentationzone(
			@PathParam("segzone") String segzone,
			@PathParam("action") String action,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("editsegmentationzone", null, uriInfo, headers, request);
		try {
			Validate.notEmpty(segzone, "Segmentation Zone name cannot be emtpy");
			Validate.notEmpty(action, "Action cannot be emtpy");
			if ("edit".equalsIgnoreCase(action) || "view".equalsIgnoreCase(action)) {
				ZoneEditorHelper helper = new ZoneEditorHelper();
				EntityResult segmentationZone = helper.SegmentationZone(segzone, action, r.getUser());
				r.setResult(segmentationZone);
				r.getStatus().setStatusCode(PaasStatus.OK);
				return r.finish(output, callback, "/dashboard/tools/editsegmentationzone.jsp");
			} else if("delete".equalsIgnoreCase(action)) {
				boolean deleteSegzone = CMSVrf.deleteSegmentationZoneAndPolicy(r.getUser(), segzone);
				ZoneEditorHelper helper = new ZoneEditorHelper();
				EntityResult zoneResult = helper.allAvailabilityZone(r.getUser());
				r.setResult(zoneResult);
				if (!deleteSegzone) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Failed to delete Segmentation zone - " + segzone);
				} else {
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("Successfully deleted Segmentation Zone - " + segzone);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Segmentation zone action : " + action + " failed");
			return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
		}
		return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
	}

	/**
	 * To add new segmentation zone and 4 segmentation policies linked to this zone from UI
	 *
	 * @param segzoneid Unique zone id to be added
	 * @param availzoneid Existing availability zone to which this zone need to be linked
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
	@Path("segmentationzone/{segzoneid}/availabilityzone/{availzoneid}")
	@Produces("application/json")
	public Response segmentationzone(
			@PathParam("segzoneid") String segzoneid,
			@PathParam("availzoneid") String availzoneid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		LOG.DEBUG(this, "Reached creating new segmentation zone");
		EntityResponse r = new EntityResponse("segmentationzone", null, uriInfo, headers, request);
		try {
			Validate.notEmpty(segzoneid, "Segmentation Zone name cannot be empty");
			Validate.notEmpty(availzoneid, "Availability Zone name cannot be empty");
			ZoneEditorHelper helper = new ZoneEditorHelper();
			Entity segmentationObject = new Entity(Entity.CMS_SERVICE, "SegmentationZone", segzoneid);
			boolean segzonecreated = helper.addSegmentationZone(request, availzoneid, segzoneid,
					segmentationObject, r.getUser());
			if (!segzonecreated) {
				String message = "Failed to create segmentation zone";
				if (segmentationObject.contains("message")) {
					message = segmentationObject.get("message");
				}
				//all the drop downs
				EntityResult availableVRFs = CMSVrf.getAllVRFs();
				EntityResult availableSegZones = CMSVrf.getSegmentationZones(r.getUser(), availzoneid);
				//Enum types that policies supports
				List <Entity> policyTypes = new ArrayList <Entity> ();
				for (TypeEnum type: SegmentationPolicy.TypeEnum.values()) {
					policyTypes.add(new Entity(Entity.CMS_SERVICE, "policytypes", type.getValue()));
				}
				if (policyTypes != null && policyTypes.size() > 0) {
					segmentationObject.addChildren("types", policyTypes);
				}
				if (availableVRFs != null && availableVRFs.getTotalNum() > 0) {
					segmentationObject.addChildren("vrfs", availableVRFs.getResult());
				}
				if (availableSegZones != null && availableSegZones.getTotalNum() > 0) {
					segmentationObject.addChildren("segzones", availableSegZones.getResult());
				}

				EntityResult segmentationZoneResult = new EntityResult();
				segmentationZoneResult.setResult(segmentationObject);
				r.setResult(segmentationZoneResult);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(message);
				return r.finish(output, callback, "/dashboard/tools/newsegmentationzone.jsp");
			} else {
				EntityResult zoneResult = helper.allAvailabilityZone(r.getUser());
				r.setResult(zoneResult);
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Successfully created Segmentation Zone - " + segzoneid + " and linked to Availability Zone - " + availzoneid);
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failed to create new availability zone " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
		}
		return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
	}

	/**
	 * UI page where we can edit the policy details
	 *
	 * @param policy policy id we would like to edit
	 * @param action action to be performed edit
	 * @param output   Optional output type: json | html (default)
	 * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return UI page to edit the policy details
	 */
	@GET
	@Path("segmentationpolicy/{policy}")
	@Produces("application/json")
	public Response segmentationpolicy(
			@PathParam("policy") String policy,
			@PathParam("action") String action,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("segmentationpolicy", null, uriInfo, headers, request);
		try {
			ZoneEditorHelper helper = new ZoneEditorHelper();
			EntityResult segmentationPolicy = helper.SegmentationPolicy(policy, r.getUser());
			r.setResult(segmentationPolicy);
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Segmentation zone action : " + action + " failed");
			return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
		}
		return r.finish(output, callback, "/dashboard/tools/segmentationpolicy.jsp");
	}

	/**
	 * API to update and delete the policy from UI
	 *
	 * @param policyid Id for which the policy needs to be updated
	 * @param action Upate or delete can be performed
	 * @param output   Optional output type: json | html (default)
	 * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo URI information for the request
	 * @response.representation.200.mediaType application/json
	 * @return returns the zoneeditor list page
	 */
	@POST
	@Path("segmentationpolicy/{policyid}/{action}") //action : create/update/delete
	@Produces("application/json")
	public Response segmentationPolicy(
			@PathParam("policyid") String policyid,
			@PathParam("action") String action,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("segmentationPolicy", null, uriInfo, headers, request);
		try {
			Validate.notEmpty(policyid, "Segmentation Policy Id cannot be empty");
			Validate.notEmpty(action, "Action cannot be emtpty");
			boolean actionCompleted = false;
			ZoneEditorHelper helper = new ZoneEditorHelper();
			if ("delete".equalsIgnoreCase(action)) {
				actionCompleted = CMSVrf.deleteSegmentationPolicy(r.getUser(), policyid);
				if (actionCompleted) {
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("Successfully deleted segmentation policy - " + policyid);
				} else {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Failed to delete segmentation policy - " + policyid);
				}
			} else if ("create".equalsIgnoreCase(action)) {

			} else if ("update".equalsIgnoreCase(action)) {
				EntityResult res = new EntityResult();
				actionCompleted = helper.updateSegmentationPolicy(request, policyid, res, r.getUser());
				if (actionCompleted) {
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("Successfully updated segmentation policy - " + policyid);
				} else {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					if (res.getTotalNum() > 0 && res.getFirst().contains("error")) {
						r.getStatus().setMessage("Error - " + res.getFirst().get("error"));
					} else {
						r.getStatus().setMessage("Error updating segmentation policy");
					}
					r.setResult(res);
					return r.finish(output, callback, "/dashboard/tools/segmentationpolicy.jsp");
				}
			}
			//to return to the list page
			EntityResult zoneResult = helper.allAvailabilityZone(r.getUser());
			r.setResult(zoneResult);
			r.setLabel("avialabilityzone");
		} catch (Exception e) {
			LOG.ERROR(this, e, "delete segmentation policy failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
		}
		return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
	}

	/**
	 * UI to enter new policy details to an existing segmentation page
	 *
	 * @param zoneid Existing segmentation zone id to which a new policy needs to be added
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
	@Path("addpolicytozone/segmentationzone/{zoneid}")
	@Produces("application/json")
	public Response segmentationpolicy(
			@PathParam("zoneid") String zoneid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("segmentationpolicy", null, uriInfo, headers, request);
		try {
			Entity segEntity = new Entity(Entity.CMS_SERVICE, "SegmentationPolicy", "SegmentationPolicy");
			segEntity.set(StateConstants.SEGMENTATION_ZONE, zoneid);
			Validate.notEmpty(zoneid, "Segmentation zone cannot be emtpy");
			EntityResult availableVRFs = CMSVrf.getAllVRFs();
			EntityResult availableSegZones = CMSVrf.getAllSegmentationZones();
			if (availableVRFs != null && availableVRFs.getTotalNum() > 0) {
				segEntity.addChildren("vrfs", availableVRFs.getResult());
			}
			if (availableSegZones != null && availableSegZones.getTotalNum() > 0) {
				segEntity.addChildren("segzones", availableSegZones.getResult());
			}
			//Enum types that policies supports
			List<Entity> policyTypes = new ArrayList<Entity>();
			for(TypeEnum type : SegmentationPolicy.TypeEnum.values()) {
				policyTypes.add(new Entity(Entity.CMS_SERVICE, "policytypes", type.getValue()));
			}
			if (policyTypes != null && policyTypes.size() > 0) {
				segEntity.addChildren("PolicyTypes", policyTypes);
			}
			EntityResult segResult = new EntityResult();
			segResult.setResult(segEntity);
			r.setResult(segResult);
			r.setLabel("avialabilityzone");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Segmentation zone failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/newsegmentationpolicy.jsp");
	}

	/**
	 * Add new policy to an existing segmentation zone from UI
	 *
	 * @param zoneid Segmentation Zone to which this policy will be added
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
	@Path("addpolicytozone/segmentationzone/{zoneid}")
	@Produces("application/json")
	public Response addsegmentationpolicy(
			@PathParam("zoneid") String zoneid,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("segmentationzone", null, uriInfo, headers, request);
		try {
			Entity segEntity = new Entity(Entity.CMS_SERVICE, "segmentationzone", zoneid);
			Validate.notEmpty(zoneid, "Segmentation zone cannot be emtpy");
			segEntity.set("segmentationzone", zoneid);
			ZoneEditorHelper helper = new ZoneEditorHelper();
			EntityResult res = new EntityResult();
			boolean updatesuccess = helper.updateSegmentationZone(request, zoneid, segEntity, r.getUser(), segEntity);
			//if it fails
			if (!updatesuccess) {
				String message = "Failed to create segmentation policy";
				if (segEntity.contains("message")) {
					message = segEntity.get("message");
				}
				EntityResult availableVRFs = CMSVrf.getAllVRFs();
				EntityResult availableSegZones = CMSVrf.getAllSegmentationZones();
				if (availableVRFs != null && availableVRFs.getTotalNum() > 0) {
					segEntity.addChildren("vrfs", availableVRFs.getResult());
				}
				if (availableSegZones != null && availableSegZones.getTotalNum() > 0) {
					segEntity.addChildren("segzones", availableSegZones.getResult());
				}
				//Enum types that policies supports
				List<Entity> policyTypes = new ArrayList<Entity>();
				for(TypeEnum type : SegmentationPolicy.TypeEnum.values()) {
					policyTypes.add(new Entity(Entity.CMS_SERVICE, "policytypes", type.getValue()));
				}
				if (policyTypes != null && policyTypes.size() > 0) {
					segEntity.addChildren("PolicyTypes", policyTypes);
				}
				res.setResult(segEntity);
				r.setResult(res);
				r.setLabel("avialabilityzone");
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage(message);
				return r.finish(output, callback, "/dashboard/tools/newsegmentationpolicy.jsp");
			} else {
				//to return to the list page
				EntityResult zoneResult = helper.allAvailabilityZone(r.getUser());
				r.setResult(zoneResult);
				r.setLabel("avialabilityzone");
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Successfuly created new policy and linked to segmentation zone- "+zoneid);
				return r.finish(output, callback, "/dashboard/tools/zoneeditor.jsp");
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Segmentation zone failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
	}

	/**
	 * UI to enter details for adding new segmentation zone
	 *
	 * @param azone Existing availability zone to which new segmentation zone would be linked
	 * @param output   Optional output type: json | html (default)
	 * @param callback   The JSON callback method to be returned with the response object (optional)
	 * @param headers Raw HTTP headers for the request. Typically include:
	 *                - Content-Type: application/json
	 *                - X-Auth-Token or X-EBAY-TF-AUTHORIZATION for authentication
	 * @param request
	 * @param uriInfo
	 * @response.representation.200.mediaType application/json
	 * @return Zone editor list page
	 */
	@GET
	@Path("segmentationzone/availabilityzone/{azone}")
	@Produces("application/json")
	public Response segmentationzone(
			@PathParam("azone") String azone,
			@QueryParam("output") String output,
			@QueryParam("callback") String callback,
			@Context HttpHeaders headers,
			@Context HttpServletRequest request,
			@Context UriInfo uriInfo) {
		EntityResponse r = new EntityResponse("segmentationzone", null, uriInfo, headers, request);
		try {
			Entity segEntity = new Entity(Entity.CMS_SERVICE, "SegmentationZones", "SegmentationZones");
			Validate.notEmpty(azone, "Availability zone cannot be emtpy");
			EntityResult availableVRFs = CMSVrf.getAllVRFs();
			EntityResult availableSegZones = CMSVrf.getSegmentationZones(r.getUser(), azone);
			//Enum types that policies supports
			List <Entity> policyTypes = new ArrayList <Entity> ();
			for (TypeEnum type: SegmentationPolicy.TypeEnum.values()) {
				policyTypes.add(new Entity(Entity.CMS_SERVICE, "policytypes", type.getValue()));
			}
			if (policyTypes != null && policyTypes.size() > 0) {
				segEntity.addChildren("types", policyTypes);
			}
			segEntity.set("availabilityzone", azone);
			if (availableVRFs != null && availableVRFs.getTotalNum() > 0) {
				segEntity.addChildren("vrfs", availableVRFs.getResult());
			}
			if (availableSegZones != null && availableSegZones.getTotalNum() > 0) {
				segEntity.addChildren("segzones", availableSegZones.getResult());
			}
			EntityResult segResult = new EntityResult();
			segResult.setResult(segEntity);
			r.setResult(segResult);
			r.setLabel("avialabilityzone");
			r.getStatus().setStatusCode(PaasStatus.OK);
		} catch (Exception e) {
			LOG.ERROR(this, e, "Segmentation zone failed: " + uriInfo.getPath());
			return r.finish(output, callback, "/dashboard/tools/index.jsp", e);
		}
		return r.finish(output, callback, "/dashboard/tools/newsegmentationzone.jsp");
	}
}

