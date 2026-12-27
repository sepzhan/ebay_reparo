package unit.com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import junit.framework.Assert;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.jobs.cronjobs.CronContext;
import com.ebay.cloud.reparo.jobs.cronjobs.MAFAdbSwitchoverSharkJob;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStateData;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import unit.com.ebay.cloud.reparo.jobs.JobsManagerInit;

/**
 * Uses a test subclass of MAFAdbSwitchoverSharkJob that overrides all protected
 * hooks, so no PowerMock (and no Javassist version constraints) are needed.
 */
public class MAFAdbSwitchoverSharkJobTest {

    // -----------------------------------------------------------------------
    // Test double: subclass that intercepts every external call
    // -----------------------------------------------------------------------
    private static class TestableJob extends MAFAdbSwitchoverSharkJob {

        // Configurable inputs
        boolean lockResult = true;
        List<Entity> scheduledJobs = Collections.emptyList();
        List<Entity> tessNodes = Collections.emptyList();
        List<JSONObject> pods = Collections.emptyList();
        List<JSONObject> adbs = Collections.emptyList();

        // Captured outputs
        final List<String[]> savedAdbSwitchovers = new ArrayList<String[]>();

        @Override
        protected boolean acquireLock(PaasResponse r, String jobName) {
            return lockResult;
        }

        @Override
        protected CronContext buildCronContext(ExecutionContext ctx) {
            CronContext mock = Mockito.mock(CronContext.class);
            Mockito.when(mock.getJsonResult()).thenReturn(new JSONObject());
            return mock;
        }

        @Override
        protected boolean checkValid(ExecutionContext ctx, CronContext cronContext, String jobName) {
            return true;
        }

        @Override
        protected List<Entity> getScheduledJobs() {
            return scheduledJobs;
        }

        @Override
        protected List<Entity> getTessNodes(String scheduleId) {
            return tessNodes;
        }

        @Override
        protected List<JSONObject> getPodsByNode(String assetId) {
            return pods;
        }

        @Override
        protected List<JSONObject> getADBs(String namespace) {
            return adbs;
        }

        @Override
        protected void saveAdbSwitchover(String jobId, String podName, String namespace,
                String adbName, String budgetName) {
            savedAdbSwitchovers.add(new String[]{jobId, podName, namespace, adbName, budgetName});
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

    private static JSONObject pod(String namespace, String name, String app) {
        JSONObject p = new JSONObject();
        p.put("namespace", namespace);
        p.put("name", name);
        p.put("app", app);
        return p;
    }

    private static JSONObject adb(String adbName, String budgetName, String budgetApp) {
        JSONObject matchLabels = new JSONObject();
        matchLabels.put("app", budgetApp);
        JSONObject selector = new JSONObject();
        selector.put("matchLabels", matchLabels);
        JSONObject disruptionBudget = new JSONObject();
        disruptionBudget.put("selector", selector);
        JSONObject budget = new JSONObject();
        budget.put("name", budgetName);
        budget.put("disruptionBudget", disruptionBudget);
        JSONArray budgets = new JSONArray();
        budgets.add(budget);
        JSONObject spec = new JSONObject();
        spec.put("disruptionBudgets", budgets);
        JSONObject metadata = new JSONObject();
        metadata.put("name", adbName);
        JSONObject adbObj = new JSONObject();
        adbObj.put("metadata", metadata);
        adbObj.put("spec", spec);
        return adbObj;
    }

    @Before
    public void setUp() throws Exception {
        PaasContextInit.init();
        JobsManagerInit.init();
    }

    // -----------------------------------------------------------------------
    // acquireLock fails → execute returns early, no jobs fetched
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_lockNotAcquired_returnsEarly() throws Exception {
        TestableJob job = new TestableJob();
        job.lockResult = false;

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedAdbSwitchovers.size());
    }

    // -----------------------------------------------------------------------
    // No scheduled jobs → no nodes/pods processed
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_noScheduledJobs_nothingProcessed() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs = Collections.emptyList();

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedAdbSwitchovers.size());
    }

    // -----------------------------------------------------------------------
    // Happy path: one job, one node, one nosqltess pod, one matching ADB budget
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_happyPath_addsAdbSwitchover() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs = Arrays.asList(entity("scheduleId", "42", "jobId", "99"));
        job.tessNodes     = Arrays.asList(entity("fqdn", "node1.example.com", "assetid", "asset-101"));
        job.pods          = Arrays.asList(pod("nosqltess", "mypod", "myapp"));
        job.adbs          = Arrays.asList(adb("adb1", "budget1", "myapp"));

        job.execute(stubCtx());

        Assert.assertEquals(1, job.savedAdbSwitchovers.size());
        String[] call = job.savedAdbSwitchovers.get(0);
        Assert.assertEquals("99",        call[0]);
        Assert.assertEquals("mypod",     call[1]);
        Assert.assertEquals("nosqltess", call[2]);
        Assert.assertEquals("adb1",      call[3]);
        Assert.assertEquals("budget1",   call[4]);
    }

    // -----------------------------------------------------------------------
    // Pod namespace is NOT nosqltess → skipped, saveAdbSwitchover never called
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_nonNosqltessPod_skipped() throws Exception {
        TestableJob job = new TestableJob();
        job.scheduledJobs = Arrays.asList(entity("scheduleId", "1", "jobId", "2"));
        job.tessNodes     = Arrays.asList(entity("fqdn", "node2.example.com", "assetid", "asset-200"));
        job.pods          = Arrays.asList(pod("other-namespace", "anotherpod", "someapp"));

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedAdbSwitchovers.size());
    }

    // -----------------------------------------------------------------------
    // getPodsByNode returns empty → getADBs never called, no saves
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_noPodsFound_noAdbLookup() throws Exception {
        final List<String> adbCalls = new ArrayList<String>();
        TestableJob job = new TestableJob() {
            @Override protected List<JSONObject> getADBs(String namespace) {
                adbCalls.add(namespace);
                return Collections.emptyList();
            }
        };
        job.scheduledJobs = Arrays.asList(entity("scheduleId", "5", "jobId", "6"));
        job.tessNodes     = Arrays.asList(entity("fqdn", "empty.example.com", "assetid", "asset-empty"));
        job.pods          = Collections.emptyList();

        job.execute(stubCtx());

        Assert.assertEquals(0, job.savedAdbSwitchovers.size());
        Assert.assertEquals(0, adbCalls.size());
    }

    // -----------------------------------------------------------------------
    // ADB cache: two pods in the same namespace share one getADBs call
    // -----------------------------------------------------------------------
    @Test
    public void testExecute_adbCacheReused_getAdbsCalledOnce() throws Exception {
        final List<String> adbCalls = new ArrayList<String>();
        TestableJob job = new TestableJob() {
            @Override protected List<JSONObject> getADBs(String namespace) {
                adbCalls.add(namespace);
                return Collections.emptyList();
            }
        };
        job.scheduledJobs = Arrays.asList(entity("scheduleId", "7", "jobId", "8"));
        job.tessNodes     = Arrays.asList(entity("fqdn", "node3.example.com", "assetid", "asset-300"));
        job.pods          = Arrays.asList(
                pod("nosqltess", "pod-a", "app-a"),
                pod("nosqltess", "pod-b", "app-b"));

        job.execute(stubCtx());

        Assert.assertEquals(1, adbCalls.size());
        Assert.assertEquals("nosqltess", adbCalls.get(0));
    }
}
