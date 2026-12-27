package com.ebay.cloud.reparo.domainconfig;

/**
 * Filter the domain for the given asset
 * 
 * @author mialiu
 *
 */
public interface DomainFilter {

	/**
	 * Check if the asset is of the domain
	 * 
	 * @param assetId
	 * @return
	 */
	public boolean accept(String assetId);
	public boolean acceptRR(String resourceResourceId);
}
