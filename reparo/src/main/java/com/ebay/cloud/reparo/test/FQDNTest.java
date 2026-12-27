package com.ebay.cloud.reparo.test;

import java.util.Set;

import org.junit.Assert;
import org.junit.Test;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.fqdn.FQDNManager;

public class FQDNTest {
	 private static final TestManager s_tm = TestManager.getInstance();
	 
	@Test
	 public void testFqdn() throws Exception {
		 final String hostname = PaasContext.getProperty("smoketest.fqdn.hostname", "reparotest");
		 final String domainname = PaasContext.getProperty("smoketest.fqdn.domainname", "stratus.ebay.com");
		 final String user = PaasContext.getProperty("smoketest.fqdn.user", "reparotest");
		 String fqdn = hostname + domainname;
		 s_tm.addStatus("FQDNTest: Hostname - " + hostname + " : domainname - " + domainname);
		 Assert.assertTrue("Hosname and domainname not null", hostname != null && domainname != null);
		 FQDNManager service = FQDNManager.getInstance();
		 //get fqdn
		 boolean fqdnExists = service.fqdnExists(fqdn);
		 Assert.assertTrue("fqdn not exists in DB", fqdnExists);
		 s_tm.addStatus("getFQDN before adding, found in DB - "+!fqdnExists);
		 
		 //generate customhost fqdn
		 String newfqdn = service.generateFQDN(hostname, domainname, user, false);
		 Assert.assertTrue("fqdn not null"+newfqdn, newfqdn!=null);
		 s_tm.addStatus("Newly generated FQDN - "+newfqdn);
		 
		 //get fqdn
		 boolean fqdnAdded = service.fqdnExists(newfqdn);
		 Assert.assertTrue("fqdn exists in DB", !fqdnAdded);
		 s_tm.addStatus("getFQDN after adding, found in DB - "+!fqdnAdded);
		 
		 //delete fqdn
		 boolean deleteFqdn = service.deleteFqdn(newfqdn, null, "_reparo");
		 Assert.assertTrue("fqdn deleted ", deleteFqdn);
		 s_tm.addStatus("FQDN deleted successfully - "+deleteFqdn);
		 
		//get fqdn
		 boolean fqdnDeleted = service.fqdnExists(newfqdn);
		 Assert.assertTrue("fqdn deleted in DB", fqdnDeleted);
		 s_tm.addStatus("getFQDN after Deletion, found in DB - "+!fqdnDeleted);
	}
	 
	 @Test
	 public void testValidDomainname() throws Exception {
		 Set<String> validDomains = FQDNManager.getInstance().loadDnsDomain(false);
		 Assert.assertTrue("validdomains is not null", !validDomains.isEmpty());
		 s_tm.addStatus("DNS valid Domainnames size - "+validDomains.size());
	}	 
}
