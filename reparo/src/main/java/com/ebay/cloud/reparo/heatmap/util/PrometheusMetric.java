package com.ebay.cloud.reparo.heatmap.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import edu.emory.mathcs.backport.java.util.Arrays;

public class PrometheusMetric {

	
	private final List<PrometheusMetricNode> nodes ;
	
	private final Map<String, Set<PrometheusMetricNode>> internalNodeMap ;
	
	public PrometheusMetric(){
		nodes = new ArrayList<>();
		internalNodeMap = new HashMap<>();
	}
	
	public void addNode(PrometheusMetricNode node){
		if(null == node){
			return;
		}
		nodes.add(node);
		String nodeName = node.getMetricName();
		if(internalNodeMap.containsKey(nodeName)){
			internalNodeMap.get(nodeName).add(node);
		}else{
			Set<PrometheusMetricNode> existingNodes = new HashSet<>();
			existingNodes.add(node);
			internalNodeMap.put(nodeName, existingNodes);
		}
		
	}
	
	
	/***
	 * Get metric nodes query with metric name
	 * @param metricName
	 * @return
	 */
	public List<PrometheusMetricNode> getNodesByMetricName(String metricName){
		if(StringUtils.isBlank(metricName)){
			return new ArrayList<>();
		}
		Set<PrometheusMetricNode> metricsNodes = internalNodeMap.get(metricName);
		if(null != metricsNodes){
			return Arrays.asList(metricsNodes.toArray());
		}
		return new ArrayList<>();
	}
	
	/***
	 * Get metric nodes matched with metric name
	 * @param metricName
	 * @return
	 */
	public List<PrometheusMetricNode> getNodesMatchedByMetricName(String metricName){
		List<PrometheusMetricNode> resultNodes = new ArrayList<>();
		if(StringUtils.isBlank(metricName)) return resultNodes;
		
		for(String nodeName : internalNodeMap.keySet()){
			if(nodeName.startsWith(metricName)){
				resultNodes.addAll(internalNodeMap.get(nodeName));
			}
		}
		return resultNodes;
	}
	
	/***
	 * Get metric nodes that match with labels and metric names
	 * @param metricName
	 * @param labels
	 * @return
	 */
	public List<PrometheusMetricNode> getNodesByMetricLabels(String metricName,Map<String, String> labels){
		List<PrometheusMetricNode> nodes = getNodesMatchedByMetricName(metricName);
		Iterator<PrometheusMetricNode> iterator = nodes.iterator();
		while(iterator.hasNext()){
			PrometheusMetricNode node = iterator.next();
			if(!node.hasLabels(labels)){
				iterator.remove();
			}
		}
		return nodes;
	}
	
}
