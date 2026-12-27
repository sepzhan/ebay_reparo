package com.ebay.cloud.reparo.lifemanagement;

import java.sql.Date;

import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.util.DateUtil;


public class LifeStatusDetail {

	public enum Operation{
		JOB,FUNCTION,OTHER;
	}
	
//	public enum LifeStatus{
//	
//		NOASSET,INCACHE,PROVISIONED,DOWNGRADED,AUTOFIX,NOMANAGED,ERROR, BREAKFIX, DOWN,UNKNOW;
//	}
	
	private String assetid;
	private Operation operationType;
	private LCMState lcmState;
	private String operationName;
	private Boolean operationResult;
	private String operationDetail;
	private Date updateTime;
	
	
	public LifeStatusDetail(String assetId){
		this.assetid = assetId;
		operationType = Operation.JOB;
		this.updateTime = new Date(System.currentTimeMillis());
	}
	public LifeStatusDetail(){
		this.updateTime = new Date(System.currentTimeMillis());
	}
	
	
	public String getAssetid() {
		return assetid;
	}
	public void setAssetid(String assetid) {
		this.assetid = assetid;
	}
	public Operation getOperationType() {
		return operationType;
	}
	public void setOperationType(Operation operationType) {
		this.operationType = operationType;
	}
	


	public LCMState getLcmState() {
		return lcmState;
	}
	public void setLcmState(LCMState lcmState) {
		this.lcmState = lcmState;
	}
	public String getOperationName() {
		return operationName;
	}


	public void setOperationName(String operationName) {
		this.operationName = operationName;
	}


	public Boolean getOperationResult() {
		return operationResult;
	}
	public void setOperationResult(Boolean operationResult) {
		this.operationResult = operationResult;
	}
	public String getOperationDetail() {
		return operationDetail;
	}


	public void setOperationDetail(String operationDetail) {
		this.operationDetail = operationDetail;
	}


	public Date getUpdateTime() {
		return updateTime;
	}
	public void setUpdateTime(Date updateTime) {
		this.updateTime = updateTime;
	}
	
	
	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into REPARO_ASSET_MANAGEMENT_HISTORY (assetid,lcmState,operationType,operationName,operationResult,operationDetail,updateTime) values (").
		append("'").append(assetid).append("',").
		append("'").append(lcmState+"").append("',").
		append("'").append(operationType+"").append("',").
		append("'").append(operationName).append("',").
		append(operationResult).append(",").
		append("'").append(operationDetail).append("',").
		append("'").append(DateUtil.formatLocal(updateTime)).append("'").append(")");
		return stringBuilder.toString();
				
	}
	
	public String toString(){
		return "[assetId:"+assetid+",operationType:"+operationType+",operationName:"+operationName+",updateTime:"+updateTime+",lcmState:"+lcmState+"]";
	}
}
