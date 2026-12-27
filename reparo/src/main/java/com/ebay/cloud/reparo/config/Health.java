package com.ebay.cloud.reparo.config;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.naming.NamingException;

import net.sf.json.JSONObject;
import net.sf.json.JSONSerializer;

import org.apache.commons.dbutils.handlers.MapListHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;
import org.apache.commons.lang.StringUtils;
import org.monstor.client.MonstorConfigManager;
import org.monstor.client.RequestFactory;
import org.monstor.client.config.FountConfig;
import org.monstor.client.operations.common.Filter;
import org.monstor.client.operations.common.FilterFactory;
import org.monstor.client.operations.common.Options;
import org.monstor.client.operations.common.ReadConsistency;
import org.monstor.client.operations.common.Filter.Condition;
import org.monstor.client.operations.query.QueryRequest;
import org.monstor.client.operations.query.QueryResponse;

import com.ebay.cloud.reparo.auth.AuthManager;
import com.ebay.cloud.reparo.auth.Authenticate;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.cms.CMSManager;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.db.mongo.MongoDaoManager;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.messaging.MessagingManager;
import com.ebay.cloud.reparo.net.NetDbConnPool;
import com.ebay.cloud.reparo.nova.NovaManager;
import com.ebay.cloud.reparo.peers.PeersManager;
import com.ebay.cloud.reparo.scheduler.LocalSchedulerMonitoring;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.SchedulerType;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingCounter;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.EmailClient;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.PropertyExpander;
import com.ebay.cloud.sec.ldap.LDAPPlugIn;
import com.ebay.cloud.sec.util.CloudSecurityException;
import com.ebay.platform.security.trustfabric.client.TfTokenClientFactory;
import com.ebay.platform.security.trustfabric.client.common.Realm;

public class Health
{
	public static final int OUTAGE_INITIALIZED = 500;
	public static final int OUTAGE_MMI = 501;
	public static final int OUTAGE_JOBS = 502;
	public static final int OUTAGE_IAAS = 503;
	public static final int OUTAGE_MANUAL = 504;
	public static final int OUTAGE_AUTH = 505;
	public static final int OUTAGE_LDAP = 506;
	public static final int OUTAGE_ODB = 507;
	public static final int OUTAGE_CMS = 508;
	public static final int OUTAGE_PAAS = 509;
	public static final int OUTAGE_FIREWALLS = 510;
	public static final int OUTAGE_SCHEDULER = 511;
	public static final int OUTAGE_OPENSTRATUS = 512;
	public static final int OUTAGE_MYSQL = 513;
	public static final int OUTAGE_CLAW = 514;
	public static final int OUTAGE_JIRA = 515;
	public static final int OUTAGE_TRACE = 516;
	public static final int OUTAGE_DNS = 517;
	public static final int OUTAGE_INSTALLSVC = 518;
	public static final int OUTAGE_LBMS = 519;
	public static final int OUTAGE_PHANTOM = 522;
	public static final int OUTAGE_STACKSTASH = 523;

	public static final int[] OUTAGES = {
		OUTAGE_AUTH, OUTAGE_CMS, OUTAGE_DNS, OUTAGE_FIREWALLS, 
		OUTAGE_INITIALIZED, OUTAGE_INSTALLSVC, OUTAGE_JIRA, OUTAGE_JOBS, 
		OUTAGE_LBMS, OUTAGE_MANUAL, OUTAGE_MMI, OUTAGE_MYSQL, 
		OUTAGE_SCHEDULER};

	private static final class Counters {
		public static final RollingCounter
		CPU = RollingCounter.getCounter("Health.CPU", "CPU usage", true),
		Threads = RollingCounter.getCounter("Health.Threads", "Thread count", true),
		Memory = RollingCounter.getCounter("Health.MemoryMB", "Memory usage", true),
		// TriggerFiredRate = RollingCounter.getCounter("Health.SimpleTriggerFiredRate", "Simple trigger fired rate", true),
		// SimpleTrigger = RollingCounter.getCounter("Health.SimpleTrigger", "Simple trigger count", true),
		// TriggerFired = RollingCounter.getCounter("Health.SimpleTriggerFired", "Trigger fired count", true),
		// JobdataCache = RollingCounter.getCounter("Health.JobDatasCached", "The number of Job data cached", true);
		NumberOfJobs = RollingCounter.getCounter("Jobs.NumberOfJobs", "The number of jobs triggered", true),
		NumberOfScheduledJobs = RollingCounter.getCounter("Jobs.NumberOfScheduledJobs", "The number of jobs staying in scheduled", true),
		NumberOfRunningJobs = RollingCounter.getCounter("Jobs.NumberOfRunningJobs", "The number of jobs running", true),
		FiredRateOfJobs = RollingCounter.getCounter("Jobs.FiredRateOfJobs", "The fired rate of jobs triggered", true),
		MaxScheduleTimeInSeconds = RollingCounter.getCounter("Jobs.MaxScheduleTimeInSeconds", "The max time of jobs staying in scheduled", true),
		AverageScheduleTimeInSeconds = RollingCounter.getCounter("Jobs.AverageScheduleTimeInSeconds", "The average time of jobs staying in scheduled", true),
		RunningThreadsCount = RollingCounter.getCounter("Jobs.RunningThreadsCount", "The running worker threads count over all intances", true);
	}

	public static void timers() {
		OperatingSystemMXBean o = (OperatingSystemMXBean)ManagementFactory.getOperatingSystemMXBean();
		Counters.CPU.set((int)(100.0 * o.getSystemLoadAverage() / o.getAvailableProcessors()));

		ThreadMXBean t = ManagementFactory.getThreadMXBean();
		Counters.Threads.set(t.getThreadCount());

		double freeMemory = Runtime.getRuntime().freeMemory();
		double totalMemory = Runtime.getRuntime().totalMemory();
		double usedMemory = totalMemory - freeMemory;
		Counters.Memory.set((int)(usedMemory / (1024 * 1024)));

		// collectSimpleTriggerFiredRate();
		try {
			checkJobSystemMetrics();
		} catch (Exception e) {
			LOG.ERROR(Health.class, e, "Failed to check the metrics of job system");
		}
	}

	public static void checkJobSystemMetrics() {
		if (SchedulerManager.getSchedulerType() != SchedulerType.LOCAL_SCHEDULER) {
			return;
		}

		//if (!PaasContext.isDev()) {
			JSONObject instanceJobMetrics = LocalSchedulerMonitoring.getAllInstanceJobMetrics(null, true);
			Counters.NumberOfJobs.set(instanceJobMetrics.getInt("numberOfJobs"));
			Counters.NumberOfScheduledJobs.set(instanceJobMetrics.getInt("numberOfScheduledJobs"));
			Counters.NumberOfRunningJobs.set(instanceJobMetrics.getInt("numberOfRunningJobs"));
			Counters.FiredRateOfJobs.set(instanceJobMetrics.getInt("numberOfRunningJobs"));
			Counters.MaxScheduleTimeInSeconds.set(instanceJobMetrics.getLong("maxScheduleTimeInSeconds"));
			Counters.AverageScheduleTimeInSeconds.set(instanceJobMetrics.getLong("averageScheduleTimeInSeconds"));
			Counters.RunningThreadsCount.set(instanceJobMetrics.getInt("runningThreadCount"));
		//}
	}

	public static void checkProcessOfQuartz() {
		LOG.DEBUG(Health.class, "Cron Job for checking the process which access Quartz table of QRTZ_LOCKS begins.");
		int stackthreshold = PaasContext.getIntProperty("ctx.quartz.lock.stack", 180);
		String query = "SHOW PROCESSLIST;";
		List<Map<String, String>> stacksessions = new ArrayList<Map<String, String>>();
		String querycontent = PaasContext.getProperty("ctx.quartz.lock.queryforlock");
		try {
			List<Map<String, Object>> rows = DBAccess.query(new MapListHandler(), query);
			int i = 0;
			while (i < rows.size()) {
				Map<String, Object> row = rows.get(i);
				StringBuilder sb = new StringBuilder();
				Map<String, String> session = new HashMap<String, String>();
				for (Map.Entry<String, Object> entry : row.entrySet()) {
					String columnValue = entry.getValue() == null ? null : String.valueOf(entry.getValue());
					if (columnValue==null || columnValue.isEmpty()) {
						continue;
					}
					String fieldName = entry.getKey();
					if (fieldName == null || fieldName.isEmpty()) {
						String msg = "Field Name missing for the " + i + " record.";
						LOG.ERROR(Health.class, msg);
						continue;
					}
					fieldName = fieldName.toLowerCase().trim();
					if (fieldName.contains("id")) {
						session.put("sessionId", columnValue);
					} else if (fieldName.contains("info")) {
						session.put("SQL", columnValue);
					} else if (fieldName.contains("time")) {
						session.put("Time", columnValue);
					} else if (fieldName.contains("host")) {
						session.put("host", columnValue);
					}
					sb.append(fieldName+ " : " +  columnValue + " | ");
				}
				LOG.DEBUG(Health.class, sb.toString());
				String cmd = session.get("SQL");
				if (cmd == null || cmd.isEmpty()) {
					i++;
					continue;
				}
				if (querycontent!=null && !querycontent.isEmpty()) {
					querycontent = querycontent.toLowerCase().trim();
				}
				if (querycontent!=null && !querycontent.isEmpty() && cmd!=null && !cmd.isEmpty() && cmd.toLowerCase().trim().contains(querycontent)) {
					String timeString = session.get("Time");
					int time = 0;
					try {
						time = Integer.valueOf(timeString);
					} catch (Exception e) {
						LOG.ERROR(Health.class, e, "Failed to tranform " + timeString + " to integer.");
						i++;
						continue;
					}
					if (time>=stackthreshold)
						stacksessions.add(session);
				} else {
					i++;
					continue;
				}
				i++;
			}
			LOG.INFO(Health.class, "Found " + stacksessions.size() + " sessions waiting too long[threshold: " + stackthreshold + "] to compete for the Quartz table lock.");
			sendAlert(stacksessions);
		} catch(Exception e) {
			LOG.ERROR(Health.class, e, "Failure to query Quartz table locks.");
		} finally {
			LOG.DEBUG(Health.class, "Cron Job for checking the process which access Quartz table of QRTZ_LOCKS is completed.");
		}
	}
	
	private static void sendAlert(List<Map<String, String>> stacksessions) throws Exception {
		if (stacksessions==null || stacksessions.isEmpty()) {
			LOG.DEBUG(Health.class, "There is no session stacking to compete for the lock.");
			return ;
		} 
		String subject = "CheckQuartzLocksJob result when " + DateUtil.now();
		String receiver = PaasContext.getProperty("ctx.email", "DL-eBay-Cloud-Remediation@ebay.com");
		EmailClient client = EmailClient.getInstance();
		String template =  PaasContext.getProperty("ctx.mail.notify.checkQuartzLocks.template");
		Map<String, String> properties = new HashMap<String, String>();
		properties.put("title", subject);
		properties.put("processCount", String.valueOf(stacksessions.size()));
		String processesInfo = formatProcesses(stacksessions);
		properties.put("processesInfo", processesInfo);
		String cc = null, bcc = null;
		String content = PropertyExpander.expandFile(PaasContext.getHome() + template, properties);
		client.sendHTML(subject, content, receiver, cc, bcc);
		LOG.INFO(Health.class, "[Quartz Lock Check Alert Monitor] sessions: " + processesInfo + " | email content: " + content + " | title: " + subject + " | process count: "+ stacksessions.size() + " | receiver: " + receiver + ".");
		LOG.DEBUG(Health.class, "CheckQuartzLocks Notification send to " + receiver);
	}
	
	/**
	 * @param sessions
	 * @return
	 */
	private static String formatProcesses(List<Map<String, String>> sessions) {
		if (sessions==null || sessions.size()<=0){
			return "";
		}
		StringBuffer sb = new StringBuffer();
		sb.append("<table border=\"1\" cellpadding=\"0\" cellspacing=\"0\">");
		sb.append("<tr>");
		sb.append("<th>Session ID</th>");
		sb.append("<th>Time</th>");
		sb.append("<th>SQL</th>");
		sb.append("<th>Host</th>");
		sb.append("</tr>");
		for(Map<String, String> session : sessions) {
			sb.append("<tr>");
			sb.append("<td>").append(session.containsKey("sessionId") ? session.get("sessionId") : "").append("</td>");
			sb.append("<td>").append(session.containsKey("Time") ? session.get("Time") : "").append("</td>");
			sb.append("<td>").append(session.containsKey("SQL") ? session.get("SQL") : "").append("</td>");
			sb.append("<td>").append(session.containsKey("host") ? session.get("host") : "").append("</td>");
			sb.append("</tr>");
		}
		sb.append("</table>");
		return sb.toString();
	}

	public static void check() {
		StringBuilder outages = new StringBuilder();
		List<Integer> outageCodes = new ArrayList<Integer>();
		PaasContext.setStatus("healthcheck", DateUtil.format(new java.util.Date()));
		checkTrace();
		if (!checkFirewalls()) {
			outageCodes.add(OUTAGE_FIREWALLS);
			outages.append("FIREWALLS ");
			PaasContext.setFirewallsHealth(false);
		} else {
			PaasContext.setFirewallsHealth(true);
		}

		if (!checkScheduler()) {
			outageCodes.add(OUTAGE_SCHEDULER);
			outages.append("SCHEDULER ");
		}

		int retries = PaasContext.getIntProperty("ctx.health.retries", 3);
		int retryMsec = PaasContext.getIntProperty("ctx.health.retrySec", 3) * 1000;


		int tries = 0;
		boolean ok = false;
		
		
		// Check IAAS (auth)
		/*
		while (tries < retries && !ok) {
			tries++;
			ok = checkIaas();
			if (!ok) {
				try {
					Thread.sleep(retryMsec);
				} catch (Exception e) {
					//ignore
				}
			}
		}
		PaasContext.setIAASHealth(ok);
		if (!ok) {
			outageCodes.add(OUTAGE_IAAS);
			outages.append("IAAS ");
		}*/

		// Verify authentication works through keystone
		if (PaasContext.getBooleanProperty("ctx.health.keystone.auth.enable", true)) {
			AuthManager authManager = AuthManager.getInstance();
			if (authManager == null || !authManager.checkAuth()) {
				outageCodes.add(OUTAGE_AUTH);
				outages.append("AUTH ");
				PaasContext.setStatus("keystone(ldap).auth", "DOWN: Failure generating authentication token");
			} else {
				PaasContext.setStatus("keystone(ldap).auth", "OK");
			}
		} else {
			PaasContext.clearStatus("keystone(ldap).auth");
		}

		// Check JobsManager (jobs)
		try {
			JobsManager jobsManager = JobsManager.getInstance();
			if (jobsManager == null) {
				PaasContext.setStatus("jobsmanager.jobs", "DOWN: exception");
				outageCodes.add(OUTAGE_JOBS);
				outages.append("JOBS ");
				PaasContext.setJobsHealth(false);
			} else {
				PaasContext.setJobsHealth(true);
				if (jobsManager.isPaused()) {
					outageCodes.add(OUTAGE_MANUAL);
					outages.append("JOBS-PAUSED ");
					PaasContext.setStatus("jobsmanager.status", "DOWN: paused");
				} else {
					PaasContext.setStatus("jobsmanager.status", "OK");
					try {
						jobsManager.jobs(null, SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 1, 
								null, null, null, null, null);
					}catch(Exception e) {
						if(StringUtils.containsIgnoreCase(e.getMessage(),"NoClassDefFoundError")) {
							boolean result = false;
							Future<Boolean> future = null;
					        final ExecutorService executor = PaasContext.newSingleThreadExecutor(3000);
					        try {
					            future = executor.submit(new Callable<Boolean>() {
					                public Boolean call() throws Exception {
					                	try {
					        	        	String appName = "reparotess";
					        	        	String realm = Realm.DEV.toString();
					        	        	String logicalHost = "monstor-featurelease";
					        	        	System.setProperty("POOL_NAME", appName);
					        	        	
					        	        	if (PaasContext.isProduction()) {
					        	        		// DB environment:  staging, feature, lpsan, prod or sandbox
					        	        		System.setProperty("DB_ENV", "prod");
					        	        		// Pool type:  dev, feature, staging, or production
					        	        		System.setProperty("POOL_TYPE", "production");
					        	        		realm = Realm.PRODUCTION.toString();
					        	        		logicalHost = "monstor-mptp";
					        	        	}else if (PaasContext.isDev()) {
					        	    			System.setProperty("DB_ENV", "feature");
					        	    			System.setProperty("POOL_TYPE", "feature");
					        	        	}else {
					        	        		System.setProperty("DB_ENV", "staging");
					        	        		System.setProperty("POOL_TYPE", "staging");
					        	        		realm = Realm.STAGING.toString();
					        	        	}
					        				TfTokenClientFactory.initialize(appName, realm);
					        				FountConfig config = new FountConfig(logicalHost);
					        				config.setRegion("NA");
					        				MonstorConfigManager.setDefaultConfig(config);
					        				MonstorConfigManager.init();
					        				
					        				RequestFactory fac = RequestFactory.of(PaasContext.getProperty("reparo.nudoc.cluster", "Reparocluster"));
					        				Filter filter = FilterFactory.createFilter("clusterName", Condition.PATTERN_MATCH, "^.*reparo");
					        				QueryRequest req = fac.startQueryOnRoot().setOption(Options.READ_CONSISTENCY, ReadConsistency.STRONG.name()).match(filter).setTimeout(PaasContext.getIntProperty("reparo.nudata.query.timeout", 10000));
					        				QueryResponse response = req.execute();
					        				int result = response.getDocuments().size();
					        				LOG.INFO(this, "health check>>>Nudoc read success on "+realm +" with result "+result);
					        				return true;
					        	        }catch(Throwable e1) {
					        	        	LOG.ERROR(this, e1, "Failure Init Nudata client>>>"+e1.getMessage());
					        	        }
					                	return false;
					                }
					            });
					            result = future.get(30, TimeUnit.SECONDS);
					        } catch (Throwable e2) {
					        	LOG.ERROR(e2,"health check>>>Failure Init Nudata client>>>"+e2.getMessage());
					        } finally {
					            if (future != null && !future.isDone()) {
					                future.cancel(true);
					            }
					            executor.shutdownNow();
					        }
					        if(result) {
					        	jobsManager.jobs(null, SchedulerManager.StatusDetailLevel.JOB_SUMMARY, null, null, 0, 1, 
										null, null, null, null, null);					        	
					        }else {
					        	throw e;
					        }
						}else {
							throw e;
						}
					}
					PaasContext.setStatus("jobsmanager.jobs", "OK");
				}
			}
		} catch (Exception e) {
			LOG.ERROR(Health.class, e, "Failure querying jobs manager. "+e.getMessage());
			PaasContext.setStatus("jobsmanager.jobs", "DOWN: exception");
			outageCodes.add(OUTAGE_JOBS);
			outages.append("JOBS ");
			PaasContext.setJobsHealth(false);
		}


		if (!checkMySQL()) {
			outageCodes.add(OUTAGE_MYSQL);
			outages.append("MYSQL ");
		}

		if (!checkLDAP()) {
			outageCodes.add(OUTAGE_LDAP);
			outages.append("LDAP ");
		}
		
		if (!checkLDAPGroup()) {
			PaasContext.setStatus("ldap.listgroup", "DOWN: exception");			
		}else{
			PaasContext.setStatus("ldap.listgroup", "OK");
		}

		/*if (PaasContext.getBooleanProperty("odb.enable", true) &&
            !checkHttp("odb.httpget", 
            PaasContext.getProperty("odb.uri.validate", PaasContext.getProperty("odb.uri")))) {
                outageCodes.add(OUTAGE_ODB);
                outages.append("ODB ");
        }*/

		if (PaasContext.isProduction() || PaasContext.isPaypal()) {
//			if (PaasContext.isProduction() &&
//					!checkHttp("claw.httpget", PaasContext.getProperty("claw.portal.uri"))) {
//				outageCodes.add(OUTAGE_CLAW);
//				outages.append("CLAW ");
//				PaasContext.setCLAWHealth(false);
//			} else {
//				PaasContext.setCLAWHealth(true);
//			}

			/* 
			 ** DNS health checks are disabled as the zones check used initially is
			 ** too large a query and times out. Until we have a simple DNS health URI we
			 ** can rely on, we are commenting this out (tsambar).
			 **
			 ** if (!checkHttp("dns.httpget", PaasContext.getProperty("dns.health.uri"))) {
			 **  outageCodes.add(OUTAGE_DNS);
			 **  outages.append("DNS ");
			 ** }
			 */

			//INSTALLSVC has been removed from our usage
			/*
			if (!StringUtils.isBlank(PaasContext.getProperty("installsvc.override.uri"))) {
				if (!checkHttp("installsvcphx.httpget", "http://"+PaasContext.getProperty("installsvc.override.uri"))) {
					outageCodes.add(OUTAGE_INSTALLSVC);
					outages.append("INSTALLSVC ");
				}
			} else {
				if (!checkHttp("installsvcslc.httpget", PaasContext.getProperty("installsvc.slc.uri")) &&
						!checkHttp("installsvcphx.httpget", PaasContext.getProperty("installsvc.phx.uri")) &&
						!checkHttp("installsvclvs.httpget", PaasContext.getProperty("installsvc.lvs.uri")) &&
						!checkHttp("installsvclux.httpget", PaasContext.getProperty("installsvc.lux.uri")) &&
						!checkHttp("installsvcams.httpget", PaasContext.getProperty("installsvc.ams.uri")) &&
						!checkHttp("installsvcsyd.httpget", PaasContext.getProperty("installsvc.syd.uri"))) {
					outageCodes.add(OUTAGE_INSTALLSVC);
					outages.append("INSTALLSVC ");
				}
			}*/
			
			if (PaasContext.isProduction()) {
				if (!checkHttp("lbms.httpget", PaasContext.getProperty("lb.rest.health.uri"))) {
					outageCodes.add(OUTAGE_LBMS);
					outages.append("LBMS ");
				}

//				if (!checkHttp("netranger.httpget", PaasContext.getProperty("netranger.uri"))) {
//					outageCodes.add(OUTAGE_NETRANGER);
//					outages.append("NETRANGER ");
//				}

//				if (!checkHttp("paas.httpget", PaasContext.getProperty("cmpaas.rest.uri"))) {
//					outageCodes.add(OUTAGE_PAAS);
//					outages.append("PAAS ");
//				}
				
			}

			/*
			if (PaasContext.getBooleanProperty("nova.enable", false)) {
				tries = 0;
				ok = false;
				while (tries < retries && !ok) {
					tries++;
					ok = checkNova();
					if (!ok) {
						try {
							Thread.sleep(retryMsec);
						} catch (Exception e) {
							//ignore
						}
					}
				}
				if (!ok) {
					outageCodes.add(OUTAGE_OPENSTRATUS);
					outages.append("OPENSTRATUS ");
				}
			}*/
		}
		/*
		if (PaasContext.isProduction()){
			//check stackstash
			tries = 0;
			ok = false;
			while (tries < retries && !ok) {
				tries++;
				ok = checkStackstash();
				if (!ok) {
					try {
						Thread.sleep(retryMsec);
					} catch (Exception e) {
						//ignore
					}
				}
			}
			if (!ok) {
				//outageCodes.add(OUTAGE_STACKSTASH);
				//outages.append("STACKSTASH ");
				LOG.INFO(Health.class, "Stackstash elasticsearch cluster is not healthy. Not displaying a banner as it doesn't impact Reparo jobs.");
				PaasContext.setStatus("STACKSTASH", "RED: Stackstash elasticsearch cluster is not healty.");
			} else {
				PaasContext.setStatus("STACKSTASH", "GREEN: Stackstash elasticsearch cluster is healthy.");
			}

			if (PaasContext.getBooleanProperty("trace.enable", false) &&
					!checkHttp("jira.httpget", PaasContext.getProperty("trace.portal.uri"))) {
				outageCodes.add(OUTAGE_TRACE);
				outages.append("TRACE ");
			}
		}*/

		if (PaasContext.isProduction() && PaasContext.getBooleanProperty("phantom.enable", false) &&
				!checkHttp("phantom.httpget", PaasContext.getProperty("phantom.health.uri"))) {
			//outageCodes.add(OUTAGE_PHANTOM);
			//outages.append("PHANTOM ");
		}

		if (PaasContext.getBooleanProperty("cms.enable", false)) {
			tries = 0;
			ok = false;
			while (tries < retries && !ok) {
				tries++;
				ok = checkCMS();
				if (!ok) {
					try {
						Thread.sleep(retryMsec);
					} catch (Exception e) {
						//ignore
					}
				}
			}
			PaasContext.setCMSHealth(ok);
			if (!ok) {
				outageCodes.add(OUTAGE_CMS);
				outages.append("CMS ");
			}
		}

		checkPeers();

		PaasContext.setHealth((outageCodes.size() == 0), false, outageCodes, 
				outages.toString(), "Health");
		try{
		   // PeersManager.getInstance().setCurrentInstanceAttribute(PeersManager.INSTANCE_STATUS_HEALTH,
		   //        PaasContext.statusToMessage());
		}catch(Exception e){
		    LOG.WARN(Health.class, "Cannot save the status to the instance attribute");
		}
		try {
			if (outageCodes.size() > 0) {
				CacheManager cache = CacheManager.getInstance();
				long lastAlert = 0;
				if (cache != null && cache.isRunning()) {
					String lastCached = (String)cache.get("Reparo-lastAlert");
					if (lastCached != null) {
						lastAlert = Long.parseLong(lastCached);
					}
				}
				if (lastAlert == 0) {
					String lastLocal = PaasContext.getStatus("lastAlert", null);
					if (lastLocal != null) {
						long aTime = Long.parseLong(lastLocal);
						if (aTime > lastAlert) {
							lastAlert = aTime;
						}
					}
				}

				Calendar c = Calendar.getInstance();
				long alertTime = c.getTime().getTime() / 1000;
				int alertSec = PaasContext.getIntProperty("ctx.health.alertSec", 1800);
				c.add(Calendar.SECOND, -alertSec);
				long beforeTime = c.getTime().getTime() / 1000;
				final String alertStr = Long.toString(alertTime);
				PaasContext.setStatus("lastAlert", alertStr);

				if (lastAlert < beforeTime) {
					if (MessagingManager.isAvailable() && PaasContext.isProduction()) {
						MessagingManager.getInstance().send(MessagingManager.CATEGORY.status,
								MessagingManager.TYPE.SYSTEM, PaasContext.getHostname(),
								"Reparo is unhealthy; services down: " + outages.toString(),
								null);
					}
					String subject = "Reparo Unhealthy: " + DateUtil.now();
					Map<String, String> properties = new HashMap<String, String>();
					properties.putAll(PaasContext.getProperties());
					properties.put("subject", subject);
					properties.put("healthStatus", getStatus());
					properties.put("status", PaasContext.statusToHTML());
					EmailClient client = EmailClient.getInstance();
					if (client.sendHTML(subject,
							PropertyExpander.expandFile(PaasContext.getHome() + 
									PaasContext.getProperty("ctx.mail.notify.unhealthy.template"),
									properties), PaasContext.getProperty("ctx.health.email"), null, null)) {
						LOG.WARN(Health.class, "Health outage alert email sent to: " +
								PaasContext.getProperty("ctx.health.email"));
						if (cache != null && cache.isRunning()) {
							cache.set("Reparo-lastAlert", alertStr, alertSec);
						}
					} else {
						LOG.ERROR(Health.class, "Health outage alert email send failure.");
					}
				}
			}
		} catch (Exception e) {
			LOG.ERROR(Health.class, e, "Failure sending health email.");
		}
	}
	
	@lombok.Generated
	/*
	private static boolean checkStackstash() {
		boolean ok=false;
		try{
			String url=PaasContext.getProperty("stackstash.health.uri","http://stackstash.stratus.slc.ebay.com:9200/_cluster/health");

			String response=NetworkUtil.perform(url.toString(),null,NetworkUtil.OpType.GET,null,null,null,null, null,NetworkUtil.DATA_TIMEOUT, false);
			if (response !=null){
				JSONObject o = JSONObject.fromObject(response);
				if (o!=null){
					String status=o.getString("status");
					ok= "green".equalsIgnoreCase(status);
				}
			}
		}catch (Exception e){
			return false;
		}
		return ok;
	}*/
		
	private static boolean checkLDAP() {
		if (PaasContext.getBooleanProperty("auth.ldap.enable", false)) {
			final String authUser = PaasContext.getProperty("auth.health.username");
			final String authPass =  PaasContext.getProperty("auth.health.password");
			return Authenticate.authenticateByLDAP(authUser,authPass);
		}else{
			return true;
		}
	}
	
	private static boolean checkLDAPGroup() {
		List<String> list = null;
		try {
			list = LDAPPlugIn.getGroupsOfUserAccount("_REPARO_ADMIN");
		} catch (Exception ignore) {}
		if(list!=null&&list.size()>0){
			return true;
		}else{			
			return false;
		}
	}
	
	@lombok.Generated
	public static boolean checkTrace() {
		// Check for Trace/Site Outage
		LOG.INFO(Health.class, "Start to check MMI.");
		try {
			final TraceAndSnowService trace = TraceAndSnowService.getService();
			boolean canCreate = trace.isCreateTicketAllowed();
			LOG.DEBUG(Health.class, "Trace CRON check: " +
					(canCreate ? "Permit" : "Deny"));
			PaasContext.setSiteOutage(!canCreate);
			LOG.INFO(Health.class, "Check MMI result: "+canCreate);
			return canCreate;
		} catch (Exception e) {
			LOG.ERROR(Health.class, e, "Failure checking for site outage.");
		}
		LOG.INFO(Health.class, "Check MMI result: "+false);
		return false;
	}

	private static boolean checkFirewalls() {
		if (!PaasContext.getBooleanProperty("firewall.enable", false)) {
			PaasContext.setStatus("firewalls", "OK");
			return true;
		}

		// See if firewall test already performed, we only do once on startup
		String firewalls = PaasContext.getStatus("firewalls", null);
		if (StringUtils.isBlank(firewalls)) {
			try {
				FirewallHealth firewall = new FirewallHealth();
				boolean healthy = firewall.check(false);
				PaasContext.setStatus("firewalls", 
						healthy ? "OK" : "DOWN: " + firewall.getFault());
				return healthy;
			} catch (Exception e) {
				LOG.ERROR(Health.class, e, "Failure checking for firewall rules.");
				PaasContext.setStatus("firewalls", "DOWN: exception");
				return false;
			}
		} else if (firewalls.startsWith("OK")) {
			return true;
		} else if (firewalls.startsWith("DOWN")) {
			try {
				FirewallHealth firewall = new FirewallHealth();
				boolean healthy = firewall.check(false);
				PaasContext.setStatus("firewalls", 
						healthy ? "OK" : "DOWN: " + firewall.getFault());
				return healthy;
			} catch (Exception e) {
				LOG.ERROR(Health.class, e, "Failure checking for firewall rules during cron job");
				PaasContext.setStatus("firewalls", "DOWN: exception");
				return false;
			}
		}
		LOG.DEBUG(Health.class, "Firewalls faulty: " + firewalls);
		return false;
	}

	private static boolean checkScheduler() {
		if (!SchedulerManager.isStarted()) {
			PaasContext.setStatus("scheduler.status", "DOWN: Not started");
			return false;
		}
//		if (isJobsBlocked()){
//			PaasContext.setStatus("scheduler.status", "DOWN: Job is scheduled but not run, job queue is blocked");
//			return false;
//		}
		PaasContext.setStatus("scheduler.status", "OK");
		return true;

	}

//	private static boolean isJobsBlocked() {
//		Iterator<DataPoint> itr=Counters.TriggerFiredRate.getDataSet().getDataPoints();
//		int count=0;
//		long x,y;
//		Long timeStamp=System.currentTimeMillis();
//		int dataPointCount = PaasContext.getIntProperty("ctx.simpletrigger.firedrate.checkperoidinminuts", 30);
//		LOG.DEBUG(Health.class, "check data point count: "+dataPointCount);
//		long peroid =  dataPointCount*60*1000L;
//		
//		//we will check 95% data point
//		
//		//for a time period, default to be 30 mins, 95% jobs fired rate in lower than threshold default 10 percent
//		while (itr !=null && itr.hasNext()){
//			DataPoint p=itr.next();
//			x=p.getX();
//			y=p.getY();
//			LOG.DEBUG(Health.class, (timeStamp-x)/1000/60+" minutes ago");
//			LOG.DEBUG(Health.class, "time x: "+x);
//			LOG.DEBUG(Health.class, "data y: "+y);
//			//-1 is no data
//			if (y>-1){
//				if (x>(timeStamp-peroid) && y<PaasContext.getIntProperty("ctx.simpletrigger.firedrate.threshold", 10)){
//					count++;
//				}
//			}
//		}
//		LOG.DEBUG(Health.class, "violation count of data point: "+count);
//		
//		if (count>=(0.95*dataPointCount)){
//			return true;
//		}else{
//			return false;
//		}
//	}
	@lombok.Generated
	private static boolean checkNova() {
		try {
			NovaManager nova = NovaManager.getInstance();
			if (nova == null) {
				PaasContext.setStatus("openstratus.connectivity", 
						"DOWN: Nova manager failed to initialize.");
				PaasContext.setStatus("openstratus.zones", 
						"DOWN: No connectivity");
				return false;
			}

			StringBuilder fault = new StringBuilder();

			for (String region : nova.regions()) {
				String uriStr = PaasContext.getProperty("nova." + region + ".uri");

				if (!NetworkUtil.portActive(uriStr, fault, NetworkUtil.CHECK_TIMEOUT)) {
					LOG.WARN(Health.class, "OpenStratus connectivity failure: " +
							fault.toString());
					PaasContext.setStatus("openstratus.connectivity", "DOWN: [" + 
							region + "] " + fault.toString());
					PaasContext.setStatus("openstratus.zones", 
							"DOWN: No connectivity " + region);
					return false;
				}
			}

			PaasContext.setStatus("openstratus.connectivity", "OK");
			for (String region : nova.regions()) {
				try {
					Set<String> zones = nova.zones(region);
					if (zones == null) {
						PaasContext.setStatus("openstratus.zones", 
								"DOWN: No zones " + region);
						return false;
					}
				} catch (Exception e) {
					LOG.ERROR(Health.class, e, 
							"Failure querying openstratus zones: " + region);
					PaasContext.setStatus("openstratus.zones", 
							"DOWN: exception " + region);
					return false;
				}
			}
			PaasContext.setStatus("openstratus.zones", "OK");
			return true;
		} catch (Exception e) {
			PaasContext.setStatus("openstratus.connectivity", "DOWN");
			LOG.ERROR(Health.class, e, "Failure checking openstratus connectivity.");
		}
		return false;
	}

	private static boolean checkCMS() {
		String url = PaasContext.getProperty("cms.health.uri");
		try {
			//get updater to force auth
			CMSManager cmsManager = StateServer.getInstance().getCMSManager();
			if (cmsManager.getAuth(CMSManager.AUTH_ONBOARD,
					PaasContext.getProperty("cms.onboard.username"),
					PaasContext.getProperty("cms.onboard.password")) == null) {
				PaasContext.setStatus("cms.connectivity", "DOWN: Auth failed for " + 
						CMSManager.AUTH_ONBOARD);
				PaasContext.setStatus("cms.repositories", "DOWN: Auth failed for " + 
						CMSManager.AUTH_ONBOARD);
				return false;
			}
			if (cmsManager.getAuth(CMSManager.AUTH_REPARO,
					PaasContext.getProperty("cms.reparo.username"),
					PaasContext.getProperty("cms.reparo.password")) == null) {
				PaasContext.setStatus("cms.connectivity", "DOWN: Auth failed for " + 
						CMSManager.AUTH_REPARO);
				PaasContext.setStatus("cms.repositories", "DOWN: Auth failed for " + 
						CMSManager.AUTH_REPARO);
				return false;
			}

			StringBuilder fault = new StringBuilder();
			if (!NetworkUtil.portActive(url, fault, NetworkUtil.CHECK_TIMEOUT)) {
				LOG.WARN(Health.class, "CMS connectivity failure: " +
						fault.toString());
				PaasContext.setStatus("cms.connectivity", "DOWN: " + fault.toString());
				PaasContext.setStatus("cms.repositories", "DOWN: No connectivity");
				return false;
			} else {
				PaasContext.setStatus("cms.connectivity", "OK");
				String result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, 
						null, null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
				if (result != null && result.length() > 10) {
					PaasContext.setStatus("cms.repositories", "OK");
					return true;
				} else {
					PaasContext.setStatus("cms.repositories", "DOWN: No repositories at " + url);
					return false;
				}
			}

		} catch (Exception e) {
			LOG.ERROR(Health.class, e, "Failure querying CMS repositories.");
			PaasContext.setStatus("cms.repositories", "DOWN: exception querying " + url);
		}
		return false;
	}

	private static boolean checkHttp(final String name, final String uri) {
		int retries = PaasContext.getIntProperty("ctx.health.retries", 3);
		int retryMsec = PaasContext.getIntProperty("ctx.health.retrySec", 3) * 1000;

		int tries = 0;
		while (tries < retries) {
			tries++;
			try {
				if (NetworkUtil.checkURL(uri, NetworkUtil.OpType.GET, NetworkUtil.CHECK_TIMEOUT)) {
					PaasContext.setStatus(name, "OK");
					return true;
				}
			} catch (Exception e) {
				LOG.ERROR(Health.class, e, "Failure pinging URL " + name);
				PaasContext.setStatus(name, "DOWN: ping failed for " + name + " : " + uri);
			}

			try {
				Thread.sleep(retryMsec);
			} catch (Exception e) {
				//ignore
			}
		}

		PaasContext.setStatus(name, "DOWN: ping failed for " + uri);
		return false;
	}
	
	public static boolean isPeerHealthy(String peer){
	    String url = "http://" + peer + ":8080/reparo/admin/ValidateInternals";
        String result;
        try {
            result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, 
                    null, null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
        } catch (Exception e) {
            return false;
        }
        if (result != null) {
            try{
                JSONObject json = (JSONObject)JSONSerializer.toJSON(result);
                JSONObject r = json.getJSONObject("result");
                return "NORMAL".equalsIgnoreCase(r.getString("healthstatus"));
            }catch(Exception e){//in case of json parse error
                return false;
            }
        }
        else 
            return false;
	}
	private static void checkPeers() {
		int healthy = 0;
		int unhealthy = 0;
		int metrics = 0;
		double cpuUsage = 0;
		double memoryUsage = 0;
		double threadUsage = 0;

		PeersManager peersManager = PeersManager.getInstance();
		if (peersManager == null) {
			return;
		}
		for (String peer : peersManager.getActivePeers()) {
			try {
				String url = "http://" + peer + ":8080/reparo/admin/ValidateInternals";
				String result = NetworkUtil.perform(url, null, NetworkUtil.OpType.GET, 
						null, null, null, null, null, NetworkUtil.CHECK_TIMEOUT, true);
				if (result != null) {
					JSONObject json = (JSONObject)JSONSerializer.toJSON(result);
					JSONObject r = json.getJSONObject("result");
					if ("NORMAL".equalsIgnoreCase(r.getString("healthstatus"))) {
						healthy++;
					} else {
						unhealthy++;
					}

					JSONObject m = r.getJSONObject("systemstatus");
					cpuUsage += Double.parseDouble(m.getString("cpu usage"));
					memoryUsage += Double.parseDouble(m.getString("memory mb"));
					threadUsage += Double.parseDouble(m.getString("threadcount"));
					metrics++;

				} else {
					unhealthy++;
				}
			} catch (Exception e) {
				unhealthy++;
				LOG.ERROR(Health.class, "Failure retrieving health of: " + peer);
			}
		}

		if (metrics > 0) {
			PaasContext.setStatus("cpu.average.usage",
					String.valueOf(Math.round((cpuUsage / metrics) * 100.0d) / 100.0d));
			PaasContext.setStatus("memory.average.usage",
					String.valueOf((int)(memoryUsage / metrics)) + "Mb");
			PaasContext.setStatus("threads.average.usage",
					String.valueOf((int)(threadUsage / metrics)));
		}

		if (unhealthy > 0) {
			PaasContext.setStatus("peers.health", "UNHEALTHY: " + unhealthy +
					" Healthy: " + healthy);
		} else {
			PaasContext.setStatus("peers.health", "OK: " + healthy + " healthy services");
		}
	}

	private static boolean checkMySQL() {
		if ((JobsManager.IN_MEMORY_SCHEDULER || JobsManager.LOCAL_SCHEDULER) && 
				!PaasContext.getBooleanProperty("dbmanager.enable", false)) {
			PaasContext.setStatus("mysql.query", "OK: Running In-Memory DB");
			return true;
		}
		String db = PaasContext.getProperty("Jobsched.ds.jdbcdb","reparo_orch");

		// All servers must be down for there to be an issue.  Log an error
		// for any single down server, but count on Lumos to monitor these.
		boolean anyup = false;
		for (String fqdn:PaasContext.getListProperty("Jobsched.ds.hosts")) {
			String connectiongString = "jdbc:mysql://"+fqdn+":3306/"+db;
			if (checkMySQL(connectiongString, fqdn,
					PaasContext.getProperty("Jobsched.ds.jdbcuid"),
					PaasContext.getProperty("Jobsched.ds.jdbcpw"))) {
				anyup = true;
			}
		}
		return anyup;
	}

	private static boolean checkMySQL(final String connectionString, final String fqdn,
			final String user, final String passwd) {
		final String query = PaasContext.getProperty("Jobsched.health.query" , 
				"SELECT COUNT(*) FROM REPARO_REPORT_MAINTENANCE");

		//final ExecutorService executor = PaasContext.newSingleThreadExecutor(PaasContext.getIntProperty("Jobsched.ds.timeout", 10) * 1000);
		//Future<Connection> future = null;
		try {
			Class.forName(PaasContext.getProperty("Jobsched.ds.jdbcdriver"));
			Number rowCount = DBAccess.query(new ScalarHandler<Number>(), query);
			int num = rowCount == null ? 0 : rowCount.intValue();
			if (num > 0) {
				PaasContext.setStatus("mysql." + fqdn, "OK: " + query + " = " + num);
				return true;
			} 
			PaasContext.setStatus("mysql." + fqdn, "DOWN: No results from: " + query);
			return false;
		} catch (Exception e) {
			boolean sqlExceptionFound = false;
			Throwable cause = e;
			while (cause != null) {
				if (cause instanceof java.sql.SQLException) {
					LOG.ERROR(Health.class, "Failure querying rows [" + fqdn + "]: " + cause.getMessage());
					sqlExceptionFound = true;
					break;
				}
				cause = cause.getCause();
			}
			if (!sqlExceptionFound) {
				LOG.ERROR(Health.class, e, "Failure querying rows: " + fqdn + " : " + query);
			}
		}

		PaasContext.setStatus("mysql." + fqdn, 
				"DOWN: Failure querying REPARO_REPORT_MAINTENANCE");
		return false;
	}

	/*@lombok.Generated
	private static boolean checkNetDB() {
		Statement stmt = null;
		Connection conn = null;
		final String query = PaasContext.getProperty("netdb.health.query", 
				"select count(*) from netdb.device_classes");
		if (StringUtils.isBlank(query)) {
			return true;
		}

		try {
			conn = NetDbConnPool.getInstance().getConnection();
			if (conn == null) {
				LOG.ERROR(Health.class, "Failure connecting to Netdb");
				PaasContext.setStatus("netdb.connection", "DOWN: Failure connecting to Netdb");
				return false;
			}
			stmt = conn.createStatement();
			ResultSet rs = stmt.executeQuery(query);
			int num = 0;
			if (rs.next()) {
				num = rs.getInt(1);
			}
			rs.close();
			if (num > 0) {
				PaasContext.setStatus("netdb.query", "OK: " + query + " = " + num);
				return true;
			}
			PaasContext.setStatus("netdb.query", "DOWN: No results from " + query);
			return false;
		} catch (java.sql.SQLException se) {
			LOG.ERROR(Health.class, "Failure querying rows: " + query + 
					": " + se.getMessage());
		} catch (Exception e) {
			LOG.ERROR(Health.class, e, "Failure querying rows: " + query);
		} finally {
			try {
				if (stmt!=null)
					stmt.close();
			} catch (Exception se) {
				//ignore
			}
			try{
				if (conn!=null)
					conn.close();
			} catch(SQLException se) {
				LOG.WARN(Health.class, se, "Failure closing DB connection");
			}
		}
		PaasContext.setStatus("netdb.query", "DOWN: Failure querying " + query);
		return false;
	}*/

	@lombok.Generated
	public static String getStatus() {
		StringBuffer buf = new StringBuffer();
		if (PaasContext.getStatus("peers.health", null) != null) {
			buf.append("Peers ");
			buf.append(PaasContext.getStatus("peers.health", null));
			buf.append(";");
		} else {
			buf.append("Peers n/a");
		}
		return buf.toString();
	}
}
