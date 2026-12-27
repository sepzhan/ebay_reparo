package com.ebay.cloud.reparo.domainconfig;

/**
 * Editable interface for domain config
 * 
 * @author mialiu
 *
 */
public interface DomainConfigEditable {
	/**
	 * Set the value of the domain config
	 * 
	 * @param key
	 * @param value
	 */
	public void setValue(String key, String value);
	
	/**
	 * Persist this domain config
	 */
	public void persist();
}
