package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;
import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlEnum;
import javax.xml.bind.annotation.XmlEnumValue;
import javax.xml.bind.annotation.XmlType;

@XmlAccessorType(XmlAccessType.FIELD)@ XmlType(name = "JobStatus", propOrder = {
	    "jobId", "name", "created", "owner", "executionStatus", "percentComplete", "result", "correlationId", "statusLevel"
	})
public class IaasJobStatus implements Serializable {
    private static final long serialVersionUID = -3867062775774925717L;
    private JobId jobId;
    private String name;
    private String created;
    private String owner;
    private ExecutionStatus executionStatus;
    private Integer percentComplete;
    private String result;
    private String statusLevel;
    private String correlationId;
    
    public String getCorrelationId() {
        return correlationId;
    }
    @XmlElement
    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }
    public JobId getJobId() {
        return jobId;
    }
    @XmlElement
    public void setJobId(JobId jobId) {
        this.jobId = jobId;
    }
    public String getName() {
        return name;
    }
    @XmlElement
    public void setName(String name) {
        this.name = name;
    }
    public String getCreated() {
        return created;
    }
    @XmlElement
    public void setCreated(String created) {
        this.created = created;
    }
    public String getOwner() {
        return owner;
    }
    @XmlElement
    public void setOwner(String owner) {
        this.owner = owner;
    }
    public ExecutionStatus getExecutionStatus() {
        return executionStatus;
    }
    @XmlElement
    public void setExecutionStatus(ExecutionStatus executionStatus) {
        this.executionStatus = executionStatus;
    }
    public Integer getPercentComplete() {
        return percentComplete;
    }
    @XmlElement
    public void setPercentComplete(Integer percentComplete) {
        this.percentComplete = percentComplete;
    }
    public String getResult() {
        return result;
    }
    @XmlElement
    public void setResult(String result) {
        this.result = result;
    }
    public String getStatusLevel() {
        return statusLevel;
    }
    @XmlElement
    public void setStatusLevel(String statusLevel) {
        this.statusLevel = statusLevel;
    }

    public static class JobId {
        private String id;
        public String getId() {
            return id;
        }
        @XmlElement
        public void setId(String id) {
            this.id = id;
        }
    }

    @XmlEnum
    public enum ExecutionStatus {
    	@XmlEnumValue("RUNNING")
        RUNNING,
        @XmlEnumValue("FAILED")
        FAILED,
        @XmlEnumValue("COMPLETED")
        COMPLETED,
        @XmlEnumValue("SCHEDULED")
        SCHEDULED,
        @XmlEnumValue("CANCELLED")
        CANCELLED
    }
}