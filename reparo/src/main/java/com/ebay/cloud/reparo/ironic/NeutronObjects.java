package com.ebay.cloud.reparo.ironic;

import java.util.ArrayList;
import java.util.List;

import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;

import org.codehaus.jackson.annotate.JsonIgnoreProperties;
import org.codehaus.jackson.map.annotate.JsonSerialize;
import org.codehaus.jackson.map.annotate.JsonSerialize.Inclusion;

public class NeutronObjects {
	@XmlRootElement
	@JsonIgnoreProperties(ignoreUnknown=true)
	@JsonSerialize(include=Inclusion.NON_NULL)
	public static class PhysicalNetwork {
		private String tenantId;
		private String id;
		private String name;
		@XmlElement(name="tenant_id")
		public String getTenantId() {
			return tenantId;
		}
		public void setTenantId(String tenantId) {
			this.tenantId = tenantId;
		}
		public String getId() {
			return id;
		}
		public void setId(String id) {
			this.id = id;
		}
		public String getName() {
			return name;
		}
		public void setName(String name) {
			this.name = name;
		}
	}

	@XmlRootElement
	public static class PhysicalNetworks {
		private List<PhysicalNetwork> physicalNetworks;

		@XmlElement(name="physical_networks")
		public List<PhysicalNetwork> getPhysicalNetworks() {
			return physicalNetworks;
		}

		public void setPhysicalNetworks(List<PhysicalNetwork> physicalNetworks) {
			this.physicalNetworks = physicalNetworks;
		}

		public void add(String networkName) {
			if(this.physicalNetworks == null) {
				this.physicalNetworks = new ArrayList<PhysicalNetwork>();
			}
			PhysicalNetwork network = new PhysicalNetwork();
			network.setName(networkName);
			this.physicalNetworks.add(network);
		}
	}

	@XmlRootElement
	@JsonSerialize(include=Inclusion.NON_NULL)
	public static class Segment {
		private String id;
		private String networkId;
		private String physicalNetworkId;
		private int segmentationId;
		private String networkType;

		public String getId() {
			return id;
		}
		public void setId(String id) {
			this.id = id;
		}
		@XmlElement(name="network_id")
		public String getNetworkId() {
			return networkId;
		}
		public void setNetworkId(String networkId) {
			this.networkId = networkId;
		}
		@XmlElement(name="physical_network")
		public String getPhysicalNetworkId() {
			return physicalNetworkId;
		}
		public void setPhysicalNetworkId(String physicalNetworkId) {
			this.physicalNetworkId = physicalNetworkId;
		}
		@XmlElement(name="segmentation_id")
		public int getSegmentationId() {
			return segmentationId;
		}
		public void setSegmentationId(int segmentationId) {
			this.segmentationId = segmentationId;
		}
		@XmlElement(name="network_type")
		public String getNetworkType() {
			return networkType;
		}
		public void setNetworkType(String networkType) {
			this.networkType = networkType;
		}
	}

	@XmlRootElement
	public static class Segments {
		private List<Segment> segments;

		public List<Segment> getSegments() {
			return segments;
		}

		public void setSegments(List<Segment> segments) {
			this.segments = segments;
		}
	}

	@XmlRootElement
	@JsonSerialize(include=Inclusion.NON_NULL)
	public static class HostBinding {
		private String id;
		private String hostName;
		private String externalId;
		private String physicalNetworkId;
		private String vlanMode;
		private String macAddress;
		private List<SegmentBinding> segmentBindings;

		public static HostBinding newInstance(String hostName, String externalId, String physicalNetworkId,
				String vlanMode, String routedNetworkId, String mac, boolean nativeVlan) {
			HostBinding binding = new HostBinding();
			binding.setHostName(hostName);
			binding.setExternalId(externalId);
			binding.setPhysicalNetworkId(physicalNetworkId);
			binding.setMacAddress(mac);
			binding.setVlanMode(vlanMode);
			binding.addSegmentBinding(routedNetworkId, nativeVlan);
			return binding;
		}

		public String getId() {
			return id;
		}

		public void setId(String id) {
			this.id = id;
		}

		@XmlElement(name="hostname")
		public String getHostName() {
			return hostName;
		}
		public void setHostName(String hostName) {
			this.hostName = hostName;
		}
		@XmlElement(name="external_id")
		public String getExternalId() {
			return externalId;
		}
		public void setExternalId(String externalId) {
			this.externalId = externalId;
		}
		@XmlElement(name="physical_network_id")
		public String getPhysicalNetworkId() {
			return physicalNetworkId;
		}
		public void setPhysicalNetworkId(String physicalNetworkId) {
			this.physicalNetworkId = physicalNetworkId;
		}
		@XmlElement(name="vlan:mode")
		public String getVlanMode() {
			return vlanMode;
		}
		public void setVlanMode(String vlanMode) {
			this.vlanMode = vlanMode;
		}
		@XmlElement(name="mac_address")
		public String getMacAddress() {
			return macAddress;
		}
		public void setMacAddress(String macAddress) {
			this.macAddress = macAddress;
		}
		@XmlElement(name="segment_bindings")
		public List<SegmentBinding> getSegmentBindings() {
			return segmentBindings;
		}
		public void setSegmentBindings(List<SegmentBinding> segmentBindings) {
			this.segmentBindings = segmentBindings;
		}

		public void addSegmentBinding(String segmentId, boolean nativeVlan) {
			if(segmentBindings == null) {
				segmentBindings = new ArrayList<SegmentBinding>();
			}
			segmentBindings.add(new SegmentBinding(segmentId, nativeVlan));
		}
	}

	@XmlRootElement
	public static class HostBindings {
		private List<HostBinding> hostBindings;

		@XmlElement(name="host_bindings")
		public List<HostBinding> getHostBindings() {
			return hostBindings;
		}

		public void setHostBindings(List<HostBinding> hostBindings) {
			this.hostBindings = hostBindings;
		}
	}

	@XmlRootElement
	public static class SegmentBinding {
		private String segmentId;
		private String networkId;
		private boolean nativeVlan;

		public SegmentBinding() {}

		public SegmentBinding(String id, boolean nativeVlan) {
			this.networkId = id;
			this.nativeVlan = nativeVlan;
		}
		@XmlElement(name="segment_id")
		public String getSegmentId() {
			return segmentId;
		}
		public void setSegmentId(String segmentId) {
			this.segmentId = segmentId;
		}
		@XmlElement(name="network_id")
		public String getNetworkId() {
			return networkId;
		}
		public void setNetworkId(String networkId) {
			this.networkId = networkId;
		}
		@XmlElement(name="vlan:is_native")
		public boolean isNativeVlan() {
			return nativeVlan;
		}
		public void setNativeVlan(boolean nativeVlan) {
			this.nativeVlan = nativeVlan;
		}
	}
}