package com.ebay.cloud.reparo.ipmi;

import java.sql.Date;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.StringEncrypter;


public class IPMIOperationAudit{
	private String lom_ip;
	private String account;
	private Date operation_date;
	private int status;
	
	public IPMIOperationAudit() {
		super();
		// TODO Auto-generated constructor stub
	}

	// below is Mock data for local testing
	//	public IPMIOperationAudit(String lom_ip, String account, Date operation_date, int status) {
	//		this.lom_ip = lom_ip;
	//		this.account = account;
	//		this.operation_date = operation_date;
	//		this.status = status;
	//
	//	}

	public String getLom_ip() {
		return lom_ip;
	}
	public void setLom_ip(String lom_ip) {
		this.lom_ip = lom_ip;
	}
	public String getAccount() {
		return account;
	}
	public void setAccount(String account) {
		this.account = account;
	}
	public Date getOperation_date() {
		return operation_date;
	}
	public void setOperation_date(Date operation_date) {
		this.operation_date = operation_date;
	}
	public int getStatus() {
		return status;
	}
	public void setStatus(int status) {
		this.status = status;
	}
	
	
	
		
}
