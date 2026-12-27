package com.ebay.cloud.reparo.domainconfig;

import java.util.List;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.util.LOG;

import edu.emory.mathcs.backport.java.util.Collections;

public class Domain {
	private String		 name;
	private List<String> groups;
	private boolean		 isDefault;
	private String		 parent;
	private DomainFilter filter;

	public Domain(String name, List<String> groups, String parent, DomainFilter filter, boolean isDefault) {
		super();
		this.name = name;
		this.groups = groups;
		this.parent = parent;
		this.filter = filter;
		this.isDefault = isDefault;
	}
	
	public boolean isDefault() {
		return this.isDefault;
	}

	public String getName() {
		return name;
	}
	
	public String getParent() {
		return parent;
	}
	
	public DomainFilter getDomainFilter() {
		return this.filter;
	}

	@SuppressWarnings("unchecked")
	public List<String> getGroups() {
		return Collections.unmodifiableList(groups);
	}

	public boolean contains(String user) {
		if (StringUtils.isBlank(user)) {
			return false;
		}

		List<String> authGroups = AuthManager.getInstance().getGroups(user);
		for (String group : this.groups) {
			if (authGroups.contains(group.toUpperCase())) {
				LOG.DEBUG(this, "Matched group is " + group);
				return true;
			}
		}

		return false;
	}
	
	public boolean accept(String assetId) {
		if(StringUtils.isBlank(assetId)) {
			return false;
		}
		
		if(filter != null && filter.accept(assetId)) {
			return true;
		}
		
		return false;
	}
	
	public boolean acceptRR(String reservedResourceId){
	    if(filter != null && filter.acceptRR(reservedResourceId)) {
            return true;
        }
	    return false;
	}
	public DomainConfig getDomainConfig() {
		return DomainConfigManager.getInstance().getDomainConfig(this.name);
	}
	
	public String toString() {
		StringBuilder sb = new StringBuilder();
		sb.append("{");
		sb.append(name);
		sb.append(",");
		sb.append(groups);
		sb.append(",");
		sb.append(isDefault);
		sb.append(",");
		sb.append(parent);
		sb.append("}");
		return sb.toString();
	}
}
