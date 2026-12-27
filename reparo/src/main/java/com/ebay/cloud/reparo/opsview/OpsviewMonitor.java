package com.ebay.cloud.reparo.opsview;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.DurationFormatUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.irc.IRCManager;
import com.ebay.cloud.reparo.irc.IRCUtil;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.opsview.monitors.BaseMonitor;
import com.ebay.cloud.reparo.opsview.monitors.GenericAppMonitor;
import com.ebay.cloud.reparo.opsview.monitors.IAASMonitor;
import com.ebay.cloud.reparo.opsview.monitors.InternalMonitor;
import com.ebay.cloud.reparo.opsview.monitors.MonitorConstants;
import com.ebay.cloud.reparo.opsview.monitors.NovaIdentityMonitor;
import com.ebay.cloud.reparo.opsview.monitors.RaptorAppMonitor;
import com.ebay.cloud.reparo.opsview.monitors.ZabbixMonitor;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.hazelcast.map.IMap;

public class OpsviewMonitor {

    private final static String[] STATUS_DUPLICATE = {
            MonitorConstants.HEALTH_STATE, MonitorConstants.HEALTH,
            MonitorConstants.HEALTH_PERCENT, MonitorConstants.INSTANCES };
    private final static String[] ALERT_PROPERTIES = {
            MonitorConstants.HEALTH_STATE, MonitorConstants.HEALTH,
            MonitorConstants.HEALTH_PERCENT, MonitorConstants.INSTANCES,
            MonitorConstants.LINK_STATE, MonitorConstants.LINK_HEALTH };

    /*
    ** Note: This monitor service is setup via base.properites cron entry:
    **      ctx.crontab.OpsviewMonitor 
    ** and runs every 15 minutes on all nodes in the cluster. 
    ** Only the leader node performs the monitoring.
    */
    public static void monitor() {
        if (!OpsviewManager.OPSVIEW_ENABLE ||
            !OpsviewManager.getInstance().isEnabled() ||
            !CacheManager.getInstance().isLeader()) {
            LOG.DEBUG(OpsviewMonitor.class, "Ignoring Opsview monitor refresh request, not leader");
            return;
        }
        forceMonitor();
    }

    public static void forceMonitor() {

        LOG.DEBUG(OpsviewMonitor.class, "Running Opsview monitor on all views");
        long systemTime = System.currentTimeMillis();
        int numThreads = PaasContext.getIntProperty("indexer.breakfix.numThreads", 12);
        ExecutorService executor = PaasContext.newBlockingThreadPool(numThreads, 300000);
        Map<String, String> healthStates = new HashMap<String, String>();
        Map<String, String> linkStates = new HashMap<String, String>();
        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            IMap status = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_STATUS);
            if (model == null || status == null) {
                LOG.ERROR(OpsviewMonitor.class, "Failure loading Opsview model/status maps");
                return;
            }

            executor.submit(new InternalMonitor());

            // Run through model and run corresponding performance metrics for 
            // each model member in CACHE_OPSVIEW_MODEL and update with top level
            // status and stash a STATUS metric as well (indexed by ID)
            for (Object o : model.values()) {
                Entity e = (Entity)o;

                // Stash the health state for notifications on state change
                String state = e.get(MonitorConstants.HEALTH_STATE);
                if (!StringUtils.isBlank(state) && 
                    !state.equals(OpsviewUtil.HEALTH.Offline.toString()) &&
                    !state.equals(OpsviewUtil.HEALTH.Disabled.toString())) {
                    healthStates.put(e.get("id"), state);
                }

                String linkState = e.get(MonitorConstants.LINK_STATE);
                if (!StringUtils.isBlank(linkState) && 
                    !linkState.equals(OpsviewUtil.HEALTH.Offline.toString()) &&
                    !linkState.equals(OpsviewUtil.HEALTH.Disabled.toString())) {
                    linkStates.put(e.get("id"), linkState);
                }

                Runnable worker = new OpsviewMonitor.MonitorWorker(model, 
                    status, e);
                executor.submit(worker);
            }

            // Wait for up to 30 minutes for all threads to finish
            executor.shutdown();
            try {
                executor.awaitTermination(30, TimeUnit.MINUTES);
            } catch (Exception ex) {
                LOG.DEBUG(OpsviewMonitor.class, "Executor timed out");
            } finally {
                executor.shutdownNow();
                executor = null;
            }

            // Calculate link dependency health and roll up as LINK_STATE
            for (Object o : model.values()) {
                Entity e = (Entity)o;
                if (e.contains("links") && healthStates.containsKey(e.get("id"))) {
                    HashSet<String> visited = new HashSet<String>();
                    visited.add(e.get("id"));
                    int deps = e.get("links").split(" ").length;
                    boolean linkAlert = isAlert(status, e.get("links"), visited);
                    if (linkAlert) {
                        e.set(MonitorConstants.LINK_STATE, OpsviewUtil.HEALTH.Alert.toString());
                        e.set(MonitorConstants.LINK_HEALTH, 
                            Integer.toString(deps) + " dependencies, one or more are alerting");
                    } else {
                        e.set(MonitorConstants.LINK_STATE, OpsviewUtil.HEALTH.Healthy.toString());
                        e.set(MonitorConstants.LINK_HEALTH, 
                            Integer.toString(deps) + " dependencies, all are ok");
                    }
                    model.put(e.get("id"), e);
                }
            }

            for (Object o : model.values()) {
                Entity e = (Entity)o;
                String state = e.get(MonitorConstants.HEALTH_STATE);
                String oldState = healthStates.get(e.get("id"));
                String linkState = e.get(MonitorConstants.LINK_STATE);
                String oldLinkState = linkStates.get(e.get("id"));

                boolean stateChange = (!StringUtils.isBlank(oldState) && 
                    !StringUtils.isBlank(state) &&
                    !oldState.equalsIgnoreCase(state));
                boolean linkStateChange = (!StringUtils.isBlank(oldLinkState) && 
                    !StringUtils.isBlank(linkState) &&
                    !oldLinkState.equalsIgnoreCase(linkState));

                if (state.equalsIgnoreCase(OpsviewUtil.HEALTH.Outage.toString())) {
                    if (stateChange) {
                        if (PaasContext.getBooleanProperty("opsview.notify.enable", false) &&
                            e.contains("email")) {
                            emailNotify(e, e.get("email"), getMonitor(Long.parseLong(e.get("id"))));
                        }
                        if (PaasContext.getBooleanProperty("opsview.irc.enable", false)) {
                            ircNotify(e);
                        }
                        if (PaasContext.getBooleanProperty("opsview.messaging.enable", false)) {
                            MessagingManager.getInstance().send(MessagingManager.CATEGORY.outage,
                                MessagingManager.TYPE.VIEW, OpsviewUtil.getMessagingId(e),
                                "Lumos:Outage " + e.get(MonitorConstants.HEALTH), 
                                "reparo");
                        }
                    }
                } else if (state.equalsIgnoreCase(OpsviewUtil.HEALTH.Alert.toString())) {
                    if (stateChange) {
                        if (PaasContext.getBooleanProperty("opsview.irc.enable", false)) {
                            ircNotify(e);
                        }
                        if (PaasContext.getBooleanProperty("opsview.messaging.enable", false)) {
                            MessagingManager.getInstance().send(MessagingManager.CATEGORY.outage,
                                MessagingManager.TYPE.VIEW, OpsviewUtil.getMessagingId(e),
                                "Lumos:Alert " + e.get(MonitorConstants.HEALTH), 
                                "reparo");
                        }
                    }
                } else if (OpsviewUtil.HEALTH.Alert.toString().equals(linkState)) {
                    if (linkStateChange) {
                        if (PaasContext.getBooleanProperty("opsview.messaging.enable", false)) {
                            MessagingManager.getInstance().send(MessagingManager.CATEGORY.outage,
                                MessagingManager.TYPE.VIEW, OpsviewUtil.getMessagingId(e),
                                "Lumos:Dependency-Alert " + e.get(MonitorConstants.LINK_HEALTH), 
                                "reparo");
                        }
                    }
                } else if (state.equalsIgnoreCase(OpsviewUtil.HEALTH.Warning.toString())) {
                    if (stateChange || linkStateChange) {
                        if (PaasContext.getBooleanProperty("opsview.messaging.enable", false)) {
                            MessagingManager.getInstance().send(MessagingManager.CATEGORY.outage,
                                MessagingManager.TYPE.VIEW, OpsviewUtil.getMessagingId(e),
                                "Lumos:Warning " + 
                                (e.contains(MonitorConstants.HEALTH) ? e.get(MonitorConstants.HEALTH) : ""),
                                "reparo");
                        }
                    }
                } else if (state.equalsIgnoreCase(OpsviewUtil.HEALTH.Healthy.toString())) {
                    if (stateChange || linkStateChange) {
                        if (PaasContext.getBooleanProperty("opsview.messaging.enable", false)) {
                            MessagingManager.getInstance().send(MessagingManager.CATEGORY.outage,
                                MessagingManager.TYPE.VIEW, OpsviewUtil.getMessagingId(e), 
                                "Lumos:Healthy " + 
                                (e.contains(MonitorConstants.HEALTH) ? e.get(MonitorConstants.HEALTH) : ""),
                                "reparo");
                        }
                    }
                }
            }

            OpsviewMetadata.setMetadata("Monitor Host", PaasContext.getHostname());
            OpsviewMetadata.setMetadata("Monitor Execution", DateUtil.now() + 
                " Duration: " + DurationFormatUtils.formatPeriod(systemTime,
                System.currentTimeMillis(), "m:ss.SSS"));

        } catch (Exception e) {
            LOG.ERROR(OpsviewMonitor.class, e, "Failure running Opsview monitor");
        } finally {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        }
    }

    public static EntityResult getMonitors() {
        if (!OpsviewManager.OPSVIEW_ENABLE ||
            !OpsviewManager.getInstance().isEnabled()) {
            return new EntityResult();
        }

        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            if (model == null) {
                LOG.ERROR(OpsviewMonitor.class, "Failure loading Opsview model map");
                return new EntityResult();
            }
            return new EntityResult(new ArrayList(model.values()));
        } catch (Exception e) {
            LOG.ERROR(OpsviewMonitor.class, e, "Failure retrieving Opsview monitors");
        }

        return new EntityResult();
    }

    public static Entity getMonitor(long id) {
        if (!OpsviewManager.OPSVIEW_ENABLE ||
            !OpsviewManager.getInstance().isEnabled()) {
            return null;
        }

        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            IMap status = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_STATUS);
            if (model == null || status == null) {
                LOG.ERROR(OpsviewMonitor.class, "Failure loading Opsview model/status maps");
                return null;
            }

            Entity entity = (Entity)model.get(Long.toString(id));
            if (entity == null) {
                return null;
            }

            // Rebuild an entity to return to the caller
            Entity monitor = new Entity(entity);
            Entity health = (Entity)status.get(Long.toString(id));
            if (health != null) {
                monitor.addChild("status", health);
                if (entity.contains("links")) {
                    for (String link : entity.get("links").split(" ")) {
                        Entity lhealth = (Entity)status.get(link);
                        if (lhealth != null) {
                            Entity lentity = (Entity)model.get(lhealth.get("id"));
                            if (lentity != null) {
                                lhealth.set(MonitorConstants.LINK_STATE, 
                                    lentity.get(MonitorConstants.LINK_STATE));
                            }
                            monitor.addChild("links", lhealth);
                        }
                    }
                }
            }

            return monitor;
        } catch (Exception e) {
            LOG.ERROR(OpsviewMonitor.class, e, "Failure retrieving Opsview monitor entity");
        }
        return null;
    }

    public static boolean isAlert(IMap status, String links, Set<String> visited) {
        if (StringUtils.isBlank(links)) {
            return false;
        }

        for (String link : links.split(" ")) {
            if (visited.contains(link)) {
                continue;
            }

            visited.add(link);
            Entity health = (Entity)status.get(link);
            if (health != null) {
                if (OpsviewUtil.HEALTH.Outage.toString().equals(health.get(MonitorConstants.HEALTH_STATE)) ||
                    OpsviewUtil.HEALTH.Alert.toString().equals(health.get(MonitorConstants.HEALTH_STATE))) {
                    return true;
                }

                if (isAlert(status, health.get("links"), visited)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static void ircNotify(final Entity entity) {
        if (!PaasContext.getBooleanProperty("irc.enable", false)) {
            return;
        }

        try {
            IRCManager.getInstance().sendMessage(
                IRCUtil.formatOpsviewOutageMessage(entity.get("id"), entity.getName()));
        } catch (Exception e) {
            LOG.ERROR(OpsviewMonitor.class, e, "Failure sending IRC outage alert for " + 
                entity.getName());
        }
    }

	public static void emailNotify(final Entity entity, String email, Entity monitor) {
		if (!StringUtils.isBlank(PaasContext.getProperty("opsview.alert.cc"))) {
			if (!StringUtils.isBlank(email)) {
				email += ",";
			}
			email += PaasContext.getProperty("opsview.alert.cc");
		}
		if (StringUtils.isBlank(email)) {
			return;
		}
        try {
            String subject = "Reparo Alert for " + entity.getName() + ": " + DateUtil.now();
            Map<String, String> properties = new HashMap<String, String>();
            properties.putAll(PaasContext.getProperties());
            properties.put("subject", subject);
            properties.put("view", entity.getName());
			String alldependencies = "";
			String allvips = "";
			
			if (monitor.contains("links")) {
				List<Entity> dependencies = monitor.getChildren("links");
				if (dependencies != null && dependencies.size() > 0) {
					for (Entity dependency : dependencies) {
						alldependencies += dependency.getName() + " : " + dependency.get(MonitorConstants.HEALTH_STATE) + "<br>";
					}
					properties.put("dependencies", alldependencies);
				}
			} else {
				properties.put("dependencies", "");
			}

			List<String> viplist = retrieveVips(monitor);
			if (viplist != null && viplist.size() > 0) {
				for (String vipcheck : viplist) {
					allvips += vipcheck + "</br>";
				}
				properties.put("vips", allvips);
			} else {
				properties.put("vips", "n/a");
			}

            for (String dup : OpsviewMonitor.ALERT_PROPERTIES) {
                if (entity.contains(dup)) {
                    properties.put(dup, entity.get(dup));
                } else {
                    properties.put(dup, "n/a");
                }
            }
            EmailClient client = EmailClient.getInstance();
            if (client.sendHTML(subject,
                PropertyExpander.expandFile(PaasContext.getHome() +
                    PaasContext.getProperty("ctx.mail.notify.opsalert.template"), 
                    properties), email, null, null)) {
                LOG.WARN(OpsviewMonitor.class, "Opsview outage alert for " + entity.getName() + 
                    " email sent to: " + email);
            } else {
                LOG.ERROR(OpsviewMonitor.class, "Opsview outage alert for " + entity.getName() + 
                    " email send failure.");
            }
        } catch (Exception e) {
            LOG.ERROR(OpsviewMonitor.class, e, "Failure sending outage email for " + 
                entity.getName() + " to email: " + email);
        }
    }
    
    public static List<String> retrieveVips(Entity monitorDetails) {
    	List<String> vips = new ArrayList<String>();
    	try {
        	if (monitorDetails.contains("data")) {
            	String data = monitorDetails.get("data");
            	JSONObject dataJSON = JSONObject.fromObject(data);
            	if (dataJSON.has("vip_url1") && StringUtils.isNotBlank(dataJSON.getString("vip_url1"))) {
            		String vip1 = dataJSON.getString("vip_url1");
            		vips.add(vip1);
            	}
            	if (dataJSON.has("vip_url2") && StringUtils.isNotBlank(dataJSON.getString("vip_url2"))) {
            		String vip2 = dataJSON.getString("vip_url2");
            		vips.add(vip2);
            	}
            	if (dataJSON.has("vip_url3") && StringUtils.isNotBlank(dataJSON.getString("vip_url3"))) {
            		String vip3 = dataJSON.getString("vip_url3");
            		vips.add(vip3);
            	}
            	if (dataJSON.has("vip_url4") && StringUtils.isNotBlank(dataJSON.getString("vip_url4"))) {
            		String vip4 = dataJSON.getString("vip_url4");
            		vips.add(vip4);
            	}
            	if (dataJSON.has("vip_url5") && StringUtils.isNotBlank(dataJSON.getString("vip_url5"))) {
            		String vip5 = dataJSON.getString("vip_url5");
            		vips.add(vip5);
            	}
            	if (dataJSON.has("vip_url6") && StringUtils.isNotBlank(dataJSON.getString("vip_url6"))) {
            		String vip6 = dataJSON.getString("vip_url6");
            		vips.add(vip6);
            	}
            }	
    	} catch (Exception e) {
    		LOG.ERROR(OpsviewMonitor.class, e, "Failure retrieving vip information for " + 
                    monitorDetails.getName());
    	}   
    	return vips;
    }

    static class MonitorWorker implements Runnable {

        private final IMap m_model;
        private final IMap m_status;
        private final Entity m_entity;

        public MonitorWorker(final IMap model, final IMap status, final Entity e) {
            m_model = model;
            m_status = status;
            m_entity = e;
            LOG.DEBUG(OpsviewMonitor.class, "Refreshing Opsview monitor: " + 
                m_entity.getName() + " / " + m_entity.getType());
        }

        @Override
        public void run() {
            try {
                if ("false".equals(m_entity.get("monitored"))) {
                    m_status.remove(m_entity.get("id"));
                    m_entity.remove(MonitorConstants.LINK_STATE);
                    for (String dup : OpsviewMonitor.STATUS_DUPLICATE) {
                        m_entity.remove(dup);
                    }
                    m_entity.set(MonitorConstants.HEALTH_STATE, 
                        OpsviewUtil.HEALTH.Disabled.toString());
                } else {
                    BaseMonitor monitor = getMonitor();
                    Entity health = monitor.marshallHealth();
                    health.set("links", m_entity.get("links"));
                    m_status.put(m_entity.get("id"), health);
                    for (String dup : OpsviewMonitor.STATUS_DUPLICATE) {
                        m_entity.set(dup, health.get(dup));
                    }
                    m_entity.remove(MonitorConstants.LINK_STATE);
                }

                // Must reset the entity so it is copied by hazelcast to other nodes
                m_model.put(m_entity.get("id"), m_entity);
            } catch (Exception me) {
                LOG.ERROR(OpsviewMonitor.class, me, 
                    "Failure building monitor: " + m_entity.getName());
            }
        }

        private BaseMonitor getMonitor() throws Exception {
            if (OpsviewUtil.TYPES.applicationService.toString().equals(m_entity.getType())) {
                if (OpsviewUtil.SUBTYPES.IAASApp.toString().equals(m_entity.get("subtype"))) {
                    return new IAASMonitor(m_entity.get("id"), 
                        m_entity.getName(), m_entity.getType(), 
                        m_entity.get("serviceid"), m_entity.get("data"));
                } else if (OpsviewUtil.SUBTYPES.GenericApp.toString().equals(m_entity.get("subtype"))) {
                    return new GenericAppMonitor(m_entity.get("id"), 
                        m_entity.getName(), m_entity.getType(), 
                        m_entity.get("serviceid"), m_entity.get("data"));
                } else {
                    return new RaptorAppMonitor(m_entity.get("id"), 
                        m_entity.getName(), m_entity.getType(), 
                        m_entity.get("serviceid"), m_entity.get("data"));
                }
            } else if (OpsviewUtil.TYPES.serverGroup.toString().equals(m_entity.getType())) {
                if (OpsviewUtil.SUBTYPES.NovaIdentityServers.toString().equals(m_entity.get("subtype"))) {
                    return new NovaIdentityMonitor(m_entity.get("id"), 
                        m_entity.getName(), m_entity.getType(), 
                        m_entity.get("serviceid"), m_entity.get("data"));
                }
            } else if (OpsviewUtil.TYPES.zabbixMonitor.toString().equals(m_entity.getType())) {
                if (OpsviewUtil.SUBTYPES.C3Zabbix.toString().equals(m_entity.get("subtype"))) {
                    return new ZabbixMonitor(m_entity.get("id"), 
                        m_entity.getName(), m_entity.getType(), 
                        m_entity.get("serviceid"), m_entity.get("data"));
                }
            }

            return new BaseMonitor(m_entity.get("id"), 
                m_entity.getName(), m_entity.getType(), 
                m_entity.get("serviceid"), m_entity.get("data"));
        }
    }
}
