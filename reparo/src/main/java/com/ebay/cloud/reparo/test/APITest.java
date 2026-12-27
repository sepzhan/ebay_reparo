package com.ebay.cloud.reparo.test;

import java.net.URLEncoder;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.ByteArrayEntity;
import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.util.NetworkUtil.OpType;
import com.ebay.cloud.v1.common.types.JobStatus;

public class APITest {
    private static final TestManager s_tm = TestManager.getInstance();

    @Test(timeout=9000)
    public void testJobsPaused() throws Exception {
        s_tm.addStatus("APITest: JobsManager paused");
        JobsManager jobsManager = JobsManager.getInstance();
        jobsManager.setPaused(true, "APITest");
        String result = s_tm.netcall(s_tm.getURI() + "/jobs?output=json", null, OpType.GET);
        jobsManager.setPaused(false, "APITest");
        Assert.assertTrue("API response NOT received", result != null);
        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        Assert.assertTrue(response.getStatus().getStatusCode() == PaasStatus.ERROR);
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=12000)
    public void testRecentJobs() throws Exception {
        s_tm.addStatus("APITest: /jobs (recent)");
        if (!PaasContext.isDev()) {
            String result = s_tm.netcall(s_tm.getURI() + "/jobs?output=json", null, OpType.GET);
            Assert.assertTrue("API response NOT received", result != null);

            JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
                result);
            Assert.assertTrue(response.getStatus().getMessage(),
                response.getStatus().getStatusCode() == PaasStatus.OK);
            JobsResult r = response.getResult();
            Assert.assertTrue(r != null);
            Assert.assertTrue("Recent Jobs found", r.getTotalNum() > 0);
        }
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=9000)
    public void testTypeahead() throws Exception {
        s_tm.addStatus("APITest: /search/typeahead/");
        String result = s_tm.netcall(s_tm.getURI() + "/search/typeahead/" +
            URLEncoder.encode("srp", "UTF-8") + "?output=json", null, OpType.GET);
        EntityResult r = APITest.getEntityResult(result);
        Assert.assertTrue("Typeahead returned successfully", r.getTotalNum() >= 0);
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=20000)
    public void testLogin() throws Exception {
        s_tm.addStatus("APITest: /login/" + s_tm.getGuest());
        String params = "password=" + s_tm.getGuestPassword();
        String result = s_tm.netcall(s_tm.getURI() + "/login/" +
            URLEncoder.encode(s_tm.getGuest(), "UTF-8"),
            new ByteArrayEntity(params.getBytes()), OpType.POST);
        Assert.assertTrue("API response NOT received", result != null);
        PaasResponse response = (PaasResponse) XStreamReader.fromJSON(PaasResponse.class,
            result);
        if (response.getStatus().getStatusCode() != PaasStatus.OK) {
            s_tm.addStatus("... login / error: " + response.getStatus().getMessage());
        }
        Assert.assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        final String iaftoken = response.getIAFToken();
        Assert.assertTrue(iaftoken != null);
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=9000)
    public void testGroups() throws Exception {
        s_tm.addStatus("APITest: /login/groups/" + s_tm.getUser());
        if (PaasContext.isProduction()) {
            String result = s_tm.netcall(s_tm.getURI() + "/login/groups/" +
                URLEncoder.encode(s_tm.getUser(), "UTF-8"), null, OpType.POST);
            Assert.assertTrue("API response NOT received", result != null);
            PaasResponse response = (PaasResponse) XStreamReader.fromJSON(PaasResponse.class,
                result);
            if (response.getStatus().getStatusCode() != PaasStatus.OK) {
                s_tm.addStatus("... login / error: " + response.getStatus().getMessage());
            }
            Assert.assertTrue(response.getStatus().getMessage(),
                response.getStatus().getStatusCode() == PaasStatus.OK);
            final String groups = response.getGroups();
            Assert.assertTrue(groups != null);
        }
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=9000)
    public void testIsadmin() throws Exception {
        s_tm.addStatus("APITest: /login/isadmin/" + s_tm.getUser());
        if (PaasContext.isProduction()) {
            String result = s_tm.netcall(s_tm.getURI() + "/login/isadmin/" +
                URLEncoder.encode(s_tm.getUser(), "UTF-8"), null, OpType.GET);
            Assert.assertTrue("API response NOT received", result != null);
            PaasResponse response = (PaasResponse) XStreamReader.fromJSON(PaasResponse.class,
                result);
            if (response.getStatus().getStatusCode() != PaasStatus.OK) {
                s_tm.addStatus("... isadmin / error: " + response.getStatus().getMessage());
            }
            Assert.assertTrue(response.getStatus().getMessage(),
                response.getStatus().getStatusCode() == PaasStatus.OK);
        }
        s_tm.addStatus(" &rarr; DONE");
    }

    @Test(timeout=9000)
    public void testIAF() throws Exception {
        s_tm.addStatus("APITest: IAF API call");
        String result = s_tm.iafcall(s_tm.getURI() + "/jobs?output=json", null, OpType.GET);
        Assert.assertTrue("API response NOT received", result != null);
        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        Assert.assertTrue(response.getStatus().getStatusCode() == PaasStatus.OK);
        s_tm.addStatus(" &rarr; DONE");
    }

    public static EntityResult getEntityResult(String result) throws Exception {
        Assert.assertTrue("API response NOT received", result != null);
        EntityResponse response = (EntityResponse) XStreamReader.fromJSON(EntityResponse.class,
            result);
        Assert.assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        EntityResult r = response.getResult();
        Assert.assertTrue(r != null);
        return r;
    }
}
