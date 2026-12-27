package com.ebay.cloud.reparo.jobs;
import static com.ebay.cloud.reparo.workflow.WorkflowConstants.WORKFLOW_TARGET;

import java.io.BufferedReader;
import java.io.File;
import java.io.FilenameFilter;
import java.io.InputStreamReader;
import java.lang.reflect.Modifier;
import java.lang.reflect.Type;
import java.net.URLEncoder;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.Validate;
import org.apache.http.entity.StringEntity;
import org.reflections.Reflections;
import org.reflections.scanners.SubTypesScanner;
import org.reflections.util.ClasspathHelper;

import com.ebay.cloud.reparo.api.data.ConfigureTORJobData;
import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.api.data.ConfigureTORRequest;
import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.IndividualSwitchInfo;
import com.ebay.cloud.reparo.api.data.JobsResponse;
import com.ebay.cloud.reparo.api.data.JobsResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.Health;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.domainconfig.DomainConfigManager;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.IndexQueryUtil;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.adminstatus.AdminStatusJob;
import com.ebay.cloud.reparo.jobs.adminstatus.RackStatusJob;
import com.ebay.cloud.reparo.jobs.bmmaintenance.BMMaintenanceJob;
import com.ebay.cloud.reparo.jobs.bmmaintenance.FWOOBUpgradeBatchJob;
import com.ebay.cloud.reparo.jobs.bmmaintenance.FWOOBUpgradeJob;
import com.ebay.cloud.reparo.jobs.bootstrap.BootstrapJob;
import com.ebay.cloud.reparo.jobs.bootstrap.UnbootstrapJob;
import com.ebay.cloud.reparo.jobs.bootstrap.ValidateRackJob;
import com.ebay.cloud.reparo.jobs.burnin.BurninJob;
import com.ebay.cloud.reparo.jobs.cleanup.CleanupJob;
import com.ebay.cloud.reparo.jobs.createcompute.CreateComputeJob;
import com.ebay.cloud.reparo.jobs.createvendorrma.CreateVendorRMAJob;
import com.ebay.cloud.reparo.jobs.cronjobs.CronJob;
import com.ebay.cloud.reparo.jobs.cronjobs.WorkflowSharkJob;
import com.ebay.cloud.reparo.jobs.decommission.DecommissionAppJob;
import com.ebay.cloud.reparo.jobs.deletecompute.DeleteComputesRackJob;
import com.ebay.cloud.reparo.jobs.deletecompute.DeletecomputeJob;
import com.ebay.cloud.reparo.jobs.fixfd.FixFaultDomainJob;
import com.ebay.cloud.reparo.jobs.flask.SaltscriptJob;
import com.ebay.cloud.reparo.jobs.hardwarediagnostics.HardwareDiagnosticsJob;
import com.ebay.cloud.reparo.jobs.healthstatus.ChangeStatusJob;
import com.ebay.cloud.reparo.jobs.healthstatus.FixAssetJob;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthStatusJob;
import com.ebay.cloud.reparo.jobs.healthstatus.HealthyAssetJob;
import com.ebay.cloud.reparo.jobs.healthstatus.MarkRepairedJob;
import com.ebay.cloud.reparo.jobs.healthstatus.MarkTechRefreshJob;
import com.ebay.cloud.reparo.jobs.healthstatus.MarkTechRefreshToHealthyJob;
import com.ebay.cloud.reparo.jobs.heatmap.PowerReadingJob;
import com.ebay.cloud.reparo.jobs.hwvalidation.HWValidationJob;
import com.ebay.cloud.reparo.jobs.instanceoperation.InstanceOperationJob;
import com.ebay.cloud.reparo.jobs.lbms.LoadBalancerJob;
import com.ebay.cloud.reparo.jobs.maf.sharkactions.MAFMaintenanceJob;
import com.ebay.cloud.reparo.jobs.maf.sharkactions.MAFPostMaintenanceJob;
import com.ebay.cloud.reparo.jobs.maf.sharkactions.MAFPreMaintenanceJob;
import com.ebay.cloud.reparo.jobs.maf.sharkactions.MAFRackValidationJob;
import com.ebay.cloud.reparo.jobs.maf.sharkactions.MAFValidateWorkloadHealthJob;
import com.ebay.cloud.reparo.jobs.migrateasset.OffBoardJob;
import com.ebay.cloud.reparo.jobs.network.ConfigureTORsJob;
import com.ebay.cloud.reparo.jobs.nodelom.FixNodeLomJob;
import com.ebay.cloud.reparo.jobs.nodelom.FixNodeLomRecursiveJob;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchC3HypervisorJob;
import com.ebay.cloud.reparo.jobs.patchc3hypervisor.PatchingJob;
import com.ebay.cloud.reparo.jobs.powercycle.PowercycleJob;
import com.ebay.cloud.reparo.jobs.powercycle.PoweroffJob;
import com.ebay.cloud.reparo.jobs.powercycle.PoweronJob;
import com.ebay.cloud.reparo.jobs.pxe.BiosBootJob;
import com.ebay.cloud.reparo.jobs.pxe.PXEBootJob;
import com.ebay.cloud.reparo.jobs.pxe.PXEBootRackJob;
import com.ebay.cloud.reparo.jobs.pxe.PXERebootJob;
import com.ebay.cloud.reparo.jobs.pxe.PXEResetJob;
import com.ebay.cloud.reparo.jobs.reboot.RebootTessVMJob;
import com.ebay.cloud.reparo.jobs.reboot.RebootVMJob;
import com.ebay.cloud.reparo.jobs.register.RegisterAssetJob;
import com.ebay.cloud.reparo.jobs.register.UpdateAssetJob;
import com.ebay.cloud.reparo.jobs.reimage.ReimageServerJob;
import com.ebay.cloud.reparo.jobs.reset.ResetAssetJob;
import com.ebay.cloud.reparo.jobs.reset.ResetVMJob;
import com.ebay.cloud.reparo.jobs.restartserver.RestartKVMJob;
import com.ebay.cloud.reparo.jobs.restartserver.RestartServerJob;
import com.ebay.cloud.reparo.jobs.restartservice.RestartServiceJob;
import com.ebay.cloud.reparo.jobs.sunset.SunsetJob;
import com.ebay.cloud.reparo.jobs.test.PressureTestJob;
import com.ebay.cloud.reparo.jobs.testvm.TestVMJob;
import com.ebay.cloud.reparo.jobs.tickets.TicketsJob;
import com.ebay.cloud.reparo.jobs.warmcache.health.WarmCacheAssetHealthJob;
import com.ebay.cloud.reparo.lcm.LCMState;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.scheduler.ImmediateFailoverJob;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobMessageManager;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.JobUtils;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.SchedulerType;
import com.ebay.cloud.reparo.scheduler.Translator;
import com.ebay.cloud.reparo.snow.SnowClient;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.switchconfig.TORConfigPayloadUtils;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.Logger;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.WorkFlowJob;
import com.ebay.cloud.reparo.workflow.WorkflowConstants;
import com.ebay.cloud.reparo.workflow.entity.MapEntity;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.ebay.cloud.v1.common.types.ExecutionStatus;
import com.ebay.cloud.v1.common.types.JobStatus;
import com.ebay.cloud.v1.common.types.StatusUpdate;
import com.ebay.kernel.initialization.BaseInitializable;
import com.ebay.kernel.initialization.Initializable;
import com.ebay.kernel.initialization.InitializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class JobsManager
{
	private static final String HADOOP_ROBOT_USER = "_hadoop_robot";
	private static final int HADOOP_ROBOT_FAJ_COOLDOWN_DAYS = 3;

	private static Initializable s_initializable = null;
	private static JobsManager s_instance = null;

	// public enum StatusLevel { JOB, TASK, ALL }

	private boolean m_pause = false;
	private volatile Map<String, Entity> m_jobmap = null;
	private volatile Map<String, Class<? extends SchedulerJob>> m_jobClassMap = null;
	private SchedulerManager m_scheduler = null;
	private Translator m_translator = null;
	private JobsCronManager m_jobsCronManager = null;

	public static final boolean IN_MEMORY_SCHEDULER = "IN_MEMORY_SCHEDULER".equals(PaasContext.getProperty("Jobsched.scheduler_type"));
	public static final boolean LOCAL_SCHEDULER = "LOCAL_SCHEDULER".equals(PaasContext.getProperty("Jobsched.scheduler_type"));

	private static final class Timers
	{
		public static final RollingTimer
		JOBS = RollingTimer.getTimer("Jobs.ListJobs",
				"List jobs query");

		public static final RollingTimer PRUNING = RollingTimer.getTimer(
				"Jobs.PruneJobs",
				"Pruning qrtz db for old jobs"
				);
	}

	public static JobsManager getInstance() {
		if (s_instance == null) {
			getInitializable();
		}
		if (s_instance == null) {
			LOG.FATAL(JobsManager.class, Thread.currentThread().getStackTrace(),
					"Jobs Manager not initialized!");
		}
		return s_instance;
	}

	public JobsCronManager getCronManager() {
		return m_jobsCronManager;
	}

	// Used with unit tests only!
	public static void setInstance(JobsManager jobsManager) {
		s_instance = jobsManager;
	}

	public static synchronized Initializable getInitializable() {
		if (s_initializable == null) {
			s_initializable = new BaseInitializable() {
				protected void initialize(final InitializationContext context) {
					if ("dev".equals(PaasContext.getEnvironment()) && !(IN_MEMORY_SCHEDULER
							|| LOCAL_SCHEDULER
							|| !PaasContext.getBooleanProperty("Jobsched.enable", true))) {
						try {
							// Force shutdown scheduler so no jobs run
							LOG.ERROR(JobsManager.class, "DEV mode systems can only be enabled using IN_MEMORY scheduler, failed initializing Jobs Manager.");
							SchedulerManager.shutdown();							
						} catch (Exception se) {
							//ignore
						}
						//throw new RuntimeException("DEV mode systems can only be enabled in using IN_MEMORY scheduler.");
					}

					try {
						s_instance = new JobsManager();
					} catch (Exception e) {
						try {
							// Force shutdown scheduler so no jobs run
							LOG.ERROR(JobsManager.class, e, "Failure initializing Jobs Manager.");
							SchedulerManager.shutdown();
						} catch (Exception se) {
							//ignore
						}
						throw new RuntimeException("Failure initializing Jobs Manager", e);
					}
				}
				protected void shutdown(final InitializationContext context) {
					s_initializable = null;
				}
			};
			return s_initializable;
		}
		return s_initializable;
	}

	/**
	 * Construct a Jobs Manager.
	 */
	public JobsManager() throws Exception {
		// Create the Jobs Cron Manager for handling cron tasks.
		m_jobsCronManager = new JobsCronManager(this);
		m_scheduler = SchedulerManager.getInstance();
		m_translator = SchedulerManager.getTranslator();
		if (m_scheduler == null) {
			throw new RuntimeException("Can't initialize Jobs Manager, scheduler manager not initialized.");
		}
		LOG.INFO(this, "Initialized successfully.");
	}

	public void startScheduler() throws Exception {
		if (!m_scheduler.start() &&
				PaasContext.getBooleanProperty("Jobsched.enable", true)) {
			throw new RuntimeException("Can't initialize Jobs Manager, scheduler manager startup failed.");
		} else if (!PaasContext.getBooleanProperty("Jobsched.enable", true)) {
			LOG.ERROR(this, "Job scheduler intentionally disabled: Jobsched.enable = false");
		}
	}

	public synchronized boolean isPaused() {
		return m_pause;
	}
	public synchronized void setPaused(boolean pause, String user) {
		LOG.INFO(this, "JobsManager " + (pause ? "Paused" : "Unpaused") + " by " + user);
		m_pause = pause;
	}

	public boolean isHealthy(PaasResponse r) {
		if (!PaasContext.isJobsHealthy() || isPaused()) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(PaasContext.getProperty("ctx.outage." + Health.OUTAGE_JOBS));
			return false;
		}

		return true;
	}

	public SchedulerManager getScheduler() {
		return m_scheduler;
	}
	
	public JobsResult jobs(final String id, final SchedulerManager.StatusDetailLevel statusLevel, final Date startDate, final Date endDate,
			Integer skip, Integer limit, final String createdBy, final String jobtype, final String jobname,
			final String excludejobname, Boolean noOrder) throws Exception {
		return jobs(id, statusLevel, startDate, endDate, skip, limit, createdBy, jobtype, jobname, excludejobname, null, null, false, noOrder);
	}

	public JobsResult jobs(final String id, final SchedulerManager.StatusDetailLevel statusLevel, final Date startDate, final Date endDate,
						   Integer skip, Integer limit, final String createdBy, final String jobtype, final String jobname,
						   final String excludejobname, final String clusterName, Integer longRunningInMinutes, Boolean searchFromHistorySite, Boolean noOrder) throws Exception{

		return jobs(id, statusLevel, startDate, endDate, null, skip, limit, createdBy, jobtype, jobname, null, excludejobname, null, null, searchFromHistorySite, noOrder);
	}

	public JobsResult jobs(final String id, final SchedulerManager.StatusDetailLevel statusLevel, final Date startDate, final Date endDate,final Date minEndDate,
			Integer skip, Integer limit, final String createdBy, final String jobtype, final String jobname, String jobAliasName,
			final String excludejobname, final String clusterName, Integer longRunningInMinutes, Boolean searchFromHistorySite, Boolean noOrder) throws Exception {
		RollingTimer rt = Timers.JOBS.copy();
		try {
			rt.start();
			if (searchFromHistorySite != null && searchFromHistorySite) {
				final String historyReparoUrl = PaasContext.getProperty("reparo.history.uri",
						"http://history.reparo.pp.vip.ebay.com") + "/reparo/jobs";
				final JSONObject requestEntity = new JSONObject();
				if (StringUtils.isNotBlank(id)) {
					requestEntity.put("id", id);
				}
				if (statusLevel != null) {
					requestEntity.put("statusLevel", statusLevel.name().contains("JOB") ? "JOB" : statusLevel.name());
				}
				DateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
				if (startDate != null) {
					requestEntity.put("startDate", df.format(startDate));
				}
				if (endDate != null) {
					requestEntity.put("endDate", df.format(endDate));
				}
				if (skip != null && skip >= 0) {
					requestEntity.put("skip", skip);
				}
				if (limit != null && limit > 0) {
					Integer maxLimit = PaasContext.getIntProperty("reparo.history.jobs.listing.max.limit", 200);
					if (limit > maxLimit) {
						limit = maxLimit;
					}
					requestEntity.put("limit", limit);
				}
				if (StringUtils.isNotBlank(createdBy)) {
					requestEntity.put("createdBy", createdBy);
				}
				if (StringUtils.isNotBlank(jobname)) {
					requestEntity.put("jobname", jobname);
				}
				if (StringUtils.isNotBlank(excludejobname)) {
					requestEntity.put("excludejobname", excludejobname);
				}

				LOG.INFO(this, "Retrieve jobs from history site using filter: " + requestEntity.toString());
				final StringEntity strEntity = new StringEntity(requestEntity.toString(), "UTF-8");
				strEntity.setContentType("application/json");
				String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
				String resp = NetworkUtil.perform(historyReparoUrl, strEntity, NetworkUtil.OpType.POST,
						null, null, null, null, tfToken, null,
						NetworkUtil.POST_TIMEOUT, true);
				JobsResult jobsResult = JacksonUtil.readValue(resp, JobsResult.class);
				if (jobsResult != null) {
					return jobsResult;
				} else {
					throw new Exception(
							"Failed to retrieve jobs from history site using filter: " + requestEntity.toString());
				}
			}

			// Build the Job search filter
			final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
			filter.startDate = startDate;
			filter.endDate = endDate;
			filter.minEndDate = minEndDate;
			filter.level = statusLevel; // translateStatusLevel(statusLevel);
			filter.jobName = jobname;
			filter.jobAliasName = jobAliasName;
			filter.excludeJobName = excludejobname;
			filter.clusterName = clusterName;
			if(noOrder!=null && noOrder) {
				filter.order = "!order";
			}
			
			if ("cron".equalsIgnoreCase(jobtype)) {
				filter.searchCronJobsOnly = true;
			} else if ("scheduled".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.SUBMITTED;
			} else if ("running".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.EXECUTING;
			} else if ("paused".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.PAUSED;
			} else if ("cancelled".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.CANCELLED;
			} else if ("cancel-in-progress".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.CANCEL_IN_PROGRESS;
			} else if ("completed".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.COMPLETED;
			} else if ("failed".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.ERROR;
			} else if ("long-running".equalsIgnoreCase(jobtype)) {
				filter.jobStatus = JobStatusEnum.EXECUTING;
				if (longRunningInMinutes == null || longRunningInMinutes >= 0) {
					longRunningInMinutes = PaasContext.getIntProperty("jobs.search.long.running.min.time.minutes", -30);
				}
				Calendar cal = Calendar.getInstance();
				cal.add(Calendar.MINUTE, longRunningInMinutes);
				filter.maxStartDate = cal.getTime();
			}

//			if (filter.jobStatus != JobStatusEnum.UNKNOWN) {
//				if (filter.startDate == null) {
//					Calendar cal = Calendar.getInstance();
//					cal.add(Calendar.DATE, PaasContext.getIntProperty("jobs.search.lookback.days", -7));
//					filter.startDate = cal.getTime();
//				}
//			}

			if (!IN_MEMORY_SCHEDULER) {
				filter.skip = skip;
				filter.limit = limit;
			}

			if (!StringUtils.isBlank(id)) {
				filter.searchNames = new String[] { JobConstants.ID };
				filter.values = new Object[] { id };
			}

			if (!StringUtils.isBlank(createdBy)) {
				filter.userName = createdBy;
			}

			int totalNum = 0;
			List<JobStatusDetails> jobDetails = m_scheduler.listJobs(filter);
			if (jobDetails != null) {
				totalNum = jobDetails.size();
			}

			/*if (!IN_MEMORY_SCHEDULER && !StringUtils.isBlank(id) && (skip != 0 || limit != 0)) {
				filter.skip = 0;
				filter.limit = 0;
				//FIX THIS sambar - quarts 2.1 functionality available for total jobs count?
						// totalNum = m_scheduler.listJobsTotalCount(filter);
				totalNum = 0;
			}*/

			List<JobStatus> jobStatusList = new ArrayList<JobStatus>();
			if (jobDetails != null) {
				for (JobStatusDetails jobDetail : jobDetails) {
					jobStatusList.add(m_translator.getStatus(jobDetail));
				}
			}
			if(SchedulerManager.getSchedulerType() != SchedulerType.LOCAL_SCHEDULER) {
				Collections.sort(jobStatusList, new JobComparator.JobStatusComparator());
			}
			return new JobsResult(jobStatusList, totalNum);
		} finally {
			rt.stop();
		}
	}

	public JobsResult searchJobs(final String jobsearch, int skip, int limit, String jobName) throws Exception {
		if (StringUtils.isBlank(jobsearch) || IN_MEMORY_SCHEDULER) {
			return new JobsResult((JobStatus) null);
		}

		RollingTimer rt = Timers.JOBS.copy();
		try {
			rt.start();

			int totalNum = 0;
			List<JobStatusDetails> jobDetails = m_scheduler.searchJobs(jobsearch, skip, limit, jobName);
			if (jobDetails != null) {
				totalNum = jobDetails.size();
			}

			List<JobStatus> jobStatusList = new ArrayList<JobStatus>();
			if (jobDetails != null) {
				for (JobStatusDetails jobDetail : jobDetails) {
					jobStatusList.add(m_translator.getStatus(jobDetail));
				}
			}

			// Collections.sort(jobStatusList, new
			// JobComparator.JobStatusComparator());
			// if (jobStatusList.size() > limit) {
			// jobStatusList = jobStatusList.subList(0, limit);
			// }
			return new JobsResult(jobStatusList, totalNum);
		} finally {
			rt.stop();
		}
	}

	public int pruneJobs() throws Exception {
		Integer result = 0;
		RollingTimer rt = Timers.PRUNING.copy();
		try {
			rt.start();

			int daysToKeep = PaasContext.getIntProperty("job.prune.maxDays", 50);

			List<String> jobIds = jobsToPrune(daysToKeep);

			result = SchedulerManager.getInstance().deleteJobPermanently(jobIds);
		} finally {
			rt.stop();
		}

		LOG.INFO(this, "Job pruning completed, " + result + " jobs pruned");
		return result;
	}

	public List<String> jobsToPrune(Integer daysToKeep) throws JobException {
		if (daysToKeep == null || daysToKeep <= 50) {
			daysToKeep = 50;
		}
		List<String> jobIds = new ArrayList<>();

		if (IN_MEMORY_SCHEDULER || !PaasContext.getBooleanProperty("Jobsched.enable", true)) {
			LOG.INFO(this, "In memory scheduler or scheduler disabled. Pruning skipped");
			return jobIds;
		}

		if (!PaasContext.getBooleanProperty("job.prune.enable", false)) {
			LOG.INFO(this, "Job pruning is not enabled, pruning skipped.");
			return jobIds;
		}

		LOG.INFO(this, "Collecting Jobs data needs Prune to " + daysToKeep + " days");

		long daysToKeepInMillis = (long) daysToKeep * 24 * 60 * 60 * 1000;
		long endTimeThreshold = System.currentTimeMillis() - daysToKeepInMillis;

		SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
		filter.limit = PaasContext.getIntProperty("job.prune.limit", 999);
		Calendar calendar = new GregorianCalendar();
		calendar.add(Calendar.DATE, -daysToKeep);
		filter.maxStartDate = calendar.getTime();

		List<JobStatusDetails> jobs = m_scheduler.listJobs(filter);
		if (jobs != null) {
			LOG.INFO(this, "Found " + jobs.size() + " jobs to test for pruning.");
			for (JobStatusDetails job : jobs) {
				if (!prunableJobStatus(job)) {
					// Pruning skipped, not a prunable status
					continue;
				}

				if (job.getStartTime() == null) {
					LOG.DEBUG(this, "Pruning skipped, no start time found for Job:" + job.getId() + " Status:"
							+ job.getStatus());
					continue;
				} else if (job.getStartTime().getTime() > endTimeThreshold) {
					// Pruning skipped, start time not within threshold
					continue;
				}

				// Skip Shark Job
				if (PaasContext.getBooleanProperty("job.prune.skip.cron.jobs", false) && isCronJob(job.getId())) {
					LOG.INFO(this, "Pruning skipped of Cron for Job:" + job.getId() + " Status:" + job.getStatus());
					continue;
				}

				LOG.INFO(this, "Job needs prune:" + job.getId() + " Status:" + job.getStatus() + " End time:"
						+ job.getEndTime());

				jobIds.add(job.getId().toString());
			}
			LOG.INFO(this, "Found " + jobIds.size() + " jobs to prune this time.");
		}

		return jobIds;
	}

	private boolean prunableJobStatus(JobStatusDetails job) {
		JobStatusEnum status = job.getStatus();

		return status == JobStatusEnum.COMPLETED ||
				status == JobStatusEnum.ERROR ||
				status == JobStatusEnum.CANCELLED ||
				status == JobStatusEnum.UNKNOWN ||
				status == JobStatusEnum.WARNING;

	}

	public JobStatusDetails getJobDetails(final JobId jobId,
			SchedulerManager.StatusDetailLevel level) throws Exception {
		if (jobId != null) {
			return m_scheduler.getJobStatus(jobId, level);
		}
		return null;
	}

	public JobStatus getJobStatus(final JobStatusDetails jobDetails) 
			throws Exception {
		if (jobDetails != null) {
			return m_translator.getStatus(jobDetails);
		}
		return null;
	}

	public JobStatus details(final String jobid, final SchedulerManager.StatusDetailLevel statusLevel,
			Boolean loadFromHistorySite) throws Exception {
		if (loadFromHistorySite) {
			String level = statusLevel.name().contains("JOB") ? "JOB" : statusLevel.name();
			final String url = PaasContext.getProperty("reparo.history.uri", "http://history.reparo.pp.vip.ebay.com")
					+ "/reparo/jobs/details/" + URLEncoder.encode(jobid, "UTF-8") + "/json?statusLevel=" + level;
			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			String resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
					tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);
			JobStatus jobStatus = JacksonUtil.readValue(resp, JobStatus.class);
			if (jobStatus != null) {
				return jobStatus;
			} // else fall back to current site
		}
		final JobStatusDetails jobDetails = getJobDetails(m_scheduler.jobIdFromString(jobid), statusLevel);
		return getJobStatus(jobDetails);
	}

	public JobStatus details(final String id, final SchedulerManager.StatusDetailLevel statusLevel,
			int skip, int limit) throws Exception {

		final JobId jobId = m_scheduler.jobIdFromString(id);
		final JobStatusDetails jobDetails = getJobDetails(jobId, statusLevel);
		JobStatus jobStatus = getJobStatus(jobDetails);
		if (jobStatus == null) {
			return null;
		}

		// Add skip/limit support by trimming the task list
		// We must operate on the same List held by jobStatus so this isn't
		// terrifically efficient.
		List<StatusUpdate> updates = jobStatus.getStatusUpdate();
		int loop = skip;
		while (loop > 0 && updates.size() > 0) {
			updates.remove(0);
			loop--;
		}

		// Remove from tail until
		if (limit > 0) {
			while (updates.size() > limit) {
				updates.remove(updates.size() - 1);
			}
		}

		return jobStatus;
	}

	public JSONObject initInput(final PaasResponse r, final String id, 
			final String type, final String parent, String label, 
			final String targets, String cos, boolean autoPause, 
			final String emailNotify) {

		final JSONObject input = new JSONObject();
		input.put(JobConstants.ID, id);
		input.put(JobConstants.TYPE, type);
		input.put(JobConstants.PARENT, parent);
		input.put(JobConstants.NAME, StringUtils.isBlank(label) ? id : label);
		input.put(JobConstants.CLASS_OF_SERVICE, StringUtils.isBlank(cos) ? "unknown" : cos);
		input.put(JobConstants.AUTO_PAUSE, autoPause);
		input.put(JobConstants.SECURITY_USER_ID, r.getUser());
		if (!StringUtils.isBlank(targets) &&
				!"*".equals(targets) &&
				!"all".equalsIgnoreCase(targets)) {
			input.put(JobConstants.TARGETS, targets);
		}
		if (!StringUtils.isBlank(emailNotify)) {
			input.put(JobConstants.EMAIL_NOTIFY, emailNotify);
		}
		try {
			if (SddzDualWriteContext.isEnabled()) {
				input.put(JobConstants.SDDZ_DUALWRITE, true);
			}
		} catch (Exception ignore) {
		}

		return input;
	}

	public void resetAsset(PaasResponse r, final String assetid, final String rackid,
			String assetTag, final String emailnotify, final String cos, final String computeip,
			final String mac, final String manufacturer, final String bmc_ipaddress, 
			final String serialnum, final String reservedResourceName, final String accountLabel, 
			final String accountOdbid, final String sku) throws Exception {
		JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, emailnotify);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.COMPUTE_IP, computeip);
		input.put(JobConstants.ASSET_TAG, assetTag);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.RESERVED_RESOURCE, reservedResourceName);
		input.put(JobConstants.ACCOUNT_LABEL, accountLabel);
		input.put(JobConstants.ACCOUNT_ODB_ID, accountOdbid);
		input.put(JobConstants.ENABLE, true);
		input.put(JobConstants.HEALTH, "");
		input.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
		if (!StringUtils.isBlank(sku)) {
			input.put(JobConstants.SKU, sku);
		}
		LOG.INFO(this, String.format("Reset asset User: {%s} Asset: {%s} Targets: {%s}", 
				r.getUser(), assetid, assetid));

		JobId jobId = m_scheduler.scheduleJob(ResetAssetJob.class, input, 
				r.getUser(), assetid, null);

		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("ResetAsset", jobId.toString(), r.getUser(), "Reset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Reset asset job scheduled.");
		r.setId(jobId.toString());
	}

	public void unbootstrap(final PaasResponse r, final String rackid, final String assetid, boolean openticket, 
			String disposition, boolean scrub, final String decomdesc) throws Exception {
		JSONObject input = null;
		if (StringUtils.isBlank(assetid)) {
			input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
					rackid, rackid, null, false, null); 
			input.put(JobConstants.EXPAND_TARGETS, true);
			input.put(JobConstants.OPEN_TICKET, openticket);
			input.put(JobConstants.DISPOSITION, disposition);
			input.put(JobConstants.SCRUB, scrub);
			input.put(JobConstants.REMOVE_FAULT_DOMAIN, true);
			if (!JobUtil.acquireLock(r, rackid, false, true)) {
				return;
			}
			LOG.INFO(this, String.format("Unbootstrap Rack {User %s} {ID %s} {OpenTicket %s}",
					r.getUser(), rackid, Boolean.toString(openticket)));
		} else {
			input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
					assetid, assetid, null, false, null); 
			input.put(JobConstants.EXPAND_TARGETS, true);
			input.put(JobConstants.OPEN_TICKET, false);
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			}
			LOG.INFO(this, String.format("Unbootstrap Asset {User %s} {ID %s}",
					r.getUser(), assetid));
		}
		if (!StringUtils.isBlank(decomdesc)) {
			input.put(JobConstants.COMMENT, decomdesc);
		}

		JobId jobId = null;
		if (StringUtils.isBlank(assetid)) {
			jobId = m_scheduler.scheduleJob(UnbootstrapJob.class, input,
					r.getUser(), rackid, null);
		} else {
			jobId = m_scheduler.scheduleJob(UnbootstrapJob.class, input,
					r.getUser(), assetid, null);
		}
		if (StringUtils.isBlank(assetid)) {
			JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		} else {
			JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		}
		LOG.AUDIT("Unbootstrap", jobId.toString(), r.getUser(), "Unbootstrap initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Unbootstrap job scheduled.");
		r.setId(jobId.toString());
	}

	public void bootstrap(final PaasResponse r, final String rackid, 
			final String ticketid, final String profile, 
			final String reservedResource, final String resourceCapability,
			final String bootstrapPassCriteria, boolean skipCreateCompute, 
			boolean validateRack, boolean skipLock, boolean emulateFailure) throws Exception {

		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		input.put(JobConstants.EXPAND_TARGETS, true);

		//Tara: Acquire lock only if it is not coming from Trace.
		if(!skipLock && !PaasContext.getProperty("trace.auto.user", "trace_auto_user").equalsIgnoreCase(r.getUser())) {
			if(!JobUtil.acquireLock(r, rackid, false, true)) {
				//r.getStatus().setErrorMessage("Failed locking resource: "+rackid);
				//r.getStatus().setMessage("Failed locking resource: "+rackid);
				String errMessage = "Failed locking resource: "+rackid+" "+r.getStatus().getMessage();
				r.getStatus().setErrorMessage(errMessage);
				r.getStatus().setMessage(errMessage);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.setId("None");
				return;
			}
		}

		boolean ironicAutoRegistration = PaasContext.getBooleanProperty("ironic.auto.registration.enable", false);
		boolean moveToIronic = false;
		if(ironicAutoRegistration){
			//ironic auto registration start with rno rack first, should enable when new flow works without any abnormal
			List<String> autoIronicRegions = PaasContext.getListByComma("ironic.auto.registration.regions");
			String currentRegion = rackid.substring(0,3);
			if(autoIronicRegions.contains(currentRegion)){
				if(StringUtils.equalsIgnoreCase(reservedResource, "RR-OpenStratus")){
					moveToIronic = true;
				}
			}
		}
		LOG.INFO(this, String.format("Bootstrap rack {User %s} {ID %s}", 
				r.getUser(), rackid));
		if (!StringUtils.isBlank(ticketid)) {
			input.put(JobConstants.TICKET_ID, ticketid);
		}
		if (!StringUtils.isBlank(profile)) {
			input.put(JobConstants.PROFILE, profile);
		}
		if (!StringUtils.isBlank(reservedResource)) {
			input.put(JobConstants.RESERVED_RESOURCE, reservedResource);
		}
		if (!StringUtils.isBlank(resourceCapability)) {
			input.put(JobConstants.RESOURCE_CAPABILITY, resourceCapability);
		}
		if (!StringUtils.isBlank(bootstrapPassCriteria)) {
			input.put(JobConstants.BOOTSTRAP_PASS_CRITERIA, bootstrapPassCriteria);
		}
		if (skipCreateCompute) {
			input.put(JobConstants.SKIP_CREATE_COMPUTE, skipCreateCompute); 
		}
		if (validateRack) {
			input.put(JobConstants.VALIDATE_RACK, validateRack);
		}
		
		if(emulateFailure){
			input.put(StateConstants.EMULATE_FAILURE, emulateFailure);
		}
		input.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
		input.put(JobConstants.MOVE_TO_IRONIC, moveToIronic);
		
		
		JobId jobId = m_scheduler.scheduleJob(BootstrapJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Bootstrap", jobId.toString(), r.getUser(), "Bootstrap initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Bootstrap job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void registerAssetChildJob(final PaasResponse r, final String rackid, final String assetid, final String reservedResource, 
			final String resourceCapability, final String payload, final boolean movetoironic, String targetHealthStatus, boolean runBurnin, 
			boolean runHWValidation, boolean runFWUpgrade, boolean fromspc,boolean pxe) throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null); 
		input.put(JobConstants.EXPAND_TARGETS, true);
		if (!StringUtils.isBlank(reservedResource)) {
			input.put(JobConstants.RESERVED_RESOURCE, reservedResource);
		}
		if (!StringUtils.isBlank(resourceCapability)) {
			input.put(JobConstants.RESOURCE_CAPABILITY, resourceCapability);
		}
		if (StringUtils.isNotEmpty(payload)) {
			input.put(JobConstants.PAYLOAD, payload);
		}
		input.put(JobConstants.REGISTER_SPC, fromspc);
		if (movetoironic) {
			input.put(JobConstants.MOVE_TO_IRONIC, movetoironic);
		}
		if (StringUtils.isNotBlank(targetHealthStatus)) {
			input.put(JobConstants.TARGET_HEALTH_STATUS, targetHealthStatus);
		}
		input.put(JobConstants.RUN_BURNIN, runBurnin);
		input.put(JobConstants.RUN_HWVALIDATION, runHWValidation);
		input.put(JobConstants.RUN_FWUPGRADE, runFWUpgrade);
		input.put(JobConstants.PXE_WHEN_REGISTRATION, pxe);

		LOG.INFO(this, String.format("Register Asset {User %s} {ID %s}", r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(RegisterAssetJob.class, input, r.getUser(), assetid, null);
		LOG.AUDIT("RegisterAsset", jobId.toString(), r.getUser(), "RegisterAsset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("RegisterAsset job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void registerAsset(final PaasResponse r, final String rackid, 
			final String assetid, final String reservedResource, 
			final String resourceCapability, final String payload, final boolean movetoironic, String targetHealthStatus, boolean runBurnin, boolean runHWValidation, boolean runFWUpgrade, boolean fromspc,boolean pxe)
					throws Exception {
		JSONObject input = null;

		input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null); 
		input.put(JobConstants.EXPAND_TARGETS, true);
		if (!StringUtils.isBlank(reservedResource)) {
			input.put(JobConstants.RESERVED_RESOURCE, reservedResource);
		}
		if (!StringUtils.isBlank(resourceCapability)) {
			input.put(JobConstants.RESOURCE_CAPABILITY, resourceCapability);
		}
		
		if (StringUtils.isNotEmpty(payload)) {
			JobStatusDetails jobStatusDetails = JobUtil.getRunningJob(assetid);
			if(null != jobStatusDetails){
				String currentRunningJob = jobStatusDetails.getId().getName();
				LOG.INFO(this, "current running job : "+currentRunningJob);
				if(!StringUtils.containsIgnoreCase(currentRunningJob, "FixAssetJob") && !StringUtils.containsIgnoreCase(currentRunningJob, "HealthyAssetJob") && !StringUtils.containsIgnoreCase(currentRunningJob, "PXEBootJob")){
					if (!JobUtil.acquireLock(r, assetid, false, true)) {
						return;
					}
				}
			}else{
				if (!JobUtil.acquireLock(r, assetid, false, true)) {
					return;
				}
			}
			input.put(JobConstants.PAYLOAD, payload);
		} else {
			// Only acquire a lock if there is no payload passed in. 
			// If there is a payload, this a payload, this is a PXE boot
			// (and quite likely "ours" which already has the lock.
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				r.setId(null);
				return;
			}
		}
		input.put(JobConstants.REGISTER_SPC, fromspc);
		if (movetoironic) {
			input.put(JobConstants.MOVE_TO_IRONIC, movetoironic);
		}
		if (StringUtils.isNotBlank(targetHealthStatus)) {
			input.put(JobConstants.TARGET_HEALTH_STATUS, targetHealthStatus);
		}
		input.put(JobConstants.RUN_BURNIN, runBurnin);
		input.put(JobConstants.RUN_HWVALIDATION, runHWValidation);
		input.put(JobConstants.RUN_FWUPGRADE, runFWUpgrade);
		input.put(JobConstants.PXE_WHEN_REGISTRATION, pxe);
		
		LOG.INFO(this, String.format("Register Asset {User %s} {ID %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(RegisterAssetJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RegisterAsset", jobId.toString(), r.getUser(), "RegisterAsset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("RegisterAsset job scheduled.");
		r.setId(jobId.toString());
	}
	
	
	public void updateAsset(final PaasResponse r, final String rackid, 
			final String assetid, final String reservedResource, 
			final String resourceCapability, final String payload, final boolean movetoironic, String targetHealthStatus, boolean runBurnin, boolean runHWValidation, boolean runFWUpgrade, boolean fromspc,boolean pxe)
					throws Exception {
		JSONObject input = null;

		input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null); 
		input.put(JobConstants.EXPAND_TARGETS, true);
		if (!StringUtils.isBlank(reservedResource)) {
			input.put(JobConstants.RESERVED_RESOURCE, reservedResource);
		}
		if (!StringUtils.isBlank(resourceCapability)) {
			input.put(JobConstants.RESOURCE_CAPABILITY, resourceCapability);
		}
		
		if (StringUtils.isNotEmpty(payload)) {
			JobStatusDetails jobStatusDetails = JobUtil.getRunningJob(assetid);
			if(null != jobStatusDetails){
				String currentRunningJob = jobStatusDetails.getId().getName();
				LOG.INFO(this, "update asset current running job : "+currentRunningJob);
				//if(!StringUtils.containsIgnoreCase(currentRunningJob, "FixAssetJob") && !StringUtils.containsIgnoreCase(currentRunningJob, "HealthyAssetJob") && !StringUtils.containsIgnoreCase(currentRunningJob, "PXEBootJob")){
					if (!JobUtil.acquireLock(r, assetid, false, true)) {
						return;
					}
				//}
			}else{
				if (!JobUtil.acquireLock(r, assetid, false, true)) {
					return;
				}
			}
			input.put(JobConstants.PAYLOAD, payload);
		} else {
			// Only acquire a lock if there is no payload passed in. 
			// If there is a payload, this a payload, this is a PXE boot
			// (and quite likely "ours" which already has the lock.
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				r.setId(null);
				return;
			}
		}
		input.put(JobConstants.REGISTER_SPC, fromspc);
		if (movetoironic) {
			input.put(JobConstants.MOVE_TO_IRONIC, movetoironic);
		}
		if (StringUtils.isNotBlank(targetHealthStatus)) {
			input.put(JobConstants.TARGET_HEALTH_STATUS, targetHealthStatus);
		}
		input.put(JobConstants.RUN_BURNIN, runBurnin);
		input.put(JobConstants.RUN_HWVALIDATION, runHWValidation);
		input.put(JobConstants.RUN_FWUPGRADE, runFWUpgrade);
		input.put(JobConstants.PXE_WHEN_REGISTRATION, pxe);
		
		LOG.INFO(this, String.format("Update Asset {User %s} {ID %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(UpdateAssetJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("UpdateAsset", jobId.toString(), r.getUser(), "UpdateAsset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("UpdateAsset job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void registerAsset(final PaasResponse r, final String rackid, 
			final String assetid, final String reservedResource, 
			final String resourceCapability, final String payload, final boolean movetoironic,final boolean fromspc,boolean pxe)
					throws Exception {
		this.registerAsset(r, rackid, assetid, reservedResource, resourceCapability, payload, movetoironic, null, false, false, false, fromspc,pxe);
	}
	
	public void updateAsset(final PaasResponse r, final String rackid, 
			final String assetid, final String reservedResource, 
			final String resourceCapability, final String payload, final boolean movetoironic,final boolean fromspc,boolean pxe)
					throws Exception {
		this.updateAsset(r, rackid, assetid, reservedResource, resourceCapability, payload, movetoironic, null, false, false, false, fromspc,pxe);
	}

	
	public void rebootAsset(final PaasResponse r, final String assetid,
							final String rackid, final String ip, final String target,
							final boolean restartVMs, final String mac, final String manufacturer,
							final String bmcip, final String cos, Date startTime, boolean skipPingcheck, boolean notifyEndUser) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}

		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmcip);
		input.put(JobConstants.RESTART_VMS, restartVMs);
		input.put(JobConstants.NODE_SERVER, target);
		input.put(JobConstants.NODE_SERVER_IP, ip);
		if(notifyEndUser)
			input.put(JobConstants.NOTIFY_END_USER, Boolean.TRUE);
		if(skipPingcheck)
			input.put(JobConstants.REBOOT_SKIP_PINGCHECK, Boolean.TRUE);

		LOG.INFO(this, String.format("Restart server {User %s} {ID %s} {Target %s} {RestartVMs %s)",
				r.getUser(), assetid, target, Boolean.toString(restartVMs)));

		JobId jobId = m_scheduler.scheduleJob(RestartServerJob.class, input, 
				r.getUser(), assetid, PaasContext.getIntProperty("Jobsched.stage_interval", 10),
				PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), null, startTime, null);
		
		try {
			if(StringUtils.equalsIgnoreCase(r.getUser(), "ligduan") && StringUtils.isNotBlank(jobId.toString())) {
				LOG.INFO(this, "[start to create reboot CR snow ticket] ");
				SnowClient sClient = SnowClient.getService();
				String tid = sClient.createRebootAutoCRSnowTicket(jobId.toString(), target, r.getUser());				
			}
		}catch(Exception ignore) {}
		
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RestartServer", jobId.toString(), r.getUser(), "Reboot initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Reboot job scheduled.");
		r.setId(jobId.toString());
	}

	public String BMMaintenanceJob(PaasResponse r, String assetid,
			String rackid, String ip, String fqdn, String type, String maintId, String tasks, String command, 
			String az, String rr, String breakfix, String cos) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return null;
		}
		input.put(JobConstants.NODE_SERVER, fqdn);
		input.put(JobConstants.NODE_SERVER_IP, ip);
		input.put(JobConstants.ASSET, assetid);
		input.put(JobConstants.RACKID, rackid);
		input.put(JobConstants.TYPE, type);
		input.put(JobConstants.MAINTENANCE_ID, maintId);
		input.put(JobConstants.MAINTENANCE_TASKS, tasks);
		input.put(JobConstants.COMMAND, command);
		input.put(JobConstants.AVAILABILITY_ZONE, az);
		input.put(JobConstants.RESERVED_RESOURCE, rr);
		input.put(JobConstants.TICKET_ID, breakfix);
		
		LOG.INFO(this, String.format("BMMaintenanceJob {User %s} {Target %s}", r.getUser(), assetid));
		
		JobId jobId = m_scheduler.scheduleJob(BMMaintenanceJob.class, input, r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("BMMaintenance", jobId.toString(), r.getUser(), "BM Maintenance initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("BMMaintenanceJob scheduled.");
		r.setId(jobId.toString());
		return jobId.toString();
	}

	public String FWOOBUpgradeJob(PaasResponse r, String assetid,
			String rackid, String cos) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		String[] assetIds = StringUtils.split(assetid, " ,\r\n\t");
		if (assetIds == null || assetIds.length == 0) {
			assetIds = new String[] { assetid };
		}
		for (String id : assetIds) {
			if (!JobUtil.acquireLock(r, id, false, true)) {
				return null;
			}
		}
		input.put(JobConstants.ASSET, assetid);
		input.put(JobConstants.RACKID, rackid);
		input.put(JobConstants.COMMAND, "BMC");
		
		LOG.INFO(this, String.format("FWOOBUpgradeJob {User %s} {Target %s}", r.getUser(), assetid));
		
		JobId jobId = m_scheduler.scheduleJob(FWOOBUpgradeJob.class, input, r.getUser(), assetid, null);
		for (String id : assetIds) {
			JobUtil.advisoryLock(r, id, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		}
		LOG.AUDIT("FWOOBUpgrade", jobId.toString(), r.getUser(), "FW OOB Upgrade initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("FWOOBUpgradeJob scheduled.");
		r.setId(jobId.toString());
		return jobId.toString();
	}

	public String FWOOBUpgradeBatchJob(PaasResponse r, String assetIds,
			String rackid, String cos) throws Exception {
		final JSONObject input = initInput(r, assetIds, JobConstants.TYPE_ASSET, rackid,
				assetIds, assetIds, cos, false, null);
		input.put(JobConstants.ASSET, assetIds);
		input.put(JobConstants.COMMAND, "BMC");

		LOG.INFO(this, String.format("FWOOBUpgradeBatchJob {User %s} {Targets %s}", r.getUser(), assetIds));
		JobId jobId = m_scheduler.scheduleJob(FWOOBUpgradeBatchJob.class, input, r.getUser(), assetIds, null);
		LOG.AUDIT("FWOOBUpgradeBatch", jobId.toString(), r.getUser(), "FW OOB Upgrade batch initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("FWOOBUpgradeBatchJob scheduled.");
		r.setId(jobId.toString());
		return jobId.toString();
	}
	
	public void mafPreMaintenanceJob(PaasResponse r, List<Entity> groups) throws Exception {

		Type entityType = new TypeToken<List<Entity>>() {}.getType();
		Gson gson = new Gson();
		String groupsJson = gson.toJson(groups, entityType);
		
		final JSONObject input = initInput(r, "MafPreMaintenance", null, null, null, "MafPreMaintenance", null, false, null);
		input.put(JobConstants.PRE_MAINT_GROUPS, groupsJson);

		LOG.INFO(this, String.format("MAFPreMaintenanceJob {User %s}", r.getUser()));
		JobId jobId = m_scheduler.scheduleJob(MAFPreMaintenanceJob.class, input, r.getUser(), null, null);
		LOG.AUDIT("MAFPreMaintenance", jobId.toString(), r.getUser(), "MAFPreMaintenanceJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MAFPreMaintenanceJob scheduled.");
		r.setId(jobId.toString());
	}

	public void mafMaintenanceJob(PaasResponse r, List<Entity> groups, List<Entity> cassiniAssets) throws Exception {

		Type entityType = new TypeToken<List<Entity>>() {}.getType();
		Gson gson = new Gson();
		String groupsJson = gson.toJson(groups, entityType);
		String cassiniJson = gson.toJson(cassiniAssets, entityType);

		final JSONObject input = initInput(r, "MafMaintenance", null, null, null, "MafMaintenance", null, false, null);
		input.put(JobConstants.MAINT_GROUPS, groupsJson);
		input.put(JobConstants.CASSINI_LIST, cassiniJson);

		LOG.INFO(this, String.format("MAFMaintenanceJob {User %s}", r.getUser()));
		JobId jobId = m_scheduler.scheduleJob(MAFMaintenanceJob.class, input, r.getUser(), null, null);
		LOG.AUDIT("MAFMaintenance", jobId.toString(), r.getUser(), "MAFMaintenanceJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MAFMaintenanceJob scheduled.");
		r.setId(jobId.toString());
	}

	public void mafPostMaintenanceJob(PaasResponse r, String groupsToReschedule, String reason) throws Exception {

		final JSONObject input = initInput(r, "MafPostMaintenance", null, null, null, "MafPostMaintenance", null, false, null);
		input.put(JobConstants.RESCHEDULE_GROUPS, groupsToReschedule);
		input.put(JobConstants.RESCHEDULE_REASON, reason);

		LOG.INFO(this, String.format("MAFPostMaintenanceJob {User %s}", r.getUser()));
		JobId jobId = m_scheduler.scheduleJob(MAFPostMaintenanceJob.class, input, r.getUser(), null, null);
		LOG.AUDIT("MAFPostMaintenance", jobId.toString(), r.getUser(), "MAFPostMaintenanceJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MAFPostMaintenanceJob scheduled.");
		r.setId(jobId.toString());
	}

	public void mafPostMaintenanceWorkloadHealthJob(PaasResponse r, HashMap<String, String> vms) throws Exception {

		Type hmType = new TypeToken<HashMap<String, String>>() {}.getType();
		Gson gson = new Gson();
		String vmsJson = gson.toJson(vms, hmType);

		final JSONObject input = initInput(r, "MafWorkloadHealth", null, null, null, "MafWorkloadHealth", null, false, null);
		input.put(JobConstants.FAILED_VMS, vmsJson);

		LOG.INFO(this, String.format("MAFValidateWorkloadHealthJob {User %s}", r.getUser()));
		JobId jobId = m_scheduler.scheduleJob(MAFValidateWorkloadHealthJob.class, input, r.getUser(), null, null);
		LOG.AUDIT("MAFValidateWorkloadHealth", jobId.toString(), r.getUser(), "MAFValidateWorkloadHealthJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MAFValidateWorkloadHealthJob scheduled.");
		r.setId(jobId.toString());
	}
	
	
	public void patchC3Hypervisor(final PaasResponse r, final String assetid,
			final String rackid, final String ip, final String target, String cos) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
						target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		input.put(JobConstants.NODE_SERVER, target);
		input.put(JobConstants.NODE_SERVER_IP, ip);
		input.put(JobConstants.ASSET, assetid);
		input.put(JobConstants.RACKID, rackid);
		
		LOG.INFO(this, String.format("PatchC3Hypervisor {User %s} {ID %s} {Target %s}",
				r.getUser(), assetid, target));
		
		JobId jobId = m_scheduler.scheduleJob(PatchC3HypervisorJob.class, input, 
						r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("PatchC3Hypervisor", jobId.toString(), r.getUser(), "Patching initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Patch job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void patchHost(final PaasResponse r, final String fqdn, boolean rebootRequired, String patchOptions) throws Exception {
		String id = fqdn;
		try {
			Entity asset = StateServer.getInstance().getAssetFromFQDN(fqdn);
			id = asset.get("resourceId");
			if(StringUtils.isBlank(id)) {
				id = fqdn;
			}
		}catch(Exception ignore) {}
		final JSONObject input = initInput(r, id, "Host", null, null, fqdn, null, false, null);
		if (!JobUtil.acquireLock(r, id, false, true)) {
			return;
		}
		input.put(JobConstants.REBOOT_REQUIRED, rebootRequired);
		input.put(JobConstants.PATCH_OPTIONS, patchOptions);
		
		LOG.INFO(this, String.format("Patching {User %s} {Target %s}", r.getUser(), id));
		
		JobId jobId = m_scheduler.scheduleJob(PatchingJob.class, input, r.getUser(), id, null);
		
		JobUtil.advisoryLock(r, id, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Patching", jobId.toString(), r.getUser(), "Host patching initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Host patching job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void dataCleanup(final PaasResponse r, final String ip, String assetid, String prevStatus, String wipeOS) throws Exception {

		String target = ip;
		if (StringUtils.isNotBlank(assetid)) {
			target = assetid;
		}
		final JSONObject input = initInput(r, ip, JobConstants.COMPUTE_IP, assetid, ip, target, null, false, null);		
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		input.put(JobConstants.JOB_OWNER, r.getUser());
		input.put(JobConstants.NODE_SERVER_IP, ip);
		input.put(JobConstants.ASSET, assetid);
		input.put(JobConstants.PREVIOUS_STEP, prevStatus);
		input.put(JobConstants.WIPE_OS, wipeOS);
		
		LOG.INFO(this, String.format("Cleanup {User %s} {ID %s} {Target %s}",
				r.getUser(), ip, target));
		
		JobId jobId = m_scheduler.scheduleJob(CleanupJob.class, input, r.getUser(), target, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("CleanupJob", jobId.toString(), r.getUser(), "Cleanup initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Cleanup job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void rebootInstance(final PaasResponse r, final String id, 
			final String parent, final String target, final String type, final String cos) 
					throws Exception {

		String jobType  = JobConstants.TYPE_INSTANCE;
		if(IndexManager.VM.equalsIgnoreCase(type)) {
			jobType = JobConstants.TYPE_ASSET;
		}
		final JSONObject input = initInput(r, id, jobType, parent,
				target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}

		input.put(JobConstants.NODE_SERVER, target);
		LOG.INFO(this, String.format("Restart server {User %s} {ID %s} {Target %s}",
				r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(RestartServerJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RestartServer", jobId.toString(), r.getUser(), "Reboot initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Reboot job scheduled.");
		r.setId(jobId.toString());
	}

	public void instanceOperation(final PaasResponse r, final String id, 
			final String parent, final String target, final String type, 
			final String cos, final String managedBy, final String action) throws Exception {
		String jobType  = JobConstants.TYPE_INSTANCE;
		if(IndexManager.VM.equalsIgnoreCase(type)) {
			jobType = JobConstants.TYPE_ASSET;
		}

		final JSONObject input = initInput(r, id, jobType, parent,
				target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		input.put(JobConstants.INSTANCE_ACTION, action);
		if (!StringUtils.isBlank(managedBy)) {
			input.put(JobConstants.MANAGED_BY, managedBy);
		}

		LOG.INFO(this, String.format("%s instance {User %s} {ID %s} {Target %s}",
				action, r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(InstanceOperationJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("InstanceOperation", jobId.toString(), r.getUser(), action+" initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("InstanceOperation job scheduled.");
		r.setId(jobId.toString());
	}

	/*
	public void nukeVMJob(final PaasResponse r, final String id, 
			final String parent, final String target, final String type, 
			final String cos, final boolean flexup, 
			final boolean emailnotification) throws Exception {

		String jobType  = JobConstants.TYPE_INSTANCE;
		if(IndexManager.VM.equalsIgnoreCase(type)) {
			jobType = JobConstants.TYPE_ASSET;
		}

		final JSONObject input = initInput(r, id, jobType, parent,
				target, target, cos, false, null);     
		input.put(JobConstants.FLEXUP, flexup);
		input.put(JobConstants.EMAIL_NOTIFY, emailnotification);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("NukeVMJob {User %s} {ID %s} {Target %s}",
				r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(NukeVMJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_NUKE_TIMEOUT);
		LOG.AUDIT("NukeVMJob", jobId.toString(), r.getUser(),"NukeVMJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("NukeVMJob scheduled.");
		r.setId(jobId.toString());

		if (MessagingManager.isAvailable()) {
			try {
				String message = "Compute " + target + " is being nuked, details: " + input.toString();
				if (message.length() >= 500) {
					message = message.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.api, MessagingManager.TYPE.VM, r.getId(),
						message, r.getUser());
			} catch (Exception e) {
			}
		}
	}*/

	/*
	public void reclaimVMJob(final PaasResponse r, final String id, 
			final String parent, final String target, final String type, 
			final String cos, final String reason, final boolean openTicket) throws Exception {
		String jobType  = JobConstants.TYPE_INSTANCE;
		if(IndexManager.VM.equalsIgnoreCase(type)) {
			jobType = JobConstants.TYPE_ASSET;
		}

		final JSONObject input = initInput(r, id, jobType, parent,
				target, target, cos, false, null);
		input.put(JobConstants.REASON, reason);
		input.put(JobConstants.OPEN_TICKET, openTicket);

		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("ReclaimVMJob {User %s} {ID %s} {Target %s}",
				r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(ReclaimVMJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_NUKE_TIMEOUT);
		LOG.AUDIT("ReclaimVMJob", jobId.toString(), r.getUser(),"ReclaimVMJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ReclaimVMJob scheduled.");
		r.setId(jobId.toString());

		if (MessagingManager.isAvailable()) {
			try {
				String message = "Compute " + target + " is being reclaimed, details: " + input.toString();
				if (message.length() >= 500) {
					message = message.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.api, MessagingManager.TYPE.VM, r.getId(),
						message, r.getUser());
			} catch (Exception e) {
			}
		}
	}*/

	/*
	public void reclaimC3VMJob(final PaasResponse r) throws Exception {

		final JSONObject input = initInput(r, "", "Reclaim", "", "", "", "dev", false, null);

		LOG.INFO(this, String.format("ReclaimC3VMJob {User %s} {ID %s} {Target %s}",
				r.getUser(), "", ""));

		//TODO: Verify input to job scheduler
		JobId jobId = m_scheduler.scheduleJob(ReclaimC3VMJob.class, input, 
				r.getUser(), "", null);
		LOG.AUDIT("ReclaimC3VMJob", jobId.toString(), r.getUser(),"ReclaimC3VMJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ReclaimC3VMJob scheduled.");
		r.setId(jobId.toString());
	}*/

	public void restartService(final PaasResponse r, final String id, final String path,
			final String parent, final String target, final String cos, 
			final String fqdn) throws Exception {
		final JSONObject input = initInput(r, id, JobConstants.TYPE_INSTANCE, parent,
				target, target, cos, false, null);
		input.put(JobConstants.INSTANCE_ID, id);
		input.put(JobConstants.PATH, path);
		if (!StringUtils.isBlank(fqdn)) {
			input.put(JobConstants.NODE_SERVER, fqdn);
		}
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("Restart Service {User %s} {ID %s} {Target %s}",
				r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(RestartServiceJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RestartService", jobId.toString(), r.getUser(), "restart initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("RestartService job scheduled.");
		r.setId(jobId.toString());
	}

	public void resetVM(final PaasResponse r, final String id, 
			final String parent, final String target, final String type, 
			final String cos, final String action, final String adminStatus, 
			final String nodeServer, final String runson) 
					throws Exception {
		String jobType  = JobConstants.TYPE_INSTANCE;
		if(IndexManager.VM.equalsIgnoreCase(type)) {
			jobType = JobConstants.TYPE_ASSET;
		}

		final JSONObject input = initInput(r, id, jobType, parent,
				target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		if (!StringUtils.isBlank(action)) {
			input.put(JobConstants.INSTANCE_ACTION, action);
		}
		input.put(JobConstants.ADMINSTATUS, adminStatus);
		input.put(JobConstants.INSTANCE_ID, id);
		input.put(JobConstants.NODE_SERVER, nodeServer);
		input.put(JobConstants.NODE_SERVER_IP, runson);

		LOG.INFO(this, String.format("%s instance {User %s} {ID %s} {Target %s}",
				action, r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(ResetVMJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("ResetVM", jobId.toString(), r.getUser(), action+" initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ResetVM job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void rebootVM(final PaasResponse r, final String id, 
			final String parent, final String target, final String type, 
			final String cos, final String action, final String adminStatus, 
			final String nodeServer, final String runson) 
					throws Exception {
		String jobType  = JobConstants.TYPE_INSTANCE;
		if(IndexManager.VM.equalsIgnoreCase(type)) {
			jobType = JobConstants.TYPE_ASSET;
		}

		final JSONObject input = initInput(r, id, jobType, parent,
				target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		if (!StringUtils.isBlank(action)) {
			input.put(JobConstants.INSTANCE_ACTION, action);
		}
		input.put(JobConstants.ADMINSTATUS, adminStatus);
		input.put(JobConstants.INSTANCE_ID, id);
		input.put(JobConstants.NODE_SERVER, nodeServer);
		input.put(JobConstants.NODE_SERVER_IP, runson);

		LOG.INFO(this, String.format("%s instance {User %s} {ID %s} {Target %s}",
				action, r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(RebootVMJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RebootVM", jobId.toString(), r.getUser(), action+" initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("RebootVM job scheduled.");
		r.setId(jobId.toString());
	}

	// Mark the asset to healthy.  Just update the Asset Helathy and 
	// build a test compute if there is no node server.
	public void markHealthy(final PaasResponse r, final String assetid, 
			final String rackid, final String nodeServer, final String cos, 
			final String assetTag, final String ipaddress, 
			final String reservedResourceName, final String accountLabel, 
			final String accountOdbid, boolean bypassDiagnostics, 
			final String availabilityZone, final boolean hasCapcity, 
			final String nodeServerType, final String sku, 
			final String computeType, final String model, final String assetStatus)
					throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.ENABLE, true);
		input.put(JobConstants.BYPASS_DIAGNOSTICS, bypassDiagnostics);
		input.put(JobConstants.ASSET_TAG, assetTag);
		input.put(JobConstants.RESERVED_RESOURCE, reservedResourceName);
		input.put(JobConstants.ACCOUNT_LABEL, accountLabel);
		input.put(JobConstants.ACCOUNT_ODB_ID, accountOdbid);
		input.put(JobConstants.HEALTH, "");
		input.put(JobConstants.AVAILABILITY_ZONE, availabilityZone);
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
		}
		if (JobConstants.ESX.equalsIgnoreCase(nodeServerType)) {
			input.put(JobConstants.ESX_NODE_SERVER, true); 
			input.put(JobConstants.HAS_CAPACITY, hasCapcity);
		}
		if (!StringUtils.isBlank(sku)) {
			input.put(JobConstants.SKU, sku);
		}
		if (!StringUtils.isBlank(computeType)) {
			input.put(JobConstants.COMPUTETYPE, computeType);
		}
		if (!StringUtils.isBlank(model)) {
			input.put(JobConstants.MODEL, model);
		}
		if (!StringUtils.isBlank(assetStatus)) {
			input.put(JobConstants.ASSETSTATUS, assetStatus);
		}
		LOG.INFO(this, 
				String.format("Mark Asset Healthy {User %s} {ID %s} {NodeServer %s}",
						r.getUser(), assetid, nodeServer));

		JobId jobId = m_scheduler.scheduleJob(HealthStatusJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("MarkHealthy", jobId.toString(), r.getUser(), "Move to Healthy");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("HealthStatus job scheduled to move asset to Healthy");
		r.setId(jobId.toString());
	}

	// Mark the asset in maintenance.  Put the node service in SACHECK if requested
	// and update the fault code and fault details in the healthstatus of the asset. 
	public void markMaintenance(final PaasResponse r, final String assetid, final String rackid,
			final String nodeServer, final String cos, final String ipaddress, 
			final String adminstatus, final String health) 
					throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}

		input.put(JobConstants.ENABLE, false);
		if (!StringUtils.isBlank(adminstatus)) {
			input.put(JobConstants.ADMINSTATUS, adminstatus);
		}
		input.put(JobConstants.HEALTH, health);
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
		}

		LOG.INFO(this, 
				String.format("Mark asset in Maintenance {User %s} {ID %s} {NodeServer %s}",
						r.getUser(), assetid, nodeServer));

		JobId jobId = m_scheduler.scheduleJob(HealthStatusJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("MarkMaintenance", jobId.toString(), r.getUser(), "Move to Maintenance");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("HealthStatus job scheduled to move asset to Maintenance");
		r.setId(jobId.toString());
	}

	public void rackStatus(final PaasResponse r, final String rackid, 
			final String rackstatus, final String reason) 
					throws Exception {

		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}

		input.put(JobConstants.RACKSTATUS, rackstatus);
		input.put(JobConstants.REASON, reason);
		LOG.INFO(this, 
				String.format("Change Rack Status {User %s} {ID %s} {Status %s}",
						r.getUser(), rackid, rackstatus));

		JobId jobId = m_scheduler.scheduleJob(RackStatusJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RackStatus", jobId.toString(), r.getUser(), "Change rack status");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ChangeStatus job scheduled to modify rack status");
		r.setId(jobId.toString());
	}

	public void changeStatus(final PaasResponse r, final String assetid, 
			final String rackid, final String nodeServer, final String cos, 
			final String ipaddress, final String healthstatus, 
			final String adminstatus, final String assetstatus, 
			boolean vmsacheck, final String reason) 
					throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);

		if ( !r.getAction().equalsIgnoreCase("ValidateC3HypervisorJob")) {
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			}
		}

		input.put(JobConstants.ENABLE, false);
		input.put(JobConstants.VMSACHECK, vmsacheck);
		if (!StringUtils.isBlank(healthstatus)) {
			input.put(JobConstants.HEALTHSTATUS, healthstatus);
		}
		if (!StringUtils.isBlank(adminstatus)) {
			input.put(JobConstants.ADMINSTATUS, adminstatus);
		}
		if (!StringUtils.isBlank(assetstatus)) {
			input.put(JobConstants.ASSETSTATUS, assetstatus);
		}
		input.put(JobConstants.REASON, reason);
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
		}
		LOG.INFO(this, 
				String.format("Change Status {User %s} {ID %s} {NodeServer %s} {Healthstatus %s} {Adminstatus %s} {Assetstatus %s} {VMSacheck %s}",
						r.getUser(), assetid, nodeServer, healthstatus, 
						adminstatus, assetstatus, Boolean.toString(vmsacheck)));

		JobId jobId = m_scheduler.scheduleJob(ChangeStatusJob.class, input, 
				r.getUser(), assetid, null);
		LOG.AUDIT("ChangeStatus", jobId.toString(), r.getUser(), "Change asset/server status");
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ChangeStatus job scheduled to modify asset/server status");
		r.setId(jobId.toString());
	}

	/*public void faultyesxmigrate(final PaasResponse r, final String assetid, final String rackid,
			final String cos, final String targets, final String nodeServer,
			final String ipaddress, final String nodeServerType, final boolean isOpenStratus,
			final boolean notifytenants, final String reservedresource, final boolean islivemigration, 
			final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, final String computeType, 
			final boolean notifyNonPaasTenants,final boolean skipoffboard) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);

		if ( !r.getAction().equalsIgnoreCase("fixC3Hypervisor") && !r.getAction().equalsIgnoreCase(JobConstants.FIXASSETJOBACTION) ) {
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			} 
		}
		if(r.getAction().equalsIgnoreCase(JobConstants.FIXASSETJOBACTION)){
			input.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, skipoffboard);
		}

		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
			input.put(JobConstants.COMPUTE_IP, ipaddress);
		}
		if (JobConstants.ESX.equalsIgnoreCase(nodeServerType)) {
			input.put(JobConstants.ADMINSTATUS, StateServerUtil.ADMINSTATUS.SACHECK);
		}
		input.put(JobConstants.ASSETSTATUS, StateServerUtil.ASSETSTATUS.decommed);
		input.put(JobConstants.LBENABLE, false);
		input.put(JobConstants.REASON, "Migrating all the vm's and decomming this asset");
		input.put(JobConstants.OPENSTRATUS, isOpenStratus);
		if (isOpenStratus) {
			input.put(JobConstants.RESERVED_RESOURCE, "RR-OpenStratus");
		} else {
			input.put(JobConstants.RESERVED_RESOURCE, reservedresource); 
		}

		if (islivemigration) {
			input.put(JobConstants.LIVE_MIGRATION, true);
		}
		input.put(JobConstants.EMAIL_NOTIFY_TENANTS, notifytenants);
		input.put(JobConstants.EMAIL_NOTIFY_NON_PAAS_TENANTS, notifyNonPaasTenants);
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		if (!StringUtils.isBlank(computeType)) {
			input.put(JobConstants.COMPUTETYPE, computeType);
		}
		LOG.INFO(this, String.format("FaultyESXMigrate {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(FaultyESXMigrationJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_MIGRATE_TIMEOUT);
		LOG.AUDIT("Faulty ESX Migration", jobId.toString(), r.getUser(), 
				"Faulty ESX Migration Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Faulty ESX Migration job scheduled.");
		r.setId(jobId.toString());
	}*/
	
	
	public void offboard(final PaasResponse r, final String assetid, final String rackid,
			final String cos, final String targets, final String nodeServer,
			final String ipaddress, final String nodeServerType, final boolean isOpenStratus,
			final boolean notifytenants, final String reservedresource, final boolean islivemigration, 
			final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, final String computeType, 
			final boolean notifyNonPaasTenants,final boolean skipoffboard) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);

		if ( !r.getAction().equalsIgnoreCase("fixC3Hypervisor") && !r.getAction().equalsIgnoreCase(JobConstants.FIXASSETJOBACTION) ) {
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			} 
		}
		if(r.getAction().equalsIgnoreCase(JobConstants.FIXASSETJOBACTION)){
			input.put(JobConstants.FAULTYMIGRATE_SKIP_OFFBOARD, skipoffboard);
		}

		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
			input.put(JobConstants.COMPUTE_IP, ipaddress);
		}
		if (JobConstants.ESX.equalsIgnoreCase(nodeServerType)) {
			input.put(JobConstants.ADMINSTATUS, StateServerUtil.ADMINSTATUS.SACHECK);
		}
		input.put(JobConstants.ASSETSTATUS, StateServerUtil.ASSETSTATUS.decommed);
		input.put(JobConstants.LBENABLE, false);
		input.put(JobConstants.REASON, "Migrating all the vm's and decomming this asset");
		input.put(JobConstants.OPENSTRATUS, isOpenStratus);
		if (isOpenStratus) {
			input.put(JobConstants.RESERVED_RESOURCE, "RR-OpenStratus");
		} else {
			input.put(JobConstants.RESERVED_RESOURCE, reservedresource); 
		}

		if (islivemigration) {
			input.put(JobConstants.LIVE_MIGRATION, true);
		}
		input.put(JobConstants.EMAIL_NOTIFY_TENANTS, notifytenants);
		input.put(JobConstants.EMAIL_NOTIFY_NON_PAAS_TENANTS, notifyNonPaasTenants);
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		if (!StringUtils.isBlank(computeType)) {
			input.put(JobConstants.COMPUTETYPE, computeType);
		}
		LOG.INFO(this, String.format("OffBoard {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(OffBoardJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_MIGRATE_TIMEOUT);
		LOG.AUDIT("Faulty ESX Migration", jobId.toString(), r.getUser(), 
				"Faulty ESX Migration Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("OffBoard job scheduled.");
		r.setId(jobId.toString());
	}
	
	
	/*
	public void v3vmMigrate(final PaasResponse r, boolean dryrun, final String targetIps) throws Exception {
		final JSONObject input = initInput(r, targetIps, JobConstants.TYPE_VM, null,
				null, targetIps, null, false, null);
		
		String[] ipArray = targetIps.split("[\\s,]+");
		for (String ip : ipArray) {
			if (!JobUtil.acquireLock(r, ip, false, true)) {
				return;
			}
		}
		if (dryrun){
			input.put(JobConstants.DRYRUN, "true");
		}
		input.put(JobConstants.REASON, "Migrating all the V3 vm's on Techrefresh racks.");
		LOG.INFO(this, String.format("V3VMTechrefreshMigrate {User %s} {Targets %s}", r.getUser(), targetIps));
		JobId jobId = m_scheduler.scheduleJob(V3VMMigrationJob.class, input, r.getUser(), targetIps, null);
		for (String ip : ipArray) {
			JobUtil.advisoryLock(r, ip, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		}
		LOG.AUDIT("V3 VM Techrefresh Migration", jobId.toString(), r.getUser(), 
				"V3 VM Techrefresh Migration Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("V3 VM Techrefresh Migration job scheduled.");
		r.setId(jobId.toString());
	}*/

	/*
	public void offboardC3Hypervisor(final PaasResponse r, final String assetid, final String rackid,
			final String cos, final String targets, final String nodeServer,
			final String ipaddress, final String nodeServerType, String jobEmailNotify) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, jobEmailNotify);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
			input.put(JobConstants.COMPUTE_IP, ipaddress);
		}

		input.put(JobConstants.REASON, "Offboarding the c3 hypervisor");
		LOG.INFO(this, String.format("OffboardC3Hypervisor {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(OffboardC3HypervisorJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_OFFBOARDC3HYPERVISOR_TIMEOUT);
		LOG.AUDIT("OffboardC3Hypervisor", jobId.toString(), r.getUser(), 
				"OffboardC3Hypervisor Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("OffboardC3Hypervisor job scheduled.");
		r.setId(jobId.toString());
	}*/

	/*
	public void disableC3Hypervisor(final PaasResponse r, final String assetid, final String rackid,
			final String cos, final String targets, final String nodeServer,
			final String ipaddress, final String nodeServerType, final String reason,
			final String ticket, final String errorCode, boolean novaDisable) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
			input.put(JobConstants.COMPUTE_IP, ipaddress);
		}

		input.put(JobConstants.REASON, reason);
		input.put(JobConstants.CR_TICKET, ticket);
		input.put(JobConstants.ERROR_CODE, errorCode);
		input.put(JobConstants.NOVA_DISABLE, novaDisable);
		LOG.INFO(this, String.format("DisableC3Hypervisor {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(DisableC3HypervisorJob.class, input,
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_OFFBOARDC3HYPERVISOR_TIMEOUT);
		LOG.AUDIT("DisableC3Hypervisor", jobId.toString(), r.getUser(),
				"DisableC3Hypervisor Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("DisableC3Hypervisor job scheduled.");
		r.setId(jobId.toString());
	}*/
	
	/*
	public void cleanupDisk(final PaasResponse r, final String fqdn, final String script, final String root, final String threshold, final String az) throws Exception {

		final JSONObject input = initInput(r, fqdn, JobConstants.TYPE_GENERIC, fqdn,
				fqdn, fqdn, null, false, null);
		if (!JobUtil.acquireLock(r, fqdn, false, true)) {
			return;
		}
		input.put(JobConstants.FQDN, fqdn);
		input.put(JobConstants.SCRIPT, script);
		input.put(JobConstants.ROOT, root);
		input.put(JobConstants.THRESHOLD, threshold);
		input.put(JobConstants.AVAILABILITY_ZONE, az);

		LOG.INFO(this, String.format("CleanupDisk {User %s} {Targets %s}",
				r.getUser(), fqdn));

		JobId jobId = m_scheduler.scheduleJob(DiskCleanupJob.class, input,
				r.getUser(), fqdn, null);
		JobUtil.advisoryLock(r, fqdn, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("CleanupDisk", jobId.toString(), r.getUser(),
				"CleanupDisk Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("CleanupDisk job scheduled.");
		r.setId(jobId.toString());
	}*/

	/*
	public void enableC3Hypervisor(final PaasResponse r, final String assetid, final String rackid,
			final String cos, final String targets, final String nodeServer,
			final String ipaddress, final String nodeServerType, final String reason) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
			input.put(JobConstants.COMPUTE_IP, ipaddress);
		}

		input.put(JobConstants.REASON, reason);
		LOG.INFO(this, String.format("EnableC3Hypervisor {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(EnableC3HypervisorJob.class, input,
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_OFFBOARDC3HYPERVISOR_TIMEOUT);
		LOG.AUDIT("EnableC3Hypervisor", jobId.toString(), r.getUser(),
				"EnableC3Hypervisor Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("EnableC3Hypervisor job scheduled.");
		r.setId(jobId.toString());
	}*/

	/*
	public void validateC3HypervisorByPhantom(final PaasResponse r, final String assetId) throws Exception {

		EntityResult result = StateServer.getInstance().getAssetFromId(assetId,StateServer.SOURCE.DEFAULT);
		if(result.getTotalNum()>0){
			String healthState = StateServer.getInstance().getAssetHealthState(assetId);
			if(StringUtils.equalsIgnoreCase(StateServerUtil.HEALTHSTATUS.Healthy.name(),healthState)){
				//check health state & admin state
				String fqdn = StateServer.getInstance().getAssetFQDN(assetId);
				EntityResult nodeResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "server:"+ fqdn, 1, false);
				if (null != nodeResult&&nodeResult.getTotalNum()==1) {
					Entity nodeServer;
					nodeServer = nodeResult.getSingle();
					nodeServer.setName(assetId);
					String rackId = StateServer.getInstance().rackOnAsset(assetId);
					String classOfService=nodeServer.contains(StateConstants.CLASS_OF_SERVICE)?nodeServer.get(StateConstants.CLASS_OF_SERVICE):null;
					final JSONObject input = initInput(r, assetId, JobConstants.TYPE_ASSET, rackId,
							assetId, assetId, classOfService, false, null);
					input.put(JobConstants.FQDN,nodeServer.get(StateConstants.HOSTNAME));
					input.put(JobConstants.NODE_SERVER,nodeServer.get(StateConstants.HOSTNAME));
					input.put(JobConstants.CLASS_OF_SERVICE,classOfService);
					input.put(JobConstants.RACKID,rackId);
					input.put(JobConstants.COMPUTE_IP,nodeServer.get(StateConstants.IP));
					input.put(JobConstants.REASON,"Pass hypervisor back to Normal from SACHECK.");
					if (!JobUtil.acquireLock(r, assetId, false, true)) {
						return;
					}

					JobId jobId = m_scheduler.scheduleJob(ValidateC3HypervisorJob.class,input,r.getUser(),assetId,null);

					JobUtil.advisoryLock(r, assetId, jobId, CacheManager.ADVISORYLOCK_OFFBOARDC3HYPERVISOR_TIMEOUT);
					LOG.AUDIT("ValidateC3HypervisorJob", jobId.toString(), r.getUser(),
							"ValidateC3HypervisorJob Initiated");
					r.getStatus().setStatusCode(PaasStatus.OK);
					r.getStatus().setMessage("ValidateC3HypervisorJob job scheduled.");
					r.setId(jobId.toString());

				}else{
					r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
					r.getStatus().setMessage("Asset "+assetId+" has no node server");
				}
			}else{
				//check health state & admin state
				//"Hypervisor should be marked as healthy first"
				r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
				r.getStatus().setMessage("Hypervisor should be marked as healthy first");
			}
		}else{
			r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
			r.getStatus().setMessage("Asset "+assetId+" cannot be found");
		}
	}*/

	public void fixFaultyLom(final PaasResponse r, final String assetid, 
			final String rackid,final String targets, final String dhcpLomIp, 
			String cos, String mfg, final String mac, final String ethmac) throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET,
				rackid, assetid, assetid, cos, false, null);
		if ( !r.getAction().equalsIgnoreCase("faultyNodeLomRecursive") && !r.getAction().equalsIgnoreCase(JobConstants.FIXASSETJOBACTION)) {
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			} 
		}
//		if (StringUtils.isBlank(dhcpLomIp)) {    		 
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			r.getStatus().setMessage("No DHCP IP found.");
//			return;
//	    }

		input.put(JobConstants.DHCP_LOM_IP, dhcpLomIp); 
		input.put(JobConstants.MANUFACTURER, mfg);
		input.put(JobConstants.MAC,mac);
		input.put(JobConstants.ETHMAC, ethmac);
		input.put(JobConstants.EXPAND_TARGETS, true);
		input.put(JobConstants.REASON, "Fixing Node Lom IP to match the DHCP IP");
		LOG.INFO(this, String.format("Fix Node Lom IP {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(FixNodeLomJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Fix Node Lom  job scheduled.");
		r.setId(jobId.toString());
	}

	public void fixFaultyLomRecursive(final PaasResponse r, final String assetid, 
			final String rackid,final String targets, final String dhcpLomIp, 
			String cos, String mfg, final String mac, final String ethmac) throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET,
				rackid, assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}

		if (StringUtils.isBlank(dhcpLomIp)) {    		 
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No DHCP IP found.");
			return;
		}
		input.put(JobConstants.DHCP_LOM_IP, dhcpLomIp); 
		input.put(JobConstants.MANUFACTURER, mfg);
		input.put(JobConstants.MAC,mac);
		input.put(JobConstants.ETHMAC, ethmac);
		input.put(JobConstants.EXPAND_TARGETS, true);
		input.put(JobConstants.REASON, "Fixing Node Lom IP to match the DHCP IP");
		LOG.INFO(this, String.format("Fix Node Lom IP {User %s} {Targets %s}",
				r.getUser(), targets));

		JobId jobId = m_scheduler.scheduleJob(FixNodeLomRecursiveJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Fix Node Lom  job scheduled.");
		r.setId(jobId.toString());
	}


	public void adminStatus(final PaasResponse r, final String assetid, final String rackid,
			final String nodeServer, final String cos, String action) throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, nodeServer, cos, false, null);
		if (!JobUtil.acquireLock(r, nodeServer, false, true)) {
			return;
		}
		input.put(JobConstants.ADMINSTATUS, action);
		input.put(JobConstants.NODE_SERVER_IP, nodeServer);
		input.put(JobConstants.BYPASS_LB, true);
		LOG.INFO(this, 
				String.format("Modify Admin Status {User %s} {ID %s} {NodeServer %s} {%s}",
						r.getUser(), assetid, nodeServer, action));

		JobId jobId = m_scheduler.scheduleJob(AdminStatusJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Admin Status", jobId.toString(), r.getUser(), 
				"Move to " + action);
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("AdminStatus job scheduled to move node server to " +
				action);
		r.setId(jobId.toString());
	}

	public void adminStatusServiceInstance(final PaasResponse r, final String id, 
			final String parent, final String target, final String action, 
			final String cos) throws Exception {

		final JSONObject input = initInput(r, id, JobConstants.TYPE_INSTANCE, parent,
				target, target, cos, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		input.put(JobConstants.ADMINSTATUS, action);
		input.put(JobConstants.INSTANCE_ID, id);
		input.put(JobConstants.NODE_SERVER_IP, target);
		input.put(JobConstants.LBENABLE, "NORMAL".equals(action));
		input.put(JobConstants.BYPASS_LB, "SUNSET".equals(action));

		LOG.INFO(this, 
				String.format("Admin status change server {User %s} {ID %s} {Target %s}",
						r.getUser(), id, target));

		JobId jobId = m_scheduler.scheduleJob(AdminStatusJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Admin Status", jobId.toString(), r.getUser(), 
				"Move to " + action);
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("AdminStatus job scheduled to move node server to " +
				action);
		r.setId(jobId.toString());
	}

	public void lbmsServiceInstance(final PaasResponse r, final String id, 
			final String parent, final String action, final String cos, 
			String nodeServer, String ip, final String adminStatus) throws Exception {

		final JSONObject input = initInput(r, id, JobConstants.TYPE_INSTANCE, 
				parent, nodeServer, id, cos, false, null);
		if (!JobUtil.acquireLock(r, id, false, true)) {
			return;
		}
		if (StringUtils.isBlank(nodeServer)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("No node server associated with service instance.  Unable to disable load balancer.");
			return;
		}
		input.put(JobConstants.INSTANCE_ID, id);
		input.put(JobConstants.CLASS_OF_SERVICE, cos);
		input.put(JobConstants.LBENABLE, "enable".equalsIgnoreCase(action));
		input.put(JobConstants.NODE_SERVER, nodeServer);
		input.put(JobConstants.NODE_SERVER_IP, ip);
		if (!StringUtils.isBlank(adminStatus)) {
			input.put(JobConstants.ADMINSTATUS, adminStatus);
		}

		LOG.INFO(this, String.format("%s service instance in LB {User %s} {IP %s} {ID %s}",
				("enable".equalsIgnoreCase(action) ? "Enabling" : "Disabling"),
				r.getUser(), nodeServer, id));

		JobId jobId = m_scheduler.scheduleJob(LoadBalancerJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, id, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		if ("enable".equalsIgnoreCase(action)) {
			LOG.AUDIT("LBMS Job", jobId.toString(), r.getUser(),  "Enable in LB");
		} else {
			LOG.AUDIT("LBMS Job", jobId.toString(), r.getUser(),  "Disable in LB");
		}

		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("LoadBalancer job scheduled for service instance: " + id);
		r.setId(jobId.toString());
	}

	public void reimageserver(final PaasResponse r, final String id, 
			final String parent, final String target, 
			final String fqdn, final String ipaddress, final String osprofile,
			final String version, final String raidConfig, 
			final String adminstatus, boolean agentEnroll, final String datacenter,
			final String runsOn) throws Exception {

		final JSONObject input = initInput(r, id, JobConstants.TYPE_ASSET, parent,
				target, target, null, false, null);
		if (!JobUtil.acquireLock(r, target, false, true)) {
			return;
		}
		input.put(JobConstants.FQDN, fqdn);
		input.put(JobConstants.VERSION, version);
		input.put(JobConstants.RAID_CONFIG, raidConfig);
		input.put(JobConstants.OSPROFILE, osprofile);
		input.put(JobConstants.ADMINSTATUS, adminstatus);
		input.put(JobConstants.NODE_SERVER, fqdn);
		input.put(JobConstants.NODE_SERVER_IP, ipaddress);
		input.put(JobConstants.AGENT_ENROLL, agentEnroll);
		if (StringUtils.isNotBlank(datacenter)) {
			input.put(JobConstants.DATACENTER, datacenter);
		}  
		if (StringUtils.isNotBlank(runsOn)) {
			input.put(JobConstants.RUNS_ON, runsOn);
		}  
		LOG.INFO(this, 
				String.format("Reimage server {User %s} {ID %s} {Target %s}",
						r.getUser(), id, target));
		JobId jobId = m_scheduler.scheduleJob(ReimageServerJob.class, input, 
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, target, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("ReimageServer", jobId.toString(), r.getUser(), 
				"Reimage Server");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Reimage job scheduled.");
		r.setId(jobId.toString());
	}

	/*
	public void novaMigrateVM(final PaasResponse r, boolean dryrun,final String fqdn, String ip,String uuid,String az,String region, String projectVPC,String projectName, String projectOwner,String tenantsTo, String tenantsCC, String emailNotify) throws Exception {

		final JSONObject input = initInput(r, fqdn, JobConstants.TYPE_VM, uuid,
				fqdn, fqdn, null, false, emailNotify);

		if (!JobUtil.acquireLock(r, fqdn, false, true)) {
			return;
		}
		if (dryrun){
			input.put(JobConstants.DRYRUN, "true");
		}
		input.put(JobConstants.NODE_SERVER, fqdn);
		input.put(JobConstants.IP, ip);
		input.put(JobConstants.UUID, uuid);
		input.put(JobConstants.AVAILABILITY_ZONE, az);
		input.put(JobConstants.REGION, region);
		input.put(JobConstants.PROJECT_VPC, projectVPC);
		input.put(JobConstants.PROJECT_NAME, projectName);
		input.put(JobConstants.PROJECT_OWNER, projectOwner);
		input.put(JobConstants.VM_EMAIL_NOTIFY_TENANTS_TO, tenantsTo);
		input.put(JobConstants.VM_EMAIL_NOTIFY_TENANTS_CC, tenantsCC);

		LOG.INFO(this, String.format("Migrate vm {User %s} {fqdn %s} {Target %s}",
				r.getUser(), fqdn, fqdn));

		JobId jobId = m_scheduler.scheduleJob(NovaMigrateVMJob.class, input, 
				r.getUser(), fqdn, null);
		JobUtil.advisoryLock(r, fqdn, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Migrage VM", jobId.toString(), r.getUser(), "Migrage VM initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Migrage VM job scheduled.");
		r.setId(jobId.toString());
	}*/
	
	/*
	public void novaInstanceOperation(final PaasResponse r,final String action,final String fqdn, String ip,String uuid,String az,String region, String projectVPC,String projectName, String projectOwner,String tenantsTo, String tenantsCC, String emailNotify) throws Exception {
		final JSONObject input = initInput(r, fqdn, JobConstants.TYPE_VM, uuid,
				fqdn, fqdn, null, false, emailNotify);
		if (!JobUtil.acquireLock(r, fqdn, false, true)) {
			return;
		}
		input.put(JobConstants.NOVA_INSTANCE_ACTION, action);
		input.put(JobConstants.NODE_SERVER, fqdn);
		input.put(JobConstants.IP, ip);
		input.put(JobConstants.UUID, uuid);
		input.put(JobConstants.AVAILABILITY_ZONE, az);
		input.put(JobConstants.REGION, region);
		input.put(JobConstants.PROJECT_VPC, projectVPC);
		input.put(JobConstants.PROJECT_NAME, projectName);
		input.put(JobConstants.PROJECT_OWNER, projectOwner);
		input.put(JobConstants.VM_EMAIL_NOTIFY_TENANTS_TO, tenantsTo);
		input.put(JobConstants.VM_EMAIL_NOTIFY_TENANTS_CC, tenantsCC);

		LOG.INFO(this, String.format("nova vm {User %s} {fqdn %s} {Target %s}",
				r.getUser(), fqdn, fqdn));

		JobId jobId = m_scheduler.scheduleJob(NovaInstanceOperationJob.class, input, 
				r.getUser(), fqdn, null);
		JobUtil.advisoryLock(r, fqdn, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Nova vm instance opertion", jobId.toString(), r.getUser(), "Nova vm instance opertion initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Nova vm instance opertion job scheduled.");
		r.setId(jobId.toString());
	}*/
	
	
	public void markRepaired(PaasResponse r, String assetid, String rackid) throws Exception {
	    final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
                assetid, assetid, null, false, null);
        if (!JobUtil.acquireLock(r, assetid, false, true)) {
            return;
        }
        LOG.INFO(this, 
                String.format("Mark Asset Repaired {User %s} {ID %s}",
                        r.getUser(), assetid));

        JobId jobId = m_scheduler.scheduleJob(MarkRepairedJob.class, input, 
                r.getUser(), assetid, null);
        JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
        LOG.AUDIT("MarkRepaired", jobId.toString(), r.getUser(), 
                "Mark asset repaired");
        r.getStatus().setStatusCode(PaasStatus.OK);
        r.getStatus().setMessage("MarkRepaired job scheduled.");
        r.setId(jobId.toString());
	}

	// fix asset automatic and open bf tickets if failed.
	public void fixAsset(final PaasResponse r, final String assetid, final String rackid,
			final String nodeServer, final String serialnum, final String mac, 
			final String manufacturer,final String ethmac, final String bmc_ipaddress, 
			final String cos, String assetTag, final String ipaddress, 
			final String reservedResourceName, final String accountLabel, 
			final String accountOdbid,
			final String availabilityZone, boolean hasVMS, boolean hasCapacity, 
			final String nodeServerType, final String adminStatus, final String sku,
			final String computeType, final String model, LCMState markStatus, String skipresolutioncheck, String faultCode, String faultDesc, String osProfile, String imageVersion, String updateStatus, String fwupgradeonly, String clean, String skipMigrateCheck) throws Exception {
		fixAsset(r, assetid, rackid, nodeServer, serialnum, mac, manufacturer, ethmac, bmc_ipaddress, cos,
				assetTag, ipaddress, reservedResourceName, accountLabel, accountOdbid, availabilityZone, hasVMS,
				hasCapacity, nodeServerType, adminStatus, sku, computeType, model, markStatus, skipresolutioncheck,
				faultCode, faultDesc, osProfile, imageVersion, updateStatus, fwupgradeonly, clean, skipMigrateCheck,
				null, null);
	}

	public void fixAsset(final PaasResponse r, final String assetid, final String rackid,
			final String nodeServer, final String serialnum, final String mac,
			final String manufacturer, final String ethmac, final String bmc_ipaddress,
			final String cos, String assetTag, final String ipaddress,
			final String reservedResourceName, final String accountLabel,
			final String accountOdbid, final String availabilityZone, boolean hasVMS,
			boolean hasCapacity, final String nodeServerType, final String adminStatus, final String sku,
			final String computeType, final String model, LCMState markStatus, String skipresolutioncheck,
			String faultCode, String faultDesc, String osProfile, String imageVersion, String updateStatus,
			String fwupgradeonly, String clean, String skipMigrateCheck, String vendorValidationInitialPendingOn,
			String vendorValidationTicketId) throws Exception {
		if (isHadoopRobotApiFixAsset(r) && hasRecentFixAssetJob(assetid, r.getUser())) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(String.format(
					"FixAsset job was not scheduled: account %s already executed FixAssetJob for asset %s in the last %d days.",
					r.getUser(), assetid, HADOOP_ROBOT_FAJ_COOLDOWN_DAYS));
			r.setId(null);
			return;
		}

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		LOG.INFO(this, 
				"r.action>>>"+r.getAction());		
		if ( !r.getAction().equalsIgnoreCase("fixC3Hypervisor") && !r.getAction().contains("RunFAJValidationJobTask") ) {
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			} 
		}
		input.put(JobConstants.ENABLE, true);
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		input.put(JobConstants.ASSET_TAG, assetTag);
		input.put(JobConstants.RESERVED_RESOURCE, reservedResourceName);
		input.put(JobConstants.ACCOUNT_LABEL, accountLabel);
		input.put(JobConstants.ACCOUNT_ODB_ID, accountOdbid);
		input.put(JobConstants.AVAILABILITY_ZONE, availabilityZone);
		input.put(JobConstants.ETHMAC, ethmac);
		
		input.put(JobConstants.UPGRADE_FW_ONLY, fwupgradeonly);
		if(StringUtils.equalsIgnoreCase(fwupgradeonly, "true")){
			input.put(JobConstants.UPDATE_STATUS, "false");
		}else{
			input.put(JobConstants.UPDATE_STATUS, updateStatus);
		}
		input.put(JobConstants.CLEAN, clean);
		input.put(JobConstants.SKIP_MIGRATE_CHECK, skipMigrateCheck);
		if (StringUtils.isNotBlank(vendorValidationInitialPendingOn)) {
			input.put(JobConstants.VENDOR_VALIDATION_INITIAL_PENDING_ON, vendorValidationInitialPendingOn);
		}
		if (StringUtils.isNotBlank(vendorValidationTicketId)) {
			input.put(JobConstants.VENDOR_VALIDATION_TICKET_ID, vendorValidationTicketId);
		}

		input.put(JobConstants.HEALTH, "");
		input.put(JobConstants.EXPAND_TARGETS, false);
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
		}
		input.put(JobConstants.HAS_CAPACITY, hasVMS);
		if (JobConstants.ESX.equalsIgnoreCase(nodeServerType)) {
			input.put(JobConstants.HAS_CAPACITY, hasCapacity);
			input.put(JobConstants.ESX_NODE_SERVER, true); 
			input.put(JobConstants.ADMINSTATUS, "NORMAL");
		}
		if (!StringUtils.isBlank(sku)) {
			input.put(JobConstants.SKU, sku);
		}
		if (!StringUtils.isBlank(computeType)) {
			input.put(JobConstants.COMPUTETYPE, computeType);
		}
		if (!StringUtils.isBlank(adminStatus)) {
			input.put(JobConstants.ADMINSTATUS, adminStatus);
		}
		if (!StringUtils.isBlank(model)) {
			input.put(JobConstants.MODEL, model);
		}
		if (markStatus!=null){
			input.put(JobConstants.MARK_STATUS, markStatus.name());
		}		
		if (StringUtils.isBlank(faultCode) && StringUtils.containsIgnoreCase(faultDesc, "issue memory slot(s)")) {
			faultCode = "HARDWARE";
		}
		if(!StringUtils.isBlank(faultCode)&&!StringUtils.isBlank(faultDesc)){
			input.put(JobConstants.FAULT_CODE, faultCode);
			input.put(JobConstants.FAULT_DESC, faultDesc);
		}
		if(!StringUtils.isBlank(osProfile)){			
			input.put(JobConstants.IMAGE_OSPROFILE, osProfile);			
			if(!StringUtils.isBlank(imageVersion)){
				input.put(JobConstants.IMAGE_VERSION, imageVersion);			
			}
		}
		if (!StringUtils.isBlank(skipresolutioncheck)) {
			input.put(JobConstants.SKIP_RESOLUTION_CHECK, skipresolutioncheck);			
		}
		LOG.INFO(this, 
				String.format("Mark Asset Healthy {User %s} {ID %s} {NodeServer %s}",
						r.getUser(), assetid, nodeServer));

		JobId jobId = m_scheduler.scheduleJob(FixAssetJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_HEALTHYASSET_TIMEOUT);
		LOG.AUDIT("FixAsset", jobId.toString(), r.getUser(), 
				"asset automatic remedy");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("FixAsset job scheduled.");
		r.setId(jobId.toString());
	}

	private boolean isHadoopRobotApiFixAsset(PaasResponse r) {
		return r != null
				&& StringUtils.equalsIgnoreCase(HADOOP_ROBOT_USER, r.getUser())
				&& (StringUtils.equalsIgnoreCase("fixasset", r.getAction())
						|| StringUtils.equalsIgnoreCase("bulkfajtest", r.getAction()));
	}

	boolean hasRecentFixAssetJob(String assetid, String user) throws Exception {
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.DAY_OF_MONTH, -HADOOP_ROBOT_FAJ_COOLDOWN_DAYS);
		JobsResult jobsResult = jobs(assetid, SchedulerManager.StatusDetailLevel.JOB_SUMMARY,
				calendar.getTime(), null, 0, 1, user, null, FixAssetJob.class.getSimpleName(), null, false);
		return jobsResult != null && jobsResult.getResult() != null && !jobsResult.getResult().isEmpty();
	}

	// Mark the asset as healthy after running it through it's paces.
		public void healthyasset(final PaasResponse r, final String assetid, final String rackid,
				final String nodeServer, final String serialnum, final String mac, 
				final String manufacturer,final String ethmac, final String bmc_ipaddress, 
				final String cos, String assetTag, final String ipaddress, 
				final String reservedResourceName, final String accountLabel, 
				final String accountOdbid,
				final String availabilityZone, boolean hasCapacity, 
				final String nodeServerType, final String sku, final String adminStatus,
				final String computeType, final String model, LCMState markStatus) throws Exception {

			final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
					assetid, assetid, cos, false, null);
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			}
			input.put(JobConstants.ENABLE, true);
			input.put(JobConstants.SERIAL_NUM, serialnum);
			input.put(JobConstants.MAC, mac);
			input.put(JobConstants.MANUFACTURER, manufacturer);
			input.put(JobConstants.ETHMAC, ethmac);
			input.put(JobConstants.BMC_IP, bmc_ipaddress);
			input.put(JobConstants.ASSET_TAG, assetTag);
			input.put(JobConstants.RESERVED_RESOURCE, reservedResourceName);
			input.put(JobConstants.ACCOUNT_LABEL, accountLabel);
			input.put(JobConstants.ACCOUNT_ODB_ID, accountOdbid);
			input.put(JobConstants.AVAILABILITY_ZONE, availabilityZone);
			input.put(JobConstants.HEALTH, "");
			input.put(JobConstants.EXPAND_TARGETS, true);
			if (!StringUtils.isBlank(nodeServer)) {
				input.put(JobConstants.NODE_SERVER, nodeServer);
			}
			if (!StringUtils.isBlank(ipaddress)) {
				input.put(JobConstants.NODE_SERVER_IP, ipaddress);
			}
			if (JobConstants.ESX.equalsIgnoreCase(nodeServerType)) {
				input.put(JobConstants.HAS_CAPACITY, hasCapacity);
				input.put(JobConstants.ESX_NODE_SERVER, true); 
				input.put(JobConstants.ADMINSTATUS, "NORMAL");
			}
			if (!StringUtils.isBlank(sku)) {
				input.put(JobConstants.SKU, sku);
			}
			if (!StringUtils.isBlank(computeType)) {
				input.put(JobConstants.COMPUTETYPE, computeType);
			}
			if (!StringUtils.isBlank(adminStatus)) {
				input.put(JobConstants.ADMINSTATUS, adminStatus);
			}
			if (!StringUtils.isBlank(model)) {
				input.put(JobConstants.MODEL, model);
			}
			if (markStatus!=null){
				input.put(JobConstants.MARK_STATUS, markStatus.name());
			}
			
			LOG.INFO(this, 
					String.format("Mark Asset Healthy {User %s} {ID %s} {NodeServer %s}",
							r.getUser(), assetid, nodeServer));

			JobId jobId = m_scheduler.scheduleJob(HealthyAssetJob.class, input, 
					r.getUser(), assetid, null);
			JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_HEALTHYASSET_TIMEOUT);
			LOG.AUDIT("HealthyAsset", jobId.toString(), r.getUser(), 
					"Mark asset healthy");
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("HealthyAsset job scheduled.");
			r.setId(jobId.toString());
		}
	public void cancel(final JobsResponse r) throws Exception {
		final JobId jobId = m_scheduler.jobIdFromString(r.getId());
		JobStatusDetails jobDetails = getJobDetails(jobId,
				SchedulerManager.StatusDetailLevel.JOB_DETAIL);
		JobStatus jStatus = getJobStatus(jobDetails);
		if (jStatus == null) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Cancel job not found: " + r.getId());
			return;
		}

		LOG.AUDIT("Cancel", jobId.toString(), r.getUser(), "Cancel issued");
		final ExecutionStatus executionStatus = jStatus.getExecutionStatus();
		if (m_jobsCronManager.isScheduled(jobId) || StringUtils.startsWith(jobId.getName(), WorkflowSharkJob.class.getSimpleName())) {
			m_jobsCronManager.unschedule(jobId, r.getUser());
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Cron job canceled.");
		} else if (ExecutionStatus.SCHEDULED.equals(executionStatus) ||
				ExecutionStatus.RUNNING.equals(executionStatus) ||
				ExecutionStatus.PAUSED.equals(executionStatus)) {
			LOG.INFO(this,
					String.format("{%s} Setting CANCEL_IN_PROGRESS for job",
							r.getId()));
			// m_scheduler.markCancelInProgress(jobId);
			String runsOnHost = jobDetails.getJobStateData().getRunsOnHost();
			if (StringUtils.equalsIgnoreCase(runsOnHost, PaasContext.getFQDN())) {
//				if (ExecutionStatus.PAUSED.equals(executionStatus)) {
//					LOG.INFO(this,
//							String.format("{%s} Job is in PAUSED state first resuming it.",
//									r.getId()));
//					m_scheduler.resumeJob(jobId);
//				}
				m_scheduler.markCancelInProgressLocally(jobId);
				jobDetails = getJobDetails(jobId, SchedulerManager.StatusDetailLevel.JOB_DETAIL);
				jStatus = getJobStatus(jobDetails);
			} else {
				JobMessageManager.instance().cancelJob(jobId, runsOnHost);
			}
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Job cancel in progress.");
		} else {
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Job is not Paused or Running.");
		}

		jStatus.setExecutionStatus(com.ebay.cloud.v1.common.types.ExecutionStatus.CANCEL_IN_PROGRESS);
		r.setResult(new JobsResult(jStatus));

		LOG.DEBUG(this, String.format("{%s} Stoping execution now.", r.getId()));
	}

	public void forceCancel(final JobsResponse r) throws Exception {
		final JobId jobId = m_scheduler.jobIdFromString(r.getId());
		JobStatusDetails jobDetails = getJobDetails(jobId,
				SchedulerManager.StatusDetailLevel.JOB_DETAIL);
		JobStatus jStatus = getJobStatus(jobDetails);
		if (jStatus == null) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Force cancel job not found: " + r.getId());
			return;
		}

		LOG.AUDIT("ForceCancel", jobId.toString(), r.getUser(), "Force cancel issued");
		final ExecutionStatus executionStatus = jStatus.getExecutionStatus();
		if (ExecutionStatus.CANCEL_IN_PROGRESS.equals(executionStatus) ||
				(jobDetails.getEndTime() == null)) {
			// m_scheduler.cancelJob(jobId, true);
			String runsOnHost = jobDetails.getJobStateData().getRunsOnHost();
			if (StringUtils.equalsIgnoreCase(runsOnHost, PaasContext.getFQDN())) {
				m_scheduler.cancelJob(jobId, true);
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Job force canceled.");
				jobDetails = getJobDetails(jobId, SchedulerManager.StatusDetailLevel.JOB_DETAIL);
				jStatus = getJobStatus(jobDetails);
			} else {
				JobMessageManager.instance().forceCancel(jobId, true, runsOnHost);
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Job force cancel notified to running host: " + runsOnHost);
			}
		} else {
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Job is not Cancel in progress.");
		}

		r.setResult(new JobsResult(jStatus));
		LOG.DEBUG(this, String.format("{%s} Force cancelled.", r.getId()));
	}

	@SuppressWarnings("static-access")
	public void resume(final JobsResponse r) throws Exception {
		final JobId jobId = m_scheduler.jobIdFromString(r.getId());
		final JobStatusDetails jobDetails = getJobDetails(jobId,
				SchedulerManager.StatusDetailLevel.JOB_DETAIL);
		final JobStatus jobStatus = getJobStatus(jobDetails);
		if (jobStatus == null) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Resume job not found: " + r.getId());
			return;
		}

		LOG.AUDIT("Resume", jobId.toString(), r.getUser(), "Resume issued");
		final ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
		if (ExecutionStatus.PAUSED.equals(executionStatus)) {
			LOG.INFO(this, String.format("{%s} Job is in PAUSED state, resuming.",
					r.getId()));

			m_scheduler.resumeJob(jobId);
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Job marked for resumption.");
		} else {
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Job is not Paused.");
		}

		// jobStatus.setExecutionStatus(com.ebay.cloud.v1.common.types.ExecutionStatus.RUNNING);
		// r.setResult(new JobsResult(jobStatus));
	}

	public Map<String, Entity> getDescribeMap() {
		generateJobDescribeMap();
		return m_jobmap;
	}
	
	public List<Entity> getJobSummary () {
		List<Entity> entities  = new ArrayList<>();
		File[] logFiles = Logger.getReparoLogFiles(new FilenameFilter() {
			@Override
			public boolean accept(File dir, String name) {
				return name.startsWith("track.log");
			}
		});
    	if (null != logFiles && logFiles.length > 0) {
    		// summary only latest two days, no need to check all logs
    		int fileToScan  = logFiles.length > 2 ? 2 : logFiles.length;
    		List<String> cmdList = new ArrayList<String>();
    		cmdList.add("bash");
    		cmdList.add("-c");
    		String pathToScan = "grep jobScheduler ";
    		for(int i = logFiles.length - 1 ; fileToScan > 0 ; i --, fileToScan--) {
    			File scanFile = logFiles[i];
    			pathToScan += scanFile.getAbsolutePath() + " ";
    		}
    		pathToScan = pathToScan.trim();
    		cmdList.add(pathToScan);
    		ProcessBuilder processBuilder = new ProcessBuilder();
    		processBuilder.command(cmdList);
    		processBuilder.redirectErrorStream(true);
    		Process p = null;
    		BufferedReader read = null;
    		try {
				p = processBuilder.start();
				read = new BufferedReader(new InputStreamReader(p.getInputStream()));
				String line = null;
				Map<String, Integer> jobCountMap = new HashMap<String, Integer>();
				while ((line = read.readLine()) != null ) {
					String[] splitLines = line.split("-");
					String jobName  = splitLines[splitLines.length - 1];
					jobName = jobName.trim();
					if(!StringUtils.endsWithIgnoreCase(jobName, "job")) continue;
					if (jobCountMap.containsKey(jobName)) {
						jobCountMap.put(jobName, jobCountMap.get(jobName) + 1);
					} else {
						jobCountMap.put(jobName, 1);
					}
				}
				
				for(Map.Entry<String, Integer> entry : jobCountMap.entrySet()) {
					Entity entity = new Entity("jobSummary", "jobSummary", entry.getKey());
					entity.set("count", String.valueOf(entry.getValue()));
					entities.add(entity);
				}
				Collections.sort(entities, new Comparator<Entity>() {
					@Override
					public int compare(Entity o1, Entity o2) {
						return Integer.valueOf(o2.get("count")).compareTo(Integer.valueOf(o1.get("count")));
					}
				});
			} catch (Exception e) {
				LOG.ERROR(this,e,  "error retrieve job summary");
			} finally {
				if (null != p) {
					p.destroy();
				}
				if (read != null) {
					try {
						read.close();
					} catch (Exception ioe) {
						// nothing to see here
					}
				}
			}
    		LOG.INFO(this, String.format("job summary command [ %s ], result size %s ", StringUtils.join(cmdList, ","), entities.size()));
    	}
    	return entities;
	}

	public Map<String, Class<? extends SchedulerJob>> getJobClassMap() {
		generateJobDescribeMap();
		return m_jobClassMap;
	}

	public Boolean isCronJob(JobId jobId) {
		generateJobDescribeMap();
		String jobName = StringUtils.substringBefore(jobId.getName(), ".");
		if (m_jobClassMap.containsKey(jobName) && m_jobClassMap.get(jobName).getSuperclass().equals(CronJob.class)) {
			return true;
		}
		return false;
	}

	public List<String> getImmediateFailoverJobNames() {
		generateJobDescribeMap();
		List<String> immediateFailoverJobs = new ArrayList<>();
		for (String jobName : m_jobClassMap.keySet()) {
			if (m_jobClassMap.get(jobName).isAnnotationPresent(ImmediateFailoverJob.class)) {
				immediateFailoverJobs.add(jobName);
			}
		}
		return immediateFailoverJobs;
	}

	public synchronized void generateJobDescribeMap() {
		if (m_jobmap != null || m_jobClassMap != null) {
			return;
		}
		m_jobmap = new HashMap<String, Entity>();
		m_jobClassMap = new HashMap<>();
		try {
			Reflections reflections = new Reflections(ClasspathHelper.forPackage("com.ebay.cloud.reparo.jobs"),
					new SubTypesScanner());
			Set<Class<? extends SchedulerJob>> jobs = reflections
					.getSubTypesOf(com.ebay.cloud.reparo.scheduler.SchedulerJob.class);
			if (jobs != null) {
				for (Class<? extends SchedulerJob> clz : jobs) {
					if (Modifier.isAbstract(clz.getModifiers())) {
						LOG.DEBUG(this, "Abstract, ignore " + clz.getName());
						continue;
					}
					m_jobmap.put(clz.getSimpleName(), ((SchedulerJob) clz.newInstance()).describe());
					m_jobClassMap.put(clz.getSimpleName(), clz);
				}
			} else {
				LOG.WARN(this, "No SchedulerJobs found to load for job self-documentation.");
			}
		} catch (Exception re) {
			LOG.ERROR(this, re, "Failure loading ScheduleJob for job documentation.");
		}
	}

	public boolean isApplicableCOS(final JSONObject jsonInput) {
		return jsonInput != null && JobUtil.isApplicableCOS(jsonInput.getString(JobConstants.CLASS_OF_SERVICE));
	}

//	private SchedulerManager.StatusDetailLevel translateStatusLevel(final StatusLevel level)
//			throws Exception {
//		switch (level) {
//		case JOB:
//			return SchedulerManager.StatusDetailLevel.SUMMARY;
//		case TASK:
//			return SchedulerManager.StatusDetailLevel.FINE;
//		case ALL:
//			return SchedulerManager.StatusDetailLevel.ALL;
//		default:
//			throw new IllegalArgumentException("Unknown status level: " + level);
//		}
//	}

	
	public void decommissionApp(EntityResponse r, String id, final String label, 
			final String nugget, final String topology, final String cos, 
			final String env, final String envlbl, final String parent, 
			final String numVMs, final String odbid, 
			final String created, final String emailNotify, final String reason) throws Exception {
		final JSONObject input = initInput(r, id, JobConstants.TYPE_APP, parent,
				id, id, cos, false, emailNotify);
		if (!JobUtil.acquireLock(r, id, false, true)) {
			return;
		}
		input.put(JobConstants.CREATED, created);
		input.put(JobConstants.APP_SERVICE_ID, id);
		input.put(JobConstants.REASON, reason);
		input.put(JobConstants.NUGGET_NAME, nugget);
		input.put(JobConstants.TOPOLOGY, topology);
		input.put(JobConstants.ENVIRONMENT_ID, env);
		input.put(JobConstants.ENVIRONMENT_LABEL, envlbl);
		input.put(JobConstants.APP_SERVICE_LABEL, label);
		input.put(JobConstants.VM_TARGETS, (StringUtils.isBlank(numVMs) ? "0" : numVMs));
		input.put(JobConstants.ODB_ID, odbid);
		LOG.INFO(this, String.format("Decommission service {User %s} {Service %s} {Targets %s}",
				r.getUser(), label, id));

		JobId jobId = m_scheduler.scheduleJob(DecommissionAppJob.class, input, 
				r.getUser(), id, null);

		JobUtil.advisoryLock(r, id, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Decommission", jobId.toString(), r.getUser(), "Decommission initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Decommission job scheduled.");
		r.setId(jobId.toString());  
	}

	/*
	public void flexup(EntityResponse r, final String serviceid, 
			final String label, final String parent, final String applbl, 
			final String envlbl, String datacenter, String flexupcount, final String cos, 
			final String sampleFqdn, final boolean isOpenStratus, String emailNotify ) 
					throws Exception{

		final JSONObject input = initInput(r, serviceid, JobConstants.TYPE_APP, parent,
				label, serviceid, cos, false, emailNotify);
		input.put(JobConstants.APP_SERVICE_ID, serviceid);
		input.put(JobConstants.APP_SERVICE_LABEL, applbl);
		input.put(JobConstants.ENVIRONMENT_LABEL, envlbl);
		input.put(JobConstants.DATACENTER, datacenter+"-"+flexupcount);
		input.put(JobConstants.SECUR_SOURCE_FQDN, sampleFqdn);
		input.put(JobConstants.OPENSTRATUS, isOpenStratus);
		if (!JobUtil.acquireLock(r, serviceid, false, true)) {
			return;
		}

		LOG.INFO(this, String.format("Flexup service {User %s} {Service %s}",
				r.getUser(), serviceid));

		JobId jobId = m_scheduler.scheduleJob(FlexupJob.class, input, 
				r.getUser(), serviceid, null);
		JobUtil.advisoryLock(r, serviceid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Flexup", jobId.toString(), r.getUser(), "Flexup initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Flexup job scheduled.");
		r.setId(jobId.toString());  
	}*/
	
	/*
	public void flexdown(EntityResponse r, final String serviceid, final String label,
			final String parent, final String applbl, final String envlbl,
			String appServiceId, String odbMoName, String fqdn) throws Exception{

		final JSONObject input = initInput(r, serviceid, JobConstants.TYPE_INSTANCE, parent,
				label, odbMoName, null, false, null);
		input.put(JobConstants.APP_SERVICE_LABEL, applbl);
		input.put(JobConstants.ENVIRONMENT_LABEL, envlbl);
		input.put(JobConstants.APP_SERVICE_ID, appServiceId);
		input.put(JobConstants.FQDN, fqdn);
		if (!JobUtil.acquireLock(r, odbMoName, false, true)) {
			return;
		}

		LOG.INFO(this, String.format("Flexdown service {User %s} {Service %s} {Targets %s}",
				r.getUser(), serviceid, odbMoName));

		JobId jobId = m_scheduler.scheduleJob(FlexdownJob.class, input, 
				r.getUser(), serviceid, null);
		JobUtil.advisoryLock(r, odbMoName, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Flexdown", jobId.toString(), r.getUser(), "Flexdown initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Flexdown job scheduled.");
		r.setId(jobId.toString());  
	}*/
	
	
	public void reboottessvm(EntityResponse r, final String serviceid, final String label,
			final String parent, final String applbl, final String envlbl,
			String appServiceId, String odbMoName, String ip) throws Exception{

		final JSONObject input = initInput(r, serviceid, JobConstants.TYPE_INSTANCE, parent,
				label, odbMoName, null, false, null);
		input.put(JobConstants.APP_SERVICE_LABEL, applbl);
		input.put(JobConstants.ENVIRONMENT_LABEL, envlbl);
		input.put(JobConstants.APP_SERVICE_ID, appServiceId);
		input.put(JobConstants.IP, ip);
		if (!JobUtil.acquireLock(r, odbMoName, false, true)) {
			return;
		}

		LOG.INFO(this, String.format("RebootTessVMJob service {User %s} {Service %s} {Targets %s}",
				r.getUser(), serviceid, odbMoName));

		JobId jobId = m_scheduler.scheduleJob(RebootTessVMJob.class, input, 
				r.getUser(), serviceid, null);
		JobUtil.advisoryLock(r, odbMoName, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RebootTessVM", jobId.toString(), r.getUser(), "RebootTessVMJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("RebootTessVM job scheduled.");
		r.setId(jobId.toString());  
	}
	
	public void reboottesspdlcvm(EntityResponse r, final String cluster, final String namespace,
			final String podname, final String appId, final String odbMoName) throws Exception{

		final JSONObject input = initInput(r, podname, JobConstants.TYPE_INSTANCE, appId,
				podname, odbMoName, null, false, null);
		input.put(JobConstants.TESS_CLUSTER, cluster);
		input.put(JobConstants.TESS_NAMESPACE, namespace);
		input.put(JobConstants.TESS_PODNAME, podname);
		input.put(JobConstants.APPLICATION_ID, appId);
		if (!JobUtil.acquireLock(r, podname, false, true)) {
			return;
		}

		LOG.INFO(this, String.format("RebootTessPDLCVMJob service {User %s} {Service %s} {POD %s}",
				r.getUser(), odbMoName, podname));

		JobId jobId = m_scheduler.scheduleJob(RebootTessVMJob.class, input, 
				r.getUser(), podname, null);
		JobUtil.advisoryLock(r, podname, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("RebootTessPDLCVM", jobId.toString(), r.getUser(), "RebootTessPDLCVMJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("RebootTessPDLCVM job scheduled.");
		r.setId(jobId.toString());  
	}

	public void powercycleAsset(EntityResponse r, String assetid, 
			final String rackid, String mac, String manufacturer, String bmcip, final String cos,
			final String nodeServer, final String ipaddress, final String lomIP, boolean skipJobLockCheck, boolean skipPingCheck) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if(!r.getAction().equalsIgnoreCase(JobConstants.FIXASSETJOBACTION) && !skipJobLockCheck){
			if (!JobUtil.acquireLock(r, assetid, false, true)) {
				return;
			}
		}
		if(skipPingCheck) {
			input.put(JobConstants.REBOOT_SKIP_PINGCHECK, true);
		}
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmcip);
		input.put(StateConstants.NEW_LOM_IP, lomIP);
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
		}
		LOG.INFO(this, String.format("Powercycle service {User %s} {ID %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(PowercycleJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Powercycle", jobId.toString(), r.getUser(), "Powercycle initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Powercycle job scheduled.");
		r.setId(jobId.toString());  
	}

	public void poweroffAsset(EntityResponse r, String assetid, 
			final String rackid, String mac, String manufacturer, String bmcip, String cos, boolean skipPingCheck, boolean graceful) 
					throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		if(skipPingCheck) {
			input.put(JobConstants.REBOOT_SKIP_PINGCHECK, true);
		}
		if(graceful) {
			input.put(JobConstants.GRACEFUL, true);
		}
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmcip);
		LOG.INFO(this, String.format("Poweroff service {User %s} {ID %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(PoweroffJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Poweroff", jobId.toString(), r.getUser(), "Poweroff initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Poweroff job scheduled.");
		r.setId(jobId.toString());  
	}
	
	public void poweronAsset(EntityResponse r, String assetid, 
			final String rackid, String mac, String manufacturer, String bmcip, String cos) 
					throws Exception {

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmcip);
		LOG.INFO(this, String.format("Poweron service {User %s} {ID %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(PoweronJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Poweron", jobId.toString(), r.getUser(), "Poweron initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Poweron job scheduled.");
		r.setId(jobId.toString());  
	}

	
	public void provisiontest(EntityResponse r, final String rackid, final String assetid, String overwrite) throws Exception {
		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null);
//		if (!JobUtil.acquireLock(r, assetid, false, true)) {
//			return;
//		}
		
		input.put(JobConstants.TARGETS, assetid);	
		input.put(JobConstants.RACKID, rackid);	
		if(overwrite != null) {
		    input.put(JobConstants.OVERWRITE_OWNER, overwrite);
		}
		LOG.INFO(this, String.format("Test provision service {User %s} {ID %s} {overwrite %s}",
				r.getUser(), assetid, overwrite));

		JobId jobId = m_scheduler.scheduleJob(CreateComputeJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("CreateCompute", jobId.toString(), r.getUser(), "CreateCompute initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("CreateCompute job scheduled.");
		r.setId(jobId.toString());  

		if (MessagingManager.isAvailable()) {
			try {
				String message = "Test create compute on asset" + assetid + " is being triggered, details: "
						+ input.toString();
				if (message.length() >= 500) {
					message = message.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.api, MessagingManager.TYPE.ASSET, r.getId(),
						message, r.getUser());
			} catch (Exception e) {
			}
		}
	}
	
	
	public void createvendorrma(EntityResponse r, final String rackid, final String assetid, final String issue, final String description) throws Exception {
		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		
		input.put(JobConstants.TARGETS, assetid);	
		input.put(JobConstants.RACKID, rackid);	
		input.put(JobConstants.ISSUE, issue);	
		input.put(JobConstants.DESCRIPTION, description);	
		LOG.INFO(this, String.format("Test provision service {User %s} {ID %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(CreateVendorRMAJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("CreateVendorRMA", jobId.toString(), r.getUser(), "CreateVendorRMA initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("CreateVendorRMA job scheduled.");
		r.setId(jobId.toString());  

		if (MessagingManager.isAvailable()) {
			try {
				String message = "Create vendor RMA on asset" + assetid + " is being triggered, details: "
						+ input.toString();
				if (message.length() >= 500) {
					message = message.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.api, MessagingManager.TYPE.ASSET, r.getId(),
						message, r.getUser());
			} catch (Exception e) {
			}
		}
	}
	
	
	public void deletecompute(EntityResponse r, final String assetid, 
			final String rackid, final String computeip, final String nodeServer,
			final String computeType, final String model,
			boolean managedByPaas, final boolean managedByOthers, final String envi, 
			final String appid, final String instanceid, 
			final String reason, final boolean emailNotifyTenants, boolean force, String jobEmailNotify) throws Exception {
		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, jobEmailNotify);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.COMPUTE_IP, computeip);
		input.put(JobConstants.ENABLE, true);    
		input.put(JobConstants.FORCE, force); 
		input.put(JobConstants.REASON, reason); 
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
		}
		if (!StringUtils.isBlank(computeType)) {
			input.put(JobConstants.COMPUTETYPE, computeType);
		}
		if (!StringUtils.isBlank(model)) {
			input.put(JobConstants.MODEL, model);
		}

		if (emailNotifyTenants) {
			input.put(JobConstants.EMAIL_NOTIFY_TENANTS, emailNotifyTenants);
		}

		if (managedByPaas) {
			input.put(JobConstants.ENVIRONMENT_LABEL, envi);
			input.put(JobConstants.APP_SERVICE_LABEL, appid);
			input.put(JobConstants.FLEXDOWN_TARGETS, instanceid);
			input.put(JobConstants.PAAS_MANAGED, managedByPaas);
			input.put(JobConstants.RAPTOR_MIGRATION, true);
		}

		if (managedByOthers) {
			input.put(JobConstants.OTHERS_MANAGED, managedByOthers);
		}

		LOG.INFO(this, String.format("Deletecompute service {User %s} {ID %s} {IP %s}",
				r.getUser(), assetid, computeip));

		JobId jobId = m_scheduler.scheduleJob(DeletecomputeJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Deletecompute", jobId.toString(), r.getUser(), "Deletecompute initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Deletecompute job scheduled.");
		r.setId(jobId.toString());  

		if (MessagingManager.isAvailable()) {
			try {
				String message = "Compute " + computeip + "/" + nodeServer + " is being deleted, details: "
						+ input.toString();
				if (message.length() >= 500) {
					message = message.substring(0, 500);
				}
				MessagingManager.getInstance().send(MessagingManager.CATEGORY.api, MessagingManager.TYPE.VM, r.getId(),
						message, r.getUser());
			} catch (Exception e) {
			}
		}
	}

	public void pxereset(EntityResponse r, final String assetid, 
			final String rackid, final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, 
			final String cos, String assetTag, String faultdomain,
			final String reservedResourceName, final String accountLabel, 
			final String accountOdbid, final String nodeServer, final String sku) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.ENABLE, true);
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		input.put(JobConstants.ASSET_TAG, assetTag);
		input.put(JobConstants.RESERVED_RESOURCE, reservedResourceName);
		input.put(JobConstants.ACCOUNT_LABEL, accountLabel);
		input.put(JobConstants.ACCOUNT_ODB_ID, accountOdbid);
		input.put(JobConstants.HEALTH, "");
		input.put(JobConstants.EXPAND_TARGETS, true);
		input.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
		if (!StringUtils.isBlank(faultdomain)) {
			input.put(JobConstants.FAULTDOMAIN, faultdomain);
		}
		if (!StringUtils.isBlank(nodeServer)) {
			input.put(JobConstants.NODE_SERVER, nodeServer);
		}
		if (!StringUtils.isBlank(sku)) {
			input.put(JobConstants.SKU, sku);
		}
		LOG.INFO(this, String.format("PXEReset service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(PXEResetJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("PXEReset", jobId.toString(), r.getUser(), "PXEReset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("PXEReset job scheduled.");
		r.setId(jobId.toString());  
	}

	public void pxereboot(EntityResponse r, final String assetid, 
			final String rackid, final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, 
			String nodeServerfqdn, final String cos) throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		// Leave asset in PXE OS if no node server compute to reboot to 
		if (!StringUtils.isBlank(nodeServerfqdn)) {
			input.put(JobConstants.NODE_SERVER, nodeServerfqdn);
		}

		LOG.INFO(this, String.format("PXEReboot service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(PXERebootJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("PXEReboot", jobId.toString(), r.getUser(), "PXEReboot initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("PXEReboot job scheduled.");
		r.setId(jobId.toString());  
	}

	public void pxeboot(PaasResponse r, final String assetid, 
			final String rackid, final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, final String cos,
			final boolean skipLock) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!skipLock && !JobUtil.acquireLock(r, assetid, false, true)) {
			return;  
		}
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);

		LOG.INFO(this, String.format("PXEBoot service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(PXEBootJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("PXEBoot", jobId.toString(), r.getUser(), "PXEBoot initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("PXEBoot job scheduled.");
		r.setId(jobId.toString());  
	}

	public void biosboot(EntityResponse r, final String assetid, 
			final String rackid, final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, final String cos) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);

		LOG.INFO(this, String.format("BiosBoot service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(BiosBootJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("BiosBoot", jobId.toString(), r.getUser(), "BiosBoot initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("BiosBoot job scheduled.");
		r.setId(jobId.toString());  
	}
	
	/*
	public void resetesx(EntityResponse r, final String assetid, 
			final String rackid, final String computeip, final String serialnum, final String mac, 
			final String manufacturer, final String bmc_ipaddress, final String cos) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.SERIAL_NUM, serialnum);
		input.put(JobConstants.MAC, mac);
		input.put(JobConstants.MANUFACTURER, manufacturer);
		input.put(JobConstants.BMC_IP, bmc_ipaddress);
		input.put(JobConstants.NODE_SERVER_IP, computeip);
		LOG.INFO(this, String.format("ResetESX service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(ResetESXJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("ResetESX", jobId.toString(), r.getUser(), "ResetESX initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ResetESX job scheduled.");
		r.setId(jobId.toString());  
	}*/

	
	public void testvm(EntityResponse r, final String assetid, final String rackid, 
			final String computehost, final String availabilityZone, final String cos) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.AVAILABILITY_ZONE, availabilityZone);
		input.put(JobConstants.NODE_SERVER_IP, computehost);
		LOG.INFO(this, String.format("TestVM service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(TestVMJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("TestVM", jobId.toString(), r.getUser(), "TestVM initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("TestVM job scheduled.");
		r.setId(jobId.toString());  
	}
	
	/*
	public void baremetalprovision(EntityResponse r, final String assetid, final String rackid, 
			final String environment, final String profile, final String version, final String cos,
			final String assettag, final String availabilityZone) 
					throws Exception{

		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, cos, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		input.put(JobConstants.ENVIRONMENT_LABEL, environment);    
		input.put(JobConstants.OSPROFILE, profile);
		input.put(JobConstants.VERSION, version);
		input.put(JobConstants.ASSET_TAG, assettag);
		input.put(JobConstants.AVAILABILITY_ZONE, availabilityZone);

		LOG.INFO(this, String.format("BaremetalProvisioning service {User %s} {Targets %s}",
				r.getUser(), assetid));

		JobId jobId = m_scheduler.scheduleJob(BMProvisionJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("BaremetalProvisioning", jobId.toString(), r.getUser(), "BaremetalProvisioning initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("BaremetalProvisioning job scheduled.");
		r.setId(jobId.toString());  
	}
*/
	public void ticket(final PaasResponse r, final String assetid, final String rackid)
			throws Exception {
		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null);
		if (!JobUtil.acquireLock(r, assetid, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("Create Ticket {User %s} {AssetId %s}", r.getUser(), assetid));
		JobId jobId = m_scheduler.scheduleJob(TicketsJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Ticket", jobId.toString(), r.getUser(), "Create ticket");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Ticket job scheduled.");
		r.setId(jobId.toString());
	}

	public void flaskScript(final PaasResponse r, final String targets,
                            final String type, final String command, final String args, final boolean forcePxe, final boolean useSalt)
					throws Exception{
		final JSONObject input = initInput(r, targets, JobConstants.TYPE_GENERIC, null,
				targets, targets, null, false, null);
		input.put(JobConstants.EXPAND_TARGETS, true);
		input.put(JobConstants.COMMAND_TYPE, type);
		input.put(JobConstants.COMMAND, command);
        input.put(JobConstants.NEED_PXE, forcePxe);
        input.put(JobConstants.USE_SALT,useSalt);
		if (!StringUtils.isBlank(args)) {
			input.put(JobConstants.ARGS, args);
		}
		JobId jobId = m_scheduler.scheduleJob(SaltscriptJob.class, input, 
				r.getUser(), null, null);
		LOG.AUDIT("UnregisterAsset", jobId.toString(), r.getUser(), "Unregister Asset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("UnregisterAsset job scheduled.");
		r.setId(jobId.toString());
	}

	public void burnin(final PaasResponse r, final String target, boolean dryRun, String type, int coverage, int duration, boolean useWhitelist, boolean forceRun, boolean needPxe)
					throws Exception{
		String domain = null;
		try {
			domain = DomainConfigManager.getInstance().findDomain(target).getName();
		}catch(Exception ignore) {}
		
		
//		if(StringUtils.equalsIgnoreCase("Zoom", domain)) {
//			throw new Exception("asset belong to domain Zoom not allowed to kick off burnin job.");
//		}
		
		final JSONObject input = initInput(r, target, JobConstants.TYPE_GENERIC, null,
				target, target, null, false, null);
		input.put(JobConstants.TARGETS, target);
		input.put(JobConstants.DRYRUN, dryRun);
		input.put(JobConstants.TYPE, type);
		input.put(JobConstants.NEED_PXE, needPxe);
		if(coverage > 0) {
		    input.put(JobConstants.COVERAGE, coverage);
		}
		if(duration > 0) {
		    input.put(JobConstants.DURATION, duration);
		}
		input.put(JobConstants.USE_WHITELIST, useWhitelist);
		input.put(JobConstants.FORCE, forceRun);
		JobId jobId = m_scheduler.scheduleJob(BurninJob.class, input,
				r.getUser(), null, null);
		LOG.AUDIT("Burnin", jobId.toString(), r.getUser(), "Burnin initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Burnin job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void hwvalidation(final PaasResponse r, final String target, String type, boolean needPxe, boolean ignoreHistory, boolean preserve, boolean extended, String clean, String key, String lomIP)
			throws Exception{
		final JSONObject input = initInput(r, target, JobConstants.TYPE_GENERIC, null,
				target, target, null, false, null);
		input.put(JobConstants.TARGETS, target);		
		input.put(JobConstants.TYPE, type);
		input.put(JobConstants.NEED_PXE, needPxe);		
		input.put(JobConstants.IGNORE_HISTORY, ignoreHistory);
		input.put(JobConstants.LOG_KEY, key);
		input.put(StateConstants.NEW_LOM_IP, lomIP);
		if(preserve){
			input.put(JobConstants.PRESERVE_DATA, true);
		}else {
			input.put(JobConstants.PRESERVE_DATA, false);
		}
		if(extended){
			input.put(JobConstants.EXTENDED, true);
		}else {
			input.put(JobConstants.EXTENDED, false);
		}
		
		input.put(JobConstants.CLEAN, clean);
		
		JobId jobId = m_scheduler.scheduleJob(HWValidationJob.class, input,
				r.getUser(), null, null);		
		LOG.AUDIT("HWValidation", jobId.toString(), r.getUser(), "HWValidation initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("HWValidation job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void warmcacheAssetHealth(final PaasResponse r, final String asset, final String rack)
			throws Exception{
		final JSONObject input = initInput(r, asset, JobConstants.TYPE_GENERIC, null,
				asset, asset, null, false, null);
		input.put(JobConstants.TARGETS, asset);
		input.put(JobConstants.RACKID, rack);
		JobId jobId = m_scheduler.scheduleJob(WarmCacheAssetHealthJob.class, input, r.getUser(), null, null);		
		LOG.AUDIT("WarmCacheAssetHealth", jobId.toString(), r.getUser(), "WarmCacheAssetHealth job initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("WarmCacheAssetHealth job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void hardwareDiagnostics(final PaasResponse r, final String target, boolean inMinios)
			throws Exception{
		final JSONObject input = initInput(r, target, JobConstants.TYPE_GENERIC, null,
				target, target, null, false, null);
		input.put(JobConstants.TARGETS, target);		
		input.put(JobConstants.IN_MINIOS, inMinios);		
		JobId jobId = m_scheduler.scheduleJob(HardwareDiagnosticsJob.class, input, r.getUser(), null, null);		
		LOG.AUDIT("HardwareDiagnostics", jobId.toString(), r.getUser(), "HardwareDiagnostics job initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("HardwareDiagnostics job scheduled.");
		r.setId(jobId.toString());
	}

	public void sunsetApp(EntityResponse r, String id, final String label, 
			final String nugget, final String cos, 
			final String env, final String envlbl, 
			final String parent, final String numVMs, 
			final String odbid, final String reason) throws Exception {

		final JSONObject input = initInput(r, id, JobConstants.TYPE_APP, parent,
				label, id, cos, false, null);
		if (!JobUtil.acquireLock(r, id, false, true)) {
			return;
		}

		input.put(JobConstants.NUGGET_NAME, nugget);
		input.put(JobConstants.ENVIRONMENT_ID, env);
		input.put(JobConstants.ENVIRONMENT_LABEL, envlbl);
		input.put(JobConstants.APP_SERVICE_LABEL, label);
		input.put(JobConstants.VM_TARGETS, (StringUtils.isBlank(numVMs) ? "0" : numVMs));
		input.put(JobConstants.ODB_ID, odbid);
		input.put(JobConstants.REASON, reason);
		input.put(JobConstants.NAME, "sunset");
		LOG.INFO(this, String.format("Sunset service {User %s} {Service %s} {Targets %s} {Reason %s}",
				r.getUser(), label, id, reason));

		JobId jobId = m_scheduler.scheduleJob(SunsetJob.class, input,
				r.getUser(), id, null);
		JobUtil.advisoryLock(r, id, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Sunset", jobId.toString(), r.getUser(), "Sunset initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Sunset job scheduled for application service.");
		r.setId(jobId.toString());  
	}

	public void rebootKVM(EntityResponse r, String region, String zone, 
			String serverid, String ip) throws Exception {
		final JSONObject input = initInput(r, ip, JobConstants.KVM, zone,
				serverid, ip, null, false, null);

		String vmip = ip;
		if (ip.indexOf(',') > 0) {
			vmip = ip.substring(0, ip.indexOf(',')).trim();
		}

		if (!JobUtil.acquireLock(r, vmip, false, true)) {
			return;
		}
		input.put(JobConstants.SERVERID, serverid);
		input.put(JobConstants.REGION, region);
		input.put(JobConstants.ZONE, zone);
		input.put(JobConstants.IP, vmip);
		input.put(JobConstants.NODE_SERVER, vmip);
		LOG.INFO(this, String.format("Reboot KVM {User %s} {ServerId %s} {IP %s}", r.getUser(), serverid, vmip));
		JobId jobId = m_scheduler.scheduleJob(RestartKVMJob.class, input, 
				r.getUser(), vmip, null);
		JobUtil.advisoryLock(r, vmip, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Server", jobId.toString(), r.getUser(), "Reboot KVM");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Reboot KVM job scheduled.");
		r.setId(jobId.toString());
	}

	public void validateRack(EntityResponse r, String rackid, String taskid, String rackProfile,boolean ignoreLockCheck, boolean ignoreNetworkValidation, boolean emulateFailure) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		if(!ignoreLockCheck){
			if (!JobUtil.acquireLock(r, rackid, false, true)) {
				return;
			}
		}
		
		
		LOG.INFO(this, String.format("Validating rack {User %s} {ID %s}",
				r.getUser(), rackid));
		input.put(JobConstants.EXPAND_TARGETS, true);
		input.put(JobConstants.TASK_ID, taskid);
		if(StringUtils.isNotBlank(rackProfile)) {
			input.put(StateConstants.RACKPROFILE, rackProfile);
		}
		input.put(StateConstants.IGNORE_NETWORK_VALIDATION, ignoreNetworkValidation);
		input.put(StateConstants.EMULATE_FAILURE, emulateFailure);
		JobId jobId = m_scheduler.scheduleJob(ValidateRackJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("ValidateRack", jobId.toString(), r.getUser(), "ValidateRack initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ValidateRack job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void mafValidateRack(EntityResponse r, String rackid) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("Validating rack in MAF {User %s} {ID %s}", r.getUser(), rackid));
		JobId jobId = m_scheduler.scheduleJob(MAFRackValidationJob.class, input, r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("MafValidateRack", jobId.toString(), r.getUser(), "MAFRackValidation initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MAFRackValidation job scheduled.");
		r.setId(jobId.toString());
	}

	/*
	public void netdbsync(EntityResponse r, String rackid) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("Rack NetDB synch {User %s} {ID %s}",
				r.getUser(), rackid));
		JobId jobId = m_scheduler.scheduleJob(NetDbSyncJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("NetDBSync", jobId.toString(), r.getUser(), "NetDBSync initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("NetDBSync job scheduled.");
		r.setId(jobId.toString());
	}*/

	public void pxeRack(EntityResponse r, String rackid) throws Exception {

		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("PXEBooting all the assets in a rack {User %s} {ID %s}",
				r.getUser(), rackid));
		input.put(JobConstants.EXPAND_TARGETS, true);
		JobId jobId = m_scheduler.scheduleJob(PXEBootRackJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("PXEBootRack", jobId.toString(), r.getUser(), "PXEBootRack initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("PXEBootRack job scheduled.");
		r.setId(jobId.toString());
	}

	public void rackDeleteComputes(EntityResponse r, String rackid) throws Exception {

		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		LOG.INFO(this, String.format("Deleting all the computes of assets in a rack {User %s} {ID %s}",
				r.getUser(), rackid));
		input.put(JobConstants.EXPAND_TARGETS, true);
		JobId jobId = m_scheduler.scheduleJob(DeleteComputesRackJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("DeleteComputesRack", jobId.toString(), r.getUser(), "DeleteComputesRack initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("DeleteComputesRack job scheduled.");
		r.setId(jobId.toString());
	}

	public boolean getReparoJobStatus(PaasResponse r, String jobid) {
		try {
			JobStatus jobstatus = JobsManager.getInstance().details(jobid, SchedulerManager.StatusDetailLevel.ALL, 0, 50);
			if (jobstatus == null) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job does not exist in Reparo for job " + jobid);
				return false;
			}

			String execstatus = jobstatus.getExecutionStatus().toString();
			if ("SCHEDULED".equals(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ACCEPTED);
				r.getStatus().setMessage("Reparo Job " + jobid + " scheduled");
				return true;
			}

			if ("RUNNING".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.INPROGRESS);
				r.getStatus().setMessage("Reparo Job " + jobid + " running");
				return true;
			}

			if ("PAUSED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job is paused in Reparo for job " + jobid);
				return false;
			}

			if ("CANCELLED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Job is cancelled in Reparo for job " + jobid);
				return false;
			}

			if ("COMPLETED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("Reparo Job " + jobid + " completed");
				return true;
			}

			if ("COMPLETED".equals(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.OK);
				r.getStatus().setMessage("IAAS Job completed");
			}

			if ("FAILED".equalsIgnoreCase(execstatus)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);  
				JsonNode json = JacksonUtil.readValue(jobstatus.getResult(), JsonNode.class);
				r.getStatus().setMessage(json.get("reason").asText());
				return true;//return true here to diff with other kind of failures as execution process completed
			} 

			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Unknown status from Reparo while checking status for job " + jobid);
			return false;
		} catch (Exception e) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failure check status via Reparo [" + jobid + "]: " + e.getMessage());
			LOG.ERROR(this, e, "Failure check status via Reparo: " + jobid+" exception is "+e.toString());
			return false;
		}
	}

	public void fixFaultDomain(final PaasResponse r, final String rackid, boolean dryRun) throws Exception {

		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid, rackid, rackid, null, false, null);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		if(dryRun){
			input.put("dryrun", dryRun);
		}
		input.put(JobConstants.EXPAND_TARGETS, true);
		LOG.INFO(this, String.format("Fix Fault Domain {User %s} {ID %s} ", r.getUser(), rackid));
		JobId jobId = m_scheduler.scheduleJob(FixFaultDomainJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Rack Fault Domain Fixer", jobId.toString(), r.getUser(),
				"Add fault domain for assets in the rack containing a node server");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Fault Domain Fixer Scheduled For : " + rackid);
		r.setId(jobId.toString());
	}

	public JSONObject retrieveJobInput(final JobsResponse r) throws Exception {
		final JobId jobId = m_scheduler.jobIdFromString(r.getId());
		JobId rerunJob = null;
		JobStatusDetails jobDetails = getJobDetails(jobId,
				SchedulerManager.StatusDetailLevel.FINE);

		final JobStatus jobStatus = getJobStatus(jobDetails);

		if (jobStatus == null ) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Job not found: " + r.getId());
			return null;
		}
		final ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
		JSONObject jsonInput = (JSONObject) JobUtils.jsonFromText(jobStatus.getJobInput());
		return jsonInput;
	}
	public void rerunJob(final JobsResponse r, final String userInput) throws Exception {
		final JobId jobId = m_scheduler.jobIdFromString(r.getId());
		if (JobsManager.getInstance().isCronJob(jobId)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Re-run a cron job is not supported: " + r.getId());
			return;
		}

		JobId rerunJob = null;
		JobStatusDetails jobDetails = getJobDetails(jobId,
				SchedulerManager.StatusDetailLevel.FINE);

		final JobStatus jobStatus = getJobStatus(jobDetails);

		if (jobStatus == null ) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Job not found: " + r.getId());
			return;
		}
		final ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
		JSONObject jsonInput = (JSONObject) JobUtils.jsonFromText(jobStatus.getJobInput());

		if (!jsonInput.containsKey(JobConstants.ID)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(jobId.toString()+"; cannot rerun this just yet! Unable to identify a target");
			return;
		}

		String id = jsonInput.getString(JobConstants.ID);
		if (!JobUtil.acquireLock(r, id, false, true)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Unable to aquire lock on: " + id + 
					". A different job is possibly in progress on this target");
			return;
		}

		if (!ExecutionStatus.RUNNING.equals(executionStatus) 
				&& !ExecutionStatus.SCHEDULED.equals(executionStatus)
				&& !ExecutionStatus.CANCEL_IN_PROGRESS.equals(executionStatus)) {
			LOG.INFO(this, String.format("{%s} Job is in %s state, will attempt to rerun.",
					r.getId(), jobStatus.getExecutionStatus()));

			rerunJob = m_scheduler.rerunJob(jobId, r.getUser(), id, userInput);
			JobUtil.advisoryLock(r, id, rerunJob, CacheManager.ADVISORYLOCK_TIMEOUT);

		} else {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(jobId.toString()+" is " +executionStatus.value()+"; cannot rerun this just yet!");
			return;
		}

		if (rerunJob != null) {
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Rerun job scheduled.");
			r.setId(rerunJob.toString());
		} else {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to schedule a rerun of "+jobId.toString());

		}

	}

	public void reassignCronJob(final JobsResponse r, String targetHost) throws Exception {
		final JobId jobId = m_scheduler.jobIdFromString(r.getId());
		if (!JobsManager.getInstance().isCronJob(jobId)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Only cron job is supported: " + r.getId());
			return;
		}

		if (StringUtils.startsWith(StringUtils.substringBefore(jobId.getName(), "."),
				WorkflowSharkJob.class.getSimpleName())) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Workflow shark job is not supported: " + r.getId());
			return;
		}

		if (StringUtils.isBlank(targetHost)) {
			targetHost = PaasContext.getFQDN();
		}

		JobId rescheduleJobId = null;
		JobStatusDetails jobDetails = getJobDetails(jobId, SchedulerManager.StatusDetailLevel.FINE);
		final JobStatus jobStatus = getJobStatus(jobDetails);
		if (jobStatus == null) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Job not found: " + r.getId());
			return;
		}

		String jobRunsOnHost = jobDetails.getJobStateData().getRunsOnHost();
		if (!PaasContext.isDev() && StringUtils.equals(targetHost, jobRunsOnHost)) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(String.format("Targethost[%s] equals with host that the job is running on: %s",
					targetHost, r.getId()));
			return;
		}

		final ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
		if (ExecutionStatus.CANCELLED.equals(executionStatus) || ExecutionStatus.RUNNING.equals(executionStatus)
				|| ExecutionStatus.SCHEDULED.equals(executionStatus)) {
			LOG.INFO(this, String.format("{%s} Job is in %s state, will attempt to reassign.", r.getId(),
					jobStatus.getExecutionStatus()));

			JSONObject jobInputs = (JSONObject) jobDetails.getJobStateData().getJsonInput();
			String cronJobName = jobInputs.getString("id");
			if (StringUtils.isBlank(cronJobName)) {
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.getStatus().setMessage("Failed to get the cron job name by: " + jobId.toString());
				return;
			}

			if (!ExecutionStatus.CANCELLED.equals(executionStatus)) {
				// Check running status
				if (PaasContext.isDev()) {
					jobRunsOnHost = "localhost";
				}
				final String url = "http://" + jobRunsOnHost + ":8080/reparo/jobs/checkJobRunningStatus/"
						+ URLEncoder.encode(jobId.toString(), "UTF-8");
				String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
				String resp = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, null, null, null, null,
						tfToken, null,
						NetworkUtil.CHECK_TIMEOUT, true);

				if (resp != null) {
					JSONObject result = JacksonUtil.readValue(resp, JSONObject.class);
					if (result.containsKey("jobId") && result.containsKey("status")) {
						Boolean running = result.getBoolean("status");
						if (running) {
							r.getStatus().setStatusCode(PaasStatus.ERROR);
							r.getStatus().setMessage(String.format("Job is running right now: %s, please retry later",
									jobId.toString()));
							return;
						}
					}
				}

				m_jobsCronManager.unschedule(jobId, r.getUser());

				// Wait for CANCELLED
				Integer retryCount = 10;
				while (retryCount > 0) {
					retryCount--;
					if (getExecutionStatus(jobId) == ExecutionStatus.CANCELLED) {
						break;
					}
					if (retryCount == 0) {
						r.getStatus().setStatusCode(PaasStatus.ERROR);
						r.getStatus().setMessage("Timeout to wait the status becomes CANCELLED: " + jobId.toString());
						return;
					}
					Thread.sleep(1000);
				}
			}

			if (PaasContext.isDev()) {
				targetHost = "localhost";
			}

			final String url = "http://" + targetHost + ":8080/reparo/jobs/scheduleCronJob/" + cronJobName + "/"
					+ r.getUser();
			final JSONObject requestEntity = new JSONObject();
			final StringEntity strEntity = new StringEntity(requestEntity.toString(), "UTF-8");
			strEntity.setContentType("application/json");
			String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
			String resp = NetworkUtil.perform(url, strEntity, NetworkUtil.OpType.POST, null, null, null, null,
					tfToken, null, NetworkUtil.POST_TIMEOUT, true);

			if (resp != null) {
				JSONObject result = JacksonUtil.readValue(resp, JSONObject.class);
				if (result.containsKey("jobId")) {
					rescheduleJobId = JobId.createFromString(result.getString("jobId"));
				}
			}
		} else {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage(
					jobId.toString() + " is " + executionStatus.value() + "; cannot reassign this just yet!");
			return;
		}

		if (rescheduleJobId != null) {
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Job reassigned.");
			r.setId(rescheduleJobId.toString());
		} else {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Failed to reassign " + jobId.toString());

		}
	}

	private ExecutionStatus getExecutionStatus(JobId jobId) throws Exception {
		JobStatusDetails jobDetails = getJobDetails(jobId, SchedulerManager.StatusDetailLevel.FINE);
		final JobStatus jobStatus = getJobStatus(jobDetails);
		if (jobStatus == null) {
			return ExecutionStatus.UNKNOWN;
		}

		final ExecutionStatus executionStatus = jobStatus.getExecutionStatus();
		return executionStatus;
	}

	public void configureTOR(final PaasResponse r, final String ticketid, final ConfigureTORRequest request, final String rackid ) throws Exception {

		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid, rackid, rackid, null, false, null);
		if (!StringUtils.isBlank(ticketid)) {
			input.put(JobConstants.TICKET_ID, ticketid);
		}

		if(request == null || request.getSwitchInfo() == null) {
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Configuration Payload empty or does not contain switch information");
			return;
		}
		//spothanis: is lock check required? cause rack is not the main target
		Map<String, ConfigureTORJobData> switchConfig = new HashMap<String, ConfigureTORJobData>();

		for ( IndividualSwitchInfo switchInfo: request.getSwitchInfo() ) {

			ConfigureTORJobData ctjd = new ConfigureTORJobData(switchInfo.getConsoleSwitch(), 
					switchInfo.getConsolePort(), 
					TORConfigPayloadUtils.getDistributionSwitch(switchInfo), switchInfo.getSwitchType());

			switchConfig.put(switchInfo.getSwitchName(), ctjd);	
		}

		String jsonSwitchConfig = null;
		try {

			Gson gson = new Gson();
			jsonSwitchConfig = gson.toJson(switchConfig);

		} catch (Exception e) {
			LOG.ERROR(e, "Unable to serialize switch config");
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.getStatus().setMessage("Unable to serialize switch config requried for job");
			return;
		}

		if( jsonSwitchConfig != null ) {
			input.put(JobConstants.SWITCH_CONFIG_MAP, jsonSwitchConfig);
		}
		input.put(JobConstants.CONFIGURE_SWITCH, "true");
		LOG.INFO(this, String.format("Configuring all TORs in rack"
				+rackid));
		input.put(JobConstants.EXPAND_TARGETS, true);
		JobId jobId = m_scheduler.scheduleJob(ConfigureTORsJob.class, input, 
				r.getUser(), rackid, null);
		LOG.AUDIT("ConfigureTORs", jobId.toString(), r.getUser(), "ConfigureTORs initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("ConfigureTORs job scheduled.");
		r.setId(jobId.toString());
	}

	/*
	public void addcapacity(EntityResponse r, 
			final String count, final String az, final String cell, final String vpc, 
			final String flavor, final String sku, final String method, final String assets, final String rack,
			final String hosts, final String jsonInput, final boolean dryrun, final String osprofile, final String profilever) throws Exception{

		final JSONObject input = initInput(r, az, JobConstants.AVAILABILITY_ZONE, az,
				az, az, null, false, null);
		input.put(JobConstants.HOST_COUNT, count);
		input.put(JobConstants.AVAILABILITY_ZONE, az);
		input.put(JobConstants.AZ_CELL, cell);
		input.put(JobConstants.VPC, vpc);
		input.put(JobConstants.FLAVOR, flavor);
		input.put(JobConstants.SKU, sku);
		if(StringUtils.isBlank(method)){
			input.put(JobConstants.METHOD, PaasContext.getProperty("phantom.capadd.provisioning.default"));
		} else {
			input.put(JobConstants.METHOD, method);
		}
		if(!StringUtils.isBlank(assets)){
			input.put(JobConstants.ASSETS, assets);
		}
		if (!StringUtils.isBlank(rack)) {
			input.put(JobConstants.RACKID, rack);
		}
		if (!StringUtils.isBlank(hosts)) {
			input.put(JobConstants.HOSTS, hosts);
		}

		input.put(JobConstants.DRYRUN, dryrun);
		if (StringUtils.isNotBlank(jsonInput)) {
			input.put(JobConstants.INPUT, jsonInput);
		}
		if (!StringUtils.isBlank(osprofile)) {
			input.put(JobConstants.OSPROFILE, osprofile);
			if (!StringUtils.isBlank(profilever)) {
				input.put(JobConstants.VERSION, profilever);
			}
		}

		LOG.INFO(this, String.format("Cap-add service {User %s} {AZ %s}",
				r.getUser(), az));

		JobId jobId = m_scheduler.scheduleJob(AddCapacityJob.class, input, 
				r.getUser(), az, null);
		JobUtil.advisoryLock(r, az, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("AddCapacity", jobId.toString(), r.getUser(), "AddCapacity initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("AddCapacity job scheduled.");
		r.setId(jobId.toString());  
	}*/

	/*
	public void rebalanceHypervisors(EntityResponse r, double lowerLimit,
			double upperLimit, int count, List<String> targets) throws Exception{

		Set<String> uniqueTgts = new HashSet<String>();
		if (targets == null || targets.size() == 0) {
			if (targets == null){
				targets = new ArrayList<String>();
			}
			EntityResult er = RASManager.getInstance().getHotHypervisorList(String.valueOf(lowerLimit), 
					String.valueOf(upperLimit), count);
			if (er != null && er.getResult() != null && er.getResult().size() > 0) {
				for (Entity entry: er.getResult()){
					Validate.isTrue(Validator.isFQDN(entry.getName()), "Not a valid fqdn");
					uniqueTgts.add(entry.getName());
				}
			} else {
				LOG.INFO(this, "No targets found within given range");
				return;
			}
		} else {
			uniqueTgts.addAll(targets);
		}

		StringBuilder sb = new StringBuilder();
		for (String entry: uniqueTgts) {
			sb.append(entry+",");
		}
		JSONObject input = null;
		String idkey = "";
		if (targets.size() == 1) {
			EntityResult sresult = IndexManager.getInstance().find(r.getSource(),
					"server:"+targets.get(0), 1, false);
			if (sresult != null && sresult.getSingle() != null) {
				Entity nodeServer = sresult.getSingle();
				input = initInput(r, nodeServer.get(StateConstants.ASSETID), 
						JobConstants.TYPE_ASSET, nodeServer.get(StateConstants.RACKID),
						nodeServer.get(StateConstants.ASSETID), 
						targets.get(0), null, false, null);
				idkey = nodeServer.get(StateConstants.ASSETID);
			}

		} else {
			input = initInput(r, "Hypervisor", JobConstants.TYPE_GENERIC, "Hypervisor",
					"Hypervisor", sb.toString().substring(0,sb.length()-1), null, false, null);
		}

		input.put(JobConstants.ASSETSTATUS, StateServerUtil.ASSETSTATUS.decommed);
		input.put(JobConstants.LBENABLE, false);
		JobId jobId = m_scheduler.scheduleJob(HypervisorRebalancingJob.class, input, 
				r.getUser(), idkey, null);

		LOG.AUDIT("HypervisorRebalancing", jobId.toString(), r.getUser(), "HypervisorRebalancing initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("HypervisorRebalancing job scheduled.");
		r.setId(jobId.toString());  		
	}*/

//	
//	public void fixC3Hypervisor(final PaasResponse r, final String assetid, final String rackid,
//								final String cos, final String targets, final String nodeServer,
//								final String ipaddress, final String nodeServerType, final String reason, boolean dryrun,
//								String mac, String manufacturer, String bmcip, String healthstatus, Boolean acquireLock) throws Exception {
//
//		//CLCM 3725 stop blocking HV reboot for the asset on seeDetail status
//		/*if (StringUtils.isNotBlank(healthstatus)
//				&& healthstatus.equalsIgnoreCase(AssetHealthStatus.seedetail.toString())) {
//			r.getStatus().setMessage("decline remediation request as asset is in seedetail status");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			return;
//		}*/
//		LCMState currentState = LifeCycleManager.getInstance().getLCMState(assetid,false,false);
//		if(LCMState.InRepair.equals(currentState)){
//			r.getStatus().setMessage("decline remediation request as asset is in repair");
//			LOG.INFO(this, "decline remediation request as asset is in repair for " + assetid);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			return;
//		}
//
//		//check if the asset is already under SACHECK
//		//tobe uncommented as soon as the SACHECK is cleanned and properly used
//		/*Entity nodeServerEntity = StateServer.getInstance().nodeServerLogicalOnAsset(assetid,
//				StateServer.SOURCE.DEFAULT).getFirst();
//		if(StringUtils.equalsIgnoreCase(LifeCycleManager.AdminStatus.SACHECK.toString(),nodeServerEntity.get(StateConstants.ADMIN_STATUS))&&
//				StringUtils.equalsIgnoreCase(StateServerUtil.HEALTHSTATUS.Healthy.name(),healthstatus)){
//			r.getStatus().setMessage("decline remediation request as asset is in SACHECK");
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			return;
//		}*/
//		String ticketId = TraceAndSnowService.getService().findOpenTicketForAsset(assetid);
//		if(StringUtils.isNotBlank(ticketId)){
//			//if there is already a ticket openned then skip this job
//			r.getStatus().setMessage("decline remediation request as asset is in repair : "+ticketId);
//			r.getStatus().setStatusCode(PaasStatus.ERROR);
//			return;
//		}
//
//		/*
//		 * check if the daily thredshold has been exceeded
//		 * */
//		int count = getJobCount(assetid,0,"FixC3HypervisorJob","completed");
//		if(PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.asset",3)<count){
//			//check if there is any pending nova delete request
//			String region = PhantomManager.getInstance().hypervisorInfo(nodeServer).getAz();
//			if (StringUtils.isBlank(region)) {
//				region = StateServer.getInstance().getAZThroughVCluster(assetid);
//			}
//			region = region.toLowerCase();
//			NovaRegionInfoExtention regionInfo = new NovaRegionInfoExtention(region);
//
//			if(regionInfo!=null){
//				regionInfo.refreshToken();
//
//				List<Entity> vms = StateServer.getInstance().virtualMachinesOnServer(nodeServer,StateServer.SOURCE.DEFAULT).getResult();
//				boolean hasDeletingVMs=false;
//				for(Entity vm : vms){
//					try{
//						String uuid = vm.get("uuid");
//						JSONObject showResult = regionInfo.getNovaShowResult(uuid,regionInfo.getToken());
//						String taskStatus = regionInfo.getNovaVMTaskStatusFromJSONObject(showResult);
//						if(StringUtils.equalsIgnoreCase("deleting",taskStatus)){
//							LOG.INFO(this,"VM "+uuid+" is in deleting status, trigger FixC3HypervisorJob");
//							hasDeletingVMs=true;
//							break;
//						}
//					}catch(Exception e){
//						//ignore error in case nova is out of service/no response
//						continue;
//					}
//
//				}
//				if(!hasDeletingVMs){
//					LOG.INFO(this,"Daily thredshold of FixC3Hypervisor has exceeded for asset "+assetid+" : "+count+"/"+PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.asset",3));
//					return;
//				}
//			}else{
//				LOG.INFO(this,"Daily thredshold of FixC3Hypervisor has exceeded for asset "+assetid+" : "+count+"/"+PaasContext.getIntProperty("fixC3Hypervisor.maxjobs.asset",3));
//				return;
//			}
//		}
//
//		Boolean skipC3MigrationNotification = false;
//		int offBoardJobCount = getJobCount(assetid,1,"OffBoardJob",null);
//
//		LOG.INFO(this,"currentState "+currentState);
//		LOG.INFO(this,"FixAssetJob "+offBoardJobCount);
//
//		if((LCMState.Error.equals(currentState)||
//                LCMState.NoManaged.equals(currentState))&&
//				offBoardJobCount>0){
//			// if the hypervisor is in remediation flow and already triggered FixAssetJob yesterday,
//			// then skip user notification
//			skipC3MigrationNotification=true;
//		}
//
//		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
//				assetid, assetid, cos, false, null);
//
//		if(acquireLock){
//			if (!JobUtil.acquireLock(r, assetid, false, true)) {
//				return;
//			}
//		}
//		
//		if (!StringUtils.isBlank(nodeServer)) {
//			input.put(JobConstants.NODE_SERVER, nodeServer);
//			input.put(JobConstants.NODE_SERVER_IP, ipaddress);
//			input.put(JobConstants.COMPUTE_IP, ipaddress);
//			input.put(JobConstants.FQDN, nodeServer);
//			input.put(JobConstants.MAC, mac);
//			input.put(JobConstants.MANUFACTURER, manufacturer);
//			input.put(JobConstants.BMC_IP, bmcip);
//			input.put(JobConstants.REBOOT_SKIP_PINGCHECK, Boolean.TRUE);
//			input.put(JobConstants.VALIDATE_SERVER_PING_CHECK_RETRY, true);
//			input.put(JobConstants.HEALTHSTATUS,healthstatus);
//			input.put(JobConstants.MIGRATE_C3_HYPERVISOR_SKIP_NOTIFICATION,skipC3MigrationNotification);
//		}
//
//		if(dryrun) {
//			input.put(JobConstants.DRYRUN, dryrun);
//		}
//
//		if (StringUtils.isNotBlank(reason)){
//			input.put(JobConstants.REASON, reason);
//		}
//
//		LOG.INFO(this, String.format("FixC3Hypervisor {User %s} {Targets %s}",
//				r.getUser(), targets));
//
//		JobId jobId = m_scheduler.scheduleJob(FixC3HypervisorJob.class, input,
//				r.getUser(), assetid, null);
//		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_FIXC3HYPERVISOR_TIMEOUT);
//		LOG.AUDIT("FixC3Hypervisor", jobId.toString(), r.getUser(),
//				"FixC3Hypervisor Initiated");
//		r.getStatus().setStatusCode(PaasStatus.OK);
//		r.getStatus().setMessage("FixC3Hypervisor job scheduled.");
//		r.setId(jobId.toString());
//	}

	public int getJobCount(String assetid, int daysAgo, String jobName,String jobtype) {
		int count = 0;
		Calendar calendar = Calendar.getInstance();
		calendar.add(Calendar.DAY_OF_MONTH, -1*daysAgo);
		calendar.set(Calendar.SECOND,0 );
		calendar.set(Calendar.MINUTE,0 );
		calendar.set(Calendar.HOUR_OF_DAY,0 );
		Date startDate = calendar.getTime();
		try{
			LOG.INFO(this,"Asset id "+ assetid);
			JobsResult jobsResult = jobs(assetid,SchedulerManager.StatusDetailLevel.JOB_SUMMARY,
					startDate,null,
					0,200,
					null,
					jobtype,
					jobName,null,true);
			count = jobsResult.getResult().size();
			LOG.INFO(this,"Total job number "+ jobsResult.getResult().size());

		}catch(Exception ex){
			LOG.ERROR(this,"Error occured during the retrieving of FixC3HypervisorJob history, error "+ex.getMessage());
		}
		return count;
	}

	public void powerReading(final PaasResponse r, List<String> targets) throws Exception {
		final JSONObject input = initInput(r,"",JobConstants.TYPE_GENERIC,
				"","",null,null,false,
				"");


		JSONArray assetList = new JSONArray();
		assetList.addAll(targets);

		LOG.INFO(this, String.format("PowerReading {User %s} ",
				r.getUser(), targets.toString(), assetList.toString()));

		input.put(JobConstants.ASSETS,assetList);

		JobId jobid = m_scheduler.scheduleJob(PowerReadingJob.class, input, r.getUser(), null,null);

		LOG.AUDIT("PowerReading","",r.getUser(),"PowerReading initiated");

		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("PowerReading job scheduled");
		r.setId(jobid.toString());
	}

	/*
	public void windowsCompaction(final PaasResponse r, String app, String targets) throws Exception {
		if(StringUtils.isNotBlank(targets)){
			if (!JobUtil.acquireLock(r, app, false, true)) {
				r.getStatus().setMessage("Lock already acquired on the app: "+app+". WindowsCompaction job could not be scheduled.");
				r.setId(null);
				return;
			}
			final JSONObject input = initInput(r, app, JobConstants.TYPE_APP, app, app, app, null, false, "DL-eBay-Cloud-Remediation@corp.ebay.com");
			input.put(JobConstants.APP_NAME, app);
			input.put(JobConstants.V3_TARGETS, targets);
			JobId jobId = m_scheduler.scheduleJob(WindowsCompactionJob.class, input, 
					r.getUser(), app, null);
			JobUtil.advisoryLock(r, app, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
			LOG.AUDIT("WindowsCompaction", jobId.toString(), r.getUser(), "WindowsCompaction initiated");
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("WindowsCompaction job scheduled.");
			r.setId(jobId.toString());  
		}
	}*/
	
	/*
	public void unpingableC3VMJob(final PaasResponse r) throws Exception {
		final JSONObject input = initInput(r, "unpingablec3vm", "UnpingableC3VM", "unpingablec3vm", 
				"unpingablec3vm", "unpingablec3vm", null, false, null);
		LOG.INFO(this, String.format("UnpingableC3VMJob {User %s} {ID %s} {Target %s}",
				r.getUser(), "", ""));
		JobId jobId = m_scheduler.scheduleJob(UnpingableC3VMJob.class, input, 
				r.getUser(), "", null);
		LOG.AUDIT("UnpingableC3VMJob", jobId.toString(), r.getUser(),"UnpingableC3VMJob initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("UnpingableC3VMJob scheduled.");
		r.setId(jobId.toString());
	}*/

	/**
	 * C3 Hypervisor Registration 
	 * @author wennhe
	 * @param r
	 * @param json
	 * @param az
	 * @param	isRemediationMap	
	 * @throws Exception 
	 */
	/*
	public void regDrift(final String fqdn, final PaasResponse r, final String json_val, final Map<C3Drift, Boolean> isRemediationMap) throws Exception {
		JSONObject drift_json = null;
		try {
			drift_json = JSONObject.fromObject(json_val);
		} catch (Exception e) {
			String msg = "Failed to instantiate json object from input json:" + json_val + " for hypervisor[fqdn:" + fqdn + "].\n" + e.getMessage();
			LOG.ERROR(JobsManager.class, msg);
			return ;
		}
		exeC3DriftJob(r, json_val, fqdn, drift_json.getString("az"), isRemediationMap);
	}*/

	/*
	public void vmRemediation(final String uuid, final String ip, final String az, String action, String detail,final PaasResponse res) throws Exception {
		VmRemediationTask task = new VmRemediationTask();
		action = action.toLowerCase().trim();
		boolean needCheck = task.needCheckHv(action);
		if (needCheck) {
			LOG.INFO(JobsManager.class, "vm "+ action + " need check before job schedule");
			EntityResult indexResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),"kvm:" + ip, 1, false);
			String hypervisorFqdn = null;
			if (indexResult.getTotalNum()==1) {
				Entity nodeserver = indexResult.getSingle();
				hypervisorFqdn = nodeserver.get(StateConstants.SERVERNAME);
				String assetId = nodeserver.get(StateConstants.ASSETID);
				String rackId = nodeserver.get(StateConstants.RACKID);
				res.setLabel(assetId);
				res.setParentId(rackId);
			}
			if (StringUtils.isBlank(hypervisorFqdn)) {
				indexResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),"vm:" + ip, 1, false);
				if (indexResult.getTotalNum()==1) {
					Entity nodeserver = indexResult.getSingle();
					hypervisorFqdn = nodeserver.get(StateConstants.SERVERNAME);
					String assetId = nodeserver.get(StateConstants.ASSETID);
					String rackId = nodeserver.get(StateConstants.RACKID);
					res.setLabel(assetId);
					res.setParentId(rackId);
				}
			}
			if (StringUtils.isBlank(hypervisorFqdn)) {
				indexResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),"server:" + ip, 1, false);
				if (indexResult.getTotalNum()==1) {
					Entity nodeserver = indexResult.getSingle();
					hypervisorFqdn = nodeserver.get(StateConstants.SERVERNAME);
					String assetId = nodeserver.get(StateConstants.ASSETID);
					String rackId = nodeserver.get(StateConstants.RACKID);
					res.setLabel(assetId);
					res.setParentId(rackId);
				}
			}
			LOG.DEBUG(this, "Cannot find the Vm " + ip + " from Index");
			if (StringUtils.isBlank(hypervisorFqdn)) {
				String region = az.substring(0, 3);
				Server server = NovaManager.getInstance().getServer(region, az, uuid);
				hypervisorFqdn = server.getExtendedAttributes().get().getHypervisorHostName();
				if (StringUtils.isBlank(hypervisorFqdn))
					throw new NullPointerException("Hypervisor missing for vm " + ip + ".");
			}
			if(!JobUtil.acquireLock(res, hypervisorFqdn, false, true)) {
				String errMessage = "Failed locking resource: " + hypervisorFqdn + " " + res.getStatus().getMessage();
				res.getStatus().setErrorMessage(errMessage);
				res.getStatus().setMessage(errMessage);
				res.getStatus().setStatusCode(PaasStatus.ERROR);
				res.setId("None");
				return;
			}
		}
		if(!JobUtil.acquireLock(res, uuid, false, true)) {
			String errMessage = "Failed locking resource: " + uuid + " " + res.getStatus().getMessage();
			res.getStatus().setErrorMessage(errMessage);
			res.getStatus().setMessage(errMessage);
			res.getStatus().setStatusCode(PaasStatus.ERROR);
			res.setId("None");
			return;
		}
		EntityResult vmResult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "vm:"+ip, 1, false);
		String targetAssetid;

		if(null != vmResult && vmResult.getTotalNum() == 1){
			Entity vm = vmResult.getSingle();
			targetAssetid = vm.get(StateConstants.ASSETID);

		}else{
			targetAssetid = StateServer.getInstance().getAssetForVm("Uuid-"+uuid);
		}
		
		final JSONObject input = initInput(res, ip,JobConstants.UUID, null, uuid, uuid, null, false, null);
		input.put(JobConstants.IP, ip);
		input.put(JobConstants.ACTION, action);
		input.put(JobConstants.UUID, uuid);
		input.put(JobConstants.AVAILABILITY_ZONE, az);
		input.put(JobConstants.PAAS_RESPONSE, res);
		input.put(JobConstants.DETAILS, detail);
		input.put(JobConstants.ASSET, null != targetAssetid ? targetAssetid: ip);
		input.put("az", az);
		
		String fqdn = StateServer.getInstance().getVmFqdn(uuid);
		if(StringUtils.isBlank(fqdn)) {
			fqdn = ip;
		}
		JobId jobId = m_scheduler.scheduleJob(DownVmRemediationJob.class, input, res.getUser(), fqdn, null);
		JobUtil.advisoryLock(res, uuid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.DEBUG("Down vm remediation", "Down vm remediation job " + jobId.toString() + " initiated");
		res.getStatus().setStatusCode(PaasStatus.OK);
		res.getStatus().setMessage("Down vm remediation job scheduled.");
		res.setId(jobId.toString());
		LOG.DEBUG(JobsManager.class, "Down vm remediation job[id:" + jobId + "] scheduled.");
	}*/

	/**
	 * schedule the job for c3 hypervisor registration drift remediation.
	 * @author wennhe
	 * @param r
	 * @param json
	 * @param az
	 * @throws Exception
	 */	
//	private void exeC3DriftJob(final PaasResponse r, final String json, final String fqdn, final String az,
//			Map<C3Drift, Boolean> isRemediationMap) throws Exception {
//		if (!StringUtils.isBlank(json)) {
//			if (StringUtils.isEmpty(json)) {
//				LOG.ERROR(JobsManager.class, "json of hypervisor[fqdn:" + fqdn + "]is null so C3"
//						+ " Hypervisor registration drift remediation job could not be scheduled.");
//				return;
//			}
//			EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
//					"server:" + fqdn, 1, false);
//			String assetId = null;
//			if (result.getTotalNum() == 1) {
//				Entity nodeserver = result.getSingle();
//				assetId = nodeserver.get(StateConstants.ASSETID);
//			}
//			if (StringUtils.isEmpty(assetId)) {
//				throw new NullPointerException("The Asset id is null!");
//			}
//			final JSONObject input = initInput(r, fqdn, JobConstants.TYPE_ASSET, assetId, null, json, null, false, null);
//			input.put(JobConstants.REMEDIATE_C3_HYPERVISOR_DRIFT_JSON, json);
//			input.put(JobConstants.REMEDIATE_C3_HYPERVISOR, fqdn);
//			if (StringUtils.isEmpty(az)) {
//				LOG.ERROR(JobsManager.class, "az is null of hypervisor[fqdn:" + fqdn + "] so C3 "
//						+ "Hypervisor registration drift remediation job could not be scheduled.");
//				return;
//			}
//			input.put(JobConstants.AVAILABILITY_ZONE, az);
//			if (isRemediationMap == null || isRemediationMap.isEmpty()) {
//				LOG.ERROR(JobsManager.class, "isRemediation table is null of hypervisor[fqdn:" + fqdn
//						+ "] so C3 Hypervisor registration drift remediation job could not be scheduled.");
//				return;
//			}
//			JSONObject isRemediationJson = new JSONObject();
//			Iterator<Entry<C3Drift, Boolean>> it = isRemediationMap.entrySet().iterator();
//			while (it.hasNext()) {
//				Entry<C3Drift, Boolean> entry = it.next();
//				isRemediationJson.put(entry.getKey().getName(), entry.getValue());
//			}
//			input.put(JobConstants.REMEDIATE_DRIFT_TABLE, isRemediationJson);
//			/** schedule the job */
//			JobId jobId = m_scheduler.scheduleJob(RegDriftJob.class, input, r.getUser(), az, null);
//			JobUtil.advisoryLock(r, json, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
//			LOG.AUDIT("Hypervisor Registration Drift", jobId.toString(), r.getUser(), "Hypervisor "
//					+ "registration drift remediation job initiated");
//			r.getStatus().setStatusCode(PaasStatus.OK);
//			r.getStatus().setMessage("Hypervisor Registration Drift job scheduled.");
//			r.setId(jobId.toString());
//			LOG.INFO(JobsManager.class, "job scheduling for hypervisor[fqdn:" + fqdn + "] is "
//					+ "done! the job with id:" + jobId + " has been scheduled.");
//		} else {
//			LOG.ERROR(JobsManager.class, "The input json of reg drift for hypervisor[fqdn:" + fqdn
//					+ "] is null so C3 Hypervisor registration drift remediation job could not be " + "scheduled.");
//			return;
//		}
//	}

	public void markTechRefresh(final PaasResponse r, final String rackid, String reason,
			String ticketid,String emailNotify,boolean markRackTechrefresh, boolean markEmptyAssetTechrefreshOnly) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, emailNotify);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		input.put(JobConstants.RACKID, rackid);
		input.put(JobConstants.REASON, reason);
		input.put(JobConstants.CR_TICKET, ticketid);
		input.put(JobConstants.MARK_RACK_TECH_REFRESH, markRackTechrefresh);
		input.put(JobConstants.MARK_EMPTYASSET_TECHREFRESH_ONLY, markEmptyAssetTechrefreshOnly);

		LOG.INFO(this, String.format("MarkTechRefreshJob {User %s} {Rack %s}", r.getUser(), rackid));

		JobId jobId = m_scheduler.scheduleJob(MarkTechRefreshJob.class, input, r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("MarkTechRefresh", jobId.toString(), r.getUser(), "MarkTechRefresh Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MarkTechRefresh job scheduled.");
		r.setId(jobId.toString());
	}
	
	public void markTechRefreshToHealthy(final PaasResponse r, final String rackid, String reason,
			String ticketid,String emailNotify) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, emailNotify);
		if (!JobUtil.acquireLock(r, rackid, false, true)) {
			return;
		}
		input.put(JobConstants.RACKID, rackid);
		input.put(JobConstants.REASON, reason);
		input.put(JobConstants.CR_TICKET, ticketid);

		LOG.INFO(this, String.format("MarkTechRefreshToHealthy {User %s} {Rack %s}", r.getUser(), rackid));

		JobId jobId = m_scheduler.scheduleJob(MarkTechRefreshToHealthyJob.class, input, r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("MarkTechRefreshToHealthy", jobId.toString(), r.getUser(), "MarkTechRefreshToHealthy Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("MarkTechRefreshToHealthy job scheduled.");
		r.setId(jobId.toString());
	}

	public ExecutionStatus getJobExecStatus(String jobId) throws Exception{
		JobStatus jobStatus=JobsManager.getInstance().details(jobId, SchedulerManager.StatusDetailLevel.JOB_DETAIL,0,0);
		if (jobStatus !=null){
			return jobStatus.getExecutionStatus();
		}else{
			return null;
		}
	}

	public boolean isJobDone(String jobId) throws Exception{
		ExecutionStatus status=getJobExecStatus(jobId);
		return (ExecutionStatus.COMPLETED.equals(status) || ExecutionStatus.CANCELLED.equals(status) || ExecutionStatus.FAILED.equals(status));
	}

	public boolean isJobDoneSuccessfully(String jobId) throws Exception{
		ExecutionStatus status=getJobExecStatus(jobId);
		return (ExecutionStatus.COMPLETED.equals(status));
	}
	
	public boolean isJobCancelled(String jobId) throws Exception{
		ExecutionStatus status=getJobExecStatus(jobId);
		return (ExecutionStatus.CANCELLED.equals(status));
	}
	
	public boolean isJobFailed(String jobId) throws Exception{
		ExecutionStatus status=getJobExecStatus(jobId);
		return (ExecutionStatus.FAILED.equals(status));
	}
	
	public boolean isJobPaused(String jobId) throws Exception{
		ExecutionStatus status=getJobExecStatus(jobId);
		return (ExecutionStatus.PAUSED.equals(status));
	}

	/**
	 * move a rack of assets to ironic
	 * @param r
	 * @param rackid
	 * @param c3AvailabilityZone c3 AZ
	 * @param bubbleId
	 * @param subnets
	 * @throws Exception
	 */
	/*
	public void registerIronicRack(PaasResponse r, String c3AvailabilityZone, String rackid, String bubbleId,
			 List<String> subnets, boolean vrfRack, boolean flipVlan, String targetVpc, String ownerType, String ownerName, String spc, Boolean includeRR) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		input.put(JobConstants.EXPAND_TARGETS, true);

		if(!PaasContext.getProperty("trace.auto.user", "trace_auto_user").equalsIgnoreCase(r.getUser())) {
			if(!JobUtil.acquireLock(r, rackid, false, true)) {
				String errMessage = "Failed locking resource: "+rackid+" "+r.getStatus().getMessage();
				r.getStatus().setErrorMessage(errMessage);
				r.getStatus().setMessage(errMessage);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.setId("None");
				return;
			}
		}
		input.put(JobConstants.RACKID, rackid);
		input.put(JobConstants.BUBBLE, bubbleId);
		input.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
		if(StringUtils.isNotBlank(targetVpc)) {
			input.put(JobConstants.VPC, targetVpc);
		}
		input.put(StateConstants.C3_AVAILABILITY_ZONE, c3AvailabilityZone.toLowerCase());
		input.put(StateConstants.SUBNETS, StringUtils.join(subnets, ','));
		input.put(StateConstants.VRF_RACK, vrfRack);
		input.put(StateConstants.FLIP_VLAN, flipVlan);
		input.put(StateConstants.INCLUDE_RR, includeRR == null ? Boolean.FALSE : includeRR);
		input.put(StateConstants.C3_OWNER_TYPE, ownerType);
		input.put(StateConstants.C3_OWNER_NAME, ownerName);
		input.put(StateConstants.SPC_EP, spc);
		LOG.INFO(this, String.format("Moving rack to Ironic in %s, {User %s} {ID %s}",
				c3AvailabilityZone, r.getUser(), rackid));
		JobId jobId = m_scheduler.scheduleJob(IronicRegistrationJob.class, input,
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Ironic registration", jobId.toString(), r.getUser(), "Registration initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Ironic registration job scheduled.");
		r.setId(jobId.toString());
 	}*/

	/**
	 * move individual asset to ironic
	 * @param r
	 * @param assetid
	 * @param c3AvailabilityZone
	 * @param subnets
	 * @throws Exception
	 */
	/*
	public void registerIronicAsset(PaasResponse r, String c3AvailabilityZone, String rackid, String bubbleId, String assetid,
			List<String> subnets, boolean vrfAsset,  boolean flipVlan, String targetVpc, String ownerType, String ownerName, Integer numOfIps, String spc, Boolean includeRR) throws Exception {
		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null);
		input.put(JobConstants.EXPAND_TARGETS, true);
		if(!PaasContext.getProperty("trace.auto.user", "trace_auto_user").equalsIgnoreCase(r.getUser())) {
			if(!StringUtils.equalsIgnoreCase(r.getAction(), "ironicRegistration")){
				if(!JobUtil.acquireLock(r, assetid, false, true)) {
					String errMessage = "Failed locking resource: "+assetid+" "+r.getStatus().getMessage();
					r.getStatus().setErrorMessage(errMessage);
					r.getStatus().setMessage(errMessage);
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.setId("None");
					return;
				}
			}
		}
		String fd = StateServer.getInstance().getAssetFd(assetid, StateServer.SOURCE.DEFAULT);
		if(StringUtils.isBlank(fd)) {
			String errMessage = "Fault domain not found for " + assetid;
			r.getStatus().setErrorMessage(errMessage);
			r.getStatus().setMessage(errMessage);
			r.getStatus().setStatusCode(PaasStatus.ERROR);
			r.setId("None");
			return;
		}
		input.put(JobConstants.AVAILABILITY_ZONE, StringUtils.substring(fd, 0, 3));
		if(StringUtils.isNotBlank(targetVpc)) {
			input.put(JobConstants.VPC, targetVpc);
		}
		input.put(StateConstants.C3_AVAILABILITY_ZONE, c3AvailabilityZone.toLowerCase());
		input.put(StateConstants.SUBNETS, StringUtils.join(subnets, ','));
		input.put(StateConstants.VRF_RACK, vrfAsset);
		input.put(StateConstants.FLIP_VLAN, flipVlan);
		input.put(StateConstants.INCLUDE_RR, includeRR == null ? Boolean.FALSE : includeRR);
		input.put(StateConstants.C3_OWNER_TYPE, ownerType);
		input.put(StateConstants.C3_OWNER_NAME, ownerName);
		input.put(StateConstants.NUMBER_OF_IPS, numOfIps);
		input.put(StateConstants.SPC_EP, spc);
		input.put(JobConstants.BUBBLE, bubbleId);
		LOG.INFO(this, String.format("Moving asset to Ironic in %s, {User %s} {ID %s}",
				c3AvailabilityZone, r.getUser(), assetid));
		JobId jobId = m_scheduler.scheduleJob(IronicRegistrationJob.class, input,
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Ironic registration", jobId.toString(), r.getUser(), "Registration initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Ironic registration job scheduled.");
		r.setId(jobId.toString());
	}*/

	/**
	 * move rack to stratus
	 * @param r
	 * @param rackid
	 * @param c3AvailabilityZone
	 * @throws Exception
	 */
	/*
	public void deIronic(final PaasResponse r, final String rackid, 
			final String c3AvailabilityZone) throws Exception {
		final JSONObject input = initInput(r, rackid, JobConstants.TYPE_RACK, rackid,
				rackid, rackid, null, false, null);
		input.put(JobConstants.EXPAND_TARGETS, true);

		if(!PaasContext.getProperty("trace.auto.user", "trace_auto_user").equalsIgnoreCase(r.getUser())) {
			if(!JobUtil.acquireLock(r, rackid, false, true)) {
				String errMessage = "Failed locking resource: "+rackid+" "+r.getStatus().getMessage();
				r.getStatus().setErrorMessage(errMessage);
				r.getStatus().setMessage(errMessage);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.setId("None");
				return;
			}
		}
		input.put(JobConstants.RACKID, rackid);
		input.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
		input.put(StateConstants.C3_AVAILABILITY_ZONE, c3AvailabilityZone);
		LOG.INFO(this, String.format("Deregistering rack from Ironic, {User %s} {ID %s}", r.getUser(), rackid));
		JobId jobId = m_scheduler.scheduleJob(IronicDeregistrationJob.class, input, 
				r.getUser(), rackid, null);
		JobUtil.advisoryLock(r, rackid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Ironic deregistration", jobId.toString(), r.getUser(), "Ironic deregistration initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Ironic deregistration job scheduled.");
		r.setId(jobId.toString());
	}*/

	/**
	 * move asset to stratus
	 * @param r
	 * @param rackid
	 * @param assetid
	 * @param c3AvailabilityZone
	 * @throws Exception
	 */
	/*
	public void deIronic(final PaasResponse r, final String rackid,
			final String assetid, final String c3AvailabilityZone) throws Exception {
		final JSONObject input = initInput(r, assetid, JobConstants.TYPE_ASSET, rackid,
				assetid, assetid, null, false, null);
		input.put(JobConstants.EXPAND_TARGETS, true);

		if(!PaasContext.getProperty("trace.auto.user", "trace_auto_user").equalsIgnoreCase(r.getUser())) {
			if(!JobUtil.acquireLock(r, assetid, false, true)) {
				String errMessage = "Failed locking resource: "+rackid+" "+r.getStatus().getMessage();
				r.getStatus().setErrorMessage(errMessage);
				r.getStatus().setMessage(errMessage);
				r.getStatus().setStatusCode(PaasStatus.ERROR);
				r.setId("None");
				return;
			}
		}
		
		input.put(JobConstants.AVAILABILITY_ZONE, StateServerUtil.extractAvailabilityZone(rackid.trim()));
		input.put(StateConstants.C3_AVAILABILITY_ZONE, c3AvailabilityZone);
		LOG.INFO(this, String.format("Deregistering asset from Ironic, {User %s} {ID %s}", r.getUser(), assetid));
		JobId jobId = m_scheduler.scheduleJob(IronicDeregistrationJob.class, input, 
				r.getUser(), assetid, null);
		JobUtil.advisoryLock(r, assetid, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
		LOG.AUDIT("Ironic deregistration " + assetid, jobId.toString(), r.getUser(), "Ironic deregistration initiated for " + assetid);
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Ironic deregistration job scheduled.");
		r.setId(jobId.toString());
	}*/
	
	/**
	 * C3 Hypervisor Puppet Drift remediate
	 * @author senlin
	 * @param fqdn
	 * @param r
	 * @param json_val
	 * @throws Exception 
	 */
	/*
	public void remediatePuppetDrift(final String fqdn, final PaasResponse r, final String json_val) throws Exception {
		JSONObject drift_json = null;
		try {
			drift_json = JSONObject.fromObject(json_val);
		} catch (Exception e) {
			String msg = "Failed to instantiate json object from input json:" + json_val + " for hypervisor[fqdn:" + fqdn + "]";
			LOG.ERROR(JobsManager.class, e, msg);
		}
		if (null != drift_json) {
			String az = drift_json.getString("az");
			final JSONObject input = initInput(r, fqdn, JobConstants.TYPE_GENERIC, "",
						fqdn, fqdn, null, false, null);
			input.put(JobConstants.FQDN, fqdn);
			input.put("az", az);
			JobId jobId = m_scheduler.scheduleJob(RemediatePuppetDriftJob.class, input, r.getUser(), fqdn, null);	
			JobUtil.advisoryLock(r, json_val, jobId, CacheManager.ADVISORYLOCK_TIMEOUT);
			LOG.AUDIT("Remediate puppet drift", jobId.toString(), r.getUser(), "puppet drift remediation job initiated: " + fqdn);
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage("Puppet drift job scheduled.");
			r.setId(jobId.toString());
		}
	}*/

	public void scheduleWorkflow(final PaasResponse r, String clusterName, final String projectId,
			final String workflowDefinitionKey, final String workflowInputs, boolean dryrun) throws Exception {
		String targetId = "";
		MapEntity variables = JacksonUtil.readValue(workflowInputs, MapEntity.class);
		if (variables != null && variables.containsKey(WorkflowConstants.WORKFLOW_TARGET_INTERNAL)) {
			targetId = variables.get(WorkflowConstants.WORKFLOW_TARGET_INTERNAL).toString();
		} else if (variables != null && variables.containsKey(WORKFLOW_TARGET)) {
			targetId = variables.get(WORKFLOW_TARGET).toString();
		} else {
			targetId = UUID.randomUUID().toString();
		}

		if (variables != null && variables.containsKey(WorkflowConstants.WORKFLOW_TARGET_LOCK_CHECKING)) {
			Boolean checkLock = Boolean.parseBoolean(variables.get(WorkflowConstants.WORKFLOW_TARGET_LOCK_CHECKING).toString());
			if (checkLock) {
				if (!JobUtil.acquireLock(r, targetId, false, true)) {
					r.getStatus().setStatusCode(PaasStatus.ERROR);
					r.getStatus().setMessage("Unable to aquire lock on: " + targetId
							+ ". A different workflow/job is possibly in progress on this target");
					return;
				}
			}
		}

		final JSONObject input = initInput(r, targetId, JobConstants.TYPE_GENERIC, targetId, null, targetId, null,
				false, null);

		if (dryrun) {
			input.put(JobConstants.DRYRUN, dryrun);
		}

		input.put(WorkflowConstants.WORK_FLOW_INPUT, workflowInputs);
		input.put(WorkflowConstants.WORKFLOW_DEFINITION_KEY, workflowDefinitionKey);
		String owner = r.getUser();
		input.put(WorkflowConstants.WORKFLOW_OWNER, owner);
		input.put(WorkflowConstants.WORKFLOW_PROJECT_ID, projectId);
		if (StringUtils.isBlank(clusterName)) {
			// have configured cluster?
			if (StringUtils.isNotBlank(PaasContext
					.getProperty("Jobsched.v2.jobs.cluster." + projectId + "." + workflowDefinitionKey, ""))) {
				clusterName = PaasContext.getProperty("Jobsched.v2.jobs.cluster." + projectId, "");
			} else if (StringUtils.isNotBlank(PaasContext.getProperty("Jobsched.v2.jobs.cluster." + projectId, ""))) {
				clusterName = PaasContext
						.getProperty("Jobsched.v2.jobs.cluster." + projectId, "");
			} else {
				clusterName = SchedulerManager.getInstance().selectCluster(null, null);
			}
		}
		input.put(WorkflowConstants.WORKFLOW_CLUSTER_NAME, clusterName);

		JobId jobId = m_scheduler.scheduleJob(WorkFlowJob.class, input, r.getUser(), targetId,
				PaasContext.getIntProperty("Jobsched.stage_interval", 10),
				PaasContext.getIntProperty("Jobsched.max_time_for_job", 604800), null, null, clusterName);

		LOG.AUDIT("StartWorkflow", jobId.toString(), r.getUser(), "StartWorkflow Initiated");
		r.getStatus().setStatusCode(PaasStatus.OK);
		r.getStatus().setMessage("Workflow job scheduled.");
		r.setId(jobId.toString());
	}

	public String scheduleReparoJob(String jobName,String jsonInput, String jobTargetId, String user) throws Exception{
		EntityResponse r = new EntityResponse("workflowTriggerReparoJob",
				PaasContext.getProperty("workflow.trigger.user", "workflowautomatictrigger"), null, null, null);
		r.setUser(user);
		if(WorkflowConstants.WORKFLOW_POWERCYCLE.equals(jobName)){				
			workFlowPowercycle(r,jsonInput);
		}else if(WorkflowConstants.WORKFLOW_PXEBOOT.equals(jobName)){
			workFlowPXEBoot(r,jsonInput);
		}else if(WorkflowConstants.WORKFLOW_FIXNODELOM.equals(jobName)){
			workflowFixNodeLom(r,jsonInput);
		}else if(WorkflowConstants.WORKFLOW_FIXC3HV.equals(jobName)){
			//workflowFixC3Hypervisor(r,jsonInput);
		}else if(WorkflowConstants.WORKFLOW_RACKVALIDATE.equals(jobName)){
			workflowRackValidate(r,jsonInput);
		}else if(WorkflowConstants.WORKFLOW_BOOTSTRAP.equals(jobName)){
			workflowBootstrap(r,jsonInput);
		}else if (WorkflowConstants.WORKFLOW_HYPERVISOR_AUTOREMEDIATION.equals(jobName)){
			//hypervisorAutoRemediation(r,jsonInput, false);
		}else {
			workflowCommonJob(r, jobName, jsonInput, jobTargetId);
		}
		return r.getId();
	}
	
	private void workFlowPowercycle(EntityResponse r,String jsonInput) throws Exception {

		Entity metaEntity = JobUtil.retrieveMetaInputFromReparoIndex(jsonInput);
		if (null != metaEntity) {
			if (StringUtils.isNotBlank(metaEntity.get(StateConstants.HOSTNAME))) {
				String rackid = metaEntity.get(StateConstants.RACKID);
				String assetid = metaEntity.get(StateConstants.ASSETID);
				String nodeServer = metaEntity.get(StateConstants.HOSTNAME);
				Validate.notEmpty(rackid, "rackid may not be empty");
				Validate.notEmpty(assetid, "assetid may not be empty");
				Validate.notEmpty(nodeServer, "fqdn may not be empty");
				BMC bmc = new BMC(rackid, assetid, metaEntity.get(StateConstants.MANUFACTURER),
						metaEntity.get(StateConstants.MAC), metaEntity.get(StateConstants.ETHMAC), null,
						metaEntity.get(StateConstants.BMC_IPADDRESS), null);
				powercycleAsset(r, assetid, rackid, metaEntity.get(StateConstants.MAC),
						metaEntity.get(StateConstants.MANUFACTURER), bmc.getLOMIP(),
						metaEntity.get(StateConstants.CLASS_OF_SERVICE), nodeServer,
						metaEntity.get(StateConstants.IP),null, false, false);
			}
			
		}
	}
	
	private void workFlowPXEBoot(EntityResponse r,String jsonInput) throws Exception {

		JSONObject input = JSONObject.fromObject(jsonInput);
		String assetid = null;
		Iterator<String> keys = input.keys();
		while (keys.hasNext()) {
			String key = keys.next();
			String value = input.getString(key);
			if (Validator.isAsset(value)) {
				assetid = value;
			}
		}
		
		Validate.notEmpty(assetid, "assetid may not be empty");
		
		String rackid = IndexQueryUtil.getRackId(assetid);
		EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
                    StateServer.SOURCE.DEFAULT);
        r.setResult(result);
        Validate.isTrue((result.getTotalNum() == 1),
        String.format("Asset '%s' doesn't exist in CMS", assetid));
        Entity asset = result.getSingle();
        pxeboot(r, assetid, rackid, asset.get(StateConstants.SERIAL), 
        asset.get(StateConstants.MAC), asset.get(StateConstants.MANUFACTURER), 
        asset.get(StateConstants.BMC_IPADDRESS), asset.get(StateConstants.CLASS_OF_SERVICE), false);
		
	}
	
	private void workflowFixNodeLom(EntityResponse r,String jsonInput) throws Exception {
		Entity metaEntity = JobUtil.retrieveMetaInputFromReparoIndex(jsonInput);
		if(null != metaEntity){
			String rackid = metaEntity.get(StateConstants.RACKID);
			String assetid = metaEntity.get(StateConstants.ASSETID);
			//Validate.notEmpty(rackid, "rackid may not be empty");
			Validate.notEmpty(assetid, "assetid may not be empty");

			if(StringUtils.isEmpty(rackid)){
				EntityResult sresult = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:" + assetid.toLowerCase(), 1, false);
				if(null == sresult  || (null != sresult && sresult.getTotalNum() != 1)){
					LOG.ERROR(this,"The asset described in "+assetid+" cannot be found in index");
					r.getStatus().setStatusCode(PaasStatus.BADREQUEST);
					r.getStatus().setMessage("The asset described in "+assetid+" cannot be found in index");
					return;
				}
				Entity asset = sresult.getSingle();
				if(asset!=null){
					rackid = asset.get(StateConstants.RACKID);
				}
				Validate.notEmpty(rackid, "rackid may not be empty");
			}

			BMC bmc = new BMC(rackid, assetid, metaEntity.get(StateConstants.MANUFACTURER),
					metaEntity.get(StateConstants.MAC), metaEntity.get(StateConstants.ETHMAC), null,
					metaEntity.get(StateConstants.BMC_IPADDRESS), null);
			String dhcpLomIp = bmc.getLOMIP();
			LOG.DEBUG(this, "dhcp ip found :"+dhcpLomIp);
			fixFaultyLom(r, assetid, rackid, assetid, dhcpLomIp, metaEntity.get(StateConstants.CLASS_OF_SERVICE), metaEntity.get(StateConstants.MANUFACTURER), metaEntity.get(StateConstants.MAC), metaEntity.get(StateConstants.ETHMAC));
		}
		
	}
	
	private void workflowRackValidate(EntityResponse r,String jsonInput) throws Exception {

		LOG.DEBUG(JobUtil.class, "parse meta data using input "+jsonInput);
		JSONObject input = JSONObject.fromObject(jsonInput);
		
		String rackid = null;
		String emulateFailure = null;
		String reservedResource = null;		
		String rackProfileName = null;
		String rackProfileAssets = null;
		String rackProfileInterfaces = null;
		String rackProfileSwitches = null;
		
		Iterator<String> keys = input.keys();
		while (keys.hasNext()) {
			String key = keys.next();
			String value = input.getString(key);
			if ("rackid".equalsIgnoreCase(key)) {
				rackid = value;
			}else if ("reservedResource".equalsIgnoreCase(key)) {
				reservedResource = value;
			}else if ("emulateFailure".equalsIgnoreCase(key)) {
				emulateFailure = value;
			}else if ("rackProfileName".equalsIgnoreCase(key)) {
				rackProfileName = value;
			}else if ("rackProfileAssets".equalsIgnoreCase(key)) {
				rackProfileAssets = value;
			}else if ("rackProfileInterfaces".equalsIgnoreCase(key)) {
				rackProfileInterfaces = value;
			}else if ("rackProfileSwitches".equalsIgnoreCase(key)) {
				rackProfileSwitches = value;
			}
		}
		
		
//		Validate.notEmpty(rackid, "rackid may not be empty");
//		Validate.notEmpty(reservedResource, "reserved resource may not be empty");
		
			
		validateRack(r, rackid, null, rackProfileName, true, true, "true".equalsIgnoreCase(emulateFailure));			
		
		
	}
	
	
	private void workflowBootstrap(EntityResponse r,String jsonInput) throws Exception {

		LOG.DEBUG(JobUtil.class, "parse meta data using input "+jsonInput);
		JSONObject input = JSONObject.fromObject(jsonInput);
		
		String rackid = null;
		String reservedResource = null;		
		String emulateFailure = null;
		String skipCreateCompute = null;
		
		Iterator<String> keys = input.keys();
		while (keys.hasNext()) {
			String key = keys.next();
			String value = input.getString(key);
			if ("rackid".equalsIgnoreCase(key)) {
				rackid = value;
			}else if ("reservedResource".equalsIgnoreCase(key)) {
				reservedResource = value;
			}else if ("emulateFailure".equalsIgnoreCase(key)) {
				emulateFailure = value;
			}else if ("skipCreateCompute".equalsIgnoreCase(key)) {
				skipCreateCompute = value;
			}
		}
		
		
		Validate.notEmpty(rackid, "rackid may not be empty");
		Validate.notEmpty(reservedResource, "reserved resource may not be empty");
		
		bootstrap(r, rackid, null, null, reservedResource, null, null, "true".equalsIgnoreCase(skipCreateCompute), false, true, "true".equalsIgnoreCase(emulateFailure));
			
		
		
	}

	/*
	 * we have several places to trigger fixc3hypervisorJob/fixc3hypervisorWorkflow.
	 * 1. trigger from zabbix or end user or daily shark. we need lock
	 * 2. trigger from hourly shark. We don't need lock to allow job and shark co-work
	 * 3. trigger from zabbix's shark. We need the lock.
	 */
	/*
	public void hypervisorAutoRemediation(EntityResponse r, String jsonInput, boolean needLock) throws Exception {

		String user = r.getUser();
		if(!AuthManager.getInstance().isAdmin(user)){
			LOG.ERROR(this,"403 Forbidden");
			return ;
		}
		String projectId = PaasContext.getProperty("CRP.ProjectId","f50b5ad2170843059ccda745aedbb6d7");
		String workflowDefinitionkey = PaasContext.getProperty("workflow.HypervisorAutoRemediation,name","HypervisorAutoRemediation");
		JSONObject input = new JSONObject();
		if(Validator.isFQDN(jsonInput)){
			JSONObject jsonInputObj = new JSONObject();
			jsonInputObj.put(StateConstants.FQDN,jsonInput);
			jsonInput = jsonInputObj.toString();
		}
		Entity nodeServer = JobUtil.retrieveMetaInputFromReparoIndex(jsonInput);
		if(nodeServer!=null){
			String assetId = nodeServer.get(StateConstants.ASSETID);
			String fqdn = nodeServer.getName();
			input.put(WORKFLOW_TARGET,assetId);
			input.put(JobConstants.FQDN,fqdn);

			LCMState currentState = LifeCycleManager.getInstance().getLCMState(assetId,false,false);

 			if(LCMState.Error.equals(currentState)){
				// if the asset is already in error status,
				// then trigger FixC3HypervisorJob to trigger the FixAssetJob.
				input.put(WorkflowConstants.WORKFLOW_TARGET_LOCK_CHECKING,needLock);
				workflowFixC3Hypervisor(r,input.toString());
				return ;
			}
			input.put(WorkflowConstants.WORKFLOW_TARGET_LOCK_CHECKING,true);
			scheduleWorkflow(r,SchedulerManager.getClusterName(),projectId,workflowDefinitionkey,input.toString(),false);
			return;
		}else{
			return;
		}

	}*/

	/*
	private void workflowFixC3Hypervisor(EntityResponse r, String jsonInput) throws Exception {
		String user = r.getUser();
		if(!AuthManager.getInstance().isAdmin(user)){
			LOG.ERROR(this,"403 Forbidden");
			return;
		}


		Entity nodeServer = JobUtil.retrieveMetaInputFromReparoIndex(jsonInput);
		if(nodeServer!=null){
			String fqdn = nodeServer.getName();
			String assetId = nodeServer.get(StateConstants.ASSETID);
			String rackId = nodeServer.get(StateConstants.RACKID);
			String computeId=nodeServer.get(StateConstants.IP);
			String serverType = nodeServer.get("servertype");

			boolean dryrun = PaasContext.getBooleanProperty("fixC3Hypervisor.dryrun", false);

			EntityResult result = StateServer.getInstance().asset(rackId, assetId,StateServer.SOURCE.DEFAULT);
			Entity asset = result.getSingle();
			if(asset==null){
				LOG.ERROR(this,"The asset "+assetId+" cannot be found in the cms");

				return;
			}


			String macAddress=asset.contains(StateConstants.MAC)?asset.get(StateConstants.MAC):"";
			String classOfService=asset.contains(StateConstants.CLASS_OF_SERVICE)?asset.get(StateConstants.CLASS_OF_SERVICE):null;
			String manufacture=asset.contains(StateConstants.MANUFACTURER)?asset.get(StateConstants.MANUFACTURER):null;
			String bmcIpAddress = asset.contains(StateConstants.BMC_IPADDRESS) ? asset.get(StateConstants.BMC_IPADDRESS) : null;
			String healthStatus = asset.contains(StateConstants.HEALTHSTATUS) ? asset.get(StateConstants.HEALTHSTATUS):null;

			JSONObject jsonInputObj = JacksonUtil.readValue(jsonInput,JSONObject.class);
			Boolean acquireLock = jsonInputObj.containsKey(WorkflowConstants.WORKFLOW_TARGET_LOCK_CHECKING)?jsonInputObj.getBoolean(WorkflowConstants.WORKFLOW_TARGET_LOCK_CHECKING):true;
			fixC3Hypervisor(r,assetId,rackId,classOfService,
					assetId,fqdn,computeId,
					serverType,"Fix C3 HV triggered by workflow",dryrun,
					macAddress,manufacture,bmcIpAddress,healthStatus,acquireLock);
		}else{
			LOG.ERROR(this,"The asset described in "+jsonInput+" cannot be found in index");
		}
	}*/

	private void workflowCommonJob(EntityResponse r, String jobName, String jsonInputString, String jobTargetId)
			throws Exception {

		// ONLY Super User(Reparo Staff) or _REPARO_ADMIN is allowed for the
		// dynamic job schedule
		if (r == null) {
			LOG.ERROR(this, "EntityResponse id null");
			return;
		}

		if (StringUtils.isBlank(jobName)) {
			LOG.ERROR(this, "job name is blank: " + jobName);
			return;
		}

		if (StringUtils.isBlank(r.getUser()) || (!StringUtils.equalsIgnoreCase(r.getUser(), "_REPARO_ADMIN")
				&& !AuthManager.getInstance().isSU(r.getUser()))) {
			LOG.ERROR(this, "Operation is not allowed to user : " + r.getUser());
			return;
		}

		List<String> allowedJobs = PaasContext.getListProperty("jobs.dynamic.schedule.allowed.names");
		if (allowedJobs == null) {
			allowedJobs = new ArrayList<>();
		}
		if (allowedJobs.isEmpty()) {
			allowedJobs.add(PressureTestJob.class.getSimpleName());
		}
		if (!allowedJobs.contains(jobName)) {
			LOG.ERROR(this, "job name not found: " + jobName);
			return;
		}

		LOG.INFO(this, String.format("Starting to schedule the dynamic job %s with target %s by user %s", jobName,
				jobTargetId, r.getUser()));

		JSONObject jsonInput = JSONObject.fromObject(jsonInputString);
		String target = StringUtils.isNotBlank(jobTargetId) ? jobTargetId : UUID.randomUUID().toString();
		String cos = jsonInput.containsKey(JobConstants.CLASS_OF_SERVICE)
				? jsonInput.getString(JobConstants.CLASS_OF_SERVICE) : "undefined";
		final JSONObject input = initInput(r, target, JobConstants.TYPE, target, target, target, cos, false, null);

		Iterator iterator = jsonInput.keys();
		while (iterator.hasNext()) {
			Object key = iterator.next();
			input.put(key, jsonInput.get(key));
		}

		if (!JobUtil.acquireLock(r, target, false, true)) {
			LOG.ERROR(this, "acquire lock for target: " + target);
			return;
		}

		Map<String, Class<? extends SchedulerJob>> jobClassMap = getJobClassMap();
		if (jobClassMap.containsKey(jobName)) {
			Class<? extends SchedulerJob> jobClass = jobClassMap.get(jobName);
			JobId jobId = m_scheduler.scheduleJob(jobClass, input, r.getUser(), target, null);
			r.getStatus().setStatusCode(PaasStatus.OK);
			r.getStatus().setMessage(jobName + " job scheduled.");
			r.setId(jobId.toString());
		} else {
			LOG.ERROR(this, "Job class not found by job name: " + jobName);
			throw new Exception("Job class not found by job name: " + jobName);
		}
	}
}
