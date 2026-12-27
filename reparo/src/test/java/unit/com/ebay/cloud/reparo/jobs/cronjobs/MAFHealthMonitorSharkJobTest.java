package unit.com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Assert;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.jobs.cronjobs.CronContext;
import com.ebay.cloud.reparo.jobs.cronjobs.MAFHealthMonitorSharkJob;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStateData;

import net.sf.json.JSONObject;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import unit.com.ebay.cloud.reparo.jobs.JobsManagerInit;

/**
 * Uses a test subclass of MAFHealthMonitorSharkJob that overrides all protected
 * hooks, so no PowerMock (and no Javassist version constraints) are needed.
 */
public class MAFHealthMonitorSharkJobTest {

    // -----------------------------------------------------------------------
    // Captured record of one saveHealthMonitor call
    // -----------------------------------------------------------------------
    private static class SavedMonitor {
        final String jobId, namespace, cluster, name, additionalInfo,
                pointOfContact, host, path, scheme, expectedPath, expectedValue;
        final int priority;

        SavedMonitor(String jobId, String namespace, String cluster, String name,
                String additionalInfo, String pointOfContact, String host,
                String path, String scheme, String expectedPath,
                String expectedValue, int priority) {
            this.jobId = jobId; this.namespace = namespace; this.cluster = cluster;
            this.name = name; this.additionalInfo = additionalInfo;
            this.pointOfContact = pointOfContact; this.host = host;
            this.path = path; this.scheme = scheme; this.expectedPath = expectedPath;
            this.expectedValue = expectedValue; this.priority = priority;
        }
    }

    // -----------------------------------------------------------------------
    // Test double: subclass that intercepts every external call
    // -----------------------------------------------------------------------
    private static class TestableJob extends MAFHealthMonitorSharkJob {

        boolean lockResult = true;
        Set<String> existingIds = new HashSet<String>();
        List<Entity> scheduledJobs = Collections.emptyList();
        List<Entity> tessNodes = Collections.emptyList();
        Entity computeNode = null;
        RuntimeException computeNodeException = null;
        List<JSONObject> pods = Collections.emptyList();
        List<JSONObject> healthMonitors = Collections.emptyList();

        final List<SavedMonitor> savedMonitors = new ArrayList<SavedMonitor>();

        @Override protected boolean acquireLock(PaasResponse r, String jobName) { return lockResult; }

        @Override protected CronContext buildCronContext(ExecutionContext ctx) {
            CronContext mock = Mockito.mock(CronContext.class);
            Mockito.when(mock.getJsonResult()).thenReturn(new JSONObject());
            return mock;
        }

        @Override protected boolean checkValid(ExecutionContext ctx, CronContext c, String j) { return true; }
        @Override protected Set<String> getExistingHealthMonitorJobIds() { return existingIds; }
        @Override protected List<Entity> getScheduledJobs() { return scheduledJobs; }
        @Override protected List<Entity> getTessNodes(String scheduleId) { return tessNodes; }

        @Override protected Entity getComputeNode(String fqdn) throws Exception {
            if (computeNodeException != null) throw computeNodeException;
            return computeNode;
        }

        @Override protected List<JSONObject> getPodsByNode(String assetId) { return pods; }

        @Override protected List<JSONObject> getHealthMonitors(String namespace, String cluster) {
            return healthMonitors;
        }

        @Override protected void saveHealthMonitor(String jobId, String namespace, String cluster,
                String name, String additionalInfo, String pointOfContact,
                String host, String path, String scheme,
                String expectedPath, String expectedValue, int priority) {
            savedMonitors.add(new SavedMonitor(jobId, namespace, cluster, name,
                    additionalInfo, pointOfContact, host, path, scheme,
                    expectedPath, expectedValue, priority));
        }
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static Entity entity(String... kvPairs) {
        Entity e = new Entity("", "", "");
        for (int i = 0; i + 1 < kvPairs.length; i += 2) {
            e.set(kvPairs[i], kvPairs[i + 1]);
        }
        return e;
    }

    private static ExecutionContext stubCtx() {
        ExecutionContext ctx = Mockito.mock(ExecutionContext.class);
        Mockito.when(ctx.getJobId()).thenReturn(new JobId("group", "reparo", "testcluster"));
        JobStateData stateData = Mockito.mock(JobStateData.class);
        Mockito.when(stateData.getJsonResult()).thenReturn(new JSONObject());
        Mockito.when(ctx.getJobStateData()).thenReturn(stateData);
        return ctx;
    }

    private static JSONObject pod(String podIP, String namespace, String componentName, String serviceType) {
        JSONObject p = new JSONObject();
        p.put("podIP", podIP);
        p.put("namespace", namespace);
        p.put("componentName", componentName);
        p.put("serviceType", serviceType);
        return p;
    }

    private static JSONObject elasticsearchHM(String name, String componentName) {
        JSONObject labels = new JSONObject();
        labels.put("serviceType", "elasticsearchCluster");
        labels.put("componentName", componentName);
        labels.put("serviceName", "pronto-svc");
        JSONObject metadata = new JSONObject();
        metadata.put("name", name);
        metadata.put("namespace", "some-ns");
        metadata.put("labels", labels);
        JSONObject spec = new JSONObject();
        spec.put("expectedValue", "green");
        spec.put("expectedPath", "$.status");
        JSONObject httpGet = new JSONObject();
        httpGet.put("path", "/health");
        httpGet.put("scheme", "http");
        httpGet.put("port", 9200);
        spec.put("podHealthProbe", new JSONObject().accumulate("httpGet", httpGet));
        JSONObject item = new JSONObject();
        item.put("metadata", metadata);
        item.put("spec", spec);
        return item;
    }

    private static JSONObject tessnetHM(String name, String layer) {
        JSONObject labels = new JSONObject();
        labels.put("layer", layer);
        labels.put("componentName", "tlb-component");
        JSONObject metadata = new JSONObject();
        metadata.put("name", name);
        metadata.put("namespace", "kube-system");
        metadata.put("labels", labels);
        JSONObject item = new JSONObject();
        item.put("metadata", metadata);
        return item;
    }

    private static JSONObject rheosHM(String name, String componentName, boolean maintenanceCheck) {
        JSONObject labels = new JSONObject();
        labels.put("componentName", componentName);
        labels.put("maintenanceCheck", maintenanceCheck);
        JSONObject metadata = new JSONObject();
        metadata.put("name", name);
        metadata.put("namespace", "rheos-streaming-prod");
        metadata.put("labels", labels);
        JSONObject spec = new JSONObject();
        spec.put("expectedValue", "ok");
        spec.put("expectedPath", "$.state");
        JSONObject httpGet = new JSONObject();
        httpGet.put("path", "/status");
        httpGet.put("scheme", "http");
        spec.put("livenessProbe", new JSONObject().accumulate("httpGet", httpGet));
        JSONObject item = new JSONObject();
        item.put("metadata", metadata);
        item.put("spec", spec);
        return item;
    }

    @Before
    public void setUp() throws Exception {
        PaasContextInit.init();
        JobsManagerInit.init();
    }

    // -----------------------------------------------------------------------
    // acquireLock fails → execute returns early
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_lockNotAcquired_returnsEarly() throws Exception {
        TestableJob job = new TestableJob();
        job.lockResult = false;

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedMonitors.size());
    }

    // -----------------------------------------------------------------------
    // No scheduled jobs → nothing processed
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_noScheduledJobs_nothingProcessed() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs = Collections.emptyList();

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedMonitors.size());
    }

    // -----------------------------------------------------------------------
    // Job already in existingJobIds → skipped
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_jobAlreadyExists_skipped() throws Exception {
        TestableJob job = new TestableJob();
        job.existingIds = new HashSet<String>(Arrays.asList("99"));
        job.scheduledJobs = Arrays.asList(entity("scheduleId", "1", "jobId", "99"));

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedMonitors.size());
    }

    // -----------------------------------------------------------------------
    // Happy path: elasticsearch HM with priority 1 → saveHealthMonitor called
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_elasticsearchHM_inserted() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs  = Arrays.asList(entity("scheduleId", "42", "jobId", "99"));
        job.tessNodes      = Arrays.asList(entity("fqdn", "node1.example.com", "assetid", "asset-101"));
        job.computeNode    = entity("cluster", "tess101");
        job.pods           = Arrays.asList(pod("10.0.0.1", "some-ns", "es-comp", "elasticsearchCluster"));
        job.healthMonitors = Arrays.asList(elasticsearchHM("es-hm", "es-comp"));

        job.execute(stubCtx());

        Assert.assertEquals(1, job.savedMonitors.size());
        SavedMonitor m = job.savedMonitors.get(0);
        Assert.assertEquals("99",      m.jobId);
        Assert.assertEquals("some-ns", m.namespace);
        Assert.assertEquals("tess101", m.cluster);
        Assert.assertEquals("es-hm",   m.name);
        Assert.assertEquals(1,         m.priority);
        Assert.assertTrue(m.additionalInfo.startsWith("pronto,"));
    }

    // -----------------------------------------------------------------------
    // kube-system tessnet: two HMs → only first inserted (tessnetInserted flag)
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_tessnetHM_insertedOnce() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs  = Arrays.asList(entity("scheduleId", "2", "jobId", "77"));
        job.tessNodes      = Arrays.asList(entity("fqdn", "node2.example.com", "assetid", "asset-200"));
        job.computeNode    = entity("cluster", "tess200");
        job.pods           = Arrays.asList(pod("10.0.0.2", "kube-system", "tlb-component", "tlb"));
        job.healthMonitors = Arrays.asList(tessnetHM("hm-envoy", "envoy"), tessnetHM("hm-tlb", "tlb"));

        job.execute(stubCtx());

        Assert.assertEquals(1, job.savedMonitors.size());
        SavedMonitor m = job.savedMonitors.get(0);
        Assert.assertEquals("kube-system", m.namespace);
        Assert.assertTrue(m.additionalInfo.startsWith("tessnet,"));
    }

    // -----------------------------------------------------------------------
    // rheos-streaming-prod: maintenanceCheck=true + kafka serviceType → host:port set
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_rheosKafkaHM_hostPortSet() throws Exception {
        String podIP = "10.1.2.3";
        JSONObject hm = rheosHM("rheos-hm", "kafka-comp", true);
        hm.getJSONObject("spec").getJSONObject("livenessProbe").getJSONObject("httpGet").put("port", 9092);

        TestableJob job = new TestableJob();
        job.scheduledJobs  = Arrays.asList(entity("scheduleId", "3", "jobId", "55"));
        job.tessNodes      = Arrays.asList(entity("fqdn", "node3.example.com", "assetid", "asset-300"));
        job.computeNode    = entity("cluster", "tess300");
        job.pods           = Arrays.asList(pod(podIP, "rheos-streaming-prod", "kafka-comp", "kafka"));
        job.healthMonitors = Arrays.asList(hm);

        job.execute(stubCtx());

        Assert.assertEquals(1, job.savedMonitors.size());
        SavedMonitor m = job.savedMonitors.get(0);
        Assert.assertEquals("rheos-streaming-prod", m.namespace);
        Assert.assertTrue("host should contain IP", m.host.contains(podIP));
    }

    // -----------------------------------------------------------------------
    // computeNode lookup throws → node skipped gracefully, no crash
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_computeNodeLookupFails_continuesGracefully() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs        = Arrays.asList(entity("scheduleId", "5", "jobId", "66"));
        job.tessNodes            = Arrays.asList(entity("fqdn", "bad.example.com", "assetid", "asset-bad"));
        job.computeNodeException = new RuntimeException("DB error");

        job.execute(stubCtx()); // must not propagate

        Assert.assertEquals(0, job.savedMonitors.size());
    }

    // -----------------------------------------------------------------------
    // Pod dedup: same podIP from two nodes → one HM inserted
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_duplicatePodIP_deduped() throws Exception {
        final List<String> hmCalls = new ArrayList<String>();
        TestableJob job = new TestableJob() {
            @Override protected List<JSONObject> getHealthMonitors(String namespace, String cluster) {
                hmCalls.add(namespace + "/" + cluster);
                return Arrays.asList(elasticsearchHM("es-hm2", "es-comp"));
            }
        };
        JSONObject sharedPod = pod("10.0.0.9", "some-ns", "es-comp", "elasticsearchCluster");

        job.scheduledJobs = Arrays.asList(entity("scheduleId", "10", "jobId", "11"));
        job.tessNodes = Arrays.asList(
                entity("fqdn", "nodeA.example.com", "assetid", "asset-A"),
                entity("fqdn", "nodeB.example.com", "assetid", "asset-B"));
        job.computeNode = entity("cluster", "tessA");
        job.pods = Arrays.asList(sharedPod);

        job.execute(stubCtx());

        // getHealthMonitors called once (same namespace+cluster)
        Assert.assertEquals(1, hmCalls.size());
        // Only one save despite two nodes
        Assert.assertEquals(1, job.savedMonitors.size());
    }
}
