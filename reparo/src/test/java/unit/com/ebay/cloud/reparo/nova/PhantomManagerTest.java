package unit.com.ebay.cloud.reparo.nova;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.nova.PhantomManager;

import static org.junit.Assert.*;

public class PhantomManagerTest {

    private PhantomManager phantomManager;
    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        phantomManager=new PhantomManager();
    }

    @Test
    public void checkAssetCloudNativeTest(){
        String fqdn = "slx10c-6dof.stratus.slc.ebay.com";
        Boolean isCloudNative = phantomManager.isAssetCloudNativeInPhantom(fqdn);
        assertTrue(isCloudNative);
    }

    @Test
    public void checkAssetCloudNativeFalseIfFqdnIsEmpty(){
        String fqdn = "";
        Boolean isCloudNative = phantomManager.isAssetCloudNativeInPhantom(fqdn);
        assertFalse(isCloudNative);
    }


    @Test
    public void checkAssetCloudNativeFalseIfAssetIsNot(){
        String fqdn = "chd1b01c-2xbv.stratus.phx.ebay.com";
        Boolean isCloudNative = phantomManager.isAssetCloudNativeInPhantom(fqdn);
        assertFalse(isCloudNative);
    }

    @Test
    public void checkAssetCloudNativeFalseIfAssetIsNotNovaInstance(){
        String fqdn = "phxreparo-1292327.stratus.phx.ebay.com";
        Boolean isCloudNative = phantomManager.isAssetCloudNativeInPhantom(fqdn);
        assertFalse(isCloudNative);
    }

    @Test
    public void checkAssetIsHypervisorTrueTest(){
        String fqdn = "slx10c-6dof.stratus.slc.ebay.com";
        Boolean isCloudNative = phantomManager.isAssetCloudNativeInPhantom(fqdn);
        assertTrue(isCloudNative);
    }

    @Test
    public void checkAssetIsHypervisorFalseTest(){
        String fqdn = "phxreparo-1292327.stratus.phx.ebay.com";
        Boolean isCloudNative = phantomManager.isAssetCloudNativeInPhantom(fqdn);
        assertFalse(isCloudNative);
    }
}
