package unit.com.ebay.cloud.reparo.diagnostics;

import static org.mockito.Matchers.anyString;

import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.Health;

import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import unit.com.ebay.cloud.reparo.index.IndexManagerInit;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;

import junit.framework.Assert;

/***
 * The test is env dependent thus no critical assertion is used.
 * 
 * @author xiwhuang
 *
 */
public class HealthTest {

	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		IndexManagerInit.init();
		StateServer.setInstance(Mockito.mock(StateServer.class));
	}

	EntityResult mockTicketResult = null;

	public void log(String fmt, Object... args) {
		System.out.printf(fmt, args);
	}

	@Test
	public void testHealthStatus() throws Exception {

		PaasContext.setProperty("diagnostics.health.errorCode.ignore", "11112 11113 11114");
		PaasContext.setProperty("diagnostics.health.description.ignore","Dead hypervisor remediation");
		FaultReport report = new FaultReport();
		Entity asset = new Entity("CMS", "Asset", "ASSET123456");
		asset.set(StateConstants.ASSETID, "ASSET123456");
		asset.set(StateConstants.HEALTH, 
		"{\"errorCode\":\"9999\",\"exceptionDesc\":\"Dead hypervisor remediation\",\"faultCode\":\"HARDWARE\",\"owner\":\"cloudmgr\"}");

		Entity server = new Entity("CMS","Server","a.b.c.d");

		Health health = new Health(asset, server, false);
		Assert.assertEquals(FaultReport.STATUS.OK, health.status(report));
	}
	
	@Test
	public void testHealthStatus2() throws Exception {

		PaasContext.setProperty("diagnostics.health.errorCode.ignore", "11112 11113 11114");
		PaasContext.setProperty("diagnostics.health.description.ignore","Dead hypervisor remediation");
		FaultReport report = new FaultReport();
		Entity asset = new Entity("CMS", "Asset", "ASSET123456");
		asset.set(StateConstants.ASSETID, "ASSET123456");
		asset.set(StateConstants.HEALTH, 
		"{\"errorCode\":\"11112\",\"exceptionDesc\":\"KafkaEvent:chx03c-2rxo.stratus.phx.ebay.com not reachable\"}");

		Entity server = new Entity("CMS","Server","a.b.c.d");

		Health health = new Health(asset, server, false);
		Assert.assertEquals(FaultReport.STATUS.OK, health.status(report));
	}
	
	@Test
	public void testHealthStatus3() throws Exception {

		PaasContext.setProperty("diagnostics.health.errorCode.ignore", "11112 11113 11114");
		PaasContext.setProperty("diagnostics.health.description.ignore","Dead hypervisor remediation");
		FaultReport report = new FaultReport();
		Entity asset = new Entity("CMS", "Asset", "ASSET123456");
		asset.set(StateConstants.ASSETID, "ASSET123456");
		asset.set(StateConstants.HEALTH, 
		"{\"errorCode\":\"9999\",\"exceptionDesc\":\"Fault Domain calculation failed\",\"faultCode\":\"HARDWARE\",\"owner\":\"cloudmgr\"}");

		Entity server = new Entity("CMS","Server","a.b.c.d");

		Health health = new Health(asset, server, false);
		Assert.assertNotSame(FaultReport.STATUS.OK, health.status(report));
	}

}
