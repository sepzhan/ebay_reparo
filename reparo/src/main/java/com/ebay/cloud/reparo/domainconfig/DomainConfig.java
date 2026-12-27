package com.ebay.cloud.reparo.domainconfig;

import java.util.Collection;

/**
 * General abstraction for domain specific configuration
 * 
 * @author mialiu
 *
 */
public interface DomainConfig {
	/**
	 * Get the domain name of this configuration
	 * 
	 * @return
	 */
	public String getDomainName();
	
	/**
	 * Get all the config keys of this domain configuration
	 * 
	 * @return
	 */
	public Collection<String> getConfigKeys();
	
	/**
	 * Get the string value mapped by the config key
	 * 
	 * @param key
	 * @return null if no such key found
	 */
	public String getString(String key);
	
	/**
	 * Get the value mapped by the config key
	 * 
	 * @param key
	 * @return null if no such key found
	 */
	public Object getValue(String key);
	
	/**
	 * Get the editable copy of the domain config
	 * 
	 * @return
	 */
	public DomainConfigEditable edit();
	
	/**
	 * Reload the config
	 * 
	 */
	public void reload();
}
