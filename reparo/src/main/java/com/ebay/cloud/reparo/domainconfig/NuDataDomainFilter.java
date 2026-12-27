package com.ebay.cloud.reparo.domainconfig;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;

public class NuDataDomainFilter implements DomainFilter {

	@Override
	public boolean accept(String assetId) {
		if(StringUtils.isBlank(assetId)) {
			return false;
		}
		
		
		EntityResult result = StateServer.getInstance().nodeServerLogicalOnAsset(assetId, true, StateServer.SOURCE.DEFAULT);
		if(result != null && result.getResult() != null && !result.getResult().isEmpty()) {
			Entity nodeServer = result.getSingle();
			if(nodeServer == null) {
				return false;
			}
			
			if(StateConstants.COMPUTETYPE_NUDATA.equals(nodeServer.get(StateConstants.COMPUTETYPE))) {
				return true;
			}			
		}
		
		return false;
	}

    @Override
    public boolean acceptRR(String resourceResourceId) {
        return false;
    }

}
