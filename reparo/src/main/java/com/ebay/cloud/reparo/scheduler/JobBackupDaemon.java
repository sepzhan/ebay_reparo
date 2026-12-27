package com.ebay.cloud.reparo.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.jobs.test.PressureTestJob;
import com.ebay.cloud.reparo.util.LOG;

public class JobBackupDaemon implements Runnable {

	private boolean keeprunning = true;

	private static boolean executed = false;

	private static JobBackupDaemon instance = new JobBackupDaemon();
	private static ExecutorService executorService;

	private static final BlockingQueue<String> jobsToBackup = new LinkedBlockingQueue<>();

	private JobBackupDaemon() {
	}

	@Override
	public void run() {
		while (keeprunning) {
			try {
				String jobId = null;
				do {
					jobId = jobsToBackup.poll();
					if (!skipJobRequired(jobId)) {
						//SchedulerManager.getInstance().getLocalSchedulerMonitoring().backupJob(jobId);
					}
					Thread.sleep(50);
				} while (StringUtils.isNotBlank(jobId));
			} catch (Throwable e) {
				LOG.ERROR(this, e, "Job backup task run failed: " + e.getMessage());
			} finally {
				try {
					long sleepTime = PaasContext.getLongProperty("sched.v2.backup.inteval", 10);
					// LOG.DEBUG(this, ">>> Complete job backup daemon on host "
					// + MongoDaoManager.instance().getHostName()
					// + ". Job backup daemon will sleep " + sleepTime + "
					// seconds");
					Thread.sleep(sleepTime * 1000L);
				} catch (Throwable e) {
					LOG.ERROR(this, e, "JobBackupDaemon sleep got interrupted");
				}
				// LOG.DEBUG(this, ">>> Complete job backup daemon and keep
				// running: " + keeprunning);
			}
		}
	}

	public synchronized static void start() {
		if (SchedulerType.LOCAL_SCHEDULER != SchedulerManager.getSchedulerType()) {
			LOG.WARN(JobBackupDaemon.class,
					"Skip the start of JobBackupDaemon for the scheduler type: " + SchedulerManager.getSchedulerType());
		}

		if (executed) {
			LOG.WARN(JobBackupDaemon.class, "Job backup daemon is already running");
			return;
		}
		executed = true;
		instance.keeprunning = true;
		LOG.INFO(JobBackupDaemon.class, ">>> JobBackupDaemon start! ");
		if (executorService != null) {
			try {
				executorService.shutdownNow(); // shutdown the old one
			} catch (Throwable t) {
				LOG.ERROR(JobBackupDaemon.class, t, ">>> [start] Unable to shutdown executor service on startup! ");
			}
		}
		LOG.DEBUG(JobBackupDaemon.class, ">>> [start] Create new executorService! ");
		executorService = Executors.newFixedThreadPool(1, new ThreadFactory() {
			@Override
			public Thread newThread(Runnable r) {
				Thread t = new Thread(r);
				t.setName("JobBackupDaemonThread");
				t.setDaemon(true);
				return t;
			}
		});
		executorService.execute(instance);
	}

	public synchronized static void stop() {
		executed = false;
		LOG.INFO(JobBackupDaemon.class, ">>> JobBackupDaemon stop! ");
		if (executorService != null) {
			try {
				LOG.DEBUG(JobBackupDaemon.class,
						">>> [stop] Shutdown the existing executorService and will create new one! ");
				executorService.shutdownNow();
			} catch (Throwable t) {
				LOG.ERROR(JobBackupDaemon.class, t, ">>> [stop] Unable to shutdown executor service on stop! ");
			}
		}
		if (instance != null) {
			instance.keeprunning = false;
		}
	}

	public static void put(String jobId) {
		if (!skipJobRequired(jobId)) {
			jobsToBackup.offer(jobId);
		}
	}

	private static Boolean skipJobRequired(String jobId) {
		// Only enabled in prod env
		if (!PaasContext.isProduction()) {
			return true;
		}

		if (StringUtils.isBlank(jobId)) {
			return true;
		}

		List<String> skipJobNames = PaasContext.getListProperty("sched.v2.backup.blacklist");
		if (skipJobNames == null) {
			skipJobNames = new ArrayList<>();
		}
		if (skipJobNames.isEmpty()) {
			skipJobNames.add(PressureTestJob.class.getSimpleName());
		}

		for (String jobName : skipJobNames) {
			if (StringUtils.contains(jobId, jobName)) {
				return true;
			}
		}
		return false;
	}
}
