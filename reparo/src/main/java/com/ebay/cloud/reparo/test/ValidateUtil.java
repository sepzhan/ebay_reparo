package com.ebay.cloud.reparo.test;

import java.net.URLEncoder;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.junit.Assert;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.stateserver.StateConstants;

public class ValidateUtil {

    private static final TestManager s_tm = TestManager.getInstance();

    public static void validateAsset(Entity e) throws Exception {
        Assert.assertTrue("Asset " + e.getName() + " has manufacturer", !StringUtils.isBlank(e.get(StateConstants.MANUFACTURER)));
        Assert.assertTrue("Asset " + e.getName() + " has serial", !StringUtils.isBlank(e.get(StateConstants.SERIAL)));
    }

    public static void validateApplicationService(Entity e) throws Exception {
        Assert.assertTrue("App Service " + e.getName() + " has architecture", !StringUtils.isBlank(e.get(StateConstants.ARCHITECTURE)));
        Assert.assertTrue("App Service " + e.getName() + " has nugget", !StringUtils.isBlank(e.get(StateConstants.NUGGET)));
        Assert.assertTrue("App Service " + e.getName() + " has classOfService", !StringUtils.isBlank(e.get(StateConstants.CLASS_OF_SERVICE)));
        Assert.assertTrue("App Service " + e.getName() + " has size", !StringUtils.isBlank(e.get(StateConstants.SIZE)));
    }

    public static void validateInstance(Entity e) throws Exception {
        Assert.assertTrue("Instance " + e.getName() + " has assetStatus", !StringUtils.isBlank(e.get(StateConstants.ASSET_STATUS)));
        Assert.assertTrue("Instance " + e.getName() + " has datacenter", !StringUtils.isBlank(e.get(StateConstants.DATACENTER)));
        Assert.assertTrue("Instance " + e.getName() + " has fqdn", !StringUtils.isBlank(e.get(StateConstants.FQDN)));
        Assert.assertTrue("Instance " + e.getName() + " has ip", !StringUtils.isBlank(e.get(StateConstants.IP)));
        Assert.assertTrue("Instance " + e.getName() + " has odbMoName", !StringUtils.isBlank(e.get(StateConstants.ODB_ID)));
        Assert.assertTrue("Instance " + e.getName() + " has adminStatus", !StringUtils.isBlank(e.get(StateConstants.ADMIN_STATUS)));
        Assert.assertTrue("Instance " + e.getName() + " has ASSETID", !StringUtils.isBlank(e.get(StateConstants.ASSETID)));
    }
}
