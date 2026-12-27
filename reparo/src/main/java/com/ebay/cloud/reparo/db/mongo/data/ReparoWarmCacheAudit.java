package com.ebay.cloud.reparo.db.mongo.data;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

import java.util.Date;

@Entity("reparowarmcacheaudit")
public class ReparoWarmCacheAudit {
    @Indexed
    private Date auditDate;
    private String assetid;
    private String jobid;
    private String result;
    @Id
    private String id;
    
    public Date getAuditDate() {
        return auditDate;
    }
    public void setAuditDate(Date auditDate) {
        this.auditDate = auditDate;
    }
    public String getAssetid() {
        return assetid;
    }
    public void setAssetid(String assetid) {
        this.assetid = assetid;
    }
    public String getJobid() {
        return jobid;
    }
    public void setJobid(String jobid) {
        this.jobid = jobid;
    }
    public String getResult() {
        return result;
    }
    public void setResult(String result) {
        this.result = result;
    }
    public String getId() {
        return id;
    }
    public void setId(String id) {
        this.id = id;
    }

}
