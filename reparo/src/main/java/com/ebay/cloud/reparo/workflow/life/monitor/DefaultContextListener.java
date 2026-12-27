package com.ebay.cloud.reparo.workflow.life.monitor;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.JobId;
import com.ebay.cloud.reparo.scheduler.SchedulerManager;
import com.ebay.cloud.reparo.util.LOG;
import com.hazelcast.map.IMap;


import net.sf.json.JSONObject;

public class DefaultContextListener implements WorkflowTaskMonitorListener {

	@Override
	public void processEvent(WorkflowTaskEvent event) throws Exception {
		TaskMonitorEventType type = event.getEventType();
		Map<String, Object> data = event.getData();
		String jobName = null;
		JobId jobId = null;
		if (null != data) {
			jobId = (JobId) data.get(WorkflowSupportConstant.WAKEUPJOB_ID);
			if(null != jobId){
				jobName = jobId.getName();
			}
		}
		try {
			if (type.equals(TaskMonitorEventType.PAUSEJOB)) {
				try {
					if (null != jobId) {
						LOG.DEBUG(this, "pause job " + jobName);
						jobName = jobId.getName();
						SchedulerManager.getInstance().pauseJob(jobId);
					}

				} catch (Exception e) {
					throw new Exception(
							"process event " + type + " error for job " + jobName + ",exception " + e.getMessage());
				}
			} else if (type.equals(TaskMonitorEventType.REGISTERWAKEUP)) {
				Map<String, Object> cacheMap = new HashMap<>(data);
				if (null != jobId) {
					// remove jobContext to avoid cost memory
					cacheMap.remove(WorkflowSupportConstant.WAKEUPJOB_ID);
				}
				IMap<String, String> workflowPendingCache = CacheManager.getInstance()
						.getMap(CacheManager.CACHE_PENDING_WORKFLOW);
				if (null == workflowPendingCache) {
					throw new Exception("Cache map of pending workflowjob data not found.");
				} else if(StringUtils.isNotBlank(jobName)){
					workflowPendingCache.put(jobName, JSONObject.fromObject(cacheMap).toString(), 1, TimeUnit.DAYS);
				}else{
					throw new Exception("no cache key exist ");
				}

			} else {
				LOG.DEBUG(this, "not listened");
			}
		} catch (Exception e) {
			throw new Exception("process event " + type + " error for job " + jobName+",error message :"+e.getMessage());
		}

	}

}
