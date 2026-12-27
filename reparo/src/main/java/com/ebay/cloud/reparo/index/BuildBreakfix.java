package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.Assets;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.util.LOG;
/*
** Index Breakfix
*/
public class BuildBreakfix extends Task implements Runnable {
    public static final String FAULT = "F";
    public static final String[] FORMATS = {
        "DIAGNOSTICS Fault assetid F|assetid|rackid|healthstatus|faultcode|faultaction|fault|fqdn|maintenaceDays|sacheckDays|isExternalAdmin|assetstatus|servicefault"
    };

    public BuildBreakfix() {
        super(IndexManager.BREAKFIX_INDEX, "Remediation Index for Breakfix Faults");
    }

    public boolean build() {
        long buildStartTime = System.currentTimeMillis();
        OutputStream out = null;
        int numThreads = PaasContext.getIntProperty("indexer.breakfix.numThreads", 100);
        ExecutorService executor = PaasContext.newFixedThreadPool(numThreads, 300000);
        try {
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.BREAKFIX_INDEX, FORMATS);

            int maxAssets = PaasContext.getIntProperty("indexer.breakfix.maxAssets", 2000);
            int timeoutPerAsset = PaasContext.getIntProperty("indexer.breakfix.timeoutPerAssetSecs", 120);
            Map<String, String> indexed = new HashMap<String, String>();
            List<Future<?>> futures = new ArrayList<Future<?>>();
            indexBreakfix(executor, out, "asset*Maintenance", indexed, maxAssets, futures);
            indexBreakfix(executor, out, "server*Faulty", indexed, maxAssets, futures);
            indexBreakfix(executor, out, "vm*Faulty", indexed, maxAssets, futures);
            indexBreakfix(executor, out, "asset*Unbootstrapped", indexed, maxAssets, futures);
            addDownServersToBreakfix(executor, out, indexed, maxAssets, futures);
            executor.shutdown();
            // Use a shared wall-clock deadline so that N timed-out assets do not each
            // consume a full timeoutPerAsset window (which could total many hours).
            // Each future gets at most timeoutPerAsset seconds, but the whole loop is
            // also bounded by totalTimeoutSecs — whichever expires first wins.
            int totalTimeoutSecs = PaasContext.getIntProperty("indexer.breakfix.totalTimeoutSecs", 3600);
            long deadlineMs = System.currentTimeMillis() + totalTimeoutSecs * 1000L;
            int timedOut = 0;
            for (Future<?> f : futures) {
                long remainingMs = deadlineMs - System.currentTimeMillis();
                if (remainingMs <= 0) {
                    f.cancel(true);
                    timedOut++;
                    continue;
                }
                try {
                    long waitMs = Math.min(remainingMs, timeoutPerAsset * 1000L);
                    f.get(waitMs, TimeUnit.MILLISECONDS);
                } catch (TimeoutException te) {
                    timedOut++;
                    f.cancel(true);
                } catch (Exception e) {
                    // already logged inside the worker
                }
            }
            if (timedOut > 0) {
                LOG.WARN(this, "indexBreakfix: " + timedOut + " asset(s) timed out/cancelled (perAssetTimeout=" + timeoutPerAsset + "s, totalTimeout=" + totalTimeoutSecs + "s)");
            }
            LOG.INFO(this, "indexBreakfix: futures loop done, totalSubmitted=" + futures.size() + " timedOut=" + timedOut + " elapsedMs=" + (System.currentTimeMillis() - buildStartTime));
            executor.shutdownNow();
            executor = null;

            if (isCancelled()) { 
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
                IndexManager.BREAKFIX_INDEX);
            LOG.INFO(this, "Breakfix index reloaded=" + reloaded + " totalBuildElapsedMs=" + (System.currentTimeMillis() - buildStartTime));
            if (reloaded) {
                LOG.INFO(this, "Index reloaded, now deploying index");
                BreakfixIndex bindex = (BreakfixIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX);
                if ((bindex != null) &&
                    MessagingManager.isAvailable() &&
                    PaasContext.isProduction()) {
                    MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                        MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                        "Breakfix index built, " + bindex.numNodes() + " entries", null);
                }

			try {
				indexManager.deployIndex(indexManager.getMaster(), IndexManager.BREAKFIX_INDEX, null);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to deploy breakfix index");
			}

                if (PaasContext.isHealthy() && !PaasContext.isSiteOutage()) {
                    LOG.INFO(this, "Index reloaded, performing autorun tasks");
                
                    if (PaasContext.getBooleanProperty("diagnostics.vmsacheck.autorun.enable", false)) {
                        DiagnosticsUtil.faultyVMAutorun();
                    }
                
                    if (PaasContext.getBooleanProperty("diagnostics.faultymaintenance.autorun.enable", false)) {
                        DiagnosticsUtil.faultyMoveToMaintenance();
                    }
                
                    if (PaasContext.getBooleanProperty("diagnostics.pingfailed.autorun.enable", false)) {
                        DiagnosticsUtil.pingFailedToMaintenance();
                    }
                
                    if (PaasContext.getBooleanProperty("diagnostics.autorun.enable", false)) {
                        DiagnosticsUtil.autorun();
                    }
                } else {
                    LOG.WARN(this, 
                        "Index reloaded, NOT PERFORMING autorun tasks.  Reparo is not healthy or a site outage is in effect.");
                }
    
                if (PaasContext.getBooleanProperty("diagnostics.discoveryreport.autorun.enable", false)) {
                    DiagnosticsUtil.discoveryReport();
                }
            }

            // Finally, build the reports index once this is done.
            Task task = indexManager.getTask(IndexManager.REPORTS_INDEX);
            if (task != null) {
                task.execute((Runnable)task, isInteractive());
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building breakfix index: " + e.getClass().getSimpleName() + ": " + e.getMessage());
            MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
                    MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
                    "Breakfix index failed",
                    PaasContext.getProperty("indexmanager.autorun.username", "_REPARO_ADMIN"));
        } finally {
            if (executor != null) {
                executor.shutdownNow();
                executor = null;
            }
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

    private void indexBreakfix(ExecutorService executor,
        OutputStream out, final String filter, 
        final Map<String,String> indexed, int maxAssets, List<Future<?>> futures) {
        try {
            LOG.INFO(this, "indexBreakfix start: filter=" + filter);
            IndexManager indexManager = IndexManager.getInstance();
            EntityResult r = indexManager.find(indexManager.getMaster(),
                filter, 8000, true);
            if (r == null || r.getTotalNum() == 0) {
                LOG.INFO(this, "indexBreakfix: no results for filter=" + filter);
                return;
            }
            LOG.INFO(this, "faulty assets number for indexing breakfix>>>" + r.getTotalNum() + " filter=" + filter);
            int submitted = 0;
            for (Entity s : r.getResult()) {
                    if (isCancelled()) {
                        LOG.INFO(this, "indexBreakfix: cancelled, filter=" + filter + " submitted=" + submitted);
                        break;
                    }
                    if (indexed.size() >= maxAssets) {
                        LOG.INFO(this, "indexBreakfix: maxAssets cap reached, filter=" + filter + " submitted=" + submitted);
                        break;
                    }
                    String assetid;
                    String rackid;
                    StringBuilder buf = new StringBuilder();
                    if (IndexManager.SERVER.equals(s.getType())) {
                        assetid = s.get(StateConstants.ASSETID);
                        rackid = s.get(StateConstants.RACKID);
                    } else if (IndexManager.ASSET.equals(s.getType())) {
                        assetid = s.getName();
                        rackid = s.get(StateConstants.RACKID);
                    } else if (IndexManager.VM.equals(s.getType()) && 
                            "SACHECK".equals(s.get(StateConstants.ADMINSTATUS))) {
                        assetid = s.get(StateConstants.ASSETID);
                        rackid = s.get(StateConstants.RACKID);
                    } else {
                        continue;
                    }
                    

                    String rr = s.get(StateConstants.RESERVED_RESOURCE);
                    if (StringUtils.endsWithIgnoreCase(rr, "-ISO")) {
                        LOG.INFO(this, "Skipping sddz assetid: " + assetid);
                        continue;
                    }

                    // Prevent duplicate indexing of Asset
                    if (StringUtils.isBlank(assetid) || indexed.containsKey(assetid)) {
                        continue;
                    } else {
                        indexed.put(assetid, assetid);
                        buf.append(assetid).append('|');
                        addAttribute(buf, rackid);
                        Runnable worker = new BuildBreakfix.BuildFaultReport(this, 
                            out, buf, rackid, assetid);
                        futures.add(executor.submit(worker));
                        submitted++;
                    }
                }
            LOG.INFO(this, "indexBreakfix done: filter=" + filter + " submitted=" + submitted + " totalIndexed=" + indexed.size());
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing breakfix.");
        }
    }

    public void addAttribute(final StringBuilder buf, final String val) {
        if (StringUtils.isBlank(val)) {
            buf.append('|');
        } else {
            buf.append(val.replace('|', '.').replace('"', '\'').trim()).append('|');
        }
    }

    private void addDownServersToBreakfix(ExecutorService executor, 
        OutputStream out, Map<String, String> indexed, int maxAssets, List<Future<?>> futures) {
        LOG.INFO(this, "addDownServersToBreakfix start");
        int submitted = 0;
    	IndexManager indexManager = IndexManager.getInstance();    	
    	if (indexManager.hasIndex(indexManager.getMaster(),
            IndexManager.DISCOVERY_INDEX)) {
    		DiscoveryIndex index = (DiscoveryIndex) indexManager.getIndex(indexManager.getMaster(), IndexManager.DISCOVERY_INDEX);
    		if (index != null && index.getMap() != null) {
            	for (Entity entity : index.getMap().values()) {
                    if (isCancelled() || indexed.size() >= maxAssets) {
                        break;
                    }

            		if (IndexManager.SERVER.equals(entity.getType()) && 
                        "false".equals(entity.get(StateConstants.PINGSTATUS))) {
            			String rackid = entity.get(StateConstants.RACKID);
            			String assetid = entity.get(StateConstants.ASSETID);
            			
                        if (StringUtils.isBlank(rackid) || 
                            StringUtils.isBlank(assetid) ||
            				indexed.containsKey(assetid)) {
                            continue;
                        } else {
                            indexed.put(assetid, assetid);
            				StringBuilder buf = new StringBuilder();
            				buf.append(assetid).append('|');
            				addAttribute(buf, rackid);
            				Runnable worker = new BuildBreakfix.BuildFaultReport(this, 
                                out, buf, rackid, assetid);
            				futures.add(executor.submit(worker));
                            submitted++;
                        }
            		}
            	}
            }
    	}
        LOG.INFO(this, "addDownServersToBreakfix done: submitted=" + submitted + " totalIndexed=" + indexed.size());
    }
    
    class BuildFaultReport implements Runnable {
        private final BuildBreakfix m_builder;
        private final OutputStream m_out;
        private final StringBuilder m_buf;
        private final String m_rackid;
        private final String m_assetid;

        public BuildFaultReport(final BuildBreakfix builder, 
            final OutputStream out, final StringBuilder buf, 
            final String rackid, final String assetid) {
            m_builder = builder;
            m_out = out;
            m_buf = buf;
            m_rackid = rackid.trim();
            m_assetid = assetid.trim();
        }

        @Override
        public void run() {
            try {
                Entity rack = null;
                Entity asset = null;
                Entity server = null;
                if (m_builder.isCancelled()) {
                    return;
                }

                StateServer stateServer = StateServer.getInstance();
                EntityResult rresult = stateServer.rack(m_rackid, 
                    false, StateServer.SOURCE.DEFAULT);
                if (rresult != null) {
                    rack = rresult.getSingle();
                }
                if (rack == null) {
                    return;
                }

                EntityResult aresult = stateServer.asset(m_rackid, 
                    m_assetid, StateServer.SOURCE.DEFAULT);
                if (aresult != null) {
                    asset = aresult.getSingle();
                    aresult = stateServer.nodeServerLogicalOnAsset(m_assetid, 
                        StateServer.SOURCE.DEFAULT);
                    if (aresult != null) {
                        server = aresult.getSingle();
                    }
                }
                if (asset == null) {
                    return;
                }

                int vmcount = 0;
                if (StateServerUtil.hasVMs(asset) || StateServerUtil.hasVMs(server)) {
                    EntityResult vmres = stateServer.virtualMachinesOnServer(server.getName(), StateServer.SOURCE.DEFAULT);
                    vmcount = vmres.getTotalNum();
                }

                Assets.assetExtensions(IndexManager.getInstance().getMaster(), asset);
                FaultReport report = new FaultReport(rack, asset, server, 
                    vmcount, true, false, false);
                if (asset.contains("ticket")) {
                    report.addStatus("ticket", asset.get("ticket"));
                }
                report.run("BreakfixIndexJob_REPARO_ADMIN");
                m_builder.addAttribute(m_buf, asset != null ? asset.get(StateConstants.HEALTHSTATUS) : "");
                m_builder.addAttribute(m_buf, report.getFaults());
                m_builder.addAttribute(m_buf, report.getAction().toString());
                m_builder.addAttribute(m_buf, report.getFault());
                m_builder.addAttribute(m_buf, server != null ? server.get("fqdn") : "");
                m_builder.addAttribute(m_buf, report.hasStatus("maintenanceDays") ? report.getStatus("maintenanceDays") : "0");
                m_builder.addAttribute(m_buf, report.hasStatus("sacheckDays") ? report.getStatus("sacheckDays") : "0");
                m_builder.addAttribute(m_buf, String.valueOf(report.isExternalAdmin()));
                m_builder.addAttribute(m_buf, server != null ? server.get(StateConstants.ASSETSTATUS) : "");
                m_builder.addAttribute(m_buf, report.hasStatus(StateConstants.SERVICE_FAULT)?report.getStatus(StateConstants.SERVICE_FAULT):"");
                synchronized(m_builder) {
                    m_out.write(FAULT.getBytes());
                    m_out.write('|');
                    m_out.write(m_buf.toString().getBytes());
                    m_out.write('\n');
                }
            } catch (Exception e) {
                LOG.WARN(this, e, "Failure loading asset and running fault report: " + m_assetid);
            }
        }
    }
}
