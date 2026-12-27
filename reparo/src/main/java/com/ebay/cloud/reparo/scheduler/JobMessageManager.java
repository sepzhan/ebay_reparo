package com.ebay.cloud.reparo.scheduler;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.peers.IInstanceConfigurationHook;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.peers.PeersMessageManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hazelcast.config.Config;
import com.hazelcast.config.ListenerConfig;
import com.hazelcast.config.TopicConfig;
import com.hazelcast.topic.MessageListener;

public class JobMessageManager {
	private boolean initialized = false;

	private JobMessageManager() {
		try {
			initialize();
		} catch (Exception e) {
			LOG.ERROR(this, e, "Initalize Job Message Manager failue.");
		}
	}

	private static class Instance {
		private static final JobMessageManager INSTANCE = new JobMessageManager();
	}

	public static JobMessageManager instance() {
		return Instance.INSTANCE;
	}

	public synchronized boolean initialize() throws Exception {
		if (!initialized) {
			try {
				initialized = true;
			} catch (Exception e) {
				throw e;
			}
		}
		return initialized;
	}

	public void forceCancel(JobId jobId, Boolean force, String targetHost) {
		updateJobStatusIfNotOnline(jobId, targetHost, JobStatusEnum.CANCELLED);
		sendJobMessage(jobId.toString(), JobAction.FORCE_CANCEL, targetHost, Boolean.toString(force));
	}

	public void cancelJob(JobId jobId, String targetHost) {
		updateJobStatusIfNotOnline(jobId, targetHost, JobStatusEnum.CANCELLED);
		sendJobMessage(jobId.toString(), JobAction.CANCEL, targetHost, null);
	}

	public void cancelCronJob(JobId jobId, String targetHost, String user) {
		updateJobStatusIfNotOnline(jobId, targetHost, JobStatusEnum.CANCELLED);
		sendJobMessage(jobId.toString(), JobAction.CANCEL_CRON, targetHost, user);
	}

	public void scheduleJob(JobId jobId, String targetHost) {
		sendJobMessage(jobId.toString(), JobAction.SCHEDULE, targetHost, null);
	}

	public void pauseJob(JobId jobId, String targetHost) {
		updateJobStatusIfNotOnline(jobId, targetHost, JobStatusEnum.PAUSED);
		sendJobMessage(jobId.toString(), JobAction.PAUSE, targetHost, null);
	}

	public void resumeJob(JobId jobId, String targetHost) {
		updateJobStatusIfNotOnline(jobId, targetHost, JobStatusEnum.EXECUTING);
		sendJobMessage(jobId.toString(), JobAction.RESUME, targetHost, null);
	}

	public void notifiyScheduledCronJobsUpdate(JobId jobId) {
		List<String> activePeers = PeersManager.getInstance().getOtherActivePeers();
		sendJobMessage(jobId.toString(), JobMessageManager.JobAction.UPDATE_SCHEDULED_CRON_JOBS, activePeers, null);
	}

	public void notifyImmediateFailoverJobs(List<String> jobIds, String targetHost) {
		if (jobIds == null || jobIds.isEmpty()) {
			return;
		}

		if (StringUtils.isBlank(targetHost)) {
			List<String> activePeers = PeersManager.getInstance().getOtherActivePeers();
			if (PaasContext.isDev()) {
				activePeers = PeersManager.getInstance().getActivePeers();
			}
			if (activePeers.isEmpty()) {
				return;
			}
			Collections.shuffle(activePeers);
			targetHost = activePeers.get(0);
		}
		ObjectNode payload = new ObjectNode(JsonNodeFactory.instance);
		payload.put("runsOnHost", PaasContext.getFQDN());
		payload.put("clusterName", SchedulerManager.getClusterName());
		payload.put("jobIds", JacksonUtil.toJSon(jobIds));
		sendJobMessage("2099-01-01|FakeJob.FakeUUID|" + SchedulerManager.getClusterName(),
				JobMessageManager.JobAction.IMMEDIATE_FAILOVER, targetHost, payload.toString());
	}

	public void notifyFailoverJobsAck(List<String> jobIds, String targetHost) {
		if (jobIds == null || jobIds.isEmpty() || StringUtils.isBlank(targetHost)) {
			return;
		}

		if (!PeersManager.getInstance().getOtherActivePeers().contains(targetHost)) {
			return;
		}

		ObjectNode payload = new ObjectNode(JsonNodeFactory.instance);
		payload.put("runsOnHost", PaasContext.getFQDN());
		payload.put("clusterName", SchedulerManager.getClusterName());
		payload.put("jobIds", JacksonUtil.toJSon(jobIds));
		sendJobMessage("2099-01-01|FakeJob.FakeUUID|" + SchedulerManager.getClusterName(),
				JobMessageManager.JobAction.IMMEDIATE_FAILOVER_ACK, targetHost, payload.toString());
	}

	private void updateJobStatusIfNotOnline(JobId jobId, String targetHost, JobStatusEnum jobStatus) {
		List<String> activePeers = PeersManager.getInstance().getActivePeers();
		if (!activePeers.contains(targetHost)) {
			LOG.WARN(this,
					String.format(
							"The message may failed since target host not online, update database directly. jobId: %s, targetHost: %s, jobStatus: %s, activePeers: %s",
							jobId, targetHost, jobStatus, JacksonUtil.toJSon(activePeers)));
			BaseJobDo baseJobDo = MongoBaseJobDAO.getInstance().findJobAndModify(jobId.toString(), "jobStatus",
					jobStatus.name());
			ReparoJobDo reparoJobDo = MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jobId, jobStatus);
			if (baseJobDo == null || reparoJobDo == null) {
				LOG.ERROR(this,
						String.format(
								"The message may failed since target host not online, update database failed, please retry later. jobId: %s, targetHost: %s, jobStatus: %s, activePeers: %s",
								jobId, targetHost, jobStatus, JacksonUtil.toJSon(activePeers)));
			}
		}
	}

	private void sendJobMessage(String jobId, JobAction action, String targetHost, String payload) {
		List<String> targetHosts = new ArrayList<>();
		targetHosts.add(targetHost);

		List<String> activePeers = PeersManager.getInstance().getOtherActivePeers();
		if (!activePeers.contains(targetHost)) {
			JobMessage message = JobMessage.create(jobId, action, targetHosts, payload);
			LOG.WARN(this, String.format("Trying to send message to inactive host[%s]: %s", targetHost,
					JacksonUtil.toJSon(message)));
		}
		sendJobMessage(jobId, action, targetHosts, payload);
	}

	private void sendJobMessage(String jobId, JobAction action, List<String> targetHosts, String payload) {
		if (targetHosts == null || targetHosts.isEmpty()) {
			return;
		}
		JobMessage message = JobMessage.create(jobId, action, targetHosts, payload);
		PeersMessageManager.instance().sendMessage(message, JobMessageConfigurator.REPARO_JOB_OPERATION_TOPIC);
	}

	public static class JobMessageConfigurator implements IInstanceConfigurationHook {
		public static final String REPARO_JOB_OPERATION_TOPIC = "ReparoJobOperation";

		@Override
		public void configureClusterInstance(Config config) {
			Map<String, TopicConfig> mapTopicConfigs = new HashMap<>();

			// ReparoJobOperation
			TopicConfig topicConfig = new TopicConfig();
			topicConfig.setGlobalOrderingEnabled(true);
			topicConfig.setStatisticsEnabled(true);
			topicConfig.setName(REPARO_JOB_OPERATION_TOPIC);
			MessageListener<JobMessage> implementation = new JobMessageListener();
			topicConfig.addMessageListenerConfig(new ListenerConfig(implementation));
			mapTopicConfigs.put(REPARO_JOB_OPERATION_TOPIC, topicConfig);

			config.setTopicConfigs(mapTopicConfigs);
		}

		@Override
		public String getHookName() {
			return "JobMessageConfigurator";
		}
	}

	public static enum JobAction {
		SCHEDULE, CANCEL, FORCE_CANCEL, CANCEL_CRON, PAUSE, RESUME, UPDATE_SCHEDULED_CRON_JOBS, IMMEDIATE_FAILOVER, IMMEDIATE_FAILOVER_ACK
	}

	public static class JobMessage implements Serializable {

		/**
		 * 
		 */
		private static final long serialVersionUID = -3920478033216570137L;

		private String jobId;
		private JobAction action;
		private List<String> targetHosts;
		private String payload;

		public String getJobId() {
			return jobId;
		}

		public void setJobId(String jobId) {
			this.jobId = jobId;
		}

		public JobAction getAction() {
			return action;
		}

		public void setAction(JobAction action) {
			this.action = action;
		}

		public String getPayload() {
			return payload;
		}

		public void setPayload(String payload) {
			this.payload = payload;
		}

		public static JobMessage create(String jobId, JobAction action, List<String> targetHosts, String payload) {
			JobMessage jobMessage = new JobMessage();
			jobMessage.setJobId(jobId);
			jobMessage.setAction(action);
			jobMessage.setTargetHosts(targetHosts);
			jobMessage.setPayload(payload);
			return jobMessage;
		}

		public List<String> getTargetHosts() {
			return targetHosts;
		}

		public void setTargetHosts(List<String> targetHosts) {
			this.targetHosts = targetHosts;
		}
	}
}
