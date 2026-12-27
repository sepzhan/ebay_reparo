package com.ebay.cloud.reparo.domainconfig;

public class DomainConfigOption {
	private String name;
	private String description;
	private DomainConfigOptionType type;
	private String defaultValue;
	private String [] values;
	
	public String getName() {
		return name;
	}

	void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return description;
	}

	void setDescription(String description) {
		this.description = description;
	}

	public DomainConfigOptionType getType() {
		return type;
	}

	void setType(DomainConfigOptionType type) {
		this.type = type;
	}

	public String getDefaultValue() {
		return defaultValue;
	}

	void setDefaultValue(String defaultValue) {
		this.defaultValue = defaultValue;
	}

	public String[] getValues() {
		return values;
	}

	void setValues(String[] values) {
		this.values = values;
	}
	
	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("{");
		sb.append(name);
		sb.append(",");
		sb.append(type);
		sb.append("}");
		return sb.toString();
	}

	public static enum DomainConfigOptionType {
		Boolean,
		Enum,
		Integer,
		Long,
		Double,
		String
	}
}
