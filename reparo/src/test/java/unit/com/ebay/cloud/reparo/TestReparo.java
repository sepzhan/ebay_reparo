package unit.com.ebay.cloud.reparo;

import java.io.IOException;

import org.junit.Before;
import org.junit.Test;

import com.ebay.cloud.reparo.config.PaasContext;

import junit.framework.Assert;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;

public class TestReparo {
	
	public TestReparo() {
	}

	@Before
	public void init() throws Exception {
        PaasContextInit.init();
		return;
	}
	
	@Test
	public void testInitialization() throws IOException {

		Assert.assertFalse(false);
        Assert.assertEquals(PaasContext.getProperty("ctx.appname"), "reparo");
		return;
	}
}
