package com.ebay.cloud.reparo.domainconfig;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.util.LOG;

public class DBDomainConfig implements DomainConfig {
	private String domainName;
	private Map<String, String> cache;
	
	public DBDomainConfig(String domainName) {
		this.domainName = domainName;
		this.loadCache();
	}
	
	private void loadCache() {
		this.cache = new ConcurrentHashMap<String, String>();
		
		List<DomainConfigItem> items = DomainConfigItemAccess.queryByDomainName(this.domainName);
		LOG.DEBUG(this, "Loaded domain config items: " + items.size());
		for(DomainConfigItem item : items) {
			this.cache.put(item.getConfigKey(), item.getConfigValue());
		}
	}
	
	@Override
	public String getDomainName() {
		return this.domainName;
	}

	@Override
	public Collection<String> getConfigKeys() {
		return this.cache.keySet();
	}

	@Override
	public String getString(String key) {
		if(StringUtils.isBlank(key)) {
			return null;
		}
		
		String value = this.cache.get(key);
		if(value == null) {
			Domain domain = DomainConfigManager.getInstance().getDomain(this.domainName);
			if(domain != null) {
				String parent = domain.getParent();
				if(StringUtils.isNotBlank(parent)) {
					DomainConfig parentConfig = DomainConfigManager.getInstance().getDomainConfig(parent);
					if(parentConfig != null) {
						return parentConfig.getString(key);
					}
				}
			}
		}
		
		return value;
	}

	@Override
	public Object getValue(String key) {
		String value = this.getString(key);
		if(value == null) {
			return null;
		}
		
		DomainConfigOption option = DomainConfigManager.getInstance().getDomainConfigOption(key);
		if(option == null) {
			LOG.DEBUG(this, "Failed to find option for [" + key + "]");
			return value;
		}
		
		switch(option.getType()) {
			case Enum:
			case String:
				return value;
			case Boolean:
				return Boolean.valueOf(value);
			case Integer:
				return Integer.parseInt(value);
			case Long:
				return Long.parseLong(value);
			case Double:
				return Double.parseDouble(value);
			default:
				return value;
		}
	}
	
	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("{");
		sb.append(domainName);
		sb.append(",");
		sb.append(cache);
		sb.append("}");
		return sb.toString();
	}

	@Override
	public DomainConfigEditable edit() {
		return new DBDomainConfigEditable(this);
	}

	@Override
	public void reload() {
		this.loadCache();
	}
}
