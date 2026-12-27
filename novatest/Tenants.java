import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.lang.Thread.UncaughtExceptionHandler;

import org.jclouds.ContextBuilder;
import org.jclouds.compute.ComputeService;
import org.jclouds.compute.ComputeServiceContext;
import org.jclouds.compute.domain.ComputeMetadata;
import org.jclouds.openstack.nova.v2_0.domain.Address;
import org.jclouds.openstack.nova.v2_0.domain.Flavor;
import org.jclouds.openstack.nova.v2_0.features.FlavorApi;
import org.jclouds.openstack.nova.v2_0.features.ImageApi;
import org.jclouds.openstack.nova.v2_0.features.ServerApi;
import org.jclouds.openstack.nova.v2_0.domain.Image;
import org.jclouds.openstack.nova.v2_0.domain.Server;
import org.jclouds.openstack.nova.v2_0.NovaApi;
import org.jclouds.openstack.v2_0.domain.Resource;
import org.jclouds.openstack.v2_0.options.PaginationOptions;
import org.jclouds.logging.slf4j.config.SLF4JLoggingModule;

import com.google.common.collect.ImmutableSet;
import com.google.common.collect.FluentIterable;
import com.google.common.collect.Multimap;
import com.google.inject.Module;

public class Tenants {
    private NovaApi m_nova;
    private Set<String> m_zones;

    public static void main(String[] args) {
        Tenants novaTenants = new Tenants();
        novaTenants.init();
        novaTenants.listTenants("chd1b01c-3e37");
        novaTenants.close();
    }

    private void init() {
        Thread.setDefaultUncaughtExceptionHandler(new UncaughtExceptionHandler() {
            public void uncaughtException(Thread t, Throwable e) {
                if (m_nova != null) 
                    close();
                e.printStackTrace();
                System.exit(1);
            }
        });

        Iterable<Module> modules = ImmutableSet.<Module> of(
            new SLF4JLoggingModule());

        String provider = "openstack-nova";
        String identity = "admin:_STRATUS_IAAS"; // tenantName:userName
        String password = "Ebay#2012";

        m_nova = ContextBuilder.newBuilder(provider)
        .credentials(identity, password)
        .endpoint("https://openstratus.corp.ebay.com:5443/v2.0")
        .modules(modules)
        .buildApi(NovaApi.class);
        m_zones = m_nova.getConfiguredZones();
    }

    private void listTenants(String host) {
        for (String zone: m_zones) {
            System.out.println("Zone: " + zone);
            ServerApi serverApi = m_nova.getServerApiForZone(zone);
            StratusOptions options = new StratusOptions();
            options.addQueryParameter("all_tenants", "1");
            options.addQueryParameter("host", host);
            FluentIterable<? extends Server> servers = serverApi.listInDetail((PaginationOptions)options);
            if (servers != null) {
                for (Server s: servers) {
                	System.out.println();
                    System.out.println("Server name: " + s.getName());
                    System.out.println("Server host id: " + s.getHostId());
                    System.out.println("Server Access IPv4: " + s.getAccessIPv4());
                    System.out.println("Server Access IPv6: " + s.getAccessIPv6());
                    
                    int count = 0;
                    Multimap<String, Address> addresses = s.getAddresses();
                    Collection<Address> adds = addresses.values();
                    System.out.print("Server address: ");
                    for (Address add : adds) {
                    	System.out.print(add.getAddr());
                    	if (count < adds.size() - 1) {
                    		System.out.print(", ");
                    		count++;
                    	}
                    }
                    System.out.println();
                    System.out.println("Server disk config: " + s.getDiskConfig().get());
                    System.out.println("Server flavor: " + s.getFlavor().toString());
                    System.out.println("Server tenant id: " + s.getTenantId());
                    System.out.println("Server image: " + s.getImage());
                    System.out.println("Server key name: " + s.getKeyName());
                    System.out.println("Server updated: " + s.getUpdated());
                    System.out.println("Server user id: " + s.getUserId());
                    System.out.println("Server UUID: " + s.getUuid());
                    System.out.println("Server meta data: " + s.getMetadata().toString());
                    
                    FlavorApi flavorApi = m_nova.getFlavorApiForZone(zone);
                    Flavor f = flavorApi.get(s.getFlavor().getId());
                    System.out.println("Server RAM:  " + f.getRam() / 1024 + " GB");
                    System.out.println("Server Disk: " + f.getDisk() + " GB");
                    System.out.println("Server VCPUs: " + f.getVcpus());
                                        
                    System.out.println();
                }
            }
        }
        System.out.println("Tenant list done for " + host + "...");
    }

    private void listImages() {
        for (String zone: m_zones) {
            System.out.println("Zone: " + zone);
            ImageApi imageApi = m_nova.getImageApiForZone(zone);
            System.out.println("Calling listImages for " + zone + ":");
            FluentIterable<? extends Image> images = imageApi.listInDetail().concat();
            if (images != null) {
                for (Image image: images) {
                    System.out.println("\t" + image);
                }
            }
        }
    }
    private void close() {
        try {
            m_nova.close();
        } catch (Exception ioe) {
            System.out.println("Failure closing Nova: " + ioe.getMessage());
        }
    }
}
