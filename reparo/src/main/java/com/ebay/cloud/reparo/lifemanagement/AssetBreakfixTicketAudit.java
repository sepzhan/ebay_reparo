package com.ebay.cloud.reparo.lifemanagement;

import java.sql.Date;

import com.ebay.cloud.reparo.util.DateUtil;

/**
 * Breakfix ticket snapshot persisted into reparo_gpu_assets_audit.
 *
 * This record updates an existing row (by asset_id) and does not insert new rows.
 */
public class AssetBreakfixTicketAudit {

	private String assetId;
	private String rackId;
	private String ticketId;
	private String ticketNumber;
	private Date createTime;
	private Date auditTime;
	private String pendingStatus;
	private String ticketStatus;
	private String resolution;
	private String errorMessage;
	private int pendingDays;

	public AssetBreakfixTicketAudit() {
		super();
	}

	public AssetBreakfixTicketAudit(String assetId, String rackId, String ticketId, String ticketNumber, Date createTime,
			Date auditTime, String pendingStatus, String ticketStatus, String resolution, String errorMessage,
			int pendingDays) {
		super();
		this.assetId = assetId;
		this.rackId = rackId;
		this.ticketId = ticketId;
		this.ticketNumber = ticketNumber;
		this.createTime = createTime;
		this.auditTime = auditTime;
		this.pendingStatus = pendingStatus;
		this.ticketStatus = ticketStatus;
		this.resolution = resolution;
		this.errorMessage = left(errorMessage, 5000);
		this.pendingDays = pendingDays;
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
		this.errorMessage = left(errorMessage, 5000);
	}

	public int getPendingDays() {
		return pendingDays;
	}

	public void setPendingDays(int pendingDays) {
		this.pendingDays = pendingDays;
	}

	private static String left(String value, int maxLen) {
		if (value == null) {
			return null;
		}
		if (maxLen < 0) {
			return "";
		}
		if (value.length() <= maxLen) {
			return value;
		}
		return value.substring(0, maxLen);
	}

	private static String escapeSql(String value) {
		if (value == null) {
			return null;
		}
		return value.replace("'", "''");
	}

	private static void appendSqlString(StringBuilder sb, String value) {
		if (value == null) {
			sb.append("NULL");
			return;
		}
		sb.append("'").append(escapeSql(value)).append("'");
	}

	private static void appendSqlDate(StringBuilder sb, Date value) {
		if (value == null) {
			sb.append("NULL");
			return;
		}
		appendSqlString(sb, DateUtil.formatLocal(value));
	}

	public String toUpdateSql() {
		StringBuilder sb = new StringBuilder();
		sb.append("UPDATE reparo_gpu_assets_audit SET ");
		sb.append("rack_id=");
		appendSqlString(sb, rackId);
		sb.append(",ticket_id=");
		appendSqlString(sb, ticketId);
		sb.append(",ticket_number=");
		appendSqlString(sb, ticketNumber);
		sb.append(",pending_status=");
		appendSqlString(sb, pendingStatus);
		sb.append(",ticket_status=");
		appendSqlString(sb, ticketStatus);
		sb.append(",resolution=");
		appendSqlString(sb, resolution);
		sb.append(",error_message=");
		appendSqlString(sb, errorMessage);
		sb.append(",pending_days=");
		sb.append(pendingDays);
		sb.append(",create_time=");
		appendSqlDate(sb, createTime);
		sb.append(",audit_time=");
		appendSqlDate(sb, auditTime);
		sb.append(" WHERE asset_id=");
		appendSqlString(sb, assetId);
		return sb.toString();
	}

	@Override
	public String toString() {
		return "[assetId:" + assetId + ",rackId:" + rackId + ",ticketId:" + ticketId + ",ticketNumber:"
				+ ticketNumber + ",pendingStatus:" + pendingStatus + ",ticketStatus:" + ticketStatus
				+ ",resolution:" + resolution + ",errorMessage:" + errorMessage + ",pendingDays:" + pendingDays
				+ ",createTime:" + createTime + ",auditTime:" + auditTime + "]";
	}
}
