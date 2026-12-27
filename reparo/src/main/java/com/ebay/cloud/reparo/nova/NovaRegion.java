package com.ebay.cloud.reparo.nova;

import java.util.Calendar;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.commons.lang.StringUtils;
import org.jclouds.ContextBuilder;
import org.jclouds.logging.log4j.config.Log4JLoggingModule;
import org.jclouds.openstack.neutron.v2.NeutronApi;
import org.jclouds.openstack.nova.v2_0.NovaApi;

import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.LogStackTraceUtil;
import com.google.common.collect.ImmutableSet;
import com.google.inject.Module;

public class NovaRegion {
    private final String m_region;
    // remove 'final' decorate in order to re-assign value in construct
    private String m_endpoint;
    private String user;
    private String password;
    private String tenant;

    private long m_novaAuth = 0;
    private long m_neutronAuth = 0;
	private NovaApi m_nova = null;
	private NeutronApi m_neutron = null;
	private Set<String> m_zones = null;
	
	public NovaRegion(final String region) {
		m_region = region.toLowerCase();
        m_endpoint = PaasContext.getProperty("nova." + m_region + ".uri");
        user = PaasContext.getProperty("nova.auth.username", "_STRATUS_IAAS");
        password = PaasContext.getProperty("nova.auth.password", "eB@y#2016");
        tenant = PaasContext.getProperty("nova.auth.tenantname", "_STRATUS_IAAS");
	}
	
	public NovaRegion(final String region, final String endpoint) {
		this(region);
		if(StringUtils.isNotBlank(endpoint)){
			m_endpoint = endpoint;
		}
    }

    public String getName() {
        return m_region;
    }

    public Set<String> getZones() {
        if (m_zones != null) {
            return m_zones;
        }

        final NovaApi nova = getNovaApi();
        if (nova == null) {
            return null;
        }

        Future<Set<String>> future = null;
        final ExecutorService executor = PaasContext.newFixedThreadPool(1, 10000);
        try {
            future = executor.submit(new Callable<Set<String>>() {
                public Set<String> call() throws Exception {
                    return nova.getConfiguredZones();
                }
            });
            m_zones = future.get(PaasContext.getIntProperty("nova.zones.timeout", 25),
                TimeUnit.SECONDS);
        } catch (Exception e) {
            LOG.ERROR(this, "Failed retrieving Nova zones [" + 
                m_region + "] Error: " +
                (e.getCause() != null ? e.getCause().getMessage() : e.toString()));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }
        return m_zones;
    }

    public NovaApi getNovaApi() {
        Authenticate.ensureKeystoneTokenGenerationEnabled();
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        if (m_nova != null && 
            m_novaAuth + PaasContext.getIntProperty("nova.auth.timeout", 3600) >= now) {
            return m_nova;
        }
 
		final String identity = tenant + ":" + user;
        Future<NovaApi> future = null;
        final ExecutorService executor = PaasContext.newFixedThreadPool(1, 5000);
        try {
            future = executor.submit(new Callable<NovaApi>() {
                
                public NovaApi call() throws Exception {
                    return ContextBuilder.newBuilder("openstack-nova")
                        .credentials(identity, NovaRegion.this.password)
                        .endpoint(NovaRegion.this.m_endpoint)
                        .modules(ImmutableSet.<Module> of(new Log4JLoggingModule()))
                        .buildApi(NovaApi.class);
                }
            });
            
            NovaApi nova = future.get(PaasContext.getIntProperty("nova.login.timeout", 8), 
                TimeUnit.SECONDS);
            
            if (nova != null) {
                LOG.INFO(this, "Generated Nova auth token [" + 
                    m_region + "]: " + identity);
                m_nova = nova;
                m_zones = null;
                m_novaAuth = now;
                return nova;
            } else {
                LOG.ERROR(this, "Failed generating Nova Auth Token [" + 
                    m_region + "]: " + identity +
                    ((m_nova != null) ? " [using old token]" : " [no old token]"));
            }
        } catch (TimeoutException ex) {
            LOG.ERROR(this, "Timeout generating Nova Auth Token [" + 
                m_region + "]: " + identity +
                ((m_nova != null) ? " [using old token]" : " [no old token]"));
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed generating Nova Auth Token [" + 
                m_region + "]: " + identity +
                ((m_nova != null) ? " [using old token]" : " [no old token]"));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return m_nova;
    }
    
    
    
    public NeutronApi getNeutronApi() {
        Authenticate.ensureKeystoneTokenGenerationEnabled();
        Calendar c = Calendar.getInstance();
        long now = c.getTime().getTime() / 1000;
        if (m_neutron != null && 
                m_neutronAuth + PaasContext.getIntProperty("nova.auth.timeout", 3600) >= now) {
            return m_neutron;
        }
 
		final String identity = tenant + ":" + user;
        Future<NeutronApi> future = null;
        final ExecutorService executor = PaasContext.newFixedThreadPool(1, 5000);
        try {
            future = executor.submit(new Callable<NeutronApi>() {
                
                public NeutronApi call() throws Exception {
                    return ContextBuilder.newBuilder("openstack-neutron")
                        .credentials(identity, NovaRegion.this.password)
                        .endpoint(NovaRegion.this.m_endpoint)
                        .modules(ImmutableSet.<Module> of(new Log4JLoggingModule()))
                        .buildApi(NeutronApi.class);
                }
            });
            
            NeutronApi neutron = future.get(PaasContext.getIntProperty("nova.login.timeout", 8), 
                TimeUnit.SECONDS);
            
            
            if (neutron != null) {
                LOG.INFO(this, "Generated Neutron auth token [" + 
                    m_region + "]: " + identity);
                m_neutron = neutron;
                m_zones = null;
                m_neutronAuth = now;
                return neutron;
            } else {
                LOG.ERROR(this, "Failed generating Neutron Auth Token [" + 
                    m_region + "]: " + identity +
                    ((m_neutron != null) ? " [using old token]" : " [no old token]"));
            }
        } catch (TimeoutException ex) {
            LOG.ERROR(this, "Timeout generating Neutron Auth Token [" + 
                m_region + "]: " + identity +
                ((m_neutron != null) ? " [using old token]" : " [no old token]"));
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failed generating Neutron Auth Token [" + 
                m_region + "]: " + identity +
                ((m_neutron != null) ? " [using old token]" : " [no old token]"));
        } finally {
            if (future != null && !future.isDone()) {
                future.cancel(true);
            }
            executor.shutdownNow();
        }

        return m_neutron;
    }
}
