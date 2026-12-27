package com.ebay.cloud.reparo.nova.phantom;

public class Action {
	
	private String not_connected_nsx;
	
	private String no_ovs;
	
	private String hostgroup_inconsistency;
	
	private String not_registered_in_nsx;

	public String getNot_connected_nsx() {
		return not_connected_nsx;
	}

	public void setNot_connected_nsx(String not_connected_nsx) {
		this.not_connected_nsx = not_connected_nsx;
	}

	public String getNo_ovs() {
		return no_ovs;
	}

	public void setNo_ovs(String no_ovs) {
		this.no_ovs = no_ovs;
	}

	public String getHostgroup_inconsistency() {
		return hostgroup_inconsistency;
	}

	public void setHostgroup_inconsistency(String hostgroup_inconsistency) {
		this.hostgroup_inconsistency = hostgroup_inconsistency;
	}

	public String getNot_registered_in_nsx() {
		return not_registered_in_nsx;
	}

	public void setNot_registered_in_nsx(String not_registered_in_nsx) {
		this.not_registered_in_nsx = not_registered_in_nsx;
	}
	
}
