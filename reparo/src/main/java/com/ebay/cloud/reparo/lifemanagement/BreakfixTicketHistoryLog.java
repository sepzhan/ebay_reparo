package com.ebay.cloud.reparo.lifemanagement;

import java.sql.Date;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.util.DateUtil;


public class BreakfixTicketHistoryLog {

	public enum Operation{
		JOB,FUNCTION,OTHER;
	}
	
//	public enum LifeStatus{
//	
//		NOASSET,INCACHE,PROVISIONED,DOWNGRADED,AUTOFIX,NOMANAGED,ERROR, BREAKFIX, DOWN,UNKNOW;
//	}
	
	private String assetId;
	private String rackId;
	private String sku;
	private String ticketId;
	private String ticketNumber;
	private Date createTime;
	private Date auditTime;
	private String pendingStatus;
	private String computeType;
	private String ticketStatus;
	private String resolution;
	private String errorMessage;
	private int pendingDays;
	
	
	public BreakfixTicketHistoryLog(String assetId, String rackId, String sku, String ticketId, String ticketNumber,
			Date date, Date date2, String pendingStatus, String computeType, String ticketStatus,
			String resolution, String errorMessage, int pendingDays) {
		super();
		this.assetId = assetId;
		this.rackId = rackId;
		this.sku = sku;
		this.ticketId = ticketId;
		this.ticketNumber = ticketNumber;
		this.createTime = date;
		this.auditTime = date2;
		this.pendingStatus = pendingStatus;
		this.computeType = computeType;
		this.ticketStatus = ticketStatus;
		this.resolution = resolution;
		if(StringUtils.length(errorMessage)>5000) {
			errorMessage = errorMessage.substring(5000);
		}
		this.errorMessage = errorMessage;
		
		this.pendingDays = pendingDays;
	}

	public BreakfixTicketHistoryLog() {
		super();		
	}

	

	public String getAssetId() {
		return assetId;
	}



	public void setAssetId(String assetId) {
		this.assetId = assetId;
	}



	public String getRackId() {
		return rackId;
	}



	public void setRackId(String rackId) {
		this.rackId = rackId;
	}



	public String getSku() {
		return sku;
	}



	public void setSku(String sku) {
		this.sku = sku;
	}



	public String getTicketId() {
		return ticketId;
	}



	public void setTicketId(String ticketId) {
		this.ticketId = ticketId;
	}



	public String getTicketNumber() {
		return ticketNumber;
	}



	public void setTicketNumber(String ticketNumber) {
		this.ticketNumber = ticketNumber;
	}



	public Date getCreateTime() {
		return createTime;
	}



	public void setCreateTime(Date createTime) {
		this.createTime = createTime;
	}



	public Date getAuditTime() {
		return auditTime;
	}



	public void setAuditTime(Date auditTime) {
		this.auditTime = auditTime;
	}



	public String getPendingStatus() {
		return pendingStatus;
	}



	public void setPendingStatus(String pendingStatus) {
		this.pendingStatus = pendingStatus;
	}



	public String getComputeType() {
		return computeType;
	}



	public void setComputeType(String computeType) {
		this.computeType = computeType;
	}



	public String getTicketStatus() {
		return ticketStatus;
	}



	public void setTicketStatus(String ticketStatus) {
		this.ticketStatus = ticketStatus;
	}



	public String getResolution() {
		return resolution;
	}



	public void setResolution(String resolution) {
		this.resolution = resolution;
	}



	public String getErrorMessage() {
		return errorMessage;
	}



	public void setErrorMessage(String errorMessage) {
		this.errorMessage = errorMessage;
	}



	public int getPendingDays() {
		return pendingDays;
	}



	public void setPendingDays(int pendingDays) {
		this.pendingDays = pendingDays;
	}


	

	



	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_breakfix_audit (asset_id,rack_id,sku,ticket_id,ticket_number,pending_status,compute_type,ticket_status,resolution,error_message,pending_days,create_time,audit_time) values (").
		append("'").append(assetId).append("',").
		append("'").append(rackId+"").append("',").
		append("'").append(sku+"").append("',").
		append("'").append(ticketId).append("',").		
		append("'").append(ticketNumber).append("',").
		append("'").append(pendingStatus).append("',").
		append("'").append(computeType).append("',").
		append("'").append(ticketStatus).append("',").
		append("'").append(resolution).append("',").
		append("'").append(errorMessage).append("',").
		append(pendingDays).append(",").
		append("'").append(DateUtil.formatLocal(createTime)).append("',").
		append("'").append(DateUtil.formatLocal(auditTime)).append("'").append(")");
		return stringBuilder.toString();
				
	}
	
	public String toString(){
		return "[assetId:"+assetId+",rackId:"+rackId+",sku:"+sku+",ticketId:"+ticketId+",ticketNumber:"+ticketNumber+"pendingStatus:"+pendingStatus
				+"computeType:"+computeType+"ticketStatus:"+ticketStatus+"resolution:"+resolution+"errorMessage:"+errorMessage
				+"pendingDays:"+pendingDays+"createTime:"+createTime+"auditTime:"+auditTime+"]";
	}
}
