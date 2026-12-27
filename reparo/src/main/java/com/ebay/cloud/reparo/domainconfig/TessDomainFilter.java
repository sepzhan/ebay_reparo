package com.ebay.cloud.reparo.domainconfig;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;

public class TessDomainFilter implements DomainFilter {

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
		
		if("RR-TessIO".equals(reservedResource) || "RR-SLB".equals(reservedResource) || "RR-TBZCloud".equals(reservedResource)) {
			return true;
		}
		
		EntityResult result = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, true, StateServer.SOURCE.DEFAULT);
		if(result != null && result.getResult() != null && !result.getResult().isEmpty()) {
			Entity nodeServer = result.getSingle();
			if(nodeServer == null) {
				return false;
			}
			
			if(StateConstants.COMPUTETYPE_TESS.equals(nodeServer.get(StateConstants.COMPUTETYPE))) {
				return true;
			}			
		}
		
		return false;
	}

    @Override
    public boolean acceptRR(String resourceResourceId) {
        return "RR-TessIO".equals(resourceResourceId) || "RR-SLB".equals(resourceResourceId) || "RR-TBZCloud".equals(resourceResourceId);
    }

}
