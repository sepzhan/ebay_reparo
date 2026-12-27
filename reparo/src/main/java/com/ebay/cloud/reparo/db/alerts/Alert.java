package com.ebay.cloud.reparo.db.alerts;

import java.sql.Date;

import net.sf.json.JSONObject;

public class Alert implements Comparable<Alert> {
	private Long id;
	private String alertId;
	private String groupId;
	private String type;
	private String source;
	private String targetId;
	private String level;
	private String State;
	private String extension;
	private String payload;
	private Date createdAt;
	private Date updatedAt;
	private Date deletedAt;
	
	public enum STATES{ ACCEPTED, QUEUED, DECLINED }

	public Long getId() {
		return id;
	}

	public void setId(Long id) {
		this.id = id;
	}

	public String getAlertId() {
		return alertId;
	}

	public void setAlertId(String alertId) {
		this.alertId = alertId;
	}

	public String getGroupId() {
		return groupId;
	}

	public void setGroupId(String groupId) {
		this.groupId = groupId;
	}

	public String getType() {
		return type;
	}

	public void setType(String type) {
		this.type = type;
	}

	public String getSource() {
		return source;
	}

	public void setSource(String from) {
		this.source = from;
	}

	public String getTargetId() {
		return targetId;
	}

	public void setTargetId(String targetId) {
		this.targetId = targetId;
	}

	public String getLevel() {
		return level;
	}

	public void setLevel(String level) {
		this.level = level;
	}

	public String getState() {
		return State;
	}

	public void setState(String state) {
		State = state;
	}

	public String getExtension() {
		return extension;
	}

	public void setExtension(String extension) {
		this.extension = extension;
	}

	public String getPayload() {
		return payload;
	}

	public void setPayload(String payload) {
		this.payload = payload;
	}

	public Date getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Date createdAt) {
		this.createdAt = createdAt;
	}

	public Date getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Date updatedAt) {
		this.updatedAt = updatedAt;
	}

	public Date getDeletedAt() {
		return deletedAt;
	}

	public void setDeletedAt(Date deletedAt) {
		this.deletedAt = deletedAt;
	}
	
	public String getExtensionAttribute(String name) {
		JSONObject json = JSONObject.fromObject(this.getExtension());
		if(json != null && json.containsKey(name)) {
			return json.getString(name);
		}
		return "";
	}

	public void setExtensionAttribute(String name, String value) {
		JSONObject json = new JSONObject();
		try {
			json = JSONObject.fromObject(this.getExtension());
			if(json == null) {
				json = new JSONObject();
			}
			
		} catch (Exception e) {
			
		}
		json.put(name, value);
		setExtension(json.toString());
	}

	@Override
	public int compareTo(Alert arg0) {
		try {
			return this.createdAt.compareTo(arg0.createdAt);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	public static class AlertType {
		private String type;

		public AlertType() {
		}

		public String getType() {
			return type;
		}

		public void setType(String type) {
			this.type = type;
		}

		@Override
		public String toString() {
			return type;
		}
	}
}

