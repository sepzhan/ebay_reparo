package com.ebay.cloud.reparo.index;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSONObject;
import net.sf.json.JSONNull;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.db.Report;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

/*
** Reports Tickets
*/
public class BuildReports extends Task implements Runnable {

    public static final String REPORT = "R";

    public static final String[] FORMATS = {
        "REPORTS Report date R|date|racks|assets|servers|vms|maintenance_managed|maintenance_warmcache|maintenance_unregistered|bootstrapping|jira_tickets|trace_tickets|sacheck|days_sacheck|days_managed|days_unregistered|marked_healthy|breakfix_jobs|breakfix_completed|computes_deleted|instances_deleted|assets_bootstrapped|servers_reboot|vms_reset"
    };

    public BuildReports() {
        super(IndexManager.REPORTS_INDEX, "Remediation Reports Index");
    }

    public boolean build() {
        OutputStream out = null;
        try {
            IndexManager indexManager = IndexManager.getInstance();
            File src = indexManager.getPath(indexManager.getMaster(),
                IndexManager.REPORTS_INDEX, false, true);
            File dst = indexManager.getPath(indexManager.getMaster(),
                IndexManager.REPORTS_INDEX, true, false);
            out = new GZIPOutputStream(new FileOutputStream(src));
            LoadUtil.headers(out, IndexManager.REPORTS_INDEX, FORMATS);

            // If interactive report build or no typeahead, reload from DB only
            boolean historicOnly = !indexManager.hasIndex(indexManager.getMaster(),
                IndexManager.TYPEAHEAD_INDEX) || isInteractive();

            final String today = DateUtil.today();
            List<Entity> historic = null;
            if (isInteractive() || !indexManager.hasIndex(indexManager.getMaster(),
                IndexManager.REPORTS_INDEX)) {
                historic = Report.load();
            } else {
                ReportsIndex reports = (ReportsIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.REPORTS_INDEX);
                if (reports != null) {
                    historic = reports.getList();
                }
            }

            if (!indexHistorical(historic, out, today, historicOnly)) {
                return false;
            }

            if (!historicOnly && PaasContext.isJobsHealthy()) {
                Entity report = buildToday(indexManager, out, today);
                if (report == null || !addReport(out, report)) {
                    return false;
                }
                // Insert today's report in the DB
                LOG.INFO(this, "Updating report details in DB.");
                Report.insert(report);
            }

            LOG.DEBUG(this, "Done indexing reports.");
            ((GZIPOutputStream)out).finish();
            ((GZIPOutputStream)out).flush();
            out.close();
            out = null;
            if (isCancelled()) { 
                return false;
            }

            src.renameTo(dst);
            boolean reloaded = indexManager.reloadIndex(indexManager.getMaster(),
                IndexManager.REPORTS_INDEX);
            if (reloaded) {
                LOG.DEBUG(this, "Index reloaded, now deploying index");
                indexManager.deployIndex(indexManager.getMaster(),
                    IndexManager.REPORTS_INDEX, null);
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building reports index");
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

    private boolean indexHistorical(List<Entity> historic, 
        OutputStream out, final String today, boolean historicOnly) {
        LOG.DEBUG(this, "Indexing historical reports.");
        try {
            if (historic == null) { 
                return true;
            }
            for (Entity report : historic) {
                if (!historicOnly && today.equals(report.getName())) {
                    continue;
                }
                if (!addReport(out, report)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure indexing historical reports.");
        }
        return false;
    }

    private Entity buildToday(IndexManager indexManager,
        OutputStream out, final String today) {
        try {
            SearchIndex sindex = (SearchIndex)indexManager.getIndex(indexManager.getMaster(), IndexManager.TYPEAHEAD_INDEX);
            if (sindex == null || sindex.getList() == null) {
                return null;
            }

            final String yesterday = DateUtil.yesterday();

            int totalRacks = 0;
            int totalAssets = 0;
            int totalServers = 0;
            int totalVMs = 0;
            int jiraTickets = 0;
            int traceTickets = 0;
            int managed = 0;
            int warmcache = 0;
            int unbootstrapped = 0;
            int onprobation = 0;
            int daysManaged = 0;
            int daysUnregistered = 0;
            int sacheck = 0;
            int daysSacheck = 0;
            int assetsBootstrapped = 0;
            for (Entity s : sindex.getList()) {
                if (IndexManager.RACK.equals(s.getType())) {
                    totalRacks++;
                } else if (IndexManager.ASSET.equals(s.getType())) {
                    totalAssets++;
                    if (yesterday.equals(s.get(StateConstants.MODIFIED))) {
                        assetsBootstrapped++;
                    }
                    if ("Maintenance".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {
                        managed++;
                        try {
                            daysManaged += Integer.parseInt(s.get(StateConstants.FAULTDAYS));
                        } catch (Exception nfe) {
                            LOG.DEBUG(this, "Exception parsing fault days: " + 
                                s.get(StateConstants.FAULTDAYS));
                        }
                        if (s.contains(StateConstants.TICKET)) {
                            if (s.get(StateConstants.TICKET).startsWith("SASRV") || SnowClient.isSnowSCTicket(s.get(StateConstants.TICKET))) {
                                traceTickets++;
                            } else {
                                jiraTickets++;
                            }
                        }
                        if(s.contains(StateConstants.COMPUTETYPE) && s.get(StateConstants.COMPUTETYPE).equalsIgnoreCase("Warm Cache")) {
                        	warmcache++;
                        }
                    } else if ("OnProbation".equalsIgnoreCase(s.get(StateConstants.HEALTHSTATUS))) {
                        onprobation++;
                    }

                    if (StringUtils.isBlank(s.get(StateConstants.FAULTDOMAIN)) ||
                        BuildIndex.UNKNOWN.equals(s.get(StateConstants.FAULTDOMAIN))) {
                        unbootstrapped++;
                        try {
                            daysUnregistered += Integer.parseInt(s.get(StateConstants.FAULTDAYS));
                        } catch (Exception nfe) {
                            LOG.DEBUG(this, "Exception parsing fault days: " + 
                                s.get(StateConstants.FAULTDAYS));
                        }
                    }
                } else if (IndexManager.SERVER.equals(s.getType())) {
                    totalServers++;
                    if (s.contains(StateConstants.FAULTCODE)) {
                        sacheck++;
                        try {
                            daysSacheck += Integer.parseInt(s.get(StateConstants.FAULTDAYS));
                        } catch (Exception nfe) {
                            LOG.DEBUG(this, "Exception parsing fault days: " + 
                                s.get(StateConstants.FAULTDAYS));
                        }
                    }
                } else if (IndexManager.VM.equals(s.getType())) {
                    totalVMs++;
                }
            }

            daysSacheck = (sacheck > 0 ? daysSacheck / sacheck : 0);
            daysManaged = (managed > 0 ? daysManaged / managed : 0);
            daysUnregistered = (unbootstrapped > 0 ? daysUnregistered / unbootstrapped : 0);

            Entity report = new Entity(Entity.REPORTS_SERVICE, "maintenance", today);
            report.set("racks", Integer.toString(totalRacks));
            report.set("assets", Integer.toString(totalAssets));
            report.set("servers", Integer.toString(totalServers));
            report.set("vms", Integer.toString(totalVMs));
            report.set("maintenance_managed", Integer.toString(managed));
            report.set("maintenance_warmcache", Integer.toString(warmcache));
            report.set("maintenance_unregistered", Integer.toString(unbootstrapped));
            report.set("bootstrapping", Integer.toString(onprobation));
            report.set("jira_tickets", Integer.toString(jiraTickets));
            report.set("trace_tickets", Integer.toString(traceTickets));
            report.set("sacheck", Integer.toString(sacheck));
            report.set("days_sacheck", Integer.toString(daysSacheck));
            report.set("days_managed", Integer.toString(daysManaged));
            report.set("days_unregistered", Integer.toString(daysUnregistered));
            report.set("assets_bootstrapped", Integer.toString(assetsBootstrapped));
            buildJobReport(report);
            return report;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building daily report");
        }
        return null;
    }

    private void buildJobReport(Entity report) {
        int numBreakfix = 0;
        int numCompleted = 0;
        int numHealthy = 0;
        int delComputes = 0;
        int delInstances = 0;
        int numReset = 0;
        int numReboot = 0;
        try {
            SchedulerManager scheduler = SchedulerManager.getInstance();
            Calendar c = Calendar.getInstance();
            c.add(Calendar.HOUR, -24);

            final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
            filter.level = SchedulerManager.StatusDetailLevel.JOB_DETAIL;
            filter.skip = 0;
            filter.limit = -1;
            filter.startDate = c.getTime();
            List<JobStatusDetails> jobDetails = scheduler.listJobs(filter);
            if (jobDetails != null) {
                boolean done = false;
                for (JobStatusDetails jobDetail : jobDetails) {
                    numBreakfix++;
                    if (jobDetail.getStatus() != JobStatusEnum.COMPLETED) {
                        continue;
                    }
                    numCompleted++;
                    if (jobDetail.getId().toString().indexOf("HealthyAssetJob") >= 0) {
                        numHealthy++;
                    } else if ((jobDetail.getId().toString().indexOf("RestartServerJob") >= 0) ||
                        (jobDetail.getId().toString().indexOf("PowercycleJob") >= 0)) {
                        numReboot++;
                    } else if ((jobDetail.getId().toString().indexOf("RestartKVMJob") >= 0) ||
                        (jobDetail.getId().toString().indexOf("ResetVMJob") >= 0)) {
                        numReset++;
                    } else if (jobDetail.getId().toString().indexOf("InstanceOperationJob") >= 0) {
                        final JSONObject jsonResult = (JSONObject)jobDetail.getJobStateData().getJsonResult();
                        if ((jsonResult != null) && 
                            jsonResult.containsKey(JobConstants.INSTANCE_ACTION) &&
                            "reset".equals(jsonResult.getString(JobConstants.INSTANCE_ACTION))) {
                            numReset++;
                        }
                    } else if (jobDetail.getId().toString().indexOf("DeletecomputeJob") >= 0) {
                        delComputes++;
                    } else if (jobDetail.getId().toString().indexOf("FlexdownJob") >= 0 || 
                            jobDetail.getId().toString().indexOf("NukeVMJob") >= 0) {
                        delInstances++;
                    } else if (jobDetail.getId().toString().indexOf("DecommissionAppJob") >= 0) {
                        final JSONObject jsonResult = (JSONObject)jobDetail.getJobStateData().getJsonResult();
                        if ((jsonResult != null) && 
                            jsonResult.containsKey(JobConstants.VM_TARGETS)) {
                            try {
                                delInstances += Integer.parseInt(jsonResult.getString(JobConstants.VM_TARGETS));
                            } catch (Exception nfe) {
                                delInstances++;
                            }
                        } else {
                            delInstances++;
                        }
                    } else if (jobDetail.getId().toString().indexOf("HealthStatusJob") >= 0) {
                        final JSONObject jsonResult = (JSONObject)jobDetail.getJobStateData().getJsonResult();
                        if ((jsonResult != null) && 
                            jsonResult.containsKey(JobConstants.ENABLE)) {
                            numHealthy++;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure building job healthy statistics.");
        }

        report.set("marked_healthy", Integer.toString(numHealthy));
        report.set("breakfix_jobs", Integer.toString(numBreakfix));
        report.set("breakfix_completed", Integer.toString(numCompleted));
        report.set("computes_deleted", Integer.toString(delComputes));
        report.set("instances_deleted", Integer.toString(delInstances));
        report.set("servers_reboot", Integer.toString(numReboot));
        report.set("vms_reset", Integer.toString(numReset));
    }

    private boolean addReport(OutputStream out, final Entity report) {
        try {
            StringBuilder buf = new StringBuilder();
            buf.append(report.getName()).append('|');
            addAttribute(buf, report, "racks");
            addAttribute(buf, report, "assets");
            addAttribute(buf, report, "servers");
            addAttribute(buf, report, "vms");
            addAttribute(buf, report, "maintenance_managed");
            addAttribute(buf, report, "maintenance_warmcache");
            addAttribute(buf, report, "maintenance_unregistered");
            addAttribute(buf, report, "bootstrapping");
            addAttribute(buf, report, "jira_tickets");
            addAttribute(buf, report, "trace_tickets");
            addAttribute(buf, report, "sacheck");
            addAttribute(buf, report, "days_sacheck");
            addAttribute(buf, report, "days_managed");
            addAttribute(buf, report, "days_unregistered");
            addAttribute(buf, report, "marked_healthy");
            addAttribute(buf, report, "breakfix_jobs");
            addAttribute(buf, report, "breakfix_completed");
            addAttribute(buf, report, "computes_deleted");
            addAttribute(buf, report, "instances_deleted");
            addAttribute(buf, report, "assets_bootstrapped");
            addAttribute(buf, report, "servers_reboot");
            addAttribute(buf, report, "vms_reset");
            out.write(REPORT.getBytes());
            out.write('|');
            out.write(buf.toString().getBytes());
            out.write('\n');
            return true;
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure adding report row.");
        }
        return false;
    }

    private void addAttribute(final StringBuilder buf, final Entity e, final String name) {
        String val = e.get(name);
        if (StringUtils.isBlank(val)) {
            val = "";
        }
        buf.append(val.replace('|', '.').trim()).append('|');
    }
}
