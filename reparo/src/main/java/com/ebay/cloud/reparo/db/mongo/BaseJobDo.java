package com.ebay.cloud.reparo.db.mongo;

import java.util.Date;

import org.mongodb.morphia.annotations.Embedded;
import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

@Entity("embdmongojob")
public class BaseJobDo {

	@Id
	private String jobId;

	@Indexed
	private String clusterName;

	@Indexed
	private String groupName;

	@Indexed
	private String jobName;

	@Indexed
	private String ownerName;

	@Indexed
	private Date createdDate;

	@Indexed
	private Date endDate;

	private Date updateDate;

	private String jobStatus;

	private String jobStage;

	@Embedded
	private BaseJobInputDo jobInputDo;

	private String statusMessage;

	@Indexed
	private String jobBussinessId;

	@Indexed
	private String jobSimpleName;
	
	@Indexed
	private String jobAliasName;

	private String additionalData;

	public String getClusterName() {
		return clusterName;
	}

	public void setClusterName(String clusterName) {
		this.clusterName = clusterName;
	}

	public String getGroupName() {
		return groupName;
	}

	public void setGroupName(String groupName) {
		this.groupName = groupName;
	}

	public String getJobName() {
		return jobName;
	}

	public void setJobName(String jobName) {
		this.jobName = jobName;
	}

	public String getJobId() {
		return jobId;
	}

	public void setJobId(String jobId) {
		this.jobId = jobId;
	}

	public Date getCreatedDate() {
		return createdDate;
	}

	public void setCreatedDate(Date createdDate) {
		this.createdDate = createdDate;
	}

	public Date getEndDate() {
		return endDate;
	}

	public void setEndDate(Date endDate) {
		this.endDate = endDate;
	}

	public String getOwnerName() {
		return ownerName;
	}

	public void setOwnerName(String ownerName) {
		this.ownerName = ownerName;
	}

	public BaseJobInputDo getJobInputDo() {
		return jobInputDo;
	}

	public void setJobInputDo(BaseJobInputDo jobInputDo) {
		this.jobInputDo = jobInputDo;
	}

	public String getJobStatus() {
		return jobStatus;
	}

	public void setJobStatus(String jobStatus) {
		this.jobStatus = jobStatus;
	}

	public String getJobStage() {
		return jobStage;
	}

	public void setJobStage(String jobStage) {
		this.jobStage = jobStage;
	}

	public Date getUpdateDate() {
		return updateDate;
	}

	public void setUpdateDate(Date updateDate) {
		this.updateDate = updateDate;
	}

	public String getStatusMessage() {
		return statusMessage;
	}

	public void setStatusMessage(String statusMessage) {
		this.statusMessage = statusMessage;
	}

	public String getJobBussinessId() {
		return jobBussinessId;
	}

	public void setJobBussinessId(String jobBussinessId) {
		this.jobBussinessId = jobBussinessId;
	}

	public String getJobSimpleName() {
		return jobSimpleName;
	}

	public void setJobSimpleName(String jobSimpleName) {
		this.jobSimpleName = jobSimpleName;
	}

	public String getAdditionalData() {
		return additionalData;
	}

	public void setAdditionalData(String additionalData) {
		this.additionalData = additionalData;
	}

	public String getJobAliasName() {
		return jobAliasName;
	}

	public void setJobAliasName(String jobAliasName) {
		this.jobAliasName = jobAliasName;
	}

}
