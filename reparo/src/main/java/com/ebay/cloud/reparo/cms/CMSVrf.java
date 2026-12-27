package com.ebay.cloud.reparo.cms;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.net.util.SubnetUtils;
import org.apache.commons.net.util.SubnetUtils.SubnetInfo;

import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.cms.typsafe.service.CMSClientContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.cmsmodel.AvailabilityZone;
import com.ebay.cloud.reparo.cms.cmsmodel.NetworkAddress;
import com.ebay.cloud.reparo.cms.cmsmodel.Region;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationPolicy;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationPolicy.TypeEnum;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationZone;
import com.ebay.cloud.reparo.cms.cmsmodel.Subnet;
import com.ebay.cloud.reparo.cms.cmsmodel.VRF;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate.Counters;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.log.TrackLOG;

public class CMSVrf {
	public enum SEGMENTATION_POLICY {
		VRF, SUBNET, SEGMENTATIONZONE
	};

	public static CMSClientContext buildContext(String user, String msg) {
		CMSClientContext context = new CMSClientContext();
		context.setComment(user + "@ebay.com:reparo - " + msg);
		context.setUser(user);
		return context;
	}

	public static boolean createAvailabilityZone(String availabilityzone, String region) {
		try {
			CMSClientContext context = buildContext(availabilityzone, "Creating Availability Zone");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder toqueryStr = new StringBuilder();
			toqueryStr.append("Region[@resourceId=\"");
			toqueryStr.append(region);
			toqueryStr.append("\"]{@resourceId}");
			ICMSEntity regionEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
			if (regionEntity == null) {
				LOG.ERROR(CMSCreate.class, "Failed to find the region: " + region);
				return false;
			}

			AvailabilityZone az = new AvailabilityZone();
			az.setResourceId(availabilityzone);
			az.setManagedBy(StateConstants.MANAGEDBY_Reparo);

			Region regEntity = new Region();
			regEntity.set_id(regionEntity.get_id());
			az.setRegion(regEntity);
			ICMSEntity azEntity = cmsClient.createEntity(az, context);
			if (azEntity != null && azEntity.hasField("_oid")) {
				LOG.INFO(CMSVrf.class, "Created AvailabilityZone on region: " + region);
				Counters.CMSUpdates.increment();
				return true;
			}
		} catch (Exception e) {
			LOG.ERROR(CMSVrf.class, "Error Creating Availability Zone: " + availabilityzone + " : " + e.getMessage());
			Counters.CMSFailures.increment();
		}

		return false;
	}

	public static boolean createSegmentationZone(String user, String szid, String azid) { 
		try {
			CMSClientContext context = buildContext(szid, "Creating Segmentation Zone");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder toqueryStr = new StringBuilder();
			toqueryStr.append("AvailabilityZone[@resourceId=\"");
			toqueryStr.append(azid);
			toqueryStr.append("\"]{@resourceId}");
			ICMSEntity azEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);
			if (azEntity == null) {
				LOG.ERROR(CMSCreate.class, "Failed to find availability zone: " + azid);
				return false;
			}

			//create new segmentation zone
			SegmentationZone sz = new SegmentationZone();
			sz.setResourceId(szid);
			ICMSEntity szEntity = cmsClient.createEntity(sz, context);
			if (szEntity == null || !szEntity.hasField("_oid")) {
				LOG.INFO(CMSVrf.class, "Failed to create SegmentationZone: " + szid);
				return false;
			}

			//add relationship 
			cmsClient.createRelationship(azEntity, "segmentationZones", szEntity, context);

			LOG.INFO(CMSVrf.class, "Created SegmentationZone: " + szid + " and linked to availabilityzone: " + azid);
			Counters.CMSUpdates.increment();
			return true;
		} catch (Exception e) {
			LOG.ERROR(CMSVrf.class, "Error Creating SegmentationZone for: " + azid + " : " + e.getMessage());
			Counters.CMSFailures.increment();
		}

		return false;
	}

	public static boolean createSegmentationPolicy(String segmentationZone, String segmentationPolicy,
		String segmentationType, String childAttrName, List < String > childAttrVal, String user) {
		try {
			CMSClientContext context = buildContext(segmentationPolicy, "Create Segmentation Policy");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			SegmentationPolicy sp = new SegmentationPolicy();
			sp.setResourceId(segmentationPolicy);
			sp.setType(TypeEnum.fromString(segmentationType));
			
			if (StateConstants.VRF.equalsIgnoreCase(childAttrName)) {
				ICMSEntity vrfEntity = getVRF(childAttrVal.get(0));
				if (vrfEntity != null) {
					VRF vrf = new VRF();
					vrf.set_id(vrfEntity.get_id());
					sp.setVrf(vrf);
				}
			} else if (StateConstants.SUBNETS.equalsIgnoreCase(childAttrName)) {
				List < Subnet > subnetlist = new ArrayList < Subnet > ();
				for (String subnet: childAttrVal) {
					ICMSEntity subnetEntity = getSubnet(subnet);
					if (subnetEntity != null) {
						Subnet snet = new Subnet();
						TrackLOG.TrackLogger().track(CMSVrf.class, "subnet", String.format("subnet creation %s", subnetEntity.get_id()));
						snet.set_id(subnetEntity.get_id());
						subnetlist.add(snet);
					} else {
						subnetEntity = createSubnet(subnet, user);
						if (subnetEntity != null) {
							Subnet snet = new Subnet();
							TrackLOG.TrackLogger().track(CMSVrf.class, "subnet", String.format("subnet creation %s", subnetEntity.get_id()));
							snet.set_id(subnetEntity.get_id());
							subnetlist.add(snet);
						}
					}
				}
				sp.setSubnets(subnetlist);
			} else if (StateConstants.SEGMENTATION_ZONE.equalsIgnoreCase(childAttrName)) {
				ICMSEntity segzoneEntity = getSegmentationZone(childAttrVal.get(0));
				if (segzoneEntity != null) {
					SegmentationZone szone = new SegmentationZone();
					szone.set_id(segzoneEntity.get_id());
					List < SegmentationZone > zonelist = new ArrayList < SegmentationZone > ();
					zonelist.add(szone);
					sp.setRelatedZones(zonelist);
				}
			}

			ICMSEntity segpolicyEntity = cmsClient.createEntity(sp, context);
			if (segpolicyEntity == null || !segpolicyEntity.hasField("_oid")) {
				LOG.INFO(CMSVrf.class, "Failed to create SegmentationPolicy: " + segmentationPolicy);
				return false;
			}
			LOG.INFO(CMSVrf.class, "Created SegmentationPolicy on: " + segmentationZone);
			Counters.CMSUpdates.increment();
			return true;
		} catch (Exception e) {
			LOG.ERROR(CMSVrf.class, "Error Creating SegmentationPolicy for: " + segmentationPolicy + " : " + e.getMessage());
			Counters.CMSFailures.increment();
		}
		return false;
	}

	private static ICMSEntity getVRF(String vrfid) throws Exception {
		CMSClientContext context = buildContext(vrfid, "Get VRF Details");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		StringBuilder toqueryStr = new StringBuilder();
		toqueryStr.append("VRF[@resourceId=\"");
		toqueryStr.append(vrfid);
		toqueryStr.append("\"]{@resourceId}");
		return cmsClient.getSingleEntity(toqueryStr.toString(), context);
	}

	public static EntityResult getAllVRFs() {
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			String query = "VRF";
			r.setMetadata("CMS-Query", query);
			List < Entity > entities = cmsClient.search(query, "resourceId");
			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(CMSVrf.class, e, "Failure querying VRFs");
		}
		return null;
	}

	private static ICMSEntity getSegmentationZone(String szid) throws Exception {
		CMSClientContext context = buildContext(szid, "Get SegmentationZone Details");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		StringBuilder toqueryStr = new StringBuilder();
		toqueryStr.append("SegmentationZone[@resourceId=\"");
		toqueryStr.append(szid);
		toqueryStr.append("\"]{@resourceId}");
		return cmsClient.getSingleEntity(toqueryStr.toString(), context);
	}

	public static ICMSEntity getSubnet(String subnetid) throws Exception {
		CMSClientContext context = buildContext(subnetid, "Get Subnet Details");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
		StringBuilder toqueryStr = new StringBuilder();
		toqueryStr.append("Subnet[@resourceId=\"");
		toqueryStr.append(subnetid);
		toqueryStr.append("\"]{@resourceId}");
		return cmsClient.getSingleEntity(toqueryStr.toString(), context);
	}

	public static boolean updateSegmentationPolicy(String spname, String childAttrName, List < String >
		childAttrVal) {
		//Update segmentation policy with child attr values
		return false;
	}

	public static EntityResult getAvailabilityZone() {
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AvailabilityZone{@resourceId,@_createtime,@_lastmodified,@managedBy}+.");
			queryStr.append("(segmentationZones{@resourceId} ");
			queryStr.append("&& region{@resourceId}) ");
			r.setMetadata("CMS-Query", queryStr.toString());

			List < Entity > entities = cmsClient.search(queryStr.toString(),
				"resourceId");
			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(CMSVrf.class, e, "Failure querying availability zones");
		}
		return null;
	}

	public static EntityResult getSegmentationZones(String user, String availabilityZone) {
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AvailabilityZone[@resourceId=\"");
			queryStr.append(availabilityZone).append("\"]");
			queryStr.append(".segmentationZones");
			/*queryStr.append("{@resourceId}.segmentationPolicies{@resourceId}");
			queryStr.append("+.(subnets{@resourceId} && vrf{@resourceId} &&");
			queryStr.append("segmentationPolicies!SegmentationZone{@resourceId})");*/
			r.setMetadata("CMS-Query", queryStr.toString());

			List < Entity > entities = cmsClient.search(queryStr.toString(),
				"resourceId");
			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(CMSVrf.class, e, "Failure querying segmentation zones for : " + availabilityZone);
		}
		return null;
	}

	public static EntityResult getAllSegmentationZones() {
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			String query = "SegmentationZone";
			r.setMetadata("CMS-Query", query);
			List < Entity > entities = cmsClient.search(query, "resourceId");
			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(CMSVrf.class, e, "Failure querying SegmentationZones");
		}
		return null;
	}

	public static EntityResult getSegmentationPoliciesFromZone(String user, String segmentationZone) { //good
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("SegmentationZone[@resourceId=\"");
			queryStr.append(segmentationZone).append("\"]");
			queryStr.append(".segmentationPolicies");
			queryStr.append("{@resourceId,@type,@_createtime,@_lastmodified}");
			r.setMetadata("CMS-Query", queryStr.toString());

			List < Entity > entities = cmsClient.search(queryStr.toString(),
				"resourceId");
			if (entities != null && entities.size() > 0) {
				r.setResult(entities);
				return r;
			}

		} catch (Exception e) {
			LOG.WARN(CMSVrf.class, e, "Failure querying segmentation policies of: " + segmentationZone);
		}
		return null;
	}

	public static EntityResult getSegmentationPolicy(String user, String segpolicy) { 
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("SegmentationPolicy[@resourceId=\"");
			queryStr.append(segpolicy).append("\"]");
			r.setMetadata("CMS-Query", queryStr.toString());

			List < Entity > entities = cmsClient.search(queryStr.toString(),
				"resourceId");
			Entity segPolicy = new Entity(Entity.CMS_SERVICE, "segmentationpolicy", segpolicy);
			if (entities != null && entities.size() > 0) {
				segPolicy = entities.get(0);
			}

			StringBuilder vrfqueryStr = new StringBuilder();
			vrfqueryStr.append("SegmentationPolicy[@resourceId=\"");
			vrfqueryStr.append(segpolicy).append("\"].vrf");
			r.setMetadata("CMS-Query", vrfqueryStr.toString());
			List < Entity > vrfentity = cmsClient.search(vrfqueryStr.toString(),
				"resourceId");
			if (vrfentity != null && vrfentity.size() > 0) {
				segPolicy.set("childattrname", "VRF");
				for (Entity vrf: vrfentity) {
					if (segPolicy.contains("childattrvalue")) {
						segPolicy.set("childattrvalue", segPolicy.get("childattrvalue") + "," + vrf.getName());
					} else {
						segPolicy.set("childattrvalue", vrf.getName());
					}
				}
			}

			StringBuilder szqueryStr = new StringBuilder();
			szqueryStr.append("SegmentationPolicy[@resourceId=\"");
			szqueryStr.append(segpolicy).append("\"].relatedZones");
			r.setMetadata("CMS-Query", szqueryStr.toString());
			List < Entity > szentity = cmsClient.search(szqueryStr.toString(),
				"resourceId");
			if (szentity != null && szentity.size() > 0) {
				segPolicy.set("childattrname", "SegmentationZone");
				for (Entity zone: szentity) {
					if (segPolicy.contains("childattrvalue")) {
						segPolicy.set("childattrvalue", segPolicy.get("childattrvalue") + "," + zone.getName());
					} else {
						segPolicy.set("childattrvalue", zone.getName());
					}
				}
			}

			StringBuilder subnetsqueryStr = new StringBuilder();
			subnetsqueryStr.append("SegmentationPolicy[@resourceId=\"");
			subnetsqueryStr.append(segpolicy).append("\"].subnets");
			r.setMetadata("CMS-Query", subnetsqueryStr.toString());
			List < Entity > subnetsentity = cmsClient.search(subnetsqueryStr.toString(),
				"resourceId");
			if (subnetsentity != null && subnetsentity.size() > 0) {
				segPolicy.set("childattrname", "Subnets");
				for (Entity subnet: subnetsentity) {
					if (segPolicy.contains("childattrvalue")) {
						segPolicy.set("childattrvalue", segPolicy.get("childattrvalue") + "," + subnet.getName());
					} else {
						segPolicy.set("childattrvalue", subnet.getName());
					}
				}
			}
			r.setResult(segPolicy);
			return r;

		} catch (Exception e) {
			LOG.WARN(CMSVrf.class, e, "Failure querying segmentation policy: " + segpolicy);
		}
		return null;
	}

	public static boolean deleteAvailabilityZone(String user, String availabilityZone) { 
		try {
			CMSClientContext context = buildContext(user, "Deleting Availability Zone");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("AvailabilityZone[@resourceId=\"");
			queryStr.append(availabilityZone).append("\"]");
			ICMSEntity azEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (availabilityZone != null) {
				cmsClient.deleteEntity(azEntity, context);
				LOG.DEBUG(CMSVrf.class,
					"Successfully deleted availability zone from cms: " + availabilityZone);
				Counters.CMSUpdates.increment();
			} else {
				LOG.DEBUG(CMSVrf.class,
					"No availabilityZone entity found: " + availabilityZone);
			}
			return true;
		} catch (Exception e) {
			final String err = "Error deleting availabilityZone entity from cms: " +
				availabilityZone + " : " + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static boolean deleteSegmentationZone(String user, String segmentationZone) { 
		try {
			CMSClientContext context = buildContext(user, "Deleting Segmentation Zone");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("SegmentationZone[@resourceId=\"");
			queryStr.append(segmentationZone).append("\"]");
			ICMSEntity szEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (szEntity != null) {
				//first delete the strong relationship between availability zone and segmentation zone
				StringBuilder aqueryStr = new StringBuilder();
				aqueryStr.append("SegmentationZone[@resourceId=\"");
				aqueryStr.append(segmentationZone).append("\"].segmentationZones!AvailabilityZone");
				ICMSEntity aEntity = cmsClient.getSingleEntity(aqueryStr.toString(), context);
				if (aEntity != null) {
					removeRelationship(user, "AvailabilityZone", aEntity.getFieldValue("resourceId").toString(),
						"SegmentationZone", segmentationZone, "segmentationZones");
				}

				cmsClient.deleteEntity(szEntity, context);
				LOG.DEBUG(CMSVrf.class,
					"Successfully deleted segmentation zone from cms: " + segmentationZone);
				Counters.CMSUpdates.increment();
			} else {
				LOG.DEBUG(CMSVrf.class,
					"No segmentationZone entity found: " + segmentationZone);
			}
			return true;
		} catch (Exception e) {
			final String err = "Error deleting segmentationZone entity from cms: " +
				segmentationZone + " : " + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static boolean deleteSegmentationPolicy(String user, String segmentationPolicy) { 
		try {
			CMSClientContext context = buildContext(user, "Deleting Segmentation Policy");
			//delete relationships
			EntityResult policyResult = getSegmentationPolicy(user, segmentationPolicy);
			if (policyResult != null && policyResult.getTotalNum() > 0) {
				Entity policyEntity = policyResult.getFirst();
				if (policyEntity.contains("childattrname") && policyEntity.contains("childattrvalue")) {
					String childattrid = policyEntity.get("childattrname");
					String childattrval = policyEntity.get("childattrvalue");
					if (childattrid.equalsIgnoreCase(StateConstants.VRF)) {
						//delete relationship between vrf n policy
						removeRelationship(user, "SegmentationPolicy", segmentationPolicy,
							"VRF", childattrval, "vrf");
					} else if (childattrid.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE)) {
						//delete relationship between segmentation zone and policy
						removeRelationship(user, "SegmentationPolicy", segmentationPolicy,
							"SegmentationZone", childattrval, "relatedZones");
					} else if (childattrid.equalsIgnoreCase(StateConstants.SUBNETS)) {
						//delete relationship between segmentation policy and subnets
						if (childattrval != null && childattrval.contains(",")) {
							String[] subnetlist = childattrval.split(",");
							for (String subnet: subnetlist) {
								removeRelationship(user, "SegmentationPolicy", segmentationPolicy,
									"Subnet", subnet, "subnets");
							}
						} else {
							removeRelationship(user, "SegmentationPolicy", segmentationPolicy,
								"Subnet", childattrval, "subnets");
						}
					}
				}
			}
			//delete policy
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			StringBuilder queryStr = new StringBuilder();
			queryStr.append("SegmentationPolicy[@resourceId=\"");
			queryStr.append(segmentationPolicy).append("\"]");
			ICMSEntity spEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (spEntity != null) {
				cmsClient.deleteEntity(spEntity, context);
				LOG.DEBUG(CMSVrf.class,
					"Successfully deleted segmentationPolicy from cms: " + segmentationPolicy);
				Counters.CMSUpdates.increment();
			} else {
				LOG.DEBUG(CMSVrf.class,
					"No segmentationPolicy entity found: " + segmentationPolicy);
			}
			return true;
		} catch (Exception e) {
			final String err = "Error deleting segmentationPolicy entity from cms: " +
				segmentationPolicy + " : " + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static boolean addSegzoneAndSegpolicyRelationship(String user, String segzone, String segpolicy) {
		try {
			CMSClientContext context = buildContext(user,
				"Adding relationship between segmentation zone and segmentation policy");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			StringBuilder fromqueryStr = new StringBuilder();
			fromqueryStr.append("SegmentationZone[@resourceId=\"");
			fromqueryStr.append(segzone);
			fromqueryStr.append("\"]");
			ICMSEntity szEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);

			StringBuilder toqueryStr = new StringBuilder();
			toqueryStr.append("SegmentationPolicy[@resourceId=\"");
			toqueryStr.append(segpolicy);
			toqueryStr.append("\"]");
			ICMSEntity spEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

			if (szEntity == null) {
				LOG.DEBUG(CMSUpdate.class,
					"Segmentation zone entity not found: " + segzone);
			} else if (spEntity == null) {
				LOG.DEBUG(CMSUpdate.class,
					"Segmentation Policy entity not found: " + segpolicy);
			} else {
				cmsClient.createRelationship(szEntity, "segmentationPolicies", spEntity, context);
				LOG.DEBUG(CMSUpdate.class,
					"Successfully created relationship between segmentation zone entity: " + segzone +
					" and segmentation policy " + segpolicy);
				Counters.CMSUpdates.increment();
				return true;
			}
		} catch (Exception e) {
			final String err = "Error creating relationship between segmentation zone: " + segzone +
				" and segmentationpolicy: " + segpolicy + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static EntityResult Regions() {
		EntityResult r = new EntityResult();
		try {
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();
			String queryStr = "Region";
			r.setMetadata("CMS-Query", queryStr);
			List < Entity > entities = cmsClient.search(queryStr, "resourceId");
			r.setResult(entities);
		} catch (Exception e) {
			LOG.ERROR(CMSVrf.class, e, "Failure querying regions");
		}
		return r;
	}

	public static boolean createVRF(String user, String vrfId) { //Only for testing
		try {
			CMSClientContext context = buildContext(user, "Creating VRF");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			VRF vrf = new VRF();
			vrf.setResourceId(vrfId);
			ICMSEntity vrfEntity = cmsClient.createEntity(vrf, context);
			if (vrfEntity == null || !vrfEntity.hasField("_oid")) {
				LOG.INFO(CMSVrf.class, "Failed to create VRF: " + vrfId);
				return false;
			}
			return true;
		} catch (Exception e) {
			LOG.ERROR(CMSVrf.class, "Failure creating vrf : " + vrfId);
		}
		return false;
	}

	public static boolean deleteSegmentationZoneAndPolicy(String user, String segmentationZoneId) {
		try {
			EntityResult segPolicies = CMSVrf.getSegmentationPoliciesFromZone(user, segmentationZoneId);
			if (segPolicies != null && segPolicies.getTotalNum() > 0) {
				for (Entity policy: segPolicies.getResult()) {
					//delete relation ship between zone and policy
					boolean relationshipDeleted = removeRelationship(user, "SegmentationZone", segmentationZoneId,
						"SegmentationPolicy", policy.getName(), "segmentationPolicies");
					if (!relationshipDeleted) {
						LOG.ERROR(CMSVrf.class, "Failed to delete relationship between zone: " + segmentationZoneId +
							" and policy :" + policy.getName());
						return false;
					}
					//delete policy
					boolean policyDeleted = deleteSegmentationPolicy(user, policy.getName());
					if (!policyDeleted) {
						LOG.ERROR(CMSVrf.class, "Failed to delete policy: " + policy.getName());
						//return false; -- can be ignored
					}
				}
			}
			//delete zone
			boolean zoneDeleted = deleteSegmentationZone(user, segmentationZoneId);
			if (!zoneDeleted) {
				LOG.ERROR(CMSVrf.class, "Failed to delete segmentationzone: " + segmentationZoneId);
				return false;
			}
			return true;
		} catch (Exception e) {
			LOG.ERROR(CMSVrf.class, "Failure deleting segmentation zone and its policies");
		}
		return false;
	}

	public static boolean removeRelationship(String user, String fromEntity, String fromResourceId, 
		String toEntity, String toResourceId, String relationshipname) {
		try {
			CMSClientContext context = buildContext(user, "Deleting relationship " + relationshipname);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			StringBuilder fromqueryStr = new StringBuilder();
			fromqueryStr.append(fromEntity + "[@resourceId=\"");
			fromqueryStr.append(fromResourceId);
			fromqueryStr.append("\"]");
			ICMSEntity fEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);

			StringBuilder toqueryStr = new StringBuilder();
			toqueryStr.append(toEntity + "[@resourceId=\"");
			toqueryStr.append(toResourceId);
			toqueryStr.append("\"]");
			ICMSEntity tEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

			if (fEntity == null) {
				LOG.DEBUG(CMSUpdate.class,
					"From entity not found to delete relationship: " + fromResourceId);
			} else if (tEntity == null) {
				LOG.DEBUG(CMSUpdate.class,
					"To entity not found to delete relationship: " + toResourceId);
			} else {
				cmsClient.deleteRelationship(fEntity, relationshipname, tEntity, context);
				LOG.DEBUG(CMSUpdate.class,
					"Successfully deleted relationship : " + relationshipname);
				Counters.CMSUpdates.increment();
				return true;
			}
		} catch (Exception e) {
			final String err = "Error deleting relationship between from: " + fromResourceId + " and : " +
				toResourceId + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}

	public static boolean addRelationship(String user, String fromEntity, String fromResourceId, 
		String toEntity, String toResourceId, String relationshipname) {
		try {
			CMSClientContext context = buildContext(user, "Creating relationship " + relationshipname);
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			StringBuilder fromqueryStr = new StringBuilder();
			fromqueryStr.append(fromEntity + "[@resourceId=\"");
			fromqueryStr.append(fromResourceId);
			fromqueryStr.append("\"]");
			ICMSEntity fEntity = cmsClient.getSingleEntity(fromqueryStr.toString(), context);

			StringBuilder toqueryStr = new StringBuilder();
			toqueryStr.append(toEntity + "[@resourceId=\"");
			toqueryStr.append(toResourceId);
			toqueryStr.append("\"]");
			ICMSEntity tEntity = cmsClient.getSingleEntity(toqueryStr.toString(), context);

			if (fEntity == null) {
				LOG.DEBUG(CMSUpdate.class,
					"From entity not found to create relationship: " + fromResourceId);
			} else if (tEntity == null) {
				LOG.DEBUG(CMSUpdate.class,
					"To entity not found to create relationship: " + toResourceId);
			} else {
				cmsClient.createRelationship(fEntity, relationshipname, tEntity, context);
				LOG.DEBUG(CMSUpdate.class,
					"Successfully deleted relationship : " + relationshipname);
				Counters.CMSUpdates.increment();
				return true;
			}
		} catch (Exception e) {
			final String err = "Error deleting relationship between from: " + fromResourceId + " and : " +
				toResourceId + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}
	
	public static boolean isEntityUnique(String resourceId, String entityName, String user) {
		try {
			CMSClientContext context = buildContext(user, "checking for entity is unique");
			CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();

			StringBuilder queryStr = new StringBuilder();
			queryStr.append(entityName + "[@resourceId=\"");
			queryStr.append(resourceId);
			queryStr.append("\"]");
			ICMSEntity cmsEntity = cmsClient.getSingleEntity(queryStr.toString(), context);
			if (cmsEntity == null) {
				return true;
			}
		} catch (Exception e) {
			final String err = "Error checking if entity exists " + e.getMessage();
			LOG.ERROR(CMSVrf.class, err);
			Counters.CMSFailures.increment();
		}
		return false;
	}
	
	public static ICMSEntity createSubnet(String subnet, String user) throws Exception {
		CMSClientContext context = buildContext(user, "creating subnet");
		CMSClient cmsClient = StateServer.getInstance().getCMSManager().getOnboardAuth();		
		if (subnet == null) {
			return null;
		}
		SubnetUtils su = new SubnetUtils(subnet);
		su.setInclusiveHostCount(true);
		SubnetInfo sinfo = su.getInfo();
//		String lowAddressip = sinfo.getAllAddresses()[0];
		String gatewayip = sinfo.getAllAddresses()[1];
//		ICMSEntity lowAddressEntity = CMSCreate.createNetworkAddress(lowAddressip, true);
		ICMSEntity gatewayEntity = CMSCreate.createNetworkAddress(gatewayip, true);
		
		NetworkAddress gateway = new NetworkAddress();
		gateway.set_id(gatewayEntity.get_id());
		
//		NetworkAddress lowAddress = new NetworkAddress();
//		lowAddress.set_id(lowAddressEntity.get_id());
		
		Subnet sentity = new Subnet();
		TrackLOG.TrackLogger().track(CMSVrf.class, "subnet", String.format("subnet creation %s", subnet));
		sentity.setResourceId(subnet);
		sentity.setSourceId(StateConstants.DCG_PLANNING_SUBNET);
		sentity.setGateway(gateway);
		sentity.setAdminStatus("allocated");
//		sentity.setNetworkAddress(lowAddress);
		sentity.setNetmask(sinfo.getNetmask());
		sentity.setProductionLevel(StateConstants.PRODUCTION_LEVEL);
		ICMSEntity subnetEntity = cmsClient.createEntity(sentity, context);
		if (subnetEntity == null || !subnetEntity.hasField("_oid")) {
			LOG.INFO(CMSVrf.class, "Failed to create subnet: " + subnet);
			return subnetEntity;
		}
		LOG.INFO(CMSUpdate.class, "Succesfully created subnet: "+subnet);
		return subnetEntity;
	}
}