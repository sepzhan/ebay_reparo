package com.ebay.cloud.reparo.rebootservice;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasConfig;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.db.DBManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import net.sf.json.JSON;
import net.sf.json.JSONObject;
import org.apache.commons.lang.StringEscapeUtils;
import org.apache.commons.lang3.StringUtils;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RebootInfo {
	public static final String DEFAULT_SCHEDULE_TIME_FORMAT = "yyyy-MM-dd HH:mm:ss";
	public static final Date SCHEDULER_MONITORING_START_TIME = 
			parseScheduledTime(PaasContext.getProperty("rebootservice.schedule.start_time","2016-06-01 00:00:00"));

	public static java.util.Date parseScheduledTime(String time) {
		if (time == null || "".equals(time.trim())) {
			return null;
		}
		SimpleDateFormat format = new SimpleDateFormat(DEFAULT_SCHEDULE_TIME_FORMAT);
		try {
			java.util.Date date = format.parse(time);
			return date;
		} catch (Exception e) {
			LOG.ERROR(RebootInfo.class, e, "failed to parse scheduled time");
		}
		return null;
	}

	public static void addScheduledInfo(EntityResult all) {
		Map<String, Entity> map = new HashMap<String, Entity>();
		for (Entity entity : all.getResult()) {
			map.put(entity.get(StateConstants.HOSTNAME), entity);
			entity.remove("scheduled_job_id");
			entity.remove("scheduled_time");
			entity.remove("scheduled_job_status");
//			entity.remove("scheduled_job_count");
//			entity.remove("scheduled_job_last_result");
//			entity.remove("scheduled_job_count_failed");
			entity.set("scheduled_enabled", "true");
		}
		SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
		filter.jobName = "RestartServerJob";
//		filter.jobName = "DiskCleanupJob";
		filter.skip = 0;
		filter.limit = Integer.MAX_VALUE;
		try {
			List<JobStatusDetails> jobs = SchedulerManager.getInstance().listJobs(filter);
			LOG.DEBUG(RebootInfo.class, "found jobs: " + jobs.size());
			SimpleDateFormat format = new SimpleDateFormat(DEFAULT_SCHEDULE_TIME_FORMAT);
			Date schedueStartTime = SCHEDULER_MONITORING_START_TIME;
			if(schedueStartTime == null){
				schedueStartTime = parseScheduledTime("2016-06-01 00:00:00");
			}
			for (JobStatusDetails job : jobs) {
				String target = findJobTarget(job);
				if (map.containsKey(target)) {
					
					JobStatusEnum status = job.getStatus();
					
					//LOG.DEBUG(RebootInfo.class, "find job: " + job.getId().toString() + "/" + status.toString());
					Entity entity = map.get(target);
					if(StringUtils.isNotBlank(entity.get("scheduled_job_id"))){ // only pick the latest one
						LOG.INFO(RebootInfo.class, "skip hv that already has job found");
						continue;
					}
					if (isFinishedJob(status)){
						Date endTime = job.getEndTime();
						if(endTime == null)
							endTime = job.getStartTime();
						if (endTime != null && endTime.after(schedueStartTime)){
							incAttributeAsInt(entity, "scheduled_job_count");
							if(JobStatusEnum.ERROR.equals(status)){
								incAttributeAsInt(entity, "scheduled_job_count_failed");
								
							}
							
							if(JobStatusEnum.COMPLETED.equals(status)){
								incAttributeAsInt(entity, "scheduled_job_count_succeeded");
								
							}
							if(StringUtils.isBlank(entity.get("scheduled_job_last_result"))){
								entity.set("scheduled_job_last_result",status.toString());
							}
						}
					}
					
					else if (isLiveJob(status)) {
						
						entity.set("scheduled_job_id", job.getId().toString());
						entity.set("scheduled_time", format.format(job.getStartTime()));
						entity.set("scheduled_job_status", status.name());
						//entity.set("scheduled_enabled", "false");
					}

//					if (JobStatusEnum.COMPLETED.equals(status)) {
//						Date endTime = job.getEndTime();
//						long scheduleAllowedPeriod = PaasContext.getLongProperty("rebootservice.schedule.period", 5184000000L);
//						if (endTime.getTime() + scheduleAllowedPeriod > System.currentTimeMillis()) {
//							entity.set("scheduled_enabled", "false");
//						}
//					}
				}
			}
		} catch (JobException e) {
			LOG.ERROR(RebootInfo.class, e, "failed to list restart server jobs");
		}
	}

	private static void incAttributeAsInt(Entity entity, String key) {
		if(entity == null){
			LOG.DEBUG(RebootInfo.class, "incAttributeAsInt: invalidate entity: null");
			return;
		}
		
		int orgInt;
		try{
			orgInt = Integer.parseInt(entity.get(key));
		}catch(Exception e){
			orgInt = 0;
		}
		
		entity.set(key, Integer.toString(orgInt + 1));
	}

	public static boolean isLiveJob(JobStatusEnum status){
		return JobStatusEnum.EXECUTING.equals(status) || JobStatusEnum.PAUSED.equals(status) || 
				JobStatusEnum.CANCEL_IN_PROGRESS.equals(status)
				|| JobStatusEnum.SUBMITTED.equals(status) || JobStatusEnum.UNKNOWN.equals(status);
		
	}
	
	public static boolean isFinishedJob(JobStatusEnum status){
		return JobStatusEnum.ERROR.equals(status) || JobStatusEnum.COMPLETED.equals(status);
	}
	
	public static Map<String,JobStatusDetails> getRestartServerJobInfo(List<String> hvnames) {
		if (hvnames == null || hvnames.isEmpty()) {
			return null;
		}

		SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
		filter.jobName = "RestartServerJob";
//		filter.jobName = "DiskCleanupJob";
		filter.skip = 0;
		filter.limit = Integer.MAX_VALUE;
		try {
			List<JobStatusDetails> jobs = SchedulerManager.getInstance().listJobs(filter);
			HashMap<String, JobStatusDetails> result = new HashMap<String, JobStatusDetails>();
			for (JobStatusDetails job : jobs) {
				String target = findJobTarget(job);
				JobStatusEnum status = job.getStatus();
				if(hvnames.contains(target) &&
						!result.containsKey(target)){
					if (isLiveJob(status))
						result.put(target, job);
				}
			}
			return result;
		} catch (JobException e) {
			LOG.ERROR(RebootInfo.class, e, "failed to list restart server jobs");
		}
		return null;
	}

	private static String findJobTarget(JobStatusDetails job) {
		String target = null;
		JSON jsonInput = job.getJobStateData().getJsonInput();
		if (jsonInput instanceof JSONObject) {
			if (((JSONObject) jsonInput).containsKey(JobConstants.NODE_SERVER)) {
				target = ((JSONObject) jsonInput).getString(JobConstants.NODE_SERVER);
			}
		}
		if (StringUtils.isBlank(target)) {
			JSON jsonResult = job.getJobStateData().getJsonResult();
			if (jsonResult instanceof JSONObject) {
				if (((JSONObject) jsonResult).containsKey(JobConstants.NODE_SERVER)) {
					target = ((JSONObject) jsonResult).getString(JobConstants.NODE_SERVER);
				}
			}
		}
		if (StringUtils.isBlank(target)) {
			if (jsonInput instanceof JSONObject) {
				if (((JSONObject) jsonInput).containsKey(JobConstants.TARGETS)) {
					target = ((JSONObject) jsonInput).getString(JobConstants.TARGETS);
				}
			}
		}
		return target;
	}

	public static void save(final List<String> servers, final Map<String, String> nameMap,
			final Map<String, String> dlMap) {
		if (!DBManager.getInstance().isEnabled() || servers == null) {
			return;
		}

		try {
			String clear = "TRUNCATE TABLE REPARO_REBOOT_SERVERS"; // we do it
																	// stupid
			int updateServersResult = DBAccess.update(clear);
            if (updateServersResult <= 0) {
                LOG.WARN(RebootInfo.class, "TRUNCATE REPARO_REBOOT_SERVERS returned " + updateServersResult + ", please verify execution result.");
            }
			for (String server : servers) {
				StringBuilder sql = new StringBuilder();
				sql.append("INSERT INTO REPARO_REBOOT_SERVERS");
				sql.append(" (SERVER) VALUES (");
				sql.append("'").append(StringEscapeUtils.escapeSql(server)).append("'");
				sql.append(")");
				int rowsUpdated = DBAccess.update(sql.toString());
				if (rowsUpdated <= 0) {
					throw new Exception("Failure inserting reboot server row");
				}
			}

			clear = "TRUNCATE TABLE REPARO_REBOOT_TENANTS"; // we do it stupid
			int updateTenantsResult = DBAccess.update(clear);
            if (updateTenantsResult <= 0) {
                LOG.WARN(RebootInfo.class, "TRUNCATE REPARO_REBOOT_TENANTS returned " + updateTenantsResult + ", please verify execution result.");
            }
			for (String tenant : nameMap.keySet()) {
				if (tenant == null)
					continue;
				String name = nameMap.get(tenant);
				name = name == null ? "NULL" : name;

				String dl = dlMap.get(tenant);
				dl = dl == null ? "NULL" : dl;

				StringBuilder sql = new StringBuilder();
				sql.append("INSERT INTO REPARO_REBOOT_TENANTS");
				sql.append(" (UUID, NAME, OWNERDL) VALUES (");
				sql.append("'").append(StringEscapeUtils.escapeSql(tenant)).append("'");
				sql.append(",'").append(StringEscapeUtils.escapeSql(name)).append("'");
				sql.append(",'").append(StringEscapeUtils.escapeSql(dl)).append("'");
				sql.append(")");
				int rowsUpdated = DBAccess.update(sql.toString());
				if (rowsUpdated <= 0) {
					throw new Exception("Failure inserting reboot tenant row");
				}
			}
		} catch (Exception e) {
			LOG.ERROR(RebootInfo.class, e, "Failure inserting reboot info row.");
		}
	}

	public static boolean load(List<String> servers, final Map<String, String> nameMap,
			final Map<String, String> dlMap) {
		if (!DBManager.getInstance().isEnabled()) {
			LOG.WARN(RebootInfo.class, "Messaging not enabled");
			return false;
		}

		try {
			String sql = "SELECT SERVER FROM REPARO_REBOOT_SERVERS LIMIT 250000";
			List<String> dbServers = DBAccess.query(rs -> {
				List<String> results = new ArrayList<String>();
				while (rs.next()) {
					results.add(rs.getString("SERVER"));
				}
				return results;
			}, sql);
			if (servers != null) {
				servers.clear();
				if (dbServers != null) {
					servers.addAll(dbServers);
				}

				LOG.DEBUG(RebootInfo.class, "RebootInfo Servers loaded from DB: " + servers.size());
			}

			if (nameMap != null || dlMap != null) {
				sql = "SELECT UUID,NAME,OWNERDL FROM REPARO_REBOOT_TENANTS LIMIT 250000";
				List<Map<String, String>> tenantRows = DBAccess.query(rs -> {
					List<Map<String, String>> results = new ArrayList<Map<String, String>>();
					while (rs.next()) {
						Map<String, String> row = new HashMap<String, String>();
						row.put("UUID", rs.getString("UUID"));
						row.put("NAME", rs.getString("NAME"));
						row.put("OWNERDL", rs.getString("OWNERDL"));
						results.add(row);
					}
					return results;
				}, sql);
				if (nameMap != null)
					nameMap.clear();
				if (dlMap != null)
					dlMap.clear();
				if (tenantRows != null) {
					for (Map<String, String> row : tenantRows) {
						if (nameMap != null)
							nameMap.put(row.get("UUID"), row.get("NAME"));
						if (dlMap != null)
							dlMap.put(row.get("UUID"), row.get("OWNERDL"));
					}
				}

			}

		} catch (Exception e) {
			LOG.ERROR(RebootInfo.class, e, "Failure reading message rows.");
			return false;
		}

		return true;
	}

}
