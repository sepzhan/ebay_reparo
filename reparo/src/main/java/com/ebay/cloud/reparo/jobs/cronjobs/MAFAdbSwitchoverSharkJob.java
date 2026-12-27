package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessAccountService;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest;
import com.ebay.cloud.reparo.bm.management.tess.TessGetAdbListRequest.ADB_ENV;
import com.ebay.cloud.reparo.bm.management.tess.TessGetPodRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

/**
 * MAFAdbSwitchoverShark: Pre-populates reparo_maf_adb_switchover for all
 * upcoming TessNode-scheduled MAF jobs. Runs ahead of maintenance windows
 * so the actual switchover job has the ADB data ready.
 */
public class MAFAdbSwitchoverSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "MAFAdbSwitchoverSharkJob";

    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
                DescribeUtils.JOB_TYPE_SHARK, null,
                PaasContext.getProperty("job.MAFAdbSwitchoverShark.describe"));
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        try {
            LOG.INFO(this, "MAFAdbSwitchoverSharkJob started: " + ctx.getJobId().toString());
        } catch (Exception e) {
            // ignore
        }

        PaasResponse r = new EntityResponse(JobsCronManager.JOB_MAFADBSWITCHOVERSHARK,
                JobsCronManager.JOB_MAFADBSWITCHOVERSHARK, null, null, null);
        r.setUser(OWNER);
        CronContext cronContext = null;
        try {
            if (!acquireLock(r, JobsCronManager.JOB_MAFADBSWITCHOVERSHARK)) {
                LOG.ERROR(this, "Acquire lock for MAFAdbSwitchoverSharkJob failed");
                return;
            }
            cronContext = buildCronContext(ctx);
            if (!checkValid(ctx, cronContext, JobsCronManager.JOB_MAFADBSWITCHOVERSHARK)) {
                LOG.ERROR(this, "MAFAdbSwitchoverShark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
                return;
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "MAFAdbSwitchoverShark CronContext initialization failed");
            throw new JobException("Failure initializing CronContext", e);
        }

        final JSONObject jsonResult = cronContext.getJsonResult();
        jsonResult.put(JobConstants.START_TIME, (new Date()).getTime() / 1000);

        try {
            // ADB list is cached per namespace within this run
            Map<String, List<JSONObject>> adbsCache = new HashMap<String, List<JSONObject>>();

            List<Entity> scheduledJobs = getScheduledJobs();
            LOG.INFO(this, "Found " + scheduledJobs.size() + " scheduled jobs");

            for (Entity job : scheduledJobs) {
                String scheduleId = job.get("scheduleId");
                String jobId = job.get("jobId");

                List<Entity> nodes = getTessNodes(scheduleId);
                LOG.INFO(this, "Processing job " + jobId + " with " + nodes.size() + " TessNodes");

                for (Entity node : nodes) {
                    String fqdn = node.get("fqdn");
                    String assetId = node.get("assetid");

                    List<JSONObject> pods = getPodsByNode(assetId);
                    LOG.INFO(this, "Found " + pods.size() + " pods for node " + fqdn);

                    processPods(adbsCache, jobId, pods);
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "MAFAdbSwitchoverSharkJob failed: " + e.getMessage());
        }

        LOG.INFO(this, "MAFAdbSwitchoverSharkJob completed.");
    }

    private void processPods(Map<String, List<JSONObject>> adbsCache,
            String jobId, List<JSONObject> pods) {
        int nosqltessCount = 0;
        for (JSONObject pod : pods) {
            if ("nosqltess".equals(pod.optString("namespace", ""))) nosqltessCount++;
        }
        LOG.INFO(this, "processPods job=" + jobId + " totalPods=" + pods.size() + " nosqltessPods=" + nosqltessCount);

        for (JSONObject pod : pods) {
            String namespace = pod.optString("namespace", "");
            if (!"nosqltess".equals(namespace)) {
                continue;
            }
            String podName = pod.optString("name", "");
            String app = pod.optString("app", "");
            LOG.INFO(this, "Processing pod " + podName + " app=" + app + " in namespace " + namespace + " for job " + jobId);

            List<JSONObject> adbs = adbsCache.get(namespace);
            if (adbs == null) {
                adbs = getADBs(namespace);
                adbsCache.put(namespace, adbs);
                LOG.INFO(this, "Fetched " + adbs.size() + " ADBs for namespace " + namespace);
            } else {
                LOG.INFO(this, "Using cached " + adbs.size() + " ADBs for namespace " + namespace);
            }
            for (JSONObject adb : adbs) {
                String adbName = adb.getJSONObject("metadata").optString("name", "");
                JSONArray budgets = adb.getJSONObject("spec").optJSONArray("disruptionBudgets");
                if (budgets == null) {
                    continue;
                }
                LOG.INFO(this, "Processing ADB " + adbName + " for pod " + podName + ", budgets: " + budgets.size());
                for (int i = 0; i < budgets.size(); i++) {
                    JSONObject budget = budgets.getJSONObject(i);
                    String budgetName = budget.optString("name", "");
                    String budgetApp = budget.getJSONObject("disruptionBudget")
                            .getJSONObject("selector")
                            .getJSONObject("matchLabels")
                            .optString("app", "");
                    boolean match = !app.isEmpty() && app.equals(budgetApp);
                    LOG.INFO(this, "Budget " + budgetName + " matchLabels.app=" + budgetApp + " pod.app=" + app + " match=" + match);
                    if (!match) {
                        continue;
                    }
                    LOG.INFO(this, "Found matching DisruptionBudget " + budgetName + " for pod " + podName);
                    try {
                        saveAdbSwitchover(jobId, podName, namespace, adbName, budgetName);
                        LOG.INFO(this, "Added ADB for job " + jobId + ", pod " + podName + ", ADB " + adbName);
                    } catch (Exception e) {
                        LOG.ERROR(this, e, "Failed to add ADB for job " + jobId + ", pod " + podName + ": " + e.getMessage());
                    }
                }
            }
        }
    }

    // -- Protected hooks: override in tests to avoid static/constructor dependencies --

    protected boolean acquireLock(PaasResponse r, String jobName) throws Exception {
        return JobUtil.acquireLockForCronJob(r, jobName);
    }

    protected CronContext buildCronContext(ExecutionContext ctx) throws Exception {
        return new CronContext(ctx, s_scheduler);
    }

    protected boolean checkValid(ExecutionContext ctx, CronContext cronContext, String jobName) {
        return isValid(ctx, cronContext, jobName);
    }

    protected List<Entity> getScheduledJobs() throws Exception {
        return MafDao.getScheduledJobsForPrep();
    }

    protected List<Entity> getTessNodes(String scheduleId) throws Exception {
        return MafDao.getTessNodesByScheduleId(scheduleId);
    }

    protected List<JSONObject> getPodsByNode(String assetId) {
        List<JSONObject> pods = new ArrayList<JSONObject>();
        try {
            LOG.INFO(this, "getPodsByNode requesting pods for asset=" + assetId);
            PerformResponse resp = new TessGetPodRequest(assetId).perform();
            if (!resp.getStatus()) {
                LOG.ERROR(this, "getPodsByNode failed for asset " + assetId);
                return pods;
            }
            JsonObject result = ((GetPodPerfromResponse) resp).getGsonResult();
            JsonArray items = result.has("response") && result.get("response").isJsonArray()
                    ? result.getAsJsonArray("response") : null;
            if (items == null) {
                LOG.INFO(this, "getPodsByNode asset=" + assetId + " returned null items array");
                return pods;
            }
            LOG.INFO(this, "getPodsByNode asset=" + assetId + " raw item count=" + items.size());
            for (JsonElement el : items) {
                JsonObject item = el.getAsJsonObject();
                JsonObject metadata = item.has("metadata") ? item.getAsJsonObject("metadata") : null;
                JsonObject labels = metadata != null && metadata.has("labels") ? metadata.getAsJsonObject("labels") : null;
                JsonObject status = item.has("status") ? item.getAsJsonObject("status") : null;
                String namespace = gsonString(metadata, "namespace");
                if (IGNORE_NAMESPACES.contains(namespace)) {
                    LOG.INFO(this, "getPodsByNode asset=" + assetId + " ignoring pod in namespace=" + namespace);
                    continue;
                }
                JSONObject pod = new JSONObject();
                pod.put("name", gsonString(metadata, "name"));
                pod.put("namespace", namespace);
                pod.put("podIP", gsonString(status, "podIP"));
                pod.put("componentName", gsonString(labels, "componentName"));
                pod.put("serviceType", gsonString(labels, "serviceType"));
                pod.put("app", gsonString(labels, "app"));
                LOG.INFO(this, "getPodsByNode asset=" + assetId + " pod: name=" + pod.optString("name")
                        + " namespace=" + pod.optString("namespace")
                        + " podIP=" + pod.optString("podIP")
                        + " app=" + pod.optString("app")
                        + " componentName=" + pod.optString("componentName")
                        + " serviceType=" + pod.optString("serviceType"));
                pods.add(pod);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get pods for asset " + assetId + ": " + e.getMessage());
        }
        LOG.INFO(this, "getPodsByNode asset=" + assetId + " returning " + pods.size() + " pods");
        return pods;
    }

    protected List<JSONObject> getADBs(String namespace) {
        List<JSONObject> adbs = new ArrayList<JSONObject>();
        try {
            LOG.INFO(this, "getADBs requesting ADBs for namespace=" + namespace);
            PerformResponse resp = new TessGetAdbListRequest(ADB_ENV.FCP_PROD, namespace).perform();
            if (!resp.getStatus()) {
                LOG.ERROR(this, "getADBs failed for namespace " + namespace);
                return adbs;
            }
            JsonObject result = resp.getGsonResult();
            JsonArray items = result.has("response") && result.get("response").isJsonArray()
                    ? result.getAsJsonArray("response") : null;
            if (items == null) {
                LOG.INFO(this, "getADBs namespace=" + namespace + " returned null items array");
                return adbs;
            }
            LOG.INFO(this, "getADBs namespace=" + namespace + " raw item count=" + items.size());
            for (JsonElement el : items) {
                JSONObject adb = JSONObject.fromObject(el.toString());
                String adbName = adb.getJSONObject("metadata").optString("name", "");
                JSONArray budgets = adb.getJSONObject("spec").optJSONArray("disruptionBudgets");
                LOG.INFO(this, "getADBs namespace=" + namespace + " ADB name=" + adbName
                        + " budgetCount=" + (budgets != null ? budgets.size() : 0));
                adbs.add(adb);
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get ADBs for namespace " + namespace + ": " + e.getMessage());
        }
        LOG.INFO(this, "getADBs namespace=" + namespace + " returning " + adbs.size() + " ADBs");
        return adbs;
    }

    protected void saveAdbSwitchover(String jobId, String podName, String namespace,
            String adbName, String budgetName) throws Exception {
        MafDao.addAdbSwitchover(jobId, podName, namespace, adbName, budgetName);
    }

    private static String gsonString(JsonObject obj, String key) {
        if (obj != null && obj.has(key) && !obj.get(key).isJsonNull()) {
            return obj.get(key).getAsString();
        }
        return "";
    }
}
