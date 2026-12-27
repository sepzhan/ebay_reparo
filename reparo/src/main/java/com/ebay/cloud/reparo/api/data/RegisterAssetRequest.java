package com.ebay.cloud.reparo.api.data;

import java.io.Serializable;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlRootElement;
import javax.xml.bind.annotation.XmlType;


@XmlRootElement
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "RegisterAssetRequest", propOrder = {
    "assetInfo"
})
public class RegisterAssetRequest implements Serializable{

	private static final long serialVersionUID = 3533101292042125839L;

	public RegisterAssetRequest(){}
	
	private String assetInfo;

	public void setAssetInfo(String assetInfo) {
		this.assetInfo = assetInfo;
	}

	public String getAssetInfo() {
		return assetInfo;
	}
}
