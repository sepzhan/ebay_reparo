package com.ebay.cloud.reparo.workflow.entity;

import com.ebay.cloud.reparo.api.data.Entity;

public class RoleAssignmentEntity {
	private String userId;
	private String roleId;
	private String roleName;
	private String scopeProjectId;

	public String getUserId() {
		return userId;
	}

	public void setUserId(String userId) {
		this.userId = userId;
	}

	public String getRoleId() {
		return roleId;
	}

	public void setRoleId(String roleId) {
		this.roleId = roleId;
	}

	public String getRoleName() {
		return roleName;
	}

	public void setRoleName(String roleName) {
		this.roleName = roleName;
	}

	public String getScopeProjectId() {
		return scopeProjectId;
	}

	public void setScopeProjectId(String scopeProjectId) {
		this.scopeProjectId = scopeProjectId;
	}

	public Entity toEntity() {
		Entity entity = new Entity("Workflow", "Role", getScopeProjectId());
		entity.set("userId", getUserId());
		entity.set("roleId", getRoleId());
		entity.set("roleName", getRoleName());
		entity.set("scopeProjectId", getScopeProjectId());
		return entity;
	}

}
