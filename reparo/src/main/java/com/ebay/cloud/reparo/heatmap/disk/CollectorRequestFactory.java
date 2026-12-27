package com.ebay.cloud.reparo.heatmap.disk;

import org.apache.commons.lang.StringUtils;

public class CollectorRequestFactory {

	
	public static CollectorRequest makeRequest(String rr,String assetid,String hostname){
		if(StringUtils.isBlank(assetid) || StringUtils.isBlank(hostname) || StringUtils.isBlank(rr)) return null;
		CollectableReseverdResource reseverdResource = CollectableReseverdResource.parse(rr);
		if(null != reseverdResource){
			switch (reseverdResource) {
			case HV:
				return new HypervisorCollectorRequest(assetid,hostname);	
			case HADOOP:
				return null;
			default:
				return null;
			}
		}
		return null;
	}
}
