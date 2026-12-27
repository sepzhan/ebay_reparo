package com.ebay.cloud.reparo.db.mongo.data;

import java.util.Date;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Indexed;


@Entity("skuperformancebaseline")
public class SkuPerformanceBaseline extends com.ebay.cloud.reparo.api.data.Entity{
		
	private static final long serialVersionUID = -2484922403390031907L;

	@Indexed
	private String sku;
	
	private float linpackScore;
	
	private Date updateDate;

	public SkuPerformanceBaseline(String service, String type, String name) {
		super(service, type, name);
	}
	
	public SkuPerformanceBaseline(){
		super("skuperformancebaseline", null, null);
	}
	

	public Date getUpdateDate() {
		return updateDate;
	}

	public void setUpdateDate(Date updateDate) {
		this.updateDate = updateDate;		
	}

	public String getSku() {
		return sku;
	}

	public void setSku(String sku) {
		this.sku = sku;
	}

	public float getLinpackScore() {
		return linpackScore;
	}

	public void setLinpackScore(float linpackScore) {
		this.linpackScore = linpackScore;
	}

	public static long getSerialversionuid() {
		return serialVersionUID;
	}

	

	
	

	
	
	

}
