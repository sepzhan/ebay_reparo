package com.ebay.cloud.reparo.zoneeditor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.cms.typsafe.entity.ICMSEntity;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSVrf;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationPolicy;
import com.ebay.cloud.reparo.cms.cmsmodel.SegmentationPolicy.TypeEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class ZoneEditorHelper {
	private static final int NO_POLICIES = 2;

	public EntityResult allAvailabilityZone(String user) {
		Entity aZoneEntity = new Entity(Entity.CMS_SERVICE, "AvailabilityZone", "AvailabilityZone");

		EntityResult availabilityZoneList = CMSVrf.getAvailabilityZone();
		if (availabilityZoneList != null && availabilityZoneList.getTotalNum() > 0) {
			Collections.sort(availabilityZoneList.getResult());
			for (Entity availabilityZone: availabilityZoneList.getResult()) {
				EntityResult segmentationZoneResult = CMSVrf.getSegmentationZones(user, availabilityZone.getName());
				if (segmentationZoneResult != null && segmentationZoneResult.getTotalNum() > 0) {
					availabilityZone.addChildren("SegmentationZones", segmentationZoneResult.getResult());
				}
			}
		}

		if (availabilityZoneList != null && availabilityZoneList.getTotalNum() > 0) {
			aZoneEntity.addChildren("AvailabilityZones", availabilityZoneList.getResult());
		}

		EntityResult regionList = CMSVrf.Regions();
		if (regionList != null && regionList.getTotalNum() > 0) {
			aZoneEntity.addChildren("Region", regionList.getResult());
		}

		EntityResult zoneResult = new EntityResult();
		zoneResult.setResult(aZoneEntity);
		return zoneResult;
	}

	public boolean addSegmentationZone(HttpServletRequest request, String availabilityzone, String segmentationzone,
		Entity segmentationObject, String user) throws Exception {
		LOG.INFO(this, "Adding segmentation zone - " + segmentationzone);
		//Build object and validate the input parameters
		StringBuilder errors = new StringBuilder();
		Entity segmentationObj = buildAndValidateSegmentationZoneObj(request, availabilityzone, 
				segmentationzone, errors, segmentationObject, NO_POLICIES, StateConstants.SEGMENTATION_ZONE, user);
		if (errors != null && errors.toString().length() > 1) {
			segmentationObj.set("message", "User Input validation Error - " + errors.toString());
			return false;
		}
		
		//create segmentation zone.
		boolean segmentationZoneCreated = CMSVrf.createSegmentationZone(user, segmentationzone,
			availabilityzone);
		if (segmentationZoneCreated) {
			LOG.INFO(this, "segmentation zone created successfully " + segmentationzone);
			for (int i = 1; i < NO_POLICIES; i++) {
				String segmentationpolicy = request.getParameter("policy" + i);
				String segmentationtype = request.getParameter("type" + i);
				String childattrid = request.getParameter("filterchildattr" + i);
				List < String > attrvallist = new ArrayList < String > ();
				if (childattrid.equalsIgnoreCase(StateConstants.VRF)) {
					String childattrval = request.getParameter("vrf" + i);
					attrvallist.add(childattrval);
				} else if (childattrid.equalsIgnoreCase(StateConstants.SUBNETS)) {
					String childattrval = request.getParameter("subnet" + i);
					if (childattrval != null && childattrval.contains(",")) {
						String[] subnetlist = childattrval.split(",");
						for (String subnet: subnetlist) {
							attrvallist.add(subnet);
						}
					} else {
						attrvallist.add(childattrval);
					}
				} else if (childattrid.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE)) {
					String childattrval = request.getParameter("segzone" + i);
					attrvallist.add(childattrval);
				}

				//create segmentation policy
				boolean policycreated = CMSVrf.createSegmentationPolicy(segmentationzone, segmentationpolicy,
					segmentationtype, childattrid, attrvallist, user);

				//add relationship between segmentation zone and segmentation policy
				if (policycreated) {
					LOG.INFO(this, "Segmentation policy created successfully " + segmentationpolicy);
					boolean relationshipCreated = CMSVrf.addSegzoneAndSegpolicyRelationship(user, segmentationzone,
						segmentationpolicy);
					if (!relationshipCreated) {
						LOG.ERROR(this, "Failed to create relationship between segmentation policy " + segmentationpolicy);
						segmentationObj.set("message", "Failed to create relationship between segmentation policy " +segmentationpolicy + 
								" and segmentation zone - " + segmentationzone);
						CMSVrf.deleteSegmentationPolicy(user, segmentationpolicy);
						return false;
					}
				} else {
					LOG.ERROR(this, "Failed to create segmentation policy " + segmentationpolicy);
					segmentationObj.set("message", "Failed to create segmentation policy - " + segmentationpolicy);
					return false;
				}
			}
		} else {
			LOG.ERROR(this, "Failed to create segmentation zone " + segmentationzone);
			segmentationObj.set("message", "Failed to create segmentation zone - " + segmentationzone);
			return false;
		}
		return true;
	}
	
	public Entity buildAndValidateSegmentationZoneObj(HttpServletRequest request, String availabilityZone, 
			String segmentationZone, StringBuilder errors, Entity segmentationObject, int policycount, String action, String user) {
		if (availabilityZone != null) {
			segmentationObject.set("availabilityzone", availabilityZone);
		}
		
		//check if the new segmentationzone is unique
		if (action.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE) && 
				!CMSVrf.isEntityUnique(segmentationZone, "SegmentationZone", user)) {
			errors.append(", SegmentationZone - " + segmentationZone + " name already exists");
		}
		
		//Add four policies
		List<String> policiesAdded = new ArrayList<String>();
		List<Entity> policiesEntityList = new ArrayList<Entity>();
		for (int i= 1; i < policycount; i++) {
			Entity policyEntity = new Entity(Entity.CMS_SERVICE, "SegmentationPolicy", "default");
			String segmentationpolicy = request.getParameter("policy"+i);
			if (policiesAdded != null && policiesAdded.size() > 0) {
				boolean exists = policiesAdded.contains(segmentationpolicy);
				if (exists) {
					errors.append(", Segmentation Policy" + i + " name already used in creating this zone");
				}
			}
			policiesAdded.add(segmentationpolicy);
			if (StringUtils.isBlank(segmentationpolicy)) {
				errors.append(", Segmentation Policy"+ i + " name is empty");
			} else {
				policyEntity = new Entity(Entity.CMS_SERVICE, "SegmentationPolicy",segmentationpolicy);
				if (!CMSVrf.isEntityUnique(segmentationpolicy, "SegmentationPolicy", user)) {
					errors.append(", SegmentationPolicy - " + segmentationpolicy + " name already exists");
				} 
			}
			
			String type = request.getParameter("type"+i);
			if (StringUtils.isBlank(type) || "--select one--".equalsIgnoreCase(type)) {
				errors.append(", SegmentationType is not selected for segmentationpolicy"+i);
			} else {
				policyEntity.set(StateConstants.TYPE, type);
			}
			
			String childattrid = request.getParameter("filterchildattr"+i);
			if (StringUtils.isBlank(childattrid) || "default".equalsIgnoreCase(childattrid)) {
				errors.append(", childattrid is not selected for segmentationpolicy" + i);
			} else {
				policyEntity.set("childattrid", childattrid);
				if (type.equalsIgnoreCase(SegmentationPolicy.TypeEnum.EV_access.getValue()) || 
						type.equalsIgnoreCase(SegmentationPolicy.TypeEnum.EV_compute.getValue()) || 
						type.equalsIgnoreCase(SegmentationPolicy.TypeEnum.EV_storage.getValue())) {
					if (!childattrid.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE)) {
						errors.append(", Invalid childattribute selected for segmentation policy"+i);
					}
				} else if(type.equalsIgnoreCase(SegmentationPolicy.TypeEnum.EV_network.getValue())) {
					if (childattrid.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE)) {
						errors.append(", Invalid childattribute selected for segmentation policy"+i);
					}
				}
			}
			
			String childattrval = null;
			if (childattrid.equalsIgnoreCase(StateConstants.VRF)) {
				childattrval = request.getParameter("vrf"+i);
				if (StringUtils.isBlank(childattrval) || "--select one--".equalsIgnoreCase(childattrval)) {
					errors.append(", childattrval for VRF is not selected for segmentationpolicy" + i );
				} else {
					policyEntity.set("childattrval", childattrval);
				}
			} else if (childattrid.equalsIgnoreCase(StateConstants.SUBNETS)) {
				childattrval = request.getParameter("subnet"+i);
				if (StringUtils.isBlank(childattrval)) {
					errors.append(", childattrval for subnet is empty for segmentationpolicy" + i);
				} else {
					policyEntity.set("childattrval", childattrval);
					if (subnetCIDRNotation(childattrval) != null) {
						errors.append(", " + subnetCIDRNotation(childattrval) + " subnet is not a valid CIDR Notation");
					} 
				}
			} else if (childattrid.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE)) {
				childattrval = request.getParameter("segzone"+i);
				if (StringUtils.isBlank(childattrval) || "--select one--".equalsIgnoreCase(childattrval)) {
					errors.append(", childattrval for SegmentationZone is not selected for segmentationpolicy" + i);
				} else {
					policyEntity.set("childattrval", childattrval);
				}
			}
			policiesEntityList.add(policyEntity);
		}
		segmentationObject.addChildren("segmentationpolicies", policiesEntityList);
		return segmentationObject;
	}
	
	public boolean updateSegmentationZone(HttpServletRequest request, String segmentationzone, Entity zoneEntity,
			String user, Entity segmentationObject) throws Exception {
		LOG.INFO(this, "Reached adding new policy to segmentationzone " + segmentationzone);
		//build and validate
		StringBuilder errors = new StringBuilder();
		Entity segmentationObj = buildAndValidateSegmentationZoneObj(request, null, 
				segmentationzone, errors, segmentationObject, 2, StateConstants.SEGMENTATION_POLICY, user);
		if (errors != null && errors.toString().length() > 1) {
			segmentationObj.set("message", "User Input validation Error - " + errors.toString());
			return false;
		}
		
		String segmentationpolicy = request.getParameter("policy1");
		String segmentationtype = request.getParameter("type1");
		String childattrid = request.getParameter("filterchildattr1");
		List < String > attrvallist = new ArrayList < String > ();
		if (childattrid.equalsIgnoreCase(StateConstants.VRF)) {
			String childattrval = request.getParameter("vrf1");
			attrvallist.add(childattrval);
		} else if (childattrid.equalsIgnoreCase(StateConstants.SUBNETS)) {
			String childattrval = request.getParameter("subnetlist");
			if (childattrval != null && childattrval.contains(",")) {
				String[] subnetlist = childattrval.split(",");
				for (String subnet: subnetlist) {
					attrvallist.add(subnet);
				}
			} else {
				attrvallist.add(childattrval);
			}
		} else if (childattrid.equalsIgnoreCase(StateConstants.SEGMENTATION_ZONE)) {
			String childattrval = request.getParameter("segzone1");
			attrvallist.add(childattrval);
		}

		boolean policycreated = CMSVrf.createSegmentationPolicy(segmentationzone, segmentationpolicy,
			segmentationtype, childattrid, attrvallist, user);

		if (policycreated) {
			LOG.INFO(this, "segmentation policy created successfully " + segmentationpolicy);
			boolean relationshipCreated = CMSVrf.addSegzoneAndSegpolicyRelationship(user, segmentationzone,
				segmentationpolicy);
			if (!relationshipCreated) {
				LOG.ERROR(this, "failed to create relationship between segmentation zone - " +segmentationzone + 
						" and segmentation policy - "+ segmentationpolicy);
				segmentationObj.set("message", "Failed to create relationship between segmentationzone - " +segmentationzone +
						" and segmentationpolicy - "+ segmentationpolicy);
				LOG.INFO(this, "Deleting segmentation policy as it failed to create relationship "+ segmentationpolicy);
				CMSVrf.deleteSegmentationPolicy(user, segmentationpolicy);
				return false;
			}
		} else {
			LOG.ERROR(this, "Failed to create segmentation policy - " + segmentationpolicy);
			segmentationObj.set("message", "Failed to create segmentation policy - " + segmentationpolicy);
			return false;
		}
		return true;
	}


	public EntityResult SegmentationZone(String segmentationZone, String action, String user) {
		EntityResult r = new EntityResult();
		Entity segZoneEntity = new Entity(Entity.CMS_SERVICE, "SegmentationZone", segmentationZone);
		segZoneEntity.set("action", action);
		EntityResult segPolicyIds = CMSVrf.getSegmentationPoliciesFromZone(user, segmentationZone);
		List < Entity > segPolicyEntityList = new ArrayList < Entity > ();
		if (segPolicyIds != null && segPolicyIds.getTotalNum() > 0) {
			for (Entity segpolicy: segPolicyIds.getResult()) {
				EntityResult policyResult = CMSVrf.getSegmentationPolicy(user, segpolicy.getName());
				if (policyResult != null && policyResult.getTotalNum() > 0) {
					Entity policyEntity = policyResult.getFirst();
					segPolicyEntityList.add(policyEntity);
				}
			}
		}
		//Enum types that policies supports
		List <Entity> policyTypes = new ArrayList <Entity> ();
		for (TypeEnum type: SegmentationPolicy.TypeEnum.values()) {
			policyTypes.add(new Entity(Entity.CMS_SERVICE, "policytypes", type.getValue()));
		}
		
		//list of policies that segmentation zone has
		segZoneEntity.setChildren(StateConstants.SEGMENTATION_POLICY, segPolicyEntityList);
		segZoneEntity.setChildren("PolicyTypes", policyTypes);
		
		//list of vrfs for dropdown
		EntityResult vrflist = CMSVrf.getAllVRFs();
		if (vrflist != null && vrflist.getTotalNum() > 0) {
			segZoneEntity.setChildren("vrfs", vrflist.getResult());
		}
		
		//list of segmentation zone for dropdown
		EntityResult segzonelist = CMSVrf.getAllSegmentationZones();
		if (segzonelist != null && segzonelist.getTotalNum() > 0) {
			segZoneEntity.setChildren("segzones", segzonelist.getResult());
		}
		r.setResult(segZoneEntity);

		return r;
	}

	public EntityResult SegmentationPolicy(String segmentationPolicy, String user) {
		EntityResult r = new EntityResult();
		Entity segPolicy = new Entity(Entity.CMS_SERVICE, "SegmentationPolicy", segmentationPolicy);
		EntityResult segpolicyResult = CMSVrf.getSegmentationPolicy(user, segmentationPolicy);
		if (segpolicyResult != null && segpolicyResult.getTotalNum() > 0) {
			Entity segpolicy = segpolicyResult.getFirst();
			segPolicy.set("segmentationname", segpolicy.get("childattrname"));
			segPolicy.set("segmentationval", segpolicy.get("childattrvalue"));
			segPolicy.set("type", segpolicy.get("type"));
		}
		r.setResult(segPolicy);
		return r;
	}

	//update policy only for subnet changes
	public boolean updateSegmentationPolicy(HttpServletRequest request, String policyId, EntityResult r, String user) {
		LOG.INFO(this, "Reached updating segmentation policy ie. subnet " + policyId);
		Entity updatePolicyEntity = new Entity(Entity.CMS_SERVICE, "segmentationpolicy", policyId);
		String policytype = null;
		EntityResult policyResult = CMSVrf.getSegmentationPolicy(user, policyId);
		if (policyResult != null && policyResult.getTotalNum() > 0) {
			Entity policy = policyResult.getFirst();
			if (policy.contains("type")) {
				policytype = policy.get("type");
			}
			if (policy.contains("childattrname") && StateConstants.SUBNETS.equalsIgnoreCase(policy.get(
				"childattrname"))) {
				String newsubnets = request.getParameter("subnetlist");
				if (newsubnets != null) {
					//build object
					if (policytype != null) {
						updatePolicyEntity.set("type", policytype);
					}
					updatePolicyEntity.set("segmentationname", StateConstants.SUBNETS); //todo ; change to childattrname and val
					updatePolicyEntity.set("segmentationval", newsubnets);
					//validate if subnets are valid
					String invalidsubnetformat = subnetCIDRNotation(newsubnets);
					if (invalidsubnetformat != null) {
						updatePolicyEntity.set("error", "subnets already not valid CIDR Notion - " + invalidsubnetformat);
						r.setResult(updatePolicyEntity);
						return false;
					}
					//delete all relationship between policy and subnet
					if (policy.contains("childattrvalue")) {
						String oldsubnets = policy.get("childattrvalue");
						if (oldsubnets.contains(",")) {
							String[] oldsubnetlist = oldsubnets.split(",");
							for (String oldsub: oldsubnetlist) {
								CMSVrf.removeRelationship(user, "SegmentationPolicy", policyId,
									"Subnet", oldsub, "subnets");
							}
						} else {
							CMSVrf.removeRelationship(user, "SegmentationPolicy", policyId,
								"Subnet", oldsubnets, "subnets");
						}
					}

					//add all the subnet from the ui
					try {
						if (newsubnets.contains(",")) {
							String[] newsubnetlist = newsubnets.split(",");
							for (String newsub: newsubnetlist) {
								ICMSEntity subnetEntity = CMSVrf.getSubnet(newsub);
								if (subnetEntity == null) {
									CMSVrf.createSubnet(newsub, user);
								}
								CMSVrf.addRelationship(user, "SegmentationPolicy", policyId,
									"Subnet", newsub, "subnets");
							}
						} else {
							ICMSEntity subnetEntity = CMSVrf.getSubnet(newsubnets);
							if (subnetEntity == null) {
								CMSVrf.createSubnet(newsubnets, user);
							}
							CMSVrf.addRelationship(user, "SegmentationPolicy", policyId,
								"Subnet", newsubnets, "subnets");
						}
					}catch (Exception e) {
						LOG.ERROR(this, "Error adding relationships between segmentationpolicy " + policyId +
								" and subnets "+ newsubnets);
					}
				}
			}
		}
		r.setResult(updatePolicyEntity);
		return true;
	}
	
	public String subnetCIDRNotation(String subnets) {
		StringBuilder notvalidsubnets = new StringBuilder();
		try {
			if (subnets.contains(",")) {
				String[] subnetlist = subnets.split(",");
				for (String sub : subnetlist) {
					if (!isCIDRNotation(sub)) {
						notvalidsubnets.append(","+sub);
					}
				}
			} else {
				if (!isCIDRNotation(subnets)) {
					notvalidsubnets.append(subnets);
				}
			}
		} catch (Exception e) {
			//do nothing
		}
		if (notvalidsubnets.toString().length() > 0) {
			return notvalidsubnets.toString();
		} else {
			return null;
		}
	}
	
	public boolean isCIDRNotation(String subnetid) {
		NetworkUtil util = new NetworkUtil();
		return util.validCIDRNotation(subnetid);
	}
}