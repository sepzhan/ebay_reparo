package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.STATUS;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.diagnostics.Model;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService;
import com.ebay.cloud.reparo.ipmi.IPMIManager;
import com.ebay.cloud.reparo.ipmi.BMCSPCIntegrationService.BMCOperation;
import com.ebay.cloud.reparo.network.NetworkValidationTools;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/*
** Index diagnostics of all assets.  This runs LOM check, model check and network check
** against all assets once a week (LOMShark initiates) and builds this index.
*/
public class BuildDiagnostics extends Task implements Runnable {
    public static final String[] FORMATS = {
        "LOM Diagnostics assetid L|assetid|rackid|healthstatus|classOfService|lomip|lomfqdn|manufacturer|mac|method|status|details|modelstatus|networkstatus|faults|diagnostics"
    };

    public BuildDiagnostics() {
        super(IndexManager.DIAGNOSTICS_INDEX, "Weekly diagnostics Index for LOM access and diagnostic status");
    }

    public boolean build() {
        OutputStream out = null;
        int numThreads = PaasContext.getIntProperty("indexer.diagnostics.numThreads", 12);
        ExecutorService executor = PaasContext.newBlockingThreadPool(numThreads, 300000);
        try {
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(),
                IndexManager.DIAGNOSTICS_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.DIAGNOSTICS_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.DIAGNOSTICS_INDEX, FORMATS);

            indexDiagnostics(executor, out);
            executor.shutdown();
            // Wait for up to 4 hours for all threads to finish
            try {
                executor.awaitTermination(4, TimeUnit.HOURS);
            } catch (Exception ex) {
                LOG.DEBUG(this, "Executor timed out");
            } finally {
                executor.shutdownNow();
                executor = null;
            }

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
                IndexManager.DIAGNOSTICS_INDEX);
            if (reloaded) {
                LOG.DEBUG(this, "Index reloaded, now deploying index");
                indexManager.deployIndex(indexManager.getMaster(),
                    IndexManager.DIAGNOSTICS_INDEX, null);
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building diagnostics index");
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

    private void indexDiagnostics(ExecutorService executor, OutputStream out) {
        try {
            IndexManager indexManager = IndexManager.getInstance();
            SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex != null && sindex.getList() != null) {
                for (Entity e : sindex.getList()) {
                    if (isCancelled()) {
                        break;
                    }
                    if (IndexManager.ASSET.equals(e.getType())) {
                        Runnable worker = new BuildDiagnostics.BuildDiagnosticsReport(this, out, e);
                        executor.submit(worker);
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing diagnostics.");
        }
    }

    class BuildDiagnosticsReport implements Runnable {
        private final BuildDiagnostics m_builder;
        private final OutputStream m_out;
        private final Entity m_entity;

        public BuildDiagnosticsReport(final BuildDiagnostics builder, 
            final OutputStream out, final Entity entity) {
            m_builder = builder;
            m_out = out;
            m_entity = entity;
        }

        @Override
        public void run() {
            try {
                if (m_builder.isCancelled()) {
                    return;
                }

                BMC bmc = new BMC(m_entity.get(StateConstants.RACKID), 
                    m_entity.getName(),
                    m_entity.get(StateConstants.MANUFACTURER),
                    m_entity.get(StateConstants.MAC),
                    null, null, null, null);
                StringBuilder buf = new StringBuilder();
                buf.append("L|").append(m_entity.getName()).append('|');
                addAttribute(buf, m_entity.get(StateConstants.RACKID));
                addAttribute(buf, m_entity.get(StateConstants.HEALTHSTATUS));
                addAttribute(buf, m_entity.get(StateConstants.CLASS_OF_SERVICE));
                addAttribute(buf, bmc.getLOMIP());
                addAttribute(buf, bmc.getLOMFQDN());
                addAttribute(buf, m_entity.get(StateConstants.MANUFACTURER));
                addAttribute(buf, m_entity.get(StateConstants.MAC));

                if (StringUtils.isBlank(bmc.getLOMIP())) {
                    addAttribute(buf, "NONE");
                    addAttribute(buf, "No LOM IP");
                    addAttribute(buf, "No LOM found for MAC " + m_entity.get(StateConstants.MAC));
                } else if (StringUtils.isBlank(m_entity.get(StateConstants.MANUFACTURER))) {
                    addAttribute(buf, "NONE");
                    addAttribute(buf, "No Manufacturer");
                    addAttribute(buf, "No Manufacturer found for asset");
                } else {
                    boolean bmcCheck = true;
                    if (PaasContext.getBooleanProperty("ipmi.enable", true)) {
                        FaultReport report = new FaultReport();
                        FaultReport.STATUS ipmistatus = IPMIManager.getInstance().status(report, 
                            bmc.getLOMIP(),
                            m_entity.get(StateConstants.MANUFACTURER));
                        if (report.hasStatus("ipmi_power")) {
                            addAttribute(buf, "IPMI");
                            addAttribute(buf, "Healthy");
                            String status = "User " + report.getStatus("ipmi_user") + ": ";
                            if (report.hasStatus("ipmi_failure")) {
                                status += report.getStatus("ipmi_failure");
                            } else {
                                status += report.getStatus("ipmi_power");
                            }
                            addAttribute(buf, status);
                            bmcCheck = false;
                        }
                    }

                    if (bmcCheck) {
//                        String bmcstatus = bmc.getBMCStatus();
                        String bmcstatus = BMCSPCIntegrationService.getInstance().bmcApi(bmc, BMCOperation.BMCSTATUS);
                        if (bmc.isConnError(bmcstatus)) {
                            addAttribute(buf, "NONE");
                            addAttribute(buf, "Connect Failed");
                        } else if (bmc.isBadPassword(bmcstatus)) {
                            addAttribute(buf, "BMC");
                            addAttribute(buf, "Bad Password");
                        } else if (bmc.isFailed(bmcstatus)) {
                            addAttribute(buf, "NONE");
                            addAttribute(buf, "Status Failed");
                        } else if (bmc.isPass(bmcstatus) ||
                            bmc.isPoweroff(bmcstatus)) {
                            addAttribute(buf, "BMC");
                            addAttribute(buf, "Healthy");
                        } else {
                            addAttribute(buf, "BMC");
                            addAttribute(buf, "Unknown Failure");
                        }
                        addAttribute(buf, bmcstatus);
                    }
                }

                // Perform additional diagnostics checks (Model and Network)
                boolean hasDiagnostics = false;
                if (PaasContext.getBooleanProperty("indexer.diagnostics.enable", false)) {
                    try {
                        Entity rack = null;
                        Entity asset = null;
                        Entity server = null;
                        StateServer stateServer = StateServer.getInstance();
                        EntityResult rresult = stateServer.rack(
                            m_entity.get(StateConstants.RACKID),
                            false, StateServer.SOURCE.CMS);
                        if (rresult != null) {
                            rack = rresult.getSingle();
                            EntityResult aresult = stateServer.asset(
                                m_entity.get(StateConstants.RACKID),
                                m_entity.getName(), StateServer.SOURCE.CMS);
                            if (aresult != null) {
                                asset = aresult.getSingle();
                                aresult = stateServer.nodeServerLogicalOnAsset(asset.getName(),
                                    StateServer.SOURCE.CMS);
                                if (aresult != null) {
                                    server = aresult.getSingle();
                                }
                            }
                        }

                        if (rack != null && asset != null) {
                            FaultReport report = new FaultReport(rack, asset, server,
                                0, true, false, false);
                            final Model model = new Model(asset, server, false);
                            STATUS mstatus = model.status(report);

                            STATUS nstatus = STATUS.OK;
                            if (server != null) {
                                NetworkValidationTools nvt = new NetworkValidationTools(
                                    rack.getName(), asset, server);
                                nstatus = nvt.validateNodeServerandSubnet(report);
                            }

                            hasDiagnostics = true;
                            addAttribute(buf, mstatus.toString());
                            addAttribute(buf, nstatus.toString());
                            addAttribute(buf, report.getFaults());
                            addAttribute(buf, report.getFault());
                        }
                    } catch (Exception e) {
                        LOG.DEBUG(this, e, "Failure running diagnostics: " + m_entity.getName());
                    }
                }

                if (!hasDiagnostics) {
                    addAttribute(buf, STATUS.OK.toString());
                    addAttribute(buf, STATUS.OK.toString());
                    addAttribute(buf, REMEDIATION.HEALTHY.toString());
                    addAttribute(buf, "No diagnostics run");
                }

                synchronized(m_builder) {
                    m_out.write(buf.toString().getBytes());
                    m_out.write('\n');
                }
            } catch (Exception e) {
                LOG.DEBUG(this, e, "Failure checking diagnostics for: " + 
                    m_entity.getName());
            }
        }

        private void addAttribute(final StringBuilder buf, final String val) {
            if (StringUtils.isBlank(val)) {
                buf.append('|');
            } else {
                buf.append(val.replace('|', '.').replace('"', '\'').trim()).append('|');
            }
        }
    }
}
