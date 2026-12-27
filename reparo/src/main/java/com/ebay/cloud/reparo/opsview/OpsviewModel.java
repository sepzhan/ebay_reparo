package com.ebay.cloud.reparo.opsview;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.TimeUnit;
import org.apache.commons.lang.StringUtils;

import com.hazelcast.map.IMap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.Opsviews;
import com.ebay.cloud.reparo.db.Opsviews.OpsviewObject;
import com.ebay.cloud.reparo.opsview.monitors.MonitorConstants;
import com.ebay.cloud.reparo.opsview.OpsviewMonitor;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

public class OpsviewModel
{
    private final static String[] APP_DUPLICATE = {
        StateConstants.CLASS_OF_SERVICE,
        StateConstants.CONTACT, StateConstants.CONTACTNUMBER, 
        StateConstants.TEAMDL, StateConstants.USERID,
        StateConstants.ESCALATION, StateConstants.ESCALATIONNUMBER,
        StateConstants.ACCOUNT_LABEL, StateConstants.ACCOUNT_DL,
        StateConstants.NUGGET, StateConstants.ARCHITECTURE };

    public static boolean hasModel() {
        if (!OpsviewManager.OPSVIEW_ENABLE) {
            return false;
        }
        LOG.INFO(OpsviewModel.class, "Opsview has model start");
        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            LOG.INFO(OpsviewModel.class, "Opsview has model end>>>"+model);
            if (model != null && model.size() > 0) {
                return true;
            }
            LOG.INFO(OpsviewModel.class, "Opsview model found on startup.");
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure checking Opsview model");
        }
        return false;
    }

    public static void resetModel() {
        if (!OpsviewManager.OPSVIEW_ENABLE ||
            !OpsviewManager.getInstance().isEnabled() ||
            !CacheManager.getInstance().isLeader()) {
            return;
        }

        LOG.INFO(OpsviewModel.class, "Force refresh of opsview model.");
        CacheManager.getInstance().hardReset();
        OpsviewModel.loadModel();
        OpsviewMonitor.monitor();
    }

    public static void reloadModel() {
        if (!OpsviewManager.OPSVIEW_ENABLE ||
            !OpsviewManager.getInstance().isEnabled()) {
            return;
        }

        OpsviewModel.loadModel();
    }

    public static boolean loadModel() {
        if (!OpsviewManager.OPSVIEW_ENABLE) {
            return false;
        }
        
        if (PaasContext.isStaging()) {
            return true;
        }
        
        boolean failed = false;
        LOG.INFO(OpsviewModel.class, 
            "Loading Opsview model from DB and saving to cache.");
        try {
            // Lock the OpsviewModel and then reload from DB or run monitor.
            Lock lock = CacheManager.getInstance().getLock(OpsviewManager.OPSVIEW_LOCK);
            LOG.INFO(OpsviewModel.class, "Opsview has lock >>> "+lock);
            if (lock != null && lock.tryLock (2, TimeUnit.SECONDS)) {
                try {  
                    LOG.INFO(OpsviewModel.class, 
                        "Loading opsview model from DB and setting in hashmap.");
                    List<OpsviewObject> olist = Opsviews.load();
                    LOG.INFO(OpsviewModel.class, "Opsview load from DB returned: " +
                        (olist == null ? "null" : "elements: " + olist.size()));
                    int total = 0;
                    if (olist != null) {
                        for (OpsviewObject oview : olist) {
                            Entity e = OpsviewModel.loadNode(oview);
                            if (e != null) {
                                total++;
                            } else {
                                failed = true;
                            }
                        }
                    }
                    OpsviewMetadata.setMetadata("Model Loaded", DateUtil.now());
                    OpsviewMetadata.setMetadata("Model Nodes", Integer.toString(total));
                    LOG.INFO(OpsviewModel.class, "Opsview model (re)loaded.");
                } finally {  
                    lock.unlock();  
                }
            } else {
                LOG.INFO(OpsviewModel.class, "Opsview model locked, ignore reload.");
            }
            return !failed;
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure loading Opsview model");
        }

        return false;
    }

    public static String getId(final String name) {
        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            if (model == null) {
                LOG.ERROR(OpsviewModel.class, "Failure getting Opsview node: " +
                    name + " no model map available.");
                return null;
            }

            for (Object o : model.values()) {
                Entity e = (Entity)o;
                if (name.equals(e.getName())) {
                    return e.get("id");
                }
            }
        } catch (Exception ex) {
            LOG.ERROR(OpsviewModel.class, ex, "Failure looking up Opsview node: " +
                name);
        }
        return null;
    }

    public static Entity loadNode(OpsviewObject opsview) {
        try {
            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            if (model == null) {
                LOG.ERROR(OpsviewModel.class, "Failure loading Opsview node: " +
                    opsview.getName() + " no model map available.");
                return null;
            }

            Entity e = (Entity)model.get(Long.toString(opsview.getId()));
            if (e == null) {
                e = new Entity(Entity.OPSVIEW_SERVICE, 
                    opsview.getType(), opsview.getName());
                e.set(MonitorConstants.HEALTH_STATE, OpsviewUtil.HEALTH.Offline.toString());
            }
            e.set("id", Long.toString(opsview.getId()));
            e.set("root", Boolean.toString(opsview.isRoot()));
            e.set("monitored", Boolean.toString(opsview.isMonitored()));
            if (!opsview.isMonitored()) {
                e.set(MonitorConstants.HEALTH_STATE, OpsviewUtil.HEALTH.Disabled.toString());
            }
            e.set("created", opsview.getDate());
            e.set("description", opsview.getDesc());
            e.set("owner", opsview.getOwner());
            e.set("email", opsview.getEmail());
            e.set("serviceurl", opsview.getServiceURL());
            e.set("subtype", opsview.getSubtype());
            e.set("category", opsview.getCategory());
            e.set("serviceid", opsview.getServiceid());
            e.set("data", opsview.getData());
            e.set("links", StringUtils.join(opsview.getLinks(), " "));

            // If this is an application service, query and set application service details
            if (OpsviewUtil.TYPES.applicationService.toString().equals(e.getType())) {
                OpsviewModel.loadApp(e);
            }

            model.set(e.get("id"), e);
            return e;
        } catch (Exception ex) {
            LOG.ERROR(OpsviewModel.class, ex, "Failure loading Opsview node: " +
                opsview.getName());
        }
        return null;
    }

    public static void loadApp(Entity appmodel) {
        try {
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult result = stateApp.applicationService(appmodel.get("serviceid"));
            if (result.getTotalNum() == 1) {
                Entity app = result.getSingle();
                for (String dup : APP_DUPLICATE) {
                    if (!app.contains(dup)) {
                        continue;
                    }
                    appmodel.set(dup, app.get(dup));
                }
            } else {
                LOG.ERROR(OpsviewModel.class, "Opsview " + appmodel.getName() + 
                    " app service not found: " + appmodel.get("serviceid"));
            }
        } catch (Exception ae) {
            LOG.ERROR(OpsviewModel.class, ae, "Failure loading Opsview app service: " +
                appmodel.getName());
        }
    }

    public static boolean addNode(OpsviewObject opsview) {
        try {
            if (!Opsviews.insert(opsview)) {
                LOG.ERROR(OpsviewModel.class, "Failure adding Opsview node: " +
                    opsview.getName());
                return false;
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure adding Opsview node: " +
                opsview.getName());
        }
        return false;
    }

    public static boolean updateNode(OpsviewObject opsview, List<String> links) {
        if (opsview.getId() <= 0) {
            LOG.ERROR(OpsviewModel.class, "Failure updating Opsview invalid id: " + 
                opsview.getId());
            return false;
        }
        try {
            if (!Opsviews.update(opsview)) {
                LOG.ERROR(OpsviewModel.class, 
                    "Failure updating Opsview node: " +
                    opsview.getName());
                return false;
            }
            if (!Opsviews.removeLinks(opsview.getId())) {
                LOG.ERROR(OpsviewModel.class, 
                    "Failure removing links from Opsview node: " +
                    opsview.getName());
                return false;
            }

            for (String link : links) {
                try {
                    OpsviewModel.addLink(opsview.getId(), Long.parseLong(link));
                } catch (Exception le) {
                    LOG.ERROR(OpsviewModel.class, le, 
                        "Failure updating dependencies: " +
                        opsview.getName() + " / " + opsview.getId() + 
                        " -> " + link);
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure updating Opsview node: " +
                    opsview.getName());
        }
        return false;
    }

    public static boolean addLink(long parentId, long childId) {
        if (parentId <= 0 || childId <= 0) {
            LOG.ERROR(OpsviewModel.class, "Failure adding Opsview invalid link: " + 
                parentId + " -> " + childId);
            return false;
        }
        try {
            if (!Opsviews.addLink(parentId, childId)) {
                LOG.ERROR(OpsviewModel.class, "Failure adding Opsview link: " + 
                    parentId + " -> " + childId);
                return false;
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure adding Opsview link: " +
                parentId + " -> " + childId);
        }
        return false;
    }

    public static boolean removeLink(long parentId, long childId) {
        if (parentId <= 0 || childId <= 0) {
            LOG.ERROR(OpsviewModel.class, "Failure removing Opsview invalid link: " + 
                parentId + " -> " + childId);
            return false;
        }
        try {
            if (!Opsviews.removeLink(parentId, childId)) {
                LOG.ERROR(OpsviewModel.class, "Failure removing Opsview link: " + 
                    parentId + " -> " + childId);
                return false;
            }
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure removing Opsview link: " +
                parentId + " -> " + childId);
        }
        return false;
    }

    public static boolean deleteNode(final String name, long id) {
        if (StringUtils.isBlank(name) || id <= 0) {
            LOG.ERROR(OpsviewModel.class, "Failure deleting Opsview invalid node: " + 
                name + " -> " + id);
            return false;
        }

        try {
            if (!Opsviews.delete(id)) {
                LOG.ERROR(OpsviewModel.class, "Failure deleting Opsview node: " + name);
                return false;
            }

            IMap model = CacheManager.getInstance().getMap(CacheManager.CACHE_OPSVIEW_MODEL);
            if (model == null) {
                LOG.ERROR(OpsviewModel.class, "Failure deleting Opsview node: " +
                    name + " no model map available.");
                return false;
            }

            LOG.DEBUG(OpsviewModel.class, "Removing " + name + " / " + id + " from opsview nodes.");
            model.remove(Long.toString(id));
            return true;
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure deleting Opsview node: " + name);
        }
        return false;
    }

    public static boolean monitorNode(final String name, long id, boolean enable) {
        if (StringUtils.isBlank(name) || id <= 0) {
            LOG.ERROR(OpsviewModel.class, "Failure updating Opsview monitoring, invalid node: " + 
                name + " -> " + id);
            return false;
        }

        try {
            if (!Opsviews.monitor(id, enable)) {
                LOG.ERROR(OpsviewModel.class, "Failure updating Opsview monitoring node: " + name);
                return false;
            }

            LOG.DEBUG(OpsviewModel.class, "Updated " + name + " monitoring for opsview node.");
            return true;
        } catch (Exception e) {
            LOG.ERROR(OpsviewModel.class, e, "Failure updating Opsview monitoring node: " + name);
        }
        return false;
    }
}
