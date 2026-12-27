package com.ebay.cloud.reparo.test;

import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.ByteArrayEntity;
import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.ipmi.DHCPSPCIntegrationService;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class DHCPTest {
    private static final TestManager s_tm = TestManager.getInstance();

    @Test(timeout=60000)
    public void testAssetDHCP() throws Exception {
        final String rackid = PaasContext.getProperty("smoketest.dhcp.rackid");
        final String assetid = PaasContext.getProperty("smoketest.dhcp.assetid");
        s_tm.addStatus("DHCPTest: Asset DHCP " + rackid + "/" + assetid);
        Assert.assertTrue("ASSET and RACK configured", rackid != null && assetid != null);
        Assert.assertTrue("DHCP Override (running in Qate)", !StringUtils.isBlank(PaasContext.getProperty("dhcp.override.uri")));
        StateServer stateserver = StateServer.getInstance();
        EntityResult result = stateserver.asset(null, assetid, StateServer.SOURCE.DEFAULT);
        Assert.assertTrue("ASSET found", result != null && result.getTotalNum() == 1);
        Entity asset = result.getSingle();
        BMC bmc = new BMC(rackid, assetid,
            asset.get(StateConstants.MANUFACTURER),
            asset.get(StateConstants.MAC),
            asset.get(StateConstants.ETHMAC),
            null, null, null);
        final String lomip = bmc.getLOMIP();
        final String lomfqdn = bmc.getLOMFQDN();
        s_tm.addStatus(" ASSET LOM IP/FQDN " + lomip + " / " + lomfqdn);
        Assert.assertTrue("ASSET LOM IP/FQDN exist", 
            (!StringUtils.isBlank(lomfqdn) && !StringUtils.isBlank(lomip)));
//        boolean macExists = bmc.existsDHCP();
        boolean macExists = DHCPSPCIntegrationService.getInstance().exist(bmc, bmc.getMAC());
		if (!macExists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			macExists = bmc.existsDHCP();
		}
//        boolean fqdnExists = bmc.existsDHCP(lomfqdn);
		boolean fqdnExists = DHCPSPCIntegrationService.getInstance().exist(bmc, bmc.getLOMFQDN());
		if (!fqdnExists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			fqdnExists = bmc.existsDHCP();
		}
        s_tm.addStatus(" ASSET LOM MAC EXISTS " + bmc.getMAC() + " / " + macExists);
        s_tm.addStatus(" ASSET LOM FQDN EXISTS " + lomfqdn +  " / " + fqdnExists);
        Assert.assertTrue("ASSET LOM MAC/FQDN DHCP exists", macExists && fqdnExists);

        // Remove the DHCP entry
//        boolean status = bmc.removeDHCP(lomfqdn);
        boolean status = DHCPSPCIntegrationService.getInstance().deleteReservation(null, bmc, bmc.getLOMIP());
        if (!status) {
        		LOG.ERROR(this, "DHCP delete failed and try the DHCP coomand to try.");
        		status = bmc.removeDHCP(lomfqdn);
		}
        s_tm.addStatus(" ASSET LOM DHCP Remove " + status);
        Assert.assertTrue("ASSET LOM DHCP Remove", status);
        Thread.sleep(5 * 1000);

        // Verify the DHCP gone
//        macExists = bmc.existsDHCP();
        macExists = DHCPSPCIntegrationService.getInstance().exist(bmc, bmc.getMAC());
		if (!macExists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			macExists = bmc.existsDHCP();
		}
//        fqdnExists = bmc.existsDHCP(lomfqdn);
		fqdnExists = DHCPSPCIntegrationService.getInstance().exist(bmc, bmc.getLOMFQDN());
		if (!fqdnExists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			fqdnExists = bmc.existsDHCP();
		}
        s_tm.addStatus(" ASSET LOM MAC/FQDN EXIST " + macExists + " / " + fqdnExists);
        Assert.assertTrue("ASSET LOM MAC/FQDN DHCP removed", !macExists && !fqdnExists);

        // Remove the DHCP a second time, should not error
//        status = bmc.removeDHCP(lomfqdn);
        status = DHCPSPCIntegrationService.getInstance().deleteReservation(null, bmc, bmc.getLOMIP());
        if (!status) {
        		LOG.ERROR(this, "DHCP delete failed and try the DHCP coomand to try.");
        		status = bmc.removeDHCP(lomfqdn);
        }
        s_tm.addStatus(" ASSET LOM DHCP double-remove " + status);
        Assert.assertTrue("ASSET LOM DHCP double-removed", status);

        // Add the DHCP entry
//        boolean addDHCP = bmc.createDHCP(lomfqdn);
        Map<String, String> attributes = new HashMap<String, String>();
		attributes.put("ip", bmc.getLOMIP());
		attributes.put("mac", bmc.getMAC());
		attributes.put("hostname", bmc.getLOMFQDN());
		boolean addDHCP = DHCPSPCIntegrationService.getInstance().createReservation(null, bmc, attributes, null);
		if (!addDHCP) {
			LOG.ERROR(this, "DHCP delete failed and try the DHCP command.");
			addDHCP = bmc.createDHCP(lomfqdn);
		}
        s_tm.addStatus(" ASSET LOM CREATED " + addDHCP);
        Assert.assertTrue("ASSET LOM MAC/FQDN DHCP created", addDHCP);
        Thread.sleep(5 * 1000);

        // Verify the DHCP entry
//        macExists = bmc.existsDHCP();
        macExists = DHCPSPCIntegrationService.getInstance().exist(bmc, bmc.getMAC());
		if (!macExists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			macExists = bmc.existsDHCP();
		}
//        fqdnExists = bmc.existsDHCP(lomfqdn);
        fqdnExists = DHCPSPCIntegrationService.getInstance().exist(bmc, bmc.getLOMFQDN());
		if (!fqdnExists) {
			LOG.ERROR(this, "DHCP exists failed and try the DHCP command.");
			fqdnExists = bmc.existsDHCP();
		}
        s_tm.addStatus(" ASSET LOM MAC/FQDN EXIST " + macExists + " / " + fqdnExists);
        Assert.assertTrue("ASSET LOM MAC/FQDN DHCP removed", macExists && fqdnExists);

        // Add the DHCP entry a second time, should not fail
        addDHCP = bmc.createDHCP(lomfqdn);
        s_tm.addStatus(" ASSET LOM DOUBLE-CREATED " + addDHCP);
        Assert.assertTrue("ASSET LOM MAC/FQDN DHCP double-created", addDHCP);

        s_tm.addStatus(" &rarr; DONE");
    }
}
