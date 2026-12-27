package com.ebay.cloud.reparo.cloudnative;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.bcel.generic.NEW;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeAssetDAO;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeAssetDo;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeRackDAO;
import com.ebay.cloud.reparo.db.cloudnative.CloudNativeRackDo;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.nova.phantom.AggregateData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import net.sf.json.JSONObject;

public class CloudNativeRackManager {
	private boolean initialized = false;
	private Map<String, Long> lastUpdateRackResourceDistributionTimeMap = new ConcurrentHashMap<>();
	private Map<String, RackResourceDistribution> lastUpdateRackResourceDistributionMap = new ConcurrentHashMap<>();
	private final static List<String> allowedResourceNames = Arrays.asList(StateConstants.RESERVED_RESOURCE,
			StateConstants.SKU, StateConstants.COMPLETED_SKU);

	private CloudNativeRackManager() {
		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize workflow service failue.");
		}
	}

	private static class Instance {
		private static final CloudNativeRackManager INSTANCE = new CloudNativeRackManager();
	}

	public static CloudNativeRackManager instance() {
		return Instance.INSTANCE;
	}

	public synchronized boolean initialize() throws Exception {
		if (!initialized) {
			try {
				initialized = true;
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	public RackResourceDistribution getRackResourceDistribution(String resourceName) {
		if (!allowedResourceNames.contains(resourceName)) {
			return null;
		}
		Calendar c = Calendar.getInstance();
		long now = c.getTime().getTime() / 1000;

		if (lastUpdateRackResourceDistributionMap.get(resourceName) == null
				|| lastUpdateRackResourceDistributionTimeMap.get(resourceName) == null
				|| lastUpdateRackResourceDistributionTimeMap.get(resourceName) + PaasContext
						.getIntProperty("cloud.native.racks.rack.resource.distribution.local.age", 300) < now) {

			RackResourceDistribution rackResourceDistribution = getCachedRackResourceDistribution(resourceName);
			if (rackResourceDistribution == null) {
				rackResourceDistribution = RackResourceDistribution.buildRackResourceDistribution(resourceName, null,
						null);
				cacheRackResourceDistribution(rackResourceDistribution);
			} else {
				LOG.DEBUG(this, "Using the remote cached rack resource: " + resourceName);
			}
			lastUpdateRackResourceDistributionMap.put(resourceName, rackResourceDistribution);
			lastUpdateRackResourceDistributionTimeMap.put(resourceName, now);
		}
		return lastUpdateRackResourceDistributionMap.get(resourceName);
	}

	private void cacheRackResourceDistribution(RackResourceDistribution rackResourceDistribution) {
		String rackRRDistributionKey = PaasContext.getProperty("cloud.native.racks.rack.resource.distribution.key",
				"RackResourceDistribution");
		Integer rackRRDistributionAge = PaasContext.getIntProperty("cloud.native.racks.rack.resource.distribution.age",
				24 * 60 * 60);
		CacheManager.getInstance().set(rackRRDistributionKey + ":" + rackResourceDistribution.getResourceName(),
				rackResourceDistribution, rackRRDistributionAge);
	}

	private RackResourceDistribution getCachedRackResourceDistribution(String resourceName) {
		String rackRRDistributionKey = PaasContext.getProperty("cloud.native.racks.rack.resource.distribution.key",
				"RackResourceDistribution");
		return (RackResourceDistribution) CacheManager.getInstance().get(rackRRDistributionKey + ":" + resourceName);
	}

	public static void expireCachedRackResourceDistribution() {
		String rackRRDistributionKey = PaasContext.getProperty("cloud.native.racks.rack.resource.distribution.key",
				"RackResourceDistribution");
		try {
			for (String resourceName : allowedResourceNames) {
				CacheManager.getInstance().delete(rackRRDistributionKey + ":" + resourceName);
			}
		} catch (Exception e) {
			LOG.ERROR(CloudNativeRackManager.class, e,
					"Failed to expire cached rack reserved resource using key: " + rackRRDistributionKey);
		}
	}

	public Boolean isCloudRack(final String rackId) {
		return getRackResourceDistribution(StateConstants.RESERVED_RESOURCE).isResourceType(rackId,
				StateConstants.OPENSTRATUS_RESERVED_RESOURCE);
	}

	public Entity updateAssetCloudNative(final EntityResponse r, final String rackId, final String assetId,
			CloudNativeTagType cloudNative) throws Exception {
		EntityResult entityResult = StateServer.getInstance().asset(rackId.trim(), assetId.trim(),
				StateServer.SOURCE.DEFAULT);
		Assets.assetExtensions(r.getSource(), entityResult);
		return updateAssetsCloudNative(r.getUser(), rackId, entityResult.getResult(), cloudNative, false);
	}

	public Entity updateRackCloudNative(final EntityResponse r, final String rackId, CloudNativeTagType cloudNative)
			throws Exception {

		List<Entity> assets = new ArrayList<>();
		if (cloudNative == CloudNativeTagType.PREDEFINEDCLOUDNATIVE
				|| cloudNative == CloudNativeTagType.UNPREDEFINEDCLOUDNATIVE) {
			if (cloudNative == CloudNativeTagType.PREDEFINEDCLOUDNATIVE) {
				CloudNativeTagType curCloudNativeTagType = CloudNativeRackManager.instance()
						.getRackCloudNativeStatus(rackId);
				if (curCloudNativeTagType == CloudNativeTagType.PREDEFINEDCLOUDNATIVE
						|| curCloudNativeTagType == CloudNativeTagType.CLOUDNATIVE) {
					throw new IllegalArgumentException(
							String.format("Rack is already %s: %s", curCloudNativeTagType.name(), rackId));
				}
			} else if (cloudNative == CloudNativeTagType.UNPREDEFINEDCLOUDNATIVE) {
				cloudNative = CloudNativeTagType.UNCLOUDNATIVE;
			}
		} else {
			EntityResult entityResult = StateServer.getInstance().assets(rackId.trim(), true,
					StateServer.SOURCE.DEFAULT);
			Assets.assetExtensions(r.getSource(), entityResult);
			assets = entityResult.getResult();
		}

		return updateAssetsCloudNative(r.getUser(), rackId, assets, cloudNative, true);
	}

	private Entity updateAssetsCloudNative(final String userName, final String rackId, final List<Entity> assets,
			final CloudNativeTagType inputCloudNative, final Boolean rackLevel) throws Exception {
		Entity entity = new Entity("CloudNative", inputCloudNative.name(), rackLevel ? rackId : "assets");

		final CloudNativeTagType cloudNative = CloudNativeTagType.FORCEUNCLOUDNATIVE == inputCloudNative
				? CloudNativeTagType.UNCLOUDNATIVE : inputCloudNative;

		// Get assets and C3 hypervisors on rack
		List<CloudNativeAssetDo> cloudNativeAssets = new ArrayList<>();
		List<String> targetHypervisors = new ArrayList<>();
		List<String> forceUnCloudNativeAssets = CloudNativeAssetDAO.getAllForceUnCloudNativeAssets();

		for (Entity asset : assets) {
			if (rackLevel && forceUnCloudNativeAssets.contains(asset.getName())
					&& CloudNativeTagType.CLOUDNATIVE == cloudNative) {
				continue;
			}

			CloudNativeAssetDo cloudNativeAsset = new CloudNativeAssetDo();
			cloudNativeAsset.setAssetId(asset.getName());

			cloudNativeAsset.setRackId(asset.get(StateConstants.RACKID));
			cloudNativeAsset.setCloudNative(inputCloudNative);

			String computeType = asset.get(StateConstants.COMPUTETYPE);
			// asset.get(StateConstants.FQDN)
			if (!StringUtils.equalsIgnoreCase(StateConstants.COMPUTETYPE_OPENSTRATUS, computeType)
					&& StringUtils.isNotBlank(asset.get(StateConstants.FQDN))) {
				if(PhantomManager.getInstance().isHypervisor(asset.get(StateConstants.FQDN))){
					computeType=StateConstants.COMPUTETYPE_OPENSTRATUS;
				}
			}

			String reservedResource = asset.get(StateConstants.RESERVED_RESOURCE);
			if (cloudNative == CloudNativeTagType.CLOUDNATIVE) {
				if (StringUtils.isNotBlank(rackId)
						&& !StringUtils.equalsIgnoreCase(asset.get(StateConstants.RACKID), rackId)) {
					throw new IllegalArgumentException(String.format(
							"Cannot register rack/assets to cloud native for asset %s on rack %s not belonged to input rack: %s",
							asset.getName(), asset.get(StateConstants.RACKID), rackId));
				}

				if (StringUtils.isNotBlank(reservedResource) && !StringUtils.equalsIgnoreCase(reservedResource,
						StateConstants.OPENSTRATUS_RESERVED_RESOURCE)) {
					throw new IllegalArgumentException(String.format(
							"Cannot register rack/assets to cloud native for asset %s with %s not belonged to allowed reserved resource: %s",
							asset.getName(), reservedResource, StateConstants.OPENSTRATUS_RESERVED_RESOURCE));
				}

				if (StringUtils.isNotBlank(computeType)
						&& !StringUtils.equalsIgnoreCase(computeType, StateConstants.COMPUTETYPE_OPENSTRATUS)
						&& !StringUtils.equalsIgnoreCase(computeType, StateConstants.COMPUTETYPE_INFRA_HV)
						&& !StringUtils.equalsIgnoreCase(computeType, StateConstants.UNPROVISIONED)
						&& !StringUtils.equalsIgnoreCase(computeType, StateConstants.COMPUTETYPE_UNKNOWN)) {
					throw new IllegalArgumentException(String.format(
							"Cannot register rack/assets to cloud native due to asset %s with compute type: %s is detected.",
							asset.getName(), computeType));
				}
			}

			cloudNativeAsset.setFqdn(asset.get(StateConstants.FQDN));
			cloudNativeAsset.setComputeType(computeType);
			cloudNativeAsset.setReservedResource(reservedResource);
			cloudNativeAsset.setSku(asset.get(StateConstants.SKU));
			cloudNativeAsset.setSerial(asset.get(StateConstants.SERIAL));
			cloudNativeAsset.setTag(asset.get(StateConstants.TAG));

			cloudNativeAssets.add(cloudNativeAsset);
			if (StringUtils.equalsIgnoreCase(StateConstants.COMPUTETYPE_OPENSTRATUS, computeType)
					&& StringUtils.isNotBlank(cloudNativeAsset.getFqdn())) {
				targetHypervisors.add(cloudNativeAsset.getFqdn());
			}

		}

		// Save all assets to nova
		List<String> updatedHypervisors = targetHypervisors;
		List<String> failedHypervisors = new ArrayList<>();
		if (!PaasContext.isDev() && !targetHypervisors.isEmpty()
				&& (cloudNative == CloudNativeTagType.CLOUDNATIVE || cloudNative == CloudNativeTagType.UNCLOUDNATIVE)) {
			String action = null;
			switch (cloudNative) {
			case UNCLOUDNATIVE:
				action = "remove";
				break;
			case CLOUDNATIVE:
				action = "add";
				break;
			default:
				break;
			}

			List<AggregateData> aggregateDataList = PhantomManager.getInstance()
					.getHypervisorsByAggregate(StateConstants.CLOUD_NATIVE_AGGREGATE);
			List<String> currentHypervisors = AggregateData.getAllHosts(aggregateDataList);

			List<String> tmpTargetHypervisors = new ArrayList<>();
			tmpTargetHypervisors.addAll(targetHypervisors);
			if (cloudNative.equals(CloudNativeTagType.CLOUDNATIVE)) {
				tmpTargetHypervisors.removeAll(currentHypervisors);

			} else if (cloudNative.equals(CloudNativeTagType.UNCLOUDNATIVE)) {
				tmpTargetHypervisors.retainAll(currentHypervisors);
			}

			if (!tmpTargetHypervisors.isEmpty()) {
				LOG.INFO(this, "The cloud-native data of following hypervisors will be udpated: "
						+ tmpTargetHypervisors.toString());

				updatedHypervisors = PhantomManager.getInstance()
						.updateHypervisorAggregate(StateConstants.CLOUD_NATIVE_AGGREGATE, tmpTargetHypervisors, action);

				failedHypervisors.addAll(tmpTargetHypervisors);
				failedHypervisors.removeAll(updatedHypervisors);

				if (!failedHypervisors.isEmpty()) {
					LOG.ERROR(this, "The following hypervisors are failed to update cloud-native data: "
							+ failedHypervisors.toString());
				}
			} else {
				LOG.INFO(this, "No hyperviosrs will be touched in phantom");
			}
		}

		// Save rack/asset status to reparo database
		if (rackLevel) {
			Integer rackUpdateResult = changeRackCloudNativeStatus(rackId, cloudNative);

			CloudNativeRackDo rack = new CloudNativeRackDo();
			rack.setRackId(rackId);
			rack.setCloudNative(cloudNative);
			entity.set("rack", JacksonUtil.toJSon(rack));
			entity.set("rackUpdateResult", Integer.toString(rackUpdateResult));
		}
		Integer assetUpdateResult = CloudNativeAssetDAO.insertOrUpdate(cloudNativeAssets);
		entity.set("assets", JacksonUtil.toJSon(cloudNativeAssets));
		entity.set("assetUpdateResult", Integer.toString(assetUpdateResult));

		// Sync to CMS
		if (!PaasContext.isDev() && assets != null && !assets.isEmpty()) {
			if (assets.size() == 1) {
				if (rackLevel && forceUnCloudNativeAssets.contains(assets.get(0).getName())
						&& CloudNativeTagType.CLOUDNATIVE == cloudNative) {
					;
				} else {
					updateAssetServerCloudInfo2CMS(userName, assets.get(0), cloudNative);
				}

			} else {
				ExecutorService executorService = PaasContext.newFixedThreadPool(
						PaasContext.getIntProperty("cloudnative.rack.assets.update.cms.threads.count", 10),
						PaasContext.getIntProperty("cloudnative.rack.assets.update.cms.threads.keepalive", 60) * 1000); // TimeUnit.MILLISECONDS
				for (final Entity asset : assets) {
					if (rackLevel && forceUnCloudNativeAssets.contains(asset.getName())
							&& CloudNativeTagType.CLOUDNATIVE == cloudNative) {
						continue;
					}

					executorService.submit(new Callable<Boolean>() {
						@Override
						public Boolean call() throws Exception {
							return updateAssetServerCloudInfo2CMS(userName, asset, cloudNative);
						}
					});
				}

				try {
					executorService.shutdown();
					// Wait until all threads are finish
					executorService.awaitTermination(
							PaasContext.getIntProperty("cloudnative.rack.assets.update.cms.threads.timeout", 300),
							TimeUnit.SECONDS);
				} catch (Exception ex) {
					executorService.shutdownNow();
				}
			}
		}

		// Result
		entity.set("targetHypervisors", JacksonUtil.toJSon(targetHypervisors));
		entity.set("updatedHypervisors", JacksonUtil.toJSon(updatedHypervisors));
		entity.set("failedHypervisors", JacksonUtil.toJSon(failedHypervisors));
		entity.set("othersCount", Integer.toString(assets.size() - targetHypervisors.size()));
		return entity;
	}

	private Boolean updateAssetServerCloudInfo2CMS(final String userName, final Entity asset,
			final CloudNativeTagType cloudNative) {
		try {
			JSONObject userData = StateServer.getInstance().getReparoUserData(asset.getName());
			if (userData == null) {
				userData = new JSONObject();
			}
			if (userData.containsKey("reparo")) {
				JSONObject reparoUserData = userData.getJSONObject("reparo");
				if (reparoUserData.containsKey("cloud_native")) {
					JSONObject cloudNativeUserData = reparoUserData.getJSONObject("cloud_native");
					if (StringUtils.equalsIgnoreCase(cloudNativeUserData.getString("cloud_native"),
							cloudNative.name())) {
						return true;
					}
				}
			}

			JSONObject cloudNativeData = new JSONObject();
			cloudNativeData.put("cloud_native", cloudNative.name());
			cloudNativeData.put("user", userName);
			cloudNativeData.put("update_time", System.currentTimeMillis());
			userData.put("cloud_native", cloudNativeData);

			LOG.INFO(this, "Updating cloud native data to CMS: " + cloudNativeData.toString());
			StateUpdate.setReparoUserData(asset.getName(), userData,
					StringUtils.isBlank(userName) ? "reparo_admin" : userName, "Set latest cloud native tag data");
			return true;
		} catch (Exception e) {
			LOG.ERROR(this, e, String.format("Failed to update cloud native info in CMS: %s, details: %s",
					asset.getName(), e.getMessage()));
		}
		return false;
	}

	private Integer changeRackCloudNativeStatus(String rackId, CloudNativeTagType cloudNativeTagType) {
		CloudNativeRackDo rack = new CloudNativeRackDo();
		rack.setRackId(rackId);
		rack.setCloudNative(cloudNativeTagType);
		return CloudNativeRackDAO.insertOrUpdate(rack);
	}

	public Boolean isRackCloudNative(final String rackId) {
		CloudNativeRackDo cloudNativeRackDo = CloudNativeRackDAO.getCloudNativeRack(rackId);
		return cloudNativeRackDo != null && cloudNativeRackDo.getCloudNative() == CloudNativeTagType.CLOUDNATIVE;
	}

	public Boolean isAssetCloudNative(final String assetId) {
		CloudNativeAssetDo cloudNativeAssetDo = CloudNativeAssetDAO.getCloudNativeAsset(assetId);
		return (cloudNativeAssetDo != null && cloudNativeAssetDo.getCloudNative() == CloudNativeTagType.CLOUDNATIVE);
	}

	public Boolean isAssetCloudNativeInPhantom(final String fqdn) {
		boolean isCloudNative=false;
		if(StringUtils.isNotBlank(fqdn)){
			isCloudNative=PhantomManager.getInstance().isAssetCloudNativeInPhantom(fqdn);
		}
		return isCloudNative;
	}

	public CloudNativeTagType getAssetCloudNativeStatus(final String assetId) {
		CloudNativeAssetDo cloudNativeAssetDo = CloudNativeAssetDAO.getCloudNativeAsset(assetId);
		if (cloudNativeAssetDo != null) {
			return cloudNativeAssetDo.getCloudNative();
		} else {
			return CloudNativeTagType.UNCLOUDNATIVE;
		}
	}

	public List<String> getCloudNativeRacks() {
		List<String> rackIds = new ArrayList<>();
		List<CloudNativeRackDo> racks = CloudNativeRackDAO.getAllCloudNativeRacks();
		if (racks != null && !racks.isEmpty()) {
			for (CloudNativeRackDo rack : racks) {
				if (rack != null && rack.getCloudNative() == CloudNativeTagType.CLOUDNATIVE) {
					rackIds.add(rack.getRackId());
				}
			}
		}
		return rackIds;
	}

	public Map<String, CloudNativeTagType> getRackCloudNativeStatus() {
		Map<String, CloudNativeTagType> map = new HashMap<>();
		List<CloudNativeRackDo> racks = CloudNativeRackDAO.getAllCloudNativeRacks();
		if (racks != null && !racks.isEmpty()) {
			for (CloudNativeRackDo rack : racks) {
				map.put(rack.getRackId(), rack.getCloudNative());
			}
		}
		return map;
	}

	public CloudNativeTagType getRackCloudNativeStatus(final String rackId) {
		CloudNativeRackDo cloudNativeRackDo = CloudNativeRackDAO.getCloudNativeRack(rackId);
		if (cloudNativeRackDo != null) {
			return cloudNativeRackDo.getCloudNative();
		} else {
			return CloudNativeTagType.UNCLOUDNATIVE;
		}
	}

	public static enum CloudNativeTagType {
		UNCLOUDNATIVE, CLOUDNATIVE, PREDEFINEDCLOUDNATIVE, UNPREDEFINEDCLOUDNATIVE, FORCEUNCLOUDNATIVE
	}
}
