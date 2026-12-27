package com.ebay.cloud.reparo.bm.management;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.bm.management.ironic.IronicProvisonService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;

public class BMProvisionManager {
	
	public static ProvisionService  getProvisionService(String rackid,String assetId) throws Exception{
		EntityResult result = StateServer.getInstance().asset(rackid, assetId, SOURCE.DEFAULT);
		if(null != result && result.getTotalNum() == 1){
			Entity asset = result.getSingle();
			String manageBy = asset.get(StateConstants.OWNER);
			if(StringUtils.isBlank(manageBy) || StringUtils.equalsIgnoreCase(manageBy, "stratus")){
				return null;
			}else if(StringUtils.equalsIgnoreCase(manageBy, "ironic")){
				return new IronicProvisonService();
			}else if(StringUtils.equals(manageBy, "Tess")){
				return null;
			}
		}
		throw new Exception("no available provision service found for asset "+assetId);
	}
	
	

}
