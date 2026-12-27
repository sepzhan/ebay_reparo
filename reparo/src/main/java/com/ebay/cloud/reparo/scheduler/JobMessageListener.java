package com.ebay.cloud.reparo.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;
import org.quartz.JobDetail;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.JobMessageManager.JobMessage;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.hazelcast.topic.Message;
import com.hazelcast.topic.MessageListener;

public class JobMessageListener implements MessageListener<JobMessage> {
	private final Executor messageExecutor;

	JobMessageListener() {
		messageExecutor = new ThreadPoolExecutor(
				PaasContext.getIntProperty("Jobsched.v2.jobs.message.listener.tasks.core.threads", 10),
				PaasContext.getIntProperty("Jobsched.v2.jobs.message.listener.tasks.max.threads", 50),
				PaasContext.getIntProperty("obsched.v2.jobs.message.listener.tasks.time", 60) * 1000,
				TimeUnit.MILLISECONDS, new LinkedBlockingQueue<Runnable>());
		((ThreadPoolExecutor) messageExecutor).allowCoreThreadTimeOut(true);
	}

	@Override
	public void onMessage(Message<JobMessage> message) {
		final JobMessage jobMessage = message.getMessageObject();

		messageExecutor.execute(new Runnable() {
			public void run() {
				try {
					LOG.INFO(this, "Start to process job message: " + JacksonUtil.toJSon(jobMessage));
					process(jobMessage);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to process message: " + JacksonUtil.toJSon(jobMessage));
				}
			}
		});
	}

	private void process(JobMessage jobMessage) throws Exception {
		LOG.DEBUG(this, "Message processing: " + JacksonUtil.toJSon(jobMessage));
		if (jobMessage.getTargetHosts() == null || jobMessage.getTargetHosts().isEmpty()) {
			LOG.ERROR(this, "Empty target host detected");
			return;
		}

		if (!jobMessage.getTargetHosts().contains(PaasContext.getFQDN())) {
			LOG.INFO(this, "Skip the message not to current host");
			return;
		}

		JobId jobId = JobId.createFromString(jobMessage.getJobId());
		if (!JobMessageManager.JobAction.SCHEDULE.equals(jobMessage.getAction())
				&& !JobMessageManager.JobAction.UPDATE_SCHEDULED_CRON_JOBS.equals(jobMessage.getAction())
				&& !JobMessageManager.JobAction.IMMEDIATE_FAILOVER.equals(jobMessage.getAction())
				&& !JobMessageManager.JobAction.IMMEDIATE_FAILOVER_ACK.equals(jobMessage.getAction())) {
			// JobDetail d =
			// SchedulerManager.getInstance().getLocalJobDetail(jobId.getKey());
			// if (d == null) {
			// // Message receiver check failed
			// throw new IllegalArgumentException("job does not exist for id=" +
			// jobId);
			// }

			// String runsOnHost =
			// d.getJobDataMap().getString(JobUtils.KEY_JOBRUNSONHOST_V2);
			// if (!jobMessage.getTargetHosts().contains(runsOnHost)) {
			// // Should not happen
			// LOG.ERROR(this, "Skip the message not to the target host: " +
			// JacksonUtil.toJSon(jobMessage));
			// return;
			// }

			JobStatusDetails jobStatusDetails = SchedulerManager.getInstance().getJobStatus(jobId);
			if (jobStatusDetails == null) {
				throw new IllegalArgumentException("job does not exist, id=" + jobId);
			}

			String runsOnHost = jobStatusDetails.getJobStateData().getRunsOnHost();
			if (!StringUtils.equalsIgnoreCase(runsOnHost, PaasContext.getFQDN())) {
				throw new IllegalArgumentException(String.format(
						"Job is in failover state, please try later. Target Hosts: %s. Running on Host: %s, Current Host: %s. Job Id: %s",
						JacksonUtil.toJSon(jobMessage.getTargetHosts()), runsOnHost, PaasContext.getFQDN(),
						jobId.toString()));
			}
		}

		switch (jobMessage.getAction()) {
		case SCHEDULE:
			scheduleJob(jobId, jobMessage);
			break;
		case CANCEL:
			cancelJob(jobId, jobMessage);
			break;
		case FORCE_CANCEL:
			forceCancelJob(jobId, jobMessage);
			break;
		case CANCEL_CRON:
			cancelCronJob(jobId, jobMessage);
			break;
		case PAUSE:
			pauseJob(jobId, jobMessage);
			break;
		case RESUME:
			resumeJob(jobId, jobMessage);
			break;
		case UPDATE_SCHEDULED_CRON_JOBS:
			updateScheduledJobs(jobId, jobMessage);
			break;
		case IMMEDIATE_FAILOVER:
			failoverJobs(jobMessage);
			break;
		case IMMEDIATE_FAILOVER_ACK:
			failoverJobsAck(jobMessage);
			break;
		default:
			break;
		}
	}

	private void scheduleJob(JobId jobId, JobMessage jobMessage) throws Exception {
		SchedulerManager.getInstance().scheduleRemoteJobLocally(jobId);
	}

	private void cancelJob(JobId jobId, JobMessage jobMessage) throws Exception {
		SchedulerManager.getInstance().markCancelInProgressLocally(jobId);
	}

	private void forceCancelJob(JobId jobId, JobMessage jobMessage) throws Exception {
		SchedulerManager.getInstance().cancelJobLocally(jobId, Boolean.parseBoolean(jobMessage.getPayload()));
	}

	private void cancelCronJob(JobId jobId, JobMessage jobMessage) throws Exception {
		JobsManager.getInstance().getCronManager().unscheduleCronJobLocally(jobId, jobMessage.getPayload());
	}

	private void pauseJob(JobId jobId, JobMessage jobMessage) throws Exception {
		SchedulerManager.getInstance().pauseJobLocally(jobId);
	}

	private void resumeJob(JobId jobId, JobMessage jobMessage) throws Exception {
		SchedulerManager.getInstance().resumeJobLocally(jobId);
	}

	private void updateScheduledJobs(JobId jobId, JobMessage jobMessage) throws Exception {
		JobsCronManager.checkScheduledJobsLocally();
	}

	private void failoverJobs(JobMessage jobMessage) throws Exception {
		JsonNode payload = JacksonUtil.readValue(jobMessage.getPayload(), JsonNode.class);
		if (payload == null) {
			LOG.ERROR(this, String.format("Failed to read payload as json from job message: %s",
					JacksonUtil.toJSon(jobMessage)));
			return;
		}

		try {
			String runsOnHost = payload.get("runsOnHost").asText();
			String clusterName = payload.get("clusterName").asText();
			List<String> jobIds = JacksonUtil.toList(payload.get("jobIds").asText(), String.class);
			if (!jobIds.isEmpty()) {
				ArrayNode competeSuccJobIds = JobFailoverDaemon.doImmediateFailoverJobsLocally(runsOnHost, clusterName,
						jobIds);
				if (competeSuccJobIds != null && competeSuccJobIds.size() > 0) {
					List<String> needRecoveryjobIds = new ArrayList<>();
					for (JsonNode jobId : competeSuccJobIds) {
						needRecoveryjobIds.add(jobId.asText());
					}
					JobRecoveryDaemon.doImmediateRecoveryJobsLocally(runsOnHost, needRecoveryjobIds);
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, "Failed do the immediate failover");
		}
	}

	private void failoverJobsAck(JobMessage jobMessage) throws Exception {
		JsonNode payload = JacksonUtil.readValue(jobMessage.getPayload(), JsonNode.class);
		if (payload == null) {
			LOG.ERROR(this, String.format("Failed to read payload as json from job message: %s",
					JacksonUtil.toJSon(jobMessage)));
			return;
		}

		try {
			String runsOnHost = payload.get("runsOnHost").asText();
			if (StringUtils.equalsIgnoreCase(runsOnHost, PaasContext.getFQDN())) {
				return;
			}

			List<String> jobIds = JacksonUtil.toList(payload.get("jobIds").asText(), String.class);
			if (jobIds != null && !jobIds.isEmpty()) {
				for (String jobIdStr : jobIds) {
					JobId jobId = JobId.createFromString(jobIdStr);
					SchedulerManager.getInstance().deleteJobFromLocal(jobId);
				}
			}
		} catch (Exception e) {
			LOG.WARN(this, "Failed do the failover ack action");
		}
	}
}
