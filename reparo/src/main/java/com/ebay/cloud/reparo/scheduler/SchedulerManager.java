package com.ebay.cloud.reparo.scheduler;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobInputDo;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.db.mongo.WorkflowInteractionTaskDAO;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO2;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoClusterDao;
import com.ebay.cloud.reparo.db.mongo.MongoReparoInstanceDao;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO2;
import com.ebay.cloud.reparo.db.mongo.ReparoCluster;
import com.ebay.cloud.reparo.db.mongo.ReparoInstance;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.quartz.impl.jdbcjobstore.ReparoHsqldbJobStoreTX;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzTrigger;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.LogStackTraceUtil;
import com.ebay.cloud.reparo.util.log.TrackLOG;
import com.ebay.cloud.reparo.util.log.TrackLogger;
import com.ebay.cloud.reparo.workflow.WorkFlowJob;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.ebay.kernel.util.guid.Guid;
import com.google.common.base.Predicate;
import com.google.common.collect.ImmutableList;
import com.google.common.collect.Iterables;
import com.google.gson.Gson;
import com.hazelcast.map.IMap;
import com.mongodb.MongoException;

import edu.emory.mathcs.backport.java.util.Collections;

import org.apache.commons.lang.StringUtils;

import net.sf.json.JSON;
import net.sf.json.JSONNull;
import net.sf.json.JSONObject;

import org.quartz.CronScheduleBuilder;
import org.quartz.JobBuilder;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.SimpleScheduleBuilder;
import org.quartz.Trigger;
import org.quartz.TriggerBuilder;
import org.quartz.TriggerKey;
import org.quartz.TriggerUtils;
import org.quartz.impl.DefaultThreadExecutor;
import org.quartz.impl.DirectSchedulerFactory;
import org.quartz.impl.JobDetailImpl;
import org.quartz.impl.matchers.GroupMatcher;
import org.quartz.impl.triggers.CronTriggerImpl;
import org.quartz.simpl.SimpleInstanceIdGenerator;
import org.quartz.simpl.SimpleThreadPool;
import org.quartz.spi.ThreadPool;
import org.quartz.utils.DBConnectionManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutput;
import java.io.ObjectOutputStream;
import java.io.UnsupportedEncodingException;
import java.sql.*;
import java.text.DateFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;

public final class SchedulerManager {

	private static Initializable s_initializable = null;
	private static SchedulerManager s_instance = null;
	private static Scheduler s_scheduler = null;
	private static Translator s_translator = null;
	private static Guid s_guid = null;
	private static String s_cluster = null;

	private static final String EPOC_DATE = "1970-01-01";
	private static final DateFormat GROUP_DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");

	private final static SchedulerType schedulerType = SchedulerType
			.valueOf(PaasContext.getProperty("Jobsched.scheduler_type"));

	private Map<String, TriggerKey> jobTriggerMap = new ConcurrentHashMap<>();
	private Map<String, Long> jobRunningThreadMap = new ConcurrentHashMap<>();
	private Map<TriggerKey, Boolean> jobTriggerVetoMap = new ConcurrentHashMap<>();

	private LocalSchedulerMonitoring localSchedulerMonitoring = null;
	private static final TrackLogger trackLogger = TrackLOG.TrackLogger();

	public static SchedulerType getSchedulerType() {
		return schedulerType;
	}

	public static boolean hasInstance() {
		return (s_instance != null);
	}

	public static SchedulerManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(SchedulerManager.class, Thread.currentThread().getStackTrace(), "Scheduler not initialized!");
		}
		return s_instance;
	}

	// Used with unit tests only!
	public static void setInstance(SchedulerManager scheduler) throws Exception {
		s_instance = scheduler;
		if (s_guid == null) {
			s_guid = new Guid();
		}
		if (s_translator == null) {
			s_translator = new Translator(scheduler);
		}
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					s_instance = new SchedulerManager();
				}

				protected void shutdown(final InitializationContext context) {
					if (s_instance != null) {
						SchedulerManager.shutdown();
					}
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	public SchedulerManager() throws RuntimeException {
		DirectSchedulerFactory factory = DirectSchedulerFactory.getInstance();
		int numThreads = PaasContext.getIntProperty("Jobsched.numThreads", 100);

		ReparoInstance reparoInstance = MongoReparoInstanceDao.getInstance().getCurrentReparoInstance();
		if (reparoInstance != null) {
			setClusterName(reparoInstance.getClusterName());
		} else {
			setClusterName(getDefaultClusterName());
		}

		try {
			if (SchedulerType.IN_MEMORY_SCHEDULER.equals(getSchedulerType())) {
				factory.createVolatileScheduler(numThreads);
				s_scheduler = factory.getScheduler();
				LOG.INFO(this, "Scheduler manager starting IN_MEMORY_SCHEDULER");
			} else if (SchedulerType.LOCAL_SCHEDULER.equals(getSchedulerType())) {
				HsqlConnectionProvider hprovider = new HsqlConnectionProvider(
						PaasContext.getProperty("Jobsched.table_prefix"));

				// check if tables exist and if not, then create
				if (!hprovider.tablesExist()) {
					hprovider.initTables();
				}
				String dsname = PaasContext.getProperty("Jobsched.dsname.v2");

				DBConnectionManager dbMgr = DBConnectionManager.getInstance();
				dbMgr.addConnectionProvider(dsname, hprovider);
				localSchedulerMonitoring = new LocalSchedulerMonitoring(hprovider);

				ThreadPool threadPool = new SimpleThreadPool(numThreads, Thread.NORM_PRIORITY);
				threadPool.setInstanceName("reparo-job-scheduler");
				threadPool.initialize();
				String instanceId = (new SimpleInstanceIdGenerator()).generateInstanceId();

				if (PaasContext.getBooleanProperty("Jobsched.enable", true)) {
					ReparoHsqldbJobStoreTX jdbcJobStore = new ReparoHsqldbJobStoreTX();
					jdbcJobStore.setDataSource(dsname);
					jdbcJobStore.setTablePrefix(PaasContext.getProperty("Jobsched.table_prefix"));
					jdbcJobStore.setIsClustered(false);
					jdbcJobStore
							.setClusterCheckinInterval(PaasContext.getIntProperty("Jobsched.checkin_interval", 7500));
					jdbcJobStore.setInstanceId(PaasContext.getFQDN());
					jdbcJobStore.setDriverDelegateClass("org.quartz.impl.jdbcjobstore.HSQLDBDelegate");
					jdbcJobStore.setThreadPoolSize(PaasContext.getIntProperty("Jobsched.ds.poolsize", 100));
					// jdbcJobStore
					// .setMisfireThreshold(PaasContext.getIntProperty("Jobsched.ds.misfire.threshold",
					// 300000));
					jdbcJobStore
							.setMaxMisfiresToHandleAtATime(PaasContext.getIntProperty("Jobsched.ds.misfire.max", 20));

					// jdbcJobStore.setAcquireTriggersWithinLock(false);

					// To fix the quartz misfire issue
					DefaultThreadExecutor executor = new DefaultThreadExecutor();
					long idleWaitTime = PaasContext.getLongProperty("Jobsched.idleWaitTime", 30000l);
					long dbFailureRetryInterval = PaasContext.getLongProperty("Jobsched.dbFailureRetryInterval",
							10000l);
					long batchTimeWindow = PaasContext.getLongProperty("Jobsched.batchTimeWindow", 1000l);

					// factory.createScheduler(s_cluster, instanceId,
					// threadPool, jdbcJobStore);
					factory.createScheduler(getClusterName(), instanceId, threadPool, executor, jdbcJobStore, null,
							null, 0, idleWaitTime, dbFailureRetryInterval, false, null, numThreads, batchTimeWindow);
					s_scheduler = factory.getScheduler(getClusterName());

					s_scheduler.getListenerManager()
							.addJobListener(new ReparoJobListener(this.getClass().getSimpleName() + "JobListener"));
					s_scheduler.getListenerManager().addSchedulerListener(new ReparoSchedulerListener());
					s_scheduler.getListenerManager().addTriggerListener(
							new ReparoTriggerListener(this.getClass().getSimpleName() + "TriggerListener"));

					LOG.INFO(this, "Scheduler manager starting with cluster: " + getClusterName());
				} else {
					LOG.ERROR(this, "Scheduler manager disabled!");
				}
			} else {
				throw new Exception("Not supported scheduler type: " + getSchedulerType());
			}
			s_guid = new Guid();
			s_translator = new Translator(this);

		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure initializing quartz scheduler");
			throw new RuntimeException("Unable to initialize scheduler", e);
		}
	}

	public static void shutdown() {
		if (s_scheduler != null) {
			try {
				s_scheduler.shutdown(true);
				LOG.INFO(SchedulerManager.class, "Scheduler manager shut down.");
				LogStackTraceUtil.logCurrentStackTrace();
			} catch (SchedulerException e) {
				LOG.WARN(SchedulerManager.class, e, "Exception during shutdown.");
			}
		}
	}

	public static boolean isStarted() {
		try {
			if (s_scheduler != null) {
				return s_scheduler.isStarted();
			}
		} catch (SchedulerException e) {
			LOG.WARN(SchedulerManager.class, "Exception checking started: " + e.getMessage());
		}
		return false;
	}

	public static boolean isShutdown() {
		try {
			if (s_scheduler != null) {
				return s_scheduler.isShutdown();
			}
		} catch (SchedulerException e) {
			LOG.WARN(SchedulerManager.class, "Exception checking shutdown: " + e.getMessage());
		}
		return true;
	}

	public boolean start() {
		if ((s_scheduler != null) && PaasContext.getBooleanProperty("Jobsched.enable", true)) {
			try {
				if (!s_scheduler.isStarted()) {
					s_scheduler.start();
					LOG.INFO(this, "Scheduler started.");
					PaasContext.setStatus("scheduler.status", "OK");
				}
				return true;
			} catch (SchedulerException e) {
				LOG.WARN(this, e, "Exception while starting.");
			}
		}
		return false;
	}

	protected void finalize() throws Throwable {
		shutdown();
		super.finalize();
	}

	public static String getClusterName() {
		return s_cluster;
	}

	public static void setClusterName(String clusterName) {
		s_cluster = clusterName;
	}

	public static String getDefaultClusterName() {
		return PaasContext.getProperty("Jobsched.cluster_name");
	}

	public static Translator getTranslator() {
		return s_translator;
	}

	public JobId scheduleJob(Class<? extends SchedulerJob> claz, JSON input, String owner, String idkey,
			Map<String, String> initialContext) throws Exception {
		return scheduleJob(claz, input, owner, idkey, PaasContext.getIntProperty("Jobsched.stage_interval", 10),
				PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), initialContext, null, null);
	}

//	private boolean hasActiveNonCronJobByBusinessId(Class<? extends SchedulerJob> claz, String idkey) {
//		if (claz == null || StringUtils.isBlank(idkey)) {
//			return false;
//		}
//
//		final JobStatusEnum[] activeStates = new JobStatusEnum[] { JobStatusEnum.SUBMITTED, JobStatusEnum.EXECUTING,
//				JobStatusEnum.PAUSED, JobStatusEnum.CANCEL_IN_PROGRESS };
//
//		for (JobStatusEnum activeState : activeStates) {
//			try {
//				final JobsListFilter filter = new JobsListFilter();
//				filter.level = StatusDetailLevel.JOB_SUMMARY;
//				filter.jobName = claz.getSimpleName();
//				filter.jobStatus = activeState;
//				filter.searchNames = new String[] { "id" };
//				filter.values = new Object[] { idkey };
//				filter.limit = 1;
//				List<JobStatusDetails> jobs = listJobs(filter);
//				if (jobs != null && !jobs.isEmpty()) {
//					return true;
//				}
//			} catch (Exception e) {
//				LOG.ERROR(this, e,
//						"Failed checking active non-cron jobs for " + claz.getSimpleName() + " with id " + idkey);
//			}
//		}
//		return false;
//	}

	// Job scheduling entry
	public JobId scheduleJob(Class<? extends SchedulerJob> claz, JSON input, String owner, String idkey,
			Integer stageIntervalSec, Integer maxTimeForJobSec, Map<String, String> initialContext, Date jobStartTime,
			String clusterName) throws Exception {
		// track job 
		trackLogger.track(this, "jobScheduler", claz.getSimpleName());

//		if (hasActiveNonCronJobByBusinessId(claz, idkey)) {
//			throw new Exception(
//					"Duplicate running job exists for " + claz.getSimpleName() + " with business id " + idkey);
//		}

		// Select cluster
		clusterName = selectCluster(clusterName, claz.getSimpleName());

		// Start time
		if (jobStartTime == null) {
			jobStartTime = new Date();
		}

		JobDetail jd = createJobDetails(claz, input, owner, idkey, initialContext);
		jd.getJobDataMap().put(JobUtils.KEY_JOBSTARTDATE, JobUtils.dateAsString(jobStartTime));

		JobId jobId = new JobId(jd.getKey(), clusterName);
		Trigger jobTrigger = createStagedTrigger(stageIntervalSec, maxTimeForJobSec, jobStartTime, jobId);
		return scheduleJob(jobId, jd, jobTrigger);
	}

	public String selectCluster(String clusterName, String jobName) throws Exception {
		if (!SchedulerManager.getInstance().isLocalScheduler()) {
			return getClusterName();
		}

		if (StringUtils.isBlank(clusterName) && StringUtils.isNotBlank(jobName)) {
			if (StringUtils.isNotBlank(PaasContext.getProperty("Jobsched.v2.jobs.cluster." + jobName))) {
				clusterName = PaasContext.getProperty("Jobsched.v2.jobs.cluster." + jobName);
			}
		}

		// All clusters
		List<ReparoCluster> reparoClusters = MongoReparoClusterDao.getInstance().getReparoClusters();
		// shuffle
		Collections.shuffle(reparoClusters);

		ReparoCluster currentReparoCluster = null;
		List<ReparoCluster> potentialReparoClusters = new ArrayList<>();
		Boolean found = false;
		for (ReparoCluster reparoCluster : reparoClusters) {
			if (StringUtils.isNotBlank(clusterName)) {
				if (StringUtils.equalsIgnoreCase(reparoCluster.getClusterName(), clusterName)) {
					if (!reparoCluster.isEnabled()) {
						throw new Exception("Target cluster is disabled: " + clusterName);
					}
					found = true;
					break;
				}
			} else {
				if (StringUtils.equalsIgnoreCase(reparoCluster.getClusterName(), getClusterName())) {
					currentReparoCluster = reparoCluster;
				}
				if (reparoCluster.isEnabled() && !reparoCluster.isDedicated()) {
					potentialReparoClusters.add(reparoCluster);
				}
			}
		}

		if (StringUtils.isNotBlank(clusterName)) {
			if (!found) {
				throw new Exception("Failed to find cluster name: " + clusterName);
			}
		} else {
			// No cluster name specified, use current or random select one
			// enabled cluster
			if (currentReparoCluster!=null && currentReparoCluster.isEnabled() && !currentReparoCluster.isDedicated()) {
				clusterName = currentReparoCluster.getClusterName();
			} else {
				List<String> activePeers = PeersManager.getInstance().getActivePeers();

				for (ReparoCluster reparoCluster : potentialReparoClusters) {
					List<ReparoInstance> reparoInstances = MongoReparoInstanceDao.getInstance()
							.getClusterInstances(reparoCluster.getClusterName());
					if (reparoInstances != null && !reparoInstances.isEmpty()) {
						Collections.shuffle(reparoInstances);
						for (ReparoInstance reparoInstance : reparoInstances) {
							if (!reparoInstance.isEnabled() || !activePeers.contains(reparoInstance.getInstanceId())) {
								continue;
							}

							if (StringUtils.equalsIgnoreCase(reparoInstance.getClusterName(),
									reparoInstance.getCurrentActiveClusterName())) {
								clusterName = reparoInstance.getClusterName();
								break;
							}
						}
						if (StringUtils.isNotBlank(clusterName)) {
							break;
						}
					}
				}

				if (StringUtils.isBlank(clusterName)) {
					clusterName = getDefaultClusterName();
				}
			}
		}
		return clusterName;
	}

	public JobId scheduleCronJob(Class<? extends SchedulerJob> claz, JSON input, String owner, String idkey,
			Date startTime, String cronExpression, Map<String, String> initialContext) throws Exception {
		JobDetail jd = createJobDetails(claz, input, owner, idkey, initialContext);
		JobId jobId = new JobId(jd.getKey(), selectCluster(null, claz.getSimpleName()));
		Trigger t = TriggerBuilder.newTrigger().withIdentity(cronJobTriggerName(jobId), JobUtils.TRIGGER_GROUP_CRON)
				.forJob(jobId.getName(), jobId.getGroup()).startAt(startTime)
				.withSchedule(CronScheduleBuilder.cronSchedule(cronExpression)).build();
		// addToTriggerMap(jobId, t.getKey());
		// s_scheduler.scheduleJob(jd, t);
		scheduleJob(jobId, jd, t);
		// updateJobIdKey(jobId, idkey);
		return jobId;
	}

	public JobId scheduleCronJobRunNow(Class<? extends SchedulerJob> claz, JSON input, String owner, String idkey,
			Date startTime, String cronExpression, Map<String, String> initialContext) throws Exception {

		JobDetail jd = createJobDetails(claz, input, owner, idkey, initialContext);
		JobId jobId = new JobId(jd.getKey(), selectCluster(null, claz.getSimpleName()));

		Trigger t = TriggerBuilder.newTrigger()
				.withIdentity(cronJobTriggerName(jobId), JobUtils.TRIGGER_GROUP_CRON_RUNNOW)
				.forJob(jobId.getName(), jobId.getGroup()).startNow().build();

		// addToTriggerMap(jobId, t.getKey());
		// s_scheduler.scheduleJob(jd, t);
		// updateJobIdKey(jobId, idkey);
		scheduleJob(jobId, jd, t);
		return jobId;
	}

	public void scheduleRemoteJobLocally(JobId jobId) throws Exception {
		// try {
		// JobDetail jobDetail = s_scheduler.getJobDetail(jobId.getKey());
		// if (jobDetail != null) {
		// s_scheduler.deleteJob(jobId.getKey());
		// }
		// } catch (SchedulerException e) {
		// LOG.ERROR(this, e, "Error in fetching and delete job detail: " +
		// jobId.toString());
		// }

		if (isLocalScheduler()) {
			ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());
			if (reparoJobDetail != null) {
				scheduleRemoteJobLocally(reparoJobDetail);
			} else {
				throw new Exception("Failed to schedule job due to not found in remote: " + jobId);
			}
		} else {
			throw new Exception(
					"Failed to re-schedule job due to operation is NOT supported under the current scheduler type: "
							+ getSchedulerType());
		}
	}

	public void scheduleRemoteJobLocally(ReparoJobDo reparoJobDetail) throws Exception {
		if (reparoJobDetail == null) {
			throw new Exception("Failed to re-schedule job due to empty reparoJobDetail");
		}

		JobId jobId = JobId.createFromString(reparoJobDetail.getJobId());
		if (!StringUtils.equalsIgnoreCase(reparoJobDetail.getClusterName(), getClusterName())) {
			throw new Exception("Cannot re-schedule job due to the cluster name not match: " + jobId);
		}

		if (!StringUtils.equalsIgnoreCase(reparoJobDetail.getRunsOnHost(), PaasContext.getFQDN())) {
			throw new Exception("Cannot re-schedule job due to the running at host name not match: " + jobId);
		}

		scheduleJob(reparoJobDetail);
	}

	private void scheduleJobInCluster(JobId jobId) throws Exception {
		if (isLocalScheduler()) {
			ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());
			if (reparoJobDetail != null) {
				scheduleJob(reparoJobDetail);
			} else {
				throw new Exception("Failed to schedule job due to not found in remote: " + jobId);
			}
		} else {
			throw new Exception(
					"Failed to re-schedule job due to operation is NOT supported under the current scheduler type: "
							+ getSchedulerType());
		}
	}

	private void scheduleJob(ReparoJobDo reparoJobDetail) throws Exception {
		if (reparoJobDetail == null) {
			throw new Exception("Failed to re-schedule job due to empty reparoJobDetail");
		}
		LOG.INFO(this, "Rescheduling job: [" + reparoJobDetail.getJobdata().getString(JobUtils.KEY_JOBSTATUS) + "] "
				+ reparoJobDetail.getJobId());

		JobId jobId = JobId.createFromString(reparoJobDetail.getJobId());

		String jobStatus = reparoJobDetail.getJobdata().getString(JobUtils.KEY_JOBSTATUS);
		if (StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.COMPLETED.name())
				|| StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.ERROR.name())
				|| StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.CANCELLED.name())) {
			throw new Exception("Cannot re-schedule job due to job in complete status: [" + jobStatus + "]"
					+ reparoJobDetail.getJobId());
		}

		Date jobStartTime = new Date();
		Trigger jobTrigger = parseTrigger(reparoJobDetail);

		if (jobTrigger != null) {
			if (jobTrigger.getStartTime() != null) {
				jobStartTime = jobTrigger.getStartTime();
			}
		} else {
			// Check whether cron job
			if (StringUtils.equalsIgnoreCase(reparoJobDetail.getJobTriggerGroup(), JobUtils.TRIGGER_GROUP_CRON)
					|| StringUtils.equalsIgnoreCase(reparoJobDetail.getJobTriggerGroup(),
							JobUtils.TRIGGER_GROUP_CRON_RUNNOW)) {
				String err = "Cannot schedule cron without given trigger: " + reparoJobDetail.getJobId();
				LOG.ERROR(this, err);
				throw new Exception(err);
			} else {
				jobTrigger = createStagedTrigger(PaasContext.getIntProperty("Jobsched.stage_interval", 10),
						PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), jobStartTime, jobId);
			}
		}

		JobDataMap jobDataMap = reparoJobDetail.getJobdata();
		if (!jobDataMap.containsKey(JobUtils.KEY_JOBSTARTDATE)) {
			jobDataMap.put(JobUtils.KEY_JOBSTARTDATE, JobUtils.dateAsString(jobStartTime));
		}

		// reset the status
		// jobDataMap.put(JobUtils.KEY_JOBSTATUS,
		// JobStatusEnum.SUBMITTED.toString());
		jobDataMap.put(JobUtils.KEY_IS_REPLACE_JOB, "y");

		JobDetail jobDetail = JobBuilder.newJob(JobImpl.class)
				.withIdentity(reparoJobDetail.getName(), reparoJobDetail.getGroup()).storeDurably(true)
				.requestRecovery(true).usingJobData(jobDataMap).build();

		// addToTriggerMap(jobId, jobTrigger.getKey());
		// s_scheduler.deleteJob(jobId.getKey());
		// s_scheduler.scheduleJob(jobDetail, jobTrigger);
		// updateJobIdKey(jobId, idkey);
		scheduleJob(jobId, jobDetail, jobTrigger);
	}

	private static Trigger parseTrigger(ReparoJobDo reparoJobDetail) throws Exception {
		Trigger jobTrigger = null;
		byte[] jobTriggerInBytes = reparoJobDetail.getJobTriggerInBytes();
		if (jobTriggerInBytes != null) {
			try {
				if (StringUtils.equalsIgnoreCase(reparoJobDetail.getJobTriggerGroup(), JobUtils.TRIGGER_GROUP_CRON)) {
					jobTrigger = getTriggerFromBytes(org.quartz.impl.triggers.CronTriggerImpl.class, jobTriggerInBytes);
					LOG.INFO(SchedulerManager.class,
							"Parsed cron trigger: " + ExecutionContext.getTriggerDescription(jobTrigger));
				} else {
					jobTrigger = getTriggerFromBytes(org.quartz.impl.triggers.SimpleTriggerImpl.class,
							jobTriggerInBytes);
				}
			} catch (Exception e) {
				LOG.ERROR(SchedulerManager.class, e, "Failed to parse job trigger: " + reparoJobDetail.getJobId());
				if (StringUtils.equalsIgnoreCase(reparoJobDetail.getJobTriggerGroup(), JobUtils.TRIGGER_GROUP_CRON)) {
					throw new Exception("Failed to parse job trigger: " + reparoJobDetail.getJobId(), e);
				}
			}
		}
		return jobTrigger;
	}

	private JobId scheduleJob(JobId jobId, JobDetail jd, Trigger jobTrigger)
			throws SchedulerException, UnsupportedEncodingException, ParseException {
		String clusterName = jobId.getCluster();
		String host = null;		
		List<String> potentialHosts = selectInstancesFromCluster(clusterName);
		if (!potentialHosts.isEmpty()) {
			Collections.shuffle(potentialHosts);
			for (String potentialHost : potentialHosts) {
				if(StringUtils.isNotBlank(potentialHost)) {
					host = potentialHost;
					break;
				}
			}
		}
		if((StringUtils.isBlank(host) && StringUtils.equalsIgnoreCase(clusterName, getClusterName())) || PaasContext.isDev()) {
			host = PaasContext.getFQDN();
		}
		if (StringUtils.equalsIgnoreCase(host, PaasContext.getFQDN()) //StringUtils.equalsIgnoreCase(clusterName, getClusterName())
				|| !SchedulerManager.getInstance().isLocalScheduler()) {
			
			String jobStatus = jd.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS);
			addToTriggerMap(jobId, jobTrigger.getKey());
			if (!rescheduleRecommended(jobId, jd.getJobDataMap(), null)) {
				LOG.INFO(this,
						String.format("trigger job on %s for %s", host, jobId));
				jd.getJobDataMap().put(JobUtils.KEY_JOBRUNSONHOST_V2, PaasContext.getFQDN());
				if (jobTrigger instanceof CronTriggerImpl) {
					CronTriggerImpl cronTrigger = (CronTriggerImpl) jobTrigger;
					cronTrigger.setStartTime(Calendar.getInstance().getTime());
					// Correct the next fire time
					if (cronTrigger.getPreviousFireTime() != null) {
						// Reset the start time
						Calendar calendarStartTime = Calendar.getInstance();
						calendarStartTime.setTime(cronTrigger.getPreviousFireTime());
						calendarStartTime.add(Calendar.SECOND, 1);
						cronTrigger.setStartTime(calendarStartTime.getTime());

						CronTriggerImpl cronTriggerImpl = new CronTriggerImpl();
						cronTriggerImpl.setCronExpression(cronTrigger.getCronExpression());
						Calendar calendarEndTime = Calendar.getInstance();
						calendarEndTime.add(Calendar.DATE, 2);
						List<Date> dates = TriggerUtils.computeFireTimesBetween(cronTriggerImpl, null,
								calendarStartTime.getTime(), calendarEndTime.getTime());
						if (dates != null && !dates.isEmpty()) {
							cronTrigger.setNextFireTime(dates.get(0));
						}
						LOG.INFO(this, String.format("Corrected job trigger for job %s : %s", jobId.toString(),
								ExecutionContext.getTriggerDescription(jobTrigger)));
					}
				}
				s_scheduler.scheduleJob(jd, jobTrigger);
				if (StringUtils.equalsIgnoreCase(jobStatus, JobStatusEnum.PAUSED.name())) {
					s_scheduler.pauseJob(jd.getKey());
				}
				return jobId;
			}else {				
				LOG.INFO(this,
						String.format("too many jobs already on %s, change host for %s", host, jobId));
				if (!potentialHosts.isEmpty()) {
					Collections.shuffle(potentialHosts);
					for (String potentialHost : potentialHosts) {
						if (StringUtils.equalsIgnoreCase(potentialHost, PaasContext.getFQDN())) {
							continue;
						}
						host = potentialHost;
						LOG.INFO(this,
								String.format("host change to %s for %s", host, jobId));
						break;
					}
				}
			}
		}

		// Random select one host from cluster, and notify it to pick up
		// this job
		/*
		String host = null;
		List<String> potentialHosts = selectInstancesFromCluster(clusterName);
		if (!potentialHosts.isEmpty()) {
			Collections.shuffle(potentialHosts);

			for (String potentialHost : potentialHosts) {
				if (StringUtils.equalsIgnoreCase(potentialHost, PaasContext.getFQDN())) {
					continue;
				}
				host = potentialHost;
				break;
			}
		}*/

		// add to cache first
		if (jd != null) {
			addJobToRemoteCache(jd, jobTrigger, jobId.getCluster(), host);
		}

		if (host != null) {
			LOG.INFO(this,
					String.format("Notify host %s in cluster %s to pick up job %s", host, jobId.getCluster(), jobId));
			JobMessageManager.instance().scheduleJob(jobId, host);
		} else {
			LOG.INFO(this, String.format("No ready other hosts found in cluster %s to pick up job %s",
					jobId.getCluster(), jobId));
		}
		return jobId;
	}

	public Boolean rescheduleRecommended(JobId jobId, JobDataMap jobData, List<ReparoQrtzTrigger> triggers) {
		if(PaasContext.isDev()) {
			return false;
		}
		Boolean rescheduleRecommended = false;
		if (jobData != null && !jobData.containsKey(JobUtils.KEY_JOBRUNSONHOST_V2)) { // BrandNewJob
			try {
				if (triggers == null) {
					triggers = localSchedulerMonitoring.getTriggers(null, null, null);
				}
				if (triggers != null && triggers.size() >= PaasContext.getIntProperty("Jobsched.numThreads", 100)
						* PaasContext.getFloatProperty("Jobsched.triggers.threads.factor", 10.01F)) {
					rescheduleRecommended = true;
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Failed to check local job triggers: " + e.getMessage());
			}
		}
		return rescheduleRecommended;
	}

	private List<String> selectInstancesFromCluster(String clusterName) {
		// Random select one host from cluster
		List<String> hosts = new ArrayList<>();
		List<ReparoInstance> reparoInstances = MongoReparoInstanceDao.getInstance().getClusterInstances(clusterName);
		if (reparoInstances != null && !reparoInstances.isEmpty()) {
			Collections.shuffle(reparoInstances);

			List<String> activePeers = PeersManager.getInstance().getActivePeers();
			for (ReparoInstance reparoInstance : reparoInstances) {
				if (!reparoInstance.isEnabled()) {
					continue;
				}

				if (StringUtils.equalsIgnoreCase(reparoInstance.getClusterName(),
						reparoInstance.getCurrentActiveClusterName())
						&& activePeers.contains(reparoInstance.getInstanceId())) {
					hosts.add(reparoInstance.getInstanceId());
				}
			}
		}
		return hosts;
	}

	@SuppressWarnings("unchecked")
	public JobId rerunJob(JobId jobId, String owner, String idkey, String userInput) throws Exception {

		JobDetail jd = getLocalJobDetail(jobId.getKey());

		JobDataMap jobDataMap = null;
		if (jd != null) {
			jobDataMap = jd.getJobDataMap();
		} else if (isLocalScheduler()) {
			ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());
			if (reparoJobDetail != null) {
				jobDataMap = reparoJobDetail.getJobdata();
				LOG.DEBUG(this, "[rerunJob] Loaded job detail from mongodb for job: " + jobId.toString());
			}
		}

		String jsonInput = jobDataMap.get(JobUtils.KEY_JOBINPUT) == null ? null
				: String.valueOf(jobDataMap.get(JobUtils.KEY_JOBINPUT));
		String clazz = jobDataMap.get(JobUtils.KEY_JOBCLASS) == null ? null
				: String.valueOf(jobDataMap.get(JobUtils.KEY_JOBCLASS));

		if (StringUtils.isNotBlank(userInput)) {
			jsonInput = userInput;
		}

		if (clazz != null && jsonInput != null) {
			return scheduleJob((Class<? extends SchedulerJob>) Class.forName(clazz), JobUtils.jsonFromText(jsonInput),
					owner, idkey, null);
		}

		return null;
	}

	public void deleteJobFromLocal(JobId jobId) throws Exception {
		s_scheduler.deleteJob(jobId.getKey());
	}

	public Integer deleteJobPermanently(List<String> jobIds) throws Exception {
		if (jobIds == null || jobIds.isEmpty()) {
			return 0;
		}
		for (String jobIdStr : jobIds) {
			JobId jobId = JobId.createFromString(jobIdStr);
			try {
				deleteJobFromLocal(jobId);
			} catch (Exception e) {
				// ignore
			}
		}
		Integer result = MongoReparoJobDAO.getInstance().delete(jobIds);
		if (result > 0) {
			MongoBaseJobDAO.getInstance().delete(jobIds);

			// interaction tasks info of workflow jobs
			List<String> workflowJobIds = new ArrayList<>();
			for (String jobId : jobIds) {
				if (StringUtils.containsIgnoreCase(jobId, WorkFlowJob.class.getSimpleName())) {
					workflowJobIds.add(jobId);
				}
			}
			try {
				if (!workflowJobIds.isEmpty()) {
					WorkflowInteractionTaskDAO.getInstance().deleteByJobId(workflowJobIds);
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to delelte related interaction tasks info");
			}
		}
		return result;
	}

	public Integer deleteJobByJobName(String jobName) {
		Integer result = MongoReparoJobDAO.getInstance().searchAndDeleteByJobName(jobName);
		if (result > 0) {
			MongoBaseJobDAO.getInstance().searchAndDeleteByJobSimpleName(jobName);
		}
		return result;
	}

	public Trigger delayJob(final JobId jobId, final TriggerKey triggerKey, final Integer delaySec) {
		LOG.DEBUG(this, "Delaying job [" + delaySec + " seconds]: " + jobId.toString());
		try {
			Calendar cal = Calendar.getInstance();
			cal.add(Calendar.SECOND, delaySec);
			Trigger newTrigger = createStagedTrigger(PaasContext.getIntProperty("Jobsched.stage_interval", 10),
					PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), cal.getTime(), jobId);

			addToTriggerMap(jobId, newTrigger.getKey());
			s_scheduler.rescheduleJob(triggerKey, newTrigger);

			Trigger trigger = s_scheduler.getTrigger(newTrigger.getKey());
			LOG.DEBUG(this, String.format("New trigger of job[%s]: %s", jobId.toString(), new Gson().toJson(trigger)));
			return newTrigger;
		} catch (Exception e) {
			LOG.ERROR(this, e, "Failure rescheduling job: " + jobId.toString());
		}
		return null;
	}

	public void rescheduleJob(JobId jobId, Date jobStartTime) throws Exception {
		if (jobStartTime == null) {
			jobStartTime = new Date();
		}
		String triggerName = triggerName(jobId);
		String triggerGroup = jobId.getGroup();
		Trigger t = createStagedTrigger(PaasContext.getIntProperty("Jobsched.stage_interval", 10),
				PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), jobStartTime, jobId);

		rescheduleJob(triggerName, triggerGroup, jobId, jobStartTime, t, true, null);
	}

	public void rescheduleCronJobLocally(JobId jobId, Date jobStartTime, String cronExpression) throws Exception {
		if (jobStartTime == null) {
			jobStartTime = new Date();
		}

		String triggerName = cronJobTriggerName(jobId);
		String triggerGroup = JobUtils.TRIGGER_GROUP_CRON;

		Trigger t = TriggerBuilder.newTrigger().withIdentity(triggerName, triggerGroup)
				.forJob(jobId.getName(), jobId.getGroup()).startAt(jobStartTime)
				.withSchedule(CronScheduleBuilder.cronSchedule(cronExpression)).build();

		rescheduleJob(triggerName, triggerGroup, jobId, jobStartTime, t, true, null);
	}

	private void rescheduleJob(String triggerName, String triggerGroup, JobId jobId, Date jobStartTime, Trigger t,
			boolean hasTrigger, JobDetail jobDetail) throws Exception {

		if (jobDetail == null) {
			jobDetail = s_scheduler.getJobDetail(jobId.getKey());
		}

		JobDataMap jobMap = jobDetail.getJobDataMap();
		jobMap.put(JobUtils.KEY_JOBSTARTDATE, JobUtils.dateAsString(jobStartTime));

		// reset the status
		changeJobStatus(jobId, jobDetail, JobStatusEnum.SUBMITTED);

		addToTriggerMap(jobId, t.getKey());
		if (hasTrigger) {
			s_scheduler.rescheduleJob(new TriggerKey(triggerName, triggerGroup), t);
		} else {
			s_scheduler.scheduleJob(t);
		}
	}

	public void pauseJob(JobId jobId) throws Exception {
		JobStatusDetails jobStatusDetails = getJobStatus(jobId);
		if (jobStatusDetails == null) {
			throw new IllegalArgumentException("job does not exist, id=" + jobId);
		}

		if (!StringUtils.equalsIgnoreCase(jobStatusDetails.getJobStateData().getRunsOnHost(), PaasContext.getFQDN())) {
			// Not local running job
			JobMessageManager.instance().pauseJob(jobId, jobStatusDetails.getJobStateData().getRunsOnHost());
			return;
		}

		pauseJobLocally(jobId);
	}

	public void pauseJobLocally(JobId jobId) throws Exception {
		JobDetail d = checkJobStatusChange(jobId, new JobStatusEnum[] { JobStatusEnum.SUBMITTED, JobStatusEnum.PAUSED,
				JobStatusEnum.ERROR, JobStatusEnum.EXECUTING });

		s_scheduler.pauseJob(jobId.getKey());
		changeJobStatus(jobId, d, JobStatusEnum.PAUSED);
	}

	public void resumeJob(JobId jobId) throws Exception {
		JobStatusDetails jobStatusDetails = getJobStatus(jobId);
		if (jobStatusDetails == null) {
			throw new IllegalArgumentException("job does not exist, id=" + jobId);
		}

		if (!StringUtils.equalsIgnoreCase(jobStatusDetails.getJobStateData().getRunsOnHost(), PaasContext.getFQDN())) {
			JobMessageManager.instance().resumeJob(jobId, jobStatusDetails.getJobStateData().getRunsOnHost());
			return;
		}
		resumeJobLocally(jobId);
	}

	public void resumeJobLocally(JobId jobId) throws Exception {
		resumeJobLocally(jobId, JobStatusEnum.EXECUTING);
	}

	public void resumeJobLocally(JobId jobId, JobStatusEnum jobStatus) throws Exception {
		JobDetail jobDetail = s_scheduler.getJobDetail(jobId.getKey());
		if (jobDetail != null) {
			JobDetail d = checkJobStatusChange(jobId, new JobStatusEnum[] { JobStatusEnum.PAUSED });
			changeJobStatus(jobId, d, jobStatus);
			s_scheduler.resumeJob(jobId.getKey());
		} else {
			scheduleJobInCluster(jobId);
		}
	}

	public void cancelJob(JobId jobId, boolean force) throws Exception {
		if (StringUtils.startsWith(jobId.getName(), WorkFlowJob.class.getSimpleName())) {
			force = true;
		}
		JobStatusDetails jobStatusDetails = SchedulerManager.getInstance().getJobStatus(jobId);
		if (jobStatusDetails == null) {
			LOG.WARN(this, "Job does not appear: " + jobId.toString());
			return;
		}
		String runsOnHost = jobStatusDetails.getJobStateData().getRunsOnHost();
		if (!StringUtils.equalsIgnoreCase(runsOnHost, PaasContext.getFQDN())) {
			JobMessageManager.instance().forceCancel(jobId, force, runsOnHost);
			return;
		}

		cancelJobLocally(jobId, force);
	}

	public void cancelJobLocally(JobId jobId, boolean force) throws Exception {
		JobDetail d = checkJobStatusChange(jobId,
				force ? null
						: new JobStatusEnum[] { JobStatusEnum.SUBMITTED, JobStatusEnum.CANCELLED,
								JobStatusEnum.CANCEL_IN_PROGRESS, JobStatusEnum.PAUSED, JobStatusEnum.ERROR,
								JobStatusEnum.UNKNOWN, JobStatusEnum.EXECUTING });
		unscheduleJobLocally(jobId);
		changeJobStatus(jobId, d, JobStatusEnum.CANCELLED);

		// Remove from memory
		if (force) {
			try {
				deleteJobFromLocal(jobId);
				MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jobId, JobStatusEnum.CANCELLED);
			} catch (Exception e) {
				LOG.ERROR(this, e, String.format("Failed to delete job detail[%s] from local: %s", jobId.toString(),
						e.getMessage()));
			}
		}
	}

	// remove all related triggers
	public void unscheduleJobLocally(JobId jobId) throws Exception {
		@SuppressWarnings("unchecked")
		List<Trigger> triggers = (List<Trigger>) s_scheduler.getTriggersOfJob(jobId.getKey());
		if (triggers == null) {
			return;
		}
		for (Trigger trigger : triggers) {
			s_scheduler.unscheduleJob(trigger.getKey());
		}
	}

	// NOTE: this must be called after checkJobStatusChange is done!!
	private void changeJobStatus(JobId jobId, JobDetail d, JobStatusEnum newStatus) throws Exception {

		JobDataMap map = d.getJobDataMap();

		map.put(JobUtils.KEY_JOBSTATUS, newStatus.name());
		map.put(JobUtils.KEY_IS_REPLACE_JOB, "y");

		if ((JobStatusEnum.CANCELLED == newStatus) || (JobStatusEnum.ERROR == newStatus)) {
			// set end date if the job is canceled or errored
			String endDateStr = JobUtils.dateAsString(new Date());
			map.put(JobUtils.KEY_JOBENDDATE, endDateStr);
		}

		s_scheduler.addJob(d, true);
	}

	public void markCancelInProgressLocally(JobId jobId) throws Exception {
		// This will work, check Job for race condition resolution
		JobDetail d = checkJobStatusChange(jobId, new JobStatusEnum[] { JobStatusEnum.SUBMITTED, JobStatusEnum.PAUSED,
				JobStatusEnum.ERROR, JobStatusEnum.EXECUTING, JobStatusEnum.CANCEL_IN_PROGRESS });

		if (JobStatusEnum.PAUSED.name().equals(d.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS))) {
			LOG.INFO(this, String.format("{%s} Job is in PAUSED state first resuming it.", jobId.toString()));
			resumeJobLocally(jobId, JobStatusEnum.CANCEL_IN_PROGRESS);
		}
		changeJobStatus(jobId, d, JobStatusEnum.CANCEL_IN_PROGRESS);
	}

	public void addJobToRemoteCache(JobDetail jobDetail, Trigger jobTrigger, String clusterName, String hostName) {
		StringBuilder mongoErrorMsg = new StringBuilder();

		final JobId jobId = new JobId(jobDetail.getKey(), clusterName);

		String groupName = ((JobDetailImpl) jobDetail).getGroup();
		String jobName = ((JobDetailImpl) jobDetail).getName();

		// save the job to mongoDB
		try {
			Trigger trigger = jobTrigger;
			if (trigger == null && jobTriggerMap.containsKey(jobId.toString())) {
				try {
					TriggerKey triggerKey = jobTriggerMap.get(jobId.toString());
					trigger = s_scheduler.getTrigger(triggerKey);
				} catch (SchedulerException e) {
				}
			}
			MongoReparoJobDAO.getInstance().saveOrUpdate(jobId.toString(), jobDetail, trigger, clusterName, hostName,
					null);
		} catch (Exception e) {
			String title = String.format("Failed to save the job %s to mongoDB", jobId.toString());
			LOG.ERROR(this, e, title);
		}

		JobStateData jobData = new JobStateData(jobDetail.getJobDataMap());
		JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
		JobUtils.populateStatus(jobStatusDetails, jobDetail);
		try {
			// in case it already exists
			BaseJobDo baseJobDo = MongoBaseJobDAO.getInstance().findJob(jobId.toString());
			String jobStatus = jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS);
			String jobStage = jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTAGE);
			if (baseJobDo != null) {
				if (!StringUtils.endsWithIgnoreCase(jobStatus, baseJobDo.getJobStatus())
						|| !StringUtils.endsWithIgnoreCase(jobStage, baseJobDo.getJobStage())) {
					baseJobDo.setJobStatus(jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS));
					baseJobDo.setJobStage(jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTAGE));
					baseJobDo.setUpdateDate(baseJobDo.getCreatedDate());
					MongoBaseJobDAO.getInstance().update(baseJobDo);
				}
			} else {
				baseJobDo = new BaseJobDo();

				baseJobDo.setJobId(jobId.toString());
				baseJobDo.setClusterName(clusterName);
				baseJobDo.setGroupName(groupName);
				baseJobDo.setJobName(jobName);
				baseJobDo.setOwnerName(jobData.getOwner());

				try {
					String jobBussinessId = jobDetail.getJobDataMap().containsKey(JobUtils.KEY_BUSINESS_ID_KEY_V2)
							? jobDetail.getJobDataMap().getString(JobUtils.KEY_BUSINESS_ID_KEY_V2) : "";
					if (StringUtils.isBlank(jobBussinessId)) {
						jobBussinessId = ((JSONObject) jobData.getJsonInput()).getString(JobConstants.ID);
					}
					baseJobDo.setJobBussinessId(jobBussinessId);
				} catch (Exception e) {
					LOG.ERROR(this, "Failed to get bussiness id of job: " + jobId);
				}
				// instead of trying to convert, create date as now is close
				// enough
				baseJobDo.setCreatedDate(new Date());
				baseJobDo.setUpdateDate(baseJobDo.getCreatedDate());
				String jobSimpleName = StringUtils.substringBefore(jobName, ".");
				baseJobDo.setJobSimpleName(jobSimpleName);
				if(StringUtils.equalsIgnoreCase(jobSimpleName, WorkFlowJob.class.getSimpleName())) {
					try {
						baseJobDo.setJobAliasName(((JSONObject) jobData.getJsonInput()).get(WorkflowConstants.WORKFLOW_DEFINITION_KEY).toString());
					} catch (Exception e) {
						LOG.ERROR(this, e, "Failed to get workflow job name");
						baseJobDo.setJobAliasName(jobSimpleName);
					}
				} else {
					baseJobDo.setJobAliasName(jobSimpleName);
				}
				baseJobDo.setJobStatus(jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS));
				baseJobDo.setJobStage(jobDetail.getJobDataMap().getString(JobUtils.KEY_JOBSTAGE));
				try {
					JSONObject jsonInputs = (JSONObject) jobData.getJsonInput();
					if (jsonInputs.containsKey(WorkflowConstants.WORKFLOW_DEFINITION_KEY)) {
						JSONObject additionalData = new JSONObject();
						additionalData.put(WorkflowConstants.WORKFLOW_DEFINITION_KEY,
								jsonInputs.getString(WorkflowConstants.WORKFLOW_DEFINITION_KEY));
						baseJobDo.setAdditionalData(additionalData.toString());
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to parse the job inputs");
				} finally {
					if (baseJobDo.getAdditionalData() == null) {
						baseJobDo.setAdditionalData("{}");
					}
				}

				String jobInputClaz = jobData.getContextValue(JobUtils.CONTEXT_KEY_JSON_INPUT_MONGO_CLASS);
				BaseJobInputDo jobInputDo = null;
				// expect specific job input data (JSON) to be saved to
				// mongo
				if (jobInputClaz != null) {
					try {
						@SuppressWarnings("unchecked")
						Class<? extends BaseJobInputDo> claz = (Class<? extends BaseJobInputDo>) Class
								.forName(jobInputClaz);
						jobInputDo = claz.newInstance();
					} catch (Exception e) {
						mongoErrorMsg.append("invalid BaseJobInputDo class = ").append(jobInputClaz).append(", error=")
								.append(e.getMessage());
						jobInputDo = null;
					}

					if (jobInputDo != null) {
						JSON ji = jobData.getJsonInput();
						JSONObject jobInputJson = ji == JSONNull.getInstance() ? null : (JSONObject) ji;

						if (jobInputJson != null) {
							Object value;
							String[] keys = jobInputDo.jobInputKeys();

							if (keys != null) {
								for (String key : keys) {
									value = jobInputJson.get(key);

									// Json can return JSONNull
									if (!(value == null || value.equals(null))) {
										jobInputDo.insertInputField(key, value);
									}
								}
							}
						}
					}
				}
				// jobInputDo can be null but that's fine
				baseJobDo.setJobInputDo(jobInputDo);
				MongoBaseJobDAO.getInstance().create(baseJobDo);
			}
		} catch (MongoException e) {
			mongoErrorMsg.append(" mongo error=").append(e.getMessage());
			LOG.ERROR(this, e, "jobAdded Error:" + mongoErrorMsg);
		}

		// It is a new job if the KEY_IS_REPLACE_JOB key is not present
		// if(!jobDetail.getJobDataMap().containsKey(JobUtils.KEY_IS_REPLACE_JOB)){
		// try {
		// JobHelper.insertCacheTables(jobDetail);
		// } catch (DalException e) {
		// s_logger.log(LogLevel.ERROR, "jobAdded MYSQL DB update failed", e);
		// }
		// }
	}

	@SuppressWarnings("unchecked")
	private static <T> T getTriggerFromBytes(Class<T> claz, byte[] jobTriggerInBytes)
			throws ClassNotFoundException, IOException, SQLException {
		T obj = null;
		ByteArrayInputStream byteArrayInputStream = null;
		try {
			byteArrayInputStream = new ByteArrayInputStream((byte[]) jobTriggerInBytes);
			if (byteArrayInputStream != null && byteArrayInputStream.available() != 0) {
				ObjectInputStream in = new ObjectInputStream(byteArrayInputStream);
				try {
					obj = (T) in.readObject();
				} finally {
					in.close();
				}
			}
		} finally {
			if (byteArrayInputStream != null) {
				byteArrayInputStream.close();
			}
		}
		return obj;
	}

	public static byte[] getTriggerInBytes(Object obj) {
		byte[] bytes = null;
		ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
		ObjectOutput output = null;
		try {
			output = new ObjectOutputStream(byteArrayOutputStream);
			output.writeObject(obj);
			output.flush();
			bytes = byteArrayOutputStream.toByteArray();
		} catch (IOException ex) {

		} finally {
			if (output != null) {
				try {
					output.close();
				} catch (Exception e) {
					// ignore close exception
				}
			}
			try {
				byteArrayOutputStream.close();
			} catch (Exception e) {
				// ignore close exception
			}
		}
		// SerializationUtils.serialize(obj);
		return bytes;
	}

	private JobDetail createJobDetails(Class<? extends SchedulerJob> claz, JSON input, String owner, String idkey,
			Map<String, String> initialContext) {

		Date createDate = new Date();
		String jobName = claz.getSimpleName() + "." + s_guid.nextPaddedGUID();
		String groupName = JobUtils.dateAsShortString(createDate);

		JobDataMap map = new JobDataMap();
		JSONObject jobInput = JobUtils.toJsonObject(input);

		if (jobInput != null && jobInput.has(JobUtils.JOB_INPUT_FLOW_INPUT)) {
			map.put(JobUtils.JOB_INPUT_FLOW_INPUT,
					JobUtils.textFromJson(jobInput.getJSONObject(JobUtils.JOB_INPUT_FLOW_INPUT)));
		}

		if (jobInput != null && jobInput.has(JobUtils.JOB_INPUT_FLOW_INPUT)) {
			// for performance reason, to avoid storing large object in the
			// input
			jobInput.remove(JobUtils.JOB_INPUT_FLOW_INPUT);
		}

		String createDateStr = JobUtils.dateAsString(createDate);

		map.put(JobUtils.KEY_JOBCREATEDATE, createDateStr);
		map.put(JobUtils.KEY_JOBINPUT, JobUtils.textFromJson(jobInput));
		map.put(JobUtils.KEY_JOBSTATUS, JobStatusEnum.SUBMITTED.toString());
		map.put(JobUtils.KEY_JOBCLASS, claz.getName());
		map.put(JobUtils.KEY_JOBSTAGE, String.valueOf(JobStateData.INITIAL_STAGE));
		map.put(JobUtils.KEY_JOBOWNER, owner);
		map.put(JobUtils.KEY_BUSINESS_ID_KEY_V2, StringUtils.defaultString(idkey));

		// Create Job Details
		JobDetail jd = JobBuilder.newJob(JobImpl.class).withIdentity(jobName, groupName).storeDurably(true) // durability:
																											// keep
																											// even
																											// when
																											// no
																											// triggers
																											// left
				.requestRecovery(true) // recover: recover in cluster after
										// failures
				.usingJobData(map).build();

		// Populate initial context, if given
		if (initialContext != null) {
			JobStateData sd = new JobStateData(jd.getJobDataMap());
			for (Map.Entry<String, String> entry : initialContext.entrySet()) {
				sd.putContextValue(entry.getKey(), entry.getValue());
			}
		}

		return jd;
	}

	public Trigger createStagedTrigger(int stageIntervalSec, int maxTimeForJobSec, Date startTime, JobId jobId) {
		// Integer misfireInstruction =
		// PaasContext.getIntProperty("Jobsched.v2.jobs.staged.trigger.misfire.instruction",
		// SimpleTrigger.MISFIRE_INSTRUCTION_RESCHEDULE_NEXT_WITH_REMAINING_COUNT);
		//
		// if (misfireInstruction ==
		// SimpleTrigger.MISFIRE_INSTRUCTION_RESCHEDULE_NEXT_WITH_REMAINING_COUNT)
		// {
		// return TriggerBuilder.newTrigger().withIdentity(triggerName(jobId),
		// jobId.getGroup())
		// .forJob(jobId.getName(), jobId.getGroup()).startAt(startTime)
		// .endAt(new Date(startTime.getTime() + maxTimeForJobSec * 1000))
		// .withSchedule(SimpleScheduleBuilder.simpleSchedule().withIntervalInSeconds(stageIntervalSec)
		// .repeatForever().withMisfireHandlingInstructionNextWithRemainingCount())
		// .build();
		// }

		// Trigger.MISFIRE_INSTRUCTION_IGNORE_MISFIRE_POLICY
		return TriggerBuilder.newTrigger().withIdentity(triggerName(jobId), jobId.getGroup())
				.forJob(jobId.getName(), jobId.getGroup()).startAt(startTime)
				.endAt(new Date(startTime.getTime() + maxTimeForJobSec * 1000))
				.withSchedule(SimpleScheduleBuilder.simpleSchedule().withIntervalInSeconds(stageIntervalSec)
						.repeatForever().withMisfireHandlingInstructionIgnoreMisfires())
				.build();
	}

	public JobStatusDetails getJobStatus(JobId id) throws JobException {
		return getJobStatus(id, StatusDetailLevel.JOB_DETAIL);
	}

	public JobStatusDetails getJobStatus(JobId jobId, StatusDetailLevel level) throws JobException {
		if (s_scheduler == null) {
			return null;
		}

		JobDetail jobDetail = null;
		try {
			jobDetail = s_scheduler.getJobDetail(jobId.getKey());
		} catch (SchedulerException e) {
			LOG.ERROR(this, e, "Error in fetching job detail");
			// throw new JobException("Error in fetching job detail", e);
		}

		JobDataMap jobDataMap = null;
		if (jobDetail != null) {
			jobDataMap = jobDetail.getJobDataMap();
		} else if (isLocalScheduler()) {
			ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());
			if (reparoJobDetail != null) {
				jobDataMap = reparoJobDetail.getJobdata();
				LOG.DEBUG(this, "Loaded job detail from mongodb for job: " + jobId.toString());
			}
		}

		if (jobDataMap == null) {
			LOG.WARN(this, "JobDetail not found for " + jobId);
			return null;
		}

		// Fill in status from job details
		JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
		jobStatusDetails.setDetailLevel(level);
		JobUtils.populateStatus(jobStatusDetails, jobDataMap);
		jobStatusDetails.setJobStateData(new JobStateData(jobDataMap));
		return jobStatusDetails;
	}

	public JobDetail getLocalJobDetail(JobKey key) throws Exception {
		return s_scheduler.getJobDetail(key);
	}

	public JobDetail getLocalJobDetail(String name, String group) throws Exception {
		JobKey jobKey = new JobKey(name, group);
		try {
			return s_scheduler.getJobDetail(jobKey);
		} catch (Exception e) {
			LOG.ERROR(this, e,
					"Failed to get the job status, will delete from local and recover from remote later: " + jobKey);
			try {
				s_scheduler.deleteJob(new JobKey(name, group));
			} catch (Exception e2) {
				LOG.ERROR(this, e2, "Failed to delete from local: " + jobKey);
			}
		}
		return null;
	}

	private JobDetail getJobDetailFromRemote(JobId jobId) {
		LOG.WARN(this, "Job not found in local, try to retrieve in remote: " + jobId.toString());
		ReparoJobDo reparoJobDetail = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());
		if (reparoJobDetail == null) {
			LOG.WARN(this, "Job not found in remote: " + jobId.toString());
			throw new IllegalArgumentException("Reparo job not found for id=" + jobId);
		}

		JobDataMap jobDataMap = reparoJobDetail.getJobdata();
		jobDataMap.put(JobUtils.KEY_IS_REPLACE_JOB, "y");

		JobDetail jobDetail = JobBuilder.newJob(JobImpl.class)
				.withIdentity(reparoJobDetail.getName(), reparoJobDetail.getGroup()).storeDurably(true)
				.requestRecovery(true).usingJobData(jobDataMap).build();

		// JobStateData jobData = new
		// JobStateData(jobDetail.getJobDataMap());
		if (StringUtils.equals(reparoJobDetail.getRunsOnHost(), PaasContext.getFQDN())) {
			LOG.WARN(this, "Use job detail from remote: " + jobId.toString());
			return jobDetail;
		} else {
			throw new IllegalArgumentException(String.format(
					"Job is in failover state, please try later. Running on Host: %s, Current Host: %s. Job Id: %s",
					reparoJobDetail.getRunsOnHost(), PaasContext.getFQDN(), jobId.toString()));
		}
	}

	private JobDetail checkJobStatusChange(JobId jobId, JobStatusEnum[] oldstatuses) throws Exception {
		JobDetail d = s_scheduler.getJobDetail(jobId.getKey());
		if (d == null) {
			d = getJobDetailFromRemote(jobId);
		}

		// If old status was not unknown, validate
		if (oldstatuses != null) {
			String currentStatusName = d.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS);
			boolean match = false;
			StringBuilder possibles = new StringBuilder();
			for (JobStatusEnum e : oldstatuses) {
				if (e.name().equals(currentStatusName)) {
					match = true;
					break;
				} else {
					possibles.append(' ').append(e.name());
				}
			}
			if (!match) {
				String msg;
				if (oldstatuses.length == 1) {
					msg = "Unexpected status.  Expected" + possibles + " but found " + currentStatusName + " for "
							+ jobId;
				} else {
					msg = "Unexpected status.  Expected one of (" + possibles + " ) but found " + currentStatusName
							+ " for " + jobId;
				}
				LOG.WARN(this, msg);
				throw new Exception(msg);
			}
		}

		return d;
	}

	public List<JobStatusDetails> listJobs(JobsListFilter filter) throws JobException {
		if (filter == null) {
			return null;
		}
		if (filter.skip < 0) {
			filter.skip = 0;
		}

		if (!isInMemoryScheduler() && filter.isSimpleList()) {
			return selectJobs(filter);
		} else if (!isInMemoryScheduler() && filter.isJobIdList()
				&& PaasContext.getBooleanProperty("Jobsched.optimize_jobid", false)) {
			return selectJobs(filter);
		} else if (!isInMemoryScheduler() && filter.isJobnameList()
				&& PaasContext.getBooleanProperty("Jobsched.optimize_jobname", false)) {
			return selectJobs(filter);
		} else {
			List<JobStatusDetails> jobs = null;
			if (filter.searchCronJobsOnly) {
				jobs = fetchCronTriggersAndJobs();
				return limit(sortDescByCreate(jobs, true), filter.skip, filter.limit);
			} else if (isInMemoryScheduler()) {
				jobs = fetchGroupsAndJobs(filter);
				return limit(sortDescByCreate(jobs, false), filter.skip, filter.limit);
			} else {
				jobs = sortDescByCreate(selectJobs(filter), false);
				if (filter.postLimit && filter.limit > 0) {
					LOG.DEBUG(this, "Apply the post limit");
					jobs = limit(jobs, filter.skip, filter.limit);
				}
				return jobs;
			}
		}
	}

	private List<JobStatusDetails> limit(List<JobStatusDetails> jobs, int skip, int limit) {
		List<JobStatusDetails> result = new ArrayList<JobStatusDetails>();
		int size = jobs.size();
		skip = skip < 0 ? 0 : skip > size ? size : skip;
		for (int i = 0; i < size; i++) {
			if (i < skip) {
				continue;
			}
			if (limit > 0 && result.size() == limit) {
				break;
			}
			result.add(jobs.get(i));
		}
		return result;
	}

	private List<JobStatusDetails> sortDescByCreate(List<JobStatusDetails> jobs, Boolean force) {
		long overallStart = System.currentTimeMillis();
		if (isLocalScheduler() && !force) {
			LOG.DEBUG(this, "Skip sorting for local scheduler since already sorted");
			return jobs;
		}

		Collections.sort(jobs, new Comparator<JobStatusDetails>() {
			@Override
			public int compare(JobStatusDetails j1, JobStatusDetails j2) {
				if (j1 == null && j2 == null) {
					return 0;
				}
				if (j1 != null && j2 == null) {
					return -1;
				}
				if (j1 == null) {
					return 1;
				}
				if (j1.getCreated() == null && j2.getCreated() == null) {
					return 0;
				}
				if (j1.getCreated() != null && j2.getCreated() == null) {
					return -1;
				}
				if (j1.getCreated() == null) {
					return 1;
				}

				long first = j1.getCreated().getTime();
				long second = j2.getCreated().getTime();
				if (first == second) {
					return 0;
				}
				return j1.getCreated().getTime() > j2.getCreated().getTime() ? -1 : 1;
			}
		});
		long overallEnd = System.currentTimeMillis();
		LOG.INFO(this, "[NSE-8117] sortDescByCreate overall cost: " + (overallEnd - overallStart) + " ms");
		return jobs;
	}

	public List<JobStatusDetails> fetchCronTriggersAndJobsV2() throws JobException {
		List<JobStatusDetails> cronJobs = new ArrayList<JobStatusDetails>();
		List<ReparoJobDo> reparoJobDos = MongoReparoJobDAO.getInstance().fetchRunningCronJobs();

		for (ReparoJobDo reparoJobDetail : reparoJobDos) {
			JobDataMap jobDataMap = reparoJobDetail.getJobdata();
			JobId jobId = JobId.createFromString(reparoJobDetail.getJobId());

			// Fill in status from job details
			JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
			jobStatusDetails.setDetailLevel(StatusDetailLevel.JOB_SUMMARY);
			JobUtils.populateStatus(jobStatusDetails, jobDataMap);
			jobStatusDetails.setJobStateData(new JobStateData(jobDataMap));
			cronJobs.add(jobStatusDetails);
		}
		return cronJobs;
	}

	public List<JobStatusDetails> fetchCronTriggersAndJobs() throws JobException {
		long overallStart = System.currentTimeMillis();
		if (isLocalScheduler()) {
			List<JobStatusDetails> result = fetchCronTriggersAndJobsV2();
			long overallEnd = System.currentTimeMillis();
			LOG.INFO(this, "[NSE-8117] fetchCronTriggersAndJobs V2 overall cost: " + (overallEnd - overallStart) + " ms");
			return result;
		}

		List<JobStatusDetails> cronJobs = new ArrayList<JobStatusDetails>();
		if (s_scheduler == null) {
			return cronJobs;
		}
		try {
			GroupMatcher<TriggerKey> groupMatcher = GroupMatcher.groupEquals(JobUtils.TRIGGER_GROUP_CRON);
			Set<TriggerKey> triggerKeys = s_scheduler.getTriggerKeys(groupMatcher);
			if (triggerKeys == null) {
				return cronJobs;
			}

			for (TriggerKey key : triggerKeys) {
				String jobIdStr = key.getName().substring(JobUtils.TRIGGER_NAME_PREFIX.length());
				JobId jobId = JobId.createFromString(jobIdStr);
				JobStatusDetails d = getJobStatus(jobId);
				if (d != null) {
					cronJobs.add(d);
				}
			}
		} catch (SchedulerException e) {
			JobException je = new JobException("Error getting cron jobs.", e);
			LOG.ERROR(this, e, je.getMessage());
			throw je;
		}
		long overallEnd = System.currentTimeMillis();
		LOG.INFO(this, "[NSE-8117] fetchCronTriggersAndJobs overall cost: " + (overallEnd - overallStart) + " ms");
		return cronJobs;
	}

	private List<JobStatusDetails> selectJobs(JobsListFilter filter) throws JobException {
		if (filter == null) {
			return new ArrayList<JobStatusDetails>();
		}

		List<JobStatusDetails> jobs = new ArrayList<JobStatusDetails>();
		if (!isLocalScheduler() || filter == null) {
			return jobs;
		}

		// FixMe
		if (filter.jobName != null && filter.jobName.equalsIgnoreCase(WorkFlowJob.class.getSimpleName())) {
			filter.jobName = WorkFlowJob.class.getSimpleName();
		}

		List<BaseJobDo> baseMongoJobs = MongoBaseJobDAO.getInstance().findJobs(filter);
		if (baseMongoJobs == null || baseMongoJobs.isEmpty()) {
			return jobs;
		}

		if (filter.level == null) {
			filter.level = StatusDetailLevel.JOB_SUMMARY;
		}

		if (filter.level == StatusDetailLevel.JOB_SUMMARY) {
			for (BaseJobDo baseMongoJobDo : baseMongoJobs) {
				JobDetailImpl jobDetail = new JobDetailImpl();
				jobDetail.setName(baseMongoJobDo.getJobName());
				jobDetail.setGroup(baseMongoJobDo.getGroupName());

				Map<String, Object> map = new HashMap<>();
				if (baseMongoJobDo.getCreatedDate() != null) {
					map.put(JobUtils.KEY_JOBCREATEDATE, JobUtils.dateAsString(baseMongoJobDo.getCreatedDate()));
					map.put(JobUtils.KEY_JOBSTARTDATE, JobUtils.dateAsString(baseMongoJobDo.getCreatedDate()));
				}
				if (baseMongoJobDo.getEndDate() != null) {
					map.put(JobUtils.KEY_JOBENDDATE, JobUtils.dateAsString(baseMongoJobDo.getEndDate()));
				}
				if (baseMongoJobDo.getJobStatus() != null) {
					map.put(JobUtils.KEY_JOBSTATUS, baseMongoJobDo.getJobStatus().toString());
				}
				map.put(JobUtils.KEY_JOBSTATUSMSG, baseMongoJobDo.getStatusMessage());
				map.put(JobUtils.KEY_JOBOWNER, baseMongoJobDo.getOwnerName());
				map.put(JobUtils.KEY_JOBSTAGE, baseMongoJobDo.getJobStage());

				JSONObject jobResult = new JSONObject();
				jobResult.put(JobConstants.ID, baseMongoJobDo.getJobBussinessId());
				jobResult.put(JobConstants.JOB_ADDITIONAL_DATA, baseMongoJobDo.getAdditionalData());
				map.put(JobUtils.KEY_JOBRESULT, jobResult.toString());

				JobDataMap jobDataMap = new JobDataMap(map);
				jobDetail.setJobDataMap(jobDataMap);

				JobStatusDetails jobStatusDetails = makeJobStatusDetails(jobDetail.getKey(), jobDetail,
						baseMongoJobDo.getClusterName());
				jobStatusDetails.setUpdated(baseMongoJobDo.getUpdateDate());

				if (filter == null || applyFilter(jobStatusDetails, filter)) {
					jobs.add(jobStatusDetails);
				}
			}
		} else {
			List<String> jobIds = new ArrayList<>();
			for (BaseJobDo baseMongoJobDo : baseMongoJobs) {
				jobIds.add(baseMongoJobDo.getJobId());
			}

			List<ReparoJobDo> reparoJobDos = MongoReparoJobDAO.getInstance().findByJobId(jobIds);
			for (ReparoJobDo reparoJobDo : reparoJobDos) {
				try {
					// Fill in status from job details
					JobId jobId = new JobId(reparoJobDo.getGroup(), reparoJobDo.getName(),
							reparoJobDo.getClusterName());

					JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
					jobStatusDetails.setDetailLevel(filter.level);
					JobUtils.populateStatus(jobStatusDetails, reparoJobDo.getJobdata());
					jobStatusDetails.setJobStateData(new JobStateData(reparoJobDo.getJobdata()));
					jobs.add(jobStatusDetails);
				} catch (Exception e) {
					LOG.ERROR(this, e, "Failed to load job details of job: " + reparoJobDo.getJobId());
				}
			}
		}
		return jobs;
	}
	
	
	
	public List<JobStatusDetails> copyJobs(JobsListFilter filter) throws JobException {
		long overallStart = System.currentTimeMillis();
		List<JobStatusDetails> jobs = new ArrayList<JobStatusDetails>();
		
		List<BaseJobDo> baseMongoJobs = MongoBaseJobDAO2.getInstance().findJobs(filter);		
		LOG.INFO(this, "Reparojobbase2 filter>>>"+filter.toString());
		LOG.INFO(this, "Reparojobbase2 job returned>>>"+baseMongoJobs.size());
		if (baseMongoJobs == null || baseMongoJobs.isEmpty()) {
			return jobs;
		}
		for (BaseJobDo baseMongoJobDo : baseMongoJobs) {
			try {
				MongoBaseJobDAO.getInstance().create(baseMongoJobDo);
				JobId jobId = new JobId(baseMongoJobDo.getGroupName(), baseMongoJobDo.getJobName(), baseMongoJobDo.getClusterName());
				JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
				jobs.add(jobStatusDetails);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to copy job details of job: " + baseMongoJobDo.getJobId());
			}
		}
		
		List<String> jobIds = new ArrayList<>();
		for (BaseJobDo baseMongoJobDo : baseMongoJobs) {
			jobIds.add(baseMongoJobDo.getJobId());
		}

		List<ReparoJobDo> reparoJobDos = MongoReparoJobDAO2.getInstance().findByJobId(jobIds);
		for (ReparoJobDo reparoJobDo : reparoJobDos) {
			try {
				MongoReparoJobDAO.getInstance().saveOrUpdate(reparoJobDo, null);	
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to copy job details of job: " + reparoJobDo.getJobId());
			}
		}
		
		long overallEnd = System.currentTimeMillis();
		LOG.INFO(this, "copyJobs overall cost: " + (overallEnd - overallStart) + " ms");
		return jobs;
	}

	public List<JobStatusDetails> searchJobs(String searchString, int skip, int limit, String jobName)
			throws JobException {
		List<JobStatusDetails> jobs = new ArrayList<JobStatusDetails>();
		if (!isLocalScheduler() || StringUtils.isBlank(searchString)) {
			return jobs;
		}

		List<ReparoJobDo> reparoJobDos = MongoReparoJobDAO.getInstance().searchJobs(searchString, skip, limit, jobName);
		for (ReparoJobDo reparoJobDo : reparoJobDos) {
			try {
				// Fill in status from job details
				JobId jobId = new JobId(reparoJobDo.getGroup(), reparoJobDo.getName(), reparoJobDo.getClusterName());

				JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
				jobStatusDetails.setDetailLevel(StatusDetailLevel.JOB_SUMMARY);
				JobUtils.populateStatus(jobStatusDetails, reparoJobDo.getJobdata());
				jobStatusDetails.setJobStateData(new JobStateData(reparoJobDo.getJobdata()));
				jobs.add(jobStatusDetails);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to load job details of job: " + reparoJobDo.getJobId());
			}
		}

		return jobs;
	}

	private JobStatusDetails makeJobStatusDetails(JobKey jobKey, JobDetail jobDetail, String clusterName) {
		if (StringUtils.isBlank(clusterName)) {
			clusterName = getClusterName();
		}
		JobId jobId = new JobId(jobKey, clusterName);
		JobStatusDetails jobStatusDetails = new JobStatusDetails(jobId);
		jobStatusDetails.setDetailLevel(StatusDetailLevel.JOB_SUMMARY);

		// Fill in status from job details
		JobUtils.populateStatus(jobStatusDetails, jobDetail);
		jobStatusDetails.setJobStateData(new JobStateData(jobDetail.getJobDataMap()));
		return jobStatusDetails;
	}

	private boolean applyFilter(JobStatusDetails jobStatusDetails, JobsListFilter filter) {
		if (filter.userName != null && !filter.userName.equals(jobStatusDetails.getOwner())) {
			return false;
		}

		if (filter.jobStatus != JobStatusEnum.UNKNOWN && jobStatusDetails.getStatus() != filter.jobStatus) {
			return false;
		}

		if (filter.jobName != null) {
			String jobName = JobUtil.getJobName(jobStatusDetails.getId().toString());
			if (jobName == null || !StringUtils.equalsIgnoreCase(jobName, filter.jobName)) {
				return false;
			}
		}
		if (filter.excludeJobName != null) {
			String jobName = JobUtil.getJobName(jobStatusDetails.getId().toString());
			if (jobName == null || StringUtils.equalsIgnoreCase(jobName, filter.excludeJobName)) {
				return false;
			}
		}

		if (filter.searchNames != null && filter.searchNames.length > 0) {
			if (jobStatusDetails.getJobStateData().getJsonInput() == null
					|| jobStatusDetails.getJobStateData().getJsonInput() instanceof net.sf.json.JSONNull) {
				return true;
			}

			JSONObject jobState = (JSONObject) jobStatusDetails.getJobStateData().getJsonInput();
			for (int i = 0; i < filter.searchNames.length; i++) {
				String name = filter.searchNames[i];
				Object value = jobState.get(name);
				if (filter.values != null && filter.values[i] != null && !filter.values[i].equals(value)) {
					return false;
				}
			}
		}
		return true;
	}

	public List<JobStatusDetails> fetchGroupsAndJobs(JobsListFilter filter) throws JobException {
		long overallStart = System.currentTimeMillis();

		List<JobStatusDetails> jobs = new ArrayList<JobStatusDetails>();

		try {
			for (String group : filterGroupsInRange(s_scheduler.getJobGroupNames(), filter.startDate, filter.endDate)) {

				GroupMatcher<JobKey> groupMatcher = GroupMatcher.groupEquals(group);
				Set<JobKey> keys = s_scheduler.getJobKeys(groupMatcher);

				if (keys == null) {
					continue;
				}

				for (JobKey key : keys) {
					JobStatusDetails jobStatusDetails = getJobStatus(new JobId(key, getClusterName()));

					if (applyFilter(jobStatusDetails, filter)) {
						jobs.add(jobStatusDetails);
					}
				}

			}
		} catch (SchedulerException e) {
			JobException je = new JobException("Error fetching groups & jobs", e);
			LOG.ERROR(this, e, je.getMessage());
			throw je;
		}
		long overallEnd = System.currentTimeMillis();
		LOG.INFO(this, "[NSE-8117] fetchGroupsAndJobs overall cost: " + (overallEnd - overallStart) + " ms");
		return jobs;
	}

	private List<String> filterGroupsInRange(List<String> groups, Date startDate, Date endDate) {

		final Date start = (startDate == null) ? parseWithGroupDateFormat(EPOC_DATE) : startDate;
		final Date end = (endDate == null) ? new Date() : endDate;

		return ImmutableList.copyOf(Iterables.filter(groups, new Predicate<String>() {
			@Override
			public boolean apply(String group) {
				long groupDateMillis = parseWithGroupDateFormat(group).getTime();
				return groupDateMillis >= start.getTime() && groupDateMillis <= end.getTime();
			}
		}));

	}

	private Date parseWithGroupDateFormat(String date) {
		try {
			return GROUP_DATE_FORMAT.parse(date);
		} catch (ParseException e) {
			RuntimeException re = new RuntimeException("Parsing date failed for " + date, e);
			LOG.ERROR(this, e, re.getMessage());
			throw re;
		}
	}

	private boolean isInMemoryScheduler() {
		return SchedulerType.IN_MEMORY_SCHEDULER == getSchedulerType();
	}

	private boolean isLocalScheduler() {
		return SchedulerType.LOCAL_SCHEDULER == getSchedulerType();
	}

	public static String triggerName(JobId jobId) {
		return JobUtils.TRIGGER_NAME_PREFIX + jobId.getName();
	}

	public static String cronJobTriggerName(JobId jobId) {
		return JobUtils.TRIGGER_NAME_PREFIX + jobId.toString();
	}

	public static JobId jobIdFromString(String jobId) {
		return JobId.createFromString(jobId);
	}

	public static class JobsListFilter {
		public String userName;
		public String jobName;
		public String jobAliasName;
		public String excludeJobName;
		public Date startDate;
		public Date maxStartDate;
		public Date endDate;
		public Date minEndDate;
		public StatusDetailLevel level = StatusDetailLevel.JOB_SUMMARY;

		public int skip;
		public int limit;
		public boolean postLimit = false;
		public JobStatusEnum jobStatus = JobStatusEnum.UNKNOWN;

		// If isCronJobsOnly is set to true, will ignore other search parameters
		public boolean searchCronJobsOnly = false;
		public boolean skipCacheJobData = false;
		public String[] searchNames;
		public Object[] values;
		public String order = null;

		public Class<? extends BaseJobInputDo> jsonInputClaz = null;

		public String clusterName;

		public boolean isSimpleList() {
			return (userName == null && jobName == null && excludeJobName == null && endDate == null
					&& startDate == null && (searchNames == null && values == null)
					&& jobStatus == JobStatusEnum.UNKNOWN && !searchCronJobsOnly);
		}

		public boolean isJobIdList() {
			return (userName == null && jobName == null && excludeJobName == null
					&& (searchNames != null && searchNames.length == 1 && "id".equals(searchNames[0]))
					&& (values != null && values.length == 1) && jobStatus == JobStatusEnum.UNKNOWN
					&& !searchCronJobsOnly);
		}

		public boolean isJobnameList() {
			return (userName == null && (jobName != null || excludeJobName != null) && endDate == null
					&& startDate == null && (searchNames == null && values == null)
					&& jobStatus == JobStatusEnum.UNKNOWN && !searchCronJobsOnly);
		}
	}

	public static enum StatusDetailLevel {
		JOB_SUMMARY, // JOB, only job basic information return from
						// com.ebay.cloud.reparo.db.mongo.BaseMongoJobDo
		JOB_DETAIL, // JOB, job detail info without tasks.
		FINE, // TASK
		ALL, // ALL
	}

	public Map<String, JobDataMap> getJobDataListFromCache(Set<String> jobNames,
			IMap<String, JobDataMap> jobDataCache) {
		if (jobNames == null || jobNames.isEmpty() || jobDataCache == null) {
			return null;
		}
		return CacheManager.getInstance().getAll(jobDataCache, jobNames);
	}

	private void addToTriggerMap(JobId jobId, TriggerKey triggerKey) {
		jobTriggerMap.put(jobId.toString(), triggerKey);
	}

	public Trigger getLatestJobTrigger(JobId jobId) {
		Trigger trigger = null;
		if (jobTriggerMap.containsKey(jobId.toString())) {
			try {
				TriggerKey triggerKey = jobTriggerMap.get(jobId.toString());
				trigger = s_scheduler.getTrigger(triggerKey);
			} catch (SchedulerException e) {
			}
		}
		return trigger;
	}

	public LocalSchedulerMonitoring getLocalSchedulerMonitoring() {
		return localSchedulerMonitoring;
	}

	public Long updateJobRunningThreadInfo(JobId jobId, Long threadId) {
		if (jobId == null || StringUtils.isBlank(jobId.toString()) || threadId == null) {
			return null;
		}
		return jobRunningThreadMap.put(jobId.toString(), threadId);
	}

	public Long removeJobRunningThreadInfo(JobId jobId) {
		if (jobId == null || StringUtils.isBlank(jobId.toString())) {
			return null;
		}
		return jobRunningThreadMap.remove(jobId.toString());
	}

	public Map<String, Long> getJobRunningThreadInfo() {
		return jobRunningThreadMap;
	}

	public Map<TriggerKey, Boolean> getJobTriggerVetoMap() {
		return jobTriggerVetoMap;
	}

	public String randomSelectOneReparoInstanceUri() {
		final List<String> activePeers = PeersManager.getInstance().getActivePeers();

		String host = null;
		List<String> potentialHosts = selectInstancesFromCluster(getClusterName());
		if (!potentialHosts.isEmpty()) {
			Collections.shuffle(potentialHosts);
			for (String potentialHost : potentialHosts) {
				if (!activePeers.contains(potentialHost)) {
					continue;
				}
				host = potentialHosts.get(0);
				break;
			}
		}

		if (StringUtils.isBlank(host)) {
			List<String> peers = new ArrayList<>();
			peers.addAll(activePeers);
			Collections.shuffle(peers);
			host = peers.get(0);
		}
		return "http://" + host + ":8080";
	}

	public void immediateFailoverJobs() throws SchedulerException {
		List<String> jobNames = JobsManager.getInstance().getImmediateFailoverJobNames();
		LOG.INFO(this, "Job with the following names should be failover immediately: " + JacksonUtil.toJSon(jobNames));
		List<String> jobIds = new ArrayList<>();

		// Map<String, Long> jobsInRunningMap =
		// SchedulerManager.getInstance().getJobRunningThreadInfo();
		//
		// for (String jobId : jobsInRunningMap.keySet()) {
		// String jobName =
		// StringUtils.substringBefore(JobId.createFromString(jobId).getName(),
		// ".");
		// if (jobNames.contains(jobName)) {
		// LOG.INFO(this, String.format("Job should be failover immediately:
		// %s", jobId));
		// jobIds.add(jobId);
		// }
		// }

		String clusterName = SchedulerManager.getClusterName();
		Set<JobKey> jobKeys = s_scheduler.getJobKeys(GroupMatcher.anyJobGroup());
		for (JobKey jobKey : jobKeys) {
			String jobName = StringUtils.substringBefore(jobKey.getName(), ".");
			if (jobNames.contains(jobName)) {
				JobId jobId = new JobId(jobKey, clusterName);

				LOG.INFO(this, String.format("Job should be failover immediately: %s", jobId));
				jobIds.add(jobId.toString());

				if (jobIds.size() > PaasContext.getIntProperty("Jobsched.v2.failover.immediate.max.count", 100)) {
					break;
				}
			}
		}

		if (!jobIds.isEmpty()) {
			String targetHost = null;
			if (PaasContext.isDev()) {
				targetHost = PaasContext.getFQDN();
			} else {
				String currentAZ = StringUtils
						.substringAfterLast(StringUtils.substringBeforeLast(PaasContext.getFQDN(), ".ebay.com"), ".");
				List<String> potentialHosts = selectInstancesFromCluster(clusterName);
				if (!potentialHosts.isEmpty()) {
					Collections.shuffle(potentialHosts);
					for (String potentialHost : potentialHosts) {
						if (StringUtils.equalsIgnoreCase(potentialHost, PaasContext.getFQDN())) {
							continue;
						}

						String az = StringUtils
								.substringAfterLast(StringUtils.substringBeforeLast(potentialHost, ".ebay.com"), ".");
						if (!StringUtils.equalsIgnoreCase(currentAZ, az)) {
							targetHost = potentialHost;
							LOG.INFO(this, String.format("Select target host from az %s for immediate failover: %s", az,
									potentialHost));
							break;
						}
					}
				}
			}
			JobMessageManager.instance().notifyImmediateFailoverJobs(jobIds, targetHost);
		}
	}

	public Boolean removeJobFromLocallIfDual(ReparoJobDo jobInRemote) {
		JobId jobId = JobId.createFromString(jobInRemote.getJobId());
		if (StringUtils.isNotBlank(jobInRemote.getRunsOnHost()) && !StringUtils
				.equalsIgnoreCase(MongoDaoManager.instance().getHostName(), jobInRemote.getRunsOnHost())) {
			LOG.WARN(this,
					String.format("Remove the job[%s] from local since this job already picked up by other host %s.",
							jobId.toString(), jobInRemote.getRunsOnHost()));
			// Delete job from local memory
			try {
				deleteJobFromLocal(jobId);
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to remove job from local memory: " + jobId.toString());
			}
			return false;
		}
		return true;
	}

}