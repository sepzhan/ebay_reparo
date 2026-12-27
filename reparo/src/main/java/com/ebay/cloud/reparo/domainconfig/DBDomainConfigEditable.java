package com.ebay.cloud.reparo.domainconfig;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;

import org.apache.commons.lang3.StringUtils;

public class DBDomainConfigEditable implements DomainConfigEditable {
	private DBDomainConfig config;
	private Map<String, String> cache;
	
	public DBDomainConfigEditable(DBDomainConfig config) {
		this.config = config;
		this.cache = new HashMap<String, String>();
		for(String key : config.getConfigKeys()) {
			String value = config.getString(key);
			this.cache.put(key, value);
		}
	}
	
	@Override
	public void setValue(String key, String value) {
		if(StringUtils.isBlank(key)) {
			return;
		}
		
		this.cache.put(key, value);
	}
	
	public void persist() {
		DomainConfig oldConfig = this.config;
		Collection<String> oldKeys = oldConfig.getConfigKeys();
		for(Entry<String, String> entry : this.cache.entrySet()) {
			String key = entry.getKey();
			String value = entry.getValue();
			if(oldKeys.contains(key)) {
				if(value != null) {
					//update config
					DomainConfigItem item = new DomainConfigItem();
					item.setDomainName(oldConfig.getDomainName());
					item.setConfigKey(key);
					item.setConfigValue(value);
					DomainConfigItemAccess.update(item);
				}
				else {
					//delete config
					DomainConfigItemAccess.delete(oldConfig.getDomainName(), key);
				}
			}
			else {
				//new config
				DomainConfigItem item = new DomainConfigItem();
				item.setDomainName(oldConfig.getDomainName());
				item.setConfigKey(key);
				item.setConfigValue(value);
				DomainConfigItemAccess.insert(item);
			}
		}
		
		oldConfig.reload();
	}

	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("{ Edit for (");
		sb.append(this.config.getDomainName());
		sb.append("),");
		sb.append(cache);
		sb.append("}");
		return sb.toString();
	}
}
