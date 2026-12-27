package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.ServiceInstances;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.helpers.ServiceHealth;
import com.ebay.cloud.reparo.helpers.VipHealth;
import com.ebay.cloud.reparo.stateserver.PaginationUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerApp;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
/*
** Index Live Application Services and their health
*/
public class BuildAppmon extends Task implements Runnable {

    public static final String UNKNOWN = "n/a";
    public static final String APPLICATION = "A";
    public static final String WEBTIER = "W";

    public static final String[] FORMATS = {
        "INDEXER Application appServiceId A|appServiceId|architecture|appService|managedby|account-label|nugget|size|odbMoName|status|healthy|healthstatus|healthPercent|ready|down|downLive|downPercent|warn|warnPercent|maintenance|servicedown|warning|hasC3|sizeC3|healthPercentC3|readyC3|downC3|warnC3|maintenanceC3|servicedownC3|webtiershealthy",
        "INDEXER WebTier fqdn W|appServiceId|architecture|appService|managedby|size|status|fqdn|protocol|portmap|healthy|healthstatus"
    };

    public BuildAppmon() {
        super(IndexManager.APPMON_INDEX, 
            "Applicaiton Service Health Index");
    }

    public boolean build() {
        OutputStream out = null;
        try {
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(),
                IndexManager.APPMON_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.APPMON_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.APPMON_INDEX, FORMATS);

            HashSet<String> blacklist = PaasContext.getSetProperty("indexer.appmon.blacklist");
            if (!buildAppmon(out, blacklist)) {
                return false;
            }

            ((GZIPOutputStream)out).finish();
            ((GZIPOutputStream)out).flush();
            out.close();
            out = null;
            if (isCancelled()) { 
                return false;
            }

            src.renameTo(dst);
            boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(),
                IndexManager.APPMON_INDEX);
            if (reloaded) {
                LOG.DEBUG(this, "Index reloaded, now deploying index");
                indexManager.deployIndex(indexManager.getMaster(), 
                    IndexManager.APPMON_INDEX, null);
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building appmon index");
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (Exception oe) {
                    //ignore
                }
            }
        }
        return false;
    }

    private boolean buildAppmon(final OutputStream out, final HashSet<String> blacklist) {
        LOG.INFO(this, "Application Monitoring Index initiated.");
        ExecutorService executor = PaasContext.newFixedThreadPool(5, 30000);
        Collection<Callable<Boolean>> tasks = new ArrayList<Callable<Boolean>>();

        try {
            EntityResult r = PaginationUtil.allApplicationServices(true, true,
                StateServer.SOURCE.DEFAULT);
            if (r != null && r.getTotalNum() > 0) {
                LOG.DEBUG(this, "Indexing " + r.getTotalNum() + " live application serivces");
                for (final Entity e : r.getResult()) {
                    if (isCancelled()) {
                        break;
                    }

                    final String label = getLabel(e);
                    if (!isBlacklisted(blacklist, label)) {
                        tasks.add(new Callable<Boolean>() {
                            public Boolean call() throws Exception {
                                return new Boolean(indexApp(out, e, label));
                            }
                        });
                    }
                }

                List<Future<Boolean>> results = executor.invokeAll(tasks, 45, TimeUnit.MINUTES);
                executor.shutdown();
                for (Future<Boolean> f : results) {
                    if (!f.get()) {
                        LOG.INFO(this, "Appmon Index build failed.");
                        return false;
                    }
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing app service data.");
        } finally {
            executor.shutdownNow();
        }

        return false;
    }

    private boolean indexApp(final OutputStream out, final Entity e, final String label) {
        try {
            // Calculate health of app service
            StateServerApp stateApp = StateServer.getInstance().getStateServerApp();
            EntityResult instances = stateApp.serviceInstances(e.getName());
            if (instances == null || instances.getTotalNum() == 0) {
                return true;
            }

            ServiceInstances.assetExtensions(IndexManager.getInstance().getMaster(),
                instances);

            StringBuilder buf = new StringBuilder();
            buf.append(e.getName()).append('|');
            addAttribute(buf, e, StateConstants.ARCHITECTURE);
            buf.append(label.replace('|', '.')).append('|');
            addAttribute(buf, e, StateConstants.MANAGEDBY);
            addAttribute(buf, e, StateConstants.ACCOUNT_LABEL);
            addAttribute(buf, e, StateConstants.NUGGET);
            addAttribute(buf, e, StateConstants.SIZE);
            addAttribute(buf, e, StateConstants.ODB_ID);
            addAttribute(buf, e, StateConstants.STATUS);

            ServiceHealth health = new ServiceHealth(e, instances, true);
            // A Live app must be marked LIVE and have one or more LIVE instances
            if (!health.isLiveApp()) {
                return true;
            }
            health.marshallHealth();
            Entity hentity = e.getSingleChild("health"); 

            addAttribute(buf, hentity, StateConstants.HEALTHY);
            addAttribute(buf, hentity, StateConstants.HEALTHSTATUS);
            addAttribute(buf, hentity, "healthPercent");
            addAttribute(buf, hentity, "ready");
            addAttribute(buf, hentity, "down");
            addAttribute(buf, hentity, "downLive");
            addAttribute(buf, hentity, "downPercent");
            addAttribute(buf, hentity, "warn");
            addAttribute(buf, hentity, "warnPercent");
            addAttribute(buf, hentity, "maintenance");
            addAttribute(buf, hentity, "servicedown");
            addAttribute(buf, hentity, StateConstants.WARNING);
            addAttribute(buf, hentity, "hasC3");
            addAttribute(buf, hentity, "sizeC3");
            addAttribute(buf, hentity, "healthPercentC3");
            addAttribute(buf, hentity, "readyC3");
            addAttribute(buf, hentity, "downC3");
            addAttribute(buf, hentity, "warnC3");
            addAttribute(buf, hentity, "maintenanceC3");
            addAttribute(buf, hentity, "servicedownC3");

            // Web Tiers not utilized at this time.
            // indexWebTiers(out, e, label);
            addAttribute(buf, e, "webtiershealthy");

            synchronized(out) {
                out.write(APPLICATION.getBytes());
                out.write('|');
                out.write(buf.toString().getBytes());
                out.write('\n');
            }

            return true;
        } catch (Exception ex) {
            LOG.ERROR(this, ex, "Failure indexing app service: " + e.getName());
        }

        return false;
    }

    private void addAttribute(final StringBuilder buf, final Entity e, final String name) {
        String val = e.get(name);
        if (StringUtils.isBlank(val)) {
            val = UNKNOWN;
        }
        buf.append(val.trim().replace('|', '.')).append('|');
    }

    private String getLabel(Entity e) {
        String label = e.get(StateConstants.LABEL);
        if (StringUtils.isBlank(label)) {
            label =  StateServerUtil.extractAppLabel(e.getName());
        }
        return label;
    }

    private boolean isBlacklisted(final HashSet<String> blacklist, final String label) {
        if (StringUtils.isBlank(label)) {
            return true;
        }
        if (blacklist == null || blacklist.size() == 0) {
            return false;
        }
        return blacklist.contains(label);
    }
}
