package com.ebay.cloud.reparo.controlplane;

public class BootTestMetrics {
	
	private String cell_id;
	private String vpc_name;
	private HealthStatus healthStatus;
	
	public String getCell_id() {
		return cell_id;
	}
	
	public void setCell_id(String cell_id) {
		this.cell_id = cell_id;
	}
	
	public String getVpc_name() {
		return vpc_name;
	}
	
	public void setVpc_name(String vpc_name) {
		this.vpc_name = vpc_name;
	}

	public HealthStatus getHealthStatus() {
		return healthStatus;
	}

	public void setHealthStatus(HealthStatus healthStatus) {
		this.healthStatus = healthStatus;
	}

}
