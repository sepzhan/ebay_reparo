package com.ebay.cloud.reparo.db.mongo;

import java.util.Date;

import org.mongodb.morphia.annotations.Entity;
import org.mongodb.morphia.annotations.Id;
import org.mongodb.morphia.annotations.Indexed;

@Entity("interactiontasks")
public class WorkflowInteractionTaskDo {
	@Id
	private String id;

	@Indexed
	private String jobId;

	private String taskDefKey;

	private String taskId;

	private String projectId;

	private String workflowDef;

	private String workflowInstanceId;

	private String status;

	private String Introduction;

	private String Questionnaire;

	private String Assignees;

	private Date createdDate;

	private Date updateDate;

	private String result;

	private String lastUpdateAssignee;

	public String getId() {
		return id;
	}

	public void setId(String id) {
		this.id = id;
	}

	public String getJobId() {
		return jobId;
	}

	public void setJobId(String jobId) {
		this.jobId = jobId;
	}

	public String getProjectId() {
		return projectId;
	}

	public void setProjectId(String projectId) {
		this.projectId = projectId;
	}

	public String getWorkflowDef() {
		return workflowDef;
	}

	public void setWorkflowDef(String workflowDef) {
		this.workflowDef = workflowDef;
	}

	public String getWorkflowInstanceId() {
		return workflowInstanceId;
	}

	public void setWorkflowInstanceId(String workflowInstanceId) {
		this.workflowInstanceId = workflowInstanceId;
	}

	public String getStatus() {
		return status;
	}

	public void setStatus(String status) {
		this.status = status;
	}

	public String getIntroduction() {
		return Introduction;
	}

	public void setIntroduction(String introduction) {
		Introduction = introduction;
	}

	public String getQuestionnaire() {
		return Questionnaire;
	}

	public void setQuestionnaire(String questionnaire) {
		Questionnaire = questionnaire;
	}

	public String getAssignees() {
		return Assignees;
	}

	public void setAssignees(String assignees) {
		Assignees = assignees;
	}

	public Date getCreatedDate() {
		return createdDate;
	}

	public void setCreatedDate(Date createdDate) {
		this.createdDate = createdDate;
	}

	public Date getUpdateDate() {
		return updateDate;
	}

	public void setUpdateDate(Date updateDate) {
		this.updateDate = updateDate;
	}

	public String getResult() {
		return result;
	}

	public void setResult(String result) {
		this.result = result;
	}

	public String getLastUpdateAssignee() {
		return lastUpdateAssignee;
	}

	public void setLastUpdateAssignee(String lastUpdateAssignee) {
		this.lastUpdateAssignee = lastUpdateAssignee;
	}

	public String getTaskDefKey() {
		return taskDefKey;
	}

	public void setTaskDefKey(String taskDefKey) {
		this.taskDefKey = taskDefKey;
	}

	public String getTaskId() {
		return taskId;
	}

	public void setTaskId(String taskId) {
		this.taskId = taskId;
	}

}
