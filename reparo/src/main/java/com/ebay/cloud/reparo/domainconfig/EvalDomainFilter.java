package com.ebay.cloud.reparo.domainconfig;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;

public class EvalDomainFilter implements DomainFilter {

	@Override
	public boolean accept(String assetId) {
		if(StringUtils.isBlank(assetId)) {
			return false;
		}
		
		String reservedResource;
	    Entity reservedResourceEn = StateServer.getInstance().reservedResourceOnAsset(assetId, SOURCE.CMS);
	    if (reservedResourceEn == null)
	        return false;
	    else
	        reservedResource = reservedResourceEn.get("resourceId");
		
		if("RR-Eval".equals(reservedResource)) {
			return true;
		}
		
		return false;
	}

	@Override
    public boolean acceptRR(String reservedResourceId) {
        return "RR-Eval".equals(reservedResourceId);
    }
}
