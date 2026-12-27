package com.ebay.cloud.reparo.zabbix.model;

public class Macro {
	private int hostId;
	private int macroId;
	private String macro;
	//user needs to do the type cast
	private String value;
	public int getHostId() {
		return hostId;
	}
	public void setHostId(int hostId) {
		this.hostId = hostId;
	}
	public int getMacroId() {
		return macroId;
	}
	public void setMacroId(int macroId) {
		this.macroId = macroId;
	}
	public String getMacro() {
		return macro;
	}
	public void setMacro(String macro) {
		this.macro = macro;
	}
	public String getValue() {
		return value;
	}
	public void setValue(String value) {
		this.value = value;
	}
	
	public String toString(){
		return "hostId:"+hostId+",macroId:"+macroId+",macro:"+macro+",value:"+value;
	}
}
