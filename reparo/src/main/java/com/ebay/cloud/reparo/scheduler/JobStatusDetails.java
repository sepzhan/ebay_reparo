package com.ebay.cloud.reparo.scheduler;

import java.util.Date;

import net.sf.json.JSON;

public class JobStatusDetails {

	private Date m_created = null, m_updated = null, m_startTime = null, m_endTime = null;
	private final JobId m_id;
	private String m_owner = null, m_statusMsg = null;
	private String m_result = null;
	private JobStatusEnum m_status = JobStatusEnum.UNKNOWN;
	private JobStateData m_data = null;
	private SchedulerManager.StatusDetailLevel m_detailLevel = SchedulerManager.StatusDetailLevel.FINE;

	public JobStatusDetails(JobId id) {
		if (id == null) {
			throw new NullPointerException("id cannot be null");
		}
		m_id = id;
	}

	public JobId getId() {
		return m_id;
	}

	public Date getCreated() {
		return m_created;
	}

	public Date getUpdated() {
		return m_updated;
	}

	public Date getStartTime() {
		return m_startTime;
	}

	public Date getEndTime() {
		return m_endTime;
	}

	public String getOwner() {
		return m_owner;
	}

	public JobStatusEnum getStatus() {
		return m_status;
	}

	public String getStatusMsg() {
		return m_statusMsg;
	}

	public String getResult() {
		return m_result;
	}

	public JobStateData getJobStateData() {
		return m_data;
	}

	public SchedulerManager.StatusDetailLevel getDetailLevel() {
		return m_detailLevel;
	}

	void setCreated(Date created) {
		m_created = created;
	}

	void setUpdated(Date updated) {
		m_updated = updated;
	}

	void setStartTime(Date startTime) {
		m_startTime = startTime;
	}

	void setEndTime(Date endTime) {
		m_endTime = endTime;
	}

	void setOwner(String owner) {
		m_owner = owner;
	}

	void setStatusMsg(String statusMsg) {
		m_statusMsg = statusMsg;
	}

	void setResult(String result) {
		m_result = result;
	}

	void setStatus(JobStatusEnum status) {
		m_status = status;
	}

	void setJobStateData(JobStateData data) {
		m_data = data;
	}

	void setDetailLevel(SchedulerManager.StatusDetailLevel _detailLevel) {
		m_detailLevel = _detailLevel;
	}
}
