package com.ebay.cloud.reparo.scheduler;

import java.text.ParseException;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobExecutionContext;
import org.quartz.Trigger;
import org.quartz.Trigger.CompletedExecutionInstruction;

import com.ebay.cloud.reparo.util.LOG;

import org.quartz.TriggerListener;
import org.quartz.TriggerUtils;
import org.quartz.impl.triggers.CronTriggerImpl;

public class ReparoTriggerListener implements TriggerListener {
	private final String m_name;

	ReparoTriggerListener(String name) {
		m_name = name;
	}

	@Override
	public String getName() {
		return m_name;
	}

	@Override
	public void triggerFired(Trigger trigger, JobExecutionContext context) {
		LOG.INFO(this, "triggerFired: " + new JobId(trigger.getJobKey(), SchedulerManager.getClusterName()));
	}

	@Override
	public boolean vetoJobExecution(Trigger trigger, JobExecutionContext context) {
		LOG.DEBUG(this, "vetoJobExecution: " + new JobId(trigger.getJobKey(), SchedulerManager.getClusterName()));

		try {
			String jobStatus = context.getJobDetail().getJobDataMap().getString(JobUtils.KEY_JOBSTATUS);
			if (StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.PAUSED.name())) {
				LOG.INFO(this, "vetoJobExecution: due to already PAUSED: "
						+ new JobId(trigger.getJobKey(), SchedulerManager.getClusterName()));
				return true;
			}
			//
			if (trigger instanceof CronTriggerImpl) {
				CronTriggerImpl cronTrigger = (CronTriggerImpl) trigger;
				Date nextFireTime = cronTrigger.getNextFireTime();
				Date previousFireTime = cronTrigger.getPreviousFireTime();
				if (SchedulerManager.getInstance().getJobTriggerVetoMap().containsKey(cronTrigger.getKey())) {
					SchedulerManager.getInstance().getJobTriggerVetoMap().remove(cronTrigger.getKey());
					LOG.INFO(this, "vetoJobExecution: due to triggerMisfired: "
							+ ExecutionContext.getTriggerDescription(cronTrigger));
					return true;
				}
			}
		} catch (Exception e) {
			// ignore
		}
		return false;
	}

	@Override
	public void triggerMisfired(Trigger trigger) {
		LOG.WARN(this, "triggerMisfired: " + new JobId(trigger.getJobKey(), SchedulerManager.getClusterName())
				+ " with trigger: " + ExecutionContext.getTriggerDescription(trigger));
		try {
			if (trigger instanceof CronTriggerImpl) {
				CronTriggerImpl cronTrigger = (CronTriggerImpl) trigger;
				Date nextFireTime = cronTrigger.getNextFireTime();
				Date previousFireTime = cronTrigger.getPreviousFireTime();
				if (nextFireTime.compareTo(previousFireTime) <= 0) {
					LOG.INFO(this, "trigger will be veto: due to the invalid nextfire time is detected: "
							+ ExecutionContext.getTriggerDescription(cronTrigger));
					SchedulerManager.getInstance().getJobTriggerVetoMap().put(trigger.getKey(), true);
				}
				Date currentTime = Calendar.getInstance().getTime();
				if (currentTime.before(nextFireTime)) {
					LOG.WARN(this, "trigger will be veto: due to the nextfire time is not comming: "
							+ ExecutionContext.getTriggerDescription(cronTrigger));
					SchedulerManager.getInstance().getJobTriggerVetoMap().put(trigger.getKey(), true);
				}
			}
		} catch (Exception e) {
			// ignore
		}
	}

	@Override
	public void triggerComplete(Trigger trigger, JobExecutionContext context,
			CompletedExecutionInstruction triggerInstructionCode) {
		LOG.DEBUG(this, "triggerComplete: " + new JobId(trigger.getJobKey(), SchedulerManager.getClusterName()));
	}
}
