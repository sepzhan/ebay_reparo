package com.ebay.cloud.reparo.ironic;

import java.io.Closeable;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.ws.rs.core.MediaType;
import javax.xml.bind.annotation.XmlElement;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.jaxrs.JacksonJaxbJsonProvider;
import org.jclouds.Constants;
import org.jclouds.http.config.SSLModule;
import org.jclouds.openstack.keystone.v2_0.AuthenticationApi;
import org.jclouds.openstack.keystone.v2_0.KeystoneApi;
import org.jclouds.openstack.keystone.v2_0.domain.Access;
import org.jclouds.openstack.keystone.v2_0.domain.Endpoint;
import org.jclouds.openstack.keystone.v2_0.domain.PasswordCredentials;
import org.jclouds.openstack.keystone.v2_0.domain.Service;
import org.jclouds.openstack.keystone.v2_0.domain.Tenant;
import org.jclouds.openstack.neutron.v2.NeutronApi;
import org.jclouds.openstack.neutron.v2.domain.AllocationPool;
import org.jclouds.openstack.neutron.v2.domain.Network;
import org.jclouds.openstack.neutron.v2.domain.Network.CreateNetwork;
import org.jclouds.openstack.neutron.v2.domain.NetworkType;
import org.jclouds.openstack.neutron.v2.domain.Subnet;
import org.jclouds.openstack.neutron.v2.domain.Subnet.CreateSubnet;
import org.jclouds.openstack.neutron.v2.features.NetworkApi;
import org.jclouds.openstack.neutron.v2.features.SubnetApi;
import org.jclouds.openstack.nova.v2_0.NovaApi;
import org.jclouds.openstack.v2_0.domain.Resource;
import org.jclouds.openstack.v2_0.options.PaginationOptions;

import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.ironic.IronicObjects.Node;
import com.ebay.cloud.reparo.ironic.IronicObjects.Port;
import com.ebay.cloud.reparo.ironic.NeutronObjects.HostBinding;
import com.ebay.cloud.reparo.ironic.NeutronObjects.HostBindings;
import com.ebay.cloud.reparo.ironic.NeutronObjects.PhysicalNetwork;
import com.ebay.cloud.reparo.ironic.NeutronObjects.PhysicalNetworks;
import com.ebay.cloud.reparo.ironic.NeutronObjects.Segment;
import com.ebay.cloud.reparo.ironic.NeutronObjects.SegmentBinding;
import com.ebay.cloud.reparo.ironic.NeutronObjects.Segments;
import com.ebay.cloud.reparo.ironic.RasClient.IpBlock;
import com.ebay.cloud.reparo.jclouds.C3ContextBuilder;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.network.NetworkManager;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.LogStackTraceUtil;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.collect.FluentIterable;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.ImmutableSet;
import com.google.common.collect.Multimap;
import com.sun.jersey.api.client.Client;
import com.sun.jersey.api.client.ClientResponse;
import com.sun.jersey.api.client.UniformInterfaceException;
import com.sun.jersey.api.client.WebResource;
import com.sun.jersey.api.client.WebResource.Builder;
import com.sun.jersey.api.client.config.ClientConfig;
import com.sun.jersey.api.client.config.DefaultClientConfig;
import com.sun.jersey.api.client.filter.LoggingFilter;
import com.sun.jersey.client.urlconnection.HTTPSProperties;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class IronMan {

	public static final String VLAN_MODE_TRUNK = "trunk";
	public static final String VLAN_MODE_ACCESS = "access";
	private static final String NETWORK_NAME_PATTERN = "%s-public-net-%s";
	private static final String SUBNET_NAME_PATTERN = "%s-public-subnet-%s";
	private static final String TFTP_PROXY_PATTERN = "https://%s:8443";
	private static final String API_VERSION = PaasContext.getProperty("ironic.api.version", "1.9");
	private static IronMan s_instance = null;
	private static Initializable s_initializable = null;
	private static final List<String> excludedRegions = new ArrayList<String>();
	private static final Map<String, String> vpcAdminTenantMap = new HashMap<String, String>();

	static {
		String[] excludedIronicRegions = StringUtils.split(PaasContext.getProperty("ironic.region.exclusion", "phx02-ssl"), ',');
		for(String region : excludedIronicRegions) {
			excludedRegions.add(region);
		}
		vpcAdminTenantMap.put("mpt-prod", "admin_prodcos");
		vpcAdminTenantMap.put("eaz", "admin_eaz");
		vpcAdminTenantMap.put("eaz", "admin_devcos");
	}
	
	// Used with unit tests only!
    public static void setInstance(IronMan instance) {
        s_instance = instance;
    }

	public static IronMan getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(IronMan.class, Thread.currentThread().getStackTrace(),
                "IronMan is not initialized!");
		}
		return s_instance;
	}

	public static IronMan newInstance() {
		return new IronMan();
	}

	public static IronMan newInstance(String authUrl, String userName, String password, String tenant) {
		return new IronMan(authUrl, userName, password, tenant);
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
                    try {
					    s_instance = new IronMan();
                    } catch (Exception e) {
                        throw new RuntimeException("Failure initializing Nova Manager", e);
                    }
				}

				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	private String keystoneEndpoint;
	private String userName;
	private String password;
	private String tenant;
	private String identity;
	private PasswordCredentials pwdCred;
	private String token;
	private long lastTokenRefresh;

	/**
	 * initialize IronMan with parameters from properties
	 */
	public IronMan() {
		keystoneEndpoint = PaasContext.getProperty("keystone.url", "https://os-identity.vip.ebayc3.com/v2.0");
		tenant = "service";
		userName = PaasContext.getProperty("nova.auth.username");
		password = PaasContext.getProperty("nova.auth.password");
		if(StringUtils.isBlank(keystoneEndpoint)
				|| StringUtils.isBlank(tenant)
				|| StringUtils.isBlank(userName)
				|| StringUtils.isBlank(password)) {
			throw new RuntimeException("Missing parameters to access C3");
		}
		
		if(keystoneEndpoint.endsWith("/tokens")) {
			keystoneEndpoint = keystoneEndpoint.substring(0, keystoneEndpoint.length() - "/tokens".length());
		}
		identity  = String.format("%s:%s", tenant, userName);
		pwdCred = PasswordCredentials.createWithUsernameAndPassword(userName, password);
	}

	/**
	 * initialize IronMan with arguments
	 * @param authUrl
	 * @param userName
	 * @param password
	 * @param tenant
	 */
	private IronMan(String authUrl, String userName, String password, String tenant) {
		if(StringUtils.isBlank(authUrl)
				|| StringUtils.isBlank(tenant)
				|| StringUtils.isBlank(userName)
				|| StringUtils.isBlank(password)) {
			throw new RuntimeException("Missing parameters to access C3");
		}
		this.keystoneEndpoint = authUrl;
		this.userName = userName;
		this.password = password;
		this.tenant = tenant;
		if(keystoneEndpoint.endsWith("/tokens")) {
			keystoneEndpoint = keystoneEndpoint.substring(0, keystoneEndpoint.length() - "/tokens".length());
		}
		identity  = String.format("%s:%s", tenant, userName);
		pwdCred = PasswordCredentials.createWithUsernameAndPassword(userName, password);
//		LOG.DEBUG(this, String.format("Debug:[auth=%s,usr=%s,pwd=%s,tenant=%s,identity=%s,pwdCred=%s]", this.keystoneEndpoint,this.userName,this.password,this.tenant,identity,pwdCred));
	}

	/**
	 * Get availability zones running specified service
	 * @param dcPrefix
	 * @return
	 */
	public Set<String> getRegionsByServiceType(String serviceType, String... dcPrefix) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		AuthenticationApi authApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(AuthenticationApi.class);
		Access access = authApi.authenticateWithTenantNameAndCredentials(tenant, pwdCred);
		close(authApi);
		Set<String> regions = new HashSet<String>();
		String _dcPrefix = null;
		if(dcPrefix != null && dcPrefix.length > 0) {
			_dcPrefix = dcPrefix[0].toLowerCase().trim();
		}
		
		for(Iterator<Service> services = access.iterator(); services.hasNext();) {
			Service service = services.next();
			if(!serviceType.equalsIgnoreCase(service.getType())) {
				continue;
			}
			for(Iterator<Endpoint> endpoints = service.iterator(); endpoints.hasNext();) {
				String region = endpoints.next().getRegion();
				if(excludedRegions.contains(region)) {
					continue;
				}
				if(_dcPrefix != null) {
					if(region.toLowerCase().startsWith(_dcPrefix)) {
						regions.add(region);
					}
				} else {
					regions.add(region);
				}
			}
		}
		LOG.INFO(this, String.format("regions are %s for service %s", StringUtils.join(regions, ","),serviceType));
		return regions;
	}

	/**
	 * look up region which hosts the specified subnet
	 * @param subnetCidr
	 * @return
	 * @throws Exception 
	 */
	public String getRegionHostingSubnet(String regionPrefix, String subnetCidr) throws Exception {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		Set<String> regions = getRegionsByServiceType("network");
		NeutronApi neutron = C3ContextBuilder
				.newBuilder("openstack-neutron")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(NeutronApi.class);
		try {
			Set<String> matchingRegions = new HashSet<String>();
			for(String region : regions) {
				if(!region.startsWith(regionPrefix.toLowerCase())) {
					continue;
				}
				FluentIterable<? extends Subnet> subnets = neutron.getSubnetApi(region).list().concat();
				for(Subnet subnet : subnets) {
					if(subnetCidr.equals(subnet.getCidr())) {
						matchingRegions.add(region);
					}
				}
			}
			if(matchingRegions.size() == 0) {
				return null;
			} else if(matchingRegions.size() == 1) {
				return matchingRegions.iterator().next();
			} else {
				throw new Exception("Subnet " + subnetCidr + " is present in multiple regions:" + StringUtils.join(matchingRegions.iterator(), ','));
			}
		} finally {
			close(neutron);
		}
	}

	/**
	 * look up subnet
	 * @param region
	 * @param subnetCidr
	 * @return
	 */
	public Subnet getSubnet(String region, String subnetCidr, String tenantId) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		NeutronApi neutron = C3ContextBuilder
				.newBuilder("openstack-neutron")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(NeutronApi.class);
		try {
			FluentIterable<? extends Subnet> subnets = neutron.getSubnetApi(region).list().concat();
			for(Subnet subnet : subnets) {
				if(subnetCidr.equals(subnet.getCidr()) && tenantId.equals(subnet.getTenantId())) {
					return subnet;
				}
			}
			return null;
		} finally {
			close(neutron);
		}
	}

	/**
	 * create network and subnet
	 * @param region
	 * @param tenantId
	 * @param transportZone
	 * @param subnetCidr
	 * @param gateway
	 */
	public Network createSubnet(String region, String tenantId, String transportZone, 
			String subnetCidr, String gateway, String[] dnsServerArr, IpBlock ipBlock, String vpc) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		NeutronApi neutron = C3ContextBuilder
				.newBuilder("openstack-neutron")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(NeutronApi.class);
		String netwkName = toNetworkName(vpc, subnetCidr);
		NetworkApi netApi = neutron.getNetworkApi(region);
		FluentIterable<Network> networks = netApi.list().concat();
		Network existingNet = null;
		for(Network network : networks) {
			if(netwkName.equals(network.getName())) {
				existingNet = network;
			}
		}
		if(existingNet == null) {
			//create network
			CreateNetwork networkReq = Network.createBuilder(netwkName)
					.networkType(NetworkType.FLAT)
					.shared(Boolean.TRUE)
					.physicalNetworkName(transportZone)
					.tenantId(tenantId)
					.build();
			existingNet = netApi.create(networkReq);
			LOG.DEBUG(this, "Network " + subnetCidr + "/" + existingNet.getId() + " has been created in " + region);
		} else {
			LOG.DEBUG(this, "Network " + subnetCidr + "/" + existingNet.getId() + " already existed in " + region);
		}
		//check if subnet 
		Subnet existingSubnet = null;
		SubnetApi subnetApi = neutron.getSubnetApi(region);
		FluentIterable<Subnet> subnets = subnetApi.list().concat();
		for(Subnet subnet : subnets) {
			if(subnetCidr.equals(subnet.getCidr())) {
				existingSubnet = subnet;
			}
		}
		if(existingSubnet != null) {
			LOG.DEBUG(this, "Subnet " + subnetCidr + " already existed in " + region);
			return existingNet;
		}
		//new allocation pool
		AllocationPool pool = AllocationPool.builder()
				.start(ipBlock.getStart())
				.end(ipBlock.getEnd())
				.build();
		//create subnet
		ImmutableSet<String> dnsServers = ImmutableSet.copyOf(dnsServerArr);
		CreateSubnet subnetReq = Subnet.createBuilder(existingNet.getId(), subnetCidr)
				.name(toSubnetName(vpc, subnetCidr))
				.gatewayIp(gateway)
				.tenantId(tenantId)
				.enableDhcp(Boolean.FALSE)
				.dnsNameServers(dnsServers)
				.ipVersion(4)
				.allocationPools(Arrays.asList(pool))
				.build();
		neutron.getSubnetApi(region).create(subnetReq);
		LOG.DEBUG(this, "Subnet " + subnetCidr + " has been created in " + region);
		return existingNet;
	}

	/**
	 * 
	 * @param tenantName
	 * @return
	 */
	public String getTenantByName(String tenantName) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		KeystoneApi ksApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(KeystoneApi.class);
		Tenant tenant = ksApi.getTenantApi().get().getByName(tenantName);
		close(ksApi);
		return tenant.getId();
	}

	
	/**
	 * FIXME: call vpc api to get tenant id
	 * @return
	 */
	public String getVpcAdminTenant(String vpc) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		String tenantName = vpcAdminTenantMap.get(vpc);
		KeystoneApi ksApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(KeystoneApi.class);
		Tenant tenant = ksApi.getTenantApi().get().getByName(tenantName);
		close(ksApi);
		return tenant.getId();
	}

	
	/**
	 * 
	 * @param region
	 * @param serviceType
	 * @return
	 */
	public String getEndpoint(String region, String serviceType) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		AuthenticationApi authApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(AuthenticationApi.class);
		Access access = authApi.authenticateWithTenantNameAndCredentials(tenant, pwdCred);
		close(authApi);
		for(Iterator<Service> services = access.iterator(); services.hasNext();) {
			Service service = services.next();
			if(!serviceType.equalsIgnoreCase(service.getType())) {
				continue;
			}
			for(Iterator<Endpoint> endpoints = service.iterator(); endpoints.hasNext();) {
				Endpoint ep = endpoints.next();
				if(region.equalsIgnoreCase(ep.getRegion())) {
					return ep.getPublicURL().toString();
				}
			}
		}
		return null;
	}

	/**
	 * get region by subnets of the same rack
	 * the subnets are expected to be in the same region
	 * if multiple regions are found, throw exception
	 * @param subnets
	 * @return
	 * @throws Exception
	 */
	public String inferRegionBySubnets(String regionPrefix, List<String> subnets, String ironicHost) throws Exception {
		String region = this.getRegionByHost(ironicHost);
		if(StringUtils.isNotBlank(region)) {
			return region;
		}
		Set<String> regions = new HashSet<String>();
		for(String subnet : subnets) {
			region = this.getRegionHostingSubnet(regionPrefix, subnet);
			if(StringUtils.isNotBlank(region)) {
				regions.add(region);
			}
		}
		if(regions.size() == 0) {
			return null;
		} else if(regions.size() == 1) {
			return regions.iterator().next();
		} else {
			throw new Exception(String.format("Subnet(s) present in multiple regions: %s", StringUtils.join(regions.iterator(), ",")));
		}
	}

	/**
	 * get image id by name
	 * @param region
	 * @param imageName
	 * @return
	 */
	public String getImageId(String region, String imageName) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		NovaApi nova = C3ContextBuilder
				.newBuilder("openstack-nova")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(NovaApi.class);
		FluentIterable<Resource> images = nova.getImageApi(region).list().concat();
		for(Resource image : images) {
			if(imageName.equalsIgnoreCase(image.getName())) {
				return image.getId();
			}
		}
		return null;
	}

	/**
	 * 
	 * @param region
	 * @param node
	 * @param mac
	 * @param ifIndex
	 * @param netUuid
	 */
	public void registerTraditionalNode(String region, IronicObjects.Node node, String mac, String netUuid) {
		IronicObjects.Node newNode = this.createNode(region, node);
		IronicObjects.Port port = this.createPort(region, newNode.getUuid(), mac, netUuid, null);
		LOG.INFO(this, String.format("Ironic node created, node %s, port %s", newNode.getUuid(), port.getUuid()));
		this.setPowerState(region, node.getName(), IronicObjects.PowerState.on);
	}

	public void registerVrfNode(String region, IronicObjects.Node node, String mac, String bridgeGroupId, String netUuid) {
		IronicObjects.Node newNode = this.createNode(region, node);
		IronicObjects.Port port = this.createPort(region, newNode.getUuid(), mac, netUuid, bridgeGroupId);
		LOG.INFO(this, String.format("Ironic node created, node %s, port %s", newNode.getUuid(), port.getUuid()));
		this.setPowerState(region, node.getName(), IronicObjects.PowerState.on);
	}

	/**
	 * get ironic node by name
	 * @param name
	 * @return
	 */
	public Node getNode(String region, String name) {
		try {
			return getIronic(region).path("v1").path("nodes").path(name)
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Openstack-Ironic-Api-Version", API_VERSION)
				.header("X-Auth-Token", getToken())
				.get(Node.class);
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to query ironic node by name " + name + " in region "+ region+", error:" + e.getMessage());
			return null;
		}
	}

	public void deleteNode(String region, String name) {
		getIronic(region).path("v1").path("nodes").path(name)
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Openstack-Ironic-Api-Version", API_VERSION)
				.header("X-Auth-Token", getToken())
				.delete();
	}

	/**
	 * 
	 * @param node
	 */
	private Node createNode(String region, Node node) {
		return getIronic(region).path("v1").path("nodes")
			.type(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON)
			.header("X-Openstack-Ironic-Api-Version", API_VERSION)
			.header("X-Auth-Token", getToken())
			.post(Node.class, node);
	}

	private Port createPort(String region, String nodeUuid, String mac, String netUuid, String bridgeGroupId) {
		Port port = Port.newPort(nodeUuid, mac, 1, netUuid, bridgeGroupId);
		return getIronic(region).path("v1").path("ports")
			.type(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON)
			.header("X-Openstack-Ironic-Api-Version", API_VERSION)
			.header("X-Auth-Token", getToken())
			.post(Port.class, port);
	}

	private void setPowerState(String region, String name, IronicObjects.PowerState state) {
		getIronic(region).path("v1").path("nodes")
			.path(name).path("states").path("power")
			.type(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON)
			.header("X-Openstack-Ironic-Api-Version", API_VERSION)
			.header("X-Auth-Token", getToken())
			.put(String.class, String.format("{\"target\": \"power %s\"}", state.name()));
	}

	/**
	 * 
	 * @param region
	 * @return
	 */
	private WebResource getIronic(String region) {
		ClientConfig config = new DefaultClientConfig();
		try {
			SSLContext ctx = SSLContext.getInstance("TLSv1.2");
			TrustManager trustAllCerts = new SSLModule.TrustAllCerts();
			ctx.init(null, new TrustManager[] { trustAllCerts }, new SecureRandom());            
			HostnameVerifier hostnameVerifier = new SSLModule.LogToMapHostnameVerifier();
			config.getProperties().put(HTTPSProperties.PROPERTY_HTTPS_PROPERTIES, new HTTPSProperties(hostnameVerifier, ctx));
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		config.getClasses().add(JacksonJaxbJsonProvider.class);
		Client client = Client.create(config);
		client.addFilter(new LoggingFilter());
		String ironicEndpoint = this.getEndpoint(region, "baremetal");
		if(StringUtils.isBlank(ironicEndpoint)) {
			throw new IllegalArgumentException("Ironic endpoint not found for " + region);
		} else {
			LOG.INFO(this, "Ironic endpoint: " + ironicEndpoint);
		}
		return client.resource(ironicEndpoint);
	}

	/**
	 * 
	 * @param region
	 * @return
	 */
	private WebResource getNeutron(String region) {
		ClientConfig config = new DefaultClientConfig();
		try {
			SSLContext ctx = SSLContext.getInstance("TLSv1.2");
			TrustManager trustAllCerts = new SSLModule.TrustAllCerts();
			ctx.init(null, new TrustManager[] { trustAllCerts }, new SecureRandom());            
			HostnameVerifier hostnameVerifier = new SSLModule.LogToMapHostnameVerifier();
			config.getProperties().put(HTTPSProperties.PROPERTY_HTTPS_PROPERTIES, new HTTPSProperties(hostnameVerifier, ctx));
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		config.getClasses().add(JacksonJaxbJsonProvider.class);
		Client client = Client.create(config);
		client.addFilter(new LoggingFilter());
		String neutronEndpoint = this.getEndpoint(region, "network");
		if(StringUtils.isBlank(neutronEndpoint)) {
			throw new IllegalArgumentException("Neutron endpoint not found for " + region);
		}
		return client.resource(neutronEndpoint);
	}

	/**
	 * @return
	 */
	private WebResource getKeystone() {
		ClientConfig config = new DefaultClientConfig();
		try {
			SSLContext ctx = SSLContext.getInstance("TLSv1.2");
			TrustManager trustAllCerts = new SSLModule.TrustAllCerts();
			ctx.init(null, new TrustManager[] { trustAllCerts }, new SecureRandom());            
			HostnameVerifier hostnameVerifier = new SSLModule.LogToMapHostnameVerifier();
			config.getProperties().put(HTTPSProperties.PROPERTY_HTTPS_PROPERTIES, new HTTPSProperties(hostnameVerifier, ctx));
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		config.getClasses().add(JacksonJaxbJsonProvider.class);
		Client client = Client.create(config);
		client.addFilter(new LoggingFilter());
		return client.resource(this.keystoneEndpoint);
	}

	/**
	 * get keystone token
	 * @return
	 */
	private String getToken() {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		if(StringUtils.isNotBlank(this.token)
				&& System.currentTimeMillis() - lastTokenRefresh < 60 * 60 * 1000) {
			return this.token;
		}
		AuthenticationApi authApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(AuthenticationApi.class);
		Access access = authApi.authenticateWithTenantNameAndCredentials(tenant, pwdCred);
		this.close(authApi);
		this.token = access.getToken().getId();
		this.lastTokenRefresh = System.currentTimeMillis();
		return this.token;
	}
	
	private String getTokenOfTanent(String userTanent) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		if(StringUtils.isNotBlank(this.token)
				&& System.currentTimeMillis() - lastTokenRefresh < 60 * 60 * 1000) {
			return this.token;
		}
		AuthenticationApi authApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(AuthenticationApi.class);
//		LOG.DEBUG(this, String.format("build auth api using identity=%s,tenant=%s,endpoint=%s,password=%s", identity,userTanent,keystoneEndpoint,password));
		Access access = null;
//		access = authApi.authenticateWithTenantNameAndCredentials(userTanent, pwdCred);
		try {
			access = authApi.authenticateWithTenantNameAndCredentials(userTanent, pwdCred);
		} catch (Exception e) {
			LOG.ERROR(this, e,"error querying token using default usr with tenant "+userTanent);
		}
		if(null == access){
			userTanent = "service";
			identity  = String.format("%s:%s", userTanent, userName);
			authApi = C3ContextBuilder
					.newBuilder("openstack-keystone")
					.endpoint(keystoneEndpoint)
					.credentials(identity, password)
					.buildApi(AuthenticationApi.class);
			access = authApi.authenticateWithTenantNameAndCredentials(userTanent, pwdCred);
		}
		/*
		if(null == access){
			userName = PaasContext.getProperty("nova.auth.hadoop.username");
			password = PaasContext.getProperty("nova.auth.hadoop.password");
			identity  = String.format("%s:%s", userTanent, userName);
			pwdCred = PasswordCredentials.createWithUsernameAndPassword(userName, password);
			authApi = C3ContextBuilder
					.newBuilder("openstack-keystone")
					.endpoint(keystoneEndpoint)
					.credentials(identity, password)
					.buildApi(AuthenticationApi.class);
			LOG.DEBUG(this, String.format("build auth api using identity=%s,tenant=%s,endpoint=%s,password=%s", identity,userTanent,keystoneEndpoint,password));
			access = authApi.authenticateWithTenantNameAndCredentials(userTanent, pwdCred);
		}*/
		this.close(authApi);
		this.token = access.getToken().getId();
		this.lastTokenRefresh = System.currentTimeMillis();
		return this.token;
	}

	/**
	 * close closeable resources
	 * @param something
	 */
	private void close(Closeable something) {
		if(something == null) {
			return;
		}
		try {
			something.close();
		} catch (Exception x) {
			LOG.ERROR(this, x, "Failed closing " + something);
		}
	}

	/**
	 * Build allocation pools for the subnet
	 * convention is:
	 * for each /24, 0-10 are reserved for networing
	 * for each subnet, 150-254 are reserved for dhcp
	 * @param subnetCidr
	 * @return
	 */
	@SuppressWarnings("unused")
	private Collection<AllocationPool> buildFullAllocationPool(String subnetCidr) {
		if(subnetCidr.endsWith("/24")) {
			String base = subnetCidr.substring(0, subnetCidr.lastIndexOf("."));
			AllocationPool pool = AllocationPool.builder()
					.start(base + "11")
					.end(base + "149")
					.build();
			return Arrays.asList(pool);
		}
		Collection<AllocationPool> pools = new ArrayList<AllocationPool>();
		List<String> _24subnets = to24Subnets(subnetCidr);
		for(int index = 0; index < _24subnets.size() - 1; index++) {
			String base = _24subnets.get(index);
			AllocationPool pool = AllocationPool.builder()
					.start(base + "11")
					.end(base + "255")
					.build();
			pools.add(pool);
		}
		String base = _24subnets.get(_24subnets.size() - 1);
		AllocationPool pool = AllocationPool.builder()
				.start(base + "11")
				.end(base + "149")
				.build();
		pools.add(pool);
		return pools;
	}

	public static String toNetworkName(String vpc, String cidr) {
		String suffix = StringUtils.replace(cidr, ".", "-");
		suffix = StringUtils.replace(suffix, "/", "_");
		return String.format(NETWORK_NAME_PATTERN, StringUtils.remove(vpc, '-'), suffix);
	}

	public static String toSubnetName(String vpc, String cidr) {
		String suffix = StringUtils.replace(cidr, ".", "-");
		suffix = StringUtils.replace(suffix, "/", "_");
		return String.format(SUBNET_NAME_PATTERN, StringUtils.remove(vpc, '-'), suffix);
	}

	public static List<String> to24Subnets(String cidr) {
		if(cidr.endsWith("/24")) {
			return Arrays.asList(cidr);
		}
		int suffix = Integer.parseInt(cidr.substring(cidr.lastIndexOf('/') + 1));
		if(suffix <= 16 || suffix > 24) {
			throw new RuntimeException("Teach me to divide " + cidr);
		}
		String base = cidr.substring(0, cidr.lastIndexOf("."));
		String[] decimals = StringUtils.split(base, ".");
		int extra = 1 << (32 - suffix - 8);
		int var = Integer.parseInt(decimals[2]);
		List<String> slash24Subnets = new ArrayList<String>();
		for(int index = 0; index < extra; index++) {
			slash24Subnets.add(String.format("%s.%s.%s.", decimals[0], decimals[1], var + index));
		}
		return slash24Subnets;
	}

	/**
	 * 
	 * @param region
	 * @param bridgeGroup
	 * @return
	 */
	public PhysicalNetwork findPhysicalNetwork(String region, String bridgeGroup) {
		PhysicalNetworks physNets = getNeutron(region).path("v2.0")
				.path("physical_networks")
				.queryParam("name", bridgeGroup)
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Auth-Token", getToken())
				.get(PhysicalNetworks.class);
		if(physNets == null || physNets.getPhysicalNetworks().size() == 0) {
			return null;
		}
		for(PhysicalNetwork physNet : physNets.getPhysicalNetworks()) {
			if(bridgeGroup.equals(physNet.getName())) {
				return physNet;
			}
		}
		return null;
	}

	/**
	 * 
	 * @param region
	 * @param bridgeGroup
	 * @return
	 */
	public PhysicalNetwork createPhysicalNetwork(String region, String bridgeGroup) {
		PhysicalNetwork physNet = new PhysicalNetwork();
		physNet.setName(bridgeGroup);
		Map<String, PhysicalNetwork> request = new HashMap<String, PhysicalNetwork>();
		request.put("physical_network", physNet);
		Map response = getNeutron(region).path("v2.0")
				.path("physical_networks")
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Auth-Token", getToken())
				.post(Map.class, request);
		if(response == null || response.size() == 0) {
			return null;
		}
		Map<String, String> values = (Map<String, String>)response.get("physical_network");
		physNet.setId(values.get("id"));
		physNet.setTenantId(values.get("tenant_id"));
		physNet.setName(values.get("name"));
		return physNet;
	}

	/**
	 * 
	 * @param region
	 * @param name
	 * @return
	 */
	public String getRoutedNetwork(String region, String name) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		NeutronApi neutron = C3ContextBuilder
				.newBuilder("openstack-neutron")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(NeutronApi.class);
		NetworkApi netApi = neutron.getNetworkApi(region);
		Multimap<String, String> params = ImmutableMultimap.of("name", name);
		PaginationOptions options = PaginationOptions.Builder.queryParameters(params);
		ImmutableList<Network> networks = netApi.list(options).toList();
		if(networks.size() == 0) {
			throw new RuntimeException("Routed network not found by " + name);
		}
		if(networks.size() > 1) {
			throw new RuntimeException("Multiple routed networks found by " + name);
		}
		return networks.get(0).getId();
	}

	/**
	 * 
	 * @param region
	 * @param networkId
	 * @param physicalNetworkId
	 */
	public void createSegmentIfAbsent(String region, String networkId, String physicalNetworkId) {
		WebResource neutron = getNeutron(region).path("v2.0");
		Segments segments = neutron.path("segments")
				.queryParam("network_id", networkId)
				.queryParam("physical_network", physicalNetworkId)
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Auth-Token", getToken())
				.get(Segments.class);
		if(segments != null && segments.getSegments().size() > 0) {
			LOG.INFO(this, "Segment already exists: " + segments.getSegments().get(0).getId());
			return;
		}
		Segment segment = new Segment();
		segment.setNetworkId(networkId);
		segment.setPhysicalNetworkId(physicalNetworkId);
		Map<String, Segment> request = new HashMap<String, Segment>();
		request.put("segment", segment);
		Map response = neutron.path("segments")
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Auth-Token", getToken())
				.post(Map.class, request);
		Map values = (Map)response.get("segment");
		LOG.INFO(this, "Segment created: " + values.get("id"));
	}

	/**
	 * 
	 * @param region
	 * @param node
	 * @param physNetUuid
	 * @param vlanModeTrunk
	 * @param provNetUuid
	 */
	public void createHostBindingIfAbsent(String region, String hostName, String assetId,
			String physicalNetworkId, String vlanMode, String routedNetworkId, String mac) {
		HostBinding hostBinding = this.findHostBinding(region, assetId);
		if(hostBinding != null) {
			try {
				String existingHostName = hostBinding.getHostName();
				LOG.DEBUG(this, String.format("existing hostName is %s and new hostName is %s", existingHostName,hostName));
				if(!StringUtils.equals(hostName, existingHostName)){
					LOG.INFO(this, String.format("hostName changes from %s to %s , need to update hostBinding %s", existingHostName,hostName,hostBinding.getExternalId()));
					hostBinding.setHostName(hostName);
					updateHostBinding(region, hostBinding);
				}
			} catch (Exception e) {
				LOG.ERROR(this, "error updating hostbinding :"+e.getMessage());
			}
			return;
		}
		LOG.DEBUG(this, "need to create new hostBinding with host "+hostName);
		hostBinding = HostBinding.newInstance(hostName,
				assetId, physicalNetworkId,
				vlanMode, routedNetworkId, mac, true);
		Map<String, HostBinding> request = new HashMap<String, HostBinding>();
		request.put("host_binding", hostBinding);
		synchronized(physicalNetworkId.intern()) {
			Map response = getNeutron(region).path("v2.0")
					.path("host_bindings")
					.type(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON)
					.header("X-Auth-Token", getToken())
					.post(Map.class, request);
			Map values = (Map)response.get("host_binding");
			LOG.INFO(this, "Host binding created: " + values.get("id"));
		}
	}

	/**
	 * 
	 * @param region
	 * @param hostName
	 * @param assetId
	 */
	public void deleteHostBinding(String region, String assetId) {
		HostBinding hostBinding = this.findHostBinding(region, assetId);
		if(hostBinding == null) {
			return;
		}
		getNeutron(region).path("v2.0")
				.path("host_bindings")
				.path(hostBinding.getId())
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Auth-Token", getToken())
				.delete();
	}

	/**
	 * 
	 * @param region
	 * @param assetId
	 * @return
	 */
	public HostBinding findHostBinding(String region, String assetId) {
		HostBindings bindings = getNeutron(region).path("v2.0")
				.path("host_bindings")
				.queryParam("external_id", assetId)
				.type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON)
				.header("X-Auth-Token", getToken())
				.get(HostBindings.class);
		if(bindings == null || bindings.getHostBindings().size() == 0) {
			return null;
		}
		
		for(HostBinding binding : bindings.getHostBindings()) {
			if(StringUtils.equalsIgnoreCase(assetId, binding.getExternalId())) {
				return binding;
			}
		}
		return null;
	}

	public String generateTftpProxyEndpoint(String spc) {
		return String.format(TFTP_PROXY_PATTERN, spc);
	}

	public String guessRegion(String name) {
		Set<String> regions = this.getRegionsByServiceType("baremetal");
		for(String region : regions) {
			try {
				Node node = getNode(region, name.toLowerCase());
				if(node != null) {
					return region;
				}
			} catch (Exception x) {
				LOG.WARN(IronMan.class, x, "Couldn't find " + name + " in " + region);
			}
		}
		return null;
	}

	public Node guessNode(String assetId) {
		Set<String> regions = this.getRegionsByServiceType("baremetal");
		for (String region : regions) {
			try {
				Node node = getNode(region, assetId.toLowerCase());
				if (node != null) {
					return node;
				}
			} catch (Exception x) {
				LOG.WARN(IronMan.class, x, "Couldn't find " + assetId + " in " + region);
			}
		}
		return null;
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	public String getRegionByDataCenter(String dataCenter) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		AuthenticationApi authApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(AuthenticationApi.class);
		Access access = authApi.authenticateWithTenantNameAndCredentials(tenant, pwdCred);
		close(authApi);
		String serviceName = "ironic";
		List<String> ironicEndpoints = new ArrayList<String>();
		for(Iterator<Service> services = access.iterator(); services.hasNext();) {
			Service service = services.next();
			if(!serviceName.equalsIgnoreCase(service.getName())) {
				continue;
			}
			for(Iterator<Endpoint> endpoints = service.iterator(); endpoints.hasNext();) {
				ironicEndpoints.add(endpoints.next().getPublicURL().toString());
			}
		}
		List<Map> endpoints = (List<Map>)(this.getKeystone().path("endpoints")
					.accept(MediaType.APPLICATION_JSON)
					.header("X-Auth-Token", access.getToken().getId())
					.get(Map.class).get("endpoints"));
		for(Map endpoint : endpoints) {
			if(!ironicEndpoints.contains(endpoint.get("publicurl"))) {
				continue;
			}
			List dataCenters = (List)endpoint.get("datacenter");
			if(dataCenters != null && dataCenters.contains(dataCenter.toLowerCase())) {
				return (String)endpoint.get("region");
			}
		}
		return null;
	}

	public String getRegionByHost(String host) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		AuthenticationApi authApi = C3ContextBuilder
				.newBuilder("openstack-keystone")
				.endpoint(keystoneEndpoint)
				.credentials(identity, password)
				.buildApi(AuthenticationApi.class);
		Access access = authApi.authenticateWithTenantNameAndCredentials(tenant, pwdCred);
		close(authApi);
		for(Iterator<Service> services = access.iterator(); services.hasNext();) {
			Service service = services.next();
			if(!"ironic".equalsIgnoreCase(service.getName())) {
				continue;
			}
			for(Iterator<Endpoint> endpoints = service.iterator(); endpoints.hasNext();) {
				Endpoint ep = endpoints.next();
				if(host.equals(ep.getPublicURL().getHost())) {
					return ep.getRegion();
				}
			}
		}
		return null;
	}

	/**
	 * 
	 * @param region
	 * @param assetId
	 * @throws Exception
	 */
	public Map enableProvisioningNetwork(String region, String assetId) throws Exception {
		HostBinding hostBinding = this.findHostBinding(region, assetId);
		if (hostBinding == null) {
			LOG.ERROR(this, "Hostbinding binding not found for asset: " + assetId);
			throw new Exception("Hostbinding binding not found for asset: " + assetId);
		}

		String prodNetUuid = getRoutedNetwork(region, JobConstants.PROVISIONING_NETWORK);
		if (StringUtils.isBlank(prodNetUuid)) {
			LOG.ERROR(this, "Routed Network not found for asset: " + assetId);
			throw new Exception("Routed Network not found for asset: " + assetId);
		}

		List<SegmentBinding> segmentBindings = hostBinding.getSegmentBindings();
		if (segmentBindings == null || segmentBindings.size() == 0) {
			LOG.ERROR(this, "No segment binds found for asset: " + assetId);
			throw new Exception("No segment binds found for asset: " + assetId);
		}

		Boolean found = false;
		for (SegmentBinding segmentBinding : segmentBindings) {
			String networkId = segmentBinding.getNetworkId();
			if (StringUtils.isBlank(networkId)) {
				Segment segment = IronMan.getInstance().getSegment(region, segmentBinding.getSegmentId());
				if (segment != null) {
					networkId = segment.getNetworkId();
				}
			}
			if (StringUtils.equalsIgnoreCase(networkId, prodNetUuid)) {
				if (StringUtils.equalsIgnoreCase(hostBinding.getVlanMode(), VLAN_MODE_TRUNK)) {
					// No change required
					return null;
				}
				found = true;
			} else {
				segmentBinding.setNativeVlan(false);
			}
		}

		if (!found) {
			hostBinding.addSegmentBinding(prodNetUuid, true);
		}
		hostBinding.setVlanMode(VLAN_MODE_TRUNK);

		return updateHostBinding(region, hostBinding);
	}

	/**
	 * 
	 * @param region
	 * @param assetId
	 * @throws Exception
	 */
	public Map disableProvisioningNetwork(String region, String assetId) throws Exception {
		String ns = null;
		try {
			ns = StateServer.getInstance().getNodeServer(assetId, StateServer.SOURCE.DEFAULT);
		} catch (Exception e) {
			LOG.ERROR(this, "Failed to retrieve node server of " + assetId);
			throw new Exception("Failed to retrieve node server of " + assetId);
		}
		if (StringUtils.isBlank(ns)) {
			// No change required
			return null;
		}

		HostBinding hostBinding = this.findHostBinding(region, assetId);
		if (hostBinding == null) {
			LOG.ERROR(this, "Hostbinding binding not found for asset: " + assetId);
			throw new Exception("Hostbinding binding not found for asset: " + assetId);
		}

		String prodNetUuid = getRoutedNetwork(region, JobConstants.PROVISIONING_NETWORK);
		if (StringUtils.isBlank(prodNetUuid)) {
			LOG.ERROR(this, "Routed Network not found for asset: " + assetId);
			throw new Exception("Routed Network not found for asset: " + assetId);
		}

		List<SegmentBinding> segmentBindings = hostBinding.getSegmentBindings();
		if (segmentBindings == null || segmentBindings.size() == 0 || segmentBindings.size() == 1) {
			LOG.ERROR(this, "No more than 1 segment binds found for asset: " + assetId);
			throw new Exception("No more than 1 segment binds found for asset: " + assetId);
		}

		SegmentBinding segmentBindingFound = null;
		for (SegmentBinding segmentBinding : segmentBindings) {
			String networkId = segmentBinding.getNetworkId();
			if (StringUtils.isBlank(networkId)) {
				Segment segment = IronMan.getInstance().getSegment(region, segmentBinding.getSegmentId());
				if (segment != null) {
					networkId = segment.getNetworkId();
				}
			}
			if (StringUtils.equalsIgnoreCase(networkId, prodNetUuid)) {
				segmentBindingFound = segmentBinding;
			} else {
				segmentBinding.setNativeVlan(true);
			}
		}

		if (segmentBindingFound == null && !StringUtils.equalsIgnoreCase(hostBinding.getVlanMode(), VLAN_MODE_TRUNK)) {
			// No change required
			return null;
		}

		if (segmentBindingFound != null) {
			segmentBindings.remove(segmentBindingFound);
		}
		hostBinding.setVlanMode(VLAN_MODE_ACCESS);

		return updateHostBinding(region, hostBinding);
	}

	/*
	 * Switch to VPC network
	 */
	public Map switchVpcNetwork(String region, String assetId, String vpc) throws Exception {
		if (StringUtils.isBlank(vpc)) {
			vpc = guessNode(assetId).getProperties().getVpc();
			if (StringUtils.isBlank(vpc)) {
				LOG.ERROR(this, "Vpc not found for asset: " + assetId);
				throw new Exception("Vpc not found for asset: " + assetId);
			}
		}

		HostBinding hostBinding = this.findHostBinding(region, assetId);
		if (hostBinding == null) {
			LOG.ERROR(this, "Hostbinding binding not found for asset: " + assetId);
			throw new Exception("Hostbinding binding not found for asset: " + assetId);
		}

		if (StringUtils.equalsIgnoreCase(vpc, JobConstants.PROVISIONING_NETWORK)) {
			LOG.INFO(this, "Skip switch network if vpc = mpt-prod for asset: " + assetId);
			throw new Exception("Skip switch network if vpc = mpt-prod for asset: " + assetId);
		}

		String vpcNetUuid = getRoutedNetwork(region, vpc);
		if (StringUtils.isBlank(vpcNetUuid)) {
			LOG.ERROR(this, "Routed Network not found for asset: " + assetId);
			throw new Exception("Routed Network not found for asset: " + assetId);
		}

		List<SegmentBinding> segmentBindings = hostBinding.getSegmentBindings();
		if (segmentBindings != null && segmentBindings.size() > 0) {
			for (SegmentBinding segmentBinding : segmentBindings) {
				String networkId = segmentBinding.getNetworkId();
				if (StringUtils.isBlank(networkId)) {
					Segment segment = IronMan.getInstance().getSegment(region, segmentBinding.getSegmentId());
					if (segment != null) {
						networkId = segment.getNetworkId();
					}
				}
				if (StringUtils.equalsIgnoreCase(networkId, vpcNetUuid)) {
					if (segmentBinding.isNativeVlan()
							&& StringUtils.equalsIgnoreCase(hostBinding.getVlanMode(), VLAN_MODE_ACCESS)) {
						// No change required
						LOG.INFO(this, "Skip switch network if vpc segment binding existing for asset: " + assetId);
						return null;
					}
				}
			}

			hostBinding.getSegmentBindings().clear();
			hostBinding.addSegmentBinding(vpcNetUuid, true);
		}

		hostBinding.setVlanMode(VLAN_MODE_ACCESS);
		return updateHostBinding(region, hostBinding);
	}

	private Map updateHostBinding(String region, HostBinding hostBinding) throws Exception {
		JSONObject host_binding = new JSONObject();
		host_binding.put("hostname", hostBinding.getHostName());
		host_binding.put("vlan:mode", hostBinding.getVlanMode());
		JSONArray segment_bindings = new JSONArray();
		for (SegmentBinding segmentBinding : hostBinding.getSegmentBindings()) {
			JSONObject segmentBindingJson = new JSONObject();
			if (StringUtils.isNotBlank(segmentBinding.getNetworkId())) {
				segmentBindingJson.put("network_id", segmentBinding.getNetworkId());
			}
			if (StringUtils.isNotBlank(segmentBinding.getSegmentId())) {
				segmentBindingJson.put("segment_id", segmentBinding.getSegmentId());
			}
			segmentBindingJson.put("vlan:is_native", segmentBinding.isNativeVlan());
			segment_bindings.add(segmentBindingJson);
		}
		host_binding.put("segment_bindings", segment_bindings);
		JSONObject request = new JSONObject();
		request.put("host_binding", host_binding);

		try {
			synchronized (hostBinding.getPhysicalNetworkId().intern()) {
				Map response = getNeutron(region).path("v2.0").path("host_bindings").path(hostBinding.getId())
						.type(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
						.header("X-Auth-Token", getToken()).put(Map.class, request);
				Map values = (Map) response.get("host_binding");
				LOG.INFO(this, "Host binding updated: " + values.get("id"));
				return values;
			}
		} catch (UniformInterfaceException e) {

			String errorMessage = e.getMessage();
			try {
				ClientResponse response = e.getResponse();
				Map result = response.getEntity(Map.class);
				errorMessage += ", details: " + JacksonUtil.toJSon(result);
			} catch (Exception e2) {
				LOG.ERROR(this, e2, e2.getMessage());
			}
			throw new Exception(errorMessage, e);
		} catch (Exception e) {
			throw e;
		}
	}

	public Boolean isVrfNode(Node node) {
		return node.getProperties().isFlipVlan();
	}

	public Boolean isIronicNode(String assetId) {
		return guessNode(assetId) != null;
	}

	public Map<String, ?> getIronicNodeInformation(String assetId) {
		Set<String> regions = this.getRegionsByServiceType("baremetal");
		for (String region : regions) {
			try {
				Node node = getNode(region, assetId.toLowerCase());
				if (node != null) {
					Map<String, Object> map = new HashMap<>();
					map.put("node", node);
					map.put("region", region);
					return map;
				}
			} catch (Exception x) {
				LOG.WARN(IronMan.class, "Couldn't find " + assetId + " in " + region+"\n"+x.getMessage());
			}
		}
		return null;
	}

	public Segment getSegment(String region, String segmentId) {
		WebResource neutron = getNeutron(region).path("v2.0");
		SegmentResult segmentResult = neutron.path("segments").path(segmentId).type(MediaType.APPLICATION_JSON)
				.accept(MediaType.APPLICATION_JSON).header("X-Auth-Token", getToken()).get(SegmentResult.class);
		return segmentResult == null ? null : segmentResult.getSegment();
	}

	public static class SegmentResult {
		private Segment segment;

		public Segment getSegment() {
			return segment;
		}

		public void setSegment(Segment segment) {
			this.segment = segment;
		}
	}

	/**
	 * 
	 * @param region
	 * @param name
	 * @return
	 */
	public String getRoutedNetworkById(String region, String id) {
		Authenticate.ensureKeystoneTokenGenerationEnabled();
		NeutronApi neutron = C3ContextBuilder.newBuilder("openstack-neutron").endpoint(keystoneEndpoint)
				.credentials(identity, password).buildApi(NeutronApi.class);
		NetworkApi netApi = neutron.getNetworkApi(region);
		Multimap<String, String> params = ImmutableMultimap.of("id", id);
		PaginationOptions options = PaginationOptions.Builder.queryParameters(params);
		ImmutableList<Network> networks = netApi.list(options).toList();
		if (networks.size() == 0) {
			throw new RuntimeException("Routed network not found by " + id);
		}
		if (networks.size() > 1) {
			throw new RuntimeException("Multiple routed networks found by " + id);
		}
		return networks.get(0).getName();
	}

	private WebResource getNova(String region) {
		return getServive(region, "compute");
	}

	private WebResource getGlance(String region) {
		return getServive(region, "image");
	}

	private WebResource getServive(String region, String type) {
		ClientConfig config = new DefaultClientConfig();
		try {
			SSLContext ctx = SSLContext.getInstance("TLSv1.2");
			TrustManager trustAllCerts = new SSLModule.TrustAllCerts();
			ctx.init(null, new TrustManager[] { trustAllCerts }, new SecureRandom());
			HostnameVerifier hostnameVerifier = new SSLModule.LogToMapHostnameVerifier();
			config.getProperties().put(HTTPSProperties.PROPERTY_HTTPS_PROPERTIES,
					new HTTPSProperties(hostnameVerifier, ctx));
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
		config.getClasses().add(JacksonJaxbJsonProvider.class);
		Client client = Client.create(config);
		client.addFilter(new LoggingFilter());
		String endpoint = this.getEndpoint(region, type);
		if (StringUtils.isBlank(endpoint)) {
			throw new IllegalArgumentException(type + " endpoint not found for " + region);
		}
		return client.resource(endpoint);
	}

	private String queryImageByName(String region, String token, String imageName) throws Exception {
		try {
			String response = getGlance(region).path("v2.0").path("images").queryParam("name", imageName)
					.type(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON).header("X-Auth-Token", token)
					.get(String.class);
			return response;
		} catch (UniformInterfaceException e) {
			String errorMessage = e.getMessage();
			try {
				ClientResponse response = e.getResponse();
				Map result = response.getEntity(Map.class);
				errorMessage += ", details: " + JacksonUtil.toJSon(result);
			} catch (Exception e2) {
				LOG.ERROR(this, e2, e2.getMessage());
			}
			throw new Exception(errorMessage+ "no image found by name "+imageName, e);
		} catch (Exception e) {
			throw new Exception(e.getMessage()+ "no image found by name "+imageName, e);
		}
	}

	public Map reimageIronicNode(String region, String uuid, String imageProfile, String imageRef, String bootFormat,
			String fullFormat) throws Exception {
		if (StringUtils.isBlank(imageRef)) {
			if (StringUtils.isBlank(imageProfile)) {
				throw new IllegalArgumentException("Both imageProfile and imageRef is empty");
			}

			String image = queryImageByName(region, getToken(), imageProfile);
			ObjectNode jsonNode = JacksonUtil.readValue(image, ObjectNode.class);
			imageRef = ((ArrayNode) jsonNode.get("images")).get(0).get("id").asText();
			if (StringUtils.isBlank(imageRef)) {
				throw new IllegalArgumentException("no imageRef found using imageProfile: " + imageProfile);
			}
		}

		if (StringUtils.isBlank(uuid)) {
			throw new IllegalArgumentException("uuid is empty");
		}
		ObjectNode body = new ObjectNode(JsonNodeFactory.instance);
		ObjectNode rebuild = new ObjectNode(JsonNodeFactory.instance);
		rebuild.put("imageRef", imageRef);

		String formatName = null;
		String formatValue = null;
		if (StringUtils.equals(fullFormat, "1")) {
			formatName = "full_format";
			formatValue = fullFormat;
		}
		if (StringUtils.equals(bootFormat, "1")) {
			formatName = "boot_format";
			formatValue = bootFormat;
		}
		if (StringUtils.isNotBlank(formatName)) {
			ObjectNode metadata = new ObjectNode(JsonNodeFactory.instance);
			metadata.put(formatName, formatValue);
			rebuild.put("metadata", metadata);
		}
		body.put("rebuild", rebuild);
		Map resultMap = performServersActionByNova(region, uuid, getToken(), body.toString(), Map.class);
		if(resultMap != null) {
			resultMap.put("rawNovaRequestBody", body);
		}
		return resultMap;
	}

	public String resetStateIronicNode(String region, String uuid, String targetState) throws Exception {
		if (StringUtils.isBlank(targetState)) {
			targetState = "error"; // the default state
		} else if (!StringUtils.equalsIgnoreCase(targetState, "error")
				&& !StringUtils.equalsIgnoreCase(targetState, "active")) {
			throw new IllegalArgumentException("targetState is illegal, only 'error' or 'active' supported.");
		}

		if (StringUtils.isBlank(uuid)) {
			throw new IllegalArgumentException("uuid is empty");
		}
		// {"os-resetState": {"state": "active"}}
		ObjectNode body = new ObjectNode(JsonNodeFactory.instance);
		ObjectNode resetState = new ObjectNode(JsonNodeFactory.instance);
		resetState.put("state", targetState.toLowerCase());
		body.put("os-resetState", resetState);
		return performServersActionByNova(region, uuid, getToken(), body.toString(), String.class);
	}

	private <T> T performServersActionByNova(String region, String uuid, String token, String request, Class<T> c)
			throws Exception {
		try {
			T response = getNova(region).path("servers").path(uuid).path("action").type(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON).header("X-Auth-Token", token).post(c, request);
			return response;
		} catch (UniformInterfaceException e) {
			String errorMessage = e.getMessage();
			try {
				ClientResponse response = e.getResponse();
				T result = response.getEntity(c);
				errorMessage += ", details: " + JacksonUtil.toJSon(result);
			} catch (Exception e2) {
				LOG.ERROR(this, e2, e2.getMessage());
			}
			throw new Exception(errorMessage, e);
		} catch (Exception e) {
			throw e;
		}
	}

	public Map provisionIronicNode(String region, String assetId, String flavorRef, String imageRef, String name,
			String userTanent) throws Exception {
		if (StringUtils.isBlank(assetId)) {
			throw new IllegalArgumentException("assetId is empty");
		}

		if (StringUtils.isBlank(imageRef)) {
			throw new IllegalArgumentException("imageRef is empty");
		}

		if (StringUtils.isBlank(flavorRef)) {
			throw new IllegalArgumentException("flavorRef is empty");
		}

		if (StringUtils.isBlank(name)) {
			throw new IllegalArgumentException("name is empty");
		}

		/*
		{
		    "os:scheduler_hints":{
		        "asset_id":"asset00471617"
		    },
		    "server":{
		        "min_count":1,
		        "flavorRef":"107",
		        "name":"testprov1018",
		        "imageRef":"d6ec4bea-eb1a-411c-b00d-ec7ecf01a63a",
		        "max_count":1
		    }
		}
		*/
		ObjectNode body = new ObjectNode(JsonNodeFactory.instance);
		ObjectNode os_scheduler_hints = new ObjectNode(JsonNodeFactory.instance);
		os_scheduler_hints.put("asset_id", assetId.toLowerCase());
		body.put("os:scheduler_hints", os_scheduler_hints);
		ObjectNode server = new ObjectNode(JsonNodeFactory.instance);
		body.put("server", server);
		server.put("min_count", 1);
		server.put("max_count", 1);
		server.put("flavorRef", flavorRef);
		server.put("name", name);
		server.put("imageRef", imageRef);
		return provisionIronicNodeByNova(region, getTokenOfTanent(userTanent), body.toString());
	}

	private Map provisionIronicNodeByNova(String region, String token, String request) throws Exception {
		try {
			Map response = getNova(region).path("servers").type(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON).header("X-Auth-Token", token).post(Map.class, request);
			return response;
		} catch (UniformInterfaceException e) {

			String errorMessage = e.getMessage();
			try {
				ClientResponse response = e.getResponse();
				Map result = response.getEntity(Map.class);
				result.put("message", errorMessage);
				return result;
			} catch (Exception e2) {
				LOG.ERROR(this, e2, e2.getMessage());
			}
			throw new Exception(errorMessage, e);
		} catch (Exception e) {
			throw e;
		}
	}
	
	public Map deleteIronicComputeByNova(final String region,final String tenant,final String serverId) throws Exception{
		try {
			String token = getTokenOfTanent(tenant);
			LOG.INFO(this, "delete ironic compute with token "+token);
			return getNova(region).path("servers").path(serverId).type(MediaType.APPLICATION_JSON)
			.accept(MediaType.APPLICATION_JSON).header("X-Auth-Token", token).delete(Map.class);
		} catch (UniformInterfaceException e) {
			String message = e.getMessage();
			try {
				ClientResponse response = e.getResponse();
				int code = response.getStatus();
				if(code == 204){
					Map result = new HashMap<>();
					result.put("message", message);
					return result;
				}else{
					throw e;
				}
			} catch (Exception e2) {
				LOG.ERROR(this, e2, e2.getMessage());
				throw new Exception(message, e);
			}
			
		} catch (Exception e) {
			LOG.ERROR(this,e,e.getMessage());
			throw e;
		}
		
	}

	public Map getIronicCompute(String region, String uuid,String tenant) throws Exception {
		if (StringUtils.isBlank(uuid)) {
			throw new IllegalArgumentException("uuid is empty");
		}
		String token = null;
		if(StringUtils.isBlank(tenant)){
			token = getToken();
		}else{
			token = getTokenOfTanent(tenant);
		}
		return getIronicComputeByNova(region, uuid, token);
	}

	private Map getIronicComputeByNova(String region, String uuid, String token) throws Exception {
		try {
			Map response = getNova(region).path("servers").path(uuid).type(MediaType.APPLICATION_JSON)
					.accept(MediaType.APPLICATION_JSON).header("X-Auth-Token", token).get(Map.class);
			return response;
		} catch (UniformInterfaceException e) {

			String message = e.getMessage();
			try {
				ClientResponse response = e.getResponse();
				Map result = response.getEntity(Map.class);
				result.put("message", message);
				return result;
			} catch (Exception e2) {
				LOG.ERROR(this, e2, e2.getMessage());
				throw new Exception(message, e);
			}
		} catch (Exception e) {
			throw e;
		}
	}
}
