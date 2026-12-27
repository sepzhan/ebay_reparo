package com.ebay.cloud.reparo.jobs;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusDetails;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.snow.service.TraceAndSnowService;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.Validator;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.StrategyUtil;


public class JobUtil {
    public static final boolean IN_MEMORY_SCHEDULER = "IN_MEMORY_SCHEDULER".equals(PaasContext.getProperty("Jobsched.scheduler_type"));
    public static final boolean AUTOCR_ENABLE = PaasContext.getBooleanProperty("autocr.enable", false);


    private static final class Timers
    {
        public static final RollingTimer
            CheckLocks = RollingTimer.getTimer("Jobs.CheckLocks", "Check locks query"),
            AcquireLock = RollingTimer.getTimer("Jobs.AcquireLock", "Acquire lock query");
    }

    public static boolean isApplicableCOS(String clazz) {
        return (PaasContext.getBooleanProperty("classOfService.always", false)) || 
            ("prod".equalsIgnoreCase(clazz) ||
            "Production".equalsIgnoreCase(clazz) ||
            "Secure".equalsIgnoreCase(clazz) ||
            "Infrastructure".equalsIgnoreCase(clazz));
    }

    public static void cancelJob(JobContext ctx) throws Exception {
        final ExecutionContext context = ctx.getContext();
        final JobId jobId = context.getJobId();
        try {
            LOG.DEBUG(JobUtil.class, String.format("Cancel job: {%s}", jobId));
            ctx.getScheduler().cancelJob(jobId, false);
            ctx.changeJobData(JobStatusEnum.CANCELLED, "Job cancelled by user: "+ctx.getJobStateData().getOwner());
        } catch (Exception e) {
            final String msg = "Can't perform cancel job " + jobId;
            LOG.WARN(JobUtil.class, e, msg);
            throw new Exception(msg, e);
        }
    }

    public static void pauseJob(JobContext ctx, String message)
        throws Exception {

        final ExecutionContext context = ctx.getContext();
        final JobId jobId = context.getJobId();
        try {
            LOG.DEBUG(JobUtil.class, String.format("Pause job: {%s}", jobId));
            if (isCancelInProgress(ctx, jobId)) {
                LOG.INFO(JobUtil.class,
                    String.format("Job {%s} has status CANCEL_IN_PROGRESS, skip pause",
                    jobId));
            } else {
                ctx.getScheduler().pauseJob(jobId);
                ctx.changeJobData(JobStatusEnum.PAUSED, "Job paused during execution. " + message);
            }
        } catch (Exception e) {
            final String msg = "Can't perform pause job " + jobId;
            LOG.WARN(JobUtil.class, e, msg);
            throw new Exception(msg, e);
        }
    }

    public static void resumeJob(JobContext ctx) {
        final ExecutionContext context = ctx.getContext();
        final JobId jobId = context.getJobId();
        try {
            LOG.DEBUG(JobUtil.class, String.format("Resuming job: {%s}", jobId));
            if (isDone(ctx, jobId)) {
                LOG.INFO(JobUtil.class,
                    String.format("Job {%s} has status done, skip resume",
                    jobId));
            } else {
                ctx.getScheduler().resumeJob(jobId);
            }
        } catch (Exception e) {
            LOG.WARN(JobUtil.class, e, "Can't perform resume job " + jobId);
        }
    }

    public static boolean isCancelInProgress(JobContext ctx, JobId jobId) {
        try {
            return ctx.getScheduler().getJobStatus(jobId).getStatus() == JobStatusEnum.CANCEL_IN_PROGRESS;
        } catch (Exception e) {
            LOG.WARN(JobUtil.class, "Failure testing cancel in progress: " + e.getMessage());
        }
        return false;
    }

    public static boolean isDone(JobContext ctx, JobId jobId) {
        try {
            JobStatusEnum status = ctx.getScheduler().getJobStatus(jobId).getStatus();
            return ((status == JobStatusEnum.CANCELLED) ||
                (status == JobStatusEnum.COMPLETED) ||
                (status == JobStatusEnum.ERROR));
        } catch (Exception e) {
            LOG.WARN(JobUtil.class, "Failure testing done: " + e.getMessage());
        }
        return false;
    }

    public static List<String> buildTargetIds(JobStateData jobStateData) {
        List<String> ids = new ArrayList<String>();
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            LOG.WARN(JobUtil.class, "No task status found in JobStateData");
            return ids;
        }

        for (TaskStatusData task : tasks) {
            if (task == null) {
                continue;
            }
            if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED || 
                task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                JSONObject result = (JSONObject) task.getResult();
                if (!(task.getResult() instanceof JSONObject)) {
                    continue;
                }
                ids.add(task.getId());
            }          
        }
        return ids;
    }
    
    public static List<String> buildTaskTargetList(JobStateData jobStateData, String groupid) {
        List<String> ids = new ArrayList<String>();
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            LOG.WARN(JobUtil.class, "No task status found in JobStateData");
            return ids;
        }

        for (TaskStatusData task : tasks) {
            if (task == null) {
                continue;
            }
            if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED || 
                task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                JSONObject result = (JSONObject) task.getResult();
                if (groupid != null) {
                    if(!result.containsKey(StrategyUtil.PATCH_GROUP)) {
                        continue;
                    }
                    if (!"*".equals(groupid) && 
                        !groupid.equals(result.getString(StrategyUtil.PATCH_GROUP))) {
                        continue;
                    }
                    if (!(task.getResult() instanceof JSONObject)) {
                        continue;
                    }
                    ids.add(task.getId());
                } else {
                    ids.add(task.getId());
                }
            }          
        }
        return ids;
    }
    
    public static List<String> buildMigrationPrepIds(JobStateData jobStateData) {
        List<String> ids = new ArrayList<String>();
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            LOG.WARN(JobUtil.class, "No task status found in JobStateData");
            return ids;
        }

        for (TaskStatusData task : tasks) {
            if (task == null) {
                continue;
            }
            if (task.getExecutionStatus() ==  JobStatusEnum.SUBMITTED) {
                JSONObject result = (JSONObject) task.getResult();
                if (!(task.getResult() instanceof JSONObject)) {
                    continue;
                }
                ids.add(task.getId());
            }          
        }
        return ids;
    }
    
    public static boolean isTaskErrored(JobStateData jobStateData) {
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            LOG.WARN(JobUtil.class, "No task status found in JobStateData");
        }
        
        for (TaskStatusData task : tasks) {
            if (task == null) {
                continue;
            }
            if (!(task.getExecutionStatus() == JobStatusEnum.COMPLETED)) {
               return true;
            }          
        }
        
        return false;
    }
    
    public static boolean isNoTaskNeedExecute(JobStateData jobStateData) {
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks == null || tasks.length == 0) {
            return true;
        }
        return false;
    }

    // Cleanup all task status' and send email notification if configured
    public static void cleanupTasks(JobContext ctx, JSONObject jsonResult,
        JobStatusEnum jobStatus, JobStatusEnum status) {
        int totalTargets = 0;
        int completedTargets = 0;
        int erroredTargets = 0;

        JobStateData jobStateData = ctx.getJobStateData();
        
        Map<String, Integer> reasons = new HashMap<String, Integer>();
        TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
        if (tasks != null && tasks.length > 0) {
            for (TaskStatusData task : tasks) {
                if (task == null) {
                    continue;
                }
                totalTargets++;
                if (task.getExecutionStatus() != JobStatusEnum.COMPLETED &&
                    task.getExecutionStatus() != JobStatusEnum.CANCELLED &&
                    task.getExecutionStatus() != JobStatusEnum.ERROR) {
                    if (status == JobStatusEnum.COMPLETED) {
                        completedTargets++;
                        task.updateStatus(status, "Task completed.");
                    } else if (jobStatus == JobStatusEnum.COMPLETED &&
                        status == JobStatusEnum.ERROR) {
                        task.updateStatus(status, "Task was incomplete or errored");
                    } else if (status == JobStatusEnum.ERROR) {
                        task.updateStatus(status, "Parent job failed, terminating");
                    } else {
                        task.updateStatus(status, "Parent job cancelled");
                    }
                } else if (task.getExecutionStatus() == JobStatusEnum.COMPLETED) {
                    completedTargets++;
                } else if (task.getExecutionStatus() == JobStatusEnum.CANCELLED) {
                    erroredTargets++;
                } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
                    if (!StringUtils.isBlank(task.getAction())) {
                        Integer num = reasons.get(task.getAction());
                        if (num == null) {
                            num = new Integer(1);
                        } else {
                            num++;
                        }
                        reasons.put(task.getAction(), num);
                    }
                    erroredTargets++;
                }

                if (task.getEndTime() == null) {
                    task.setEndTime(new Date());
                }
            }
        } else {
            totalTargets = 1;
            if (status == JobStatusEnum.COMPLETED) {
                completedTargets = 1;
            }
        }

        JSONObject detailsJSON = (JSONObject) jsonResult.get(JobConstants.DETAILS);
        
        if (detailsJSON == null) {
        	detailsJSON = new JSONObject();
        	LOG.ERROR(JobUtil.class, "No job details found at the end of the failed job.");
        } else {
        	if (detailsJSON.containsKey("errorMsg")) {
            	LOG.ERROR(JobUtil.class, detailsJSON.getString("errorMsg"));
            }
        }
        
        detailsJSON.put("totalTargets", totalTargets);
        detailsJSON.put("completedTargets", completedTargets);
        detailsJSON.put("skippedTargets", totalTargets - (completedTargets + erroredTargets));
        detailsJSON.put("erroredTargets", erroredTargets);
        jsonResult.put(JobConstants.DETAILS, detailsJSON);

        // Set the reason at the job level to the max error
        if (jobStatus == JobStatusEnum.ERROR) {
            String reason = FaultReport.FAULT.STRATUSERROR.toString();
            if (!jsonResult.containsKey(JobConstants.REASON) ||
                reason.equals(jsonResult.getString(JobConstants.REASON))) {
                Map.Entry<String, Integer> maxEntry = null;
                for (Map.Entry<String, Integer> entry : reasons.entrySet()) {
                    if (maxEntry == null || entry.getValue().compareTo(maxEntry.getValue()) > 0) {
                        maxEntry = entry;
                    }
                }
                if (maxEntry != null) {
                    reason = maxEntry.getKey();
                }
                jsonResult.put(JobConstants.REASON, reason);
            }
        }
    }

    public static JobStatusDetails getRunningJob(final String id)
        throws Exception {

        // Build the Job search filter
        final SchedulerManager.JobsListFilter filter = new SchedulerManager.JobsListFilter();
        filter.level = SchedulerManager.StatusDetailLevel.JOB_SUMMARY;
        if (!IN_MEMORY_SCHEDULER) {
            filter.skip = 0;
            filter.limit = 100;
        }

        filter.searchNames = new String[] { JobConstants.ID };
        filter.values = new Object[] { id };

        List<JobStatusDetails> jobDetails = SchedulerManager.getInstance().listJobs(filter);
        if (jobDetails != null && jobDetails.size() > 0) {
            for (JobStatusDetails jobDetail : jobDetails) {
                if (jobDetail == null) {
                    continue;
                }
                if (jobDetail.getStatus() == JobStatusEnum.SUBMITTED ||
                    jobDetail.getStatus() == JobStatusEnum.EXECUTING ||
                    jobDetail.getStatus() == JobStatusEnum.PAUSED) {
                    Date summaryUpdated = jobDetail.getUpdated() != null ?
                        jobDetail.getUpdated() : jobDetail.getCreated();
                    long staleThresholdMillis = Math.max(0, PaasContext.getIntProperty(
                        "Jobsched.v2.active.summary.stale.threshold.millis", 300000));
                    long summaryAgeMillis = summaryUpdated == null ? -1 :
                        System.currentTimeMillis() - summaryUpdated.getTime();
                    if (summaryAgeMillis >= 0 && summaryAgeMillis < staleThresholdMillis) {
                        return jobDetail;
                    }
                    try {
                        JobStatusDetails detailedJob = SchedulerManager.getInstance()
                            .getJobStatus(jobDetail.getId(), SchedulerManager.StatusDetailLevel.JOB_DETAIL);
                        if (detailedJob != null &&
                            (detailedJob.getStatus() == JobStatusEnum.COMPLETED ||
                             detailedJob.getStatus() == JobStatusEnum.CANCELLED ||
                             detailedJob.getStatus() == JobStatusEnum.ERROR ||
                             detailedJob.getStatus() == JobStatusEnum.UNKNOWN)) {
                            LOG.WARN(JobUtil.class, "Ignoring stale active job summary for " +
                                jobDetail.getId() + "; detailed status is " + detailedJob.getStatus());
                            continue;
                        }
                    } catch (Exception e) {
                        LOG.WARN(JobUtil.class, e, "Failed to verify active job summary for " +
                            jobDetail.getId());
                    }
                    return jobDetail;
                }
            }
        }
        return null;
    }

    private static boolean isTraceServiceOK() {
        try {
            final TraceAndSnowService traceService = TraceAndSnowService.getService();
            return traceService.isCreateTicketAllowed();
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isPaused(final PaasResponse r, final boolean checkMMI) {
        if (checkMMI && !isTraceServiceOK()) {
            r.getStatus().setStatusCode(PaasStatus.ERROR);
            r.getStatus().setMessage("Site outage in effect, changes to production services are not permitted.");
            LOG.DEBUG(JobUtil.class, "Site outage in effect, denying remediation by: " + r.getUser());
            return true;
        }
        try {
            if (JobsManager.getInstance().isPaused()) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("JobsManager is paused, remediation denied.");
                LOG.DEBUG(JobUtil.class, "Jobs Manager paused, denying remediation by: " + r.getUser());
                return true;
            }
        } catch (Exception e) {
            //ignore
        }
        return false;
    }


    public static void checkLocks(final EntityResult results) {
        RollingTimer rt = Timers.CheckLocks.copy();
        try {
            rt.start();
            if (results.getTotalNum() <= 0 || results.getResult() == null) {
                return;
            }
            for (Entity e : results.getResult()) {
                checkAdvisoryLocks(e);
            }
        } finally {
            rt.stop();
        }
    }

    public static void checkLocks(final Entity e) {
        try {
            final JobStatusDetails jobDetails = getRunningJob(e.getName());
            e.set(StateConstants.LOCKED, Boolean.valueOf((jobDetails != null)).toString());
            if (jobDetails != null) {
                e.set(StateConstants.LOCKED_BY, jobDetails.getOwner());
                String jobid = jobDetails.getId().toString();
                e.set(StateConstants.LOCKED_JOBID, jobid);
                e.set(StateConstants.LOCKED_JOB_STATUS, jobDetails.getStatus().toString());
                e.set(StateConstants.LOCKED_JOB_TYPE, getJobName(jobid));
            }
        } catch (Exception je) {
            LOG.DEBUG(JobUtil.class, "Failure adding lock details from job: " + 
                je.getMessage());
        }
    }

    public static void checkAdvisoryLocks(final Entity e) {
        try {
            CacheManager cache = CacheManager.getInstance();
            if (cache != null && cache.isRunning()) {
                String details = (String)cache.get("Advisory-" + e.getName());
                if (details != null) {
                    e.set(StateConstants.LOCKED, Boolean.toString(true));
                    e.set(StateConstants.LOCKED_BY, details);
                }
                
                //check in cache if wsm lock exists on asset or ip or fqdn
                if (cache.isRollingCode(e.getName())) {
                    e.set(StateConstants.LOCKED_WSM, Boolean.toString(true));
                } else {
                    String key = (e.contains(StateConstants.IP) ? 
                            e.get(StateConstants.IP) : 
                            (e.contains(StateConstants.IPADDRESS) ? 
                            e.get(StateConstants.IPADDRESS) : 
                            (e.contains(StateConstants.FQDN) ? 
                            e.get(StateConstants.FQDN) : null)));
                    if ((key != null) && cache.isRollingCode(e.getName())) {
                        e.set(StateConstants.LOCKED_WSM, Boolean.toString(true));
                    }
                }
            }
        } catch (Exception je) {
            LOG.DEBUG(JobUtil.class, "Failure checking lock details");
        }
    }
    
    public static boolean isRollingCode(String appName) {
        if (StringUtils.isBlank(appName)) {
            return false;
        }
        return CacheManager.getInstance().isRollingCode(appName);
    }

    public static boolean acquireLock(final PaasResponse r, final String id,
            final boolean checkMMI, final boolean checkJobs) throws Exception {
        RollingTimer rt = Timers.AcquireLock.copy();
        try {
            rt.start();

            // Disallow any deploy attempt that does not have a valid username or 'null'
            // as the username.
            if (StringUtils.isBlank(r.getUser()) || "null".equalsIgnoreCase(r.getUser())) {
                r.getStatus().setStatusCode(PaasStatus.ERROR);
                r.getStatus().setMessage("No username passed with request.");
                return false;
            }

            if (isPaused(r, checkMMI)) {
                return false;
            }

            // Check the cache first
            CacheManager cache = CacheManager.getInstance();
            if (checkJobs) {
                if (cache != null && 
                    cache.isRunning() &&
                    cache.get("Job-" + id) != null) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Target " + id + 
                        " has a running job (cache lock/timeout " + 
                        CacheManager.JOBLOCK_TIMEOUT + "sec)");
                    return false;
                }

                JobStatusDetails jobDetail = getRunningJob(id);
                if (jobDetail != null) {
                    r.getStatus().setStatusCode(PaasStatus.ERROR);
                    r.getStatus().setMessage("Target " + id + 
                        " has a running job: " + jobDetail.getId().toString());
                    return false;
                }
            }

            // Take a short-term lock to ensure no duplicate jobs fire before
            // the DB job is setup.
            if (cache != null && cache.isRunning()) {
                cache.set("Job-" + id, id, CacheManager.JOBLOCK_TIMEOUT);
                cache.set("Advisory-" + id, 
                    "Job initiated by " + r.getUser() + " @ " + DateUtil.now(), 
                    CacheManager.ADVISORYLOCK_TIMEOUT);
                
            }
        } finally {
            rt.stop();
        }

        return true;
    }
    
    public static void advisoryLock(final PaasResponse r, 
        final String id, JobId jobId, int timeout) {
        if (StringUtils.isBlank(id) || jobId == null) {
            return;
        }
        try {
            CacheManager cache = CacheManager.getInstance();
            if (cache != null && cache.isRunning()) {
            	cache.set("Advisory-" + id,JobUtil.getJobName(jobId.toString()) +"  initiated by " + r.getUser() + " @ " + DateUtil.now(), timeout);
           }
            	
        } catch (Exception je) {
            LOG.DEBUG(JobUtil.class, "Failure setting advisory lock details");
        }
    }
   

    public static void releaseLock(final String id) {
        if (StringUtils.isBlank(id)) { 
            return;
        }

        CacheManager cache = CacheManager.getInstance();
        if (cache != null && cache.isRunning()) {
            cache.delete("Job-" + id);
            cache.delete("Advisory-" + id);
        }
    }
    
    public static Entity checkAllLocks(final String id){
    	 
    	 Entity e = new Entity("Lock Checking Service", "Lock checked", "Lock-"+id);
    	 if (StringUtils.isBlank(id)) { 
    		 LOG.WARN(JobUtil.class, "No id passed to check locks");
             return e;
         }
         CacheManager cache = CacheManager.getInstance();
         if (cache != null && cache.isRunning()) {
             if(cache.get("Job-" + id)!=null){
            	 e.set("Job Lock",(String)cache.get("Job-"+id));
             }
             if(cache.get("Advisory-" + id) != null){
            	 e.set("Advisory Lock",(String)cache.get("Advisory-"+id));
             }
         }
         return e;
    }
    
	public static Entity checkPXELock(final String id, boolean advisory) {
		Entity entity = null;
		if (advisory) {
			entity = checkAllLocks(id);
		} else {
			entity = new Entity("Lock Checking Service", "Lock checked", "Lock-" + id);
		}
		CacheManager cache = CacheManager.getInstance();
		if (cache != null && cache.isRunning()) {
			LOG.INFO(JobUtil.class, "pxe lock  "+ (JobConstants.SKIP_LOCKASSET_WHENPXE + id)+ " for asset "+id + " " + cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE + id));
			if (cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE + id) != null) {
				LOG.INFO(JobUtil.class, "skip lock exist for asset " + id + ": "
						+ (String) cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE + id));
				entity.set("pxeOperation", (String) cache.get(JobConstants.SKIP_LOCKASSET_WHENPXE + id));
			}
		}
		return entity;
	}

    public static String getJobName(final String jobid) {
        int pos1 = jobid.indexOf('|');
        int pos2 = jobid.indexOf('.');
        if (pos1 < 0 || pos2 < pos1) {
            return jobid;
        }
        return jobid.substring(pos1 + 1, pos2);
    }

    public static String getRequesterWithJobSource(final String requester, final JobContext ctx) {
        if (ctx == null || ctx.getJobId() == null) {
            return requester;
        }
        String jobName = getJobName(ctx.getJobId().toString());
        String jobSource = "FixAssetJob".equals(jobName) ? "FAJ" : jobName;
        return requester + " via " + jobSource;
    }

    public static String getJobDate(final String jobid) {
        int pos = jobid.indexOf('|');
        if (pos < 0) {
            return null;
        }
        return jobid.substring(0, pos);
    }
    
    public static void completeTraceTicket(JobContext ctx) {
    	try {
    		final JSONObject jsonResult = ctx.getJsonResult();
    		if (!jsonResult.containsKey(JobConstants.CLASS_OF_SERVICE)) {
    			//return; TODO: uncomment the return statement. 
    		}

    		if ((AUTOCR_ENABLE || TraceAndSnowService.TRACE_ENABLE)/* && ctx.isApplicableCOS()*/) {
    			if (jsonResult.containsKey(JobConstants.TICKET_ID)) {
    				final String ticketId = jsonResult.getString(JobConstants.TICKET_ID);
    				LOG.INFO(JobUtil.class, "Complete Trace ticket: " + ticketId);
    				if (TraceAndSnowService.TRACE_ENABLE) {
    					// New EOE Trace library
    					final TraceAndSnowService trace = TraceAndSnowService.getService();
    					if (ctx.getJobStatus() == JobStatusEnum.CANCELLED) {
    						trace.closeAutoCRTicket(ticketId,
    							TraceAndSnowService.STATUS_COMPLETE,
    							TraceAndSnowService.CLOSE_CANCELLED);
    					} else if (ctx.getJobStatus() == JobStatusEnum.ERROR) {
    						trace.closeAutoCRTicket(ticketId,
    							TraceAndSnowService.STATUS_COMPLETE,
    							TraceAndSnowService.CLOSE_ERROR);
    					} else {
    						trace.closeAutoCRTicket(ticketId,
    							TraceAndSnowService.STATUS_COMPLETE,
    							TraceAndSnowService.CLOSE_COMPLETE);
    					}
    				}

    				ctx.changeJobData(JobStatusEnum.COMPLETED,
    					"Closed trace ticket: " + ticketId);
    				ctx.setResult(jsonResult);
    			}
    		} else {
    			LOG.INFO(JobUtil.class,
    				"Complete trace ticket done (AutoCR action isn't applicable)");
    		}
    	} catch (Exception e) {
    		LOG.ERROR(JobUtil.class, e, "Can't complete AutoCR ticket");
    	}
    } 
    
    //lock by cron job name
    public static boolean acquireLockForCronJob(final PaasResponse r, final String id) throws Exception {
    	RollingTimer rt = Timers.AcquireLock.copy();
    	try {
    		rt.start();

    		// Disallow any deploy attempt that does not have a valid username or 'null'
    		// as the username.
    		if (StringUtils.isBlank(r.getUser()) || "null".equalsIgnoreCase(r.getUser())) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("No username passed with request.");
    			return false;
    		}
    		// Check the cache
    		CacheManager cache = CacheManager.getInstance();

    		if (cache != null && 
    				cache.isRunning() &&
    				cache.get("Job-" + id) != null) {
    			r.getStatus().setStatusCode(PaasStatus.ERROR);
    			r.getStatus().setMessage("Target " + id + 
    					" has a running job (cache lock/timeout " + 
    					CacheManager.JOBLOCK_TIMEOUT + "sec)");
    			return false;
    		}

    		if (cache != null && cache.isRunning()) {
    			cache.set("Job-" + id, id, CacheManager.JOBLOCK_TIMEOUT);
    			cache.set("Advisory-" + id, 
    					"Job initiated by " + r.getUser() + " @ " + DateUtil.now(), 
    					CacheManager.ADVISORYLOCK_TIMEOUT);
    		}
    	} finally {
    		rt.stop();
    	}
    	return true;
    }
    
    public static Entity retrieveMetaInputFromReparoIndex(String jsonInput) {

		Entity entity = null;
		try {
			LOG.DEBUG(JobUtil.class, "parse meta data using input "+jsonInput);
			JSONObject input = JSONObject.fromObject(jsonInput);
			
			String assetid = null;
			String fqdn = null;
			String rackid = null;
			String ipaddress = null;

			@SuppressWarnings("unchecked")
			Iterator<String> keys = input.keys();
			while (keys.hasNext()) {
				String key = keys.next();
				String value = input.getString(key);
				if (Validator.isRack(value)) {
					rackid = value;
				} else if (Validator.isAsset(value)) {
					assetid = value;
				} else if (Validator.isFQDN(value)) {
					fqdn = value;
				} else if (Validator.isIPAddress(value)) {
					ipaddress = value;
				}
			}
			if (null != fqdn) {
				EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
						"server:" + fqdn, 1, false);
				if (null != result) {
					entity = result.getSingle();
					entity.setName(fqdn);
				}
			} else if (null == entity && null != assetid) {
				EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
						"asset:" + assetid.toLowerCase(), 1, false);
				if (null != result) {
					entity = result.getSingle();
					entity.setName(assetid);
				}
			} else if (null == entity && null != rackid) {
				EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(),
						"rack:" + rackid.toLowerCase(), 1, false);
				if (null != result) {
					entity = result.getSingle();
					entity.setName(rackid);
				}
			}

			if (null == entity) {
				LOG.DEBUG(JobUtil.class, "not validity input:" + jsonInput);
			}
		} catch (Exception e) {
			LOG.ERROR(JobUtil.class, "retrieve meta entity from indexManager error:" + e);
		}
		return entity;

	}
}
