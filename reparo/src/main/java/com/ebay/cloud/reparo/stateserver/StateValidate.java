package com.ebay.cloud.reparo.stateserver;

import java.util.Set;
import java.util.HashSet;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

/*
 * Perform various 'state' validation of ODB and CMS models.
 */
public class StateValidate {

    public static Set<String> getNonDecommedAssets(String rackid) 
        throws Exception {
        Set<String> nonDecommAssetList = new HashSet<String>();
        EntityResult assets = StateServer.getInstance().assets(rackid,
            true, StateServer.SOURCE.DEFAULT);
        if (assets != null && assets.getResult() != null) {
            for (Entity asset : assets.getResult()) {
                StringBuilder fault = new StringBuilder();
                if (!validateAssetUnregistered(asset.getName(), fault)) {
                    nonDecommAssetList.add(asset.getName());
                } else {
                	if(!StateServer.getInstance().useCMS(StateServer.SOURCE.DEFAULT)) {
	                    EntityResult result = StateServer.getInstance().cachesOnAsset(asset.getName(), StateServer.SOURCE.DEFAULT);
	                    if (result != null && result.getTotalNum() > 0) {
	                        nonDecommAssetList.add(asset.getName());
	                    }
                	}
                }
            }
        }
        return nonDecommAssetList;
    }

    public static boolean validateAssetUnregistered(String assetid, StringBuilder fault) {

        boolean isUnregistered = true;
        if (StateServer.getInstance().skuOnAsset(assetid, StateServer.SOURCE.DEFAULT) != null) {
            isUnregistered = false;
            fault.append("Asset " + assetid + " still has a SKU. ");
        }

        if (StateServer.getInstance().hwModelOnAsset(assetid, StateServer.SOURCE.DEFAULT) != null) {
            isUnregistered = false;
            fault.append("Asset " + assetid + " still has a HWModel::Server.  ");
        }

        EntityResult result = StateServer.getInstance().interfacesOnAsset(assetid, StateServer.SOURCE.DEFAULT);
        if (result != null && result.getTotalNum() > 0) {
            isUnregistered = false;
            fault.append("Asset " + assetid + " still has a Interface(s).  "+result.getResult().toString());
        }

        result = StateServer.getInstance().lomOnAsset(assetid, StateServer.SOURCE.DEFAULT);
        if (result != null && result.getTotalNum() > 0) {
            isUnregistered = false;
            fault.append("Asset " + assetid + " still has Node::LOM.  ");
        }

        return isUnregistered;
    }
    
    //NOTE: Besides getting list of all unbootstrapped assets, marks asset health attribute to maintenance if it is null.
    public static Set<String> getUnbootstrappedAssets(String rackid, String user)
		throws Exception {
		Set<String> unbootstrappedAssetSet = new HashSet<String>();
		EntityResult assets = StateServer.getInstance().assets(rackid, true, StateServer.SOURCE.DEFAULT);
		if(assets != null && assets.getResult() != null) {
			for(Entity asset : assets.getResult()) {
				if (asset.get(StateConstants.FAULTDOMAIN) == null || asset.get(StateConstants.HEALTHSTATUS) == null || 
						!(asset.get(StateConstants.HEALTHSTATUS).equalsIgnoreCase("Healthy") ||
						asset.get(StateConstants.HEALTHSTATUS).equalsIgnoreCase("OnProbation") ||
						asset.get(StateConstants.HEALTHSTATUS).equalsIgnoreCase("probation"))) {
					unbootstrappedAssetSet.add(asset.getName());
				}
				if (StringUtils.isBlank(asset.get(StateConstants.HEALTHSTATUS))) {
					try{
						StateUpdate.setHealthstatus(asset.getName(), "Maintenance", user, "Maintenace manual change.");
					} catch (Exception e){
						LOG.INFO(StateValidate.class, "Failed updating health status for asset: "+asset.getName());
					}
				}
			}
		}
		
		return unbootstrappedAssetSet;
	}
}
