package com.ebay.cloud.reparo.opsview.monitors;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.DurationFormatUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.opsview.OpsviewUtil;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.ServletUtils;

/*
** Base monitor for Entities associated with a service (application or resource group).
** All other monitors should extend this base monitor.
*/
public class BaseMonitor {

    public final String m_id;
    public final String m_name;
    public final String m_type;
    public final Entity m_status;
    public JSONObject m_json = null;
    public List<Entity> m_entities = null;
    private int m_vips = 0;
    private boolean m_vipoutage = false;
    private long m_systemTime = System.currentTimeMillis();

    public static int HEALTH_THRESHOLD = PaasContext.getIntProperty("opsview.baseMonitor.healthThreshold", 83);
    public static int WARN_THRESHOLD = PaasContext.getIntProperty("opsview.baseMonitor.warningThreshold", 66);

    public BaseMonitor(final String id, final String name, 
        final String type, final String serviceId, final String data)
        throws Exception {
        m_id = id;
        m_name = name;
        m_type = type;
        m_status = new Entity(Entity.OPSVIEW_SERVICE, "status", name);
        m_status.set("id", id);
        if (!StringUtils.isBlank(data)) {
            m_json = EntityUtil.getJSON(data);
        }

        if (OpsviewUtil.TYPES.applicationService.toString().equals(type)) {
            if (StringUtils.isBlank(serviceId)) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    String.format("App service '%s' has no service Id", m_name));
                return;
            }
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult result = stateApp.applicationService(
                serviceId.trim());
            if (result.getTotalNum() != 1) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    String.format("App service %s '%s' not found", m_name, serviceId));
                return;
            }

            Entity app = result.getSingle();
            EntityResult instances = stateApp.serviceInstances(serviceId.trim());
            if (instances == null || instances.getTotalNum() == 0) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    String.format("App service %s '%s' has no instances", m_name, serviceId));
                return;
            }

            m_entities = instances.getResult();
            initialize();
        } else if (OpsviewUtil.TYPES.cmsQuery.toString().equals(type)) {
            if (StringUtils.isBlank(serviceId)) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    String.format("CMS auery '%s' is empty", m_name));
                return;
            }
            CMSManager cmsManager = StateServer.getInstance().getCMSManager();
            m_entities = cmsManager.getClient().search(serviceId.trim(), "resourceId");
            if (m_entities == null || m_entities.size() == 0) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    String.format("CMS service %s '%s' has no resources", m_name, serviceId));
                return;
            }

            initialize();
        } else if (m_json != null && OpsviewUtil.TYPES.serverGroup.toString().equals(type)) {
            m_entities = new ArrayList<Entity>();
            for (int i = 0; i < 20; i++) {
                if (m_json.containsKey("fqdn" + i)) {
                    final String fqdn = m_json.getString("fqdn" + i).trim();
                    if (StringUtils.isBlank(fqdn) || !Validator.isFQDN(fqdn)) {
                        if (!StringUtils.isBlank(fqdn)) {
                            LOG.WARN(this, "Invalid FQDN in view " + name + ": " + fqdn);
                        }
                        continue;
                    }
                    Entity e = new Entity(Entity.OPSVIEW_SERVICE, type, fqdn);
                    e.set(StateConstants.FQDN, fqdn);
                    m_entities.add(e);
                }
            }
            initialize();
        } else if (m_json != null && OpsviewUtil.TYPES.zabbixMonitor.toString().equals(type)) {
            if (StringUtils.isBlank(serviceId)) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
                m_status.set(MonitorConstants.HEALTH,
                    String.format("Zabbix monitor '%s' has no IT service", m_name));
                return;
            }

            m_entities = new ArrayList<Entity>();
            if (m_json.containsKey("fqdn")) {
                final String fqdn = m_json.getString("fqdn").trim();
                if (StringUtils.isBlank(fqdn)) {
                    LOG.WARN(this, "Invalid FQDN in view " + name + ": " + fqdn);
                } else {
                    Entity e = new Entity(Entity.OPSVIEW_SERVICE, type, fqdn);
                    e.set(StateConstants.FQDN, fqdn);
                    e.set("serviceid", serviceId);
                    m_entities.add(e);
                }
            }
        }

        if (m_json != null) { 
            String validate = getJsonString("vip_validate", null);
            for (int i = 0; i < 20; i++) {
                if (m_json.containsKey("vip_url" + i)) {
                    if (!checkVIP(getJsonString("vip_url" + i, null), validate)) {
                        m_vipoutage = true;
                    }
                }
            }
        }
    }

    private void initialize() throws Exception {
        // Perform ping check of all servers
        if (m_entities == null) {
            return;
        }

        m_status.set(MonitorConstants.METRIC + "Ping Check", 
            Integer.toString(m_entities.size()) + " Servers");
        m_status.addChildren("instances", m_entities);
        DiscoveryUtil.getDetails("pingStatus", m_entities);

        // Perform service check if configured
        if (m_json != null) { 
            String uri = getJsonString("http_uri", null);
            String port = getJsonString("http_port", null);
            String scheme = getJsonString("http_scheme", "http");
            String validate = getJsonString("http_validate", null);
            if (!StringUtils.isBlank(uri) && 
                !StringUtils.isBlank(scheme)) {
                String url = scheme + "//servername";
                if (!StringUtils.isBlank(port)) {
                    url += ":" + port;
                }
                url += uri + (!StringUtils.isBlank(validate) ? 
                    (" [validate: " + validate + "]") : "");
                m_status.set(MonitorConstants.METRIC + "Service Validate Internals", url);
                List<Entity> entities = new ArrayList<Entity>();
                for (Entity e : m_entities) {
                    if (!"false".equals(e.get(StateConstants.PINGSTATUS))) {
                        url = scheme + "://" + getServer(e);
                        if (!StringUtils.isBlank(port)) {
                            url += ":" + port;
                        }
                        url += uri;
                        e.set("service_status_uri", url);
                        if (!StringUtils.isBlank(validate)) {
                            e.set("validate", validate);
                        }
                        entities.add(e);
                    }
                }

                if (entities.size() > 0) {
                    DiscoveryUtil.getDetails("serviceStatus", entities);
                }
            }
        }
    }

    public String getServer(Entity entity) {
        return entity.contains(StateConstants.IP) ?
            entity.get(StateConstants.IP) :
            entity.contains(StateConstants.SERVERIP) ?
                entity.get(StateConstants.SERVERIP) :
                entity.contains(StateConstants.IPADDRESS) ?
                    entity.get(StateConstants.IPADDRESS) :
                    entity.contains(StateConstants.FQDN) ?
                        entity.get(StateConstants.FQDN) :
                        entity.contains(StateConstants.HOSTNAME) ?
                            entity.get(StateConstants.HOSTNAME) :
                            entity.getName();
    }

    private boolean checkVIP(final String url, final String validate) {
        if (StringUtils.isBlank(url)) {
            return true;
        }

        m_vips++;
        m_status.set(MonitorConstants.METRIC + "HTTP VIP Check" + m_vips, 
            url + (!StringUtils.isBlank(validate) ? (" [validate: " + validate + "]") : ""));

        int retries = PaasContext.getIntProperty("ctx.health.retries", 3);
        int retryMsec = PaasContext.getIntProperty("ctx.health.retrySec", 3) * 1000;
        int tries = 0;
        boolean ok = false;
        while (tries < retries && !ok) {
            tries++;
            try {
                String resp = NetworkUtil.perform(url, NetworkUtil.VIPCHECK_TIMEOUT);
                if (resp != null) {
                    ok = true;
                    if (!StringUtils.isBlank(validate) && resp.indexOf(validate) < 0) {
                        LOG.DEBUG(this, "VIP check validate failure [" + m_name + "]: " + url);
                        m_status.set(MonitorConstants.HEALTH_STATE, 
                            OpsviewUtil.HEALTH.Outage.toString());
                        m_status.set(MonitorConstants.HEALTH, "VIP validation failed: " + 
                            url  + " [" + validate + "]");
                        return false;
                    }
                }
            } catch (Exception e) {
                LOG.DEBUG(this, e, "VIP check failure [" + m_name + "]: " + url);
            }

            if (!ok) {
                try {
                    Thread.sleep(retryMsec);
                } catch (Exception e) {
                    //ignore
                }
            }
        }

        if (!ok) {
            LOG.DEBUG(this, "VIP check failure [" + m_name + "]: " + url);
            m_status.set(MonitorConstants.HEALTH_STATE, 
                OpsviewUtil.HEALTH.Outage.toString());
            m_status.set(MonitorConstants.HEALTH, "VIP failed: " + url);
            return false;
        }

        return true;
    }

    public int calcServing(int total) {
        int down = 0;
        if (m_entities == null) {
            return 0;
        }
        for (Entity e : m_entities) {
            if ("false".equals(e.get(StateConstants.PINGSTATUS)) ||
                FaultReport.STATUS.DOWN.toString().equals(e.get(StateConstants.SERVICESTATUS)) ||
                FaultReport.STATUS.WARNING.toString().equals(e.get(StateConstants.SERVICESTATUS))) {
                e.set(StateConstants.STATUS, FaultReport.STATUS.DOWN.toString());
                down++;
            } else {
                e.set(StateConstants.STATUS, FaultReport.STATUS.OK.toString());
            }
        }

        return total - down;
    }

    public int calcHealthPercent(int total, int serving) {
        if (serving <= 0) {
            return 0;
        }
        if ((m_entities == null) || (total <= 0)) {
            return 100;
        }
        return Math.round((((float)serving) / (float)total) * 100);
    }

    public String getJsonString(final String key, final String dflt) {
        if (m_json == null || !m_json.containsKey(key)) {
            return dflt;
        }
        return m_json.getString(key);
    }

    public int getJsonInt(final String key, int dflt) {
        if (m_json == null || !m_json.containsKey(key)) {
            return dflt;
        }
        try {
            String val = m_json.getString(key);
            if (StringUtils.isBlank(val)) {
                return dflt;
            }
            return Integer.parseInt(m_json.getString(key));
        } catch (Exception nfe) {
            LOG.WARN(this, "JSON key failure [" + m_name + "]: " + key);
        }
        return dflt;
    }

    public String calcHealthState(int healthPercent, int instances, int serving) {
        int pool_min = getJsonInt("pool_min", 0);;
        int pool_healthy = getJsonInt("pool_healthy", HEALTH_THRESHOLD);
        int pool_warning = getJsonInt("pool_warning", WARN_THRESHOLD);
        StringBuilder health = new StringBuilder();
        if (pool_min > 0) {
            health.append("Minimum healthy servers ").append(Integer.toString(pool_min)).append(". ");
        }
        health.append("Healthy @ ").append(Integer.toString(pool_healthy)).append("%, ");
        health.append("Warning @ ").append(Integer.toString(pool_warning)).append("%.");
        if (!OpsviewUtil.TYPES.container.toString().equals(m_type)) {
            m_status.set(MonitorConstants.METRIC + "Pool Check Calculation", health.toString());
        }

        if (m_vipoutage) {
            return OpsviewUtil.HEALTH.Outage.toString();
        }

        if (serving == 0) {
            if (OpsviewUtil.TYPES.container.toString().equals(m_type) && (instances == 0)) {
                m_status.set(MonitorConstants.HEALTH, 
                    "Container has no service instances.");
            } else {
                m_status.set(MonitorConstants.HEALTH, 
                    "No servers in traffic [pool of " + instances + "]");
            }
            return OpsviewUtil.HEALTH.Outage.toString();
        }

        if (pool_min > 0 && serving < pool_min) {
            m_status.set(MonitorConstants.HEALTH, 
                "Only " + serving + " serving traffic; min threshold is " + pool_min + 
                " [pool of " + instances + "]");
            return OpsviewUtil.HEALTH.Alert.toString();
        }

        if (healthPercent >= pool_healthy) {   
            return OpsviewUtil.HEALTH.Healthy.toString();
        } else if (healthPercent >= pool_warning) {   
            return OpsviewUtil.HEALTH.Warning.toString();
        } else {
            return OpsviewUtil.HEALTH.Alert.toString();
        }
    }

    public Entity marshallHealth() {

        int instances = (m_entities == null) ? 0 : m_entities.size();
        m_status.set(MonitorConstants.INSTANCES, Integer.toString(instances));
        m_status.set(MonitorConstants.METRIC + "ExecutionTime", DateUtil.now() + 
            " Duration: " + DurationFormatUtils.formatPeriod(this.m_systemTime, 
                System.currentTimeMillis(), "m:ss.SSS"));

        if (OpsviewUtil.TYPES.zabbixMonitor.toString().equals(m_type) &&
            m_status.contains(MonitorConstants.HEALTH_STATE)) {
            return m_status;
        }

        int serving = calcServing(instances);
        int healthPercent = calcHealthPercent(instances, serving);
        String healthState = calcHealthState(healthPercent, instances, serving);
        if (m_status.contains(MonitorConstants.HEALTH_STATE)) {
            return m_status;
        }

        StringBuilder msg = new StringBuilder();
        if (m_vips == 1) {
            msg.append("VIP is healthy. ");
        } else if (m_vips > 1) {
            msg.append("All " + m_vips + " VIPs responding. ");
        }

        if (instances == 0) {
            if (OpsviewUtil.TYPES.container.toString().equals(m_type)) {
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Healthy.toString());
                if (msg.length() > 0) {
                    m_status.set(MonitorConstants.HEALTH, msg.toString());
                }
            } else {
                msg.append("No instances are associated with operations view.");
                m_status.set(MonitorConstants.HEALTH_STATE, 
                    OpsviewUtil.HEALTH.Offline.toString());
            }
        } else {
            msg.append(Integer.toString(healthPercent)).append("% of " + serving);
            msg.append(" serving traffic are responding to checks. ");
            msg.append("[pool of " + instances + "]");
            m_status.set(MonitorConstants.HEALTH_STATE, healthState);
        }
        m_status.set(MonitorConstants.HEALTH, msg.toString());
        return m_status;
    }
}
