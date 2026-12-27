package com.ebay.cloud.reparo.opsview.monitors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/*
** Nova Identity monitor utilizes jclouds to inspect a Nova service for availability of the VIPs
** specified.
*/
public class NovaIdentityMonitor extends BaseMonitor {

    public NovaIdentityMonitor(final String id, final String name, 
        final String type, final String serviceId, final String data)
        throws Exception {
        super(id, name, type, serviceId, data);
        if (m_entities == null || m_entities.size() == 0) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Server group has no nova identity servers configured.");
            return;
        }

        NovaManager nova = NovaManager.getInstance();
        if (nova == null) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Nova manager not enabled/available in Reparo.");
            return;
        }

        // Try and authenticate and get Zones for each Nova VIP
        int down = 0;
        int servers = 0;
        StringBuilder fault = new StringBuilder();
        for (Entity e : m_entities) {
            String url = PaasContext.getProperty("nova.identity.scheme", "https") +
                "://" + e.getName() + ":" + 
                PaasContext.getProperty("nova.identity.port", "5443") +
                PaasContext.getProperty("nova.identity.uri", "/v2.0");
            servers++;
            m_status.set(MonitorConstants.METRIC + "Nova API Tests" + servers,
                "Auth, zone list, server list, image list: " + url);
            if (!nova.checkNova(m_name, url, fault)) {
                down++;
                m_status.set(MonitorConstants.HEALTH_STATE,
                    OpsviewUtil.HEALTH.Alert.toString());
                m_status.set(MonitorConstants.HEALTH,
                    "Nova service VIP failure: " + url);
            }
        }

        if (down == servers) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Outage.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Nova service VIP outage; " + fault.toString());
        }
    }
}
