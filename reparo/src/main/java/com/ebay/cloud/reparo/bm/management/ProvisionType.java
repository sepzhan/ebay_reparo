package com.ebay.cloud.reparo.bm.management;

public enum ProvisionType {

	CREATE_SEVER("createServer"),REBOOT_SERVER("rebootServer"),DELETE_SERVER("deleteServer"),
	REIMAGE_SERVER("reimageServer"),SHRINK_POOL("shrinkPool"),SERVER_STATUS("serverStatus"),
	DISK_REMEDIATION("diskRemediation"),MAINTENANCE_WINDOW("maintenanceWindow"),POWER_OFF("powerOff"),SHUTDOWN_PODS("shutdownPods"),
	START_PODS("startPods"),CORDON_STATUS("cordonStatus"),DRAIN_STATUS("drainStatus"),
	GET_SPEC("getSpec"),GET_METADATA("getMetadata"),GET_POD("getPod"), GET_ADB_LIST("getAdbList"), GET_ADB_STATUS("getAdbStatus"), GET_SECRET("getSecret");
	private String type;
	private ProvisionType(String type){
		this.type = type;
	}
	public String getType(){
		return this.type;
	}
}
