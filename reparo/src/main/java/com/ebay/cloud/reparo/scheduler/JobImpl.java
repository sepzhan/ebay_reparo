package com.ebay.cloud.reparo.scheduler;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDataMap;
import org.quartz.JobDetail;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;
import org.quartz.StatefulJob;
import org.quartz.Trigger;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONArray;
import net.sf.json.JSONObject;

public class JobImpl implements StatefulJob {

	SchedulerJob job;

	@Override
	public void execute(JobExecutionContext context) throws JobExecutionException {

		// Get job data for job... this is the stateful one, we're ignoring data
		// in trigger
		JobDetail runtimeDetail = context.getJobDetail();
		JobDataMap runtimeMap = runtimeDetail.getJobDataMap();
		ExecutionContext ctx = new ExecutionContext(context);
		String className = runtimeMap.getString(JobUtils.KEY_JOBCLASS);

		try {
			if (className == null) {
				throw new IllegalArgumentException("Missing job class name");
			}
			@SuppressWarnings("unchecked")
			Class<? extends SchedulerJob> claz = (Class<? extends SchedulerJob>) Class.forName(className);
			job = claz.newInstance();
		} catch (Exception e) {
			JobExecutionException ex = new JobExecutionException("unable to create job object", e);
			ex.setUnscheduleAllTriggers(true); // don't try this one again
			ctx.setError();
			ctx.setJobStatusMsg(e.toString());
			throw ex;
		}

		if (!runtimeMap.containsKey(JobUtils.KEY_JOBSTARTDATE)) {
			String startDateStr = JobUtils.dateAsString(new Date());
			runtimeMap.put(JobUtils.KEY_JOBSTARTDATE, startDateStr);
		}

		if (JobStatusEnum.CANCEL_IN_PROGRESS != ctx.getJobStatus() && JobStatusEnum.EXECUTING != ctx.getJobStatus()) {
			ctx.setJobStatus(JobStatusEnum.EXECUTING);
		}

		// Update the trigger for cron job immediately
		final MongoReparoJobDAO.JobVetoed jobVetoed = new MongoReparoJobDAO.JobVetoed();
		if (ctx.isCronGroup() && (SchedulerType.LOCAL_SCHEDULER == SchedulerManager.getSchedulerType())) {
			JobId jobId = ctx.getJobId();
			try {
				Trigger jobTrigger = SchedulerManager.getInstance().getLatestJobTrigger(jobId);
				if (jobTrigger == null) {
					jobTrigger = context.getTrigger();
				}
				MongoReparoJobDAO.getInstance().saveOrUpdate(jobId.toString(), context.getJobDetail(), jobTrigger,
						MongoDaoManager.instance().getClusterName(), MongoDaoManager.instance().getHostName(),
						new MongoReparoJobDAO.IStoreCallback() {
							@Override
							public Boolean process(ReparoJobDo jobInMongo) {
								try {
									JobId jobId = JobId.createFromString(jobInMongo.getJobId());
									if (StringUtils.isNotBlank(jobInMongo.getRunsOnHost())
											&& !StringUtils.equalsIgnoreCase(MongoDaoManager.instance().getHostName(),
													jobInMongo.getRunsOnHost())) {
										jobVetoed.setVetoed(true);
										LOG.WARN(this,
												String.format(
														"Job[%s] execution will be vetoed since this job already picked up by other host %s.",
														jobId.toString(), jobInMongo.getRunsOnHost()));
										return false;
									}
								} catch (Exception e) {
									// ignore
								}
								return true;
							}
						});
				if (!jobVetoed.getVetoed()) {
					LOG.INFO(this, "Update the trigger for cron job when triggered: " + jobId.toString()
							+ " with trigger: " + ExecutionContext.getTriggerDescription(jobTrigger));
				}
			} catch (Exception e) {
				LOG.ERROR(this, "Failed to update the trigger of cron job when triggered: " + jobId.toString());
			}
		}

		// Execute the job
		try {
			if (!jobVetoed.getVetoed()) {
				if (!PaasContext.getBooleanProperty("Jobsched.v2.stage.monitoring.enabled", true)) {
					job.execute(ctx);
				} else {
					Boolean stageTimeoutMonitoringEnabled = false;
					List<String> jobNames = PaasContext
							.getListProperty("Jobsched.v2.stage.monitoring.timeout.jobnames");
					if (jobNames != null && !jobNames.isEmpty()) {
						for (String jobName : jobNames) {
							if (StringUtils.containsIgnoreCase(ctx.getJobId().getName(), jobName)) {
								stageTimeoutMonitoringEnabled = true;
							}
						}
					}
					if (!stageTimeoutMonitoringEnabled) {
						if (!PaasContext.getBooleanProperty("Jobsched.v2.stage.monitoring.stack.trace.enabled", true)) {
							job.execute(ctx);
						} else {
							String originThreadName = Thread.currentThread().getName();
							String threadName = "JobExecutionThread#" + ctx.getJobId().toString() + "#"
									+ JobUtils.dateAsString(new Date());
							try {
								try {
									Thread.currentThread().setName(threadName);
								} catch (Exception e) {
									LOG.ERROR(this, "Failed to set threadname to: " + threadName);
								}
								job.execute(ctx);
							} catch (Exception e) {
								LOG.ERROR(this, e, "Error during the running of job: " + ctx.getJobId().toString());
								throw e;
							} finally {
								try {
									if (!StringUtils.equals(Thread.currentThread().getName(), originThreadName)) {
										Thread.currentThread().setName(originThreadName);
									}
								} catch (Exception e) {
									LOG.ERROR(this, "Failed to set threadname to: " + originThreadName);
								}
							}
						}
					} else {
						final ExecutionContext executionContext = ctx;
						JobExecutionThreadFactory threadFactory = new JobExecutionThreadFactory(ctx.getJobId());
						ExecutorService executorService = Executors.newFixedThreadPool(1, threadFactory);
						Future<Boolean> future = executorService.submit(new Callable<Boolean>() {
							public Boolean call() throws Exception {
								job.execute(executionContext);
								return true;
							}
						});
						executorService.shutdown();

						try {
							future.get(PaasContext.getIntProperty("Jobsched.v2.stage.monitoring.timeout", 7200),
									TimeUnit.SECONDS);
						} catch (Exception ex) {
							JSONObject result = (JSONObject) ctx.getJobStateData().getJsonResult();
							JSONObject jobStuckData = new JSONObject();
							jobStuckData.put("Exception", ex.getClass().getSimpleName());
							jobStuckData.put("Message", ex.getMessage());
							jobStuckData.put("Details", ex.toString());
							JSONArray stackTraceElementArr = new JSONArray();
							if (threadFactory.getStackTrace() != null) {
								for (StackTraceElement e : threadFactory.getStackTrace()) {
									StringBuffer sbf = new StringBuffer();
									sbf.append("at ").append(e.toString());
									stackTraceElementArr.add(sbf.toString());
								}
							}
							jobStuckData.put("StackTrace", stackTraceElementArr);
							result.put(JobConstants.JOB_STUCK_DATA, jobStuckData);
							ctx.getJobStateData().setJsonResult(result);
							throw ex;
						} finally {
							if (future != null && !future.isDone()) {
								future.cancel(true);
							}
							executorService.shutdownNow();
						}
					}
				}
			}
		} catch (JobException je) {
			JobExecutionException ex = new JobExecutionException("exception running job", je);
			ex.setUnscheduleAllTriggers(true); // don't try this one again
			ctx.setError();
			ctx.setJobStatusMsg(je.toString());
			throw ex;
		} catch (Throwable te) {
			JobExecutionException ex = new JobExecutionException("Unexpected exeception running job", te);
			ex.setUnscheduleAllTriggers(true); // don't try this one again
			ctx.setError();
			ctx.setJobStatusMsg(te.toString());
			throw ex;
		}

		JobStatusEnum executionResultStatus = ctx.getJobStatus();

		if (JobStatusEnum.COMPLETED != executionResultStatus && JobStatusEnum.ERROR != executionResultStatus
				&& JobStatusEnum.WARNING != executionResultStatus) {

			/*
			 ** Because we manipulate the fire times with delays and timeouts
			 ** marking the job as COMPLETED if context.getNextFireTime() == null
			 ** appears to break BoostrapJob and other long-running jobs. Just
			 * log for now... (tsambar)
			 */

			// Inspect the current status, which might have been changed during
			// this job execution
			try {
				JobDetail dbDetail = SchedulerManager.getInstance().getLocalJobDetail(runtimeDetail.getKey());

				JobStatusEnum dbStatus = JobUtils.getStatus(JobUtils.KEY_JOBSTATUS, dbDetail.getJobDataMap());

				// To preserve endDate
				Object endDate = dbDetail.getJobDataMap().get(JobUtils.KEY_JOBENDDATE);

				if (endDate != null) {
					runtimeMap.put(JobUtils.KEY_JOBENDDATE, endDate);
				}

				if (ctx.getJobStatus() != dbStatus && JobStatusEnum.SUBMITTED != dbStatus) {
					ctx.setJobStatus(dbStatus);
				}

				if (ctx.isCronRunNowGroup()) {
					ctx.setJobStatus(JobStatusEnum.COMPLETED);
					if (endDate == null) {
						runtimeMap.put(JobUtils.KEY_JOBENDDATE, JobUtils.dateAsString(new Date()));
					}
				}
			} catch (Exception e) {
				// KEEPME
				// fail to look up, should not happen, leave the status along
			}

		}
	}

	public static class JobExecutionThreadFactory implements ThreadFactory {
		private JobId jobId;
		private Thread thread;

		JobExecutionThreadFactory(JobId jobId) {
			this.jobId = jobId;
		}

		@Override
		public Thread newThread(Runnable r) {
			Thread t = new Thread(r);
			t.setName("JobExecutionThread#" + jobId.toString() + "#" + JobUtils.dateAsString(new Date()));
			t.setDaemon(true);
			if (thread == null) {
				thread = t;
			}
			return t;
		}

		public StackTraceElement[] getStackTrace() {
			if (thread == null) {
				return new StackTraceElement[] {};
			}
			return thread.getStackTrace();
		}
	}
}
