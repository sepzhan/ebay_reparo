package com.ebay.cloud.reparo.heatmap.disk;

import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Alert;

public class DiskAlert  extends Alert{

	private String faultyMsg;
	
	public DiskAlert(String target, String item) {
		super(target, MetricType.DISK_METRIC.getType(), item);
	}
	
	
	public void setFaultyMessage(String errorMsg){
		faultyMsg = errorMsg;
	}
	
	public String getFaultyMsg(){
		return faultyMsg;
	}

}
