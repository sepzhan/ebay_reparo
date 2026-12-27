package com.ebay.cloud.reparo.scheduler;

import java.util.List;

import org.quartz.JobDetail;
import org.quartz.JobKey;
import org.quartz.SchedulerException;
import org.quartz.SchedulerListener;
import org.quartz.Trigger;
import org.quartz.TriggerKey;

import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoClusterDao;
import com.ebay.cloud.reparo.db.mongo.MongoReparoInstanceDao;
import com.ebay.cloud.reparo.util.LOG;

public class ReparoSchedulerListener implements SchedulerListener {
	@Override
	public void jobScheduled(Trigger trigger) {
		LOG.DEBUG(this, "jobScheduled: " + trigger.getJobKey());
	}

	@Override
	public void jobUnscheduled(TriggerKey triggerKey) {
		LOG.DEBUG(this, "jobUnscheduled: " + triggerKey);
	}

	@Override
	public void triggerFinalized(Trigger trigger) {
		LOG.DEBUG(this, "triggerFinalized: " + trigger.getJobKey());
	}

	@Override
	public void triggerPaused(TriggerKey triggerKey) {
		LOG.DEBUG(this, "triggerPaused: " + triggerKey);
	}

	@Override
	public void triggersPaused(String triggerGroup) {
		LOG.DEBUG(this, "triggersPaused: " + triggerGroup);
	}

	@Override
	public void triggerResumed(TriggerKey triggerKey) {
		LOG.DEBUG(this, "triggerResumed: " + triggerKey);
	}

	@Override
	public void triggersResumed(String triggerGroup) {
		LOG.DEBUG(this, "triggersResumed: " + triggerGroup);
	}

	@Override
	public void jobAdded(JobDetail jobDetail) {
		final JobId jobId = new JobId(jobDetail.getKey(), MongoDaoManager.instance().getClusterName());
		LOG.INFO(this, "job added: " + jobId.toString());

		if (SchedulerType.LOCAL_SCHEDULER.equals(SchedulerManager.getSchedulerType())) {
			SchedulerManager.getInstance().addJobToRemoteCache(jobDetail, null,
					MongoDaoManager.instance().getClusterName(), MongoDaoManager.instance().getHostName());
		}
	}

	@Override
	public void jobDeleted(JobKey jobKey) {
		LOG.DEBUG(this, "jobDeleted: " + jobKey);
	}

	@Override
	public void jobPaused(JobKey jobKey) {
		LOG.DEBUG(this, "jobPaused: " + jobKey);
		if (SchedulerType.LOCAL_SCHEDULER.equals(SchedulerManager.getSchedulerType())) {
			changeJobStatus(jobKey, JobStatusEnum.PAUSED);
		}
	}

	@Override
	public void jobsPaused(String jobGroup) {
		LOG.DEBUG(this, "jobsPaused: " + jobGroup);
	}

	@Override
	public void jobResumed(JobKey jobKey) {
		if (SchedulerType.LOCAL_SCHEDULER.equals(SchedulerManager.getSchedulerType())) {
			changeJobStatus(jobKey, JobStatusEnum.SUBMITTED);
		}
	}

	private void changeJobStatus(JobKey jobKey, JobStatusEnum status) {
		final JobId jobId = new JobId(jobKey, SchedulerManager.getClusterName());
		try {
			ReparoJobDo reparoJobDo = MongoReparoJobDAO.getInstance().findByJobId(jobId.toString());

			if (reparoJobDo != null) {
				reparoJobDo.getJobdata().put(JobUtils.KEY_JOBSTATUS, status.name());
				MongoReparoJobDAO.getInstance().saveOrUpdate(reparoJobDo, null);
			} else {
				LOG.ERROR(this, String.format("Failed to find the job %s from mongoDB", jobId));
				String title = String.format(
						"Failed to change the job %s status to %s in mongoDB, since the job cannot be found in mongoDB",
						jobId, status.name());
				LOG.ERROR(this, title);
			}
		} catch (Exception me) {
			String title = String.format("Failed to change the job %s status to %s in mongoDB", jobId, status.name());
			LOG.ERROR(this, me, title);
		}
	}

	@Override
	public void jobsResumed(String jobGroup) {
		LOG.DEBUG(this, "jobsResumed: " + jobGroup);
	}

	@Override
	public void schedulerError(String msg, SchedulerException cause) {
		LOG.ERROR(this, cause, "schedulerError: " + msg);
	}

	@Override
	public void schedulerInStandbyMode() {
		LOG.DEBUG(this, "schedulerInStandbyMode");
	}

	@Override
	public void schedulerStarting() {
		LOG.INFO(this, "schedulerStarting");
	}

	@Override
	public void schedulerStarted() {
		if (SchedulerType.LOCAL_SCHEDULER.equals(SchedulerManager.getSchedulerType())) {
			// update host
			List<String> hosts = PeersManager.getInstance().getDeployedPeers();
			if (hosts != null && !hosts.isEmpty() && hosts.contains(MongoDaoManager.instance().getHostName())) {
				try {
					MongoReparoClusterDao.getInstance().updateReparoCluster();
				} catch (Exception e) {
					LOG.ERROR(this, e, e.getMessage());
				}
				MongoReparoInstanceDao.getInstance().updateCurrentReparoInstance();
			}
			JobRecoveryDaemon.start();
			JobFailoverDaemon.start();
			JobBackupDaemon.start();
		}
	}

	@Override
	public void schedulerShutdown() {
		JobRecoveryDaemon.stop();
		JobFailoverDaemon.stop();
		JobBackupDaemon.stop();
	}

	@Override
	public void schedulerShuttingdown() {
		JobRecoveryDaemon.stop();
		JobFailoverDaemon.stop();
		JobBackupDaemon.stop();
	}

	@Override
	public void schedulingDataCleared() {
		LOG.DEBUG(this, "schedulingDataCleared");
	}
}
