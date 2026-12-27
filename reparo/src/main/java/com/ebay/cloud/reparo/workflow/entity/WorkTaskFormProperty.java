package com.ebay.cloud.reparo.workflow.entity;

import java.io.Serializable;

import javax.xml.bind.annotation.XmlAccessType;
import javax.xml.bind.annotation.XmlAccessorType;
import javax.xml.bind.annotation.XmlElement;
import javax.xml.bind.annotation.XmlType;


@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(name = "WorkTaskFormProperty", propOrder = {
    "id",
    "name",
    "expression",
    "type"
})
public class WorkTaskFormProperty implements Serializable{
	
	private static final long serialVersionUID = 2021278524237189467L;
	
	@XmlElement(required = true)
	private String id;
	@XmlElement(required = true)
	private String name;
	@XmlElement(required = true)
	private String expression;
	@XmlElement(required = true)
	private String type;
	
	public WorkTaskFormProperty(){
		
	}

	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getExpression() {
		return expression;
	}

	public void setExpression(String expression) {
		this.expression = expression;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}
	

}
