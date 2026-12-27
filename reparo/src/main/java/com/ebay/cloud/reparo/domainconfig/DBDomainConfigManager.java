package com.ebay.cloud.reparo.domainconfig;

import org.apache.commons.lang3.StringUtils;

public class DBDomainConfigManager extends DomainConfigManager {
	private DBDomainConfigManager() {
		super();
	}
	
	public static DBDomainConfigManager getInstance() {
		return LazyHolder.INSTANCE;
	}
	
	@Override
	protected DomainConfig createDomainConfig(String domainName) {
		if(StringUtils.isBlank(domainName)) {
			return null;
		}
		
		return new DBDomainConfig(domainName);
	}
	
	private static class LazyHolder {
		private static final DBDomainConfigManager INSTANCE = new DBDomainConfigManager();
	}
}
