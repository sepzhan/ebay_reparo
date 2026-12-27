package com.ebay.cloud.reparo.test;

import java.net.URLEncoder;
import java.net.URLDecoder;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.ByteArrayEntity;
import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.v1.common.types.JobStatus;

public class NavigatorTest {
    private static final TestManager s_tm = TestManager.getInstance();

    @Test(timeout=20000)
    public void testApplicationServices() throws Exception {
        s_tm.addStatus("NavigatorTest: /applicationServices");
        String result = s_tm.netcall(s_tm.getURI() + "/applicationServices?output=json",
            null, OpType.GET);
        EntityResult r = getEntityResult(result);
        Assert.assertTrue("App services found", r.getTotalNum() >= 1);
        boolean found = false;
        for (Entity e : r.getResult()) {
            if (e.getName().equalsIgnoreCase(s_tm.getAppService()) ||
                s_tm.getAppService().equals(URLDecoder.decode(e.get(StateConstants.APPSERVICE_ID), "UTF-8"))) {
                found = true;
                ValidateUtil.validateApplicationService(e);
            }
        }
        Assert.assertTrue("AppService " + s_tm.getAppService() + " found", found);
        Assert.assertTrue("AppService is healthy", isServiceHealthy());
        s_tm.addStatus(" &rarr; DONE");
    }

    private boolean isServiceHealthy() throws Exception {
        s_tm.addStatus("... Verifying service health");
        String result = s_tm.netcall(s_tm.getURI() + "/applicationServices/health/" +
            URLEncoder.encode(s_tm.getAppService(), "UTF-8") + "?output=json", 
            null, OpType.GET);
        Entity e = getEntity(result);
        Entity health = e.getSingleChild("health");

        // Now verify that the service returned "healthy"
        Assert.assertTrue(e.getName().startsWith(s_tm.getAppService()));

        String msg = health.get(StateConstants.HEALTHSTATUS);
        if (!StringUtils.isEmpty(msg)) {
            s_tm.addStatus("... Health message: " + msg);
        }

        String healthy = health.get(StateConstants.HEALTHY);
        return ("true".equals(healthy));
    }


    @Test(timeout=9000)
    public void testServiceMetadata() throws Exception {
        s_tm.addStatus("NavigatorTest: /applicationServices/details/" + s_tm.getAppService());
        String result = s_tm.netcall(s_tm.getURI() + "/applicationServices/details/" +
            URLEncoder.encode(s_tm.getAppService(), "UTF-8") + "?output=json", 
            null, OpType.GET);
        EntityResult r = getEntityResult(result);
        Assert.assertTrue(r.getTotalNum() == 1);
        for (Entity e : r.getResult()) {
            ValidateUtil.validateApplicationService(e);
            Assert.assertTrue(e.getName().equals(s_tm.getAppService()));
        }
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=20000)
    public void testServiceHealth() throws Exception {
        s_tm.addStatus("NavigatorTest: /applicationServices/health/" + s_tm.getAppService());
        String result = s_tm.netcall(s_tm.getURI() + "/applicationServices/details/" +
            URLEncoder.encode(s_tm.getAppService(), "UTF-8") + "?output=json", 
            null, OpType.GET);
        EntityResult r = getEntityResult(result);
        Assert.assertTrue(r.getTotalNum() == 1);
        for (Entity e : r.getResult()) {
            Assert.assertTrue(e.getName().equals(s_tm.getAppService()));
        }
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=60000)
    public void testServiceInstances() throws Exception {
        s_tm.addStatus("NavigatorTest: /serviceInstances/" + s_tm.getAppService());
        String result = s_tm.netcall(s_tm.getURI() + "/serviceInstances/" +
            URLEncoder.encode(s_tm.getAppService(), "UTF-8") + "?output=json", 
            null, OpType.GET);
        EntityResult r = getEntityResult(result);
        Assert.assertTrue(r.getTotalNum() >= 1);
        Entity instance = null;
        boolean found = false;
        for (Entity e : r.getResult()) {
            found = true;
            instance = e;
            ValidateUtil.validateInstance(e);
        }
        Assert.assertTrue("Service instances found: " + r.getTotalNum(), found);

        s_tm.addStatus(" ... /serviceInstances/details/" + instance.getName());
        result = s_tm.netcall(s_tm.getURI() + "/serviceInstances/details/" +
            URLEncoder.encode(instance.getName(), "UTF-8") + "?output=json", 
            null, OpType.GET);
        r = getEntityResult(result);
        Assert.assertTrue(r.getTotalNum() == 1);
        for (Entity e : r.getResult()) {
            ValidateUtil.validateInstance(e);
            Assert.assertTrue(e.getName().equals(instance.getName()));
        }

        s_tm.addStatus(" ... /racks/" + instance.get(StateConstants.RACKID));
        result = s_tm.netcall(s_tm.getURI() + "/racks/" +
            URLEncoder.encode(instance.get(StateConstants.RACKID), "UTF-8") + "?output=json", 
            null, OpType.GET);
        r = getEntityResult(result);
        Assert.assertTrue(r.getTotalNum() == 1);

        s_tm.addStatus(" ... /assets/" + instance.get(StateConstants.RACKID));
        result = s_tm.netcall(s_tm.getURI() + "/assets/" +
            URLEncoder.encode(instance.get(StateConstants.RACKID), "UTF-8") + "?output=json", 
            null, OpType.GET);
        r = getEntityResult(result);
        Assert.assertTrue(r.getTotalNum() > 40);
        found = false;
        for (Entity e : r.getResult()) {
            ValidateUtil.validateAsset(e);
            if (e.getName().equals(instance.get(StateConstants.ASSETID))) {
                found = true;
            }
        }
        Assert.assertTrue("Asset found in rack: " + instance.get(StateConstants.ASSETID), found);

        s_tm.addStatus(" ... /assets/" + instance.get(StateConstants.RACKID) + "/" + 
            instance.get(StateConstants.ASSETID));
        result = s_tm.netcall(s_tm.getURI() + "/assets/" +
            URLEncoder.encode(instance.get(StateConstants.RACKID), "UTF-8") + "/" +
            URLEncoder.encode(instance.get(StateConstants.ASSETID), "UTF-8") + "?output=json", 
            null, OpType.GET);
        Entity asset = getEntity(result);
        ValidateUtil.validateAsset(asset);

        s_tm.addStatus(" &rarr; DONE");
    }

    private EntityResult getEntityResult(String result) throws Exception {
        Assert.assertTrue("Navigator response NOT received", result != null);
        EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class,
            result);
        Assert.assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        EntityResult r = response.getResult();
        Assert.assertTrue(r != null);
        return r;
    }

    private Entity getEntity(String result) throws Exception {
        Assert.assertTrue("Navigator response NOT received", result != null);
        EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class, result);
        if (response.getStatus().getStatusCode() != PaasStatus.OK) {
            s_tm.addStatus("... Verify service health error: " + response.getStatus().getMessage());
        }
        Assert.assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        EntityResult r = response.getResult();
        Assert.assertTrue(r != null);
        Assert.assertTrue(r.getTotalNum() == 1);
        Assert.assertTrue(r.getResult().get(0) != null);
        return r.getResult().get(0);
    }

}
