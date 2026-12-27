/**
 * 
 */
package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;

/**
 * @author wennhe
 *
 */
@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "RegDriftInfo", propOrder = {
		"drifts"
})
public class RegDriftInfo implements Serializable{

	private static final long serialVersionUID = 331414584695699374L;

	@XmlElement(required=true)
	private String drifts;

	public String getDrifts() {
		return drifts;
	}

	public void setDrifts(String drifts) {
		this.drifts = drifts;
	}
	
}
