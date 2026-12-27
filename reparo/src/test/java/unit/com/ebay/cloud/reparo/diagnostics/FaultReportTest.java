package unit.com.ebay.cloud.reparo.diagnostics;

import static org.mockito.Matchers.anyString;

import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.diagnostics.FaultReport.REMEDIATION;
import com.ebay.cloud.reparo.nova.PhantomManager;
import com.ebay.cloud.reparo.nova.phantom.HypervisorData;
import com.ebay.cloud.reparo.nova.phantom.HypervisorProperties;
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
public class FaultReportTest {

	@Before
	public void init() throws Exception {
		PaasContextInit.init();
		IndexManagerInit.init();
		StateServer.setInstance(Mockito.mock(StateServer.class));
		PhantomManager.setInstance(Mockito.mock(PhantomManager.class));
	}

	EntityResult mockTicketResult = null;

	public void log(String fmt, Object... args) {
		System.out.printf(fmt, args);
	}


	@Test
	public void testDeduceActionC3HVdecommed() throws Exception  {
		
			Entity asset = new Entity("CMS", "Asset", "ASSET123456");
			asset.set(StateConstants.ASSETID, "ASSET123456");
			
			asset.set(StateConstants.ADMINSTATUS, "SACHECK");
			
			asset.set(StateConstants.UPDATED,"2016-10-13");
			asset.set(StateConstants.RESERVED_RESOURCE, "RR-OpenStratus");
			asset.set(StateConstants.HEALTHSTATUS, "Maintenance");

			
			Entity rack = new Entity("CMS", "Rack", "LVS01-xxx-xxx");
			rack.set(StateConstants.OWNER, "stratusrack");
			
			Entity server = new Entity("CMS","Server","a.b.c.d");
			server.set(StateConstants.COMPUTETYPE,  StateConstants.COMPUTETYPE_OPENSTRATUS);
			server.set(StateConstants.ASSETSTATUS, "decommed");
			FaultReport report = new FaultReport(rack,asset,server,0,false,false,false);
			REMEDIATION action = report.getAction();

			Assert.assertEquals(REMEDIATION.BOOTSTRAPASSET, action);
		
		
	}
	
	@Test
	public void testDeduceActionC3HVdecommed2() throws Exception {
			
		//mock phantom query result of hv disable status
		PhantomManager pm = PhantomManager.getInstance();
		HypervisorData hvdata = new HypervisorData();
		HypervisorProperties properties = new HypervisorProperties();
		properties.setDisabled(false); // not disabled
		hvdata.setProperties(properties);
		Mockito.when(pm.hypervisorInfo(anyString())).thenReturn(hvdata);

		Entity asset = new Entity("CMS", "Asset", "ASSET123456");
		asset.set(StateConstants.ASSETID, "ASSET123456");
		
		asset.set(StateConstants.ADMINSTATUS, "SACHECK");
		
		asset.set(StateConstants.UPDATED,"2016-10-13");
		asset.set(StateConstants.RESERVED_RESOURCE, "RR-OpenStratus");
		asset.set(StateConstants.HEALTHSTATUS, "Maintenance");

		
		Entity rack = new Entity("CMS", "Rack", "LVS01-xxx-xxx");
		rack.set(StateConstants.OWNER, "stratusrack");
		
		Entity server = new Entity("CMS","Server","a.b.c.d");
		server.set(StateConstants.COMPUTETYPE,  StateConstants.COMPUTETYPE_OPENSTRATUS);
		server.set(StateConstants.ASSETSTATUS, "decommed");
		FaultReport report = new FaultReport(rack,asset,server,0,false,false,false);
		report.setPingable(true);//changed here
		
		REMEDIATION action = report.getAction();

		Assert.assertEquals(REMEDIATION.BOOTSTRAPASSET, action);
	}
	
	@Test
	public void testDeduceActionC3HVdecommed3() throws Exception {
			
		//mock phantom query result of hv disable status
		PhantomManager pm = PhantomManager.getInstance();
		HypervisorData hvdata = new HypervisorData();
		HypervisorProperties properties = new HypervisorProperties();
		properties.setDisabled(true); //disabled
		hvdata.setProperties(properties);
		Mockito.when(pm.hypervisorInfo(anyString())).thenReturn(hvdata);

		Entity asset = new Entity("CMS", "Asset", "ASSET123456");
		asset.set(StateConstants.ASSETID, "ASSET123456");
		
		asset.set(StateConstants.ADMINSTATUS, "SACHECK");
		
		asset.set(StateConstants.UPDATED,"2016-10-13");
		asset.set(StateConstants.RESERVED_RESOURCE, "RR-OpenStratus");
		asset.set(StateConstants.HEALTHSTATUS, "Maintenance");

		Entity rack = new Entity("CMS", "Rack", "LVS01-xxx-xxx");
		rack.set(StateConstants.OWNER, "stratusrack");
		
		Entity server = new Entity("CMS","Server","a.b.c.d");
		server.set(StateConstants.COMPUTETYPE,  StateConstants.COMPUTETYPE_OPENSTRATUS);
		server.set(StateConstants.ASSETSTATUS, "decommed");
		FaultReport report = new FaultReport(rack,asset,server,0,false,false,false);
		report.setPingable(true);//changed here
		
		REMEDIATION action = report.getAction();

		Assert.assertEquals(REMEDIATION.BOOTSTRAPASSET, action);
	}

}
