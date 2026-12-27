package com.ebay.cloud.reparo.cloudnative;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

public class RackResourceDistribution implements Serializable {

	/**
	 * 
	 */
	private static final long serialVersionUID = 1L;

	private Map<String, Map<String, Set<String>>> rackResoureceDistributionMap = new HashMap<>();
	private Map<String, String> rackResoureceMap = new HashMap<>();
	private Map<String, Integer> topResources = new HashMap<>();

	private String resourceName;

	private RackResourceDistribution() {
	}

	public String getResourceName() {
		return resourceName;
	}

	public void setResourceName(String resourceName) {
		this.resourceName = resourceName;
	}

	public Map<String, Map<String, Set<String>>> getRackResoureceDistributionMap() {
		return rackResoureceDistributionMap;
	}

	private void setRackResoureceDistributionMap(Map<String, Map<String, Set<String>>> rackResoureceDistributionMap) {
		this.rackResoureceDistributionMap = rackResoureceDistributionMap;
	}

	public Map<String, String> getRackResoureceMap() {
		return rackResoureceMap;
	}

	private void setRackResoureceMap(Map<String, String> rackResoureceMap) {
		this.rackResoureceMap = rackResoureceMap;
	}

	public Map<String, Integer> getTopResources() {
		return topResources;
	}

	private void setTopResources(Map<String, Integer> topResources) {
		this.topResources = topResources;
	}

	public Boolean isResourceType(String rackId, String resourceValue) {
		if (!rackResoureceMap.containsKey(rackId)) {
			return false;
		}
		return StringUtils.equals(getRackResoureceMap().get(rackId), resourceValue);
	}

	public List<Entity> getTopResourceEntities() {
		List<Entity> entities = new ArrayList<>();
		for (String rr : topResources.keySet()) {
			Entity entity = new Entity("CloudNative", "Top" + resourceName, rr);
			entity.set("count", Integer.toString(topResources.get(rr)));
			entities.add(entity);
		}
		Collections.sort(entities, new Comparator<Entity>() {
			@Override
			public int compare(Entity o1, Entity o2) {
				return Integer.valueOf(o2.get("count")) - Integer.valueOf(o1.get("count"));
			}
		});
		return entities;
	}

	public List<Entity> toEntities(Boolean onlyTopResource) {
		List<Entity> entities = new ArrayList<>();
		for (String sku : topResources.keySet()) {
			Entity entity = new Entity("CloudNative", "Top" + resourceName, sku);
			entity.set("count", Integer.toString(topResources.get(sku)));
			entities.add(entity);
		}
		Collections.sort(entities, new Comparator<Entity>() {
			@Override
			public int compare(Entity o1, Entity o2) {
				return Integer.valueOf(o2.get("count")) - Integer.valueOf(o1.get("count"));
			}
		});
		if (onlyTopResource) {
			return entities;
		}

		for (String rackId : rackResoureceDistributionMap.keySet()) {
			Entity entity = new Entity("CloudNative", "RackResoureceDistribution", rackId);
			Map<String, Set<String>> rrMap = rackResoureceDistributionMap.get(rackId);
			for (String rr : rrMap.keySet()) {
				Entity rrEntity = new Entity("CloudNative", resourceName, rr);
				rrEntity.set("assets", JacksonUtil.toJSon(rrMap.get(rr)));
				rrEntity.set("count", Integer.toString(rrMap.get(rr).size()));
				entity.addChild("Resource" + resourceName, rrEntity);
			}
			entities.add(entity);
		}
		return entities;
	}

	public static RackResourceDistribution buildRackResourceDistribution(String resourceName,
			RackResourceDistribution srcRackResourceDistribution, List<String> racks) {
		Map<String, Map<String, Set<String>>> rackResourceDistributionMap = null;
		if (srcRackResourceDistribution == null
				|| !StringUtils.equalsIgnoreCase(resourceName, srcRackResourceDistribution.getResourceName())) {
			LOG.DEBUG(RackResourceDistribution.class, "Building rack resource distribution data: " + resourceName);

			rackResourceDistributionMap = new HashMap<>();
			EntityResult entityResult = IndexManager.getInstance()
					.find(PaasContext.getProperty("indexer.master", "eBay"), "asset*", 999999, true);

			// if (StringUtils.isNotBlank(filter)) {
			// for (Entity asset : entityResult.getResult()) {
			// String resource = asset.get(StateConstants.SKU);
			// asset.set(StateConstants.SKU,
			// StringUtils.substringBefore(resource, "-"));
			// }
			// entityResult = entityResult.applyFilter(filter, false);
			// }

			for (Entity asset : entityResult.getResult()) {
				String assetId = asset.get(StateConstants.ASSETID);
				String rackId = asset.get(StateConstants.RACKID);
				if (racks != null && !racks.isEmpty() && !racks.contains(rackId)) {
					continue;
				}

				String resource = asset.get(resourceName);
				if (StateConstants.COMPLETED_SKU.equals(resourceName)) {
					resource = asset.get(StateConstants.SKU);
				}

				if (StringUtils.equalsIgnoreCase(resourceName, StateConstants.SKU)
						&& StringUtils.isNotBlank(resource)) {
					resource = StringUtils.substringBefore(resource, "-");
				}
				if (!rackResourceDistributionMap.containsKey(rackId)) {
					Map<String, Set<String>> rrMap = new TreeMap<>();
					rackResourceDistributionMap.put(rackId, rrMap);
				}
				Map<String, Set<String>> rrMap = rackResourceDistributionMap.get(rackId);
				if (!rrMap.containsKey(resource)) {
					Set<String> assets = new TreeSet<>();
					rrMap.put(resource, assets);
				}
				rrMap.get(resource).add(assetId);
			}
		} else {
			rackResourceDistributionMap = srcRackResourceDistribution.getRackResoureceDistributionMap();
			if (racks != null && !racks.isEmpty()) {
				Map<String, Map<String, Set<String>>> rackResourceDistributionMapNew = new HashMap<>();
				for (String rackId : rackResourceDistributionMap.keySet()) {
					if (!racks.contains(rackId)) {
						continue;
					}
					rackResourceDistributionMapNew.put(rackId, rackResourceDistributionMap.get(rackId));
				}
				rackResourceDistributionMap = rackResourceDistributionMapNew;
			}
		}

		// Top Resources
		Map<String, String> rackResourceMap = new HashMap<>();
		for (String rackId : rackResourceDistributionMap.keySet()) {
			Set<String> validResources = new TreeSet<>();
			if (!rackResourceDistributionMap.get(rackId).keySet().contains("n/a")) {
				validResources = rackResourceDistributionMap.get(rackId).keySet();
			} else {
				for (String r : rackResourceDistributionMap.get(rackId).keySet()) {
					if (!StringUtils.equalsIgnoreCase(r, "n/a")) {
						validResources.add(r);
					}
				}
			}
			if (validResources.isEmpty()) {
				validResources.add("n/a");
			}
			String aggregateResourceName = StringUtils.substringBetween(validResources.toString(), "[", "]");
			rackResourceMap.put(rackId, aggregateResourceName);
		}
		Map<String, Integer> topResources = new HashMap<>();
		for (String rackId : rackResourceMap.keySet()) {
			String resource = rackResourceMap.get(rackId);
			if (!topResources.containsKey(resource)) {
				topResources.put(resource, 1);
			} else {
				topResources.put(resource, topResources.get(resource) + 1);
			}
		}

		RackResourceDistribution rackResourceDistribution = new RackResourceDistribution();
		rackResourceDistribution.setResourceName(resourceName);
		rackResourceDistribution.setRackResoureceDistributionMap(rackResourceDistributionMap);
		rackResourceDistribution.setTopResources(sortByValue(topResources));
		rackResourceDistribution.setRackResoureceMap(rackResourceMap);
		return rackResourceDistribution;
	}

	public static <K, V extends Comparable<? super V>> Map<K, V> sortByValue(Map<K, V> map) {
		List<Map.Entry<K, V>> list = new LinkedList<>(map.entrySet());
		Collections.sort(list, new Comparator<Map.Entry<K, V>>() {
			@Override
			public int compare(Map.Entry<K, V> o1, Map.Entry<K, V> o2) {
				return (o2.getValue()).compareTo(o1.getValue());
			}
		});
		Map<K, V> result = new LinkedHashMap<>();
		for (Map.Entry<K, V> entry : list) {
			result.put(entry.getKey(), entry.getValue());
		}
		return result;
	}

}
