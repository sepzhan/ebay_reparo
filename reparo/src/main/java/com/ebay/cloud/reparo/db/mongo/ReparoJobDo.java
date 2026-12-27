package com.ebay.cloud.reparo.db.mongo;

import java.util.Date;

import org.mongodb.morphia.annotations.Embedded;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;
import org.quartz.JobDataMap;

@Entity("reparojobs")
public class ReparoJobDo {
	@Id
	private String jobId;
	
	@Indexed
	private String jobStatus;

	@Embedded
	private JobDataMap jobdata;

	@Indexed
	private String name;

	@Indexed
	private String group;

	@Indexed
	private String clusterName;

	@Indexed
	private String runsOnHost;

	@Indexed
	private Date lastUpdated;

	@Indexed
	private String jobTriggerGroup;

	private byte[] jobTriggerInBytes;

	public String getClusterName() {
		return clusterName;
	}

	public void setClusterName(String clusterName) {
		this.clusterName = clusterName;
	}

	public Date getLastUpdated() {
		return lastUpdated;
	}

	public void setLastUpdated(Date lastUpdated) {
		this.lastUpdated = lastUpdated;
	}

	public String getRunsOnHost() {
		return runsOnHost;
	}

	public void setRunsOnHost(String runsOnHost) {
		this.runsOnHost = runsOnHost;
	}

	public String getJobId() {
		return jobId;
	}

	public void setJobId(String jobId) {
		this.jobId = jobId;
	}

	public JobDataMap getJobdata() {
		return jobdata;
	}

	public void setJobdata(JobDataMap jobdata) {
		this.jobdata = jobdata;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getGroup() {
		return group;
	}

	public void setGroup(String group) {
		this.group = group;
	}

	public String getJobTriggerGroup() {
		return jobTriggerGroup;
	}

	public void setJobTriggerGroup(String jobTriggerGroup) {
		this.jobTriggerGroup = jobTriggerGroup;
	}

	public byte[] getJobTriggerInBytes() {
		return jobTriggerInBytes;
	}

	public void setJobTriggerInBytes(byte[] jobTriggerInBytes) {
		this.jobTriggerInBytes = jobTriggerInBytes;
	}

	public String getJobStatus() {
		return jobStatus;
	}

	public void setJobStatus(String jobStatus) {
		this.jobStatus = jobStatus;
	}

}
