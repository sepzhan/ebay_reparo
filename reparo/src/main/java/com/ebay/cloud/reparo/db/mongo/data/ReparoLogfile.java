package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Indexed;

@Entity("reparologfile")
public class ReparoLogfile {
    @Indexed
    private String assetId;
    private String oid;
    private String rackId;
    
    @Indexed
    private Date createDate;
    
    @Indexed
    private String type;
    
    @Indexed
    private boolean success;
    
    private String errorMessage;
    
    private String detail;
    
    
    public String getOid() {
		return oid;
	}
	public void setOid(String oid) {
		this.oid = oid;
	}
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
    public Date getCreateDate() {
        return createDate;
    }
    public void setCreateDate(Date createDate) {
        this.createDate = createDate;
    }
    public String getType() {
        return type;
    }
    public void setType(String testType) {
        this.type = testType;
    }
    public boolean isSuccess() {
        return success;
    }
    public void setSuccess(boolean success) {
        this.success = success;
    }
    public String getErrorMessage() {
        return errorMessage;
    }
    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
    public String getDetail() {
        return detail;
    }
    public void setDetail(String detail) {
        this.detail = detail;
    }
    
    @Override
    public String toString() {
        return "ReparoLogfile [assetId=" + assetId + ", rackId=" + rackId + ", createDate=" + createDate + ", testType="
                + type + ", success=" + success + ", errorMessage=" + errorMessage + ", detail=" + (detail == null ? null : (detail.length() > 50 ? detail.substring(0, 50) : detail)) + "]";
    }
}
