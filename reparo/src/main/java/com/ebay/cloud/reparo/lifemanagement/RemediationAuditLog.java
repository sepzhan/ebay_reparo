package com.ebay.cloud.reparo.lifemanagement;

import java.sql.Date;

import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.util.DateUtil;


public class RemediationAuditLog {

	public enum Operation{
		JOB,FUNCTION,OTHER;
	}
	
//	public enum LifeStatus{
//	
//		NOASSET,INCACHE,PROVISIONED,DOWNGRADED,AUTOFIX,NOMANAGED,ERROR, BREAKFIX, DOWN,UNKNOW;
//	}
	
	private String asset_id;
	private String old_status;
	private String new_status;
	private String user_id;
	private String comment;
	private Date change_time;
	private Date audit_time;
	
	
	
	
	

	public RemediationAuditLog() {
		super();		
	}

	

	public RemediationAuditLog(String asset_id, String old_status,
			String new_status, String user_id, String comment,
			Date change_time, Date audit_time) {
		super();
		this.asset_id = asset_id;
		this.old_status = old_status;
		this.new_status = new_status;
		this.user_id = user_id;
		this.comment = comment;
		this.change_time = change_time;
		this.audit_time = audit_time;
	}



	public String getAsset_id() {
		return asset_id;
	}



	public void setAsset_id(String asset_id) {
		this.asset_id = asset_id;
	}



	public String getOld_status() {
		return old_status;
	}



	public void setOld_status(String old_status) {
		this.old_status = old_status;
	}



	public String getNew_status() {
		return new_status;
	}



	public void setNew_status(String new_status) {
		this.new_status = new_status;
	}



	public String getUser_id() {
		return user_id;
	}



	public void setUser_id(String user_id) {
		this.user_id = user_id;
	}



	public String getComment() {
		return comment;
	}



	public void setComment(String comment) {
		this.comment = comment;
	}



	public Date getChange_time() {
		return change_time;
	}



	public void setChange_time(Date change_time) {
		this.change_time = change_time;
	}



	public Date getAudit_time() {
		return audit_time;
	}



	public void setAudit_time(Date audit_time) {
		this.audit_time = audit_time;
	}



	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_remediation_audit (asset_id,old_status,new_status,user_id,comment,change_time,audit_time) values (").
		append("'").append(asset_id).append("',").
		append("'").append(old_status+"").append("',").
		append("'").append(new_status+"").append("',").
		append("'").append(user_id).append("',").		
		append("'").append(comment).append("',").
		append("'").append(DateUtil.formatLocal(change_time)).append("',").
		append("'").append(DateUtil.formatLocal(audit_time)).append("'").append(")");
		return stringBuilder.toString();
				
	}
	
	public String toString(){
		return "[assetId:"+asset_id+",oldStatus:"+old_status+",newStatus:"+new_status+",userId:"+user_id+",comment:"+comment+"changeTime:"+change_time+"auditTime:"+audit_time+"]";
	}
}
