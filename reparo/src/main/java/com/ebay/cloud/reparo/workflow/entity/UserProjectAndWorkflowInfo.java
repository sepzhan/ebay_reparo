package com.ebay.cloud.reparo.workflow.entity;

import java.util.Collection;

public class UserProjectAndWorkflowInfo {
	private String userId;
	private Collection<WorkflowDefinitionEntity> workflowDefEntities;
	private Collection<ModelEntity> workflowModelEntities;
	private Collection<WorkflowProjectEntity> projectEntities;
	private Collection<RoleAssignmentEntity> roleAssignmentEntities;

	public String getUserId() {
		return userId;
	}

	public void setUserId(String userId) {
		this.userId = userId;
	}

	public Collection<WorkflowDefinitionEntity> getWorkflowDefEntities() {
		return workflowDefEntities;
	}

	public void setWorkflowDefEntities(Collection<WorkflowDefinitionEntity> workflowDefEntities) {
		this.workflowDefEntities = workflowDefEntities;
	}

	public Collection<ModelEntity> getWorkflowModelEntities() {
		return workflowModelEntities;
	}

	public void setWorkflowModelEntities(Collection<ModelEntity> workflowModelEntities) {
		this.workflowModelEntities = workflowModelEntities;
	}

	public Collection<WorkflowProjectEntity> getProjectEntities() {
		return projectEntities;
	}

	public void setProjectEntities(Collection<WorkflowProjectEntity> projectEntities) {
		this.projectEntities = projectEntities;
	}

	public Collection<RoleAssignmentEntity> getRoleAssignmentEntities() {
		return roleAssignmentEntities;
	}

	public void setRoleAssignmentEntities(Collection<RoleAssignmentEntity> roleAssignmentEntities) {
		this.roleAssignmentEntities = roleAssignmentEntities;
	}
}
