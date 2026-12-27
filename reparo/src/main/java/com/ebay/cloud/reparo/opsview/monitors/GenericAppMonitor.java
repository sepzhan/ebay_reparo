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
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Generic App monitor (no default service checks) for checking application services.
*/
public class GenericAppMonitor extends BaseMonitor {

    private int m_warn = 0;
    private int m_down = 0;
    private int m_maintenance = 0;
    private int m_lbmsUP = 0;
    private int m_lbmsDOWN = 0;
    private int m_lbmsOUTOFSERVICE = 0;

    public GenericAppMonitor(final String id, final String name, 
        final String type, final String serviceId, final String data)
        throws Exception {
        super(id, name, type, serviceId, data);
        if (m_entities == null || m_entities.size() == 0) {
            m_status.set(MonitorConstants.HEALTH_STATE,
                OpsviewUtil.HEALTH.Offline.toString());
            m_status.set(MonitorConstants.HEALTH,
                "Application service has no service instances configured.");
            return;
        }

        checkService();

        for (Entity e : m_entities) {
            boolean down = false;
            boolean warn = false;
            boolean maintenance = false;
            String fqdn = e.get(StateConstants.FQDN);
            String lbstatus = e.get(StateConstants.LBSTATUS);
            String adminStatus = e.get(StateConstants.ADMIN_STATUS);
            if (fqdn == null) {
                // NO-FQDN: Bad topology in StateHub
                down = true;
            }

            if (!"NORMAL".equalsIgnoreCase(adminStatus)) {
                maintenance = true;
            }

            // Check the service and agent status
            if ("false".equals(e.get(StateConstants.PINGSTATUS)) ||
                FaultReport.STATUS.DOWN.toString().equals(e.get(StateConstants.SERVICESTATUS)) ||
                FaultReport.STATUS.WARNING.toString().equals(e.get(StateConstants.SERVICESTATUS))) {
                down = true;
            }

            if (lbstatus != null && lbstatus.indexOf("=up") >= 0) {
                maintenance = false;
                m_lbmsUP++;
            } else if (lbstatus != null && lbstatus.indexOf("=down") >= 0) {
                down = true;
                m_lbmsDOWN++;
            } else if (lbstatus != null && 
                ((lbstatus.indexOf("=outOfService") >= 0) ||
                 (lbstatus.indexOf("=outofservice") >= 0))) {
                warn = true;
                m_lbmsOUTOFSERVICE++;
            }

            
            if (maintenance) {
                m_maintenance++;
                if (down) {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.DOWN.toString());
                } else {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.WARNING.toString());
                }
            } else {
                if (down) {
                    m_down++;
                    e.set(StateConstants.STATUS, FaultReport.STATUS.DOWN.toString());
                } else if (warn) {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.WARNING.toString());
                    m_warn++;
                } else {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.OK.toString());
                }
            }
        }
    }

    public void checkService() {
        LOG.DEBUG(this, "Check service ignored for generic: " + m_name);
    }

    public int calcServing(int total) {
        return total - (m_maintenance + m_warn + m_down);
    }

    public int calcHealthPercent(int total, int serving) {
        int apptotal = total - m_maintenance;
        if (apptotal <= 0) {
            return 0;
        }
        return Math.round((((float)serving) / (float)apptotal) * 100);
    }
}
