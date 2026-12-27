package com.ebay.cloud.reparo.db.cloudnative;

import java.sql.Date;

import com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType;

public class CloudNativeRackDo {
	private String rackId;
	private CloudNativeTagType cloudNative;
	private Integer deleted;
	private Date createTime;
	private Date updateTime;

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
}
