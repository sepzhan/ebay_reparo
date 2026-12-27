package unit.com.ebay.cloud.reparo.diagnostics;

import static org.mockito.Matchers.anyString;

import java.util.HashMap;
import java.util.Map;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;

import junit.framework.Assert;
import unit.com.ebay.cloud.reparo.config.PaasContextInit;
import unit.com.ebay.cloud.reparo.index.IndexManagerInit;

/***
 * The test is env dependent thus no critical assertion is used.
 * 
 * @author xiwhuang
 *
 */
public class GetActionURLTest {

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
	public void testGetAutorunURLFixC3Hypervisor() throws Exception {

		Map<String, Integer> ticketsinRackMap = new HashMap<String, Integer>();
		String faultaction = "FIXC3HYPERVISOR";
		String faultcode = "PING";
		String actions = "FIXC3HYPERVISOR";
		Entity e = new Entity("CMS", "Asset", "ASSET0123456");
		e.set(StateConstants.ASSETID, "ASSET0123456");

		StateServer service = StateServer.getInstance();
		Mockito.when(service.getAssetFQDN(anyString())).thenReturn("testmachine.phx.stratus.ebay.com");

		String url = DiagnosticsUtil.getAutorunURL(e, actions, faultcode, faultaction, ticketsinRackMap);

		Assert.assertEquals(
				"https://reparo.vip.ebay.com/reparo/remediate/fixC3Hypervisor/testmachine.phx.stratus.ebay.com?output=json&type=HypervisorDown",
				url);
	}

	@Test
	public void testGetAutorunURLFixC3Hypervisor2() throws Exception {

		Map<String, Integer> ticketsinRackMap = new HashMap<String, Integer>();
		String faultaction = "FIXC3HYPERVISOR";
		String faultcode = "DISKREADONLY";
		String actions = "FIXC3HYPERVISOR";
		Entity e = new Entity("CMS", "Asset", "ASSET0123456");
		e.set(StateConstants.ASSETID, "ASSET0123456");

		StateServer service = StateServer.getInstance();
		Mockito.when(service.getAssetFQDN(anyString())).thenReturn("testmachine.phx.stratus.ebay.com");

		String url = DiagnosticsUtil.getAutorunURL(e, actions, faultcode, faultaction, ticketsinRackMap);

		Assert.assertEquals(
				"https://reparo.vip.ebay.com/reparo/remediate/fixC3Hypervisor/testmachine.phx.stratus.ebay.com?output=json&type=HypervisorReadOnly",
				url);
	}
}
