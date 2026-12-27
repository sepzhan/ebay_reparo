package com.ebay.cloud.reparo.scheduler;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.sql.SQLException;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.core.HttpHeaders;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDataMap;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.api.v2.Cluster;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoInstanceDao;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoInstance;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzTrigger;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class LocalSchedulerMonitoring {
	private HsqlConnectionProvider hprovider = null;

	public LocalSchedulerMonitoring(HsqlConnectionProvider hsqlConnectionProvider) {
		setHprovider(hsqlConnectionProvider);
	}

	public HsqlConnectionProvider getHprovider() {
		return hprovider;
	}

	public void setHprovider(HsqlConnectionProvider hprovider) {
		this.hprovider = hprovider;
	}

	// ReparoQrtzTrigger
	public List<ReparoQrtzTrigger> getTriggers(String triggerName, String triggerState, Long prevFireTime)
			throws SQLException {
		String sql = "SELECT SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP, JOB_NAME, JOB_GROUP, DESCRIPTION, "
				+ "NEXT_FIRE_TIME, PREV_FIRE_TIME, PRIORITY, TRIGGER_STATE, TRIGGER_TYPE, "
				+ "START_TIME, END_TIME, CALENDAR_NAME, MISFIRE_INSTR FROM REPARO_QRTZ_TRIGGERS ";
		if (StringUtils.isNotBlank(triggerName)) {
			sql += " WHERE TRIGGER_NAME = '" + triggerName + "'";
		} else if (StringUtils.isNotBlank(triggerState)) {
			sql += " WHERE TRIGGER_STATE = '" + triggerState + "'";
		}

		if (prevFireTime != null && prevFireTime >= -1) {
			if (!StringUtils.contains(sql, "WHERE")) {
				sql += " WHERE PREV_FIRE_TIME = " + prevFireTime;
			} else {
				sql += " AND PREV_FIRE_TIME = " + prevFireTime;
			}
		}
		List<ReparoQrtzTrigger> triggers = hprovider.query(ReparoQrtzTrigger.class, sql);
		return triggers;
	}

	// ReparoQrtzCronTrigger
	public List<ReparoQrtzCronTrigger> getCronTriggers(String triggerName) throws SQLException {
		String sql = "SELECT SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP, CRON_EXPRESSION, TIME_ZONE_ID FROM REPARO_QRTZ_CRON_TRIGGERS ";
		if (StringUtils.isNotBlank(triggerName)) {
			sql += " WHERE TRIGGER_NAME = '" + triggerName + "'";
		}
		List<ReparoQrtzCronTrigger> triggers = hprovider.query(ReparoQrtzCronTrigger.class, sql);
		return triggers;
	}

	// Not Scheduled ReparoQrtzTrigger
	public List<ReparoQrtzTrigger> getPendingTriggers() throws SQLException {
		String sql = "SELECT SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP, JOB_NAME, JOB_GROUP, DESCRIPTION, "
				+ "NEXT_FIRE_TIME, PREV_FIRE_TIME, PRIORITY, TRIGGER_STATE, TRIGGER_TYPE, "
				+ "START_TIME, END_TIME, CALENDAR_NAME, MISFIRE_INSTR FROM REPARO_QRTZ_TRIGGERS WHERE PREV_FIRE_TIME = -1 AND TRIGGER_STATE = 'WAITING'";
		List<ReparoQrtzTrigger> triggers = hprovider.query(ReparoQrtzTrigger.class, sql);
		return triggers;
	}

	// ReparoQrtzSimpleTrigger
	public List<ReparoQrtzSimpleTrigger> getSimpleTriggers(String triggerName) throws SQLException {
		String sql = "SELECT SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP, REPEAT_COUNT, REPEAT_INTERVAL, TIMES_TRIGGERED FROM REPARO_QRTZ_SIMPLE_TRIGGERS";
		if (StringUtils.isNotBlank(triggerName)) {
			sql += " WHERE TRIGGER_NAME = '" + triggerName + "'";
		}
		List<ReparoQrtzSimpleTrigger> simpleTriggers = hprovider.query(ReparoQrtzSimpleTrigger.class, sql);
		return simpleTriggers;
	}

	// ReparoQrtzFiredTrigger
	public List<ReparoQrtzFiredTrigger> getFiredTriggers(String triggerName) throws SQLException {
		String sql = "SELECT SCHED_NAME, ENTRY_ID, TRIGGER_NAME, INSTANCE_NAME, FIRED_TIME, PRIORITY, STATE,"
				+ " JOB_NAME, JOB_GROUP, IS_NONCONCURRENT, REQUESTS_RECOVERY, SCHED_TIME FROM REPARO_QRTZ_FIRED_TRIGGERS";
		if (StringUtils.isNotBlank(triggerName)) {
			sql += " WHERE TRIGGER_NAME = '" + triggerName + "'";
		}
		List<ReparoQrtzFiredTrigger> firedTriggers = hprovider.query(ReparoQrtzFiredTrigger.class, sql);
		return firedTriggers;
	}

	// ReparoQrtzLock
	public List<ReparoQrtzLock> getLocks() throws SQLException {
		String sql = "SELECT SCHED_NAME, LOCK_NAME FROM REPARO_QRTZ_LOCKS";
		List<ReparoQrtzLock> locks = hprovider.query(ReparoQrtzLock.class, sql);
		return locks;
	}

	// ReparoQrtzSchedulerState
	public List<ReparoQrtzSchedulerState> getSchedulerStates() throws SQLException {
		String sql = "SELECT SCHED_NAME, INSTANCE_NAME, LAST_CHECKIN_TIME, CHECKIN_INTERVAL FROM REPARO_QRTZ_SCHEDULER_STATE";
		List<ReparoQrtzSchedulerState> schedulerStates = hprovider.query(ReparoQrtzSchedulerState.class, sql);
		return schedulerStates;
	}

	// ReparoQrtzJobDetail
	public List<ReparoQrtzJobDetail> getReparoQrtzJobDetails(String jobName, Boolean detailAllowed)
			throws SQLException {
		String sql = "SELECT SCHED_NAME, JOB_NAME, JOB_GROUP, JOB_CREATED, JOB_CLASS_NAME,"
				+ "IS_DURABLE, IS_NONCONCURRENT, IS_UPDATE_DATA, REQUESTS_RECOVERY, JOB_ID FROM REPARO_QRTZ_JOB_DETAILS";
		if (StringUtils.isNotBlank(jobName)) {
			if (detailAllowed) {
				sql = "SELECT SCHED_NAME, JOB_NAME, JOB_GROUP, JOB_CREATED, JOB_CLASS_NAME,"
						+ "IS_DURABLE, IS_NONCONCURRENT, IS_UPDATE_DATA, REQUESTS_RECOVERY, JOB_DATA, JOB_ID FROM REPARO_QRTZ_JOB_DETAILS";
			}
			sql += " WHERE JOB_NAME = '" + jobName + "'";
		}
		List<ReparoQrtzJobDetail> jobDetails = hprovider.query(ReparoQrtzJobDetail.class, sql);
		return jobDetails;
	}

	public static JSONObject getAllInstanceJobMetrics(List<Entity> instances,
			Boolean updateIfLastReportedByCurrentHost) {
		JSONObject instanceJobMetrics = null;
		String instanceJobMetricsKey = PaasContext.getProperty("health.timers.check.jobs.metrics.instances",
				"Health.Timers.Check.InstanceJobMetricsKey");

		Object cachedVal = CacheManager.getInstance().get(instanceJobMetricsKey);
		if (cachedVal != null) {
			instanceJobMetrics = (JSONObject) cachedVal;
			String reportedBy = (String) instanceJobMetrics.get("reportedBy");
			if (updateIfLastReportedByCurrentHost
					&& StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), reportedBy)) {
				instanceJobMetrics = null;
			}
		}

		if (instanceJobMetrics == null) {
			instanceJobMetrics = getInstanceJobMetricsFromRemote(true, true, instances);
			CacheManager.getInstance().set(instanceJobMetricsKey, instanceJobMetrics, 60 - 1);
		}
		return instanceJobMetrics;
	}

	private static JSONObject getInstanceJobMetricsFromRemote(Boolean skipScheduledJobIds,
			Boolean skipLongRunningJobIds, List<Entity> instances) {
		if (instances == null) {
			instances = getClusterInstance(null);
		}
		JSONArray instanceJobSummaryArr = new JSONArray();

		Integer numberOfJobs = 0;
		Integer numberOfScheduledJobs = 0;
		Integer numberOfRunningJobs = 0;
		Integer numberOfLongRunningJobs = 0;
		Long maxScheduleTimeInSeconds = 0L;
		Long averageScheduleTimeInSeconds = 0L;
		Integer runningThreadCount = 0;
		Map<String, Integer> jobsDistributionByName = new HashMap<>();
		ArrayNode scheduledJobIds = new ArrayNode(JsonNodeFactory.instance);
		ArrayNode longRunningJobIds = new ArrayNode(JsonNodeFactory.instance);

		Integer activeInstanceCount = 0;
		List<String> activePeers = PeersManager.getInstance().getActivePeers();

		for (Entity instance : instances) {
			String host = instance.get("instanceId");
			Long scheduledJobsOnHost = MongoReparoJobDAO.getInstance().countScheduledJobsByHost(host);
			Long runningJobsOnHost = MongoReparoJobDAO.getInstance().countRunningJobsByHost(host);
			// Long pausedJobsOnHost =
			// MongoReparoJobDAO.getInstance().countPausedJobsByHost(host);
			JSONObject instanceJobSummary = new JSONObject();
			instanceJobSummary.put("id", host);
			JSONObject instancePersistentJobs = new JSONObject();
			instancePersistentJobs.put("scheduledJobs", scheduledJobsOnHost);
			instancePersistentJobs.put("runningJobs", runningJobsOnHost);
			// instanceJobSummary.put("pauseJobs", pausedJobsOnHost);
			instance.set("persistentJobs", instancePersistentJobs.toString());
			instanceJobSummary.put("persistentJobs", instancePersistentJobs);

			if (activePeers.contains(MongoDaoManager.instance().getHostName())) {
				String targetHost = host;
				if (PaasContext.isDev()) {
					targetHost = "localhost";
				}
				String url = "http://" + targetHost
						+ ":8080/reparo/v2/cluster/jobs/metrics/local?skipTriggerDetails=true&skipScheduledJobIds="
						+ skipScheduledJobIds + "&skipLongRunningJobIds=" + skipLongRunningJobIds;

				try {
					ArrayNode instanceMetrics = retrieveRemoteEntityJson(url);
					if (instanceMetrics != null && instanceMetrics.size() > 0) {
						for (JsonNode jsonNode : instanceMetrics) {
							String name = jsonNode.get("_name").asText();
							JsonNode detailVal = jsonNode.get(name);

							numberOfJobs += detailVal.get("numberOfJobs").asInt();
							numberOfScheduledJobs += detailVal.get("numberOfScheduledJobs").asInt();
							numberOfRunningJobs += detailVal.get("numberOfRunningJobs").asInt();
							numberOfLongRunningJobs += detailVal.get("numberOfLongRunningJobs").asInt();
							Long maxScheduleTimeInSecondsInInstance = detailVal.get("maxScheduleTimeInSeconds")
									.asLong();
							if (maxScheduleTimeInSecondsInInstance > maxScheduleTimeInSeconds) {
								maxScheduleTimeInSeconds = maxScheduleTimeInSecondsInInstance;
							}
							averageScheduleTimeInSeconds += detailVal.get("averageScheduleTimeInSeconds").asLong();
							runningThreadCount += detailVal.get("runningThreadCount").asInt();

							if (detailVal.has("jobsDistributionByName")) {
								@SuppressWarnings("unchecked")
								Map<String, Integer> intanceJobsDistributionByName = JacksonUtil
										.convertValue(detailVal.get("jobsDistributionByName"), Map.class);
								if (intanceJobsDistributionByName != null && !intanceJobsDistributionByName.isEmpty()) {
									for (String jobSimpleName : intanceJobsDistributionByName.keySet()) {
										Integer jobsCount = intanceJobsDistributionByName.get(jobSimpleName);
										Integer jobsCountByName = jobsDistributionByName.get(jobSimpleName);
										if (jobsCountByName == null) {
											jobsCountByName = 0;
										}
										jobsDistributionByName.put(jobSimpleName, jobsCountByName + jobsCount);
									}
								}
							}

							if (!skipScheduledJobIds && detailVal.has("scheduledJobIds")) {
								scheduledJobIds.addAll((ArrayNode) detailVal.get("scheduledJobIds"));
							}

							if (!skipLongRunningJobIds && detailVal.has("longRunningJobIds")) {
								longRunningJobIds.addAll((ArrayNode) detailVal.get("longRunningJobIds"));
							}

							activeInstanceCount++;

							instance.set("scheduler", detailVal.toString());
							instanceJobSummary.put("scheduler", JSONObject.fromObject(detailVal.toString()));
							break;
						}
					}
				} catch (Exception e) {
					LOG.ERROR(Cluster.class,
							String.format("Failed to get the status of host %s due to %s", host, e.getMessage()));
				}
			}

			instanceJobSummaryArr.add(instanceJobSummary);
		}

		JSONObject jobScheduleSummary = new JSONObject();
		if (activeInstanceCount > 0) {
			averageScheduleTimeInSeconds = averageScheduleTimeInSeconds / activeInstanceCount;
		}
		jobScheduleSummary.put("numberOfJobs", numberOfJobs);
		jobScheduleSummary.put("numberOfScheduledJobs", numberOfScheduledJobs);
		jobScheduleSummary.put("numberOfRunningJobs", numberOfRunningJobs);
		jobScheduleSummary.put("numberOfLongRunningJobs", numberOfLongRunningJobs);
		jobScheduleSummary.put("maxScheduleTimeInSeconds", maxScheduleTimeInSeconds);
		jobScheduleSummary.put("averageScheduleTimeInSeconds", averageScheduleTimeInSeconds);
		jobScheduleSummary.put("jobsDistributionByName",
				JacksonUtil.convertValue(jobsDistributionByName, JSONObject.class));
		if (!skipScheduledJobIds) {
			jobScheduleSummary.put("scheduledJobIds", scheduledJobIds);
		}
		if (!skipLongRunningJobIds) {
			jobScheduleSummary.put("longRunningJobIds", longRunningJobIds);
		}
		jobScheduleSummary.put("runningThreadCount", runningThreadCount);
		jobScheduleSummary.put("instanceJobSummary", instanceJobSummaryArr);
		jobScheduleSummary.put("reportedBy", MongoDaoManager.instance().getHostName());

		return jobScheduleSummary;
	}

	public static List<Entity> getSchedulerJobTriggers(String triggerState, List<Entity> instances) {
		return getSchedulerJobTriggers("triggers", triggerState, instances);
	}

	public static List<Entity> getSchedulerJobFiredTriggers(String triggerState, List<Entity> instances) {
		return getSchedulerJobTriggers("firedtriggers", triggerState, instances);
	}

	public static List<Entity> getSchedulerJobSimpleTriggers(List<Entity> instances) {
		return getSchedulerJobTriggers("simpletriggers", null, instances);
	}

	private static List<Entity> getSchedulerJobTriggers(String triggerType, String triggerState,
			List<Entity> instances) {
		List<Entity> result = new ArrayList<>();

		if (instances == null) {
			instances = getClusterInstance(null);
		}

		List<String> activePeers = PeersManager.getInstance().getActivePeers();
		for (Entity instance : instances) {
			if (activePeers.contains(MongoDaoManager.instance().getHostName())) {
				String targetHost = instance.get("instanceId");
				if (PaasContext.isDev()) {
					targetHost = "localhost";
				}

				String url = "http://" + targetHost + ":8080/reparo/v2/cluster/jobs/metrics/" + triggerType
						+ "/local?triggerState=" + StringUtils.defaultString(triggerState);

				try {
					result.addAll(arrayNode2Entities(retrieveRemoteEntityJson(url), triggerType));
				} catch (Exception e) {
					LOG.ERROR(Cluster.class,
							String.format("Failed to get the status of host %s due to %s", targetHost, e.getMessage()));
				}
			}
		}
		return result;
	}

	public ObjectNode getJobExecutionThreadMonitoring() {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		ArrayNode nodeJobInfos = new ArrayNode(JsonNodeFactory.instance);
		List<String> activeNodes = PeersManager.getInstance().getActivePeers();
		for (Entity node : getClusterInstance(null)) {
			if (activeNodes.contains(MongoDaoManager.instance().getHostName())) {
				String targetHost = node.get("instanceId");
				if (PaasContext.isDev()) {
					targetHost = "localhost";
				}

				try {
					String url = "http://" + targetHost + ":8080/reparo/v2/cluster/jobs/threads/local?filter=Jobs";
					String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
					String resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
							tfToken, null,
							NetworkUtil.CHECK_TIMEOUT, true);

					ObjectNode nodeJobInfo = JacksonUtil.readValue(resp, ObjectNode.class);
					if (nodeJobInfo != null) {
						if (!nodeJobInfo.has("runsOnHost")) {
							nodeJobInfo.put("runsOnHost", targetHost);
						}
						nodeJobInfos.add(nodeJobInfo);
					}
				} catch (Exception e) {
					LOG.ERROR(Cluster.class,
							String.format("Failed to get the status of host %s due to %s", targetHost, e.getMessage()));
				}
			}
		}
		result.put("nodeJobInfos", nodeJobInfos);
		result.put("reportedBy", MongoDaoManager.instance().getHostName());
		return result;
	}

	public Map<String, Object> getLocalJobExecutionThreadMonitoring() {
		Map<String, Object> jobStackTraceElementMap = getLocalThreadsMonitoring("ALL");
		Map<String, Object> jobStackTraceElementMapInPretty = new HashMap<>();
		Map<String, Integer> mostSignificantStackTraceMap = new HashMap<>();
		for (String threadName : jobStackTraceElementMap.keySet()) {
			if (jobStackTraceElementMap.get(threadName) instanceof StackTraceElement[]) {
				StackTraceElement[] stackTraceElements = (StackTraceElement[]) jobStackTraceElementMap.get(threadName);
				Boolean reparoCodeFound = false;
				JSONArray stackTraceElementArr = new JSONArray();
				for (StackTraceElement e : stackTraceElements) {
					String stackTrace = e.toString();
					if (!reparoCodeFound && StringUtils.startsWith(stackTrace, "com.ebay.cloud.reparo")) {
						reparoCodeFound = true;
						if (!mostSignificantStackTraceMap.containsKey(stackTrace)) {
							mostSignificantStackTraceMap.put(stackTrace, 1);
						} else {
							mostSignificantStackTraceMap.put(stackTrace,
									mostSignificantStackTraceMap.get(stackTrace) + 1);
						}
					}
					StringBuffer sbf = new StringBuffer();
					sbf.append("at ").append(stackTrace);
					stackTraceElementArr.add(sbf.toString());
				}
				jobStackTraceElementMapInPretty.put(threadName, stackTraceElementArr);
			}
		}
		jobStackTraceElementMap.clear();
		jobStackTraceElementMap.put("type", "All");
		jobStackTraceElementMap.put("mostSignificantReparoStackTraces", mostSignificantStackTraceMap);
		jobStackTraceElementMap.put("stackTraces", jobStackTraceElementMapInPretty);
		return jobStackTraceElementMap;
	}

	public Map<String, Object> getJobStageRunningInfo() {
		Map<String, Object> jobStackTraceElementMap = getLocalThreadsMonitoring("JOBS");
		Map<String, Object> result = new HashMap<>();
		Map<String, Integer> mostSignificantStackTraceMap = new HashMap<>();
		List<Map<String, Object>> jobStageInfos = new ArrayList<>();

		for (String threadName : jobStackTraceElementMap.keySet()) {
			if (jobStackTraceElementMap.get(threadName) instanceof StackTraceElement[]) {
				// ObjectNode jobStageInfo = new
				// ObjectNode(JsonNodeFactory.instance);
				Map<String, Object> jobStageInfo = getJobStageInfo(threadName,
						(StackTraceElement[]) jobStackTraceElementMap.get(threadName));
				jobStageInfos.add(jobStageInfo);

				if (jobStageInfo.containsKey("latestStackTrace")
						&& StringUtils.isNotBlank((String) jobStageInfo.get("latestStackTrace"))) {
					String latestStackTrace = (String) jobStageInfo.get("latestStackTrace");
					if (!mostSignificantStackTraceMap.containsKey(latestStackTrace)) {
						mostSignificantStackTraceMap.put(latestStackTrace, 1);
					} else {
						mostSignificantStackTraceMap.put(latestStackTrace,
								mostSignificantStackTraceMap.get(latestStackTrace) + 1);
					}
				}
			}
		}
		result.put("type", "Jobs");
		result.put("mostSignificantReparoStackTraces", mostSignificantStackTraceMap);
		result.put("stackTraces", jobStageInfos);
		return result;
	}

	public Map<String, Object> getLocalJobExecutionThreadMonitoringByJobId(String jobId) {
		Map<String, Object> result = new HashMap<>();
		if (StringUtils.isBlank(jobId)) {
			result.put("jobId", "");
			result.put("message", "Empty job id is not allowed");
			return result;
		}

		List<Map<String, Object>> jobStageInfos = new ArrayList<>();

		// Stack Trace
		Map<String, Object> jobStackTraceElementMap = getLocalThreadsMonitoring("JOBS");
		for (String threadName : jobStackTraceElementMap.keySet()) {
			if (StringUtils.contains(threadName, jobId)
					&& jobStackTraceElementMap.get(threadName) instanceof StackTraceElement[]) {
				Map<String, Object> jobStageInfo = getJobStageInfo(threadName,
						(StackTraceElement[]) jobStackTraceElementMap.get(threadName));
				jobStageInfos.add(jobStageInfo);
			}
		}

		if (jobStageInfos.isEmpty()) {
			result.put("message",
					"No running thread info found. The job maybe not scheduled right now for stage interval, or in final status.");
		}
		result.put("stackTraces", jobStageInfos);

		// Trigger Info
		Map<String, Object> jobTrigger = new HashMap<>();
		List<ReparoQrtzTrigger> triggers = null;
		try {
			DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSSZ");
			JobId targetJobId = SchedulerManager.jobIdFromString(jobId);
			if (JobsManager.getInstance().isCronJob(targetJobId)) {
				List<ReparoQrtzCronTrigger> cronTriggers = getCronTriggers(
						SchedulerManager.cronJobTriggerName(targetJobId));
				if (cronTriggers != null && !cronTriggers.isEmpty()) {
					ReparoQrtzCronTrigger trigger = cronTriggers.get(0);
					jobTrigger.put("triggerName", trigger.getTRIGGER_NAME());
					jobTrigger.put("currentTime", dateFormat.format(new Date()));
					jobTrigger.put("cronExpression", trigger.getCRON_EXPRESSION());
					jobTrigger.put("timeZoneId", trigger.getTIME_ZONE_ID());
				}
			} else {
				triggers = getTriggers(SchedulerManager.triggerName(targetJobId), null, null);
				if (triggers != null && !triggers.isEmpty()) {
					ReparoQrtzTrigger trigger = triggers.get(0);
					jobTrigger.put("triggerName", trigger.getTRIGGER_NAME());
					jobTrigger.put("currentTime", dateFormat.format(new Date()));
					if (trigger.getPREV_FIRE_TIME() != -1) {
						jobTrigger.put("previousFireTime", dateFormat.format(trigger.getPREV_FIRE_TIME()));
					}
					if (trigger.getNEXT_FIRE_TIME() != -1) {
						jobTrigger.put("nextFireTime", dateFormat.format(trigger.getNEXT_FIRE_TIME()));
					}
					jobTrigger.put("triggerState", trigger.getTRIGGER_STATE());
				} else if (triggers == null) {
					triggers = new ArrayList<>();
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Faild to get the trigger of job " + jobId);
		}
		result.put("jobTrigger", jobTrigger);
		result.put("jobId", jobId.toString());
		return result;
	}

	private Map<String, Object> getJobStageInfo(String threadName, StackTraceElement[] stackTraceElements) {
		Map<String, Object> jobStageInfo = new HashMap<>();
		String[] threadNameSplited = StringUtils.split(threadName, "#");
		String jobIdStr = threadNameSplited[1];
		JobId jobId = SchedulerManager.jobIdFromString(jobIdStr);
		Date stageStartTime = JobUtils.parseDateFromString(threadNameSplited[2]);
		Date currentTime = new Date();
		Long timeEscapedSeconds = (currentTime.getTime() - stageStartTime.getTime()) / 1000;

		String latestStackTrace = "";
		JSONArray stackTraceElementArr = new JSONArray();
		for (StackTraceElement e : stackTraceElements) {
			String stackTrace = e.toString();
			if (StringUtils.isBlank(latestStackTrace) && StringUtils.startsWith(stackTrace, "com.ebay.cloud.reparo")) {
				latestStackTrace = stackTrace;
			}
			StringBuffer sbf = new StringBuffer();
			sbf.append("at ").append(stackTrace);
			stackTraceElementArr.add(sbf.toString());
		}

		jobStageInfo.put("jobid", jobIdStr);
		jobStageInfo.put("job_name", StringUtils.split(jobId.getName(), ".")[0]);
		DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.000Z");
		jobStageInfo.put("stageStartTime", dateFormat.format(stageStartTime));
		jobStageInfo.put("stageStartTimestamp", stageStartTime.getTime() / 1000);
		jobStageInfo.put("timeEscapedSeconds", timeEscapedSeconds);
		jobStageInfo.put("executionStatus", "RUNNING");
		jobStageInfo.put("stackTrace", stackTraceElementArr);
		jobStageInfo.put("latestStackTrace", latestStackTrace);
		jobStageInfo.put("threadName", threadName);
		return jobStageInfo;
	}

	private Map<String, Object> getLocalThreadsMonitoring(
			String filterType/* ALL, JOBS */) {
		Map<String, Object> jobStackTraceElementMap = new HashMap<>();
		Map<Thread, StackTraceElement[]> stackTraceElementMap = Thread.getAllStackTraces();
		for (Thread thread : stackTraceElementMap.keySet()) {
			if (StringUtils.equalsIgnoreCase(filterType, "JOBS")) {
				if (StringUtils.startsWith(thread.getName(), "JobExecutionThread#")) {
					jobStackTraceElementMap.put(thread.getName(), thread.getStackTrace());
				}
			} else {
				jobStackTraceElementMap.put(thread.getName(), thread.getStackTrace());
			}
		}
		return jobStackTraceElementMap;
	}

	public static ArrayNode retrieveRemoteEntityJson(String url) throws Exception {
		String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
		String resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
				tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);

		JsonNode jsonResp = JacksonUtil.readValue(resp, JsonNode.class);
		JsonNode jsonStatus = jsonResp.get("status");
		Integer statusCode = jsonStatus.get("statusCode").asInt();
		if (statusCode >= 400) {
			throw new Exception(jsonStatus.get("message").asText());
		}
		JsonNode jsonResult = jsonResp.get("result");
		// Integer totalNum = jsonResult.get("totalNum").asInt();
		return (ArrayNode) jsonResult.get("result");
	}

	public static List<Entity> getClusterInstance(String clusterName) {
		List<ReparoInstance> reparoInstances = MongoReparoInstanceDao.getInstance().getClusterInstances(clusterName);
		List<String> deployedPeers = PeersManager.getInstance().getDeployedPeers();
		List<String> activePeers = PeersManager.getInstance().getActivePeers();
		if (activePeers == null) {
			activePeers = new ArrayList<>();
		}
		List<Entity> entities = new ArrayList<>();
		for (ReparoInstance reparoInstance : reparoInstances) {
			if (deployedPeers.contains(reparoInstance.getInstanceId()) || activePeers.contains(reparoInstance.getInstanceId())) {
				Entity entity = new Entity("ReparoCluster", "ReparoClusterInstance", reparoInstance.getInstanceId());
				entity.set("instanceId", reparoInstance.getInstanceId());
				entity.set("clusterName", reparoInstance.getClusterName());
				entity.set("currentClusterName", reparoInstance.getCurrentActiveClusterName());
				entity.set("active", Boolean.toString(activePeers.contains(reparoInstance.getInstanceId())));
				entity.set("created", DateUtil.formatLocal(reparoInstance.getCreated()));
				entity.set("lastUpdated", DateUtil.formatLocal(reparoInstance.getLastUpdated()));
				entities.add(entity);
			}
		}
		return entities;
	}

	public List<Entity> retrieveLocalJobMetrics(List<ReparoQrtzTrigger> reparoQrtzTriggers, Boolean skipScheduledJobIds,
			Boolean skipLongRunningJobIds) throws SQLException {
		if (reparoQrtzTriggers == null) {
			reparoQrtzTriggers = getTriggers(null, null, null);

			// Check again
			if (reparoQrtzTriggers == null) {
				reparoQrtzTriggers = new ArrayList<>();
			}
		}

		Long currentTime = System.currentTimeMillis();
		Long minStartTime = currentTime;
		Long scheduleTimes = 0L;
		ArrayNode scheduledJobIds = new ArrayNode(JsonNodeFactory.instance);
		ArrayNode longRunningJobIds = new ArrayNode(JsonNodeFactory.instance);
		Integer numberOfScheduledJobs = 0;
		Integer numberOfScheduledCronJobs = 0;
		Integer numberOfRunningJobs = 0;
		Integer numberOfLongRunningJobs = 0;
		Map<String, Integer> jobsDistributionByName = new HashMap<>();
		for (ReparoQrtzTrigger reparoQrtzTrigger : reparoQrtzTriggers) {
			JobId jobId = new JobId(reparoQrtzTrigger.getJOB_GROUP(), reparoQrtzTrigger.getJOB_NAME(),
					reparoQrtzTrigger.getSCHED_NAME());

			Long startTime = reparoQrtzTrigger.getSTART_TIME();
			Long scheduleTime = currentTime - startTime;

			if (reparoQrtzTrigger.getPREV_FIRE_TIME() == -1
					&& (System.currentTimeMillis() - reparoQrtzTrigger.getNEXT_FIRE_TIME()) > 0) {
				numberOfScheduledJobs++;

				if (!StringUtils.equalsIgnoreCase(reparoQrtzTrigger.getTRIGGER_TYPE(), "CRON")) {
					if (startTime < minStartTime) {
						minStartTime = startTime;
					}

					if (scheduleTime > 0) {
						scheduleTimes += scheduleTime;
					}
				} else {
					numberOfScheduledCronJobs++;
				}

				scheduledJobIds.add(jobId.toString());
			} else {
				numberOfRunningJobs++;

				// >= 30 minutes, long running jobs
				if (scheduleTime > 30 * 60 * 1000) {
					numberOfLongRunningJobs++;
					longRunningJobIds.add(jobId.toString());
				}
			}
			String jobSimpleName = StringUtils.substringBefore(reparoQrtzTrigger.getJOB_NAME(), ".");
			Integer jobsCountByName = jobsDistributionByName.get(jobSimpleName);
			if (jobsCountByName == null) {
				jobsCountByName = 0;
			}
			jobsDistributionByName.put(jobSimpleName, jobsCountByName + 1);
		}
		Long avgScheduleTime = (numberOfScheduledJobs - numberOfScheduledCronJobs) > 0
				? scheduleTimes / (numberOfScheduledJobs - numberOfScheduledCronJobs) : 0;

		Entity entity = new Entity("Jobs", "Metrics", MongoDaoManager.instance().getHostName());

		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);
		result.put("numberOfJobs", reparoQrtzTriggers.size());
		result.put("numberOfScheduledJobs", numberOfScheduledJobs);
		result.put("numberOfRunningJobs", numberOfRunningJobs);
		result.put("numberOfLongRunningJobs", numberOfLongRunningJobs);
		result.put("jobsFiredRate",
				reparoQrtzTriggers.size() > 0 ? numberOfRunningJobs / reparoQrtzTriggers.size() * 100 : 0);
		result.put("maxScheduleTimeInSeconds", (currentTime - minStartTime) / 1000);
		result.put("averageScheduleTimeInSeconds", avgScheduleTime / 1000);
		result.put("jobsDistributionByName", JacksonUtil.convertValue(jobsDistributionByName, JsonNode.class));

		if (!skipScheduledJobIds) {
			result.put("scheduledJobIds", scheduledJobIds);
		}
		if (!skipLongRunningJobIds) {
			result.put("longRunningJobIds", longRunningJobIds);
		}
		result.put("runningThreadCount", SchedulerManager.getInstance().getJobRunningThreadInfo().size());
		entity.set(MongoDaoManager.instance().getHostName(), JacksonUtil.toJSon(result));

		List<Entity> entities = new ArrayList<>();
		entities.add(entity);
		return entities;
	}

	public static Response retrieveRemoteEntity(String host, String url, String entityType, String callback,
			HttpHeaders headers, HttpServletRequest request, UriInfo uriInfo) throws Exception {
		EntityResponse r = new EntityResponse(entityType, host, uriInfo, headers, request);
		try {
			EntityResult result = new EntityResult();
			result.setResult(arrayNode2Entities(LocalSchedulerMonitoring.retrieveRemoteEntityJson(url), entityType));
			r.setResult(result);
			r.getStatus().setStatusCode(PaasStatus.OK);
			// LOG.DEBUG(this, resp);
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setStatusMessage(PaasStatus.ERROR, e.getMessage());
		}
		return r.finish("json", callback, null);
	}

	public static List<Entity> arrayNode2Entities(ArrayNode arrayNode, String entityType) {
		List<Entity> entities = new ArrayList<>();
		if (arrayNode != null && arrayNode.size() > 0) {
			for (JsonNode jsonNode : arrayNode) {
				String name = jsonNode.get("_name").asText();
				JsonNode detailJsonNode = jsonNode.get(name);
				Entity entity = new Entity("Jobs", entityType, name);
				entity.set(name, JacksonUtil.toJSon(detailJsonNode));
				if (jsonNode.get("details") != null) {
					entity.set("details", JacksonUtil.toJSon(jsonNode.get("details")));
				}
				entities.add(entity);
			}
		}
		return entities;
	}

	public Integer backupJob(String jobIdStr) throws Exception {
		if (StringUtils.isBlank(jobIdStr)) {
			return 0;
		}

		LOG.INFO(this, "Backup job: " + jobIdStr);

		ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobIdStr);
		JobId jobId = JobId.createFromString(reparoJobDetail.getJobId());

		try {
			String jobStatus = reparoJobDetail.getJobdata().getString(JobUtils.KEY_JOBSTATUS);
			if (StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.COMPLETED.name())
					|| StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.ERROR.name())
					|| StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCELLED.name())) {
				Date jobStartTime = new Date();

				JobDataMap jobDataMap = reparoJobDetail.getJobdata();
				if (jobDataMap.containsKey(JobUtils.KEY_JOBSTARTDATE)) {
					jobStartTime = JobUtils.parseDate(jobDataMap.getString(JobUtils.KEY_JOBSTARTDATE));
				}

				ByteArrayOutputStream baos = serializeJobData(jobDataMap);

				String sql = "INSERT INTO REPARO_QRTZ_JOB_DETAILS (SCHED_NAME,JOB_NAME, JOB_GROUP, JOB_CREATED,  DESCRIPTION, JOB_CLASS_NAME, "
						+ "IS_DURABLE, IS_NONCONCURRENT, IS_UPDATE_DATA, REQUESTS_RECOVERY,JOB_DATA, JOB_ID) values(?,?,?,?,?,?,?,?,?,?,?,?)";
				int rowsUpdated = DBAccess.update(sql,
						SchedulerManager.getDefaultClusterName(),
						jobId.getName(),
						jobId.getGroup(),
						new java.sql.Date(jobStartTime.getTime()),
						"",
						JobImpl.class.getName(),
						true,
						true,
						true,
						true,
						(baos == null) ? new byte[0] : baos.toByteArray(),
						jobDataMap.containsKey(JobUtils.KEY_BUSINESS_ID_KEY_V2)
								? jobDataMap.getString(JobUtils.KEY_BUSINESS_ID_KEY_V2) : "");
				if (rowsUpdated <= 0) {
					LOG.WARN(this, "Job backup failed, no row inserted for jobId=" + jobIdStr);
				}
				return rowsUpdated;
			}
		} catch (Exception e) {
			LOG.ERROR(this, e, "Job backup failed");
		}
		return 0;
	}

	protected ByteArrayOutputStream serializeJobData(JobDataMap data) throws IOException {
		try {
			ByteArrayOutputStream baos = new ByteArrayOutputStream();
			if (null != data) {
				ObjectOutputStream out = new ObjectOutputStream(baos);
				try {
					out.writeObject(data);
					out.flush();
				} finally {
					out.close();
				}
			}
			return baos;
		} catch (NotSerializableException e) {
			throw new NotSerializableException("Unable to serialize JobDataMap for insertion into "
					+ "database because the value of property is not serializable: " + e.getMessage());
		}
	}

	public static class ReparoQrtzJobDetail {
		private String SCHED_NAME;
		private String JOB_NAME;
		private String JOB_GROUP;
		private Date JOB_CREATED;
		private String DESCRIPTION;
		private String JOB_CLASS_NAME;
		private Boolean IS_DURABLE;
		private Boolean IS_NONCONCURRENT;
		private Boolean IS_UPDATE_DATA;
		private Boolean REQUESTS_RECOVERY;
		private byte[] JOB_DATA;
		private String JOB_ID;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		public String getJOB_NAME() {
			return JOB_NAME;
		}

		public void setJOB_NAME(String jOB_NAME) {
			JOB_NAME = jOB_NAME;
		}

		public String getJOB_GROUP() {
			return JOB_GROUP;
		}

		public void setJOB_GROUP(String jOB_GROUP) {
			JOB_GROUP = jOB_GROUP;
		}

		public Date getJOB_CREATED() {
			return JOB_CREATED;
		}

		public void setJOB_CREATED(Date jOB_CREATED) {
			JOB_CREATED = jOB_CREATED;
		}

		public String getDESCRIPTION() {
			return DESCRIPTION;
		}

		public void setDESCRIPTION(String dESCRIPTION) {
			DESCRIPTION = dESCRIPTION;
		}

		public String getJOB_CLASS_NAME() {
			return JOB_CLASS_NAME;
		}

		public void setJOB_CLASS_NAME(String jOB_CLASS_NAME) {
			JOB_CLASS_NAME = jOB_CLASS_NAME;
		}

		public Boolean getIS_DURABLE() {
			return IS_DURABLE;
		}

		public void setIS_DURABLE(Boolean iS_DURABLE) {
			IS_DURABLE = iS_DURABLE;
		}

		public Boolean getIS_NONCONCURRENT() {
			return IS_NONCONCURRENT;
		}

		public void setIS_NONCONCURRENT(Boolean iS_NONCONCURRENT) {
			IS_NONCONCURRENT = iS_NONCONCURRENT;
		}

		public Boolean getIS_UPDATE_DATA() {
			return IS_UPDATE_DATA;
		}

		public void setIS_UPDATE_DATA(Boolean iS_UPDATE_DATA) {
			IS_UPDATE_DATA = iS_UPDATE_DATA;
		}

		public Boolean getREQUESTS_RECOVERY() {
			return REQUESTS_RECOVERY;
		}

		public void setREQUESTS_RECOVERY(Boolean rEQUESTS_RECOVERY) {
			REQUESTS_RECOVERY = rEQUESTS_RECOVERY;
		}

		public byte[] getJOB_DATA() {
			return JOB_DATA;
		}

		public void setJOB_DATA(byte[] jOB_DATA) {
			JOB_DATA = jOB_DATA;
		}

		public String getJOB_ID() {
			return JOB_ID;
		}

		public void setJOB_ID(String jOB_ID) {
			JOB_ID = jOB_ID;
		}
	}

	public static interface ReparoQrtzAbstractTrigger {
		String getTRIGGER_NAME();
	}

	public static class ReparoQrtzTrigger implements ReparoQrtzAbstractTrigger {
		private String SCHED_NAME;
		private String TRIGGER_NAME;
		private String TRIGGER_GROUP;
		private String JOB_NAME;
		private String JOB_GROUP;
		private String DESCRIPTION;
		private Long NEXT_FIRE_TIME;
		private Long PREV_FIRE_TIME;
		private Integer PRIORITY;
		private String TRIGGER_STATE;
		private String TRIGGER_TYPE;
		private Long START_TIME;
		private Long END_TIME;
		private String CALENDAR_NAME;
		private Long MISFIRE_INSTR;
		private byte[] JOB_DATA;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		@Override
		public String getTRIGGER_NAME() {
			return TRIGGER_NAME;
		}

		public void setTRIGGER_NAME(String tRIGGER_NAME) {
			TRIGGER_NAME = tRIGGER_NAME;
		}

		public String getTRIGGER_GROUP() {
			return TRIGGER_GROUP;
		}

		public void setTRIGGER_GROUP(String tRIGGER_GROUP) {
			TRIGGER_GROUP = tRIGGER_GROUP;
		}

		public String getJOB_NAME() {
			return JOB_NAME;
		}

		public void setJOB_NAME(String jOB_NAME) {
			JOB_NAME = jOB_NAME;
		}

		public String getJOB_GROUP() {
			return JOB_GROUP;
		}

		public void setJOB_GROUP(String jOB_GROUP) {
			JOB_GROUP = jOB_GROUP;
		}

		public String getDESCRIPTION() {
			return DESCRIPTION;
		}

		public void setDESCRIPTION(String dESCRIPTION) {
			DESCRIPTION = dESCRIPTION;
		}

		public Long getNEXT_FIRE_TIME() {
			return NEXT_FIRE_TIME;
		}

		public void setNEXT_FIRE_TIME(Long nEXT_FIRE_TIME) {
			NEXT_FIRE_TIME = nEXT_FIRE_TIME;
		}

		public Long getPREV_FIRE_TIME() {
			return PREV_FIRE_TIME;
		}

		public void setPREV_FIRE_TIME(Long pREV_FIRE_TIME) {
			PREV_FIRE_TIME = pREV_FIRE_TIME;
		}

		public Integer getPRIORITY() {
			return PRIORITY;
		}

		public void setPRIORITY(Integer pRIORITY) {
			PRIORITY = pRIORITY;
		}

		public String getTRIGGER_STATE() {
			return TRIGGER_STATE;
		}

		public void setTRIGGER_STATE(String tRIGGER_STATE) {
			TRIGGER_STATE = tRIGGER_STATE;
		}

		public String getTRIGGER_TYPE() {
			return TRIGGER_TYPE;
		}

		public void setTRIGGER_TYPE(String tRIGGER_TYPE) {
			TRIGGER_TYPE = tRIGGER_TYPE;
		}

		public Long getSTART_TIME() {
			return START_TIME;
		}

		public void setSTART_TIME(Long sTART_TIME) {
			START_TIME = sTART_TIME;
		}

		public Long getEND_TIME() {
			return END_TIME;
		}

		public void setEND_TIME(Long eND_TIME) {
			END_TIME = eND_TIME;
		}

		public String getCALENDAR_NAME() {
			return CALENDAR_NAME;
		}

		public void setCALENDAR_NAME(String cALENDAR_NAME) {
			CALENDAR_NAME = cALENDAR_NAME;
		}

		public Long getMISFIRE_INSTR() {
			return MISFIRE_INSTR;
		}

		public void setMISFIRE_INSTR(Long mISFIRE_INSTR) {
			MISFIRE_INSTR = mISFIRE_INSTR;
		}

		public byte[] getJOB_DATA() {
			return JOB_DATA;
		}

		public void setJOB_DATA(byte[] jOB_DATA) {
			JOB_DATA = jOB_DATA;
		}
	}

	public static class ReparoQrtzSimpleTrigger implements ReparoQrtzAbstractTrigger {
		private String SCHED_NAME;
		private String TRIGGER_NAME;
		private String TRIGGER_GROUP;
		private Long REPEAT_COUNT;
		private Long REPEAT_INTERVAL;
		private Long TIMES_TRIGGERED;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		@Override
		public String getTRIGGER_NAME() {
			return TRIGGER_NAME;
		}

		public void setTRIGGER_NAME(String tRIGGER_NAME) {
			TRIGGER_NAME = tRIGGER_NAME;
		}

		public String getTRIGGER_GROUP() {
			return TRIGGER_GROUP;
		}

		public void setTRIGGER_GROUP(String tRIGGER_GROUP) {
			TRIGGER_GROUP = tRIGGER_GROUP;
		}

		public Long getREPEAT_COUNT() {
			return REPEAT_COUNT;
		}

		public void setREPEAT_COUNT(Long rEPEAT_COUNT) {
			REPEAT_COUNT = rEPEAT_COUNT;
		}

		public Long getREPEAT_INTERVAL() {
			return REPEAT_INTERVAL;
		}

		public void setREPEAT_INTERVAL(Long rEPEAT_INTERVAL) {
			REPEAT_INTERVAL = rEPEAT_INTERVAL;
		}

		public Long getTIMES_TRIGGERED() {
			return TIMES_TRIGGERED;
		}

		public void setTIMES_TRIGGERED(Long tIMES_TRIGGERED) {
			TIMES_TRIGGERED = tIMES_TRIGGERED;
		}
	}

	public static class ReparoQrtzFiredTrigger implements ReparoQrtzAbstractTrigger {
		private String SCHED_NAME;
		private String ENTRY_ID;
		private String TRIGGER_NAME;
		private String INSTANCE_NAME;
		private Long FIRED_TIME;
		private Integer PRIORITY;
		private String STATE;
		private String JOB_NAME;
		private String JOB_GROUP;
		private Boolean IS_NONCONCURRENT;
		private Boolean REQUESTS_RECOVERY;
		private Long SCHED_TIME;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		public String getENTRY_ID() {
			return ENTRY_ID;
		}

		public void setENTRY_ID(String eNTRY_ID) {
			ENTRY_ID = eNTRY_ID;
		}

		@Override
		public String getTRIGGER_NAME() {
			return TRIGGER_NAME;
		}

		public void setTRIGGER_NAME(String tRIGGER_NAME) {
			TRIGGER_NAME = tRIGGER_NAME;
		}

		public String getINSTANCE_NAME() {
			return INSTANCE_NAME;
		}

		public void setINSTANCE_NAME(String iNSTANCE_NAME) {
			INSTANCE_NAME = iNSTANCE_NAME;
		}

		public Long getFIRED_TIME() {
			return FIRED_TIME;
		}

		public void setFIRED_TIME(Long fIRED_TIME) {
			FIRED_TIME = fIRED_TIME;
		}

		public Integer getPRIORITY() {
			return PRIORITY;
		}

		public void setPRIORITY(Integer pRIORITY) {
			PRIORITY = pRIORITY;
		}

		public String getSTATE() {
			return STATE;
		}

		public void setSTATE(String sTATE) {
			STATE = sTATE;
		}

		public String getJOB_NAME() {
			return JOB_NAME;
		}

		public void setJOB_NAME(String jOB_NAME) {
			JOB_NAME = jOB_NAME;
		}

		public String getJOB_GROUP() {
			return JOB_GROUP;
		}

		public void setJOB_GROUP(String jOB_GROUP) {
			JOB_GROUP = jOB_GROUP;
		}

		public Boolean getIS_NONCONCURRENT() {
			return IS_NONCONCURRENT;
		}

		public void setIS_NONCONCURRENT(Boolean iS_NONCONCURRENT) {
			IS_NONCONCURRENT = iS_NONCONCURRENT;
		}

		public Boolean getREQUESTS_RECOVERY() {
			return REQUESTS_RECOVERY;
		}

		public void setREQUESTS_RECOVERY(Boolean rEQUESTS_RECOVERY) {
			REQUESTS_RECOVERY = rEQUESTS_RECOVERY;
		}

		public Long getSCHED_TIME() {
			return SCHED_TIME;
		}

		public void setSCHED_TIME(Long sCHED_TIME) {
			SCHED_TIME = sCHED_TIME;
		}
	}

	public static class ReparoQrtzCronTrigger implements ReparoQrtzAbstractTrigger {
		private String SCHED_NAME;
		private String TRIGGER_NAME;
		private String TRIGGER_GROUP;
		private String CRON_EXPRESSION;
		private String TIME_ZONE_ID;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		@Override
		public String getTRIGGER_NAME() {
			return TRIGGER_NAME;
		}

		public void setTRIGGER_NAME(String tRIGGER_NAME) {
			TRIGGER_NAME = tRIGGER_NAME;
		}

		public String getTRIGGER_GROUP() {
			return TRIGGER_GROUP;
		}

		public void setTRIGGER_GROUP(String tRIGGER_GROUP) {
			TRIGGER_GROUP = tRIGGER_GROUP;
		}

		public String getCRON_EXPRESSION() {
			return CRON_EXPRESSION;
		}

		public void setCRON_EXPRESSION(String cRON_EXPRESSION) {
			CRON_EXPRESSION = cRON_EXPRESSION;
		}

		public String getTIME_ZONE_ID() {
			return TIME_ZONE_ID;
		}

		public void setTIME_ZONE_ID(String tIME_ZONE_ID) {
			TIME_ZONE_ID = tIME_ZONE_ID;
		}
	}

	public static class ReparoQrtzLock {
		private String SCHED_NAME;
		private String LOCK_NAME;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		public String getLOCK_NAME() {
			return LOCK_NAME;
		}

		public void setLOCK_NAME(String lOCK_NAME) {
			LOCK_NAME = lOCK_NAME;
		}
	}

	public static class ReparoQrtzSchedulerState {
		private String SCHED_NAME;
		private String INSTANCE_NAME;
		private Long LAST_CHECKIN_TIME;
		private Long CHECKIN_INTERVAL;

		public String getSCHED_NAME() {
			return SCHED_NAME;
		}

		public void setSCHED_NAME(String sCHED_NAME) {
			SCHED_NAME = sCHED_NAME;
		}

		public String getINSTANCE_NAME() {
			return INSTANCE_NAME;
		}

		public void setINSTANCE_NAME(String iNSTANCE_NAME) {
			INSTANCE_NAME = iNSTANCE_NAME;
		}

		public Long getLAST_CHECKIN_TIME() {
			return LAST_CHECKIN_TIME;
		}

		public void setLAST_CHECKIN_TIME(Long lAST_CHECKIN_TIME) {
			LAST_CHECKIN_TIME = lAST_CHECKIN_TIME;
		}

		public Long getCHECKIN_INTERVAL() {
			return CHECKIN_INTERVAL;
		}

		public void setCHECKIN_INTERVAL(Long cHECKIN_INTERVAL) {
			CHECKIN_INTERVAL = cHECKIN_INTERVAL;
		}

	}
}
