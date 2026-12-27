package unit.com.ebay.cloud.reparo.diskcleanup;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.jobs.diskcleanup.DefaultDiskCleanupRule;
import com.ebay.cloud.reparo.jobs.diskcleanup.DiskCleanupManager;
import com.ebay.cloud.reparo.jobs.diskcleanup.DiskCleanupRule;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class DiskCleanupManagerTest {
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }

    @Test
    public void testPickRule() throws Exception {
        String testScript = "testScript";
        String testHostGroup = "testHostGroup";
        String testRoot = "testRoot";
        DefaultDiskCleanupRule rule = new DefaultDiskCleanupRule();
        rule.setName("Test");
        rule.setScript(testScript);
        rule.setPriority(100); //set high priority for testing purpose
        rule.setCriteria(DiskCleanupRule.C_HOSTGROUP, testHostGroup);
        rule.setCriteria(DiskCleanupRule.C_ROOT, testRoot);

        DiskCleanupManager.getInstance().addRule(rule);

        Map<String, String> data = new HashMap<String, String>();
        data.put(DiskCleanupRule.C_HOSTGROUP, testHostGroup);
        data.put(DiskCleanupRule.C_ROOT, testRoot);
        List<String> scripts = DiskCleanupManager.getInstance().getScripts(data);
        Assert.assertTrue(scripts.contains(testScript));
    }
    
    @Test
    public void testMatchesRule() {
        Map<String, String> data = new HashMap<String, String>();
        data.put(DiskCleanupRule.C_HOSTGROUP, "os-controller-03");
        data.put(DiskCleanupRule.C_ROOT, "/data");
        List<String> scripts = DiskCleanupManager.getInstance().getScripts(data);
        Assert.assertTrue(scripts.contains("clean_data_openstack"));
    }
    
    @Test
    public void testMatchesRule2() {
        Map<String, String> data = new HashMap<String, String>();
        data.put(DiskCleanupRule.C_HOSTGROUP, "os-controller-03");
        data.put(DiskCleanupRule.C_ROOT, "/data");
        List<String> scripts = DiskCleanupManager.getInstance().getScripts(data);
        Assert.assertFalse(scripts.contains("clean_image_cache"));
    }
}
