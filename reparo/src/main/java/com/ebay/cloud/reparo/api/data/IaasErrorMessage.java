package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;
import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

public class IaasErrorMessage implements Serializable {
    private static final long serialVersionUID = 6331544454426378629L;
    private IaasError error;    
    public IaasError getError() {
        return error;
    } 
    @XmlElement
    public void setError(IaasError error) {
        this.error = error;
    }

    @XmlRootElement
    @XmlAccessorType(XmlAccessType.FIELD)@ XmlType(name = "Error", propOrder = {
    	    "errorId", "domain", "subdomain", "severity", "category", "percentComplete", "message", "exceptionId"
    	})
    public static class IaasError {
        private String errorId;
        private String domain;
        private String subdomain;
        private String severity;
        private String category;
        private String message;
        private String exceptionId;

        public IaasError(String errorId, String domain, String subdomain, String severity, String category, String message, String exceptionId) {
        	this.errorId = errorId;
        	this.domain = domain;
        	this.subdomain = subdomain;
        	this.severity = severity;
        	this.category = category;
        	this.message = message;
        	this.exceptionId = exceptionId;
        }
        public String getErrorId() {
            return errorId;
        }
        @XmlElement
        public void setErrorId(String errorId) {
            this.errorId = errorId;
        }
        public String getDomain() {
            return domain;
        }
        @XmlElement
        public void setDomain(String domain) {
            this.domain = domain;
        }
        public String getSubdomain() {
            return subdomain;
        }
        @XmlElement
        public void setSubdomain(String subdomain) {
            this.subdomain = subdomain;
        }
        public String getSeverity() {
            return severity;
        }
        @XmlElement
        public void setSeverity(String severity) {
            this.severity = severity;
        }
        public String getCategory() {
            return category;
        }
        @XmlElement
        public void setCategory(String category) {
            this.category = category;
        }
        public String getMessage() {
            return message;
        }
        @XmlElement
        public void setMessage(String message) {
            this.message = message;
        }
        public String getExceptionId() {
            return exceptionId;
        }
        @XmlElement
        public void setExceptionId(String exceptionId) {
            this.exceptionId = exceptionId;
        }
    }
}
