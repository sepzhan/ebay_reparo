package com.ebay.cloud.reparo.scheduler;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

import org.apache.commons.lang.StringUtils;
import org.apache.http.entity.StringEntity;

import com.ebay.cloud.reparo.bm.management.DefaultPerfromRequest;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.db.mongo.MongoReparoJobDAO;
import com.ebay.cloud.reparo.db.mongo.ReparoJobDo;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring.ReparoQrtzTrigger;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.util.JacksonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import net.sf.json.JSONObject;
import net.sf.json.JSONSerializer;

public class JobFailoverDaemon implements Runnable {

	private boolean keeprunning = true;

	private static boolean executed = false;

	private static JobFailoverDaemon instance = new JobFailoverDaemon();
	private static ExecutorService executorService;

	private Boolean hasFailoverJobsOfLastActiveCluster = false;

	private JobFailoverDaemon() {
	}

	// 5 minutes
	private long notUpdated = PaasContext.getLongProperty("sched.v2.failover.NoUpdateThreshold", 30 * 60 * 1000L);

	@Override
	public void run() {
		while (keeprunning) {
			try {
				// Stand alone instance, skip
				if (!PaasContext.isDev() && PeersManager.getInstance().getOtherActivePeers().isEmpty()) {
					LOG.INFO(this, "Skip the failover for the stand alone instance : "
							+ JacksonUtil.toJSon(PeersManager.getInstance().getActivePeers()));
					continue;
				}

				// hosts with running jobs
				List<MongoReparoJobDAO.LostedServer> hosts = MongoReparoJobDAO.getInstance()
						.findHostsHaveRunningJobPending(new Date(System.currentTimeMillis() - notUpdated));

				// hostsNeedToPing
				List<String> deployedPeers = PeersManager.getInstance().getDeployedPeers();
				List<MongoReparoJobDAO.LostedServer> hostsNeedToPing = new ArrayList<MongoReparoJobDAO.LostedServer>();
				for (MongoReparoJobDAO.LostedServer host : hosts) {
					if (host.getHostname() == null)
						continue;
					if (host.getHostname().equalsIgnoreCase(MongoDaoManager.instance().getHostName())) {
						continue;
					}
					if (PaasContext.isProduction() || deployedPeers.contains(host.getHostname())) {
						hostsNeedToPing.add(host);
					}
				}
				LOG.INFO(this, toMsg("HostNeedToPing: ", hostsNeedToPing));

				// hostsNeedToBeFailOver
				final Integer maxFailoverCount = PaasContext.getIntProperty("sched.v2.failover.host.max.count", 1);
				List<MongoReparoJobDAO.LostedServer> hostsNeedToBeFailOver = new ArrayList<MongoReparoJobDAO.LostedServer>();
				if (!hostsNeedToPing.isEmpty()) {
					for (MongoReparoJobDAO.LostedServer host : hostsNeedToPing) {
						if (isInstanceSchedulerUnhealthy(host)) {
							hostsNeedToBeFailOver.add(host);
							if (hostsNeedToBeFailOver.size() >= maxFailoverCount) {
								break;
							}
						}
					}
				}

				// Compete to update jobs to this host
				if (!hostsNeedToBeFailOver.isEmpty()) {
					LOG.INFO(this, toMsg("HostNeedToBeFailedOver: ", hostsNeedToBeFailOver));
				}

				for (MongoReparoJobDAO.LostedServer host : hostsNeedToBeFailOver) {
					failoverJob(host.getHostname());
				}
				failoverJob(null);

				try {
					if (!hasFailoverJobsOfLastActiveCluster) {
						failoverJobsOfLastActiveCluster();
					}
					hasFailoverJobsOfLastActiveCluster = true;
				} catch (Exception e) {
					LOG.ERROR(this, "failover jobs Of last active cluster failed: " + e.getMessage());
				}
			} catch (Throwable e) {
				LOG.ERROR(this, "JobFailover task run failed: " + e.getMessage());
			} finally {
				try {
					long sleepTime = PaasContext.getLongProperty("sched.v2.failover.inteval", 5 * 60);
					LOG.INFO(this,
							">>> Complete job failover daemon on host " + MongoDaoManager.instance().getHostName()
									+ ". JobFailoverDaemon will sleep " + sleepTime + " seconds");
					Thread.sleep(sleepTime * 1000L);
				} catch (Throwable e) {
					LOG.INFO(this, e, "JobFailoverDaemon sleep got interrupted");
				}
				LOG.INFO(this, ">>> Complete job failover daemon and keep running: " + keeprunning);
			}
		}
	}

	private static Boolean isInstanceSchedulerUnhealthy(MongoReparoJobDAO.LostedServer host) {
		String hostName = host.getHostname();
		String lastUpdated = host.getLastUpdated() != null ? host.getLastUpdated().toString() : "";
		return isInstanceSchedulerUnhealthy(hostName, lastUpdated);
	}

	public static Boolean isInstanceSchedulerUnhealthy(String hostName, String lastUpdated) {
		List<String> activeHosts = PeersManager.getInstance().getActivePeers();
		try {
			String resp = validateInternals(hostName);
			if (resp != null) {
				LOG.DEBUG(JobFailoverDaemon.class,
						String.format("Checking scheduler status of host %s, last upate time: %s, resp: %s", hostName,
								lastUpdated, resp));
				JSONObject json = (JSONObject) JSONSerializer.toJSON(resp);
				JSONObject status = json.getJSONObject("status");
				JSONObject result = json.getJSONObject("result");
				if (status.getInt("statusCode") == 200 && result != null && result.getJSONObject("health") != null
						&& StringUtils.equalsIgnoreCase(result.getJSONObject("health").getString("scheduler.status"),
								"OK")) {
					LOG.DEBUG(JobFailoverDaemon.class, "Skip healthy host: " + hostName + ", current active hosts: "
							+ JacksonUtil.toJSon(activeHosts));
					return false;
				}
			}
			LOG.INFO(JobFailoverDaemon.class, "Unhealthy host detected: " + hostName + ", current active hosts: "
					+ JacksonUtil.toJSon(activeHosts));
			return true;
		} catch (Exception e) {
			LOG.ERROR(JobFailoverDaemon.class, e, "Failure retrieving health of: " + hostName
					+ ", current active hosts: " + JacksonUtil.toJSon(activeHosts));
		}
		return false;
	}

	public static Boolean isInstanceTrafficEnabled(String hostName) {
		List<String> activeHosts = PeersManager.getInstance().getActivePeers();
		try {
			String resp = validateInternals(hostName);
			if (resp != null) {
				LOG.DEBUG(JobFailoverDaemon.class,
						String.format("Checking traffic enabled info of host %s, resp: %s", hostName, resp));
				JSONObject json = (JSONObject) JSONSerializer.toJSON(resp);
				JSONObject result = json.getJSONObject("result");
				if (result != null && result.has("ebay.kernel.ServeTraffic") && StringUtils
						.equalsIgnoreCase(result.getString("ebay.kernel.ServeTraffic"), "TrafficEnabled")) {
					return true;
				}
			}
			return false;
		} catch (Exception e) {
			LOG.ERROR(JobFailoverDaemon.class, e, "Failure retrieving traffic enabled info of: " + hostName
					+ ", current active hosts: " + JacksonUtil.toJSon(activeHosts));
		}
		return false;
	}

	private static String validateInternals(String hostName) throws Exception {
		final JSONObject requestEntity = new JSONObject();
		final StringEntity stEntity = new StringEntity(requestEntity.toString(), "UTF-8");
		stEntity.setContentType("application/json");

		String url = "http://" + hostName + ":8080/reparo/admin/ValidateInternals";
		String tfToken = "Bearer " + DefaultPerfromRequest.getTrustFabricToken();
		String resp = NetworkUtil.perform(url, stEntity, NetworkUtil.OpType.GET, null, null, null, null,
				tfToken, null, NetworkUtil.CHECK_TIMEOUT, true);
		return resp;
	}

	private ObjectNode failoverJob(String hostName) throws Exception {
		Iterable<ReparoJobDo> iterable = MongoReparoJobDAO.getInstance()
				.fetchRunningJobsByHost(MongoDaoManager.instance().getClusterName(), hostName);
		ObjectNode result = failoverJobs(iterable.iterator(), hostName);
		if (result != null && StringUtils.isNotBlank(hostName)) {
			result.put("host", hostName);
			LOG.INFO(JobFailoverDaemon.class, "Failover result:" + result.toString());
		}

		return result;
	}

	private void failoverJobsOfLastActiveCluster() throws Exception {
		Iterable<ReparoJobDo> iterable = MongoReparoJobDAO.getInstance().fetchRunningJobsByHostAndNotInCluster(
				MongoDaoManager.instance().getClusterName(), MongoDaoManager.instance().getHostName());
		Iterator<ReparoJobDo> iterator = iterable.iterator();
		if (!iterator.hasNext()) {
			LOG.INFO(this, "No job required to be failovered from last active cluster");
			return;
		}
		while (iterator.hasNext()) {
			ReparoJobDo job = iterator.next();
			try {
				if (StringUtils.equalsIgnoreCase(job.getClusterName(), SchedulerManager.getClusterName())) {
					// Skip the jobs already in current cluster
					continue;
				}
				ReparoJobDo updatedJob = MongoReparoJobDAO.getInstance().findAndModifyTargetHost(job, null,
						job.getClusterName());
				if (updatedJob == null) {
					LOG.ERROR(this, "Failed to failoverJobOfLastActiveCluster, will try next time: " + job.getJobId());
				} else {
					LOG.INFO(this, "Successfully failoverJobOfLastActiveCluster: " + job.getJobId());
				}
			} catch (Exception e) {
				LOG.ERROR(this, e, "Failed to failoverJobOfLastActiveCluster, will try next time: " + job.getJobId()
						+ ", details: " + e.getMessage());
				throw e;
			}
		}
	}

	public static ArrayNode doImmediateFailoverJobsLocally(String runsOnHost, String clusterName, List<String> jobIds)
			throws InterruptedException {
		// IMPORTANT
		// Wait for the shutdown of source instance, it will take 5 seconds for
		// "catalina.sh stop" command
		if (!PaasContext.isDev()) {
			Thread.sleep(10000);
		}
		MongoReparoJobDAO.LostedServer lostedServer = new MongoReparoJobDAO.LostedServer(runsOnHost, new Date());
		// Do failover
		if (!isInstanceSchedulerUnhealthy(lostedServer)) {
			// False alarm
			LOG.WARN(JobFailoverDaemon.class, "Ignore the immediate failover request from active host: " + runsOnHost);
		} else {
			LOG.INFO(JobFailoverDaemon.class,
					String.format("The follow jobs from host %s will be failover due to deployment: %s", runsOnHost,
							JacksonUtil.toJSon(jobIds)));
			
			List<ReparoJobDo> resultList = new ArrayList<ReparoJobDo>();
			List<String> tempList = new ArrayList<String>();
			if(jobIds!=null) {
				for(int i=1; i<=jobIds.size(); i++) {
					tempList.add(jobIds.get(i-1));
					if(i%200==0 || i==jobIds.size()) {
						Map<String, String> fieldsMap = new HashMap<String, String>();
						fieldsMap.put("clusterName", clusterName);
						fieldsMap.put("runsOnHost", runsOnHost);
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
			
			
			JsonNode result = failoverJobs(resultList.iterator(), runsOnHost);
			LOG.INFO(JobFailoverDaemon.class, "Immediate Failover result:" + result.toString());

			ArrayNode competeSuccJobIds = (ArrayNode) result.get("competeSuccJobIds");
			return competeSuccJobIds;
		}
		return null;
	}

	private static ObjectNode failoverJobs(Iterator<ReparoJobDo> iterator, String runsOnHost) {
		ObjectNode result = new ObjectNode(JsonNodeFactory.instance);

		ArrayNode competeSuccJobIds = new ArrayNode(JsonNodeFactory.instance);
		List<ReparoJobDo> targetJobs = new ArrayList<>();
		List<String> jobIds = new ArrayList<>();
		ArrayNode competefailedJobIds = new ArrayNode(JsonNodeFactory.instance);
		ArrayNode skipedJobIds = new ArrayNode(JsonNodeFactory.instance);

		List<ReparoQrtzTrigger> triggers = null;
		try {
			triggers = SchedulerManager.getInstance().getLocalSchedulerMonitoring().getTriggers(null, null, null);
		} catch (SQLException e) {
			// ignore
		}
		while (iterator.hasNext()) {
			ReparoJobDo job = iterator.next();
			if (StringUtils.isBlank(runsOnHost) && SchedulerManager.getInstance()
					.rescheduleRecommended(JobId.createFromString(job.getJobId()), job.getJobdata(), triggers)) {
				// Current scheduler is busy, skip
				skipedJobIds.add(job.getJobId());
				continue;
			}

			if (!StringUtils.equalsIgnoreCase(job.getClusterName(), SchedulerManager.getClusterName())
					|| (StringUtils.isNotBlank(runsOnHost)
							&& !StringUtils.equalsIgnoreCase(job.getRunsOnHost(), runsOnHost))
					|| (StringUtils.isNotBlank(runsOnHost)
							&& StringUtils.equalsIgnoreCase(PaasContext.getFQDN(), runsOnHost))) {
				// The failover only happens in the instances with same
				// cluster
				skipedJobIds.add(job.getJobId());
				continue;
			}
			targetJobs.add(job);
		}

		// Only failover half jobs per time
		Integer count = targetJobs.size() % 2 == 0 ? targetJobs.size() / 2 : targetJobs.size() / 2 + 1;
		for (Integer index = 0; index < count; index++) {
			ReparoJobDo job = targetJobs.get(index);
			ReparoJobDo updatedJob = MongoReparoJobDAO.getInstance().findAndModifyTargetHost(job,
					MongoDaoManager.instance().getHostName(), SchedulerManager.getClusterName());
			if (updatedJob == null) {
				competefailedJobIds.add(job.getJobId());
			} else {
				competeSuccJobIds.add(job.getJobId());
				jobIds.add(job.getJobId());
			}
		}

		if (!jobIds.isEmpty() && StringUtils.isNotBlank(runsOnHost)) {
			LOG.INFO(JobFailoverDaemon.class,
					String.format("Failover Jobs Ack to %s: %s", runsOnHost, JacksonUtil.toJSon(jobIds)));
			JobMessageManager.instance().notifyFailoverJobsAck(jobIds, runsOnHost);
		}

		result.put("competeSuccJobIds", competeSuccJobIds);
		result.put("competefailedJobIds", competefailedJobIds);
		result.put("skipedJobIds", skipedJobIds);
		return result;
	}

	private String toMsg(String title, List<MongoReparoJobDAO.LostedServer> hostsNeedToPing) {
		StringBuilder msg = new StringBuilder(title + " ");
		for (MongoReparoJobDAO.LostedServer server : hostsNeedToPing) {
			msg.append(" hostname: " + server.getHostname());
			if (server.getLastUpdated() != null)
				msg.append(", lastedUpdatetime: " + server.getLastUpdated().toString());
		}
		return msg.toString();
	}

	public synchronized static void start() {
		if (SchedulerType.LOCAL_SCHEDULER != SchedulerManager.getSchedulerType()) {
			LOG.WARN(JobFailoverDaemon.class, "Skip the start of JobFailoverDaemon for the scheduler type: "
					+ SchedulerManager.getSchedulerType());
		}

		if (executed) {
			LOG.WARN(JobFailoverDaemon.class, "Job fail over daemon is already running");
			return;
		}
		executed = true;
		instance.keeprunning = true;
		LOG.DEBUG(JobFailoverDaemon.class, ">>> JobFailoverDaemon start! ");
		if (executorService != null) {
			try {
				executorService.shutdownNow(); // shutdown the old one
			} catch (Throwable t) {
				LOG.DEBUG(JobFailoverDaemon.class, ">>> [start] Unable to shutdown executor service on startup! ");
			}
		}
		LOG.DEBUG(JobFailoverDaemon.class, ">>> [start] Create new executorService! ");
		executorService = Executors.newFixedThreadPool(1, new ThreadFactory() {
			@Override
			public Thread newThread(Runnable r) {
				Thread t = new Thread(r);
				t.setName("JobFailoverDaemonThread");
				t.setDaemon(true);
				return t;
			}
		});
		executorService.execute(instance);
	}

	public synchronized static void stop() {
		executed = false;
		LOG.DEBUG(JobFailoverDaemon.class, ">>> JobFailoverDaemon stop! ");
		if (executorService != null) {
			try {
				LOG.DEBUG(JobFailoverDaemon.class,
						">>> [stop] Shutdown the existing executorService and will create new one! ");
				executorService.shutdownNow();
			} catch (Throwable t) {
				LOG.DEBUG(JobFailoverDaemon.class, ">>> [stop] Unable to shutdown executor service on stop! ");
			}
		}
		if (instance != null) {
			instance.keeprunning = false;
		}
	}
}
