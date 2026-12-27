package com.ebay.cloud.reparo.ipmi;

import java.sql.Date;

import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.StringEncrypter;


public class IPMIPasswordDetail {
	private String name;
	private String password;
	private Date updateTime;
	
	public IPMIPasswordDetail(String name, String password){
		this.name = name;
		this.password = password;
		this.updateTime = new Date(System.currentTimeMillis());
	}
	
	public IPMIPasswordDetail(){
		
	}

	public String getName() {
		return name;
	}


	public void setName(String name) {
		this.name = name;
	}


	public String getPassword() {
		return password;
	}

	public void setPassword(String password) {
		this.password = password;
	}

	public Date getUpdateTime() {
		return updateTime;
	}
	public void setUpdateTime(Date updateTime) {
		this.updateTime = updateTime;
	}
	
	
	public String toInsertSQL(){
		StringBuilder stringBuilder = new StringBuilder();
		stringBuilder.append("insert into reparo_ipmi_password_history (name,password) values (").
		append("'").append(name).append("',").
		append("'").append(password+"").append("') ON DUPLICATE KEY UPDATE updateTime=now()");
		;
		return stringBuilder.toString();
				
	}
	
	public String toString(){
		return "[name:"+name+",password:"+password+",updateTime:"+updateTime+"]";
	}
}
