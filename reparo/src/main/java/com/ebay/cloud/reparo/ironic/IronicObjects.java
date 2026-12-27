package com.ebay.cloud.reparo.ironic;

import java.util.HashMap;
import java.util.Map;

import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;

import org.apache.commons.lang3.StringUtils;
import org.codehaus.jackson.annotate.JsonIgnoreProperties;
import org.codehaus.jackson.map.annotate.JsonSerialize;
import org.codehaus.jackson.map.annotate.JsonSerialize.Inclusion;

import com.ebay.cloud.reparo.config.PaasContext;

public class IronicObjects {
	private static final String IRONIC_DRIVER = PaasContext.getProperty("ironic.driver", "agent_ipmitool_hook");
	private static final String IPMI_USERNAME = PaasContext.getProperty("ipmi.username");	

	@XmlRootElement
	@JsonIgnoreProperties(ignoreUnknown=true)
	@JsonSerialize(include=Inclusion.NON_NULL)
	public static class Node {
		private String uuid;
		private String name;
		private String driver;
		private String instanceUuid;
		private DriverInfo driverInfo;
		private NodeProperties properties;
		public String getName() {
			return name;
		}
		public void setName(String name) {
			this.name = name;
		}
		public String getDriver() {
			return driver;
		}
		public void setDriver(String driver) {
			this.driver = driver;
		}
		@XmlElement(name="driver_info")
		public DriverInfo getDriverInfo() {
			return driverInfo;
		}
		public void setDriverInfo(DriverInfo driverInfo) {
			this.driverInfo = driverInfo;
		}
		public NodeProperties getProperties() {
			return properties;
		}
		public void setProperties(NodeProperties properties) {
			this.properties = properties;
		}
		public String getUuid() {
			return uuid;
		}
		public void setUuid(String uuid) {
			this.uuid = uuid;
		}

		@XmlElement(name="instance_uuid")
		public String getInstanceUuid() {
			return instanceUuid;
		}
		public void setInstanceUuid(String instanceUuid) {
			this.instanceUuid = instanceUuid;
		}

		/**
		 * 
		 * @param serial
		 * @param bmcFqdn
		 * @param bmcAddr
		 * @param ipaKernel
		 * @param ipaInitrd
		 * @param model
		 * @param owner reserved resources
		 * @param faultDomain fault domain
		 * @param manufacturer
		 * @return
		 */
		public static Node newNode(String assetid, String bubble, String serial, int numOfCores,
				String ramSize, String bmcFqdn, String bmcAddr, String ipaKernel,
				String ipaInitrd, String model, String reservedResource, String faultDomain,
				String manufacturer, Boolean vrf, Boolean flipVlan, String vpc, String ownerType, String ownerName) {
			Node node = new Node();
			node.setName(assetid);
			node.setDriver(IRONIC_DRIVER);
			DriverInfo drvInfo = new DriverInfo();
			drvInfo.setInitrd(ipaInitrd);
			drvInfo.setKernel(ipaKernel);
			drvInfo.setIpmiAddress(bmcAddr);
			drvInfo.setIpmiUserName(IPMI_USERNAME);
			drvInfo.setIpmiPassword(PaasContext.getIPMIPassword(PaasContext.getProperty("ipmi.username"), bmcAddr));
			node.setDriverInfo(drvInfo);
			NodeProperties props = new NodeProperties();
			props.setNumOfCores(numOfCores);
			props.setFaultDomain(faultDomain);
			props.setManufacturer(manufacturer);
			props.setModel(model);
			props.setReservedResource(reservedResource);
			props.setAssetId(assetid);
			props.setVrf(vrf);
			props.setFlipVlan(flipVlan);
			props.setVpc(vpc);
			props.setOwnerType(ownerType);
			props.setOwnerName(ownerName);
			//props.setHostName(StringUtils.substringBefore(bmcFqdn, "-sp"));
			props.setHostName(generateHostName(bubble, bmcFqdn));
			ramSize = ramSize.toLowerCase();
			if(ramSize.endsWith("mb")) {
				props.setRamSize(
						Integer.parseInt(StringUtils.substringBefore(ramSize, "mb").trim()));
			} else if(ramSize.endsWith("gb")) {
				props.setRamSize(1024 * 
						Integer.parseInt(StringUtils.substringBefore(ramSize, "gb").trim()));
			} else {
				props.setRamSize(Integer.parseInt(ramSize));
			}
			props.setSerial(serial);
			node.setProperties(props);
			return node;
		}

		/**
		 * pattern: ${bubble}c-${bmc_random}
		 * example:
		 *     bmcFqdn: lvt04c-3cpv-sp.stratus.lvs.ebay.com
		 *     bubble:  lvt05
		 *     return:  lvt05c-3cpv
		 * @param bubble
		 * @param bmcFqdn
		 * @return
		 */
		private static String generateHostName(String bubble, String bmcFqdn) {
			String bmcHostName = StringUtils.substringBefore(bmcFqdn, "-sp");
			return bubble + "c-" + StringUtils.substringAfter(bmcHostName, "-");
		}
	}

	@XmlRootElement
	@JsonIgnoreProperties(ignoreUnknown=true)
	@JsonSerialize(include=Inclusion.NON_NULL)
	public static class DriverInfo {
		private String kernel;
		private String initrd;
		private String ipmiAddress;
		private String ipmiUserName;
		private String ipmiPassword;
		private String tftpProxyEndpoint;
		@XmlElement(name="deploy_kernel")
		public String getKernel() {
			return kernel;
		}
		public void setKernel(String kernel) {
			this.kernel = kernel;
		}
		@XmlElement(name="deploy_ramdisk")
		public String getInitrd() {
			return initrd;
		}
		public void setInitrd(String initrd) {
			this.initrd = initrd;
		}
		@XmlElement(name="ipmi_address")
		public String getIpmiAddress() {
			return ipmiAddress;
		}
		public void setIpmiAddress(String ipmiAddress) {
			this.ipmiAddress = ipmiAddress;
		}
		@XmlElement(name="ipmi_username")
		public String getIpmiUserName() {
			return ipmiUserName;
		}
		public void setIpmiUserName(String ipmiUserName) {
			this.ipmiUserName = ipmiUserName;
		}
		@XmlElement(name="ipmi_password")
		public String getIpmiPassword() {
			return ipmiPassword;
		}
		public void setIpmiPassword(String ipmiPassword) {
			this.ipmiPassword = ipmiPassword;
		}
		@XmlElement(name="tftp_proxy_endpoint")
		public String getTftpProxyEndpoint() {
			return tftpProxyEndpoint;
		}
		public void setTftpProxyEndpoint(String tftpProxyEndpoint) {
			this.tftpProxyEndpoint = tftpProxyEndpoint;
		}
	}

	@XmlRootElement
	@JsonIgnoreProperties(ignoreUnknown=true)
	@JsonSerialize(include=Inclusion.NON_NULL)
	public static class NodeProperties {
		private int numOfCores;
		private long ramSize;
		private int diskSize = 1024;
		private String cpuArch = "x86_64";
		private String serial;
		private String model;
		private String manufacturer;
		private String faultDomain;
		private String reservedResource;
		private String hostName;
		private String assetId;
		private boolean vrf;
		private boolean flipVlan;
		private String vpc;
		private String ownerType;
		private String ownerName;
		private String location;

		public String getModel() {
			return model;
		}
		public void setModel(String model) {
			this.model = model;
		}
		public String getManufacturer() {
			return manufacturer;
		}
		public void setManufacturer(String manufacturer) {
			this.manufacturer = manufacturer;
		}
		@XmlElement(name="fault_domain")
		public String getFaultDomain() {
			return faultDomain;
		}
		public void setFaultDomain(String location) {
			this.faultDomain = location;
		}
		@XmlElement(name="cpus")
		public int getNumOfCores() {
			return numOfCores;
		}
		public void setNumOfCores(int numOfCores) {
			this.numOfCores = numOfCores;
		}
		@XmlElement(name="memory_mb")
		public long getRamSize() {
			return ramSize;
		}
		public void setRamSize(long ramSize) {
			this.ramSize = ramSize;
		}
		@XmlElement(name="local_gb")
		public int getDiskSize() {
			return diskSize;
		}
		public void setDiskSize(int diskSize) {
			this.diskSize = diskSize;
		}
		@XmlElement(name="cpu_arch")
		public String getCpuArch() {
			return cpuArch;
		}
		public void setCpuArch(String cpuArch) {
			this.cpuArch = cpuArch;
		}
		public String getSerial() {
			return serial;
		}
		public void setSerial(String serial) {
			this.serial = serial;
		}
		@XmlElement(name="host_name")
		public String getHostName() {
			return hostName;
		}
		public void setHostName(String hostName) {
			this.hostName = hostName;
		}
		@XmlElement(name="asset_id")
		public String getAssetId() {
			return assetId;
		}
		public void setAssetId(String assetId) {
			this.assetId = assetId;
		}
		public boolean isVrf() {
			return vrf;
		}
		public void setVrf(Boolean vrf) {
			if(vrf != null) {
				this.vrf = vrf;
			}
		}
		@XmlElement(name="flip_vlan")
		public boolean isFlipVlan() {
			return flipVlan;
		}
		public void setFlipVlan(boolean flipVlan) {
			this.flipVlan = flipVlan;
		}
		public String getVpc() {
			return vpc;
		}
		public void setVpc(String vpc) {
			if(StringUtils.isNotBlank(vpc)) {
				this.vpc = vpc;
			}
		}
		@XmlElement(name="reserved_resource")
		public String getReservedResource() {
			return reservedResource;
		}
		public void setReservedResource(String reservedResource) {
			this.reservedResource = reservedResource;
		}
		@XmlElement(name="owner_type")
		public String getOwnerType() {
			return ownerType;
		}
		public void setOwnerType(String ownerType) {
			this.ownerType = ownerType;
		}
		@XmlElement(name="owner_name")
		public String getOwnerName() {
			return ownerName;
		}
		public void setOwnerName(String ownerName) {
			this.ownerName = ownerName;
		}
		public String getLocation() {
			return location;
		}
		public void setLocation(String location) {
			this.location = location;
		}
	}

	@XmlRootElement
	@JsonIgnoreProperties(ignoreUnknown=true)
	public static class Port {
		private String address;
		private String nodeUuid;
		private String uuid;
		private Map<String, Object> extra;
		public String getAddress() {
			return address;
		}
		public void setAddress(String address) {
			this.address = address;
		}
		@XmlElement(name="node_uuid")
		public String getNodeUuid() {
			return nodeUuid;
		}
		public void setNodeUuid(String nodeUuid) {
			this.nodeUuid = nodeUuid;
		}
		public String getUuid() {
			return uuid;
		}
		public void setUuid(String uuid) {
			this.uuid = uuid;
		}
		public Map<String, Object> getExtra() {
			return extra;
		}
		public void setExtra(Map<String, Object> extra) {
			this.extra = extra;
		}
		public void addExtra(String key, Object value) {
			if(extra == null) {
				extra = new HashMap<String, Object>();
			}
			extra.put(key, value);
		}

		public static Port newPort(String nodeUuid, String mac, int ifIndex, String netUuid, String bridgeGroupId) {
			Port port = new Port();
			port.setAddress(mac);
			port.setNodeUuid(nodeUuid);
			port.addExtra("index", ifIndex);
			if(netUuid != null) {
				port.addExtra("net_id", netUuid);
			}
			if(bridgeGroupId != null) {
				port.addExtra("bridge_group_id", bridgeGroupId);
			}
			return port;
		}
	}

	public static enum PowerState {
		on, off
	}
}