package com.ebay.cloud.reparo.test;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.FastDateFormat;
import org.apache.http.entity.ByteArrayEntity;
import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;

public class SetupTest {
    private static final TestManager s_tm = TestManager.getInstance();
    private static final FastDateFormat vf = FastDateFormat.getInstance("yyyyMMdd");

    @Test(timeout=9000)
    public void setupCheckHealth() throws Exception {
        s_tm.addStatus("SetupTest: check health");
        String result = s_tm.netcall(s_tm.getURI() + "/checkHealth",
            null, OpType.GET);
        Assert.assertTrue("TrafficEnabled", "TrafficEnabled".equals(result));
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=9000)
    public void setupCheckStatus() throws Exception {
        s_tm.addStatus("SetupTest: check status");
        String result = s_tm.netcall(s_tm.getURI() + "/status",
            null, OpType.GET);
        Assert.assertTrue("API response NOT received", result != null);
        PaasResponse response = (PaasResponse)XStreamReader.fromJSON(PaasResponse.class,
            result);
        if (response.getStatus().getStatusCode() != PaasStatus.OK) {
            s_tm.addStatus("... Status response error: " + response.getStatus().getMessage());
        }
        Assert.assertTrue(response.getStatus().getStatusCode() == PaasStatus.OK);
        s_tm.addStatus(" &rarr; DONE");
    }
}
