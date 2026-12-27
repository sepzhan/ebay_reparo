package com.ebay.cloud.reparo.scheduler;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.Trigger;
import org.quartz.impl.triggers.AbstractTrigger;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;

import net.sf.json.JSONObject;

public class ExecutionContext {
	
	private final JobExecutionContext m_qctx;
	private final JobDetail m_jobDetail;
	private final JobStateData m_data;
	private final JobId m_jobId;
	private Trigger m_trigger;

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
	
	public ExecutionContext(JobExecutionContext _qctx) {
		m_qctx = _qctx;
		m_jobDetail = m_qctx.getJobDetail();
		m_data = new JobStateData(m_jobDetail.getJobDataMap());
		m_jobId = new JobId(m_jobDetail.getKey(), SchedulerManager.getClusterName());
		m_trigger = m_qctx.getTrigger();
		if (m_trigger == null) {
			throw new NullPointerException("missing trigger");
		}
	}

	public JobId getJobId() {
		return m_jobId;
	}


	public boolean isRecovering() {
		return m_qctx.isRecovering();
	}

	public String getStatusMessage() {
		String result = m_jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTATUSMSG);
		return (result == null) ? "" : result;	
	}	
	
	public void setJobStatusMsg(String msg) {
		String nmsg = (msg == null) ? "" : msg;
		m_jobDetail.getJobDataMap().put(JobUtils.KEY_JOBSTATUSMSG, nmsg);
	}

	public void setComplete() {
		markJobCompleteAndUnschedule(JobStatusEnum.COMPLETED);
	}
	
	public void setError() {
		markJobCompleteAndUnschedule(JobStatusEnum.ERROR);
	}

	public void setCompleteWithWarning() {
		markJobCompleteAndUnschedule(JobStatusEnum.WARNING);
		
	}
	
	private void markJobCompleteAndUnschedule(JobStatusEnum status) {
		m_jobDetail.getJobDataMap().put(JobUtils.KEY_JOBSTATUS, String.valueOf(status));
		Date endDate = new Date();
		m_jobDetail.getJobDataMap().put(JobUtils.KEY_JOBENDDATE, 
		    JobUtils.dateAsString(endDate));
        LOG.DEBUG(this, "Job complete: " + m_jobId.toString());
		
        //stop the firing
		if (m_trigger instanceof AbstractTrigger) {
			((AbstractTrigger)m_trigger).setEndTime(endDate);
            ((AbstractTrigger)m_trigger).setNextFireTime(null);
		} else {
            LOG.ERROR(this, "Unexpected trigger type, not AbstractTrigger.");
		}
        try {
            s_scheduler.unscheduleJobLocally(m_jobId);
        } catch (Exception e) {
            LOG.ERROR(this, e, "Failure unscheduling job: " + m_jobId.toString());
        }
	}

	public JobStatusEnum getJobStatus() {
		String statusName = m_jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS);	
		if (statusName == null) {
			return JobStatusEnum.UNKNOWN;
		}
		JobStatusEnum result;
		try {
			result = JobStatusEnum.valueOf(statusName);
		} catch (Exception e) {
			return JobStatusEnum.UNKNOWN;
		}
		return result;
	}

	void setJobStatus(JobStatusEnum status) {
		m_jobDetail.getJobDataMap().put(JobUtils.KEY_JOBSTATUS,status.name());	
	}
	
	
	public JobStateData getJobStateData() {
		return m_data;
	}

	public void delayJob(int delaySec) {
		if (delaySec <= PaasContext.getIntProperty("Jobsched.stage_interval", 10)) {
			delaySec = PaasContext.getIntProperty("Jobsched.v2.delay.min", 60);
			if (delaySec <= 0) {
				delaySec = 60;
			}
		}
		Trigger t = s_scheduler.delayJob(m_jobId, m_trigger.getKey(), delaySec);
		if (t != null) {
			m_trigger = t;
		}
	}

	public Boolean isCronRunNowGroup() {
		if (m_trigger == null) {
			return false;
		}
		try {
			String triggerGroup = ((AbstractTrigger) m_trigger).getGroup();
			return StringUtils.equals(triggerGroup, JobUtils.TRIGGER_GROUP_CRON_RUNNOW);
		} catch (Exception e) {
			return false;
		}
	}
	
	public Boolean isCronGroup() {
		if (m_trigger == null) {
			return false;
		}
		try {
			String triggerGroup = ((AbstractTrigger) m_trigger).getGroup();
			return StringUtils.equals(triggerGroup, JobUtils.TRIGGER_GROUP_CRON);
		} catch (Exception e) {
			return false;
		}
	}

	public String getTriggerDescription() {
		return getTriggerDescription(m_trigger);
	}

	public static String getTriggerDescription(Trigger trigger) {
		if (trigger == null) {
			return "";
		}
		try {
			JSONObject description = new JSONObject();
			description.put("key", trigger.getKey());
			if (PaasContext.getFQDN() != null)
				description.put("hostname", PaasContext.getFQDN());
			if (trigger.getPreviousFireTime() != null)
				description.put("previousFireTime", getStringFromDate(trigger.getPreviousFireTime()));
			if (trigger.getNextFireTime() != null)
				description.put("nextFireTime", getStringFromDate(trigger.getNextFireTime()));
			description.put("misfireInstruction", trigger.getMisfireInstruction());
			description.put("priority", trigger.getPriority());
			if (trigger.getStartTime() != null)
				description.put("startTime", getStringFromDate(trigger.getStartTime()));
			if (trigger.getEndTime() != null)
				description.put("endTime", getStringFromDate(trigger.getEndTime()));
			return description.toString();
		} catch (Exception e) {
			return "";
		}
	}

	private static String getStringFromDate(Date date) {
		if (date == null) {
			return "";
		}
		try {
			DateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
			return df.format(date);
		} catch (Exception e) {
			// ignore
		}
		return "";
	}
}
