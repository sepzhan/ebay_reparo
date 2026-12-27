package com.ebay.cloud.reparo.api.data;

import java.sql.Timestamp;
import java.util.Date;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.Response.Status;
import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlType;
import org.apache.commons.lang3.StringUtils;
import com.ebay.cloud.reparo.api.data.IaasErrorMessage.IaasError;
import com.ebay.cloud.reparo.api.data.IaasJobStatus.ExecutionStatus;
import com.ebay.cloud.reparo.api.data.IaasJobStatus.JobId;
import com.ebay.cloud.reparo.jobs.JobConstants;
 
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "RegisterAssetResponse", propOrder = {"ack", "service", "errorMessage", "version", "timestamp",
    "jobStatus"
})
public class RegisterAssetResponse {
    @XmlElement(required = true)
    protected IaasJobStatus jobStatus;
    @XmlElement(required = true)
    protected String ack;
    @XmlElement(required = true)
    protected IaasErrorMessage errorMessage;
    protected String version;
    protected Timestamp timestamp;
    protected String service;
    
    public String getService() {
		return service;
	}
	public void setService(String service) {
		this.service = service;
	}
	public IaasJobStatus getJobStatus() {
        return jobStatus;
    }
    public void setJobStatus(IaasJobStatus value) {
        this.jobStatus = value;
    } 
    public String getAck() {
        return ack;
    }
    public void setAck(String value) {
        this.ack = value;
    }
    public IaasErrorMessage getErrorMessage() {
        return errorMessage;
    }
    public void setErrorMessage(IaasErrorMessage value) {
        this.errorMessage = value;
    }
    public String getVersion() {
        return version;
    }
    public void setVersion(String value) {
        this.version = value;
    }
    public Timestamp getTimestamp() {
        return timestamp;
    }
    public void setTimestamp(Timestamp timestamp2) {
        this.timestamp = timestamp2;
    }
    
    public Response ResponseInIaasFormat(String jobid, String errorMsg, PaasResponse r) {
    	RegisterAssetResponseParent responseparent = new RegisterAssetResponseParent();
    	RegisterAssetResponse response = new RegisterAssetResponse();
    	response.setVersion("1.0.0");
    	response.setService("Reparo");
    	Date date = new Date();
    	response.setTimestamp(new Timestamp(date.getTime()));
    	if (StringUtils.isNotBlank(jobid)) {
    		response.setAck("Success");
            IaasJobStatus status = new IaasJobStatus();
            JobId id = new JobId();
            id.setId(jobid);
            status.setJobId(id);
            status.setName(jobid);
            status.setOwner(r.getUser() != null ? r.getUser() : "anonymous");
            status.setExecutionStatus(ExecutionStatus.SCHEDULED);
            status.setStatusLevel("JOB");
            status.setPercentComplete(0);
            response.setJobStatus(status);
    	} else {
    		if(StringUtils.isNotBlank(errorMsg)){
    			response.setAck("Failure");
        		IaasError err = new IaasError(JobConstants.REGISTER_ASSET_INVALID_OWNER_ERROR, "Reparo", "Scheduler", "Error", "System", errorMsg, "ServiceException");
    			IaasErrorMessage emsg = new IaasErrorMessage();
    			emsg.setError(err);
    			response.setErrorMessage(emsg);
    		}
    	}
    	responseparent.setRegisterAssetResponse(response);

        return Response.status(Status.fromStatusCode(PaasStatus.OK))
        	.type(MediaType.APPLICATION_JSON)
        	.entity(responseparent).build();
    }
}
 