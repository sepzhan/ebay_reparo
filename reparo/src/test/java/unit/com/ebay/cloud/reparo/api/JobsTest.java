package unit.com.ebay.cloud.reparo.api;

import static junit.framework.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.sun.jersey.api.client.WebResource;
import com.sun.jersey.test.framework.AppDescriptor;
import com.sun.jersey.test.framework.JerseyTest;
import com.sun.jersey.test.framework.WebAppDescriptor;
import com.sun.jersey.test.framework.spi.container.grizzly2.web.GrizzlyWebTestContainerFactory;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import unit.com.ebay.cloud.reparo.jobs.JobsManagerInit;

/**
 * @author Tod Sambar
 */
public class JobsTest extends JerseyTest {

    protected AppDescriptor configure() {
        this.setTestContainerFactory(new GrizzlyWebTestContainerFactory());
        return(new WebAppDescriptor.Builder("com.ebay.cloud.reparo.api").contextPath( "/" ).build());
    }

    private JobsManager jobsManager = null;

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        jobsManager = JobsManagerInit.init();
    }

    @Test
    public void testRecent() throws Exception {
        WebResource webResource = resource();
        String result = webResource.path("/jobs")
            .queryParam("output", "json")
            .get(String.class);

        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        JobsResult r = response.getResult();
        assertTrue(r != null);
        assertTrue(r.getTotalNum() >= 0);
    }

    @Test
    public void testRecentBadSkip() throws Exception {
        WebResource webResource = resource();
        String result = webResource.path("/jobs")
            .queryParam("output", "json")
            .queryParam("skip", "-1")
            .get(String.class);

        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.BADREQUEST);
    }

    @Test
    public void testRecentBadLimit() throws Exception {
        WebResource webResource = resource();
        String result = webResource.path("/jobs")
            .queryParam("output", "json")
            .queryParam("limit", Integer.toString(PaasContext.getIntProperty("job.limit.max",200)+1))
            .get(String.class);

        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.BADREQUEST);
    }

    @Test
    public void testJobs() throws Exception {
        WebResource webResource = resource();
        String result = webResource.path("/jobs/%2fsrp%2fbar")
            .queryParam("output", "json")
            .queryParam("statusLevel", "JOB_SUMMARY")
            .queryParam("skip", "0")
            .queryParam("limit", "1")
            .get(String.class);

        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        JobsResult r = response.getResult();
        assertTrue(r != null);
        assertTrue(r.getTotalNum() >= 0);
    }

    @Test
    public void testJobsBadSkip() throws Exception {
        WebResource webResource = resource();
        String result = webResource.path("/jobs/%2fsrp%2fbar")
            .queryParam("output", "json")
            .queryParam("statusLevel", "JOB_SUMMARY")
            .queryParam("skip", "-1")
            .queryParam("limit", "1")
            .get(String.class);

        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.BADREQUEST);
    }

    @Test
    public void testJobsBadLimit() throws Exception {
        WebResource webResource = resource();
        String result = webResource.path("/jobs/%2fsrp%2fbar")
            .queryParam("output", "json")
            .queryParam("statusLevel", "JOB_SUMMARY")
            .queryParam("skip", "0")
            .queryParam("limit", Integer.toString(PaasContext.getIntProperty("job.limit.max",200)+1))
            .get(String.class);

        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.BADREQUEST);
    }

    @Test
    public void testInvalidJob() throws Exception {
        String result = resource().path("/jobs/details/123456")
            .queryParam("output", "json")
            .get(String.class);
        JobsResponse response = (JobsResponse)XStreamReader.fromJSON(JobsResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.BADREQUEST);
    }
}
