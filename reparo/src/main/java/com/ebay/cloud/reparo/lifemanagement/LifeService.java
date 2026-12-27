package com.ebay.cloud.reparo.lifemanagement;

import java.util.List;

import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;


public interface LifeService {
	public boolean addLifeStatusRecord(String assetId,String operation,Operation operationType,LCMState lcmState, Boolean success,String detail);
	public List<LifeStatusDetail> getLifeStatusRecord(String assetId,Boolean last, LCMState status, String operationName,Operation operationType, Integer limit,String start,String endate);
	public List<LifeStatusDetail> getRecentFaultyAssets(String startDate, String endDate);
}
