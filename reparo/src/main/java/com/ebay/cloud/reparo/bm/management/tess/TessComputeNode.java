package com.ebay.cloud.reparo.bm.management.tess;

import org.mortbay.log.Log;

import com.ebay.cloud.reparo.util.LOG;
import com.ebay.content.editor.StringUtils;

public class TessComputeNode {
	private String az;
	private String asset;
	private String fqdn;
	private String name;
	private String cluster;
	private String environment;
	private String dedicated;
	private String failure_domain;
	private String nodepool;
	
	public String getEnvironment() {
		return environment;
	}
	public void setEnvironment(String environment) {
		this.environment = environment;
	}
	public String getDedicated() {
		return dedicated;
	}
	public void setDedicated(String dedicated) {
		this.dedicated = dedicated;
	}
	public String getFailure_domain() {
		return failure_domain;
	}
	public void setFailure_domain(String failure_domain) {
		this.failure_domain = failure_domain;
	}
	public String getNodepool() {
		return nodepool;
	}
	public void setNodepool(String nodepool) {
		this.nodepool = nodepool;
	}
	public String getName() {
		return name;
	}
	public void setName(String name) {
		this.name = name;
	}
	public String getAz() {
		return az;
	}
	public void setAz(String az) {
		this.az = az;
	}
	public String getAsset() {
		return asset;
	}
	public void setAsset(String asset) {
		this.asset = asset;
	}
	public String getFqdn() {
		return fqdn;
	}
	public void setFqdn(String fqdn) {
		this.fqdn = fqdn;
	}
	public String getCluster() {
		return cluster;
	}
	public void setCluster(String cluster) {
		this.cluster = cluster;
	}
	public TessComputeNode() {
		
	}
	public TessComputeNode(String az, String asset, String fqdn, String name, String cluster, String environment,
			String dedicated, String failure_domain, String nodepool) {
		super();
		this.az = az;
		this.asset = asset;
		this.fqdn = fqdn;
		this.name = name;
		this.cluster = cluster;
		this.environment = environment;
		this.dedicated = dedicated;
		this.failure_domain = failure_domain;
		this.nodepool = nodepool;
	}
	
	@Override
	public boolean equals(Object o) 
	{
	    if (o instanceof TessComputeNode) 
	    {
	    	TessComputeNode c = (TessComputeNode) o;
		    if (StringUtils.equalsIgnoreCase(az, c.getAz()) && StringUtils.equalsIgnoreCase(asset, c.getAsset()) && StringUtils.equalsIgnoreCase(fqdn, c.getFqdn())
		    		&& StringUtils.equalsIgnoreCase(name, c.getName()) && StringUtils.equalsIgnoreCase(cluster, c.getCluster()) && StringUtils.equalsIgnoreCase(environment, c.getEnvironment())
		    		&& StringUtils.equalsIgnoreCase(dedicated, c.getDedicated()) && StringUtils.equalsIgnoreCase(failure_domain, c.getFailure_domain()) && StringUtils.equalsIgnoreCase(nodepool, c.getNodepool())) {
		    	return true;
		    }else {
		    	if(!StringUtils.equalsIgnoreCase(az, c.getAz())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+az+" not matches "+c.getAz()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(asset, c.getAsset())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+asset+" not matches "+c.getAsset()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(fqdn, c.getFqdn())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+fqdn+" not matches "+c.getFqdn()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(name, c.getName())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+name+" not matches "+c.getName()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(cluster, c.getCluster())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+cluster+" not matches "+c.getCluster()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(environment, c.getEnvironment())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+environment+" not matches "+c.getEnvironment()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(dedicated, c.getDedicated())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+dedicated+" not matches "+c.getDedicated()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(failure_domain, c.getFailure_domain())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+failure_domain+" not matches "+c.getFailure_domain()+ ">>>"+asset);
		    	}
		    	if(!StringUtils.equalsIgnoreCase(nodepool, c.getNodepool())) {
		    		LOG.INFO(this, "tess.computenode.refresh diff>>>"+nodepool+" not matches "+c.getNodepool()+ ">>>"+asset);
		    	}
		    }
	    }
	    return false;
	}
	
	

}
