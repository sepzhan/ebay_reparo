package com.ebay.cloud.reparo.config;

import com.ebay.cloud.reparo.agent.client.AgentState.ERROR;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessGetMetadataRequest;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.crontab.Crontab;
import com.ebay.cloud.reparo.crontab.CrontabEntry;
import com.ebay.cloud.reparo.crontab.CrontabListenerI;
import com.ebay.cloud.reparo.fqdn.FQDNUtil;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.LoadIndex;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.iaas.IaasUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.messaging.WsmClient;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.JobFailoverDaemon;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.kernel.presentation.config.ServeTrafficCfg;

import java.util.Collections;
import java.util.List;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringUtils;

public class StartupTasks {

    private static final String TESS_TAINT_DIAGNOSTIC_ASSET = "ASSET00837682";
    private static final String TESS_TAINT_ANNOTATION = "scheduler.alpha.kubernetes.io/taints";

    private static Initializable s_initializable = null;
    public static StartupTasks s_instance = null;

    public static StartupTasks getInstance() {
        if (s_instance == null) {
            getInitializable();
        }
        if (s_instance == null) {
            LOG.FATAL(StartupTasks.class, Thread.currentThread().getStackTrace(),
                "StartupTasks is not initialized!");
        }
        return s_instance;
    }

    public static synchronized Initializable getInitializable() {
        if (s_initializable == null) {
            BaseInitializable initializable = new BaseInitializable() {
                protected void initialize(final InitializationContext context) {
                    try {
                        s_instance = new StartupTasks();
                    } catch (Exception e) {
                        LOG.ERROR(IndexManager.class, e,
                            "Failure initializing startup tasks.");
                        throw new RuntimeException("Can't init startup tasks", e);
                    }
                }
                protected void shutdown(final InitializationContext context) {
                    s_initializable = null;
                }
            };
            s_initializable = initializable;
            return s_initializable;
        }
        return s_initializable;
    }

    public StartupTasks() throws Exception {
        // Check Peers Manager
        LOG.INFO(StartupTasks.class, "StartupTasks start to initialize");
        Boolean ignorePeersManagerFailure = PaasContext.getBooleanProperty("peersmanager.intialize.failure.ignore", false);
        if(!ignorePeersManagerFailure && PeersManager.getInstance().getCurrentClusterInstance() == null) {
            ServeTrafficCfg.disableTraffic();
            LOG.ERROR(this, "StartupTasks failed since PeersManager is not up. Traffic disabled.");
            return;
        }

        // Sync indexes prior to initializing traffic for the service
        if (PaasContext.getBooleanProperty("sync.startup.index", true)) {
            LOG.INFO(StartupTasks.class, "StartupTasks start to syncindex");
            syncIndexes();
        }

        // Start the jobs scheduler last so all managers available for running jobs
        LOG.INFO(this, "Job scheduler started.");
        JobsManager.getInstance().startScheduler();

        ServeTrafficCfg.enableTraffic();
        PaasContext.setHealth(true, false, null, null, "StartupTasks");
        LOG.INFO(this, "StartupTasks run and traffic enabled.");
    }

    public void postStartupInit() {
        LOG.INFO(this, "Running post-startup initialization tasks.");
        if (PaasContext.isDev()) {
            logTessTaintAnnotation();
        }
        loadCron();
        pruneJobs();
        JobsCronManager.checkScheduledJobsLocally();
        checkHealth();
        if (PaasContext.isProduction()) {
            checkIndexes();

            // Load and cache OSProfiles from IAAS
            IaasUtil.loadOSProfiles();
        }

        // Pre-load the DNS domain names to speed up Portus provisioning
        if (PaasContext.getBooleanProperty("portus.enable", false)) {
            FQDNUtil.loadDnsDomainnames();
        }

        // Generate Job Describe Map
        JobsManager.getInstance().generateJobDescribeMap();

        String msg;
        if (!PaasContext.isFirewallsHealthy()) {
            PaasContext.disableTraffic("Firewall rules conflict identified on startup");
            msg = "Reparo server started and is UNHEALTHY; firewall check failure";
        } else if (!PaasContext.isHealthy()) {
            msg = "Reparo server started and is UNHEALTHY; firewalls ok but dependency failures";
        } else {
            msg = "Reparo server is healthy; firewall and dependency checks ok";
        }

        if (MessagingManager.isAvailable() && PaasContext.isProduction()) {
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                msg + " (buildid " + PaasContext.getBuildId() + ")", null);
        }
        
        LOG.INFO(StartupTasks.class, "Completed startup tasks.");
    }

    private void logTessTaintAnnotation() {
        try {
            PerformResponse response = new TessGetMetadataRequest(TESS_TAINT_DIAGNOSTIC_ASSET).perform();
            if (!response.getStatus()) {
                LOG.WARN(this, "Startup Tess taint diagnostic failed for " + TESS_TAINT_DIAGNOSTIC_ASSET
                    + ", response: " + response.getResult());
                return;
            }

            JSONObject metadata = response.getResult().getJSONObject("response");
            JSONObject annotations = metadata.optJSONObject("annotations");
            String taints = annotations == null ? null : annotations.optString(TESS_TAINT_ANNOTATION, null);
            LOG.INFO(this, "Startup Tess taint diagnostic asset=" + TESS_TAINT_DIAGNOSTIC_ASSET
                + ", annotation=" + TESS_TAINT_ANNOTATION + ", value=" + taints);
        } catch (Exception e) {
            LOG.WARN(this, e, "Startup Tess taint diagnostic failed for " + TESS_TAINT_DIAGNOSTIC_ASSET);
        }
    }

    /***
     * Crontab creator wrapper for quick creation
     * @param intevalInMin
     * @param handler
     */
    private void createCronTask(String label, int intevalInMin, CrontabListenerI handler){
        if (intevalInMin <= 0) {
            LOG.INFO(this, "cron task [" +label + "] scheduled skipped since inteveral is set to" + intevalInMin);
            return;
        }
        
        Crontab crontab = Crontab.getInstance();
        CrontabEntry entry = null;
        try {
             entry = crontab.addCrontabEntry(intevalInMin, true, handler);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to create cron tab for " + label);
            return;
        }
        if (entry == null) {
            LOG.ERROR(this, "Failed to create cron tab for " + label);
            return;
        }
        entry.setLabel(label);
        LOG.INFO(this, "cron task [" +label + "] scheduled to run in " + intevalInMin + " minutes.");
        
    }
    
    private void createInternalCronTasks() {
        
        // perform Quartz table process lock test
        createCronTask("Quartz Process checks", 
                PaasContext.getIntProperty("ctx.quartz.lock.interval", 10),
                new CrontabListenerI() {
                    public void handleCrontabEntry(CrontabEntry entry) {
                        Health.checkProcessOfQuartz();
                    }
                });
        
        // Register the counter rotation
        createCronTask("Rotate Timers/Counters",
                1,
                new CrontabListenerI() {
                    public void handleCrontabEntry(CrontabEntry entry) {
                         Health.timers();
                         RollingCounter.rotateAllCounters();
                         RollingTimer.rotateAllTimers();
                    }
                });
       
        createCronTask("Check system health",
                PaasContext.getIntProperty("ctx.health.minutes", 0),
                new CrontabListenerI() {
                    public void handleCrontabEntry(CrontabEntry entry) {
                        Health.check();
                    }
                });
    }

    private void loadCron() {
        try {
            createInternalCronTasks();
            
            // Load Crontab configuration entries
            Crontab crontab = Crontab.getInstance();
            List<String> tasks = PaasContext.getListProperty("ctx.crontab.tasks");
            if (tasks != null) {
                for (String task : tasks) {
                    String cronstr = PaasContext.getProperty("ctx.crontab." + task);
                    if (!StringUtils.isBlank(cronstr)) {
                        crontab.addCrontabEntry(task, cronstr);
                    }
                }
            }
        } catch (Exception e) {
            LOG.WARN(StartupTasks.class, e, "Cron loader failed.");
        }
    }

    private void checkHealth() {
        if (PaasContext.isProduction() &&
            (PaasContext.getIntProperty("ctx.health.minutes", 10) > 10)) {
            LOG.INFO(StartupTasks.class, "Health check called at startup for initial test.");
            Health.check();
        }
    }

    private void pruneJobs() {
        try {
            if (!PaasContext.isProduction() &&
                PaasContext.getBooleanProperty("job.prune.enable", false)) {
                if (JobsManager.getInstance() != null) {
                    LOG.INFO(StartupTasks.class, "Pruning jobs.");
                    JobsManager.getInstance().pruneJobs();
                }
            }
        } catch (Exception e) {
            LOG.WARN(StartupTasks.class, e, "Failure pruning jobs.");
        }
    }

    private void checkIndexes() {
        try {
            CacheManager cache = CacheManager.getInstance();
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager != null && cache != null && cache.isRunning()) {
                if (cache.get("REPARO-startupIndex") == null) {
                    cache.set("REPARO-startupIndex", 
                        "indexing " + DateUtil.now(), 3600);
                    LOG.INFO(StartupTasks.class, "Kicking off index reload/rebuild.");

                    // Reload reports from the database
                    if (!indexManager.hasIndex(indexManager.getMaster(),
                        IndexManager.REPORTS_INDEX)) {
                        LOG.INFO(StartupTasks.class, "No local reports, reloading from db.");
                        Task task = indexManager.getTask(IndexManager.REPORTS_INDEX);
                        if (task != null) {
                            task.execute((Runnable)task, false);
                        }
                    }

                    // Rebuild the index if it's not found locally
                    if (!indexManager.hasIndex(indexManager.getMaster(),
                        IndexManager.TYPEAHEAD_INDEX)) {
                        LOG.INFO(StartupTasks.class, "No local index, kicking off rebuild.");
                        Task task = indexManager.getTask(IndexManager.TYPEAHEAD_INDEX);
                        if (task != null) {
                            task.execute((Runnable)task, false);
                        }
                    } else {
                        LOG.INFO(StartupTasks.class, "Indexes not found, another app is rebuilding");
                    }
                } else {
                    LOG.INFO(StartupTasks.class, "Indexes found, no rebuild needed.");
                }
            } else {
                LOG.ERROR(StartupTasks.class, "IndexManager not found or cache not running.");
            }
        } catch (Exception e) {
            LOG.WARN(StartupTasks.class, e, "Startup task index check failed.");
        }
    }

    // Grab indexes from Production Reparo server
    private void syncIndexes() {
    	boolean good = false;
        try {
            IndexManager indexManager = IndexManager.getInstance();
            if (indexManager == null) {
                LOG.ERROR(StartupTasks.class, 
                    "No index manager, startup index sync failed.");
                return;
            }
            LOG.INFO(StartupTasks.class, "StartupTasks start to check peers");
            if (!indexManager.hasIndex(indexManager.getMaster(),
                IndexManager.TYPEAHEAD_INDEX)) {
                LOG.INFO(StartupTasks.class, "Syncing production indexes with peers.");

                // Try all peers until a good production index is found
                PeersManager peersManager = PeersManager.getInstance();
                if (peersManager == null) {
                    LOG.ERROR(StartupTasks.class, 
                        "No peers for service, startup index sync failed.");
                    return;
                }
                
				List<String> peers = peersManager.getActivePeers();
				Collections.shuffle(peers);

				for (String peer : peers) {
					if (peersManager.isLocalhost(peer)) {
						continue;
					} else if (!NetworkUtil.ping(peer)) {
						LOG.INFO(StartupTasks.class, "Ping Failed: Skipping sync indexes via: " + peer);
						continue;
					} else if (!JobFailoverDaemon.isInstanceTrafficEnabled(peer)) {
						LOG.INFO(StartupTasks.class, "TrafficEnabled Checking Failed: Skipping sync indexes via: " + peer);
						continue;
					}

                    LOG.INFO(StartupTasks.class, "Attempting to sync indexes via: " + peer);
                    if (indexManager.sync(peer)) {
                        LOG.INFO(StartupTasks.class, "Indexes synced via peer: " + peer);
                        good = true;
                        return;
                    } else {
                        LOG.INFO(StartupTasks.class, "Failed to sync indexes via peer."+peer);
                    }
                }
                LOG.WARN(StartupTasks.class, "Failed to sync all the indexes from peers.");
            } else if (PaasContext.isStaging()) {
                LOG.INFO(StartupTasks.class, "Syncing indexes with production Reparo.");
                indexManager.syncAll(null);
            }
            good = true;
        } catch (Throwable e) {
        	good = false;
            LOG.WARN(StartupTasks.class, e, "Startup task index sync failed.");
        } finally{
        	if(!good){
        		 LOG.ERROR(StartupTasks.class, "Finally - Startup task index sync failed.");
        	} else {
        		LOG.INFO(StartupTasks.class, "Finally - Good set to true.");
        	}
        }
    }
}
