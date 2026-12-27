package unit.com.ebay.cloud.reparo.impi;

import static org.junit.Assert.assertNotNull;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.heatmap.power.PWRCommand;
import com.ebay.cloud.reparo.heatmap.util.PrivateKeyBasedSSHPoolManager;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.SSHManager;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class BMCTest {
    private BMC.BMCFade bmcFade;
    String assetOfP1G5DELL;
    String rackIdOfP1G5DELL;
    String assetOfP1G6DELL;
    String rackIdOfP1G6DEL;
    String assetOfP3G6DELL;
    String rackIdOfP3G6DELL;

    String assetOFP3G6HP;
    String rackIdOfP3G6HP;
    String assetOfP1G6HPE;
    String rackIdOfP1G6HPE;
    String privateKey ;


    private PrivateKeyBasedSSHPoolManager  sshPoolManager;


    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        StateServer stateServer = Mockito.spy(new StateServer());
        StateServer.setInstance(stateServer);
         assetOfP1G5DELL = "ASSET00422099";
         rackIdOfP1G5DELL = "SLC:SLC02:02-314:16:05";
         assetOfP1G6DELL = "ASSET00484684";
         rackIdOfP1G6DEL = "LVS:LVS03:01-0200:11:01";
         assetOfP3G6DELL = "ASSET00509797";
         rackIdOfP3G6DELL = "SLC:SLC02:01-177:01:19";

         assetOFP3G6HP = "ASSET00490620";
         rackIdOfP3G6HP = "SLC:SLC02:01-179:01:22";
         assetOfP1G6HPE = "ASSET00489877";
         rackIdOfP1G6HPE = "LVS:LVS03:01-0200:03:01";

        privateKey = "/Users/jiwyan/Documents/intellijWorkspace/reparo/reparo/target/war/WEB-INF/classes/config/osp/cloudmgr_phx.pkey";
    }

    @Test
    public void powerUsageCheckForassetOfP1G5DELLTest() throws Exception {

        EntityResult result = StateServer.getInstance().asset(rackIdOfP1G5DELL, assetOfP1G5DELL,StateServer.SOURCE.CMS);
        Entity asset = result.getSingle();
        BMC.BMCFade bmc = new BMC.BMCFade(asset.get(StateConstants.RACKID), asset.getName(),
                asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC), asset.get(StateConstants.HEALTHSTATUS),asset.get(StateConstants.SKU));
        SSHManager sshManager = new SSHManager("cloudmgr",bmc.getDHCPServer());
        sshManager.setKey(privateKey,null);
        sshManager.login(1000000);

        String powerConsumptionResult = bmc.bmcPowerCheck( sshManager,false, PWRCommand.SDR_TYPE);

        System.out.println(powerConsumptionResult);
        assertNotNull(powerConsumptionResult);
    }


    @Test
    public void powerUsageCheckForassetOfP3G6DELLTest() throws Exception {

        EntityResult result = StateServer.getInstance().asset(rackIdOfP3G6DELL, assetOfP3G6DELL,StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();

        BMC.BMCFade bmc = new BMC.BMCFade(asset.get(StateConstants.RACKID), asset.getName(),
                asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC), asset.get(StateConstants.HEALTHSTATUS),asset.get(StateConstants.SKU));
        SSHManager sshManager = new SSHManager("cloudmgr",bmc.getDHCPServer());
        sshManager.setKey(privateKey,null);
        sshManager.login(1000000);
        String powerConsumptionResult = bmc.bmcPowerCheck(sshManager,false, PWRCommand.SDR_TYPE);
        assertNotNull(powerConsumptionResult);
    }

    @Test
    public void powerUsageCheckForassetOfP1G6DELLTest() throws Exception {

        EntityResult result = StateServer.getInstance().asset(rackIdOfP1G6DEL, assetOfP1G6DELL,StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();

        BMC.BMCFade bmc = new BMC.BMCFade(asset.get(StateConstants.RACKID), asset.getName(),
                asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC), asset.get(StateConstants.HEALTHSTATUS),asset.get(StateConstants.SKU));
        SSHManager sshManager = new SSHManager("cloudmgr",bmc.getDHCPServer());
        sshManager.setKey(privateKey,null);
        sshManager.login(1000000);
        String powerConsumptionResult = bmc.bmcPowerCheck(sshManager,false, PWRCommand.SDR_TYPE);
        assertNotNull(powerConsumptionResult);
    }

    @Test
    public void powerUsageCheckForassetOFP3G6HPTest() throws Exception {

        EntityResult result = StateServer.getInstance().asset(rackIdOfP3G6HP, assetOFP3G6HP,StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();

        BMC.BMCFade bmc = new BMC.BMCFade(asset.get(StateConstants.RACKID), asset.getName(),
                asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC), asset.get(StateConstants.HEALTHSTATUS),asset.get(StateConstants.SKU));
        SSHManager sshManager = new SSHManager("cloudmgr",bmc.getDHCPServer());
        sshManager.setKey(privateKey,null);
        sshManager.login(1000000);
        String powerConsumptionResult = bmc.bmcPowerCheck(sshManager,false, PWRCommand.SDR_ENTITY);
        assertNotNull(powerConsumptionResult);
    }

    @Test
    public void powerUsageCheckForassetOfP1G6HPETest() throws Exception {

        EntityResult result = StateServer.getInstance().asset(rackIdOfP1G6HPE, assetOfP1G6HPE,StateServer.SOURCE.DEFAULT);
        Entity asset = result.getSingle();

        BMC.BMCFade bmc = new BMC.BMCFade(asset.get(StateConstants.RACKID), asset.getName(),
                asset.get(StateConstants.MANUFACTURER), asset.get(StateConstants.MAC),
                asset.get(StateConstants.ETHMAC), asset.get(StateConstants.HEALTHSTATUS),asset.get(StateConstants.SKU));
        SSHManager sshManager = new SSHManager("cloudmgr",bmc.getDHCPServer());
        sshManager.setKey(privateKey,null);
        sshManager.login(1000000);
        String powerConsumptionResult = bmc.bmcPowerCheck(sshManager,false,  PWRCommand.SDR_ENTITY);
        assertNotNull(powerConsumptionResult);
    }
}
