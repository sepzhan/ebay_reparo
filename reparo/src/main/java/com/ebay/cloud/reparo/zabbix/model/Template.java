package com.ebay.cloud.reparo.zabbix.model;

import java.util.ArrayList;
import java.util.List;

public class Template {
	private int templateId;
	private String name;
	private List<Macro> macros=new ArrayList<Macro>();
	
	public int getTemplateId() {
		return templateId;
	}
	public void setTemplateId(int templateId) {
		this.templateId = templateId;
	}
	public String getName() {
		return name;
	}
	public void setName(String name) {
		this.name = name;
	}
	public List<Macro> getMacros() {
		return macros;
	}
	public void setMacros(List<Macro> macros) {
		this.macros = macros;
	}
}
