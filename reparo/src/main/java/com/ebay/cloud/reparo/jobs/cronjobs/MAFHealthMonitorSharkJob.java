package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.bm.management.GetPodPerfromResponse;
import com.ebay.cloud.reparo.bm.management.PerformResponse;
import com.ebay.cloud.reparo.bm.management.tess.TessAccountService;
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
 * MAFHealthMonitorShark: Pre-populates reparo_maf_healthmonitor for all
 * upcoming TessNode-scheduled MAF jobs that have not been processed yet.
 */
public class MAFHealthMonitorSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "MAFHealthMonitorSharkJob";

    private static final Map<String, String> POINT_OF_CONTACT = new HashMap<String, String>();
    static {
        POINT_OF_CONTACT.put("pronto", "dl-ebay-pronto");
        POINT_OF_CONTACT.put("rheos", "DL-eBay-PD-Streaming-Support-CCOE");
        POINT_OF_CONTACT.put("mongo", "dl-ebay-nosql");
        POINT_OF_CONTACT.put("tessnet", "dl-ebay-tessnet, slack: mesh-alerts");
    }

    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
                DescribeUtils.JOB_TYPE_SHARK, null,
                PaasContext.getProperty("job.MAFHealthMonitorShark.describe"));
    }

    @Override
    public void execute(ExecutionContext ctx) throws JobException {
        try {
            LOG.INFO(this, "MAFHealthMonitorSharkJob started: " + ctx.getJobId().toString());
        } catch (Exception e) {
            // ignore
        }

        PaasResponse r = new EntityResponse(JobsCronManager.JOB_MAFHEALTHMONITORSHARK,
                JobsCronManager.JOB_MAFHEALTHMONITORSHARK, null, null, null);
        r.setUser(OWNER);
        CronContext cronContext = null;
        try {
            if (!acquireLock(r, JobsCronManager.JOB_MAFHEALTHMONITORSHARK)) {
                LOG.ERROR(this, "Acquire lock for MAFHealthMonitorSharkJob failed");
                return;
            }
            cronContext = buildCronContext(ctx);
            if (!checkValid(ctx, cronContext, JobsCronManager.JOB_MAFHEALTHMONITORSHARK)) {
                LOG.ERROR(this, "MAFHealthMonitorShark NOT PERFORMING tasks, Reparo DB/quartz scheduler is not healthy.");
                return;
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "MAFHealthMonitorShark CronContext initialization failed");
            throw new JobException("Failure initializing CronContext", e);
        }

        final JSONObject jsonResult = cronContext.getJsonResult();
        jsonResult.put(JobConstants.START_TIME, (new Date()).getTime() / 1000);

        try {
            Set<String> existingJobIds = getExistingHealthMonitorJobIds();
            LOG.INFO(this, "Found " + existingJobIds.size() + " existing health monitor job IDs");

            List<Entity> scheduledJobs = getScheduledJobs();
            LOG.INFO(this, "Found " + scheduledJobs.size() + " scheduled jobs");

            for (Entity job : scheduledJobs) {
                String scheduleId = job.get("scheduleId");
                String jobId = job.get("jobId");

                if (existingJobIds.contains(jobId)) {
                    LOG.INFO(this, "Job " + jobId + " already has health monitors, skipping");
                    continue;
                }

                // namespace → list of clusters that have nodes in this job
                Map<String, List<String>> namespaceClusters = new HashMap<String, List<String>>();
                // podIP → pod JSON, deduplicated across nodes
                Map<String, JSONObject> allPods = new HashMap<String, JSONObject>();

                List<Entity> nodes;
                try {
                    nodes = getTessNodes(scheduleId);
                } catch (Exception e) {
                    LOG.ERROR(this, "Failed to get nodes for schedule " + scheduleId + ": " + e.getMessage());
                    continue;
                }
                LOG.INFO(this, "Found " + nodes.size() + " TessNodes for job " + jobId);

                for (Entity node : nodes) {
                    String fqdn = node.get("fqdn");
                    String assetId = node.get("assetid");
                    Entity computeNode = null;
                    try {
                        computeNode = getComputeNode(fqdn);
                    } catch (Exception e) {
                        LOG.ERROR(this, "Failed to get compute node for FQDN " + fqdn + ": " + e.getMessage());
                        continue;
                    }
                    if (computeNode == null) {
                        LOG.ERROR(this, "Compute node not found for FQDN: " + fqdn);
                        continue;
                    }

                    String cluster = computeNode.get("cluster");
                    List<JSONObject> pods = getPodsByNode(assetId);
                    LOG.INFO(this, "Found " + pods.size() + " pods for node " + fqdn + " in cluster " + cluster);

                    for (JSONObject pod : pods) {
                        String podIP = pod.optString("podIP", "");
                        if (!allPods.containsKey(podIP)) {
                            allPods.put(podIP, pod);
                        }
                        String namespace = pod.optString("namespace", "");
                        List<String> clusters = namespaceClusters.get(namespace);
                        if (clusters == null) {
                            clusters = new ArrayList<String>();
                            namespaceClusters.put(namespace, clusters);
                        }
                        if (!clusters.contains(cluster)) {
                            clusters.add(cluster);
                        }
                    }
                }

                LOG.INFO(this, "Job " + jobId + ": " + allPods.size() + " unique pods, " + namespaceClusters.size() + " namespaces");

                for (Map.Entry<String, List<String>> entry : namespaceClusters.entrySet()) {
                    String namespace = entry.getKey();
                    for (String cluster : entry.getValue()) {
                        List<JSONObject> rawMonitors = getHealthMonitors(namespace, cluster);
                        LOG.INFO(this, "Found " + rawMonitors.size() + " health monitors for " + namespace + "/" + cluster);

                        List<JSONObject> healthMonitors = processHealthMonitorItems(rawMonitors, namespace);
                        boolean tessnetInserted = false;

                        for (JSONObject hm : healthMonitors) {
                            String componentName = hm.optString("componentName", "");
                            if (componentName.isEmpty()) {
                                LOG.INFO(this, "Health monitor with empty component name in namespace " + namespace + ", name " + hm.optString("name", ""));
                                continue;
                            }

                            String foundComponent = "";
                            String foundIP = "";
                            for (Map.Entry<String, JSONObject> podEntry : allPods.entrySet()) {
                                JSONObject pod = podEntry.getValue();
                                if (componentName.equals(pod.optString("componentName", ""))) {
                                    foundComponent = componentName;
                                    foundIP = podEntry.getKey();
                                    break;
                                }
                            }

                            boolean shouldInsert = false;
                            if ("rheos-streaming-prod".equals(namespace)) {
                                if (hm.optBoolean("maintenanceCheck", false) && !foundComponent.isEmpty()
                                        && "kafka".equals(allPods.get(foundIP) != null
                                                ? allPods.get(foundIP).optString("serviceType", "") : "")) {
                                    String host = foundIP;
                                    int port = hm.optInt("port", 0);
                                    if (port != 0) {
                                        host = foundIP + ":" + port;
                                    }
                                    hm.put("host", host);
                                    shouldInsert = true;
                                }
                            } else if ("kube-system".equals(namespace)) {
                                String addlInfo = hm.optString("additionalInfo", "");
                                if (("tessnet,istio".equals(addlInfo) || "tessnet,tlb".equals(addlInfo)) && !tessnetInserted) {
                                    shouldInsert = true;
                                    tessnetInserted = true;
                                }
                            } else if (hm.optInt("priority", 0) == 1) {
                                shouldInsert = true;
                            }

                            if (shouldInsert) {
                                try {
                                    saveHealthMonitor(jobId, namespace, cluster,
                                            hm.optString("name", ""),
                                            hm.optString("additionalInfo", ""),
                                            hm.optString("pointOfContact", ""),
                                            hm.optString("host", ""),
                                            hm.optString("path", ""),
                                            hm.optString("scheme", ""),
                                            hm.optString("expectedPath", ""),
                                            hm.optString("expectedValue", ""),
                                            hm.optInt("priority", 5));
                                } catch (Exception e) {
                                    LOG.ERROR(this, e, "Failed to add health monitor: " + e.getMessage());
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "MAFHealthMonitorSharkJob failed: " + e.getMessage());
        }

        LOG.INFO(this, "MAFHealthMonitorSharkJob completed.");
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

    protected Set<String> getExistingHealthMonitorJobIds() throws Exception {
        return MafDao.getExistingHealthMonitorJobIds();
    }

    protected List<Entity> getScheduledJobs() throws Exception {
        return MafDao.getScheduledJobsForPrep();
    }

    protected List<Entity> getTessNodes(String scheduleId) throws Exception {
        return MafDao.getTessNodesByScheduleId(scheduleId);
    }

    protected Entity getComputeNode(String fqdn) throws Exception {
        return MafDao.getComputeNodeByFqdn(fqdn);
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

    protected List<JSONObject> getHealthMonitors(String namespace, String cluster) {
        List<JSONObject> monitors = new ArrayList<JSONObject>();
        try {
            String itemsJson = TessAccountService.getHealthMonitorsByClusterAndNamespace(cluster, namespace);
            if (StringUtils.isBlank(itemsJson)) {
                return monitors;
            }
            JSONArray items = JSONArray.fromObject(itemsJson);
            for (int i = 0; i < items.size(); i++) {
                monitors.add(items.getJSONObject(i));
            }
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed to get health monitors for " + namespace + "/" + cluster + ": " + e.getMessage());
        }
        return monitors;
    }

    protected void saveHealthMonitor(String jobId, String namespace, String cluster,
            String name, String additionalInfo, String pointOfContact,
            String host, String path, String scheme,
            String expectedPath, String expectedValue, int priority) throws Exception {
        MafDao.addHealthMonitor(jobId, namespace, cluster, name, additionalInfo,
                pointOfContact, host, path, scheme, expectedPath, expectedValue, priority);
    }

    /**
     * Classifies raw Tess health monitor items into structured objects with
     * priority, additionalInfo, and pointOfContact based on service type rules.
     * Mirrors the Go processGetHealthMonitorItems() logic.
     */
    private static List<JSONObject> processHealthMonitorItems(List<JSONObject> items, String namespace) {
        List<JSONObject> result = new ArrayList<JSONObject>();
        for (JSONObject item : items) {
            JSONObject metadata = item.optJSONObject("metadata");
            if (metadata == null || metadata.optString("name", "").isEmpty()) {
                continue;
            }
            JSONObject labels = metadata.optJSONObject("labels");
            JSONObject spec = item.optJSONObject("spec");

            JSONObject hm = new JSONObject();
            hm.put("name", metadata.optString("name", ""));
            hm.put("componentName", labels != null ? labels.optString("componentName", "") : "");
            hm.put("maintenanceCheck", labels != null && labels.optBoolean("maintenanceCheck", false));
            hm.put("priority", 5);
            hm.put("additionalInfo", "");
            hm.put("pointOfContact", "");
            hm.put("host", "");
            hm.put("port", 0);
            hm.put("path", "");
            hm.put("scheme", "");
            hm.put("expectedPath", "");
            hm.put("expectedValue", "");

            String serviceType = labels != null ? labels.optString("serviceType", "") : "";
            String labelNamespace = metadata.optString("namespace", "");
            String layer = labels != null ? labels.optString("layer", "") : "";
            String dbType = labels != null ? labels.optString("dbtype", "") : "";

            if ("elasticsearchCluster".equals(serviceType)) {
                hm.put("priority", 1);
                hm.put("additionalInfo", "pronto," + (labels != null ? labels.optString("serviceName", "") : ""));
                hm.put("pointOfContact", POINT_OF_CONTACT.get("pronto"));
            } else if ("kube-system".equals(labelNamespace) && ("envoy".equals(layer) || "tlb".equals(layer))) {
                hm.put("priority", 2);
                hm.put("componentName", "tlb/istio");
                String addlLayer = "envoy".equals(layer) ? "istio" : layer;
                hm.put("additionalInfo", "tessnet," + addlLayer);
                hm.put("pointOfContact", POINT_OF_CONTACT.get("tessnet"));
            } else if ("rheos-streaming-prod".equals(labelNamespace)) {
                if (labels != null && labels.optBoolean("maintenanceCheck", false)) {
                    hm.put("priority", 1);
                    hm.put("additionalInfo", "rheos," + metadata.optString("name", ""));
                    hm.put("pointOfContact", POINT_OF_CONTACT.get("rheos"));
                }
            } else if (!dbType.isEmpty()) {
                hm.put("priority", 5);
                String clusterName = labels != null ? labels.optString("clustername", "") : "";
                hm.put("additionalInfo", dbType + "_" + clusterName);
                String poc = POINT_OF_CONTACT.containsKey(dbType) ? POINT_OF_CONTACT.get(dbType) : "";
                hm.put("pointOfContact", poc);
            }

            if (spec != null && !spec.optString("expectedValue", "").isEmpty()) {
                hm.put("expectedValue", spec.optString("expectedValue", ""));
                hm.put("expectedPath", spec.optString("expectedPath", ""));

                JSONObject podHealthProbe = spec.optJSONObject("podHealthProbe");
                JSONObject livenessProbe = spec.optJSONObject("livenessProbe");

                JSONObject phpHttpGet = podHealthProbe != null ? podHealthProbe.optJSONObject("httpGet") : null;
                JSONObject lpHttpGet = livenessProbe != null ? livenessProbe.optJSONObject("httpGet") : null;

                if (phpHttpGet != null && !phpHttpGet.optString("path", "").isEmpty()) {
                    String path = phpHttpGet.optString("path", "");
                    if (path.length() <= 250) {
                        hm.put("path", path);
                    }
                    hm.put("scheme", phpHttpGet.optString("scheme", ""));
                    hm.put("port", phpHttpGet.optInt("port", 0));
                } else if (lpHttpGet != null && !lpHttpGet.optString("path", "").isEmpty()) {
                    String path = lpHttpGet.optString("path", "");
                    if (path.length() <= 250) {
                        hm.put("path", path);
                    }
                    hm.put("scheme", lpHttpGet.optString("scheme", ""));
                }
                if (lpHttpGet != null) {
                    hm.put("host", lpHttpGet.optString("host", ""));
                }
            }

            result.add(hm);
        }
        return result;
    }

    private static String gsonString(JsonObject obj, String key) {
        if (obj != null && obj.has(key) && !obj.get(key).isJsonNull()) {
            return obj.get(key).getAsString();
        }
        return "";
    }
}
