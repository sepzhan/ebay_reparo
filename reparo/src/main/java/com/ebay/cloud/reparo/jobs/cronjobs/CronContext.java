package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;

import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;

/**
 * Cron Context
 */
public class CronContext extends JobContext {
	public CronContext(final ExecutionContext ctx, final SchedulerManager scheduler) throws Exception {
		super(ctx, scheduler, "CronJob");
	}

	public String logMessaging(String jobName, final long curTime) {
		StringBuffer messageBuf = new StringBuffer();
		try {
			messageBuf.append("Job id:" + getJobId().toString());
			messageBuf.append("</br>");
			messageBuf.append("Current time:" + new Date().toString());
			messageBuf.append("</br>");
			messageBuf.append("Trigger Description:" + m_context.getTriggerDescription());

			if (MessagingManager.isAvailable()) {
				String logMessage = messageBuf.toString();
				if (logMessage.length() >= 500) {
					logMessage = logMessage.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.jobsystem,
						MessagingManager.TYPE.JOBSYSTEM, Long.toString(curTime), logMessage, jobName);
			}
		} catch (Exception e) {
			// ignore
		}
		return messageBuf.toString();
	}
}
