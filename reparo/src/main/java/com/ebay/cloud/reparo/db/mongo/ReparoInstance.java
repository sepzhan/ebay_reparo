package com.ebay.cloud.reparo.db.mongo;

import java.util.Date;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;

@Entity("reparoinstance")
public class ReparoInstance {

	@Id
	private String instanceId;
	private String clusterName;
	private String currentActiveClusterName;
	private Date lastUpdated;
	private Date created;
	private boolean enabled = false;

	public boolean isEnabled() {
		return enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public Date getCreated() {
		return created;
	}

	public void setCreated(Date created) {
		this.created = created;
	}

	public String getClusterName() {
		return clusterName;
	}

	public void setClusterName(String clusterName) {
		this.clusterName = clusterName;
	}

	public String getCurrentActiveClusterName() {
		return currentActiveClusterName;
	}

	public void setCurrentActiveClusterName(String currentActiveClusterName) {
		this.currentActiveClusterName = currentActiveClusterName;
	}

	public String getInstanceId() {
		return instanceId;
	}

	public void setInstanceId(String instanceId) {
		this.instanceId = instanceId;
	}

	public Date getLastUpdated() {
		return lastUpdated;
	}

	public void setLastUpdated(Date lastUpdated) {
		this.lastUpdated = lastUpdated;
	}

}