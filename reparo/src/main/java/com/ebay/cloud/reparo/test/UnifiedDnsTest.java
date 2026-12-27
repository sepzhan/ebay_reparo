package com.ebay.cloud.reparo.test;


import junit.framework.Assert;
import org.junit.Before;
import org.junit.Test;
import com.ebay.cloud.reparo.dns.ARecord;
import com.ebay.cloud.reparo.dns.DnsClient;
import com.ebay.cloud.reparo.iaas.IaasManager;
import com.ebay.cloud.reparo.util.LOG;

public class UnifiedDnsTest {


	private static final String HOSTPART  = "testhostname";
	private static final String ZONEPART = "stratus.phx.ebay.com";
	private static final String SAMPLE_HOST = HOSTPART+"."+ZONEPART;
	private static final String SAMPLE_IP_ADDRESS = "1.1.1.1";
	private static final DnsClient dnsClient = DnsClient.getInstance();
	private static final TestManager s_tm = TestManager.getInstance();


	/**
	 * Testing end to end Dns, 
	 */
	@Test
	public void testDns() throws Exception {
		s_tm.addStatus("DnsTest: Testing Jobs...");
		if(dnsClient.removeDns(SAMPLE_HOST,SAMPLE_IP_ADDRESS)){
			s_tm.addStatus("Removing test record from previous run of the test");
			LOG.ERROR(this, "Removing test sample from previous run of the test");
		}
		s_tm.addStatus("Step 0: Checking if this a unique fdqn");
		Assert.assertTrue(dnsClient.isFQDNUniqueInDNS(SAMPLE_HOST, ZONEPART));
		s_tm.addStatus("Step 1: Remove record if already exists ");
		Assert.assertFalse(dnsClient.removeDns(SAMPLE_HOST,SAMPLE_IP_ADDRESS));
		s_tm.addStatus("Step 2: Update DNS");	
		Assert.assertTrue(dnsClient.updateForwardDnsRecord(SAMPLE_HOST,SAMPLE_IP_ADDRESS) == DnsClient.UpdateARecStatus.SUCCESS);
		s_tm.addStatus("Step 3: Verifying update by Get DNS");
		/*ARecord ar = new ARecord();
		String[] ipaddr = new String[1];
		ipaddr[0]=SAMPLE_IP_ADDRESS;
		ar.setIpAddresses(ipaddr);
		ar.setRecordName(HOSTPART);
		ar.setResourceType("A");	
		ar.setZoneName(ZONEPART);*/

		Assert.assertNotNull(dnsClient.getForwardDnsRecord(SAMPLE_HOST));
		s_tm.addStatus("Step 4: Clean up by remove DNS");
		Assert.assertTrue(dnsClient.removeDns(SAMPLE_HOST,SAMPLE_IP_ADDRESS));
		s_tm.addStatus("Step 5: Verifying removal by Get DNS");
		Assert.assertEquals(dnsClient.getForwardDnsRecord(SAMPLE_HOST), null);
		s_tm.addStatus(" &rarr; DONE");
	}

}
