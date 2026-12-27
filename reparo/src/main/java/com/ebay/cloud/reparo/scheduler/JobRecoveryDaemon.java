package com.ebay.cloud.reparo.scheduler;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import org.apache.commons.lang.StringUtils;
import org.quartz.JobDetail;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.MongoBaseJobDAO;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.node.ArrayNode;

public class JobRecoveryDaemon implements Runnable {

	private boolean keeprunning = true;

	private static JobRecoveryDaemon instance;
	private static ExecutorService executorService;

	private JobRecoveryDaemon() {
	}

	@Override
	public void run() {
		// Recover all running jobs on this host, such as SUBMITTED, EXECUTING,
		// CANCEL_IN_PROGRESS
		while (keeprunning) {
			LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName());
			Set<String> skippedJobIds = new HashSet<String>();
			Set<String> competefailedJobIds = new HashSet<String>();
			Set<ReparoJobDo> needCompeteJobs = new HashSet<ReparoJobDo>();
			Set<ReparoJobDo> needRecoverJobs = new HashSet<ReparoJobDo>();
			Set<ReparoJobDo> recoveredJobs = new HashSet<ReparoJobDo>();
			try {
				Iterator<ReparoJobDo> it = MongoReparoJobDAO.getInstance()
						.fetchRunningJobsByHost(MongoDaoManager.instance().getClusterName(),
								MongoDaoManager.instance().getHostName())
						.iterator();
				LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName()+" got pending list");
				while (it.hasNext()) {
					ReparoJobDo reparoJobDo = it.next();
					try {
						JobDetail jobDetail = SchedulerManager.getInstance().getLocalJobDetail(reparoJobDo.getName(),
								reparoJobDo.getGroup());
						if (jobDetail != null) {
							skippedJobIds.add(reparoJobDo.getJobId());
							continue;
						}
						Calendar calendar = Calendar.getInstance();
					    calendar.setTime(new Date());
					    calendar.add(Calendar.DATE, -1);
					    Date threshold = calendar.getTime();
					    JobId jId = JobId.createFromString(reparoJobDo.getJobId());
					    SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd"); 
					    Date jobDate = null;
					    try{
					    	jobDate = formatter.parse(jId.getGroup());
					    	LOG.INFO(this, ">>> job date is "+jobDate+" for>>>"+reparoJobDo.getJobId());
					    }catch(Exception ignore) {}
						if(reparoJobDo.getLastUpdated().after(threshold) && jobDate!=null && jobDate.after(threshold)) {
							if(StringUtils.containsIgnoreCase(reparoJobDo.getJobStatus(),"CANCEL_IN_PROGRESS")) {
								try {
									MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jId, JobStatusEnum.CANCELLED);
									MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
											JobStatusEnum.CANCELLED.name());
									LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" Recover the CANCEL_IN_PROGRESS job is updated to cancelled >>> %s", reparoJobDo.getJobId()));
								} catch (Exception e) {
									LOG.ERROR(this, e, String.format("Failed to set job status[CANCELLED] from id: %s>>>"+e.getMessage(), reparoJobDo.getJobId()));
								}
							}else {
								needCompeteJobs.add(reparoJobDo);
								LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" Recover the running job is need to recover >>> %s ", reparoJobDo.getJobId()));
							}

						}else {
							
							if(!StringUtils.containsIgnoreCase(reparoJobDo.getName(),"Shark") && !StringUtils.startsWithIgnoreCase(reparoJobDo.getName(),"Cleanup") && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"Patch") && !StringUtils.startsWithIgnoreCase(reparoJobDo.getName(),"Bootstrap") && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"BMMaintenance") && !StringUtils.containsIgnoreCase(reparoJobDo.getName(),"HWValidation")) {
								LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" Recover the running job is ignored as update time is before threshold. >>> %s", reparoJobDo.getJobId()));
								try {
									//JobId jId = JobId.createFromString(reparoJobDo.getJobId());
									MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jId, JobStatusEnum.CANCELLED);
									MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
											JobStatusEnum.CANCELLED.name());
									LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" Recover the running job is updated to cancelled >>> %s", reparoJobDo.getJobId()));
								} catch (Exception e) {
									LOG.ERROR(this, e, String.format("Failed to set job status[CANCELLED] from id: %s>>>"+e.getMessage(), reparoJobDo.getJobId()));
								}
							}else {
								if(!StringUtils.containsIgnoreCase(reparoJobDo.getJobStatus(),"CANCEL_IN_PROGRESS")) {
									needCompeteJobs.add(reparoJobDo);
									LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" Recover the running job is need to recover >>> %s ", reparoJobDo.getJobId()));
								}else {
									try {
										MongoReparoJobDAO.getInstance().findAndModifyJobStatus(jId, JobStatusEnum.CANCELLED);
										MongoBaseJobDAO.getInstance().findJobAndModify(reparoJobDo.getJobId(), "jobStatus",
												JobStatusEnum.CANCELLED.name());
										LOG.INFO(this, String.format(MongoDaoManager.instance().getHostName()+" Recover the CANCEL_IN_PROGRESS job is updated to cancelled >>> %s", reparoJobDo.getJobId()));
									} catch (Exception e) {
										LOG.ERROR(this, e, String.format("Failed to set job status[CANCELLED] from id: %s>>>"+e.getMessage(), reparoJobDo.getJobId()));
									}
								}
							}
						}
					} catch (Exception e) {
						String title = String.format("Failed to recover Reparo job %s on %s", reparoJobDo.getJobId(),
								MongoDaoManager.instance().getHostName());
						LOG.DEBUG(this, e, title);
					}
				}
				LOG.INFO(this, ">>> Start job recover task for host " + MongoDaoManager.instance().getHostName()+" filter on threshold done.");
				LOG.INFO(this, getMsg("SkippedJob", skippedJobIds));

				for (ReparoJobDo competeJob : needCompeteJobs) {
					ReparoJobDo needRecoverJob = MongoReparoJobDAO.getInstance().findAndModifyTargetHost(competeJob,
							MongoDaoManager.instance().getHostName(), SchedulerManager.getClusterName());
					if (needRecoverJob != null) {
						needRecoverJobs.add(needRecoverJob);
					} else {
						competefailedJobIds.add(competeJob.getJobId());
					}
				}
				LOG.INFO(this, getMsg("CompeteFailedJob", competefailedJobIds));

				for (ReparoJobDo recoverJob : needRecoverJobs) {
					try {
						SchedulerManager.getInstance().scheduleRemoteJobLocally(recoverJob);
					} catch (Exception e) {
						LOG.ERROR(this, "JobRecover task run failed on job: " + recoverJob.getJobId() + ", details"
								+ e.getMessage());
					}

					LOG.INFO(this, String.format("Recover the running job %s successfully: ", recoverJob.getJobId()));
					recoveredJobs.add(recoverJob);
				}
			} catch (Throwable e) {
				LOG.ERROR(this, e, "JobRecover task run failed on host " + MongoDaoManager.instance().getHostName()+">>>"+e.getMessage());
			} finally {
				if (needRecoverJobs.size() > 0) {
					LOG.INFO(this, "Successfully recovered all running jobs");
				}

				try {
					long sleepTime = PaasContext.getLongProperty("sched.v2.recovery.inteval", 5 * 60);
					LOG.INFO(this,
							">>> Complete job recovery daemon on host " + MongoDaoManager.instance().getHostName()
									+ ". JobRecoveryDaemon will sleep " + sleepTime + " seconds");
					Thread.sleep(sleepTime * 1000L);
				} catch (Throwable e) {
					LOG.INFO(this, e, "JobRecoveryDaemon sleep got interrupted");
				}
				LOG.INFO(this, ">>> Complete job recovery daemon and keep running: " + keeprunning);
			}

		}
	}

	public static ArrayNode doImmediateRecoveryJobsLocally(String sourceHost, List<String> jobIds)
			throws InterruptedException {
		LOG.INFO(JobFailoverDaemon.class,
				String.format("The follow jobs from host %s will be recoveried due to deployment: %s", sourceHost,
						JacksonUtil.toJSon(jobIds)));
		
		List<ReparoJobDo> resultList = new ArrayList<ReparoJobDo>();
		List<String> tempList = new ArrayList<String>();
		if(jobIds!=null) {
			for(int i=1; i<=jobIds.size(); i++) {
				tempList.add(jobIds.get(i-1));
				if(i%200==0 || i==jobIds.size()) {
					Map<String, String> fieldsMap = new HashMap<String, String>();
					fieldsMap.put("clusterName", SchedulerManager.getClusterName());
					fieldsMap.put("runsOnHost", PaasContext.getFQDN());
					fieldsMap.put("jobId", StringUtils.join(tempList, ","));
					Iterable<ReparoJobDo> iterable = MongoReparoJobDAO.getInstance().findByFields(fieldsMap);
					if(iterable!=null) {
						Iterator<ReparoJobDo> it = iterable.iterator();
						while (it.hasNext()) {
							ReparoJobDo job = it.next();
							resultList.add(job);
						}
					}
					tempList.clear();
				}
			}
		}
		
		
		Iterator<ReparoJobDo> it = resultList.iterator();
		while (it.hasNext()) {
			ReparoJobDo reparoJobDo = it.next();
			try {
				JobDetail jobDetail = SchedulerManager.getInstance().getLocalJobDetail(reparoJobDo.getName(),
						reparoJobDo.getGroup());
				if (jobDetail != null) {
					continue;
				}

				try {
					SchedulerManager.getInstance().scheduleRemoteJobLocally(reparoJobDo);
				} catch (Exception e) {
					LOG.ERROR(JobRecoveryDaemon.class, "JobRecover task run failed on job: " + reparoJobDo.getJobId()
							+ ", details" + e.getMessage());
				}
			} catch (Exception e) {
				String title = String.format("Failed to recover Reparo job %s on %s", reparoJobDo.getJobId(),
						MongoDaoManager.instance().getHostName());
				LOG.DEBUG(JobRecoveryDaemon.class, e, title);
			}
		}

		return null;
	}

	private String getMsg(String jobsTitle, Set<String> jobIds) {
		StringBuilder msg = new StringBuilder(jobsTitle);
		for (String jobId : jobIds) {
			msg = msg.append("jobId :").append(jobId).append(" ");
		}
		return msg.toString();
	}

	public synchronized static void start() {
		if (SchedulerType.LOCAL_SCHEDULER != SchedulerManager.getSchedulerType()) {
			LOG.WARN(JobRecoveryDaemon.class, "Skip the start of JobRecoveryDaemon for the scheduler type: "
					+ SchedulerManager.getSchedulerType());
		}

		LOG.INFO(JobRecoveryDaemon.class, ">>> [start] JobRecoveryDaemon start! ");
		if (instance == null) {
			instance = new JobRecoveryDaemon();
		}
		if (executorService != null) {
			try {
				LOG.DEBUG(JobRecoveryDaemon.class,
						">>> [start] Shutdown the existing executorService and will create new one! ");
				executorService.shutdownNow();
			} catch (Throwable t) {
				LOG.ERROR(JobRecoveryDaemon.class, t, ">>> [start] Unable to shutdown executor service on startup! ");
			}
		}
		LOG.INFO(JobRecoveryDaemon.class, ">>> [start] Create new executorService!");
		executorService = Executors.newFixedThreadPool(1, new ThreadFactory() {
			@Override
			public Thread newThread(Runnable r) {
				Thread t = new Thread(r);
				t.setName("JobRecoveryDaemonThread");
				t.setDaemon(true);
				return t;
			}
		});
		executorService.execute(instance);
	}

	public synchronized static void stop() {
		LOG.INFO(JobRecoveryDaemon.class, ">>> [stop] JobRecoveryDaemon stop! ");
		if (executorService != null) {
			try {
				LOG.INFO(JobRecoveryDaemon.class, ">>> [stop] Shutdown the executorService! ");
				executorService.shutdownNow();
			} catch (Throwable t) {
				LOG.ERROR(JobRecoveryDaemon.class, t, ">>> [stop] Unable to shutdown executor service on stop! ");
			}
		}
		if (instance != null) {
			instance.keeprunning = false;
			instance = null;
		}
	}

}