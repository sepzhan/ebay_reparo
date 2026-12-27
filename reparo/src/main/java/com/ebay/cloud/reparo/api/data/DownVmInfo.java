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
@XmlType(name = "DownVmInfo", propOrder = {
		"downVm"
})
public class DownVmInfo implements Serializable {

	private static final long serialVersionUID = 331414584695699374L;

	@XmlElement(required=true)
	private String downVm;

	public String getDownVm() {
		return downVm;
	}

	public void setDownVm(String downVm) {
		this.downVm = downVm;
	}
	
}
