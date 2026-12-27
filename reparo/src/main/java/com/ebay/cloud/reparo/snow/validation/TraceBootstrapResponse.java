package com.ebay.cloud.reparo.snow.validation;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlRootElement;

import com.ebay.marketplace.services.AckValue;

@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
public class TraceBootstrapResponse {

	public TraceBootstrapResponse(){};
	
	protected AckValue ack;
	protected String jobId;
	protected String errorMessage;
	
	public AckValue getAck() {
		return ack;
	}
	public void setAck(AckValue ack) {
		this.ack = ack;
	}
	public String getJobId() {
		return jobId;
	}
	public void setJobId(String jobId) {
		this.jobId = jobId;
	}
	public String getErrorMessage() {
		return errorMessage;
	}
	public void setErrorMessage(String errMessage) {
		this.errorMessage = errMessage;
	}
	
	public String toString(){
		return "Ack: "+ack.toString()+" jobId: "+jobId+" errorMessage: "+errorMessage;
	}

	
}
