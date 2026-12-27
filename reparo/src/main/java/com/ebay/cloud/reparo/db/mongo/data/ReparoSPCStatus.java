package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Indexed;

@Entity("reparospcstatus")
public class ReparoSPCStatus {
    @Indexed
    private Date requestDate;

    private String az;
    private String item;
    private String message;
    private String errorCode;
    private boolean success;
    private String url;
    private String id;
    
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public Date getRequestDate() {
        return requestDate;
    }

    public void setRequestDate(Date requestDate) {
        this.requestDate = requestDate;
    }

    public String getAz() {
        return az;
    }

    public void setAz(String az) {
        this.az = az;
    }

    public String getItem() {
        return item;
    }

    public void setItem(String item) {
        this.item = item;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    @Override
    public String toString() {
        return "ReparoSPCStatus [requestDate=" + requestDate + ", az=" + az + ", item=" + item + ", message=" + message
                + ", errorCode=" + errorCode + ", success=" + success + ", url=" + url + ", id=" + id + "]";
    }
    
}
