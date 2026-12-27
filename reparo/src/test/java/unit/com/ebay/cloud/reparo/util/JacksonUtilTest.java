package unit.com.ebay.cloud.reparo.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.Map;

import org.apache.commons.lang.StringUtils;
import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.JobId;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class JacksonUtilTest {
    @Before
    public void initTest() throws Exception {
        PaasContextInit.init();
    }

    @Test
    public void serializeObjectToStringTest(){
        JobStatus status = new JobStatus();
        JobId jobid = new JobId();
        jobid.setId("test-job-id");
        status.setJobId(jobid);
        status.setAction("test Action");
        status.setJobInput("{\"testInput\":\"testValue\"}");

        String statusJson = JacksonUtil.toJSon(status);
        assertNotNull(statusJson);
    }

    @Test
    public void deserializeObjectFromStringTest(){
        JobStatus status = new JobStatus();
        JobId jobid = new JobId();
        jobid.setId("test-job-id");
        status.setJobId(jobid);
        status.setAction("test Action");
        status.setJobInput("{\"testInput\":\"testValue\"}");
        status.setResult("{\"testResult\":\"testResultValue\"}");

        String statusJson = JacksonUtil.toJSon(status);

        JsonNode node = JacksonUtil.readValue(statusJson,JsonNode.class);
        String result  = node.get("result").asText();
        assertNotNull(result);
        assertTrue(StringUtils.isNotBlank(result));

    }

    //test case is the LocalSchedulerMonitoring.getInstanceJobMetrics
    @Test
    public void JobDistributionByNameTest() throws IOException {
        String jobDistributionByname = "{" +
                "\"WorkFlowJob\": 1," +
                "\"WorkflowSharkJob\": 1," +
                "\"RegisterAssetJob\": 1" +
                "}";
        JsonNode node = new ObjectMapper().readTree(jobDistributionByname);
        Map<String, Integer> intanceJobsDistributionByName = JacksonUtil.convertValue(node, Map.class);
        assertNotNull(intanceJobsDistributionByName);
        assertTrue(intanceJobsDistributionByName.size()>0);
        Integer expect = 1;
        assertEquals(expect,intanceJobsDistributionByName.get("WorkFlowJob"));
    }
}
