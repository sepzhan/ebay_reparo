package com.ebay.cloud.reparo.helpers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Determine whether the service can/should be reclaimed based on usage activity.
*/
public class ReclaimCheck {

    private final int m_instances;
    private final int m_serving;
    private final int m_lastdeploy;
    private final int m_lastStatusChange;
    private final boolean m_r1;
    private final String m_cos;
    private final String m_assetStatus;

    private final static String RECLAIM = "RECLAIM: ";

    public ReclaimCheck(final ServiceHealth health)
        throws Exception {
        m_instances = health.getInstances();
        m_serving = health.calcServing();
        m_lastdeploy = health.getLastDeploy();
        Entity appEntity = health.getAppEntity();
        m_lastStatusChange = DateUtil.daysBefore(appEntity.get(StateConstants.STATUS_DATE));
        m_r1 = "r1".equals(appEntity.get(StateConstants.ARCHITECTURE));
        m_cos = appEntity.get(StateConstants.CLASS_OF_SERVICE);
        m_assetStatus = appEntity.get(StateConstants.ASSET_STATUS);
    }


    public boolean shouldReclaim() {
        // We don't auto-reclaim Production services
        if (("Production".equalsIgnoreCase(m_cos) || "Secure".equalsIgnoreCase(m_cos)) &&
            "live".equalsIgnoreCase(m_assetStatus)) {
            return false;
        }

        // FIX this sambar - additional details:
        // Appservice has escalation contact? (don't auto-reclaim if no contact)
        String reclaim = getReclaimReason();
        return (!StringUtils.isBlank(reclaim) && reclaim.startsWith(RECLAIM));
    }

    public String getReclaimReason() {
        if (m_instances == 0) {
            return RECLAIM + "No service instances";
        } else if (m_serving == 0) {
            return RECLAIM + "No healthy instances";
        } else if (m_r1 && 
            m_lastdeploy > PaasContext.getIntProperty("health.reclaim.deployDays", 180) &&
            m_lastStatusChange > PaasContext.getIntProperty("health.reclaim.statusDays", 180)) {
            return RECLAIM + "Last deploy " + m_lastdeploy + " days ago";
        }
        return null;
    }
}
