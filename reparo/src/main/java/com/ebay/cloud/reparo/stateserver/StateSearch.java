package com.ebay.cloud.reparo.stateserver;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.jsoup.helper.StringUtil;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class StateSearch {
    public static boolean hasChassisHealth(final String source, 
        final String rackid, final Entity asset, final String issue) {
        try {
    	    EntityResult assets = StateServer.getInstance().assets(rackid.trim(), 
    			true, StateServer.SOURCE.DEFAULT);
    	    if (assets == null || assets.getTotalNum() == 0) {
    		    LOG.ERROR(StateServerUtil.class, 
                    "Internal error fetching all assets of the rack: " + rackid);
    		    return false;
    	    }
    	    Assets.assetExtensions(source, assets);
    	    String chassisTag = asset.get(StateConstants.PARENTTAG);
    	    if (StringUtils.isBlank(chassisTag)){
    		    LOG.ERROR(StateServerUtil.class, "No parent tag for the faulty asset");
    		    return false;
    	    }

    	    for (Entity a : assets.getResult()) {
    		    String tag = a.get(StateConstants.PARENTTAG);
    		    if (chassisTag.equalsIgnoreCase(tag) &&
                    "Maintenance".equalsIgnoreCase(a.get(StateConstants.HEALTHSTATUS))) {
    			    String health = a.get(StateConstants.HEALTH);
                    if (!StringUtils.isBlank(health) &&
                        (health.indexOf(issue) >= 0)) {
                        return true;
                    }
    			}
    		}
    	} catch (Exception e) {
            LOG.ERROR(StateServerUtil.class, e,
                "Failure querying for chassis tickets: " + asset.getName());
        }

    	return false;
    }

    public static Entity getAppServiceDetails(String appService) throws Exception {
        StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
        EntityResult appsvcEntity = stateApp.applicationService(appService);
        Validate.isTrue(appsvcEntity.getTotalNum() ==  1,
                String.format("App service '%s' doesn't exist in Index", appService));
        Entity appsvc = appsvcEntity.getSingle();
        return appsvc;
    }
}
