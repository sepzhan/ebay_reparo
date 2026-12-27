package com.ebay.cloud.reparo.fqdn;

import com.ebay.cloud.reparo.util.LOG;

public class FQDNUtil {
	public static void loadDnsDomainnames() {
        try {
            FQDNManager.getInstance().loadDnsDomain(true);
            LOG.DEBUG(FQDNManager.class, "DNS Domainnames information reloaded.");
        } catch (Exception e) {
            LOG.ERROR(FQDNManager.class, e, "Failure loading DNS Domainnames");
        }
    }
}
