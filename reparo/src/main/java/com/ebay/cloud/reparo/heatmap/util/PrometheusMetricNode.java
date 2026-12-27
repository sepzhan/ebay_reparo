package com.ebay.cloud.reparo.heatmap.util;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;


public class PrometheusMetricNode {

	private String metricName;
	private Map<String, String> labels;
	private double value;
	
	
	
	public PrometheusMetricNode(){
		labels = new HashMap<>();
		value = 0.0d;
	}

	
	public void setMetricName(String metricName){
		this.metricName = metricName;
	}

	
	
	public void addLabel(String label,String value){
		if (!labels.containsKey(label)){
			labels.put(label, value);
		}
	}
	
	
	public Map<String, String> getLabelMap(){
		return this.labels;
	}
	
	/***
	 * check whether the node has labelMap
	 * @param labelMap
	 * @return
	 */
	public boolean hasLabels(Map<String, String> labelMap){
		for(String key : labelMap.keySet()){
			if(!labels.containsKey(key)  || !StringUtils.equals(labelMap.get(key), labels.get(key))){
				return false;
			}
		}
		return true;
	}
	
	
	@SuppressWarnings("unchecked")
	public List<String> getLabels(){
		return Arrays.asList(labels.keySet().toArray(new String[labels.keySet().size()]));
	}
	
	public String getLabelValue(String label){
		return labels.get(label);
	}
	
	public String getMetricName(){
		return this.metricName;
	}
	
	public double getValue(){
		return value;
	}
	
	public void setValue(double value){
		this.value = value;
	}
	
	
	
	@Override
	public int hashCode() {
		return metricName.hashCode()+ labels.hashCode();
	}


	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof PrometheusMetricNode)) return false;
		PrometheusMetricNode anotherNode = (PrometheusMetricNode) obj;
		if(StringUtils.equalsIgnoreCase(metricName, anotherNode.metricName)){
			List<String> anotherLabels = anotherNode.getLabels();
			Map<String, String> anotherLabelMap = anotherNode.getLabelMap();
			if(anotherLabels.containsAll(getLabels()) && getLabels().containsAll(anotherLabels)){
				boolean allEqual = true;
				for(String label : getLabels()){
					if(!StringUtils.equals(labels.get(label), anotherLabelMap.get(label))){
						allEqual= false;
					}
				}
				return allEqual;
			}
		}
		return false;
	}
}
