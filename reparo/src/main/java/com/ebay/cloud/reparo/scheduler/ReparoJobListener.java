package com.ebay.cloud.reparo.scheduler;

import java.util.Date;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.quartz.JobListener;
import org.quartz.Trigger;
import org.quartz.impl.JobDetailImpl;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.BaseJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.eskernel.schedule.ScheduleException;
import com.google.gson.Gson;
import com.mongodb.MongoException;

public class ReparoJobListener implements JobListener {
	private final String m_name;

	public ReparoJobListener(String name) {
		m_name = name;
	}

	@Override
	public String getName() {
		return m_name;
	}

	@Override
	public void jobToBeExecuted(JobExecutionContext context) {
		try {
			JobId jobId = getJobId(context);
			LOG.INFO(this, "job to be executed: " + jobId.toString());

			if (PaasContext.getBooleanProperty("Jobsched.v2.track.job.running.thread", true)) {
				SchedulerManager.getInstance().updateJobRunningThreadInfo(jobId, Thread.currentThread().getId());
			}

		} catch (Exception e) {
			// ignore
		}

	}

	@Override
	public void jobExecutionVetoed(JobExecutionContext context) {
		try {
			JobId jobId = getJobId(context);
			LOG.INFO(this, "job execution vetoed: " + jobId.toString());

			if (PaasContext.getBooleanProperty("Jobsched.v2.track.job.running.thread", true)) {
				SchedulerManager.getInstance().removeJobRunningThreadInfo(jobId);
			}
		} catch (Exception e) {
			// ignore
		}
	}

	@Override
	public void jobWasExecuted(JobExecutionContext context, JobExecutionException jobException) {
		try {
			ExecutionContext executionContext = new ExecutionContext(context);
			JobStatusEnum jobStatusEnum = executionContext.getJobStatus();

			JobId jobId = getJobId(context);

			LOG.INFO(this, "job was executed: " + jobId.toString() + ", status: " + jobStatusEnum);

			if (PaasContext.getBooleanProperty("Jobsched.v2.track.job.running.thread", true)) {
				SchedulerManager.getInstance().removeJobRunningThreadInfo(jobId);
			}
		} catch (Exception e) {
			// ignore
		}

		// store job detail to mongoDB for in memory scheduler
		if (SchedulerType.LOCAL_SCHEDULER == SchedulerManager.getSchedulerType()) {
			Boolean result = true;

			final JobDetail jd = context.getJobDetail();
			final JobId jobId = new JobId(jd.getKey(), SchedulerManager.getClusterName());

			String status = jd.getJobDataMap().getString(JobUtils.KEY_JOBSTATUS);
			final Boolean isJobDone = (JobStatusEnum.COMPLETED.name().equals(status)
					|| JobStatusEnum.CANCELLED.name().equals(status) || JobStatusEnum.ERROR.name().equals(status)
					|| JobStatusEnum.UNKNOWN.name().equals(status));
			try {
				Trigger jobTrigger = SchedulerManager.getInstance().getLatestJobTrigger(jobId);
				if (jobTrigger == null) {
					jobTrigger = context.getTrigger();
					LOG.DEBUG(this, String.format("Saving the job[%s] with context trigger: %s", jobId.toString(),
							new Gson().toJson(jobTrigger)));
				} else {
					LOG.DEBUG(this, String.format("Saving the job[%s] with lastest trigger: %s", jobId.toString(),
							new Gson().toJson(jobTrigger)));
				}

				result = MongoReparoJobDAO.getInstance().saveOrUpdate(jobId.toString(), jd, jobTrigger,
						MongoDaoManager.instance().getClusterName(), MongoDaoManager.instance().getHostName(),
						new MongoReparoJobDAO.IStoreCallback() {
							@Override
							public Boolean process(ReparoJobDo jobInMongo) {
								return SchedulerManager.getInstance().removeJobFromLocallIfDual(jobInMongo);
							}
						});

				if (isJobDone) {
					if (JobStatusEnum.ERROR.name().equals(status)) {
						// TODO send email
					}

					LOG.INFO(this, String.format(">>> Job %s status %s, will remove it from scheduler [%s]",
							jobId.toString(), status, MongoDaoManager.instance().getHostName()));

					// Delete job from local memory
					SchedulerManager.getInstance().deleteJobFromLocal(jobId);

					// Backup to Mysql
					JobBackupDaemon.put(jobId.toString());
				}
			} catch (ScheduleException me) {
				String title = String.format("Failure to remove job from in memory scheduler: %s", jobId);
				LOG.ERROR(this, me, title);
			} catch (Exception me) {
				String title = String.format("Failure to save job to mongoDB: %s", jobId);
				LOG.ERROR(this, me, title);
			}

			// Update the basic job info
			if (result && MongoBaseJobDAO.isMongoDBAvailable()) {
				BaseJobDo mongoJobObj = null;
				String stage = jd.getJobDataMap().getString(JobUtils.KEY_JOBSTAGE);
				String statusMessage = jd.getJobDataMap().getString(JobUtils.KEY_JOBSTATUSMSG);
				try {
					if (isJobDone) {
						mongoJobObj = MongoBaseJobDAO.getInstance().findJobAndModify(jobId.toString(),
								new String[] { "jobStatus", "jobStage", "statusMessage", "updateDate", "endDate" },
								new Object[] { status, stage, statusMessage, new Date(), new Date() });
					} else {
						mongoJobObj = MongoBaseJobDAO.getInstance().findJobAndModify(jobId.toString(),
								new String[] { "jobStatus", "jobStage", "statusMessage", "updateDate" },
								new Object[] { status, stage, statusMessage, new Date() });
					}
				} catch (Exception e) {
					LOG.ERROR(this, e, "Update basic job info failed: " + jobId.toString());
					mongoJobObj = null;
				}

				if (mongoJobObj == null) {
					LOG.WARN(this, "basic job not found for job: " + jobId.toString());
				}
			}
		}

	}

	private JobId getJobId(JobExecutionContext context) {
		return new JobId(context.getJobDetail().getKey(), SchedulerManager.getClusterName());
	}
}
