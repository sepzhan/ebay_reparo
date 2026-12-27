package unit.com.ebay.cloud.reparo.stateserver;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class StateUpdateTest {

    @Before
    public void init() throws Exception {
        LOG.DEBUG(StateServerTest.class, "Walk into StateUpdateTest.init()");
        System.setProperty("https.protocols","TLSv1,TLSv1.1,TLSv1.2");
        PaasContextInit.init();
        LOG.DEBUG(StateServerTest.class, "Leave StateUpdateTest.init()");
    }


    @Test
    public void nodeServerIsEligibleForSACHECKUpdateTest(){

        String nodeServer = "10.188.4.255";
        CMSManager m_cmsManager = new CMSManager();
        String cms_uri = PaasContext.getProperty("cms.uri");
        //LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);
        System.out.println(cms_uri);
        boolean isEligible =StateServer.isVMEgligibleForSACHECKAndSunset(m_cmsManager,nodeServer);
        assertTrue(isEligible);

    }

    @Test
    public void nodeServerIsNotEligibleForSACHECKUpdateTest(){
        String nodeServer = "10.126.163.36";
        CMSManager m_cmsManager = new CMSManager();
        String cms_uri = PaasContext.getProperty("cms.uri");
        //LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);
        System.out.println(cms_uri);
        boolean isEligible =StateServer.isVMEgligibleForSACHECKAndSunset(m_cmsManager,nodeServer);
        assertFalse(isEligible);
    }

    @Test
    public void nodeServerEmptyIsEligibleForSACHECKUpdateTest(){
        String nodeServer = "";
        CMSManager m_cmsManager = new CMSManager();
        String cms_uri = PaasContext.getProperty("cms.uri");
        //LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);
        System.out.println(cms_uri);
        boolean isEligible =StateServer.isVMEgligibleForSACHECKAndSunset(m_cmsManager,nodeServer);
        assertTrue(isEligible);
    }

    @Test
    public void HVIsEligibleForSACHECKUpdateTest(){
        String nodeServer = "10.43.152.12";
        CMSManager m_cmsManager = new CMSManager();
        String cms_uri = PaasContext.getProperty("cms.uri");
        //LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);
        System.out.println(cms_uri);
        boolean isEligible =StateServer.isVMEgligibleForSACHECKAndSunset(m_cmsManager,nodeServer);
        assertTrue(isEligible);
    }

    @Test
    public void HVInFLEXCHECKAndSUNSETIsEligibleForSACHECKUpdateTest(){
        String nodeServer = "10.43.84.227";
        CMSManager m_cmsManager = new CMSManager();
        String cms_uri = PaasContext.getProperty("cms.uri");
        //LOG.DEBUG(StateServerTest.class, "Get the CMS URI = " + cms_uri);
        System.out.println(cms_uri);
        boolean isEligible =StateServer.isVMEgligibleForSACHECKAndSunset(m_cmsManager,nodeServer);
        assertTrue(isEligible);
    }
}
