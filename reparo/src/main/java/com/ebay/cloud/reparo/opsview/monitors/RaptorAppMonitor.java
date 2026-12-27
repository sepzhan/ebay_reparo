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
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Raptor App monitor for checking application services.
*/
public class RaptorAppMonitor extends GenericAppMonitor {

    public RaptorAppMonitor(final String id, final String name, 
        final String type, final String serviceId, final String data)
        throws Exception {
        super(id, name, type, serviceId, data);
    }

    public void checkService() {
        LOG.DEBUG(this, "Performing Raptor service check on: " + m_name);
        try {
            List<Entity> entities = new ArrayList<Entity>();
            for (Entity e : m_entities) {
                if (!"false".equals(e.get(StateConstants.PINGSTATUS)) &&
                    !FaultReport.STATUS.DOWN.toString().equals(e.get(StateConstants.SERVICESTATUS)) &&
                    !FaultReport.STATUS.WARNING.toString().equals(e.get(StateConstants.SERVICESTATUS))) {
                    Service.buildServiceEcvURL(e, true);
                    entities.add(e);
                }
            }

            if (entities.size() > 0) {
                DiscoveryUtil.getDetails("serviceStatus", entities);
            }
        } catch (Exception ex) {
            LOG.WARN(this, ex, "Failure performing service check for: " + m_name);
        }
    }
}
