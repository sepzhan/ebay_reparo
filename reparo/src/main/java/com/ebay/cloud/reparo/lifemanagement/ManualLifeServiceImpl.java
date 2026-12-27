package com.ebay.cloud.reparo.lifemanagement;

import java.util.Arrays;
import java.util.Date;
import java.util.List;

import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.lifemanagement.LifeStatusDetail.Operation;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.util.LOG;


public class ManualLifeServiceImpl implements LifeService{

	@Override
	public boolean addLifeStatusRecord(String assetId, String operation, Operation operationType, LCMState lcmState, Boolean result,String detail) {
		try {
			String operationName = operation;
			LifeStatusDetail lifeStatusDetail;
			if(null == operationType || Operation.JOB.equals(operationType)|| Validator.isReparoJob(operation)){
				operationName = JobUtil.getJobName(operation);
				lifeStatusDetail = new LifeStatusDetail(assetId);
			}else{
				lifeStatusDetail = new LifeStatusDetail();
				lifeStatusDetail.setOperationType(operationType);
				lifeStatusDetail.setAssetid(assetId);
			}
			
			lifeStatusDetail.setLcmState(lcmState);
			lifeStatusDetail.setOperationName(operationName);
			lifeStatusDetail.setOperationResult(result);
			lifeStatusDetail.setOperationDetail(detail);
			if(AssetLifeAccess.insertAssetLifeStatus(lifeStatusDetail)){
				LOG.INFO(ManualLifeServiceImpl.class, "add asset life status success");
				return true;
			}else{
				LOG.INFO(ManualLifeServiceImpl.class, "add asset life status fail");
				return false;
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, "error happens when add life status to db");
		}
		return false;
		
	}

	@Override
	public List<LifeStatusDetail> getLifeStatusRecord(String assetId, Boolean last, LCMState status, String operationName, Operation operationType ,Integer limit,String start,String endate) {
		if(null == assetId || (null != limit && limit <= 0)) return null;
		
		List<LifeStatusDetail> lifeStatusDetails = AssetLifeAccess.getAssetLifeStatus(assetId, status, operationName,operationType, limit,start,endate);
		if(null != lifeStatusDetails && !lifeStatusDetails.isEmpty()){
			if(null != last && last){
				return Arrays.asList(lifeStatusDetails.get(0));
			}else{
				return lifeStatusDetails;
			}
		}
		return null;
		
	}
	
	

    @Override
    public List<LifeStatusDetail> getRecentFaultyAssets(String startDate, String endDate) {
        return AssetLifeAccess.getRecentFaultyAssets(startDate, endDate);
    }

}
