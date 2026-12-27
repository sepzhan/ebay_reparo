package unit.com.ebay.cloud.reparo.api;

import static junit.framework.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.sun.jersey.api.client.UniformInterfaceException;
import com.sun.jersey.api.client.WebResource;
import com.sun.jersey.test.framework.AppDescriptor;
import com.sun.jersey.test.framework.JerseyTest;
import com.sun.jersey.test.framework.WebAppDescriptor;
import com.sun.jersey.test.framework.spi.container.grizzly2.web.GrizzlyWebTestContainerFactory;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;

/**
 * @author Tod Sambar
 */
public class CheckHealthTest extends JerseyTest {

    protected AppDescriptor configure() {
        this.setTestContainerFactory(new GrizzlyWebTestContainerFactory());
        return(new WebAppDescriptor.Builder("com.ebay.cloud.reparo.api").contextPath( "/" ).build());
    }

    @Before
    public void init() throws Exception {
        PaasContextInit.init();
    }
 
    @Test(expected = UniformInterfaceException.class)
    public void testHealth() throws Exception {
        PaasContext.setHealth(true, false, Health.OUTAGE_MANUAL, 
            "Manual outage test", "CheckHealthTest");
        WebResource webResource = resource();
        String result = webResource.path("/checkHealth").get(String.class);
        assertTrue("TrafficEnabled".equals(result));
    }

    // Expect 503 SERVER DOWN
    @Test(expected = UniformInterfaceException.class)
    public void testDown() throws Exception {
        PaasContext.setHealth(false, true, null, null, "CheckHealthTest");
        WebResource webResource = resource();
        String result = webResource.path("/checkHealth").get(String.class);
        assertTrue("TrafficDisabled".equals(result));
    }
}