package unit.com.ebay.cloud.reparo.api;

import static junit.framework.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.data.XStreamReader;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.sun.jersey.api.client.UniformInterfaceException;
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
public class StatusTest extends JerseyTest {

    protected AppDescriptor configure() {
        this.setTestContainerFactory(new GrizzlyWebTestContainerFactory());
        return(new WebAppDescriptor.Builder("com.ebay.cloud.reparo.api").contextPath( "/" ).build());
    }

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
        JobsManagerInit.init();
    }
 
    @Test
    public void testStatus() throws Exception {
        PaasContext.setHealth(true, false, Health.OUTAGE_MANUAL, 
            "Manual outage test", "StatusTest");
        WebResource webResource = resource();
        String result = webResource.path("/status").get(String.class);
        PaasResponse response = (PaasResponse)XStreamReader.fromJSON(PaasResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
    }

    public void testJobReport() throws Exception {
        PaasContext.setHealth(false, false, null, null, "StatusTest");
        WebResource webResource = resource();
        String result = webResource.path("/status/jobreport").get(String.class);
        EntityResponse response = (EntityResponse)XStreamReader.fromJSON(EntityResponse.class,
            result);
        assertTrue(response.getStatus().getMessage(),
            response.getStatus().getStatusCode() == PaasStatus.OK);
        EntityResult r = response.getResult();
        assertTrue(r != null);
        assertTrue(r.getTotalNum() == 1);
    }

    @Test(expected = UniformInterfaceException.class)
    public void testUserNotFound() {
        WebResource webResource = resource();
        String result = webResource.path("/foobar").get(String.class);
    }
}
