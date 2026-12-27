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
import com.ebay.cloud.reparo.diagnostics.Service;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/*
** IAAS monitor for checking IAAS-specific functionality (auth, environments etc.)
*/
public class IAASMonitor extends RaptorAppMonitor {

    public IAASMonitor(final String id, final String name, 
        final String type, final String serviceId, final String data)
        throws Exception {
        super(id, name, type, serviceId, data);
        if (m_entities == null) {
            LOG.DEBUG(this, "IAASMonitor " + name + " has no entities."); 
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "IAAS application service has no entities configured.");
            return;
        }

        // Check IAAS
        int tries = 0;
        boolean ok = false;
        int retries = PaasContext.getIntProperty("ctx.health.retries", 3);
        int retryMsec = PaasContext.getIntProperty("ctx.health.retrySec", 3) * 1000;
        String url = PaasContext.getProperty("iaas.uri") + "environments";
        m_status.set(MonitorConstants.METRIC + "EnvironmentsCheck", url);
        while (tries < retries && !ok) {
            tries++;
            ok = checkIaas(url);
            if (!ok) {
                try {
                    Thread.sleep(retryMsec);
                } catch (Exception e) {
                    //ignore
                }
            }
        }
        if (!ok) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Outage.toString());
            m_status.set(MonitorConstants.HEALTH,
                "IAAS service VIP not returning environments list");
            PaasContext.setIAASHealth(false);
            return;
        }

        // Verify authentication works for IAAS
        IaasManager iaasManager = IaasManager.getInstance();
        if (iaasManager == null) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Outage.toString());
            m_status.set(MonitorConstants.HEALTH,
                "IAAS service VIP failing to generate authentication token");
            PaasContext.setIAASHealth(false);
            return;
        }
        m_status.set(MonitorConstants.METRIC + "AuthCheck", 
            "User authenticated: " + PaasContext.getProperty("iaas.auth.username"));
        PaasContext.setIAASHealth(true);
    }

    private boolean checkIaas(final String url) {
        try {
            String result = IaasManager.getInstance().performWithAuth(url, null,
                NetworkUtil.OpType.GET, NetworkUtil.IAAS_TIMEOUT, true);

            if (result != null && result.length() > 10) {
                return true;
            } else {
                return false;
            }
        } catch (Exception e) {
            LOG.ERROR(IAASMonitor.class, e, "Failure querying IAAS environments.");
        }
        return false;
    }
}
