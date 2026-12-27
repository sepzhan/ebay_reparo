package com.ebay.cloud.reparo.cms;
public class CMSEntityBackup{
	private String entityName;
	private String resourceId;
	private String backupPayload;
	public String getEntityName() {
		return entityName;
	}
	public void setEntityName(String entityName) {
		this.entityName = entityName;
	}
	public String getResourceId() {
		return resourceId;
	}
	public void setResourceId(String resourceId) {
		this.resourceId = resourceId;
	}
	public String getBackupPayload() {
		return backupPayload;
	}
	public void setBackupPayload(String backupPayload) {
		this.backupPayload = backupPayload;
	}
	public CMSEntityBackup() {
	
	}
		
}