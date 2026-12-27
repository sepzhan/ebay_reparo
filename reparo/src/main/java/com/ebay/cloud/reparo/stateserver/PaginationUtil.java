package com.ebay.cloud.reparo.stateserver;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;

public class PaginationUtil {

    public static EntityResult allApplicationServices(boolean liveOnly, boolean prodOnly,
        StateServer.SOURCE useSource) throws Exception {
        StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
        EntityResult r = stateApp.applicationServices(null,
            null, StateConstants.RESOURCE_OWNER_PaaS, liveOnly, prodOnly);
        EntityResult rclaw = stateApp.applicationServices(null,
            null, StateConstants.RESOURCE_OWNER_CLAW, liveOnly, prodOnly);
        EntityResult rreparo = stateApp.applicationServices(null,
            StateConstants.MANAGEDBY_Reparo, null, liveOnly, prodOnly);
        if (rclaw == null || rclaw.getTotalNum() == 0) {
            LOG.DEBUG(PaginationUtil.class, "CLAW application services not found");
            return r;
        }
        if (r == null || r.getTotalNum() == 0) {
            LOG.DEBUG(PaginationUtil.class, "PaaS application services not found");
            return rclaw;
        }
        for (Entity e : rclaw.getResult()) {
            if (StateConstants.MANAGEDBY_PaaS.equals(e.get(StateConstants.MANAGEDBY))) {
                continue;
            }
            if (!r.containsEntity("_name", e.getName())) {
                r.appendResult(e);
            }
        }
        if (rreparo != null) {
            for (Entity e : rreparo.getResult()) {
                r.appendResult(e);
            }
        }
        return r;
    }
}
