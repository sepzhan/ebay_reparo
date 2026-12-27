package com.ebay.cloud.reparo.heatmap.disk;

import org.apache.commons.lang.StringUtils;

/***
 * Domains that are able to collect disk metric. We don't have uniform service to deploy check script on all domains servers , currently we rely on agent service running on each
 * domain,
 * 1. Using quark for C3 HVs
 * 2. Using promethus for Hadoop Servers
 * 
 * @author lege
 *
 */
public enum CollectableReseverdResource {

	HADOOP("RR-Hadoop"),HV("RR-OpenStratus");
	
	private String rr;
	
	private CollectableReseverdResource(String label){
		this.rr = label;
	}
	
	public String getName(){
		return rr;
	}
	
	
	public static CollectableReseverdResource parse(String label){
		for(CollectableReseverdResource cResource : CollectableReseverdResource.values()){
			if(StringUtils.equalsIgnoreCase(label, cResource.getName())){
				return cResource;
			}
		}
		return null;
	}
	
	
}
