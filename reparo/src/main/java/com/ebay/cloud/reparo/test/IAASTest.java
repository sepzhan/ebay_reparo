package com.ebay.cloud.reparo.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.time.DurationFormatUtils;
import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.iaas.IaasFaults;
import com.ebay.cloud.reparo.iaas.FaultMap;
import com.ebay.cloud.reparo.jobs.JobUtil;

import com.ebay.cloud.reparo.stateserver.StateServer;

public class IAASTest {
    private static final IaasManager s_iaasManager = IaasManager.getInstance();
    private static final TestManager s_tm = TestManager.getInstance();

    @Test
    public void testJobs() throws Exception {
        s_tm.addStatus("IAASTest: Testing Jobs...");
        boolean done = false;
        int jobnum = 0;
        while (!done) {
            jobnum++;
            String jobid = PaasContext.getProperty("smoketest.IAASTest.job" + jobnum + ".id");
            if (StringUtils.isBlank(jobid)) {
                done = true;
                continue;
            }
            int statusCode = PaasContext.getIntProperty("smoketest.IAASTest.job" + jobnum + ".status", PaasStatus.OK);
            String faultStr = PaasContext.getProperty("smoketest.IAASTest.job" + jobnum + ".fault");
            s_tm.addStatus(" ... Lookup JobId " + jobid);
            PaasResponse r = new PaasResponse("iaasTest", jobid, null, null, null);
            String jobname = JobUtil.getJobName(jobid);
            s_iaasManager.getJobStatus(r, jobid, true);
            PaasStatus status = r.getStatus();
            FaultMap fmap = IaasFaults.find(status.getMessageCode());
            FaultReport.FAULT fault = FaultReport.FAULT.IAAS;
            if (fmap != null) {
                fault = fmap.getFault();
            }
            Assert.assertTrue("Job Status matches",
                statusCode == status.getStatusCode());
            if (statusCode != PaasStatus.OK) {
                Assert.assertTrue("Job Error fault found",
                    faultStr != null);
                Assert.assertTrue("Job Error fault matches",
                    fault.toString().equals(faultStr));
            }
        }
        s_tm.addStatus(" &rarr; DONE");
    }
}
