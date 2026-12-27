package com.ebay.cloud.reparo.jobs.cronjobs;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Vector;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

// import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.FAULT;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.index.DiscoveryIndex;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.ironic.IronMan;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

import net.sf.json.JSONObject;

public class RemediationSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = JobsCronManager.JOB_REMEDIATIONSHARK;
    ReentrantLock lock = new ReentrantLock();
    Map<String, REMEDIATION> indexed = new ConcurrentHashMap<String, REMEDIATION>();
    Map<String, String> reason = new ConcurrentHashMap<String, String>();
    final int maxAssets = PaasContext.getIntProperty("indexer.breakfix.maxAssets", 2000);
    Vector<String> missedAssets = new Vector<String>();
    Vector<String> remediateAssets = new Vector<String>();

    int maxJobs = PaasContext.getIntProperty("diagnostics.autorun.maxJobs", 50);
    int maxSASRVJobs = PaasContext.getIntProperty("diagnostics.autorun.maxSASRVJobs", 25);
    int maxFIXASSETJobs = PaasContext.getIntProperty("diagnostics.autorun.maxFIXASSETJobs", 700);
    int maxSEARCHJobs = PaasContext.getIntProperty("diagnostics.autorun.maxSEARCHJobs", 40);
    int maxHADOOPJobs = PaasContext.getIntProperty("diagnostics.autorun.maxHADOOPJobs", 20);
    int maxMIGRATEJobs = PaasContext.getIntProperty("diagnostics.autorun.maxMIGRATEJobs", 5);
    int maxC3MIGRATEJobs = PaasContext.getIntProperty("diagnostics.autorun.maxC3MIGRATEJobs", 30);
    int maxResetESXJobs = PaasContext.getIntProperty("diagnostics.autorun.maxResetESXJobs", 2);
    int maxFixC3HypervisorJobs = PaasContext.getIntProperty("diagnostics.autorun.maxFixC3HypervisorJobs", 10);
    int maxMarkHealthyJobs = PaasContext.getIntProperty("diagnostics.autorun.maxMarkHealthyJobs", 30);
    String pendingTechrefreshRacks = null;//PaasContext.getProperty("job.Techrefresh.pending.racks", null);
    
    AtomicInteger jobs = new AtomicInteger(0);
    AtomicInteger sasrvJobs = new AtomicInteger(0);
    AtomicInteger fixassetJobs = new AtomicInteger(0);
    AtomicInteger searchJobs = new AtomicInteger(0);
    AtomicInteger hadoopJobs = new AtomicInteger(0);
    AtomicInteger migrateJobs = new AtomicInteger(0);
    AtomicInteger c3MigrateJobs = new AtomicInteger(0);
    AtomicInteger resetESXJobs = new AtomicInteger(0);
    AtomicInteger fixC3HVJobs = new AtomicInteger(0);
    AtomicInteger markHealthyJobs = new AtomicInteger(0);

    // String authuser = PaasContext.getProperty("diagnostics.autorun.username");
    // String authpass = PaasContext.getProperty("diagnostics.autorun.password");

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(), DescribeUtils.JOB_TYPE_SHARK, null,
                "Run a complete check on all assets in maintenance status and run diagnostic jobs");
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        LOG.INFO(this, "RemediationSharkJob fired by " + ctx.getJobId().toString());

        CronContext cronContext;

        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_REMEDIATIONSHARK)) {
            return;
        }

        final JSONObject jsonResult = cronContext.getJsonResult();

        long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);
        LOG.INFO(this, "Start to check assets need to be remediate at " + curTime);
        check();
        LOG.INFO(this, "End to Check for RemediationSharkJob. Find asset " + indexed.size());
        curTime = (new Date()).getTime() / 1000;
        LOG.INFO(this, "Start to auto run at " + curTime);
        autoRun();
        curTime = (new Date()).getTime() / 1000;
        LOG.INFO(this, "End to autoRun at " + curTime);
        sendMail();

        cronContext.setResult(jsonResult);
        LOG.INFO(this, "RemediationSharkJob Done");
    }

    public void check() {
        ExecutorService executor = PaasContext.newFixedThreadPool(5, 90000);
        List<Future<Void>> futures = new ArrayList<Future<Void>>();
        try {

            futures.add(executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    search("asset*Maintenance");
                    return null;
                }
            }));

            futures.add(executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    search("server*Faulty");
                    return null;
                }
            }));

            futures.add(executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    search("vm*Faulty");
                    return null;
                }
            }));

            futures.add(executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    search("asset*Unbootstrapped");
                    return null;
                }
            }));

            futures.add(executor.submit(new Callable<Void>() {
                public Void call() throws Exception {
                    addDownServersToBreakfix();
                    return null;
                }
            }));

            executor.shutdown();
            try {
                executor.awaitTermination(1800, TimeUnit.SECONDS);
            } catch (Exception ex) {
                LOG.DEBUG(this, "Check executor timed out");
            } finally {
                if (executor != null) {
                    executor.shutdownNow();
                    executor = null;
                }
            }

        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure check which assets to run diagnostic job");

        } finally {
            for (Future<Void> future : futures) {
                if (!future.isDone()) {
                    future.cancel(true);
                }
            }
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        }
    }

    private void search(final String filter) {
        LOG.INFO(this, "Search for filter " + filter);
        int numThreads = PaasContext.getIntProperty("job.RemediationShark.numThreads", 150);
        ExecutorService executor = PaasContext.newBlockingThreadPool(numThreads, 300000);
        LOG.DEBUG(this, filter + " start time " + (new Date()).getTime() / 1000);
        try {

            IndexManager indexManager = IndexManager.getInstance();
            EntityResult r = indexManager.find(indexManager.getMaster(), filter, 8000, true);
            if (r != null && r.getTotalNum() > 0) {
                LOG.DEBUG(this, "The asset result for filter " + filter + " is " + r.getTotalNum());
                for (Entity s : r.getResult()) {
                    Runnable worker = new AnalysisAsset(s);
                    executor.submit(worker);
                }
            } else {
                LOG.DEBUG(this, "The asset result for filter " + filter + " is null");
            }

            executor.shutdown();
            try {
                executor.awaitTermination(1800, TimeUnit.SECONDS);
            } catch (Exception ex) {
                LOG.DEBUG(this, "Check executor timed out");
            } finally {
                if (executor != null) {
                    executor.shutdownNow();
                    executor = null;
                }
            }
            LOG.DEBUG(this, filter + " end time " + (new Date()).getTime() / 1000);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure search." + filter + " " + e.getMessage());
        } finally {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
        }
    }

    private void addDownServersToBreakfix() {
        LOG.INFO(this, "Search for down servcie");
        LOG.DEBUG(this, "addDownServersToBreakfix start time " + (new Date()).getTime() / 1000);
        IndexManager indexManager = IndexManager.getInstance();
        if (indexManager.hasIndex(indexManager.getMaster(), IndexManager.DISCOVERY_INDEX)) {
            DiscoveryIndex index = (DiscoveryIndex) indexManager.getIndex(indexManager.getMaster(),
                    IndexManager.DISCOVERY_INDEX);
            if (index != null && index.getMap() != null) {
                LOG.DEBUG(this, "The asset result for down servcie is " + index.getMap().size());
                for (Entity entity : index.getMap().values()) {

                    if (IndexManager.SERVER.equals(entity.getType())
                            && "false".equals(entity.get(StateConstants.PINGSTATUS))) {
                        String rackid = entity.get(StateConstants.RACKID);
                        String assetid = entity.get(StateConstants.ASSETID);

                        // Prevent duplicate indexing of Asset
                        lock.lock();
                        try {
                            if (indexed.size() > maxAssets) {
                                return;
                            }
                            if (StringUtils.isBlank(assetid) || indexed.containsKey(assetid)) {
                                continue;
                            } else {
                                indexed.put(assetid, REMEDIATION.NULL);
                            }
                        } finally {
                            lock.unlock();
                        }

                        indexed.put(assetid, deduceAction(rackid, assetid));
                    }
                }
            } else {
                LOG.DEBUG(this, "The asset result for down servcie is null");
            }
        }
        LOG.DEBUG(this, "addDownServersToBreakfix end time " + (new Date()).getTime() / 1000);
    }

    private REMEDIATION deduceAction(String rackid, String assetid) {
        Entity rack = null;
        Entity asset = null;
        Entity server = null;
        REMEDIATION action = REMEDIATION.NULL;
        try {
            StateServer stateServer = StateServer.getInstance();
            EntityResult rresult = stateServer.rack(rackid, false, StateServer.SOURCE.DEFAULT);
            if (rresult != null) {
                rack = rresult.getSingle();
            }
            if (rack == null) {
                return null;
            }

            EntityResult aresult = stateServer.asset(rackid, assetid, StateServer.SOURCE.DEFAULT);
            if (aresult != null) {
                asset = aresult.getSingle();
                aresult = stateServer.nodeServerLogicalOnAsset(assetid, StateServer.SOURCE.DEFAULT);
                if (aresult != null) {
                    server = aresult.getSingle();
                }
            }
            if (asset == null) {
                return null;
            }
            EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
                    "asset:" + asset.getName().toLowerCase(), 1, false);
            if (sresult != null && sresult.getResult() != null) {
                for (Entity s : sresult.getResult()) {
                    if (s.contains(StateConstants.TICKET)) {
                        asset.set(StateConstants.TICKET, s.get(StateConstants.TICKET));
                        asset.set(StateConstants.TICKETTYPE, s.get(StateConstants.TICKETTYPE));
                    }
                }
            }
            int vmcount = 0;
            if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(server)) {
                EntityResult vmres = stateServer.virtualMachinesOnServer(server.getName(), StateServer.SOURCE.DEFAULT);
                vmcount = vmres.getTotalNum();
            }
            Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
            FaultReport report = new FaultReport(rack, asset, server, vmcount, true, false, false);
            
            if (asset.contains("ticket")) {
                report.addStatus("ticket", asset.get("ticket"));
            }
            
            action = report.getAction();

            LOG.DEBUG(this, "Deduce action for " + rackid + ": " + assetid + "result " + action);
        } catch (Exception e) {
            LOG.ERROR(this, "Error happens during deduce action " + e.getMessage());
        }
        return action;
    }

    class AnalysisAsset implements Runnable {
        private Entity s;

        public AnalysisAsset(Entity entity) {
            s = entity;
        }

        @Override
        public void run() {
            String assetid;
            String rackid;
            if (IndexManager.SERVER.equals(s.getType())) {
                assetid = s.get(StateConstants.ASSETID);
                rackid = s.get(StateConstants.RACKID);
            } else if (IndexManager.ASSET.equals(s.getType())) {
                assetid = s.getName();
                rackid = s.get(StateConstants.RACKID);
            } else if (IndexManager.VM.equals(s.getType()) && "SACHECK".equals(s.get(StateConstants.ADMINSTATUS))) {
                assetid = s.get(StateConstants.ASSETID);
                rackid = s.get(StateConstants.RACKID);
            } else {
                return;
            }

            // Prevent duplicate indexing of Asset
            lock.lock();
            try {
                if (indexed.size() > maxAssets) {
                    return;
                }
                if (StringUtils.isBlank(assetid) || indexed.containsKey(assetid)) {
                    return;
                } else {
                    indexed.put(assetid, REMEDIATION.NULL);
                }
            } finally {
                lock.unlock();
            }

            indexed.put(assetid, deduceAction(rackid, assetid));
        }
    }
    
    class AutoRunAsset implements Runnable {
        private String assetid;

        public AutoRunAsset(String a) {
            assetid = a;
        }

        @Override
        public void run() {
        	/*
        	try {
        		String sql = "select value as targets from reparo_properties where name = 'job.Techrefresh.pending.racks'";
        		List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
        		if(list!=null && list.size()>0){
        			for(PSUBlackList ls: list){
        				String v = ls.getTargets();
        				if(StringUtils.isNotBlank(v)) {
        					pendingTechrefreshRacks = v;
        					LOG.INFO(this, "reparo_properties value get for job.Techrefresh.pending.racks>>>"+v);
        					break;
        				}
        			}
        		}
        	} catch (Exception ignore) {}*/
        	
            IndexManager indexManager = IndexManager.getInstance();
            
            EntityResult entity = indexManager.find(indexManager.getMaster(), "asset:" + assetid.toLowerCase(),
                    1, false);
            if (entity == null || entity.getTotalNum() == 0) {
                return;
            }
            Entity e = entity.getSingle();
            REMEDIATION faultaction = indexed.get(assetid);

            if (REMEDIATION.NULL.equals(faultaction)) {
                reason.put(assetid, "Skip: Not valid deduction action");
                missedAssets.add(assetid);
                return;
            }
            
            // Only ever operate on nodes in Maintenance
            if (!"Maintenance".equalsIgnoreCase(e.get(StateConstants.HEALTHSTATUS))) {
                reason.put(assetid, "Skip: Server healthstatus not in Maintenance");
                missedAssets.add(assetid);
                return;
            }

            // String assetstatus = e.get(StateConstants.ASSETSTATUS);
            // if (StateServerUtil.ASSETSTATUS.sunset.toString().equals(assetstatus) &&
            // !FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {
            // reason.put(assetid, "Skip: Server assetstatus is in sunset");
            // missedAssets.add(assetid);
            // continue;
            // }

            try {
                if (!PaasContext.getBooleanProperty("ironic.autoremediation.enable", false)
                        && IronMan.getInstance().isIronicNode(assetid)) {
                    reason.put(assetid, "Skip: Server of ironic");
                    missedAssets.add(assetid);
                    return;
                }
            } catch (Exception exception) {
                if (!PaasContext.getBooleanProperty("auth.keystone.disabled", false)) {
                    throw exception;
                }
                reason.put(assetid, "Skip: " + exception.getMessage());
                missedAssets.add(assetid);
                return;
            }

            String url = getAutorunURL(e, indexed.get(assetid));
            if (url == null) {
                reason.put(assetid, "Skip: Server no remediation action url found");
                missedAssets.add(assetid);
                return;
            }

            try {
                if (REMEDIATION.SASRVTICKET.equals(faultaction)) {
                    // check the asset is in pending techrefresh rack
                    if (isPendingTechrefresh(e, pendingTechrefreshRacks)) {
                        reason.put(assetid,
                                "Skip: this asset is pending techrefresh, do not submit break fix ticket");
                        missedAssets.add(assetid);
                        return;
                    }
                    if (sasrvJobs.incrementAndGet() > maxSASRVJobs) {
                        LOG.DEBUG(this, "Max SASRV tickets per day reached (" + maxSASRVJobs + "). Skipping.");
                        reason.put(assetid, "Skip: Max SASRV tickets per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                } else if (REMEDIATION.FIXASSET.equals(faultaction)) {
                    // check the asset is in pending techrefresh rack
                    if (isPendingTechrefresh(e, pendingTechrefreshRacks)) {
                        reason.put(assetid,
                                "Skip: this asset is pending techrefresh, do not submit break fix ticket");
                        missedAssets.add(assetid);
                        return;
                    }
                    if (fixassetJobs.incrementAndGet() > maxFIXASSETJobs) {
                        LOG.DEBUG(this, "Max FIXASSET per day reached (" + maxFIXASSETJobs + "). Skipping.");
                        reason.put(assetid, "Skip: Max FIXASSET per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                } else if (REMEDIATION.SEARCHTICKET.equals(faultaction)) {
                    if (searchJobs.incrementAndGet() > maxSEARCHJobs) {
                        LOG.DEBUG(this,
                                "Max SEARCH tickets per day reached (" + maxSEARCHJobs + "). Skipping.");
                        reason.put(assetid, "Skip: Max SEARCH tickets per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                } else if (REMEDIATION.HADOOPTICKET.equals(faultaction)) {
                    if (hadoopJobs.incrementAndGet() > maxHADOOPJobs) {
                        LOG.DEBUG(this,
                                "Max HADOOP Jira tickets per day reached (" + maxHADOOPJobs + "). Skipping.");
                        reason.put(assetid, "Skip: Max hadoop tickets per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                } else if (REMEDIATION.MIGRATE.equals(faultaction)) {

                    String computeType = null;
                    try {
                        EntityResult sresult = IndexManager.getInstance().find(indexManager.getMaster(),
                                "asset:" + e.getName().toLowerCase(), 1, false);
                        if (sresult != null && sresult.getResult() != null && sresult.getResult().size() == 1) {
                            Entity s = sresult.getResult().get(0);
                            computeType = s.get(StateConstants.COMPUTETYPE);
                        }
                    } catch (Exception ex) {
                        LOG.ERROR(this, "Get compute type failed for asset: " + e.getName());
                    }

                    // CLCM-1716: we need give a stand alone count here for
                    // computeType="C3hypervisor" to kick off more migration jobs for this type
                    if (computeType != null
                            && computeType.equalsIgnoreCase(StateConstants.COMPUTETYPE_OPENSTRATUS)) {
                        if (c3MigrateJobs.incrementAndGet() > maxC3MIGRATEJobs) {
                            LOG.DEBUG(this, "Max C3 MIGRATE jobs per day reached (" + maxC3MIGRATEJobs
                                    + "). Skipping.");
                            reason.put(assetid, "Skip: Max C3 MIGRATE jobs per day reached");
                            missedAssets.add(assetid);
                            return;
                        }
                        LOG.INFO(this, "Faulty C3 MIGRATE being executed: " + url);

                    } else {
                        if (migrateJobs.incrementAndGet() > maxMIGRATEJobs) {
                            LOG.DEBUG(this, "Max MIGRATE(not C3) jobs per day reached (" + maxMIGRATEJobs
                                    + "). Skipping.");
                            reason.put(assetid, "Skip: Max MIGRATE(not C3) jobs per day reached");
                            missedAssets.add(assetid);
                            return;
                        }
                        LOG.INFO(this, "Faulty MIGRATE(not C3) being executed: " + url);
                    }
                } else if (REMEDIATION.RESETESX.equals(faultaction)) {

                    if (resetESXJobs.incrementAndGet() > maxResetESXJobs) {
                        LOG.DEBUG(this,
                                "Max ResetESX jobs per day reached (" + maxResetESXJobs + "). Skipping.");
                        reason.put(assetid, "Skip: Max ResetESX jobs per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                    LOG.INFO(this, "Reset ESX being executed: " + url);
                } else if (REMEDIATION.FIXC3HYPERVISOR.equals(faultaction)) {

                    if (fixC3HVJobs.incrementAndGet() > maxFixC3HypervisorJobs) {
                        LOG.DEBUG(this, "Max FixC3Hypervisor shark jobs per day reached ("
                                + maxFixC3HypervisorJobs + "). Skipping.");
                        reason.put(assetid, "Skip: Max FixC3Hypervisor shark jobs per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                    LOG.INFO(this, "FixC3Hypervisor being executed: " + url);
                } else if (REMEDIATION.MARKHEALTHY.equals(faultaction)) {

                    if (markHealthyJobs.incrementAndGet() > maxMarkHealthyJobs) {
                        LOG.DEBUG(this, "Max MarkHealthy shark jobs per day reached (" + maxFixC3HypervisorJobs
                                + "). Skipping.");
                        reason.put(assetid, "Skip: Max MarkHealthy shark jobs per day reached");
                        missedAssets.add(assetid);
                        return;
                    }
                    LOG.INFO(this, "MarkHealthy being executed: " + url);
                }

                // Kick off jobs via URL back to reparo.
                if (!(PaasContext.getBooleanProperty("job.RemediationShark.dryrun", true))) {

                    if (jobs.incrementAndGet() >= maxJobs) {
                        reason.put(assetid, "Job found but max number reach");
                        missedAssets.add(assetid);
                        return;
                    }
                    /*for test only. remove later*/
//                    LOG.DEBUG(this, e.get(StateConstants.FAULTACTION) + " being initiated: " + url);
//                    String result = null;
//                    if (REMEDIATION.REGISTERASSET.equals(faultaction)) {
//                        LOG.INFO(this, "Initiating RegisterAsset job: " + url);
//                        networkCall(url, NetworkUtil.OpType.POST, null);
//                    } else if (FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {
//                        LOG.INFO(this, "Initiating FixC3Hypervisor job: " + url);
//                        networkCall(url, NetworkUtil.OpType.POST, "reason=SharkJob");
//                    } else {
//                        result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, authkey, authuser, null,
//                                null, null, NetworkUtil.DATA_TIMEOUT, false);
//                    }
//                    EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class,
//                            result);
//                    if (response == null) {
//                        LOG.ERROR(this, "Failure initiating autorun job: " + url);
//                        reason.put(assetid, "Error: Failure initiating autorun job: " + url);
//                        missedAssets.add(assetid);
//                    } else {
//                        LOG.INFO(this, "Initiating autorun job: " + response.getId() + " for " + url);
//                        reason.put(assetid, "Initiating autorun job: " + url);
//                        remediateAssets.add(assetid);
//                    }
                    reason.put(assetid, "Job found but not run (dry run mode): " + url);
                    remediateAssets.add(assetid);
                } else {
                    reason.put(assetid, "Job found but not run (dry run mode): " + url);
                    remediateAssets.add(assetid);
                }
            } catch (Exception je) {
                LOG.ERROR(this, je, "Failure initiating autorun job: " + url);
                reason.put(assetid, "Error: Failure initiating autorun job: " + url);
                missedAssets.add(assetid);
            }
        }
    }

    private void autoRun() {

        if (maxJobs <= 0) {
            LOG.WARN(this, "Max jobs not configured for autorun, skipping.");
            return;
        }

        LOG.INFO(this,
                "Breakfix autorun executing, max jobs: " + maxJobs + ", max SASRV: " + maxSASRVJobs + ", max FIXASSET: "
                        + maxFIXASSETJobs + ", max SEARCH: " + maxSEARCHJobs + ", max HADOOP Jira: " + maxHADOOPJobs
                        + ", max nonC3MIGRATE: " + maxMIGRATEJobs + ", max C3MIGRATE: " + maxC3MIGRATEJobs);

        if (PaasContext.isHealthy() && !PaasContext.isSiteOutage()) {

            int numThreads = PaasContext.getIntProperty("job.RemediationShark.numThreads", 150);
            ExecutorService executor = PaasContext.newBlockingThreadPool(numThreads, 300000);
            try {
            /*if (PaasContext.getBooleanProperty("diagnostics.autorun.enable", false)) {*/
                /*for test only. remove later*/
            if (true) {

                for (String assetid : indexed.keySet()) {
                    Runnable worker = new AutoRunAsset(assetid);
                    executor.submit(worker);
                }
                executor.shutdown();
                try {
                    executor.awaitTermination(1800, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    LOG.DEBUG(this, "Check executor timed out");
                } finally {
                    if (executor != null) {
                        executor.shutdownNow();
                        executor = null;
                    }
                }
                LOG.INFO(this, "Diagnostics autorun kicked off " + jobs + " jobs");
            }} catch (Exception e) {
                LOG.ERROR(this, e, "Failure Diagnostics autorun kicked off" + e.getMessage());
            } finally {
                if (executor != null) {
                    executor.shutdownNow();
                    executor = null;
                }
            }
        }
    }

    private boolean isPendingTechrefresh(Entity e, String pendingTechrefreshRacks) {
        String rackId = e.get(StateConstants.RACKID);
        if (pendingTechrefreshRacks == null) {
            return false;
        } else {
            return pendingTechrefreshRacks.indexOf(rackId) >= 0;
        }
    }

    public String getAutorunURL(Entity e, REMEDIATION fault) {

        try {
            String faultaction = fault.toString();
            String baseurl = SchedulerManager.getInstance().randomSelectOneReparoInstanceUri() + "/reparo";
            if ("REGISTERASSET".equals(faultaction)) {
                return baseurl + "/bootstrap/registerasset/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8")
                        + "/" + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if ("BOOTSTRAPASSET".equals(faultaction)) {
                return baseurl + "/remediate/pxeboot/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if ("PXERESET".equals(faultaction)) {
                return baseurl + "/remediate/pxereset/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if ("POWERCYCLE".equals(faultaction)) {
                return baseurl + "/remediate/powercycle/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8")
                        + "/" + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if ("RESETASSET".equals(faultaction)) {
                return baseurl + "/remediate/reset/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if ("HEALTHY".equals(faultaction)) {
                return baseurl + "/remediate/healthyasset/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8")
                        + "/" + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if ("MARKHEALTHY".equals(faultaction)) {
                return baseurl + "/remediate/healthy/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8")
                        + "?bypassDiagnostics=true&assetStatus=live&output=json";
            } else if ("JIRATICKET".equals(faultaction) || "SEARCHTICKET".equals(faultaction)
                    || "HADOOPTICKET".equals(faultaction)) {
                return baseurl + "/tickets/autoticket/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if (("REBOOT".equals(faultaction))) {
                return baseurl + "/remediate/reboot/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if (("FIXLOM".equals(faultaction))) {
                return baseurl + "/bootstrap/ilom/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } /*else if (("MIGRATE".equals(faultaction))) {
                return baseurl + "/remediate/faultyesxmigrate/"
                        + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            }*/else if (FaultReport.REMEDIATION.FIXC3HYPERVISOR.toString().equals(faultaction)) {

                String host = StateServer.getInstance().getAssetFQDN(e.get(StateConstants.ASSETID));
                if (host == null) {
                    LOG.ERROR(this,
                            "Skip in autorun: Cannot determine FQDN for asset " + e.get(StateConstants.ASSETID));
                    return null;
                }
                String type = "HypervisorDown";

                return baseurl + "/remediate/fixC3Hypervisor/" + URLEncoder.encode(host, "UTF-8") + "?output=json&type="
                        + URLEncoder.encode(type, "UTF-8");
            } else if (("RESETESX".equals(faultaction))) {
                return baseurl + "/remediate/resetesx/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } else if (("FIXASSET".equals(faultaction))) {
                return baseurl + "/remediate/fixasset/" + URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/"
                        + URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json";
            } /*
               * else if ("SASRVTICKET".equals(faultaction)) { if
               * ((ticketsInRackMap.get(e.get(StateConstants.RACKID)) == null) ||
               * ((ticketsInRackMap.get(e.get(StateConstants.RACKID)) <
               * PaasContext.getIntProperty("diagnostics.autorun.ticketsInRack", 20)))) {
               * return baseurl + "/tickets/autoticket/" +
               * URLEncoder.encode(e.get(StateConstants.RACKID), "UTF-8") + "/" +
               * URLEncoder.encode(e.get(StateConstants.ASSETID), "UTF-8") + "?output=json"; }
               * }
               */else {
                // Tara: Need to get a log of what all are being missed here.
                LOG.WARN(this, "Unsupported fault action in autorun: " + faultaction);
            }
        } catch (Exception ee) {
            LOG.ERROR(this, ee, "Failure encoding URL for autorun.");
        }
        return null;
    }

    public String networkCall(String url, OpType optype, String request) {

        java.net.URI uri;
        try {
            uri = new URI(url);
        } catch (NullPointerException | URISyntaxException e) {
            LOG.ERROR(this, "Failure initiating network job: url is not valid");
            return null;
        }

        if (!uri.isAbsolute()) {
            String baseurl = SchedulerManager.getInstance().randomSelectOneReparoInstanceUri() + "/reparo";
            if (!url.startsWith("/"))
                baseurl = baseurl + "/";
            url = baseurl + url;
        }
        // String authkey = new String(Base64.encodeBase64((authuser + ":" + authpass).getBytes()));
        StringEntity httpEntity = null;
        if (request != null) {
            httpEntity = new StringEntity(request, "UTF-8");
            httpEntity.setContentType("application/x-www-form-urlencoded");
        }
        // network call to invoke the job

        String networkResult;
        try {
            String tfToken = DefaultPerfromRequest.getTrustFabricToken();
            if (StringUtils.isBlank(tfToken)) {
                throw new IllegalStateException("TrustFabric token is unavailable");
            }
            // networkResult = NetworkUtil.perform(url, httpEntity, optype, authkey, authuser, null, null, null,
            //         NetworkUtil.DATA_TIMEOUT, false);
            networkResult = NetworkUtil.perform(url, httpEntity, optype, null, null, null, null,
                    "Bearer " + tfToken, null, NetworkUtil.DATA_TIMEOUT, false);

            EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, networkResult);
            if (response == null) {
                LOG.ERROR(this, "Failure initiating job: " + url);
                return null;
            } else {
                LOG.INFO(this, "Initiating job: " + response.getId() + " for " + url);
                return response.getId();
            }
        } catch (Exception e) {
            LOG.ERROR(this, "Failure perform response " + e.getMessage());
        }
        return null;

    }

    public void sendMail() {
        String title = "RemediationSharkJob result when diagnostics.autorun.enable=true: " + DateUtil.now();
        Map<String, String> properties = new HashMap<String, String>();
        properties.putAll(PaasContext.getProperties());
        properties.put("title", title);
        properties.put("autoRemediateServers", formatAutoRemediateServers(remediateAssets));
        properties.put("autoRemediateServersCount", (remediateAssets == null) ? "0" : remediateAssets.size() + "");
        properties.put("skippedServers", formatAutoRemediateServers(missedAssets));
        properties.put("skippedServersCount", missedAssets == null ? "0" : missedAssets.size() + "");
        EmailClient client = EmailClient.getInstance();
        try {
            if (client.sendHTML("Remediation diagnostics jobs audit",
                    PropertyExpander.expandFile(
                            PaasContext.getHome()
                                    + PaasContext.getProperty("ctx.mail.notify.breakfixautorunaudit.template"),
                            properties),
                    PaasContext.getProperty("job.RemediationShark.email"), null, null)) {
                LOG.DEBUG(this, "RemeditionSharkJob result sent out");
            } else {
                LOG.ERROR(this, "RemeditionSharkJob result audit email send failure.");
            }
        } catch (Exception e) {
            LOG.ERROR(this, "RemeditionSharkJob Email send out failed");
        }
    }

    private String formatAutoRemediateServers(List<String> remediateAssets) {
        if (remediateAssets == null || remediateAssets.size() <= 0) {
            return "";
        }
        StringBuffer sb = new StringBuffer();
        sb.append("<table border=\"1\" cellpadding=\"0\" cellspacing=\"0\">");
        sb.append("<tr>");
        sb.append("<th>Asset ID</th>");
        sb.append("<th>FaultAction</th>");
        sb.append("<th>Action Taken</th>");
        sb.append("</tr>");
        for (String e : remediateAssets) {
            sb.append("<tr>");
            sb.append("<td>").append(e).append("</td>");
            sb.append("<td>").append(indexed.get(e)).append("</td>");
            sb.append("<td>").append(reason.get(e)).append("</td>");
            sb.append("</tr>");
        }
        sb.append("</table>");
        return sb.toString();
    }
}
