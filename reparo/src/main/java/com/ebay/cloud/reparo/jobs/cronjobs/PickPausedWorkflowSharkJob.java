package com.ebay.cloud.reparo.jobs.cronjobs;

import java.util.Date;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.index.Task;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsCronManager;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.ExecutionContext;
import com.ebay.cloud.reparo.scheduler.JobException;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.SchedulerJob;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.workflow.life.monitor.WorkflowSupportConstant;
import com.ebay.cloud.reparo.workflow.tasks.Schedulable;
import com.ebay.cloud.reparo.workflow.tasks.TaskExecutionResult;
import com.ebay.cloud.reparo.workflow.tasks.TaskMocker;
import com.ebay.cloud.reparo.workflow.tasks.TaskRepositoryService;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hazelcast.map.IMap;
import com.ebay.cloud.reparo.util.LOG;


public class PickPausedWorkflowSharkJob extends CronJob implements SchedulerJob {

    private static SchedulerManager s_scheduler = SchedulerManager.getInstance();
    public static final String OWNER = "PickPausedWorkflow";
    
    // Used with unit tests only!
    public static void setScheduler(SchedulerManager scheduler) {
        s_scheduler = scheduler;
    }

    public Entity describe() {
        return DescribeUtils.describeJob(this.getClass().getSimpleName(),
            DescribeUtils.JOB_TYPE_SHARK,
            null,
            PaasContext.getProperty("job.PickPausedWorkflowShark.describe"));
    }

    @Override
    public void execute(final ExecutionContext ctx) throws JobException {
        CronContext cronContext;
        try {
            cronContext = new CronContext(ctx, s_scheduler);
        } catch (final Exception e) {
            throw new JobException("Failure initializing CronContext", e);
        }

        if (!isValid(ctx, cronContext, JobsCronManager.JOB_PICKPAUSEDWORKFLOWSHARK)) {
            return;
        }

        if (!PaasContext.isHealthy() || PaasContext.isSiteOutage()) {
             LOG.WARN(this,
                "Pick Paused Shark NOT PERFORMING tasks.  Reparo is not healthy or a site outage is in effect.");
            return;
        }

        long lastrunTime = 0;
        final JSONObject jsonResult = cronContext.getJsonResult();
        if (jsonResult.containsKey(JobConstants.START_TIME)) {
            lastrunTime = Long.parseLong(jsonResult.getString(JobConstants.START_TIME));
        }
        LOG.DEBUG(this, "last time run pick paused shark job :"+lastrunTime);
        
        IMap<String, String> pendingWorkflowCache = CacheManager.getInstance().getMap(CacheManager.CACHE_PENDING_WORKFLOW);
        if(null != pendingWorkflowCache){
        	for(Map.Entry<String, String> entry : pendingWorkflowCache.entrySet()){
        		
        		String jobName = entry.getKey();
        		String wakeupData = entry.getValue();
        		try {
        			if(StringUtils.isNotBlank(wakeupData)){
            			LOG.DEBUG(this, "pick pendng workflow job "+ jobName);
                		JSONObject wakeupJSONObject = JSONObject.fromObject(wakeupData);
                		String wakeupTask = wakeupJSONObject.getString(WorkflowSupportConstant.WAKEUP_TASK);
                		String wakeupTaskInput = wakeupJSONObject.getString(WorkflowSupportConstant.WAKEUP_TASK_INPUT);
                		JSONObject wakeupCondition = JSONObject.fromObject(wakeupJSONObject.getString(WorkflowSupportConstant.WAKEUP_CONDITION));
                		TaskExecutionResult mockResult = TaskMocker.mock(wakeupTask, wakeupTaskInput.toString());
                		String result = mockResult.getResult();
                		JSONObject rJsonObject = JSONObject.fromObject(result);
						Iterator<String> inputField = rJsonObject.keys();
						int matchCount = wakeupCondition.size();
						while(inputField.hasNext()){
							String key = inputField.next();
							if(wakeupCondition.containsKey(key)){
								if(StringUtils.containsIgnoreCase(wakeupCondition.getString(key),rJsonObject.getString(key))){
									matchCount --;
								}
							}
						}
						if(matchCount == 0){
							LOG.DEBUG(this, "wakeup condition matched, should resume job :" +jobName);
							cronContext.getScheduler().resumeJob(JobId.createFromString(jobName));
							pendingWorkflowCache.remove(jobName);
						}    		
                		
            		}
				} catch (Exception e) {
					pendingWorkflowCache.remove(jobName);
				}
        		
        		
        	}
        }
        final long curTime = (new Date()).getTime() / 1000;
        jsonResult.put(JobConstants.START_TIME, curTime);
        cronContext.setResult(jsonResult);
        LOG.DEBUG(this, "PickPausedWorkflowJob fired");
	}
}
