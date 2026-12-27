package com.ebay.cloud.reparo.helpers;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.Service;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.Architecture;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.NetworkUtil.NetworkResponse;

/*
** Check the Web Tiers and VIPs associated with a live application service.
*/
public class VipHealth {

    public final static String HEALTHY = "Healthy";

    private final Entity m_appEntity;
    private final Entity m_webTier;

    public VipHealth(final Entity appEntity, final Entity webTier)
        throws Exception {
        m_appEntity = appEntity;
        m_webTier = webTier;
    }

    public boolean isMonitored() {
        return ("HTTP".equalsIgnoreCase(m_webTier.get(StateConstants.PROTOCOL)) ||
            "SSL".equalsIgnoreCase(m_webTier.get(StateConstants.PROTOCOL)));
    }

    private String getURL() {
        return ("HTTP".equalsIgnoreCase(m_webTier.get(StateConstants.PROTOCOL)) ? 
                "http://" : "https://") + m_webTier.get(StateConstants.FQDN);
    }

    private boolean checkPort(String fqdn) {
        int port = ("HTTP".equalsIgnoreCase(m_webTier.get(StateConstants.PROTOCOL)) ?  80 : 443);
        StringBuilder fault = new StringBuilder();
        return NetworkUtil.portActive(fqdn, port, fault, 3000);
    }

    private boolean checkURL(String url) {

        try {
            NetworkResponse resp = NetworkUtil.performPaas(url, null, 
                NetworkUtil.OpType.GET, null, null, null, null, null, 
                NetworkUtil.CHECK_TIMEOUT, null);
            if (resp != null && resp.getStatusCode() < 500) {
                return true;
            }
        } catch (Exception ex) {
            LOG.WARN(this, "Vip check failed: " + url + " : " + ex.getMessage());
        }
        return false;
    }


    public void marshallHealth() throws Exception {
        Entity entity = new Entity(Entity.REPORTS_SERVICE, "VipHealth", 
            m_appEntity.getName());
        m_webTier.addChild("health", entity);
        String fqdn = m_webTier.get(StateConstants.FQDN);
        String url = getURL();
        if (isMonitored() && !checkURL(url) && !checkPort(fqdn)) {
            entity.set(StateConstants.HEALTHSTATUS, "VIP unresponsive: " + url);
            entity.set(StateConstants.HEALTHY, Boolean.toString(false));
        } else {
            entity.set(StateConstants.HEALTHY, Boolean.toString(true));
        }
    }
}
