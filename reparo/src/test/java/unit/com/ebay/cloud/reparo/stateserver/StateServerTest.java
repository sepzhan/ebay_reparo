package unit.com.ebay.cloud.reparo.stateserver;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.EntityUtil;
import com.ebay.cloud.reparo.util.LOG;
import org.apache.commons.lang3.StringUtils;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import org.mockito.Mockito;

import static org.junit.Assert.*;

import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Created by youji on 10/13/16.
 */

public class StateServerTest {
    private class AssetInfo {
        public String hostname;
        public String assetID;
        public String azName;
        public AssetInfo(String _hostname, String _assetID, String _azName) {
            hostname = _hostname;
            assetID = _assetID;
            azName = _azName;
        }
    }

    @Before
    public void init() throws Exception {
        LOG.DEBUG(StateServerTest.class, "Walk into StateServerTest.init()");
        System.setProperty("https.protocols","TLSv1,TLSv1.1,TLSv1.2");
        PaasContextInit.init();
        LOG.DEBUG(StateServerTest.class, "Leave StateServerTest.init()");

        StateServer stateServer = Mockito.spy(new StateServer());
        StateServer.setInstance(stateServer);
    }

    @Test
    public void getEscalationEmailByAppService() throws Exception {
        String instanceid = URLDecoder.decode("csgateway:ENVadvcdhidzs5k-PHX-10.9.102.22-core", "UTF-8");
        System.out.println(instanceid);
        EntityResult result = StateServer.getInstance().getStateServerApp().serviceInstance(instanceid);
        Entity instance = result.getFirst();
        System.out.println(instance);
        String appService = instance.get(StateConstants.APPSERVICE_ID);
        System.out.println(appService);
        List<String> entityResult = StateServer.getInstance().getStateServerApp().getEscalationList(appService);
        assertTrue(entityResult.size()>0);
    }


    @Test
    @Ignore
    public void testGetAZ() throws Exception {
        CMSManager m_cmsManager = new CMSManager();
        String cms_uri = PaasContext.getProperty("cms.uri");
        LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);

        // begin to create the test cases;
        ArrayList<AssetInfo> testList = new ArrayList<AssetInfo>();
        testList.add(new AssetInfo("phx7b02c-708936.stratus.phx.ebay.com", "ASSET00236480", "PHX01"));
        testList.add(new AssetInfo("slc4b01c-1mpr.stratus.slc.ebay.com",   "ASSET00228077", "SLC01"));
        testList.add(new AssetInfo("lvs2b02c-7cek.stratus.lvs.ebay.com",   "ASSET00332971", "LVS01"));
        testList.add(new AssetInfo("lvt03c-8vhw.stratus.lvs.ebay.com",     "ASSET00421668", "LVS02"));
        testList.add(new AssetInfo("chx03c-6eee.stratus.phx.ebay.com",     "ASSET00415995", "PHX02"));
        testList.add(new AssetInfo("slx03c-6mmm.stratus.slc.ebay.com",     "ASSET00416292", "SLC07"));

        // fetch out and then test.
        for (AssetInfo info : testList) {
            try {
                String azName = StateServer.getAZThroughVClusterFromCMS(m_cmsManager, info.assetID);
                LOG.DEBUG(StateServerTest.class, "Real Info Host = " + info.hostname + " assetid = " + info.assetID + " azname = " + info.azName);
                if (azName != null && azName.compareToIgnoreCase(info.azName) == 0) {
                    LOG.DEBUG(StateServerTest.class, "testGetAvailablityZone(): Case SUCCESS");
                } else {
                    LOG.DEBUG(StateServerTest.class, "testGetAvailablityZone(): Case ERROR: getaz() = " + azName);
                }
            } catch (Exception e) {
                LOG.DEBUG(StateServerTest.class, "Get error testGetAZ()");
                LOG.DEBUG(StateServerTest.class, "testGetAZ() ERROR for = " + info.hostname + " assetid = " + info.assetID + " azname = " + info.azName);
            }
        }
    }
    /** we don't do assert since CMS is the dependency **/
    @Test
    @Ignore
    public void testIsEnvironmentExistOnAccount() throws Exception {
        StateServer.setInstance(new StateServer());
        String cms_uri = PaasContext.getProperty("cms.uri");
        LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);

        
        boolean found = StateServer.getInstance().isEnvironmentExistOnAccount(
        		"274-stratus","test-reparo-ASSET00447256",StateServer.SOURCE.DEFAULT);
        LOG.DEBUG(this, "check ENV for 274-stratus/test-reparo-ASSET00447256: " + found);
    }
    
    /** we don't do assert since CMS is the dependency **/
    @Test
    @Ignore
    public void testNodeServerLogicalOnAsset() throws Exception {
    	PaasContext.setProperty("cms.uri","https://cms.vip.stratus.ebay.com/cms");
        String cms_uri = PaasContext.getProperty("cms.uri");
        StateServer.setInstance(new StateServer());
        System.out.println( "Get the CMS URI = " + cms_uri);

        
        EntityResult node = StateServer.getInstance().nodeServerLogicalOnAsset("ASSET00266543", StateServer.SOURCE.CMS);
        
        System.out.println(EntityUtil.jsonDump(node));
        
    }
    @Test
    @Ignore
    public void testReturnFalseIfVMIsNotLinkedToLB() throws Exception {
        String vmIp = "10.99.159.68";
        assertFalse(StateServer.getInstance().hasLbMembers(vmIp));

    }

    @Test
    @Ignore
    public void testReturnTrueIfVMLinkedToLB() throws Exception {
        String vmIp = "10.153.26.154";
        assertTrue(StateServer.getInstance().hasLbMembers(vmIp));
    }

    @Test
    @Ignore
    public void returnTrueIfVMIsIaasManaged() throws Exception {
        String vmIp = "10.218.20.245";
        assertTrue(StateServer.getInstance().isIaasProvisionedVM(vmIp, StateServer.SOURCE.DEFAULT));
    }

    @Test
    @Ignore
    public void returnFalseIfVMIsIaasManaged() throws Exception {
        String vmIp = "10.228.20.245";
        assertFalse(StateServer.getInstance().isIaasProvisionedVM(vmIp, StateServer.SOURCE.DEFAULT));
    }

    @Test
    @Ignore
    public void testIsFqdn(){
        String fqdn = "pronto-g3-hmld12h-slc07-1525330981-4-1806634.stratus.slc.ebay.com";
        assertTrue(Validator.isFQDN(fqdn));
    }

    @Test
    @Ignore
    public void testIsIp(){
        String ip = "10.218.20.245";
        assertTrue(Validator.isIPAddress(ip));
    }

    @Test
    @Ignore
    public void testgetUUidByIp() throws Exception {
        String ip = "10.218.20.245";
        String uuid = StateServer.getInstance().getVmUuidByIp(ip,StateServer.SOURCE.DEFAULT);
        assertEquals(uuid,"17db9772-510e-44a0-80f3-b28b2954cc3c");
    }

    @Test
    @Ignore
    public void testgetUUid() throws Exception {
        String fqdn = "pronto-g3-hmld12h-slc07-1525330981-4-1806634.stratus.slc.ebay.com";
        String uuid = StateServer.getInstance().getVmUuidByFqdn(fqdn);
        assertEquals(uuid,"17db9772-510e-44a0-80f3-b28b2954cc3c");
    }

    @Test
    @Ignore
    public void testGetVMVpoolTest(){
        String ip = "10.190.128.12";
        Entity vm = new Entity("","","");
        vm.set(StateConstants.IPADDRESS,ip);
        StateServer.getInstance().vpoolInfo(vm,StateServer.SOURCE.DEFAULT);
        assertTrue(vm.contains(JobConstants.VPOOL_RESOURCEOWNER));
        assertEquals(vm.get(JobConstants.VPOOL_RESOURCEOWNER),"CloudMgr");
    }

    @Test
    @Ignore
    public void testGetVMVpoolNotCloudMgr(){
        String ip = "10.153.69.250";
        Entity vm = new Entity("","","");
        vm.set(StateConstants.IPADDRESS,ip);
        StateServer.getInstance().vpoolInfo(vm,StateServer.SOURCE.DEFAULT);
        assertTrue(vm.contains(JobConstants.VPOOL_RESOURCEOWNER));
        assertFalse(StringUtils.equalsIgnoreCase(vm.get(JobConstants.VPOOL_RESOURCEOWNER),"CloudMgr"));
    }

    @Test
    @Ignore
    public void testGetNoResourceOwnerIfVMNotlinkedToVPool(){
        String ip = "";
        Entity vm = new Entity("","","");
        vm.set(StateConstants.IPADDRESS,ip);
        StateServer.getInstance().vpoolInfo(vm,StateServer.SOURCE.DEFAULT);
        assertFalse(vm.contains(JobConstants.VPOOL_RESOURCEOWNER));
        assertFalse(vm.contains(JobConstants.VPOOL_ENVIRONMENT));
        assertFalse(vm.contains(JobConstants.VPOOL_LABEL));
    }
}
