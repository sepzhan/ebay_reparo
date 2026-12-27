package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Indexed;


@Entity("diskmetric")
public class DiskMetric {
	
	@Indexed
	private Date createDate;
	
	@Indexed
	private String assetid;
	
	private String serverName;
	
	private String payload;

	public DiskMetric(){
		
	}
	
	public DiskMetric(String server,String report){
		this.serverName = server;
		this.payload = report;
		this.createDate = new Date();
	}

	public void setCreateDate(Date createDate) {
		this.createDate = createDate;
	}
	
	public Date getCreateDate() {
		return createDate;
	}

	public String getAssetid() {
		return assetid;
	}

	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}

	public String getPayload() {
		return payload;
	}

	public void setPayload(String payload) {
		this.payload = payload;
	}

	public String getServerName() {
		return serverName;
	}

	public void setServerName(String serverName) {
		this.serverName = serverName;
	}
	
	

}
