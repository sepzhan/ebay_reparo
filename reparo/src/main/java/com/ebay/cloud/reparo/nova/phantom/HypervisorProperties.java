package com.ebay.cloud.reparo.nova.phantom;

public class HypervisorProperties {

    private boolean disabled;
    private String[] host_aggregates;
    private String ovs_version;
    private String mgmt_address;

    public HypervisorProperties() { }

	public boolean isDisabled() {
		return disabled;
	}

	public void setDisabled(boolean disabled) {
		this.disabled = disabled;
	}

	public String[] getHost_aggregates() {
		return host_aggregates;
	}

	public void setHost_aggregates(String[] host_aggregates) {
		this.host_aggregates = host_aggregates;
	}

	public String getOvs_version() {
		return ovs_version;
	}

	public void setOvs_version(String ovs_version) {
		this.ovs_version = ovs_version;
	}

	public String getMgmt_address() {
		return mgmt_address;
	}

	public void setMgmt_address(String mgmt_address) {
		this.mgmt_address = mgmt_address;
	}
   
}
