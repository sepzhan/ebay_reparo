package com.ebay.cloud.reparo.db.cloudnative;

import java.sql.Date;

import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType;

public class CloudNativeAssetDo {
	private String assetId;
	private String rackId;
	private String fqdn;
	private CloudNativeTagType cloudNative;
	private String computeType;
	private String reservedResource;
	private String sku;
	private String serial;
	private String tag;
	private Integer deleted;
	private Date createTime;
	private Date updateTime;

	public String getAssetId() {
		return assetId;
	}

	public void setAssetId(String assetId) {
		this.assetId = assetId;
	}

	public String getRackId() {
		return rackId;
	}

	public void setRackId(String rackId) {
		this.rackId = rackId;
	}

	public CloudNativeTagType getCloudNative() {
		return cloudNative;
	}

	public void setCloudNative(CloudNativeTagType cloudNative) {
		this.cloudNative = cloudNative;
	}

	public Integer getDeleted() {
		return deleted;
	}

	public void setDeleted(Integer deleted) {
		this.deleted = deleted;
	}

	public Date getCreateTime() {
		return createTime;
	}

	public void setCreateTime(Date createTime) {
		this.createTime = createTime;
	}

	public Date getUpdateTime() {
		return updateTime;
	}

	public void setUpdateTime(Date updateTime) {
		this.updateTime = updateTime;
	}

	public String getFqdn() {
		return fqdn;
	}

	public void setFqdn(String fqdn) {
		this.fqdn = fqdn;
	}

	public String getComputeType() {
		return computeType;
	}

	public void setComputeType(String computeType) {
		this.computeType = computeType;
	}

	public String getReservedResource() {
		return reservedResource;
	}

	public void setReservedResource(String reservedResource) {
		this.reservedResource = reservedResource;
	}

	public String getSku() {
		return sku;
	}

	public void setSku(String sku) {
		this.sku = sku;
	}

	public String getSerial() {
		return serial;
	}

	public void setSerial(String serial) {
		this.serial = serial;
	}

	public String getTag() {
		return tag;
	}

	public void setTag(String tag) {
		this.tag = tag;
	}

}
