package com.ebay.cloud.reparo.lifemanagement;

public class GpuAuditRackRow {
	private String rackId;
	private Long assetCount;
	private Long healthyCount;

	public String getRackId() {
		return rackId;
	}

	public void setRackId(String rackId) {
		this.rackId = rackId;
	}

	public Long getAssetCount() {
		return assetCount;
	}

	public void setAssetCount(Long assetCount) {
		this.assetCount = assetCount;
	}

	public Long getHealthyCount() {
		return healthyCount;
	}

	public void setHealthyCount(Long healthyCount) {
		this.healthyCount = healthyCount;
	}
}
