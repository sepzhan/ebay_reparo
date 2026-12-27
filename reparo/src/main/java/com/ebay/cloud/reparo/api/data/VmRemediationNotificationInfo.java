package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "VmRemediationNotificationInfo", propOrder = {
		"vmRemediationNotificationInfo"
})
public class VmRemediationNotificationInfo implements Serializable {

	private static final long serialVersionUID = 7870036425382841283L;

	@XmlElement(required=true)
	private String vmRemediationNotificationInfo;

	public String getVmRemediationNotificationInfo() {
		return vmRemediationNotificationInfo;
	}

	public void setVmRemediationNotificationInfo(String vmRemedaitionNotficationInfo) {
		this.vmRemediationNotificationInfo = vmRemedaitionNotficationInfo;
	}
	
}
