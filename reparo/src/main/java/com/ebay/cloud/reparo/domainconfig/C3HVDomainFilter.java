package com.ebay.cloud.reparo.domainconfig;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.index.IndexQueryUtil;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;

public class C3HVDomainFilter implements DomainFilter {

	@Override
	public boolean accept(String assetId) {
		if(StringUtils.isBlank(assetId)) {
			return false;
		}
		
		Entity asset = IndexQueryUtil.getAsset(assetId);
		if(asset == null) {
			return false;
		}
		

		EntityResult result = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, true, StateServer.SOURCE.DEFAULT);
		if(result != null && result.getResult() != null && !result.getResult().isEmpty()) {
			Entity nodeServer = result.getSingle();
			if(nodeServer == null) {
				return false;
			}			
			if(StateConstants.COMPUTETYPE_OPENSTRATUS.equals(nodeServer.get(StateConstants.COMPUTETYPE))) {
				return true;
			}			
		}
		
		return false;
	}

	@Override
    public boolean acceptRR(String resourceResourceId) {
        return "RR-OpenStratus".equals(resourceResourceId);
    }
}
