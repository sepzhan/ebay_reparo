package com.ebay.cloud.reparo.domainconfig;

public class DomainConfigItem {
	private long   id;
	private String configKey;
	private String domainName;
	private String configValue;

	public long getId() {
		return id;
	}

	public void setId(long id) {
		this.id = id;
	}

	public String getConfigKey() {
		return configKey;
	}

	public void setConfigKey(String configKey) {
		this.configKey = configKey;
	}

	public String getDomainName() {
		return domainName;
	}

	public void setDomainName(String domainName) {
		this.domainName = domainName;
	}

	public String getConfigValue() {
		return configValue;
	}

	public void setConfigValue(String configValue) {
		this.configValue = configValue;
	}

	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("(");
		sb.append(this.domainName);
		sb.append(",");
		sb.append(this.configKey);
		sb.append(") -> ");
		sb.append(this.configValue);
		return sb.toString();
	}
}
