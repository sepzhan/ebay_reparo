package com.ebay.cloud.reparo.ipmi;

import java.sql.Date;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.util.StringEncrypter;


public class IPMIStatus{
	private String lom_ip;
	private String account;
	private String password;
	private String message;
	private String asset_id;
	private Date check_date;
	private int status;
	private String rack_id;
	private String sku;
	private String rr;
	private String admin_status;
	private String health_status;
	private int ticketed;
	
	
	
	
	public String getRack_id() {
		return rack_id;
	}









	public void setRack_id(String rack_id) {
		this.rack_id = rack_id;
	}









	public String getSku() {
		return sku;
	}









	public void setSku(String sku) {
		this.sku = sku;
	}









	public String getRr() {
		return rr;
	}









	public void setRr(String rr) {
		this.rr = rr;
	}









	public String getAdmin_status() {
		return admin_status;
	}









	public void setAdmin_status(String admin_status) {
		this.admin_status = admin_status;
	}









	public String getHealth_status() {
		return health_status;
	}









	public void setHealth_status(String health_status) {
		this.health_status = health_status;
	}









	public int getTicketed() {
		return ticketed;
	}









	public void setTicketed(int ticketed) {
		this.ticketed = ticketed;
	}









	public IPMIStatus() {
		super();
		// TODO Auto-generated constructor stub
	}


	


	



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









	public String getPassword() {
		return password;
	}









	public void setPassword(String password) {
		this.password = password;
	}









	public String getMessage() {
		return message;
	}









	public void setMessage(String message) {
		this.message = message;
	}









	public String getAsset_id() {
		return asset_id;
	}









	public void setAsset_id(String asset_id) {
		this.asset_id = asset_id;
	}









	public Date getCheck_date() {
		return check_date;
	}









	public void setCheck_date(Date check_date) {
		this.check_date = check_date;
	}









	public int getStatus() {
		return status;
	}









	public void setStatus(int status) {
		this.status = status;
	}


	

	




	public IPMIStatus(String lom_ip, String account, String password, String message, int status) {
		super();
		this.lom_ip = lom_ip;
		this.account = account;
		this.password = password;
		this.message = message;				
		this.status = status;
	}









	@Override
	public String toString() {
		return "IPMIStatus [lom_ip=" + lom_ip + ", account=" + account + ", password=" + password + ", message="
				+ message + ", asset_id=" + asset_id + ", check_date=" + check_date + ", status=" + status + "]";
	}









	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		String es = password;
		try {
			es = StringEncrypter.strEncrypt(es);
		}catch(Exception ignore) {}
		stringBuilder.append("insert into reparo_lom_status (lom_ip,account,password,message,status,check_date) values (").
		append("'").append(lom_ip).append("',").
		append("'").append(account).append("',").
		append("'").append(es).append("',").
		append("'").append(message).append("',").
		append(status).append(",").
		append("NOW())");
		return stringBuilder.toString();
				
	}
	
	
	public String toUpsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		String es = password;
		try {
			es = StringEncrypter.strEncrypt(es);
		}catch(Exception ignore) {}		
		stringBuilder.append("insert into reparo_lom_status (lom_ip,account,password,message,status,check_date) values (").
				append("'").append(lom_ip).append("',").
				append("'").append(account).append("',").
				append("'").append(es).append("',").
				append("'").append(message).append("',").
				append(status).append(",").
				append("NOW()) ON DUPLICATE KEY UPDATE ").			
				append("message='").append(message).append("',status=").append(status)
					.append(",check_date=NOW() ,password='").append(es).append("'");
		return stringBuilder.toString();
				
	}
		
}
