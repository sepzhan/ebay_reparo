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
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.DiscoveryUtil;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Ensure that 80% of nodes are available for deploy. And that there aren't multiple
** manifests on the service.
*/
public class ServiceHealth {

    public final static String DOWN_NOINSTANCES = "No Instances";
    public final static String DOWN_NONEHEALTHY = "0% Healthy";
    public final static String DOWN_MULTIMANIFEST = "Multiple Manifests";
    public final static String HEALTHY = "Healthy";

    private final Entity m_appEntity;
    private EntityResult m_serviceInstances;

    private Map<String, Integer> m_manifests = new HashMap<String, Integer>();
    private Map<String, Integer> m_datacenters = new HashMap<String, Integer>();
    private Map<String, Integer> m_adminStatuses = new HashMap<String, Integer>();
    private int m_instances = 0;
    private int m_instancesC3 = 0;
    private int m_warn = 0;
    private int m_warnC3 = 0;
    private int m_down = 0;
    private int m_downLive = 0;
    private int m_downC3 = 0;
    private int m_servicedown = 0;
    private int m_servicedownC3 = 0;
    private int m_maintenance = 0;
    private int m_maintenanceC3 = 0;
    private int m_sacheck = 0;
    private int m_lbmsUP = 0;
    private int m_lbmsDOWN = 0;
    private int m_lbmsOUTOFSERVICE = 0;
    private int m_lastdeploy = 0;
    private boolean m_hasLive = false;
    private boolean m_hasLBStatus = false;
    private boolean m_hasC3 = false;
    private boolean m_mincheck = false;

    public ServiceHealth(final Entity appEntity, final EntityResult serviceInstances,
        boolean mincheck) throws Exception {
        m_mincheck = mincheck;
        m_appEntity = appEntity;
        m_serviceInstances = serviceInstances;
        if (m_serviceInstances.getResult() != null) {
            m_appEntity.addChildren("instances", m_serviceInstances.getResult());
        }
        buildTargets();
        m_lastdeploy = DateUtil.daysBefore(m_appEntity.get(StateConstants.ACTIVE_MANIFEST_DATE));
    }

    public Entity getAppEntity() {
        return m_appEntity;
    }
    public EntityResult getServiceInstances() {
        return m_serviceInstances;
    }
    public int getLastDeploy() {
        return m_lastdeploy;
    }       
    public int getInstances() {
        return m_instances;
    }
    public boolean isLiveApp() {
        return m_hasLive && "live".equalsIgnoreCase(m_appEntity.get(StateConstants.STATUS));
    }

    private boolean buildTargets() throws Exception {
        List<Entity> entities = m_serviceInstances.getResult();
        if (entities == null || entities.size() == 0) {
            return false;
        }

        boolean stratus = false;
        // If there are no ASSETIDs associated with the service instances, this is
        // not a stratusrack so we likely won't have ping access etc.  Do mincheck.
        for (Entity e : entities) {
            if (e.contains(StateConstants.ASSETID)) {
                stratus = true;
                break;
            }
        }

        boolean checkservice = false;
        // If No LB Status, use DiscoveryUtil to perform a service check or ping 
        // check on the servers (depending on if there's an arch mapping).
        // Then use AGENTSTATUS/PINGSTATUS/SERVICESTATUS below in the main loop
        for (Entity e : entities) {
            String lbstatus = e.get(StateConstants.LBSTATUS);
            if (StringUtils.isBlank(lbstatus)) {
                if (stratus && !m_mincheck) {
                    Service.buildAgentEcvURL(e);
                    if (Service.buildServiceEcvURL(e, false)) {
                        checkservice = true;
                    }
                }
            } else {
                m_hasLBStatus = true;
            }
        }

        if (!m_hasLBStatus && 
            stratus &&
            PaasContext.getBooleanProperty("indexer.appmon.discovery.enable", false)) {
            if (checkservice) {
                // appStatus performs both service and ping check
                DiscoveryUtil.getDetails("appStatus", entities);
            } else {
                DiscoveryUtil.getDetails("pingStatus", entities);
            }
        }

        m_instances = entities.size();
        for (Entity e : entities) {
            String assetStatus = e.get(StateConstants.ASSET_STATUS);
            if (!m_hasLive && "live".equalsIgnoreCase(assetStatus)) {
                m_hasLive = true;
            }

            boolean c3 = false;
            if (e.contains(StateConstants.OSCOMPUTEPROFILE) &&
                e.get(StateConstants.OSCOMPUTEPROFILE).startsWith("emi-ubuntu")) {
                c3 = true;
                m_hasC3 = true;
                m_instancesC3++;
            }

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
                e.set(StateConstants.APPSTATUS, FaultReport.STATUS.DOWN.toString());
                down = true;
            } else if (e.contains(StateConstants.SERVICESTATUS)) {
                e.set(StateConstants.APPSTATUS, FaultReport.STATUS.OK.toString());
            }

            if (lbstatus != null) {
                if (lbstatus.indexOf("=up") >= 0) {
                    maintenance = false;
                    m_lbmsUP++;
                } else if (lbstatus.indexOf("=down") >= 0) {
                    down = true;
                    m_lbmsDOWN++;
                } else if ((lbstatus.indexOf("=outOfService") >= 0) || 
                    (lbstatus.indexOf("=outofservice") >= 0)) {
                    if (!down && !maintenance) {
                        m_servicedown++;
                        if (c3) {
                            m_servicedownC3++;
                        }
                    }
                    warn = true;
                    m_lbmsOUTOFSERVICE++;
                }
            }

            if (maintenance) {
                m_maintenance++;
                if (down) {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.DOWN.toString());
                } else {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.WARNING.toString());
                }
                if (c3) {
                    m_maintenanceC3++;
                }
            } else {
                if (down) {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.DOWN.toString());
                    if ("live".equalsIgnoreCase(assetStatus)) {
                        m_downLive++;
                    } else {
                        m_down++;
                    }

                    if (c3) {
                        m_downC3++;
                    }
                } else if (warn) {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.WARNING.toString());
                    m_warn++;
                    if (c3) {
                        m_warnC3++;
                    }
                } else {
                    e.set(StateConstants.STATUS, FaultReport.STATUS.OK.toString());
                }
            }

            if (StringUtils.isBlank(adminStatus)) {
                adminStatus = "None";
            }
            Integer i = m_adminStatuses.get(adminStatus);
            if (i == null) {
                i = Integer.valueOf(1);
            } else {
                i++;
            }
            m_adminStatuses.put(adminStatus, i);
            if ("SACHECK".equalsIgnoreCase(adminStatus)) {
                m_sacheck++;
            }

            if (!maintenance && !down && !warn) {
                String manifest = e.get(StateConstants.ACTIVE_MANIFEST_CUR);
                if (!StringUtils.isBlank(manifest)) {
                    i = m_manifests.get(manifest);
                    if (i == null) {
                        i = Integer.valueOf(1);
                    } else {
                        i++;
                    }
                    m_manifests.put(manifest, i);
                }
            }

            String datacenter = e.get(StateConstants.DATACENTER);
            if (StringUtils.isBlank(datacenter)) {
                datacenter = "Unknown";
            }
            i = m_datacenters.get(datacenter);
            if (i == null) {
                i = Integer.valueOf(1);
            } else {
                i++;
            }
            m_datacenters.put(datacenter, i);
        }

        return true;
    }

    public int calcServing() {
        return m_instances - (m_maintenance + m_warn + m_down + m_downLive);
    }
    public int calcServingC3() {
        return m_instancesC3 - (m_maintenanceC3 + m_warnC3 + m_downC3);
    }

    public int getDownPercent(int serving) {
        if (serving == 0) {
            return 100;
        }
        return Math.round((((float)m_downLive) / (float)(serving + m_downLive)) * 100);
    }

    private int calcHealthPercent(int instances, int maintenance, int serving) {
        int apptotal = instances - maintenance;
        if (apptotal <= 0) {
            return 0;
        }
        return Math.round((((float)serving) / (float)apptotal) * 100);
    }

    public String getHealth(int healthPercent) {
        if (m_instances == 0) {
            return DOWN_NOINSTANCES;
        } else if (m_down + m_downLive + m_maintenance >= m_instances) {
            return DOWN_NONEHEALTHY;
        } else if (healthPercent < PaasContext.getIntProperty("health.pool.healthy", 83)) {
            return healthPercent + "% " + HEALTHY;
        } else if (m_manifests.size() > 1) {
            return DOWN_MULTIMANIFEST + " [" + m_manifests.size() + "]";
        } else {
            return HEALTHY;
        }  
    }

    public String getHealth() {
        return getHealth(calcHealthPercent(m_instances, m_maintenance, calcServing()));
    }

    public void marshallHealth() throws Exception {
        Entity entity = new Entity(Entity.REPORTS_SERVICE, "ServiceHealth", 
            m_appEntity.getName());
        m_appEntity.addChild("health", entity);
        int serving = calcServing();
        int healthPercent = calcHealthPercent(m_instances, m_maintenance, serving);
        int downPercent = getDownPercent(serving);
        if (healthPercent + downPercent > 100) {
            healthPercent--;
        }
        String healthStatus = getHealth(healthPercent);
        entity.set("healthPercent", Integer.toString(healthPercent));
        entity.set(StateConstants.HEALTHSTATUS, healthStatus);
        boolean healthy = (healthPercent >= PaasContext.getIntProperty("health.pool.healthy", 83));
        boolean warning = !healthy && 
            (healthPercent >= PaasContext.getIntProperty("health.pool.warning", 66) ||
             (m_manifests.size() > 1));
        entity.set(StateConstants.HEALTHY, Boolean.toString(healthy));
        entity.set(StateConstants.WARNING, Boolean.toString(warning));
        entity.set("hasLBStatus", Boolean.toString(m_hasLBStatus));
        entity.set("servicedown", Integer.toString(m_servicedown));
        entity.set("down", Integer.toString(m_down));
        entity.set("downLive", Integer.toString(m_downLive));
        entity.set("downPercent", Integer.toString(downPercent));
        entity.set("warn", Integer.toString(m_warn));
        entity.set("warnPercent", Integer.toString(100 - (healthPercent + downPercent)));
        entity.set("maintenance", Integer.toString(m_maintenance));
        entity.set("ready", Integer.toString(serving));
        entity.set("SACHECK", Integer.toString(m_sacheck));
        entity.set("manifests", marshallArray(m_manifests));
        entity.set("datacenters", marshallArray(m_datacenters));
        entity.set("adminstatuses", marshallArray(m_adminStatuses));

        entity.set("hasC3", Boolean.toString(m_hasC3));
        entity.set("healthPercentC3", Integer.toString(calcHealthPercent(m_instancesC3, m_maintenanceC3, calcServingC3())));
        entity.set("sizeC3", Integer.toString(m_instancesC3));
        entity.set("downC3", Integer.toString(m_downC3));
        entity.set("servicedownC3", Integer.toString(m_servicedownC3));
        entity.set("maintenanceC3", Integer.toString(m_maintenanceC3));
        entity.set("readyC3", Integer.toString(calcServingC3()));

        ReclaimCheck rc = new ReclaimCheck(this);
        boolean shouldReclaim = rc.shouldReclaim();
        entity.set("reclaim", Boolean.toString(shouldReclaim));
        if (shouldReclaim) {
            entity.set("reclaimReason", rc.getReclaimReason());
        }
    }

    private String marshallArray(Map<String, Integer> map) {
        StringBuilder buf = new StringBuilder();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (buf.length() > 0) {
                buf.append(", ");
            }
            buf.append(e.getKey() + " [" + e.getValue() + "]");
        }
        return buf.toString();
    }
}
